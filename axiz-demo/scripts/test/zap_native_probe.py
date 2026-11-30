#!/usr/bin/env python3
"""Valida el digest exacto de ZAP: origen activo, UUID nuevos y umbral nativo MEDIUM."""
import json
import os
from pathlib import Path
import subprocess
import sys
import threading
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import urlsplit
import uuid
import yaml

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from dast_runner import plan, ROOT, proxy_port
from dast_evidence import verify
from dast_filters import filters, accepted


class Fixture(BaseHTTPRequestHandler):
    medium = False
    health = False
    details = False
    def log_message(self, *_):
        pass
    def do_GET(self):
        body = b'<html><head><title>fixture</title></head><body>fixture</body></html>' if self.medium else b'{"value":"fixture"}'
        path = urlsplit(self.path).path
        found = (self.command == 'POST' and path == '/v1/items') or (self.command == 'GET' and path == '/v1/items/fixture')
        if self.health and path == '/ping': found = True
        if self.health and path == '/actuator/health':
            found = True
            body = b'{"groups":["liveness","readiness"],"status":"UP"}'
            if self.details: body = b'{"groups":["liveness","readiness"],"status":"UP","components":{"database":{"status":"UP"}}}'
        if not found: body = b'{"error":"not found"}' 
        self.send_response_only(200 if found else 404)
        self.send_header('Content-Type', 'text/html; charset=utf-8' if self.medium else 'application/json')
        self.send_header('Cache-Control', 'no-store')
        self.send_header('X-Content-Type-Options', 'nosniff')
        self.send_header('X-Frame-Options', 'DENY')
        if not self.medium: self.send_header('Content-Security-Policy', "default-src 'none'; frame-ancestors 'none'")
        self.send_header('Content-Length', str(len(body)))
        self.end_headers()
        self.wfile.write(body)
    def do_POST(self):
        self.rfile.read(int(self.headers.get('Content-Length', '0')))
        self.do_GET()


def main():
    os.umask(0o077)
    output = ROOT / 'target/dast-probe' / str(uuid.uuid4())
    output.mkdir(parents=True)
    image = (ROOT / 'dast/zap-image.txt').read_text().strip()
    for case, medium, health, details in [('clean', False, False, False),
            ('medium-with-unrelated-filter', True, False, False),
            ('health-original-rejected', False, True, False), ('health-filter', False, True, False), ('health-details-rejected', False, True, True)]:
        if len(sys.argv) > 1 and case not in sys.argv[1:]:
            continue
        Fixture.medium, Fixture.health, Fixture.details = medium, health, details
        server = ThreadingHTTPServer(('127.0.0.1', 0), Fixture)
        thread = threading.Thread(target=server.serve_forever, daemon=True)
        thread.start()
        target = f'http://127.0.0.1:{server.server_port}'
        run = str(uuid.uuid4())
        directory = output / case
        directory.mkdir(mode=0o700)
        contract = {'openapi': '3.0.3', 'info': {'title': 'Fixture', 'version': '1'},
                    'servers': [{'url': target}], 'paths': {
            '/v1/items': {'post': {'requestBody': {'content': {'application/json': {
                'schema': {'type': 'object', 'properties': {'value': {'type': 'string'}}},
                'example': {'value': 'fixture'}}}}, 'responses': {'200': {'description': 'ok'}}}},
            '/v1/items/{id}': {'get': {'parameters': [{'name': 'id', 'in': 'path', 'required': True,
                'schema': {'type': 'string'}, 'example': 'fixture'}], 'responses': {'200': {'description': 'ok'}}}}}}
        if health:
            contract['paths'] = {'/ping': {'get': {'responses': {'200': {'description': 'ok'}}}}}
        service = 'payments-history' if medium or health else 'fixture'
        definition = plan(service, target, 1, apply_reviews=case != 'health-original-rejected')
        active = next(j for j in definition['jobs'] if j['type'] == 'activeScan')
        active['policyDefinition'] = {'defaultThreshold': 'Off', 'rules': [{'id': 40042 if health else 40018, 'threshold': 'Medium'}]}
        (directory / 'plan.yaml').write_text(yaml.safe_dump(definition, sort_keys=False))
        (directory / 'contract.yaml').write_text(yaml.safe_dump(contract, sort_keys=False))
        env = os.environ.copy()
        env.update(AXIZ_DAST_TOKEN='fixture-token', AXIZ_DAST_MACHINE_TOKEN='fixture-token',
                   AXIZ_DAST_TARGET=target, AXIZ_DAST_RUN=run)
        command = ['docker', 'run', '--rm', '--network', 'host', '--user', f'{os.getuid()}:{os.getgid()}',
                   '-e', 'HOME=/tmp', '-v', str(directory) + ':/work', '-v', str(ROOT / 'dast') + ':/axiz:ro']
        for name in ('AXIZ_DAST_TOKEN', 'AXIZ_DAST_MACHINE_TOKEN', 'AXIZ_DAST_TARGET', 'AXIZ_DAST_RUN'):
            command += ['-e', name]
        command += [image, 'zap.sh', '-cmd', '-silent', '-host', '127.0.0.1', '-port', str(proxy_port()), '-dir', '/tmp/zap-home', '-config', 'scanner.persistTemporaryMessages=true', '-autorun', '/work/plan.yaml']
        start = time.time()
        try:
            with (directory / 'zap.log').open('w') as log:
                result = subprocess.run(command, env=env, stdout=log, stderr=subprocess.STDOUT, timeout=240)
            end = time.time()
        finally:
            server.shutdown()
            server.server_close()
            thread.join(timeout=5)
        reference = {'run': run, 'operations': {'POST /v1/items': 200, 'GET /v1/items/{id}': 200}}
        if medium or details or case == 'health-original-rejected':
            report = json.loads((directory / 'alerts.json').read_text())
            assert any(int(a['riskcode']) >= 2 for s in report['site'] for a in s['alerts']), 'Fixture must produce a real Medium alert'
            assert result.returncode != 0, 'Native Medium severity gate failed'
        elif health:
            report = json.loads((directory / 'alerts.json').read_text())
            assert result.returncode == 0, 'Native exact filter did not apply'
            assert any(a['pluginid'] == '40042' and a['confidence'] == '0' for site in report['site'] for a in site['alerts']), 'The real Medium alert must remain in the native report as a reviewed FP'
        else:
            evidence = verify(contract, target, directory / 'scan.har', directory / 'alerts.json', reference,
                              run, start, end, result.returncode)
            (directory / 'summary.json').write_text(json.dumps(evidence, indent=2))
        print(case + ' PASS: ' + str(directory), flush=True)
    return 0


if __name__ == '__main__':
    raise SystemExit(main())
