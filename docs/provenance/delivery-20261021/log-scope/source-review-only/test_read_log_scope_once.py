from contextlib import ExitStack
import hashlib
import importlib.util
import json
from pathlib import Path
import subprocess
import unittest
from unittest import mock
import uuid

CAMPAIGN = Path(__file__).resolve().parent
SOURCE = CAMPAIGN / 'read_log_scope_once.py'
PLAN = CAMPAIGN.parent / 'r1-log-scope-plan' / 'plan-v1.json'


class FakeClock:
    def __init__(self):
        self.value = 1000.0

    def monotonic(self):
        return self.value

    def time(self):
        return 1792550100.0 + self.value - 1000


class LogScopeTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        with mock.patch.object(subprocess, 'run', side_effect=AssertionError('禁止真实设备子进程')), \
                mock.patch.object(subprocess, 'Popen', side_effect=AssertionError('禁止真实设备子进程')):
            spec = importlib.util.spec_from_file_location('actual_log_scope', SOURCE)
            cls.driver = importlib.util.module_from_spec(spec)
            spec.loader.exec_module(cls.driver)
        cls.plan = json.loads(PLAN.read_text(encoding='utf-8'))

    def setUp(self):
        self.stack = ExitStack()
        self.stack.enter_context(mock.patch.object(subprocess, 'run', side_effect=AssertionError('禁止真实transport')))
        self.stack.enter_context(mock.patch.object(subprocess, 'Popen', side_effect=AssertionError('禁止真实Popen')))
        self.root = CAMPAIGN / 'tests' / 'fixtures' / uuid.uuid4().hex
        self.campaign = self.root / 'tmp/data/delivery-20261021/r1-log-scope-01'
        self.campaign.mkdir(parents=True)
        self.clock = FakeClock()
        self.calls = []
        self.outputs = {}
        self.failure = None
        self.timeout = None
        self.late = None
        self.patch('ROOT', self.root)
        self.patch('CAMPAIGN', self.campaign)
        self.patch('time', self.clock)
        adb = self.root / 'offline-adb.exe'
        adb.write_bytes(b'offline-only')
        self.patch('ADB', str(adb))
        self.patch('ADB_SHA', hashlib.sha256(adb.read_bytes()).hexdigest())
        commands = [[str(adb), *row['argv'][1:]] for row in self.plan['fixedCommands']]
        self.patch('COMMANDS', tuple(commands))
        plan = dict(self.plan, fixedCommands=[dict(row, argv=commands[index]) for index, row in enumerate(self.plan['fixedCommands'])])
        plan_path = self.root / 'fixture-plan.json'
        plan_path.write_text(json.dumps(plan), encoding='utf-8')
        self.patch('PLAN_PATH', plan_path)
        self.patch('PLAN_SHA', hashlib.sha256(plan_path.read_bytes()).hexdigest())
        self.stack.enter_context(mock.patch.object(self.driver, '_transport', side_effect=self.fake_transport))

    def tearDown(self):
        self.stack.close()

    def patch(self, name, value):
        self.stack.enter_context(mock.patch.object(self.driver, name, value))

    def identity(self, epoch):
        stat = '5361 (is.xyz.mpv) ' + ' '.join(['S'] + ['0'] * 18 + ['13219078'] + ['0'] * 8)
        return ('USER\n0\nPID\n5361\nSTAT\n' + stat + '\nUID\nUid:\t10100\t10100\t10100\t10100\n'
                'CMDLINE\nis.xyz.mpv\0\nBOOT_ID\n4c69afd1-16e1-4c18-8509-8c1903427cde\nEPOCH\n' + epoch + '\n').encode()

    def phases(self):
        rows = [('registry_load', 0, 4)]
        for index in range(4):
            rows += [('record_begin', 0, index + 1), ('preparation', 0, 1), ('native_call', 0, 1),
                     ('native_return', 0, 1), ('response', 99, 0)]
        return rows + [('batch_complete', 0, 0)]

    def logs(self, phases):
        return ''.join(f'1792550046.{747000 + index:06d} 5361 5362 I SmbRecovery: phase={phase} code={code} count={count}\n'
                       for index, (phase, code, count) in enumerate(phases)).encode()

    def fake_transport(self, argv, timeout):
        index = len(self.calls)
        self.assertLess(index, 3)
        self.assertTrue((self.campaign / 'meta.json').is_file())
        self.assertEqual(argv[0], self.driver.ADB)
        self.assertEqual(argv[1:], self.plan['fixedCommands'][index]['argv'][1:])
        self.assertEqual(timeout, min(8, 30 - (self.clock.value - 1000)))
        self.calls.append(argv)
        self.clock.value += 8.1 if index == self.late else 0.2
        if index == self.timeout:
            raise subprocess.TimeoutExpired(argv, timeout)
        if index == self.failure:
            return subprocess.CompletedProcess(argv, 7, b'', b'failure')
        data = self.outputs.get(index, self.logs(self.phases()) if index == 1 else self.identity('1792550100.000000000' if index == 0 else '1792550101.000000000'))
        return subprocess.CompletedProcess(argv, 0, data, b'')

    def invoke(self):
        return self.driver.execute_once()

    def test_fixed_three_commands_single_closed_batch_and_consumption(self):
        result = self.invoke()
        self.assertEqual(result['status'], 'AS_OF_LOG_FACTS', result)
        self.assertEqual(result['batchConclusion'], 'LOGGED_SINGLE_BATCH_CLOSED')
        self.assertEqual(result['retainedRecordIndexes'], [1, 2, 3, 4])
        self.assertIsNone(result['originalUpperEpoch'])
        self.assertEqual(result['originalWindow'], 'UNKNOWN')
        self.assertEqual(len(self.calls), 3)
        self.assertEqual(self.invoke()['status'], 'NOT_RUN')
        self.assertEqual(len(self.calls), 3)
        self.assertEqual({path.name for path in self.campaign.iterdir()}, {'meta.json', 'result.json'})
        self.assertNotIn(b'SmbRecovery: phase=', (self.campaign / 'result.json').read_bytes())
        for event in result['events']:
            self.assertEqual(set(event), set(self.plan['outputRules']['eventAllowlist']))

    def test_identity_each_drift_stops_before_logcat_and_post_drift_has_no_conclusion(self):
        valid = self.identity('1792550100.000000000')
        cases = [valid.replace(b'USER\n0', b'USER\n1'), valid.replace(b'PID\n5361', b'PID\n5362'),
                 valid.replace(b'13219078', b'13219079'), valid.replace(b'10100', b'10101', 1),
                 valid.replace(b'CMDLINE\nis.xyz.mpv', b'CMDLINE\nother'),
                 valid.replace(self.driver.BOOT.encode(), b'other')]
        for index, raw in enumerate(cases + [cases[-1]]):
            with self.subTest(index=index):
                if index:
                    self.tearDown()
                    self.setUp()
                self.outputs[2 if index == 6 else 0] = raw
                result = self.invoke()
                self.assertEqual(result['status'], 'UNKNOWN', result)
                self.assertEqual(result['batchConclusion'], 'UNKNOWN')
                self.assertEqual(len(self.calls), 3 if index == 6 else 1)

    def test_nonzero_timeout_and_late_return_stop_at_each_command(self):
        index = 0
        for kind in ['failure', 'timeout', 'late']:
            for command in range(3):
                with self.subTest(kind=kind, command=command):
                    if index:
                        self.tearDown()
                        self.setUp()
                    index += 1
                    setattr(self, kind, command)
                    result = self.invoke()
                    self.assertEqual(result['status'], 'UNKNOWN', result)
                    self.assertEqual(len(self.calls), command + 1)
                    self.assertEqual(self.invoke()['status'], 'NOT_RUN')
                    self.assertEqual(len(self.calls), command + 1)

    def test_total_thirty_seconds_includes_parsing_without_new_window(self):
        original = self.driver._parse_events

        def parse(*args):
            events = original(*args)
            self.clock.value += 30
            return events

        with mock.patch.object(self.driver, '_parse_events', side_effect=parse):
            result = self.invoke()
        self.assertEqual(result['status'], 'UNKNOWN', result)
        self.assertEqual(len(self.calls), 2)
        self.assertEqual(result['errorCode'], 'TOTAL_DEADLINE')

    def test_display_range_classification_keeps_original_upper_unknown(self):
        for index, last_epoch in enumerate(['1792550100.500000', '1792550101.001000']):
            with self.subTest(last_epoch=last_epoch):
                if index:
                    self.tearDown()
                    self.setUp()
                self.outputs[1] = (f'1792550046.746829 5361 5362 I SmbRecovery: phase=registry_load code=0 count=4\n'
                                   f'{last_epoch} 5361 5362 I SmbRecovery: phase=record_begin code=0 count=1\n').encode()
                result = self.invoke()
                self.assertEqual(result['status'], 'UNKNOWN', result)
                self.assertIn('DISPLAY_EPOCH_BEFORE_ORIGINAL_LOWER', result['events'][0]['rangeClassification'])
                self.assertIn('AT_OR_BEFORE_NEW_PRE_EPOCH', result['events'][0]['rangeClassification'])
                self.assertIn('AFTER_NEW_POST_EPOCH' if index else 'AFTER_NEW_PRE_BEFORE_OR_AT_NEW_POST', result['events'][1]['rangeClassification'])
                self.assertIsNone(result['originalUpperEpoch'])
                self.assertEqual(result['originalUpperRelation'], 'ORIGINAL_UPPER_RELATION_UNKNOWN')

    def test_illegal_pid_phase_code_empty_truncated_or_oversized_log_stops_without_post(self):
        valid = self.logs(self.phases())
        cases = [valid.replace(b' 5361 ', b' 5362 '), valid.replace(b'phase=response', b'phase=unknown'),
                 valid.replace(b'code=99', b'code=123'), b'', valid[:-5], b'x' * 65537]
        for index, raw in enumerate(cases):
            with self.subTest(index=index):
                if index:
                    self.tearDown()
                    self.setUp()
                self.outputs[1] = raw
                result = self.invoke()
                self.assertEqual(result['status'], 'UNKNOWN', result)
                self.assertEqual(result['batchConclusion'], 'UNKNOWN')
                self.assertEqual(len(self.calls), 2)

    def test_missing_batch_start_native_return_or_new_batch_cannot_close(self):
        phases = self.phases()
        cases = [phases[1:], [row for row in phases if row[0] != 'native_return'], phases + phases]
        for index, rows in enumerate(cases):
            with self.subTest(index=index):
                if index:
                    self.tearDown()
                    self.setUp()
                self.outputs[1] = self.logs(rows)
                result = self.invoke()
                self.assertEqual(result['status'], 'UNKNOWN', result)
                self.assertEqual(result['batchConclusion'], 'UNKNOWN')
                self.assertEqual(len(self.calls), 3)

    def test_identity_raw_is_cleared_after_validation(self):
        raw = bytearray(self.identity('1792550100.000000000'))
        self.assertEqual(self.driver._identity(raw), '1792550100.000000000')
        self.assertEqual(raw, bytearray())


if __name__ == '__main__':
    unittest.main(verbosity=2)
