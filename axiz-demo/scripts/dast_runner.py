#!/usr/bin/env python3
"""DAST local autenticado: jobs nativos de ZAP y cobertura activa medida."""
import html
import json
import os
from pathlib import Path
import re
import subprocess
import socket
import shutil
import threading
import time
from contextlib import contextmanager
from urllib.parse import urlencode, urlsplit
from urllib.request import Request, urlopen
import uuid
import yaml
from dast_evidence import verify
from dast_reference import prepare
from dast_filters import filters, review_original

ROOT = Path(__file__).resolve().parents[1]
DEFAULTS = dict(zip(
    ("payments-ux", "payment-orders", "beneficiaries", "banking-core", "payment-process",
     "payments-history", "payment-network-gateway"),
    (f"http://localhost:{port}" for port in (8080, 8081, 8082, 8083, 8084, 8086, 8087))))
# Intentos por pasada de ZAP cuando el destino deja de aceptar conexiones durante el escaneo.
ATTEMPTS = 2


def local_url(value):
    url = urlsplit(value)
    if url.scheme not in {"http", "https"} or url.hostname not in {"localhost", "127.0.0.1", "::1"}:
        raise ValueError("DAST runner only permits the disposable local demo")
    if url.username or url.password or url.query or url.fragment:
        raise ValueError("Invalid local target URL")
    return value.rstrip("/")


def proxy_port():
    # ZAP interpreta el puerto 0 como el predeterminado, que colisiona con la demo en 8080.
    with socket.socket() as listener:
        listener.bind(("127.0.0.1", 0))
        return listener.getsockname()[1]


def plan_failures(log):
    # Solo las líneas tabuladas bajo "Automation plan failures:" son fallos del plan; la JVM de ZAP
    # puede escribir sus propias advertencias después.
    section = log.partition("Automation plan failures:")[2]
    return [line.strip() for line in section.splitlines() if line.startswith("\t")]


def endpoint(target):
    url = urlsplit(target)
    return url.hostname, url.port or (443 if url.scheme == "https" else 80)


def wait_reachable(target, seconds=60):
    # En el clúster de CI los servicios internos llegan por kubectl port-forward, que se relanza si deja de
    # escuchar: cada pasada de ZAP espera a que el destino vuelva a aceptar conexiones.
    deadline = time.monotonic() + seconds
    while True:
        try:
            with socket.create_connection(endpoint(target), timeout=5):
                return
        except OSError:
            if time.monotonic() > deadline:
                raise ValueError("DAST target is not accepting connections") from None
            time.sleep(1)


@contextmanager
def watch_reachability(target, interval=0.5):
    # ZAP no registra en el HAR ni en su log las peticiones que no logran conectar: si el destino deja de
    # escuchar a mitad del escaneo, las reglas restantes terminan sin tráfico y la pasada parece completa.
    # Una sonda periódica marca la pasada como inválida en cuanto una conexión es rechazada.
    stop, lost = threading.Event(), threading.Event()

    def probe():
        while not stop.wait(interval):
            try:
                with socket.create_connection(endpoint(target), timeout=5):
                    pass
            except OSError:
                lost.set()

    thread = threading.Thread(target=probe, daemon=True)
    thread.start()
    try:
        yield lost
    finally:
        stop.set()
        thread.join()


def run_while_reachable(target, run, attempts=ATTEMPTS):
    """Solo acepta una pasada durante la cual el destino aceptó conexiones de principio a fin."""
    for _ in range(attempts):
        wait_reachable(target)
        with watch_reachability(target) as lost:
            result = run()
        if not lost.is_set():
            return result
        print(f"DAST {target}: target refused connections during the scan; repeating the pass", flush=True)
    raise ValueError("DAST target refused connections during every active scan attempt")


