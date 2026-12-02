"""Revisiones acotadas y con caducidad de falsos positivos demostrados del escáner.

Son filtros nativos de ZAP, nunca exenciones de vulnerabilidades explotables.
Las alertas originales se exportan antes de aplicarlos. Ver dast/README.md.
"""
from datetime import date
import re
import base64
from dast_json import load_json, loads_json

REVIEW_BY = date(2027, 1, 27)


def filters(service, target):
    selected = []
    common = dict(context=service, newRisk='False Positive', urlRegex=False,
                  parameterRegex=True, attackRegex=True, evidenceRegex=True)
    if service == 'payments-history':
        selected.append(dict(common, ruleId=40042, url=target + '/actuator/health', methods=['GET'],
            parameter='^$', attack='^$',
            evidence=r'^\{"groups":\["liveness","readiness"\],"status":"UP"\}$'))
    if service in {'banking-core', 'payment-process'}:
        path, parameter = ('credits', 'holderId') if service == 'banking-core' else ('payment-processes', 'customerId')
        selected.append(dict(common, ruleId=6, url=target + '/v1/' + path, methods=['POST'],
            parameter='^' + parameter + '$', attack='^' + path + '$', evidence='^$'))
    if selected and date.today() > REVIEW_BY:
        raise ValueError('DAST false-positive review expired; revalidate before scanning')
    return selected


def accepted(alert, selected):
    """Una clasificación nativa de falso positivo debe coincidir con cada instancia revisada."""
    if str(alert.get('confidence')) != '0' or not alert.get('instances'):
        return False
    for instance in alert['instances']:
        if not any(str(f['ruleId']) == str(alert.get('pluginid'))
                   and instance.get('uri') == f['url']
                   and instance.get('method') in f['methods']
                   and all(re.fullmatch(f[field], instance.get(field if field != 'parameter' else 'param', ''))
                           for field in ('parameter', 'attack', 'evidence')) for f in selected):
            return False
    return True


def review_original(report_path, har_path, selected, exit_code, run_id):
    """Una segunda ejecución nativa no puede eximir otra alerta bloqueante."""
    report = load_json(report_path)
    entries = load_json(har_path)['log']['entries']
    if exit_code not in (0, 1) or not report.get('site') or not entries:
        raise ValueError('Unfiltered ZAP run failed or lacks evidence')
    for entry in entries:
        headers = {h['name'].lower(): h['value'] for h in entry['request'].get('headers', [])}
        if headers.get('x-axiz-scan-run') != run_id:
            raise ValueError('Original HTTP evidence belongs to another run')
    for site in report['site']:
        for alert in site.get('alerts', []):
            if int(alert['riskcode']) < 2:
                continue
            expected_confidence = '1' if str(alert.get('pluginid')) == '6' else '2'
            if str(alert.get('confidence')) != expected_confidence or not accepted(dict(alert, confidence='0'), selected):
                raise ValueError('Unreviewed blocking alert in original native scan')
            for instance in alert['instances']:
                matches = []
                for entry in entries:
                    request = entry['request']
                    if request['url'] != instance['uri'] or request['method'] != instance['method']:
                        continue
                    if str(alert['pluginid']) == '6':
                        try:
                            body = loads_json(request.get('postData', {}).get('text', ''))
                        except ValueError:
                            continue
                        if not isinstance(body, dict) or body.get(instance['param']) != instance['attack']:
                            continue
                    matches.append(entry)
                if not matches:
                    raise ValueError('No HTTP evidence for reviewed alert')
                for entry in matches:
                    response = entry['response']
                    content = response['content']
                    value = content.get('text', '')
                    if content.get('encoding') == 'base64': value = base64.b64decode(value, validate=True).decode('utf-8')
                    value = loads_json(value)
                    if str(alert['pluginid']) == '40042':
                        valid = response['status'] == 200 and value == {'groups': ['liveness', 'readiness'], 'status': 'UP'}
                    else:
                        expected = {'movementId', 'reference', 'status'} if instance['param'] == 'holderId' else {'processId', 'status'}
                        valid = response['status'] == 201 and isinstance(value, dict) and set(value) == expected and all(isinstance(v, str) and len(v) <= 64 for v in value.values())
                    if not valid:
                        raise ValueError('HTTP response no longer supports the false-positive review')
