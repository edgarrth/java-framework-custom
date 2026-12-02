"""Validación de evidencia que rechaza fallos del ejecutor nativo de ZAP.

Solo se comparte un resumen saneado. HAR y alertas originales pueden contener
credenciales y datos; deben permanecer en el directorio privado del ejecutor.
"""
from collections import Counter
from datetime import datetime
import hashlib
import json
import re
from urllib.parse import urlsplit
from dast_filters import accepted
from dast_json import load_json

METHODS = {"get", "post", "put", "patch", "delete", "head", "options", "trace"}
MUTATING = {"POST", "PUT", "PATCH", "DELETE"}


def operations(contract, target):
    base = urlsplit(target).path.rstrip("/")
    result = {}
    for path, item in contract.get("paths", {}).items():
        if not path.startswith("/"):
            raise ValueError("Invalid OpenAPI path")
        for method in item:
            if method not in METHODS:
                continue
            template = base + path
            parts = re.split(r"(\{[^/{}]+\})", template)
            pattern = "".join("[^/]+" if p.startswith("{") else re.escape(p) for p in parts)
            key = method.upper() + " " + template
            result[key] = (method.upper(), re.compile(pattern), template.count("{"))
    if not result:
        raise ValueError("Contract has no HTTP operations")
    return result


def match_operation(catalog, method, path):
    candidates = [(specificity, name) for name, (verb, pattern, specificity) in catalog.items()
                  if verb == method and pattern.fullmatch(path)]
    if not candidates:
        return None
    candidates.sort()
    if len(candidates) > 1 and candidates[0][0] == candidates[1][0]:
        raise ValueError("Ambiguous OpenAPI templates")
    return candidates[0][1]