def token(service, machine, budget):
    fields = {"client_id": "dast-" + service + ("-machine" if machine else "")}
    if machine:
        fields.update(grant_type="client_credentials", client_secret="local-only-dast")
    else:
        fields.update(grant_type="password", username="ana", password="local-only-ana")
    endpoint = local_url(os.environ.get("KC_URL", "http://localhost:8180"))
    request = Request(endpoint + "/realms/axiz/protocol/openid-connect/token", data=urlencode(fields).encode())
    with urlopen(request, timeout=15) as response:
        result = json.load(response)
    if result.get("expires_in", 0) < budget + 180:
        raise ValueError("Scanner token lifetime is shorter than the bounded run")
    return result["access_token"]


def plan(service, target, minutes, apply_reviews=True):
    definition = {"env": {
        "contexts": [{"name": service, "urls": [target], "includePaths": [re.escape(target) + r"/.*"]}],
        "parameters": {"failOnError": True, "failOnWarning": True, "progressToStdout": True}},
        "jobs": [
            {"type": "script", "parameters": {"action": "add", "type": "httpsender",
                 "engine": "Graal.js", "name": "axiz-request-context", "source": "/axiz/sender.js"}},
            {"type": "openapi", "parameters": {"apiFile": "/work/contract.yaml",
                 "context": service, "targetUrl": target}},
            {"type": "activeScan", "parameters": {"context": service,
                 "maxScanDurationInMins": minutes, "maxRuleDurationInMins": 2,
                 "threadPerHost": 2, "addQueryParam": True,
                 "scanHeadersAllRequests": True, "injectPluginIdInHeader": True}},
            {"type": "passiveScan-wait", "parameters": {"maxDuration": 2}},
            {"type": "export", "parameters": {"context": service, "type": "har",
                 "source": "all", "fileName": "/work/scan.har"}},
            {"type": "report", "parameters": {"template": "traditional-json",
                 "reportDir": "/work", "reportFile": "alerts.json", "reportTitle": "Axiz local DAST"}},
            {"type": "report", "parameters": {"template": "traditional-html",
                 "reportDir": "/work", "reportFile": "alerts.html", "reportTitle": "Axiz local DAST"}},
            {"type": "exitStatus", "parameters": {"errorLevel": "Medium"}, "alwaysRun": True}]}

    reviewed = filters(service, target) if apply_reviews else []
    if reviewed:
        definition['jobs'].insert(0, {'type': 'alertFilter', 'alertFilters': reviewed})
    for job in definition["jobs"]:
        if job["type"] == "report":
            job["confidences"] = ["falsepositive", "low", "medium", "high", "confirmed"]
    return definition


