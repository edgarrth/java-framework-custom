import copy
from datetime import datetime, timezone
import json
from pathlib import Path
import socket
import sys
import tempfile
import time
import unittest
import uuid

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from dast_evidence import verify, operations, match_operation, load_json
from dast_runner import plan, plan_failures, local_url, run_while_reachable
from dast_filters import filters, accepted, review_original


class EvidenceTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)
        self.har = self.root / 'scan.har'
        self.alerts = self.root / 'alerts.json'
        self.alerts.with_suffix('.html').write_text('<html>native report fixture</html>')
        self.run = str(uuid.uuid4())
        self.target = 'http://localhost:8080/base'
        self.contract = {'paths': {'/items/{id}': {'post': {}}, '/items/fixed': {'post': {}}}}
        self.reference = {'run': self.run, 'operations': {'POST /base/items/{id}': 200, 'POST /base/items/fixed': 201}}
        self.epoch = 1700000000
        self.entries = [self.entry('42'), self.entry('fixed')]
        self.risks = []
        self.write()

    def entry(self, identity, origin='active', status=200):
        return {'startedDateTime': datetime.fromtimestamp(self.epoch, timezone.utc).isoformat(),
                'request': {'method': 'POST', 'url': self.target + '/items/' + identity + '?page=1',
                            'headers': [{'name': k, 'value': v} for k, v in {
                                'X-ZAP-Scan-ID': '40018', 'X-Axiz-Scan-Origin': origin, 'X-Axiz-Scan-Run': self.run,
                                'Idempotency-Key': str(uuid.uuid4())}.items()]},
                'response': {'status': status}}

    def write(self):
        self.har.write_text(json.dumps({'log': {'entries': self.entries}}))
        self.alerts.write_text(json.dumps({'site': [{'alerts': self.risks}]}))

    def check(self, exit_code=0):
        return verify(self.contract, self.target, self.har, self.alerts, self.reference,
                      self.run, self.epoch - 1, self.epoch + 1, exit_code)

    def test_active_valid_route_parameter_base_path_and_query(self):
        self.assertEqual(len(self.check()['active']), 2)
        catalog = operations(self.contract, self.target)
        self.assertEqual(match_operation(catalog, 'POST', '/base/items/fixed'), 'POST /base/items/fixed')
        self.assertIsNone(match_operation(catalog, 'GET', '/base/items/42'))

    def test_synthetic_parent_node_is_not_a_contract_exchange(self):
        entry = self.entry('42', status=0)
        entry['request']['url'] = self.target + '/parent'
        entry['startedDateTime'] = '1970-01-01T00:00:00Z'
        entry['_zapMessageType'] = 0
        entry['time'] = 0
        self.entries.append(entry)
        self.write()
        self.check()
        entry['response']['content'] = {'size': 0, 'text': 'not a synthetic empty node'}
        self.write()
        with self.assertRaises(ValueError): self.check()
        entry['response'].pop('content')
        entry['request']['url'] = self.target + '/items/42'
        self.write()
        with self.assertRaises(ValueError): self.check()

    def test_real_noncontract_attack_is_validated_and_server_errors_fail(self):
        entry = self.entry('42', status=500)
        entry['request']['url'] = self.target + '/parent'
        self.entries.append(entry)
        self.write()
        with self.assertRaises(ValueError): self.check()
        entry['response']['status'] = 404
        self.write()
        self.check()
        entry['startedDateTime'] = '1970-01-01T00:00:00Z'
        self.write()
        with self.assertRaises(ValueError): self.check()
        entry['response']['status'] = 0
        self.write()
        with self.assertRaises(ValueError): self.check()

    def test_partial_reference_fails(self):
        self.reference['operations'].pop('POST /base/items/fixed')
        with self.assertRaises(ValueError): self.check()

    def test_medium_high_and_tool_failure_block(self):
        for risk in ('2', '3'):
            self.risks = [{'riskcode': risk}]
            self.write()
            with self.assertRaises(ValueError): self.check()
        self.risks = [{'riskcode': '1'}]
        self.write()
        self.check()
        for status in (1, 2, 125):
            with self.assertRaises(ValueError): self.check(status)

    def test_missing_report_fails(self):
        self.alerts.unlink()
        with self.assertRaises(OSError): self.check()

    def test_missing_or_empty_html_report_fails(self):
        self.alerts.with_suffix('.html').write_text('')
        with self.assertRaises(ValueError): self.check()
        self.alerts.with_suffix('.html').unlink()
        with self.assertRaises(ValueError): self.check()

    def test_import_only_cannot_count_as_active(self):
        self.entries = [self.entry('42', 'preparation'), self.entry('fixed', 'preparation')]
        self.write()
        with self.assertRaises(ValueError): self.check()

    def test_denied_missing_route_and_server_error_per_operation_fail(self):
        for status in (401, 403, 404, 405, 429, 500, 503):
            with self.subTest(status=status):
                self.entries = [self.entry('42', status=status), self.entry('fixed')]
                self.write()
                with self.assertRaises(ValueError): self.check()

    def test_mixed_success_rejection_and_server_error_fails(self):
        for status in (500, 502, 503, 599):
            self.entries = [self.entry('42', status=400), self.entry('fixed'), self.entry('42', status=status)]
            self.write()
            with self.assertRaises(ValueError): self.check()

    def test_partial_authentication_expiry_and_route_detection_cannot_pass(self):
        self.entries.append(self.entry('42', status=401))
        self.write()
        with self.assertRaises(ValueError): self.check()
        self.entries = [self.entry('42'), self.entry('fixed')]
        for entry in self.entries:
            entry['request']['headers'] = [h for h in entry['request']['headers']
                if h['name'].lower() != 'x-zap-scan-id']
        self.write()
        with self.assertRaises(ValueError): self.check()

    def test_attack_rejection_can_be_valid_but_reference_must_succeed(self):
        for status in (400, 422):
            self.entries = [self.entry('42', status=status), self.entry('fixed')]
            self.write()
            self.check()
        self.reference['operations']['POST /base/items/{id}'] = 422
        with self.assertRaises(ValueError): self.check()

    def test_foreign_run_and_stale_traffic_fail(self):
        self.run = str(uuid.uuid4())
        with self.assertRaises(ValueError): self.check()
        self.reference['run'] = self.run
        with self.assertRaises(ValueError): self.check()
        self.entries = [self.entry('42'), self.entry('fixed')]
        self.entries[0]['startedDateTime'] = '2000-01-01T00:00:00Z'
        self.write()
        with self.assertRaises(ValueError): self.check()

    def test_reused_or_missing_idempotency_key_fails(self):
        key = self.entries[0]['request']['headers'][-1]['value']
        self.entries[1]['request']['headers'][-1]['value'] = key
        self.write()
        with self.assertRaises(ValueError): self.check()
        self.entries[1]['request']['headers'][-1]['value'] = ''
        self.write()
        with self.assertRaises(ValueError): self.check()

    def test_exported_copy_is_counted_once_but_actual_replay_fails(self):
        duplicate = copy.deepcopy(self.entries[0])
        self.entries[0]["_zapMessageType"] = 14
        duplicate["_zapMessageType"] = 3
        self.entries.append(duplicate)
        self.write()
        self.assertEqual(self.check()["active"]["POST /base/items/{id}"], {200: 1})
        duplicate["startedDateTime"] = datetime.fromtimestamp(self.epoch + 0.5, timezone.utc).isoformat()
        self.write()
        with self.assertRaises(ValueError): self.check()

    def test_empty_malformed_or_duplicate_json_fails(self):
        for value in ('{', '{}', '{"log":{"entries":[]}}', '{"log":{},"log":{}}'):
            self.har.write_text(value)
            with self.assertRaises((ValueError, KeyError)): self.check()

    def test_no_operations_or_partial_reference_fails(self):
        self.contract = {'paths': {}}
        with self.assertRaises(ValueError): self.check()

    def test_origin_and_authority_are_not_interchangeable(self):
        self.entries[0]['request']['url'] = 'http://elsewhere.test/base/items/42'
        self.write()
        with self.assertRaises(ValueError): self.check()

    def test_false_positive_reviews_are_precise(self):
        selected = filters('banking-core', self.target)
        instance = dict(uri=self.target + '/v1/credits', method='POST', param='holderId', attack='credits', evidence='')
        alert = dict(pluginid='6', confidence='0', instances=[instance])
        self.assertTrue(accepted(alert, selected))
        for key, value in [('uri', self.target + '/v1/debits'), ('method', 'GET'),
                           ('param', 'account'), ('attack', '../etc/passwd'), ('evidence', 'root:x:0:0')]:
            changed = copy.deepcopy(alert)
            changed['instances'][0][key] = value
            self.assertFalse(accepted(changed, selected))
        alert['instances'].append(dict(instance, evidence='real file content'))
        self.assertFalse(accepted(alert, selected))
        jobs = plan('banking-core', self.target, 10)['jobs']
        self.assertEqual(jobs[0]['type'], 'alertFilter')

    def test_original_review_rejects_real_disclosure_and_unrelated_alerts(self):
        selected = filters('payments-history', self.target)
        health = {'groups': ['liveness', 'readiness'], 'status': 'UP'}
        instance = dict(uri=self.target + '/actuator/health', method='GET', param='', attack='',
                        evidence=json.dumps(health, separators=(',', ':')))
        self.risks = [dict(pluginid='40042', riskcode='2', confidence='2', instances=[instance])]
        self.entries = [dict(request=dict(url=instance['uri'], method='GET', headers=[{'name': 'X-Axiz-Scan-Run', 'value': self.run}]),
                             response=dict(status=200, content=dict(text=json.dumps(health))))]
        self.write()
        review_original(self.alerts, self.har, selected, 1, self.run)
        with self.assertRaises(ValueError):
            review_original(self.alerts, self.har, selected, 1, str(uuid.uuid4()))
        self.alerts.write_text('{"site":[],"site":[]}')
        with self.assertRaises(ValueError):
            review_original(self.alerts, self.har, selected, 1, self.run)
        self.write()
        self.entries[0]['response']['content']['text'] = json.dumps(dict(health, components={'db': 'private'}))
        self.write()
        with self.assertRaises(ValueError): review_original(self.alerts, self.har, selected, 1, self.run)
        self.entries[0]['response']['content']['text'] = json.dumps(health)
        self.risks.append(dict(pluginid='40018', riskcode='3', confidence='2', instances=[instance]))
        self.write()
        with self.assertRaises(ValueError): review_original(self.alerts, self.har, selected, 1, self.run)

    def test_native_plan_and_local_scope(self):
        jobs = plan('service', self.target, 10)['jobs']
        self.assertEqual(next(j for j in jobs if j['type'] == 'export')['parameters']['source'], 'all')
        self.assertEqual(jobs[-1]['parameters']['errorLevel'], 'Medium')
        self.assertTrue(any(j['type'] == 'activeScan' for j in jobs))
        for url in ('https://bank.example', 'http://localhost@other.test', 'http://localhost/?token=secret'):
            with self.assertRaises(ValueError): local_url(url)

    def test_plan_failures_ignore_jvm_warnings_after_the_section(self):
        log = ("Job exitStatus finished, time taken: 00:00:00\n"
               "Automation plan failures:\n"
               "\tAn alert has been raised with a risk of at least: Medium\n"
               "Dec 11, 2026 2:21:14 AM java.util.prefs.FileSystemPreferences checkLockFile0ErrorCode\n"
               "WARNING: Could not lock User prefs.  Unix error code 2.\n")
        self.assertEqual(plan_failures(log), ["An alert has been raised with a risk of at least: Medium"])
        self.assertEqual(plan_failures("Automation plan succeeded!\n"), [])
        self.assertEqual(len(plan_failures("Automation plan failures:\n\tA\n\tB\n")), 2)