def verify(contract, target, har_path, alerts_path, reference, run_id, started, ended, exit_code, reviewed=()):
    if exit_code != 0:
        raise ValueError(f"Native ZAP gate/tool failed (exit {exit_code})")
    html_path = alerts_path.with_suffix(".html")
    if not html_path.is_file() or html_path.stat().st_size == 0:
        raise ValueError("Missing native HTML report")
    alerts = load_json(alerts_path)
    if not isinstance(alerts.get("site"), list) or not alerts["site"]:
        raise ValueError("Missing native ZAP site report")
    risks = Counter()
    false_positives = []
    original_hash = None
    original_alerts = []
    if reviewed:
        original = alerts_path.with_name("alerts-original.json")
        original_data = load_json(original)
        if not isinstance(original_data.get("site"), list) or not original_data["site"]:
            raise ValueError("Missing original unfiltered report")
        original_hash = hashlib.sha256(original.read_bytes()).hexdigest()
        original_alerts = [a for site in original_data["site"] for a in site.get("alerts", [])]
    for site in alerts["site"]:
        for alert in site.get("alerts", []):
            risk = int(alert["riskcode"])
            if risk not in range(4):
                raise ValueError("Invalid ZAP risk level")
            if str(alert.get('confidence')) == '0':
                instances = alert.get('instances', [])
                # La plantilla traditional-json fijada omite las instancias de falsos positivos,
                # incluso con confianzas explícitas. Su revisión precisa se recupera
                # de la ejecución nativa sin filtros conservada por separado.
                originals = [a for a in original_alerts if a.get('pluginid') == alert.get('pluginid')
                             and a.get('riskcode') == alert.get('riskcode')]
                if instances:
                    valid = accepted(alert, reviewed)
                else:
                    valid = bool(originals) and all(accepted(dict(a, confidence='0'), reviewed) for a in originals)
                if not valid:
                    raise ValueError('Unexpected false-positive classification')
                false_positives.append({'ruleId': alert['pluginid'], 'originalRisk': risk,
                    'originalInstances': sum(len(a['instances']) for a in originals)})
                continue
            risks[risk] += 1
            if risk >= 2:
                raise ValueError("MEDIUM/HIGH alert blocks DAST")
    catalog = operations(contract, target)
    if reference.get("run") != run_id or set(reference.get("operations", {})) != set(catalog):
        raise ValueError("Reference belongs to another run or misses operations")
    if any(status not in range(200, 300) for status in reference["operations"].values()):
        raise ValueError("Reference operation failed")
    har = load_json(har_path)
    entries = har["log"]["entries"]
    if not isinstance(entries, list) or not entries:
        raise ValueError("Empty HAR")
    expected = urlsplit(target)
    counts = {key: Counter() for key in catalog}
    keys = set()
    messages = set()
    for entry in entries:
        req, resp = entry["request"], entry["response"]
        url = urlsplit(req["url"])
        headers = {h["name"].lower(): h["value"] for h in req["headers"]}
        if headers.get("x-axiz-scan-origin") != "active":
            continue
        # El escáner activo también emite sondas de rutas. Solo las peticiones
        # vinculadas a una regla de ataque habilitada cuentan como cobertura.
        if not re.fullmatch(r"[0-9]+", headers.get("x-zap-scan-id", "")):
            continue
        if headers.get("x-axiz-scan-run") != run_id:
            raise ValueError("Active traffic belongs to another run")
        if (url.scheme, url.netloc) != (expected.scheme, expected.netloc):
            raise ValueError("Active traffic escaped the target")
        operation = match_operation(catalog, req["method"], url.path)
        if (operation is None and entry.get("_zapMessageType") == 0
                and resp["status"] == 0 and entry["startedDateTime"] == "1970-01-01T00:00:00Z"
                and entry.get("time") == 0 and not resp.get("headers")
                and not resp.get("content", {}).get("size", 0)
                and not resp.get("content", {}).get("text") and not resp.get("bodySize", 0)):
            continue  # Nodo de árbol nativo sin intercambio HTTP; nunca cuenta cobertura.
        timestamp = datetime.fromisoformat(entry["startedDateTime"].replace("Z", "+00:00")).timestamp()
        if not started <= timestamp <= ended:
            raise ValueError("Active traffic outside run window")
        status = resp["status"]
        if not isinstance(status, int) or not 100 <= status <= 599:
            raise ValueError("Invalid HTTP status")
        if operation is None:
            if status >= 500:
                raise ValueError("Server error during active scan outside contract")
            continue
        # ZAP persiste copias temporales (14) y retenidas (3) del mismo intercambio.
        # Solo se deduplican bytes idénticos con igual inicio y duración;
        # un replay real en otro instante sigue fallando.
        fingerprint = json.dumps([entry["startedDateTime"], entry.get("time"), req, resp], sort_keys=True)
        if fingerprint in messages:
            continue
        messages.add(fingerprint)
        if req["method"] in MUTATING:
            key = headers.get("idempotency-key", "")
            if not re.fullmatch(r"[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}", key):
                raise ValueError("Missing fresh UUIDv4 idempotency key")
            if key in keys:
                raise ValueError("Reused idempotency key during active scan")
            keys.add(key)
        counts[operation][status] += 1
    for operation, statuses in counts.items():
        # 400/422 pueden ser rechazos válidos de ataques. La ruta debe recibir
        # tráfico activo autenticado que no sea ruta inexistente ni 5xx.
        reached = sum(n for status, n in statuses.items()
                      if 200 <= status < 500 and status not in {401, 403, 404, 405, 429})
        if reached == 0:
            raise ValueError(f"No effective authenticated active traffic: {operation}")
        if statuses[401]:
            # El sender restaura siempre el token autenticado; las sondas sin
            # autenticación no cuentan como ataques intencionales de este plan.
            raise ValueError(f"Unexpected authentication loss during active scan: {operation}")
        if statuses[429]:
            raise ValueError(f"Rate limiting prevented complete active scan: {operation}")
        if any(status >= 500 for status in statuses):
            raise ValueError(f"Server error during active scan: {operation}")
    return {"run": run_id, "nativeExit": exit_code, "risks": dict(risks),
            "reviewedFalsePositives": false_positives, "originalAlertsSha256": original_hash,
            "reference": reference["operations"], "active": {k: dict(v) for k, v in counts.items()},
            "harSha256": hashlib.sha256(har_path.read_bytes()).hexdigest(),
            "alertsSha256": hashlib.sha256(alerts_path.read_bytes()).hexdigest(),
            "htmlSha256": hashlib.sha256(html_path.read_bytes()).hexdigest()}