def scan(service, targets, image, minutes, destination):
    run_id = str(uuid.uuid4())
    private = destination / (service + ".private")
    private.mkdir(mode=0o700)
    budget = minutes * 60 + 180
    reviewed = filters(service, targets[service])
    token_budget = budget * (2 if reviewed else 1) * ATTEMPTS
    user, machine = token(service, False, token_budget), token(service, True, token_budget)
    contract = yaml.safe_load((ROOT / "contracts" / (service + ".yaml")).read_text())
    reference, derived = prepare(service, targets, user, machine, contract, run_id)
    environment = os.environ.copy()
    environment.update(AXIZ_DAST_TARGET=targets[service], AXIZ_DAST_RUN=run_id,
        AXIZ_DAST_TOKEN=machine if service in {"banking-core", "payment-process", "payment-network-gateway"} else user,
        AXIZ_DAST_MACHINE_TOKEN=machine)

    def execute(directory, apply_reviews):
        directory.mkdir(mode=0o700, exist_ok=True)
        (directory / "contract.yaml").write_text(yaml.safe_dump(derived, sort_keys=False))
        (directory / "plan.yaml").write_text(yaml.safe_dump(plan(service, targets[service], minutes, apply_reviews), sort_keys=False))

        def run():
            name = "axiz-dast-" + str(uuid.uuid4())
            command = ["docker", "run", "--rm", "--name", name, "--network", "host",
                       "--user", f"{os.getuid()}:{os.getgid()}", "-e", "HOME=/tmp",
                       "-v", str(directory) + ":/work", "-v", str(ROOT / "dast") + ":/axiz:ro"]
            for variable in ("AXIZ_DAST_TARGET", "AXIZ_DAST_RUN", "AXIZ_DAST_TOKEN", "AXIZ_DAST_MACHINE_TOKEN"):
                command += ["-e", variable]
            command += [image, "zap.sh", "-cmd", "-silent", "-host", "127.0.0.1", "-port", str(proxy_port()),
                        "-dir", "/tmp/zap-home", "-config", "scanner.persistTemporaryMessages=true", "-autorun", "/work/plan.yaml"]
            try:
                with (directory / "zap.log").open("w") as log:
                    return subprocess.run(command, env=environment, stdout=log, stderr=subprocess.STDOUT,
                                          timeout=budget, check=False)
            except subprocess.TimeoutExpired:
                subprocess.run(["docker", "rm", "-f", name], stdout=subprocess.DEVNULL,
                               stderr=subprocess.DEVNULL, check=False)
                raise ValueError("ZAP exceeded its bounded run time") from None

        return run_while_reachable(targets[service], run)

    started = time.time()
    if reviewed:
        original = private / "original"
        raw = execute(original, False)
        if raw.returncode == 1:
            failures = plan_failures((original / 'zap.log').read_text())
            if failures != ['An alert has been raised with a risk of at least: Medium']:
                raise ValueError('Unfiltered native plan failed beyond its severity gate')
        review_original(original / "alerts.json", original / "scan.har", reviewed, raw.returncode, run_id)
        shutil.copy2(original / "alerts.json", private / "alerts-original.json")
    result = execute(private, True)
    ended = time.time()
    (private / "run-window.json").write_text(json.dumps({"run": run_id, "started": started, "ended": ended}))
    evidence = verify(contract, targets[service], private / "scan.har", private / "alerts.json",
                      reference, run_id, started, ended, result.returncode, filters(service, targets[service]))
    evidence.update(service=service, image=image, started=started, ended=ended)
    (destination / (service + ".json")).write_text(json.dumps(evidence, indent=2) + "\n")
    # HTML/HAR/JSON nativos y logs permanecen privados; compartir solo los metadatos derivados.
    (destination / (service + ".html")).write_text("<!doctype html><meta charset=utf-8><title>Axiz DAST</title><pre>"
        + html.escape(json.dumps(evidence, indent=2)) + "</pre>\n")
    return evidence


def main():
    os.umask(0o077)
    targets = dict(DEFAULTS)
    selected = os.environ.get("DAST_TARGETS", " ".join(f"{k}={v}" for k, v in targets.items())).split()
    services = []
    for entry in selected:
        service, value = entry.split("=", 1)
        if service not in DEFAULTS or service in services:
            raise ValueError("Unknown or duplicate DAST service")
        targets[service] = local_url(value)
        services.append(service)
    if not services:
        raise ValueError("DAST service set must not be empty")
    minutes = int(os.environ.get("DAST_MAX_MINUTES", "10"))
    if not 1 <= minutes <= 45:
        raise ValueError("DAST_MAX_MINUTES must be between 1 and 45")
    image = os.environ.get("ZAP_IMAGE", (ROOT / "dast/zap-image.txt").read_text().strip())
    if not re.fullmatch(r"ghcr\.io/zaproxy/zaproxy@sha256:[0-9a-f]{64}", image):
        raise ValueError("ZAP image must be pinned by digest")
    destination = ROOT / "target/dast" / str(uuid.uuid4())
    destination.mkdir(parents=True, mode=0o700)
    outcomes = {}
    for service in services:
        print(f"DAST {service}: reference, active scan and evidence checks", flush=True)
        try:
            scan(service, targets, image, minutes, destination)
            outcomes[service] = "PASS"
        except (ValueError, KeyError, OSError) as failure:
            outcomes[service] = str(failure) if isinstance(failure, ValueError) else type(failure).__name__
        print(f"DAST {service}: {outcomes[service]}", flush=True)
    (destination / "summary.json").write_text(json.dumps(outcomes, indent=2) + "\n")
    print(f"Reports: {destination}")
    return 0 if all(value == "PASS" for value in outcomes.values()) else 1


if __name__ == "__main__":
    raise SystemExit(main())
