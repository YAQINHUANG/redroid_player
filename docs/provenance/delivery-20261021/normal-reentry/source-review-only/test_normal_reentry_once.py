import concurrent.futures
from contextlib import ExitStack
import hashlib
import hmac
import importlib.util
import json
from pathlib import Path
import re
import shlex
import subprocess
import struct
import threading
import unittest
from unittest import mock
import uuid

CAMPAIGN = Path(__file__).resolve().parent
ROOT = CAMPAIGN.parents[3]
OLD_TEST = ROOT / 'tmp/data/delivery-20261020/r1-normal-boot-observation-01/preparation/test_one_shot_launcher.py'
PYTHON = Path('C:/Users/huang/AppData/Local/Programs/Python/Python313/python.exe')


def load_module(name, path):
    with mock.patch.object(subprocess, 'run', side_effect=AssertionError('禁止真实子进程')), \
            mock.patch.object(subprocess, 'Popen', side_effect=AssertionError('禁止真实子进程')):
        spec = importlib.util.spec_from_file_location(name, path)
        module = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(module)
        return module


old_tests = load_module('original_launcher_tests', OLD_TEST)
old_tests.PREPARATION = CAMPAIGN / 'tests' / 'old-launcher-regression'
phase_tests = load_module('original_registry_fixture', ROOT / 'tmp/data/delivery-20261020/r1-phase-two-01/test_phase_two_once.py')


def registry_subset(indices):
    raw, key, _ = phase_tests.synthetic_registry()
    records = [bytes(raw[11 + index * 135:11 + (index + 1) * 135]) for index in indices]
    payload = struct.pack('>H', len(records)) + b''.join(records)
    signed = b'SMR1\x01' + struct.pack('>I', len(payload)) + payload
    return bytearray(signed + hmac.new(key, signed, hashlib.sha256).digest()), key


class FakeClock:
    def __init__(self, value=1000):
        self.value = value
        self.wall_offset = 0

    def monotonic(self):
        return self.value

    def time(self):
        return 1792488000 + self.value + self.wall_offset

    def sleep(self, seconds):
        self.value += seconds


class OriginalLauncherRegression(old_tests.OneShotLauncherTests):
    def setUp(self):
        super().setUp()
        self.patch('PYTHON_EXECUTABLE', PYTHON)


class OriginalGapRedTests(unittest.TestCase):
    setUpClass = classmethod(old_tests.OneShotLauncherTests.setUpClass.__func__)
    tearDown = old_tests.OneShotLauncherTests.tearDown
    patch = old_tests.OneShotLauncherTests.patch
    write_admission = old_tests.OneShotLauncherTests.write_admission
    invoke = old_tests.OneShotLauncherTests.invoke
    fake_run = old_tests.OneShotLauncherTests.fake_run

    def setUp(self):
        old_tests.OneShotLauncherTests.setUp(self)
        self.patch('PYTHON_EXECUTABLE', PYTHON)
        self.clock = FakeClock()
        self.patch('time', self.clock)
        patch = mock.patch.object(old_tests, 'time', self.clock)
        patch.start()
        self.patches.append(patch)

    def prepare_receipts(self, age, window_age=None):
        receipt = {'category': 'device_state', 'startedMonotonic': self.clock.value - age,
                   'endedMonotonic': self.clock.value - age + 0.1,
                   'exitCode': 0, 'stdoutSha256': hashlib.sha256(b'device\n').hexdigest()}
        evidence = self.preparation / 'actual-preflight-receipts.json'
        evidence.write_text(json.dumps({'observationStartedMonotonic': self.clock.value - (window_age or age),
                                        'completedAtEpochSeconds': self.clock.time(),
                                        'receipts': [receipt]}), encoding='utf-8')
        self.admission.update(preflightCompletedAtEpochSeconds=self.clock.time(),
                              expiresAtEpochSeconds=self.clock.time() + 60,
                              preflightEvidenceSha256=old_tests.digest(evidence))
        self.write_admission()

    def test_red_fresh_summary_does_not_refresh_oldest_receipt(self):
        self.prepare_receipts(61)
        result = self.invoke()
        self.assertEqual(result['status'], 'NOT_RUN', result)
        self.assertEqual(self.calls, [])

    def test_red_preflight_elapsed_counts_in_single_180_second_window(self):
        self.prepare_receipts(1, window_age=181)
        result = self.invoke()
        self.assertEqual(result['status'], 'NOT_RUN', result)
        self.assertEqual(self.calls, [])


class ReentryTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.driver = load_module('actual_normal_reentry', CAMPAIGN / 'normal_reentry_once.py')
        cls.original_fixed = cls.driver._fixed_inputs()

    def setUp(self):
        self.stack = ExitStack()
        self.stack.enter_context(mock.patch.object(subprocess, 'run', side_effect=AssertionError('禁止真实transport')))
        self.stack.enter_context(mock.patch.object(subprocess, 'Popen', side_effect=AssertionError('禁止真实Popen')))
        self.root = CAMPAIGN / 'tests' / 'fixtures' / (self._testMethodName + '-' + uuid.uuid4().hex)
        self.root.mkdir(parents=True)
        self.campaign = self.root / 'campaign'
        self.campaign.mkdir()
        self.clock = FakeClock()
        self.calls = []
        self.duration = 0.1
        self.delay = {}
        self.failure_category = None
        self.timeout = None
        self.mutations = {}
        self.block = None
        self.entered = threading.Event()
        self.release = threading.Event()
        self.raw, self.key, self.record_hashes = phase_tests.synthetic_registry()
        self.post_raw = self.raw.copy()
        self.cleared = 0
        self.wall_rollback = None
        self.before_return = None
        self.package_fixture = None
        self.patch('PROJECT_ROOT', self.root)
        self.patch('CAMPAIGN', self.campaign)
        self.patch('CAMPAIGN_RELATIVE', 'campaign')
        self.patch('time', self.clock)
        self.patch('EXPECTED_REGISTRY_SHA', hashlib.sha256(self.raw).hexdigest())
        self.patch('EXPECTED_RECORD_SHAS', self.record_hashes)
        self.patch('ANDROID_ID_SHA', hashlib.sha256(b'0123456789abcdef').hexdigest())
        self.config = b'x' * 939
        self.patch('EXPECTED_CONFIG_SHA', hashlib.sha256(self.config).hexdigest())
        source = self.campaign / 'normal_reentry_once.py'
        source.write_bytes(b'offline-bound-controller')
        self.patch('DRIVER_PATH', source)
        self.patch('SOURCE_PATHS', ('campaign/normal_reentry_once.py',))
        self.patch('FROZEN_INPUTS', ())
        adb = self.root / 'offline-adb.exe'
        adb.write_bytes(b'offline-adb-no-execution')
        self.patch('ADB', str(adb))
        self.patch('ADB_SHA', hashlib.sha256(adb.read_bytes()).hexdigest())
        self.patch('PYTHON_EXECUTABLE', PYTHON)
        review = self.campaign / 'independent-code-review.json'
        self.patch('REVIEW_PATH', review)
        sources = {'campaign/normal_reentry_once.py': hashlib.sha256(source.read_bytes()).hexdigest()}
        review.write_text(json.dumps({'criticalCount': 0, 'requiredCount': 0, 'sourceSha256': sources,
                                     'interpreterSha256': self.driver.PYTHON_SHA.lower(),
                                     'adbSha256': self.driver.ADB_SHA}), encoding='utf-8')
        self.admission_path = self.campaign / 'admission.json'
        self.admission = {'schemaVersion': 1, 'freezeReference': self.driver.FREEZE_REFERENCE,
                          'campaignDirectory': 'campaign', 'rootExecutionApproved': True,
                          'deviceExecutionApproved': True, 'offlineTestsPassed': True,
                          'sourceSha256': sources, 'independentReviewSha256': hashlib.sha256(review.read_bytes()).hexdigest(),
                          'interpreterSha256': self.driver.PYTHON_SHA.lower(), 'adbSha256': self.driver.ADB_SHA,
                          'fixedInputsSha256': hashlib.sha256(self.driver._canonical(self.driver._fixed_inputs())).hexdigest()}
        self.write_admission()
        original_query = self.driver._Window.query

        def query(window, category, *args, **kwargs):
            self.current_category = category
            return original_query(window, category, *args, **kwargs)

        self.stack.enter_context(mock.patch.object(self.driver._Window, 'query', query))
        self.stack.enter_context(mock.patch.object(self.driver, '_transport', side_effect=self.fake_transport))

    def patch(self, name, value):
        self.stack.enter_context(mock.patch.object(self.driver, name, value))

    def metadata(self, inode, data):
        return f'2050 {inode} {len(data)} 100 100 81a4\n{hashlib.sha256(data).hexdigest()}  fixture\n'.encode()

    def write_admission(self):
        self.admission_path.write_text(json.dumps(self.admission), encoding='utf-8')
        self.admission_sha = hashlib.sha256(self.admission_path.read_bytes()).hexdigest()

    def invoke(self):
        return self.driver.execute_once(self.admission_path, self.admission_sha)

    def closed_phases(self):
        phases = [('registry_load', 0, 4)]
        for index in range(4):
            phases += [('record_begin', 0, index + 1), ('preparation', 0, 1), ('native_call', 0, 1),
                       ('native_return', 0, 1), ('response', 0 if index < self.cleared else 99, 0)]
            if index < self.cleared:
                phases += [('cleanup_remove', 0, 1), ('cleanup_confirmed', 0, 1)]
        return phases + [('batch_complete', 0, self.cleared)]

    def expected_tail(self, category):
        if category == 'launch':
            return ['shell', 'am', 'start', '-W', '--user', '0', '-a', 'android.intent.action.MAIN',
                    '-c', 'android.intent.category.LAUNCHER', '-n', 'is.xyz.mpv/.home.HomeActivity']
        stem = category.split('_', 1)[1]
        simple = {'state': ['get-state'], 'user': ['shell', 'am', 'get-current-user'],
                  'android_id': ['shell', 'settings', '--user', '0', 'get', 'secure', 'android_id'],
                  'boot': ['shell', 'cat', '/proc/sys/kernel/random/boot_id'],
                  'package_path': ['shell', 'pm', 'path', '--user', '0', 'is.xyz.mpv'],
                  'epoch': ['shell', 'date', '+%s.%N'], 'pid': ['shell', 'pidof', 'is.xyz.mpv'],
                  'logs': ['shell', 'logcat', '-d', '-v', 'epoch', '--pid=60000', '-T',
                           '1792489000.000000000', 'SmbRecovery:I', '*:S']}
        if stem in simple:
            return simple[stem]
        fact = lambda path: "stat -c '%d %i %s %Y %Z %f' " + shlex.quote(path) + ' && sha256sum ' + shlex.quote(path)
        if stem == 'package':
            command = "dumpsys package is.xyz.mpv | grep -E '^[[:space:]]*(userId=|codePath=|versionCode=)'"
        elif stem == 'apk':
            command = fact('/data/app/fixture/base.apk')
        elif stem in ['local_meta', 'local_meta_after']:
            command = ' && '.join(fact(path) for path in self.driver.LOCAL_PATHS)
        elif stem.startswith(('registry_', 'key_')):
            command = 'head -c ' + ('584 ' if stem.startswith('registry_') else '33 ') + shlex.quote(self.driver.LOCAL_PATHS[0 if stem.startswith('registry_') else 1])
        elif stem == 'process':
            pid = self.observed_pid(category)
            command = ("printf 'STAT\\n'; cat /proc/" + pid + "/stat; printf '\\nUID\\n'; grep '^Uid:' /proc/" + pid + "/status; "
                       "printf '\\nCMDLINE\\n'; cat /proc/" + pid + "/cmdline; printf '\\nBOOT_ID\\n'; cat /proc/sys/kernel/random/boot_id")
        else:
            raise AssertionError('未约定命令 ' + category)
        return ['exec-out', 'su', '0', 'sh', '-o', 'pipefail', '-c', command]

    def observed_pid(self, category):
        stage = category.split('_', 1)[0]
        return self.mutations.get(stage + '_pid', (0, b'60000\n'))[1].decode().strip()

    def fake_transport(self, argv, timeout):
        category = self.current_category
        self.assertTrue((self.campaign / 'attempt-consumed.json').is_file())
        self.assertEqual(argv, [self.driver.ADB, '-s', '100.89.227.112:5556', *self.expected_tail(category)])
        if argv[3] == 'exec-out':
            remote_command = argv[4] + ''.join(' ' + shlex.quote(token) for token in argv[5:])
            remote_tokens = shlex.split(remote_command)
            self.assertEqual(remote_tokens[:6], ['su', '0', 'sh', '-o', 'pipefail', '-c'])
            self.assertEqual(len(remote_tokens), 7)
            self.assertEqual(remote_tokens[6], self.expected_tail(category)[-1])
        self.assertGreater(timeout, 0)
        self.assertLessEqual(timeout, 60 if category == 'launch' else 15)
        remaining = 180 - (self.clock.value - 1000)
        self.assertAlmostEqual(timeout, min(60, remaining - 30) if category == 'launch' else min(15, remaining))
        self.calls.append(category)
        if self.block == category:
            self.entered.set()
            self.assertTrue(self.release.wait(5))
        self.clock.value += self.duration + self.delay.get(category, 0)
        if category == self.wall_rollback:
            self.clock.wall_offset -= 100000
        if self.before_return is not None:
            self.before_return(category)
        if category == self.timeout:
            raise subprocess.TimeoutExpired(argv, timeout)
        if category == self.failure_category:
            return subprocess.CompletedProcess(argv, 7, b'', b'failure')
        if category in self.mutations:
            value = self.mutations[category]
            return subprocess.CompletedProcess(argv, value[0], value[1], b'')
        if category == 'launch':
            data = b'Status: ok\n'
        else:
            stem = category.split('_', 1)[1]
            raw = self.post_raw if category.startswith('post_') else self.raw
            values = {'state': b'device\n', 'user': b'0\n', 'android_id': b'0123456789abcdef\n',
                      'boot': self.driver.EXPECTED_BOOT.encode() + b'\n',
                      'package_path': b'package:/data/app/fixture/base.apk\n',
                      'package': b'userId=10100\ncodePath=/data/app/fixture\nversionCode=8046\n',
                      'apk': f'2050 201 {self.driver.APK_BYTES} 100 100 81a4\n{self.driver.APK_SHA}  fixture\n'.encode(),
                      'local_meta': self.metadata(301, raw) + self.metadata(302, self.key) + self.metadata(303, b'') + self.metadata(304, self.config),
                      'registry_a': bytes(raw), 'registry_b': bytes(raw), 'key_a': bytes(self.key), 'key_b': bytes(self.key),
                      'pid': b'60000\n', 'process': self.process(pid=self.observed_pid(category)), 'logs': self.log_events(self.closed_phases()),
                      'epoch': b'1792489000.000000000\n' if category.startswith('pre_') else b'1792489050.000000000\n'}
            values['local_meta_after'] = values['local_meta']
            if category == 'pre_pid':
                return subprocess.CompletedProcess(argv, 1, b'', b'')
            data = values[stem]
            if stem == 'package':
                source = self.package_fixture if self.package_fixture is not None else data
                # 模拟固定grep保留全部匹配完整行，不预先去重或替被测入口裁决。
                data = b''.join(line for line in source.splitlines(keepends=True)
                                if re.match(rb'^[\t ]*(userId=|codePath=|versionCode=)', line))
        return subprocess.CompletedProcess(argv, 0, data, b'')

    def assert_stopped(self, launcher_count=0):
        result = self.invoke()
        self.assertEqual(result['status'], 'UNKNOWN', result)
        self.assertEqual(self.calls.count('launch'), launcher_count)
        count = len(self.calls)
        self.assertEqual(self.invoke()['status'], 'NOT_RUN')
        self.assertEqual(len(self.calls), count)
        return result

    def test_combined_success_and_repeat_stays_consumed(self):
        result = self.invoke()
        self.assertEqual(result['status'], 'BOUNDED_OBSERVATION_COMPLETE', result)
        self.assertEqual(result['currentProcess']['pid'], '60000')
        self.assertEqual(result['postLocal']['registryRecordCount'], 4)
        self.assertEqual(self.calls.count('launch'), 1)
        self.assertEqual(self.calls.count('post0_logs'), 1)
        self.assertEqual(self.calls.count('post1_logs'), 1)
        self.assertEqual(self.invoke()['status'], 'NOT_RUN')

    def test_default_identity_and_original_four_match_frozen_plan(self):
        plan = json.loads((ROOT / 'tmp/data/delivery-20261021/r1-normal-reentry-plan/plan-v2.json').read_text(encoding='utf-8'))
        facts = plan['currentFacts']
        for actual, expected in [('endpoint', 'endpointCandidate'), ('package', 'expectedPackage'),
                                 ('uid', 'expectedUid'), ('boot', 'expectedBoot'),
                                 ('androidIdSha256', 'expectedAndroidIdSha256'), ('apkBytes', 'expectedApkBytes'),
                                 ('apkSha256', 'expectedApkSha256'), ('registrySha256', 'expectedRegistrySha256'),
                                 ('recordSha256', 'expectedRecordSha256InOrder'), ('configSha256', 'expectedConfigSha256')]:
            with self.subTest(field=actual):
                value = self.original_fixed[actual]
                self.assertEqual(value.lower() if isinstance(value, str) else value,
                                 facts[expected].lower() if isinstance(facts[expected], str) else facts[expected])
        self.assertEqual(self.original_fixed['launchBudget'], 1)
        self.assertEqual(self.original_fixed['totalSeconds'], 180)
        self.assertEqual(self.original_fixed['maxFactAgeSeconds'], 60)

    def test_r01_realistic_package_output_keeps_pre_and_post_under_same_cap(self):
        fields = b'  userId=10100\n  codePath=/data/app/fixture\n  versionCode=8046 minSdk=26 targetSdk=35\n'
        background = b'  unrelatedBackgroundInformation=' + b'x' * (40419 - len(fields) - 34) + b'\n'
        self.package_fixture = fields + background
        self.assertEqual(len(self.package_fixture), 40419)
        result = self.invoke()
        self.assertEqual(result['status'], 'BOUNDED_OBSERVATION_COMPLETE', result)
        self.assertEqual(self.calls.count('pre_package'), 1)
        self.assertEqual(self.calls.count('post_package'), 1)
        self.assertLessEqual(sum(row['stdoutBytes'] + row['stderrBytes'] for row in result['receipts']), 65536)

    def test_r02_hmac_valid_wrong_remaining_members_do_not_match_cleared_records(self):
        self.cleared = 2
        self.post_raw, unused = registry_subset([0, 1])
        unused[:] = b'\0' * len(unused)
        result = self.assert_stopped(1)
        self.assertEqual(result['errorCode'], 'RECOVERY_REGISTRY_DISAGREES')

    def test_r02_correct_remaining_original_third_and_fourth_pass(self):
        self.cleared = 2
        self.post_raw, unused = registry_subset([2, 3])
        unused[:] = b'\0' * len(unused)
        result = self.invoke()
        self.assertEqual(result['status'], 'BOUNDED_OBSERVATION_COMPLETE', result)
        self.assertEqual(result['postLocal']['recordSha256'], self.record_hashes[2:])

    def test_r01_remote_filter_keeps_duplicate_or_invalid_matching_fields_for_rejection(self):
        fields = b'userId=10100\ncodePath=/data/app/fixture\nversionCode=8046 minSdk=26 targetSdk=35\n'
        cases = [fields + b'userId=10100\n', fields + b'codePath=/data/app/fixture\n',
                 fields + b'versionCode=8046\n', fields.replace(b'userId=10100\n', b''),
                 fields.replace(b'userId=10100', b'userId=invalid')]
        for index, source in enumerate(cases):
            with self.subTest(index=index):
                if index:
                    self.tearDown()
                    self.setUp()
                self.package_fixture = source
                self.assert_stopped()
                self.assertEqual(self.calls[-1], 'pre_package')

    def test_remote_shell_c_has_one_complete_script_after_adb_join(self):
        script = "printf 'STAT\\n'; cat '/proc/60000/stat'; printf '\\nUID\\n'; grep '^Uid:' /proc/60000/status"
        tail = self.driver._shell(script)
        self.assertEqual(tail[0], 'exec-out')
        remote_command = tail[1] + ''.join(' ' + shlex.quote(token) for token in tail[2:])
        self.assertEqual(shlex.split(remote_command), ['su', '0', 'sh', '-o', 'pipefail', '-c', script])

    def test_consumption_concurrency_and_corrupt_lock_never_reissues(self):
        self.block = 'pre_state'
        with concurrent.futures.ThreadPoolExecutor(max_workers=2) as pool:
            first = pool.submit(self.invoke)
            self.assertTrue(self.entered.wait(5))
            second = pool.submit(self.invoke)
            self.assertEqual(second.result(timeout=5)['status'], 'NOT_RUN')
            self.release.set()
            self.assertEqual(first.result(timeout=5)['status'], 'BOUNDED_OBSERVATION_COMPLETE')
        self.assertEqual(self.calls.count('launch'), 1)
        self.tearDown()
        self.setUp()
        (self.campaign / 'attempt-consumed.json').write_bytes(b'corrupt')
        self.assertEqual(self.invoke()['status'], 'NOT_RUN')
        self.assertEqual(self.calls, [])

    def test_admission_source_review_cli_and_path_mismatch_refuse_before_reads(self):
        cases = ['hash', 'source', 'review', 'cli', 'path', 'endpoint', 'package', 'schema', 'approval', 'extra']
        for index, case in enumerate(cases):
            with self.subTest(case=case):
                if index:
                    self.tearDown()
                    self.setUp()
                if case == 'hash':
                    self.admission_sha = '0' * 64
                elif case == 'source':
                    self.driver.DRIVER_PATH.write_bytes(b'changed')
                elif case == 'review':
                    self.driver.REVIEW_PATH.write_text('{}', encoding='utf-8')
                elif case == 'cli':
                    Path(self.driver.ADB).write_bytes(b'changed')
                elif case == 'path':
                    self.admission_path = self.root / 'wrong-admission.json'
                elif case == 'endpoint':
                    self.patch('SERIAL', '192.168.192.159:5555')
                elif case == 'package':
                    self.patch('PACKAGE', 'other.package')
                else:
                    self.admission['schemaVersion' if case == 'schema' else 'deviceExecutionApproved' if case == 'approval' else 'unexpected'] = False
                    self.write_admission()
                result = self.invoke()
                self.assertEqual(result['status'], 'NOT_RUN', result)
                self.assertEqual(self.calls, [])
                self.assertFalse((self.campaign / 'attempt-consumed.json').exists())

    def test_each_pre_identity_or_missing_fact_stops_without_launcher(self):
        failures = {'pre_state': b'', 'pre_user': b'1\n', 'pre_android_id': b'ffffffffffffffff\n',
                    'pre_boot': b'other\n', 'pre_package_path': b'package:/other/base.apk\n',
                    'pre_package': b'userId=10101\ncodePath=/data/app/fixture\nversionCode=8046\n',
                    'pre_apk': b'', 'pre_local_meta': b'', 'pre_registry_a': b'', 'pre_key_a': b'',
                    'pre_registry_b': b'', 'pre_key_b': b'', 'pre_local_meta_after': b'',
                    'pre_epoch': b'1792489000\n', 'pre_pid': b'60000 60001\n'}
        for index, (category, data) in enumerate(failures.items()):
            with self.subTest(category=category):
                if index:
                    self.tearDown()
                    self.setUp()
                self.mutations[category] = (0, data)
                self.assert_stopped()
                self.assertEqual(self.calls[-1], category)

    def test_existing_process_is_observed_without_launch_or_logs(self):
        self.mutations['pre_pid'] = (0, b'60000\n')
        result = self.assert_stopped()
        self.assertEqual(result['errorCode'], 'NO_LAUNCH_EXISTING_PROCESS')
        self.assertEqual(self.calls[-1], 'existing_process')
        self.assertFalse(any('logs' in category for category in self.calls))

    def test_oldest_receipt_age_and_total_pre_elapsed_stop_before_launch(self):
        for index, duration in enumerate([4.1, 12.1]):
            with self.subTest(duration=duration):
                if index:
                    self.tearDown()
                    self.setUp()
                self.duration = duration
                result = self.assert_stopped()
                self.assertEqual(result['errorCode'], 'PREFLIGHT_FACT_STALE' if index == 0 else 'COMMAND_LATE')

    def test_future_or_negative_receipt_times_cannot_be_refreshed_by_summary(self):
        window = self.driver._Window()
        self.clock.value += 10
        for start, end in [(-1, 0), (11, 12), (5, 4)]:
            receipt = {'completedAtEpochSeconds': self.clock.time(), 'receipts': [
                {'factsValidated': True, 'startedMonotonicOffsetSeconds': start, 'endedMonotonicOffsetSeconds': end}]}
            with self.subTest(start=start, end=end), self.assertRaises(self.driver.ObservationStopped):
                self.driver._validate_pre_receipt(receipt, window)

    def test_new_actual_pre_guard_rejects_both_precise_historical_red_conditions(self):
        for elapsed, receipt_start, expected in [(61, 0, 'PREFLIGHT_FACT_STALE'),
                                                 (181, 180, 'OBSERVATION_DEADLINE')]:
            with self.subTest(elapsed=elapsed, receipt_start=receipt_start):
                self.clock.value = 1000
                window = self.driver._Window()
                self.clock.value += elapsed
                receipt = {'completedAtEpochSeconds': self.clock.time(), 'receipts': [
                    {'factsValidated': True, 'startedMonotonicOffsetSeconds': receipt_start,
                     'endedMonotonicOffsetSeconds': receipt_start + 0.1}]}
                with self.assertRaisesRegex(self.driver.ObservationStopped, '^' + expected + '$'):
                    self.driver._validate_pre_receipt(receipt, window)
        self.assertEqual(self.calls, [])

    def test_wall_clock_rollback_does_not_extend_monotonic_budget(self):
        self.wall_rollback = 'pre_epoch'
        self.assertEqual(self.invoke()['status'], 'BOUNDED_OBSERVATION_COMPLETE')

    def test_command_failure_timeout_and_late_return_are_first_error(self):
        cases = [('fail', 'pre_key_a', 0), ('fail', 'launch', 1), ('timeout', 'launch', 1),
                 ('timeout', 'post0_logs', 1), ('delay', 'launch', 1), ('delay', 'post0_epoch', 1)]
        for index, (kind, category, count) in enumerate(cases):
            with self.subTest(kind=kind, category=category):
                if index:
                    self.tearDown()
                    self.setUp()
                if kind == 'delay':
                    self.delay[category] = 61
                else:
                    setattr(self, 'failure_category' if kind == 'fail' else kind, category)
                self.assert_stopped(count)
                self.assertEqual(self.calls[-1], category)

    def test_launcher_without_success_marker_never_issues_post_observation(self):
        self.mutations['launch'] = (0, b'Status: failed\n')
        result = self.assert_stopped(1)
        self.assertEqual(result['errorCode'], 'NORMAL_LAUNCH_UNCONFIRMED')
        self.assertEqual(self.calls[-1], 'launch')

    def test_result_persistence_failure_does_not_release_attempt(self):
        original = self.driver._write_json

        def write(path, value):
            if path.name == 'result.json':
                raise OSError('离线结果写入失败')
            original(path, value)

        with mock.patch.object(self.driver, '_write_json', side_effect=write):
            result = self.assert_stopped(1)
        self.assertEqual(result['errorCode'], 'RESULT_WRITE_FAILED')
        self.assertTrue((self.campaign / 'attempt-consumed.json').is_file())

    def test_post_process_identity_drift_never_follows_new_process(self):
        cases = [('post0_pid', b''), ('post0_pid', b'60000 60001\n'),
                 ('post1_pid', b'60001\n'),
                 ('post0_process', self.process(uid='10101')),
                 ('post1_process', self.process(ticks='7000001')),
                 ('post1_process', self.process(cmdline='other')),
                 ('final_process', self.process().replace(self.driver.EXPECTED_BOOT.encode(), b'other'))]
        for index, (category, data) in enumerate(cases):
            with self.subTest(category=category):
                if index:
                    self.tearDown()
                    self.setUp()
                self.mutations[category] = (0, data)
                self.assert_stopped(1)
                self.assertEqual(self.calls[-1], 'post1_process' if category == 'post1_pid' else category)

    def test_pre_and_post_metadata_or_hmac_drift_stops_at_validation_boundary(self):
        base = self.metadata(301, self.raw) + self.metadata(302, self.key) + self.metadata(303, b'') + self.metadata(304, self.config)
        cases = [('pre_local_meta', base.replace(hashlib.sha256(self.config).hexdigest().encode(), b'0' * 64)),
                 ('pre_local_meta_after', base.replace(b'2050 303 ', b'2050 999 ')),
                 ('post_local_meta', base.replace(b'2050 302 ', b'2050 999 ')),
                 ('post_local_meta', base.replace(b'2050 303 ', b'2050 999 ')),
                 ('post_local_meta', base.replace(hashlib.sha256(self.config).hexdigest().encode(), b'0' * 64)),
                 ('pre_apk', f'2050 201 {self.driver.APK_BYTES} 100 100 81a4\n'.encode() + b'0' * 64 + b'  fixture\n'),
                 ('post_package_path', b'package:/data/app/changed/base.apk\n')]
        for index, (category, data) in enumerate(cases):
            with self.subTest(category=category, index=index):
                if index:
                    self.tearDown()
                    self.setUp()
                self.mutations[category] = (0, data)
                self.assert_stopped(1 if category.startswith('post_') else 0)

    def test_bad_pre_hmac_and_nonoriginal_order_never_launch(self):
        for index, case in enumerate(['hmac', 'reordered', 'three', 'key_drift', 'raw_drift']):
            with self.subTest(case=case):
                if index:
                    self.tearDown()
                    self.setUp()
                if case == 'hmac':
                    self.raw[-1] ^= 1
                elif case == 'key_drift':
                    self.mutations['pre_key_b'] = (0, bytes([9] * 32))
                elif case == 'raw_drift':
                    changed = self.raw.copy()
                    changed[-1] ^= 1
                    self.mutations['pre_registry_b'] = (0, bytes(changed))
                else:
                    self.raw, unused = registry_subset([1, 0, 2, 3] if case == 'reordered' else [0, 1, 2])
                    unused[:] = b'\0' * len(unused)
                self.assert_stopped()

    def test_admission_or_source_drift_after_pre_never_launches(self):
        for index, name in enumerate(['admission', 'source']):
            with self.subTest(name=name):
                if index:
                    self.tearDown()
                    self.setUp()

                def change(category):
                    if category == 'pre_pid':
                        path = self.admission_path if name == 'admission' else self.driver.DRIVER_PATH
                        path.write_bytes(path.read_bytes() + b'\n')

                self.before_return = change
                self.assert_stopped()
                self.assertEqual(self.calls[-1], 'pre_pid')

    def test_pre_receipt_readback_tamper_stops_before_launcher(self):
        original = self.driver._write_json

        def write(path, value):
            original(path, value)
            if path.name == 'pre-receipt.json':
                path.write_text('{}', encoding='utf-8')

        with mock.patch.object(self.driver, '_write_json', side_effect=write):
            result = self.assert_stopped()
        self.assertEqual(result['errorCode'], 'PREFLIGHT_RECEIPT_READBACK')

    def test_cli_missing_or_extra_parameters_refuses_without_transport(self):
        for arguments in [['normal_reentry_once.py'], ['normal_reentry_once.py', 'admission.json', 'sha', 'extra']]:
            with self.subTest(arguments=arguments), mock.patch.object(self.driver.sys, 'argv', arguments), \
                    self.assertRaises(self.driver.ObservationStopped):
                self.driver.main()
        self.assertEqual(self.calls, [])

    def test_logs_require_one_closed_batch_current_pid_and_decimal_epoch(self):
        valid = self.log_events(self.closed_phases())
        bad = [b'', valid.replace(b' 60000 ', b' 60002 '),
               valid.replace(b'1792489000.', b'1792488999.'),
               valid.replace(b'1792489000.', b'1792489051.'),
               valid.replace(b'batch_complete', b'batch_aborted'),
               valid[:valid.rfind(b'\n', 0, len(valid) - 1) + 1],
               valid + self.log_events([('registry_load', 0, 4)]),
               valid.replace(b'phase=native_return', b'phase=unknown'),
               valid.replace(b'code=99', b'code=123'), valid + b'invalid\n']
        for index, raw in enumerate(bad):
            with self.subTest(index=index):
                if index:
                    self.tearDown()
                    self.setUp()
                self.mutations['post0_logs'] = (0, raw)
                self.assert_stopped(1)
                self.assertEqual(self.calls[-1], 'post0_logs')

    def test_second_log_group_cannot_add_late_call_or_new_batch(self):
        self.mutations['post1_logs'] = (0, self.log_events(self.closed_phases()) + self.log_events([('native_call', 0, 1)]))
        self.assert_stopped(1)
        self.assertEqual(self.calls[-1], 'post1_logs')

    def test_trusted_post_zero_to_three_is_real_hmac_ordered_original_subset(self):
        for count in range(4):
            with self.subTest(count=count):
                if count:
                    self.tearDown()
                    self.setUp()
                self.cleared = 4 - count
                self.post_raw, unused_key = registry_subset(range(self.cleared, 4))
                unused_key[:] = b'\0' * len(unused_key)
                result = self.invoke()
                self.assertEqual(result['status'], 'BOUNDED_OBSERVATION_COMPLETE', result)
                facts = result['postLocal']
                self.assertEqual(facts['registryRecordCount'], count)
                self.assertEqual(facts['recordSha256'], self.record_hashes[self.cleared:])
                self.assertTrue(facts['hmacSchemaStable'])
                self.assertFalse(facts['trustedRetainedSnapshot'])

    def test_missing_bad_hmac_reordered_post_registry_is_not_empty_or_trusted(self):
        for index, case in enumerate(['missing', 'hmac', 'reordered']):
            with self.subTest(case=case):
                if index:
                    self.tearDown()
                    self.setUp()
                if case == 'missing':
                    self.post_raw = bytearray()
                elif case == 'hmac':
                    self.post_raw[-1] ^= 1
                else:
                    self.post_raw, unused = registry_subset([1, 0])
                    unused[:] = b'\0' * len(unused)
                self.assert_stopped(1)

    def test_aggregate_output_limit_is_not_truncated_into_success(self):
        self.mutations['post0_logs'] = (0, b'x' * 65537)
        result = self.assert_stopped(1)
        self.assertEqual(result['errorCode'], 'COMMAND_OUTPUT_LIMIT')

    def test_sensitive_raw_buffers_do_not_appear_in_persisted_result(self):
        result = self.invoke()
        self.assertEqual(result['status'], 'BOUNDED_OBSERVATION_COMPLETE')
        persisted = (self.campaign / 'result.json').read_bytes()
        self.assertNotIn(bytes(self.key), persisted)
        self.assertNotIn(bytes(self.raw), persisted)
        self.assertNotIn(self.config, persisted)
        self.assertNotIn(b'SmbRecovery: phase=', persisted)

    def test_production_transport_specifies_shell_false_and_has_no_fallback(self):
        argv = ['offline-adb', '-s', '100.89.227.112:5556', 'get-state']
        with mock.patch.object(subprocess, 'run', return_value=subprocess.CompletedProcess(argv, 0, b'device\n', b'')) as run:
            # 用未打补丁的新模块实际函数，仍然只进入假subprocess。
            fresh = load_module('transport_contract_only', CAMPAIGN / 'normal_reentry_once.py')
            fresh._transport(argv, 1)
            self.assertEqual(run.call_args.args[0], argv)
            self.assertIs(run.call_args.kwargs['shell'], False)
            self.assertEqual(run.call_args.kwargs['timeout'], 1)

    def process(self, pid='60000', ticks='7000000', uid='10100', cmdline='is.xyz.mpv'):
        stat = f'{pid} (is.xyz.mpv) ' + ' '.join(['S'] + ['0'] * 18 + [ticks] + ['0'] * 8)
        return ('STAT\n' + stat + '\nUID\nUid:\t' + '\t'.join([uid] * 4)
                + '\nCMDLINE\n' + cmdline + '\0\nBOOT_ID\n'
                + self.driver.EXPECTED_BOOT + '\n').encode()

    def log_events(self, phases):
        return ''.join(f'1792489000.{200 + index:06d} 60000 60001 I SmbRecovery: phase={phase} code={code} count={count}\n'
                       for index, (phase, code, count) in enumerate(phases)).encode()

    def tearDown(self):
        self.release.set()
        for buffer in [self.raw, self.key, self.post_raw]:
            buffer[:] = b'\0' * len(buffer)
        self.stack.close()


def load_tests(loader, tests, pattern):
    # 历史RED单独保留，不把旧入口的已知缺口算成新入口GREEN。
    return unittest.TestSuite([loader.loadTestsFromTestCase(OriginalLauncherRegression),
                               loader.loadTestsFromTestCase(ReentryTests)])


if __name__ == '__main__':
    unittest.main(verbosity=2)