class ReachabilityTest(unittest.TestCase):
    """Simula el port-forward: un listener local que deja de escuchar y se relanza en el mismo puerto."""

    def setUp(self):
        self.listener = self.listen(0)
        self.port = self.listener.getsockname()[1]
        self.target = f'http://127.0.0.1:{self.port}'
        self.addCleanup(lambda: self.listener.close())

    @staticmethod
    def listen(port):
        listener = socket.socket()
        listener.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
        listener.bind(('127.0.0.1', port))
        listener.listen(64)
        return listener

    def relaunch(self):
        self.listener.close()
        time.sleep(1.5)
        self.listener = self.listen(self.port)

    def test_pass_with_continuous_connectivity_runs_once(self):
        runs = []
        def run():
            runs.append(1)
            time.sleep(1.2)
            return 'result'
        self.assertEqual(run_while_reachable(self.target, run), 'result')
        self.assertEqual(len(runs), 1)

    def test_pass_that_lost_the_target_is_repeated(self):
        runs = []
        def run():
            runs.append(1)
            if len(runs) == 1:
                self.relaunch()
            return len(runs)
        self.assertEqual(run_while_reachable(self.target, run), 2)

    def test_target_lost_on_every_attempt_fails(self):
        runs = []
        def run():
            runs.append(1)
            self.relaunch()
        with self.assertRaisesRegex(ValueError, 'refused connections during every active scan attempt'):
            run_while_reachable(self.target, run)
        self.assertEqual(len(runs), 2)


if __name__ == '__main__':
    unittest.main()
