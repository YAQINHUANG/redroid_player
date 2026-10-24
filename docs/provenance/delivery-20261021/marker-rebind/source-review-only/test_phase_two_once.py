import concurrent.futures
from contextlib import ExitStack
import hashlib
import hmac
import importlib.util
import json
from pathlib import Path
import struct
import subprocess
import threading
import time
import unittest
from unittest import mock
import uuid

CAMPAIGN = Path(__file__).resolve().parent
SOURCE = CAMPAIGN / 'phase_two_once.py'
TEST_FIXTURES = CAMPAIGN / 'tests' / 'fixtures'


def synthetic_registry(count=4):
    # 合成数据仅在内存鉴权，绝不复制真实Registry、密钥或凭据。
    key = bytearray([7] * 32)
    records = []
    for index in range(count):
        directory = ('directory-' + str(index)).ljust(17, 'x').encode()
        record = (struct.pack('>qBBqqH', 7, 1, 1, 8, 9, 1)
                  + bytes([0x34] * 32) + struct.pack('>Q', index + 1)
                  + bytes([index + 1] * 16) + bytes([0x56] * 32)
                  + struct.pack('>H', len(directory)) + directory)
        records.append(record)
    payload = struct.pack('>H', count) + b''.join(records)
    signed = b'SMR1\x01' + struct.pack('>I', len(payload)) + payload
    raw = bytearray(signed + hmac.new(key, signed, hashlib.sha256).digest())
    return raw, key, [hashlib.sha256(record).hexdigest() for record in records]


class PhaseTwoOnceTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        with mock.patch.object(subprocess, 'run', side_effect=AssertionError('禁止真实子进程')), \
                mock.patch.object(subprocess, 'Popen', side_effect=AssertionError('禁止真实子进程')):
            spec = importlib.util.spec_from_file_location('actual_phase_two_once', SOURCE)
            cls.driver = importlib.util.module_from_spec(spec)
            spec.loader.exec_module(cls.driver)

    def setUp(self):
        self.stack = ExitStack()
        self.stack.enter_context(mock.patch.object(subprocess, 'run', side_effect=AssertionError('禁止真实transport')))
        self.stack.enter_context(mock.patch.object(subprocess, 'Popen', side_effect=AssertionError('禁止真实Popen')))

    def tearDown(self):
        self.stack.close()

    def test_native_budget_140_seconds_is_usable(self):
        self.assertEqual(self.driver.native_budget(140000), (115000, 120000))

    def test_native_budget_boundaries_and_reserves(self):
        for remaining, expected in [(25001, (1, 5001)), (145000, (120000, 125000)),
                                    (180000, (120000, 125000))]:
            with self.subTest(remaining=remaining):
                native, wait = self.driver.native_budget(remaining)
                self.assertEqual((native, wait), expected)
                self.assertGreater(native, 0)
                self.assertLessEqual(wait, remaining - 20000)
        for remaining in [-1, 0, 25000]:
            with self.subTest(remaining=remaining), self.assertRaises(ValueError):
                self.driver.native_budget(remaining)

    def test_ast_reuses_actual_registry_parser_without_module_main(self):
        functions = self.driver.load_registry_parser()
        self.assertEqual(set(functions), {'clear_buffer', 'validate_retained_registry'})
        raw, key, records = synthetic_registry()
        try:
            parsed = functions['validate_retained_registry'](raw, raw.copy(), key, key.copy())
            self.assertEqual(len(raw), 583)
            self.assertTrue(parsed['trustedRetainedSnapshot'])
            self.assertEqual(parsed['registryRecordCount'], 4)
            self.assertEqual([record['recordSha256'] for record in parsed['records']], records)
            invalid = raw.copy()
            invalid[-1] ^= 1
            try:
                rejected = functions['validate_retained_registry'](invalid, invalid.copy(), key, key.copy())
                self.assertFalse(rejected['registryHmacValidWithCurrentKey'])
                self.assertFalse(rejected['trustedRetainedSnapshot'])
            finally:
                functions['clear_buffer'](invalid)
                self.assertEqual(invalid, bytearray())
        finally:
            raw[:] = b'\0' * len(raw)
            key[:] = b'\0' * len(key)

    def test_runtime_default_fixed_four_binding_is_unchanged(self):
        self.assertEqual(self.driver.EXPECTED_REGISTRY_SHA,
                         '4cc74259c6c4ba93ea3af5f5d91d51214248b62cd7b65dfe54cd3b1139e728f4')
        self.assertEqual(self.driver.EXPECTED_RECORD_SHAS, [
            '6b006a96d6bf709482383ab5ec46f080e85d2e94480744ff1ddaae9da02c5612',
            '99b4ae83cade3f49bcae9ea7159c52de4088d0609a06e6b21d5e0d5a904fd8ca',
            'c114edb614c4cd25d4d33d84f18a5a5a77789991ec0bb753a1c80a2334a8e81a',
            'f35869eefbe51a52846140686eea84a0b1e95537c1fae090a7de150b55ce2ad7'])

    def test_real_registry_parser_zero_to_three_remains_outside_count_four(self):
        functions = self.driver.load_registry_parser()
        for count in range(4):
            with self.subTest(count=count):
                raw, key, _ = synthetic_registry(count)
                try:
                    parsed = functions['validate_retained_registry'](raw, raw.copy(), key, key.copy())
                    self.assertTrue(parsed['registryHmacValidWithCurrentKey'])
                    self.assertTrue(parsed['registryRecordSchemaValid'])
                    self.assertFalse(parsed['trustedRetainedSnapshot'])
                    self.assertEqual(parsed['registryRecordCount'], count)
                finally:
                    functions['clear_buffer'](raw)
                    functions['clear_buffer'](key)

    def test_ast_extractor_never_executes_original_top_level(self):
        directory = TEST_FIXTURES / ('ast-sentinel-' + uuid.uuid4().hex)
        directory.mkdir(parents=True)
        source = directory / 'collector-with-top-level-sentinel.py'
        source.write_bytes(self.driver.AST_SOURCE.read_bytes() + b'\nraise AssertionError("TOP_LEVEL_EXECUTED")\n')
        with mock.patch.object(self.driver, 'AST_SOURCE', source), \
                mock.patch.object(self.driver, 'AST_SHA', hashlib.sha256(source.read_bytes()).hexdigest()):
            functions = self.driver.load_registry_parser()
            self.assertEqual(set(functions), {'clear_buffer', 'validate_retained_registry'})

    def test_actual_bound_elf_maps_support_four_and_sixteen_kib_pages(self):
        rows = {
            4096: ('1000000-122a000 r-xp 00000000 08:01 42 /lib/libplayer.so\n'
                   '122d000-1239000 rw-p 00229000 08:01 42 /lib/libplayer.so\n'
                   '123c000-123d000 rw-p 00234000 08:01 42 /lib/libplayer.so\n'
                   '2000000-213c000 r-xp 00000000 08:01 43 /lib/libc++_shared.so\n'
                   '213f000-214a000 rw-p 0013b000 08:01 43 /lib/libc++_shared.so\n'
                   '214d000-214e000 rw-p 00145000 08:01 43 /lib/libc++_shared.so\n'),
            16384: ('1000000-122c000 r-xp 00000000 08:01 42 /lib/libplayer.so\n'
                    '122c000-123c000 rw-p 00228000 08:01 42 /lib/libplayer.so\n'
                    '123c000-1240000 rw-p 00234000 08:01 42 /lib/libplayer.so\n'
                    '2000000-213c000 r-xp 00000000 08:01 43 /lib/libc++_shared.so\n'
                    '213c000-214c000 rw-p 00138000 08:01 43 /lib/libc++_shared.so\n'
                    '214c000-2150000 rw-p 00144000 08:01 43 /lib/libc++_shared.so\n')}
        for page_size, text in rows.items():
            with self.subTest(page_size=page_size):
                observed = self.driver._native_maps(text.encode(), page_size)
                self.assertEqual(observed['nativeIdentity'], [8, 1, 42, 0x1000000, 8, 1, 43, 0x2000000])
        for text in [rows[4096] + '3000000-3001000 r-xp 00000000 08:01 42 /lib/libplayer.so\n',
                     rows[4096].replace('08:01 42', '08:02 42', 1),
                     rows[4096].replace('00229000', '00228000'),
                     rows[4096].replace('/lib/libplayer.so', '/lib/libplayer.so (deleted)')]:
            with self.subTest(invalid=text), self.assertRaises(self.driver.ObservationStopped):
                self.driver._native_maps(text.encode(), 4096)



def activity_business(records='', references='', services='(no services)', media='(no sessions)'):
    return ('SERVICES\nACTIVITY MANAGER SERVICES\n' + services
            + '\nACTIVITIES\nACTIVITY MANAGER ACTIVITIES\n' + references + records
            + '\nMEDIA\nMEDIA SESSION SERVICE\n' + media + '\n')


def activity_record(record='200', component='.player.PlayerActivity', user='0', task='42',
                    facts='state=STOPPED visible=false stopped=true mVisibleRequested=false'):
    return (f'  * Hist #1: ActivityRecord{{{record} u{user} is.xyz.mpv/{component} t{task}}}\n'
            f'    {facts}\n')


class ActivityGateTests(unittest.TestCase):
    setUpClass = classmethod(PhaseTwoOnceTests.setUpClass.__func__)
    setUp = PhaseTwoOnceTests.setUp
    tearDown = PhaseTwoOnceTests.tearDown

    def test_a03_home_resumed_and_stopped_invisible_history_passes(self):
        home = activity_record('100', '.home.HomeActivity', facts='state=RESUMED visible=true stopped=false')
        reference = '  mResumedActivity=ActivityRecord{100 u0 is.xyz.mpv/.home.HomeActivity t42}\n'
        self.driver._business(activity_business(home + activity_record(), reference))

    def test_a01_a02_empty_and_exact_home_pass(self):
        for records in ['(no activities)', activity_record(component='.home.HomeActivity', facts='state=RESUMED'),
                        activity_record(component='is.xyz.mpv.home.HomeActivity', facts='state=RESUMED')]:
            with self.subTest(records=records):
                self.driver._business(activity_business(records))

    def test_a04_a05_a10_active_unknown_and_incomplete_facts_reject(self):
        safe = 'state=STOPPED visible=false stopped=true mVisibleRequested=false'
        cases = [safe.replace('STOPPED', state) for state in ['RESUMED', 'PAUSED', 'STARTED', 'UNKNOWN']]
        cases += [safe.replace('visible=false', 'visible=true'), safe.replace('stopped=true', 'stopped=false'),
                  safe.replace('mVisibleRequested=false', 'mVisibleRequested=true'),
                  safe.replace('visible=false', 'visible=unknown'), safe.replace('STOPPED', 'stopped')]
        cases += [' '.join(field for field in safe.split() if not field.startswith(name + '='))
                  for name in ['state', 'visible', 'stopped', 'mVisibleRequested']]
        cases += [safe + ' mStopped=false', safe + ' mVisible=true', safe + ' state=RESUMED',
                  safe + ' mVisibleRequested=true', safe + ' visible = true',
                  safe + ' mStopped=', safe + ' state = RESUMED']
        for facts in cases:
            with self.subTest(facts=facts), self.assertRaises(self.driver.ObservationStopped):
                self.driver._business(activity_business(activity_record(facts=facts)))

    def test_a06_summary_only_and_malformed_record_reject(self):
        for records in ['  ActivityRecord{200 u0 is.xyz.mpv/.player.PlayerActivity t42}\n',
                        activity_record().replace(' t42}', ' t42'),
                        activity_record().replace(' u0 ', ' u? '),
                        activity_record().replace(' t42}', ' t?}'),
                        activity_record(component='.home.HomeActivityExtra', facts='state=RESUMED')]:
            with self.subTest(records=records), self.assertRaises(self.driver.ObservationStopped):
                self.driver._business(activity_business(records))

    def test_a07_cross_record_and_identity_mismatch_reject(self):
        reference = '  mLastPausedActivity=ActivityRecord{200 u0 is.xyz.mpv/.player.PlayerActivity t42}\n'
        variants = [activity_record('201'), activity_record(user='1'), activity_record(task='43'),
                    activity_record(component='.other.OtherActivity')]
        variants.append(activity_record(facts='state=STOPPED') + activity_record('201'))
        for records in variants:
            with self.subTest(records=records), self.assertRaises(self.driver.ObservationStopped):
                self.driver._business(activity_business(records, reference))

    def test_a08_active_reference_cannot_borrow_stopped_detail(self):
        for field in ['mResumedActivity', 'topResumedActivity', 'mTopResumedActivity']:
            reference = f'  {field}=ActivityRecord{{200 u0 is.xyz.mpv/.player.PlayerActivity t42}}\n'
            with self.subTest(field=field), self.assertRaises(self.driver.ObservationStopped):
                self.driver._business(activity_business(activity_record(), reference))

    def test_a09_same_component_distinct_records_and_conflicting_details_reject(self):
        for second in [activity_record('201', facts='state=RESUMED visible=true stopped=false mVisibleRequested=true'),
                       activity_record('201', facts='state=STOPPED'),
                       activity_record(facts='state=STOPPED visible=true stopped=true mVisibleRequested=false'),
                       activity_record(user='1'), activity_record(task='43')]:
            with self.subTest(second=second), self.assertRaises(self.driver.ObservationStopped):
                self.driver._business(activity_business(activity_record() + second))

    def test_a11_matching_duplicate_summaries_and_aliases_pass(self):
        reference = '  mLastPausedActivity=ActivityRecord{200 u0 is.xyz.mpv/.player.PlayerActivity t42}\n'
        for facts in ['state=STOPPED visible=false stopped=true mVisibleRequested=false',
                      'state=STOPPED mVisible=false mStopped=true mVisibleRequested=false',
                      'state=STOPPED visible=false mVisible=false stopped=true mStopped=true mVisibleRequested=false']:
            with self.subTest(facts=facts):
                self.driver._business(activity_business(activity_record(facts=facts), reference * 2))

    def test_a12_service_and_media_guards_survive_activity_pass(self):
        for services, media in [('ServiceRecord{1 is.xyz.mpv/.Service}', '(no sessions)'),
                                ('is.xyz.mpv.fileoperation', '(no sessions)'),
                                ('(no services)', 'is.xyz.mpv session'),
                                ('unknown', '(no sessions)'), ('(no services)', 'unknown')]:
            expected = ('BUSINESS_SERVICE_ACTIVE' if services.startswith(('ServiceRecord{', 'is.xyz.mpv.fileoperation'))
                        else 'BUSINESS_SERVICES_UNRECOGNIZED' if services == 'unknown'
                        else 'BUSINESS_MEDIA_ACTIVE_OR_UNKNOWN')
            observation = activity_business(activity_record(), services=services, media=media)
            if services == 'unknown':
                observation = observation.replace('ACTIVITY MANAGER SERVICES\n', '')
            if media == 'unknown':
                observation = observation.replace('MEDIA SESSION SERVICE\n', '')
            with self.subTest(services=services, media=media), \
                    self.assertRaisesRegex(self.driver.ObservationStopped, '^' + expected + '$'):
                self.driver._business(observation)


class FakeClock:
    def __init__(self):
        self.value = 1000.0
        self.wall_offset = 0

    def monotonic(self):
        return self.value

    def time(self):
        return 1792488000.0 + self.value + self.wall_offset


class ControllerTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        PhaseTwoOnceTests.setUpClass.__func__(cls)

    def setUp(self):
        self.stack = ExitStack()
        self.stack.enter_context(mock.patch.object(subprocess, 'run', side_effect=AssertionError('禁止真实transport')))
        self.stack.enter_context(mock.patch.object(subprocess, 'Popen', side_effect=AssertionError('禁止真实Popen')))
        self.root = TEST_FIXTURES / (self._testMethodName + '-' + uuid.uuid4().hex)
        self.root.mkdir(parents=True)
        self.campaign = self.root / 'campaign'
        self.campaign.mkdir()
        self.clock = FakeClock()
        self.calls = []
        self.failure_category = None
        self.change_pid_after_install = False
        self.instrument_late = False
        self.instrument_missing_terminal = False
        self.instrument_runtime = None
        self.completion_proof = 'timely'
        self.native_unknown = False
        self.timeout_category = None
        self.delay_category = None
        self.block_first = False
        self.per_command_duration = 0.05
        self.wall_rollback_category = None
        self.entered = threading.Event()
        self.release = threading.Event()
        self.mutations = {}
        self.raw, self.key, self.record_hashes = synthetic_registry()
        self.patch('PROJECT_ROOT', self.root)
        self.patch('CAMPAIGN', self.campaign)
        self.patch('CAMPAIGN_RELATIVE', 'campaign')
        self.patch('SOURCE_PATHS', ('fixture-source.py',))
        (self.root / 'fixture-source.py').write_bytes(b'local-source-fixture')
        self.patch('FROZEN_INPUTS', ())
        self.patch('EXPECTED_REGISTRY_SHA', hashlib.sha256(self.raw).hexdigest())
        self.patch('EXPECTED_RECORD_SHAS', self.record_hashes)
        test_apk = self.root / 'test-only.apk'
        test_apk.write_bytes(b'offline-test-apk-fixture')
        self.patch('TEST_APK', test_apk)
        review = self.campaign / 'independent-code-review.json'
        self.patch('REVIEW_PATH', review)
        android_id = self.root / 'android-id-source.ps1'
        android_id.write_text("$androidIdExpected = '0123456789abcdef'\n", encoding='utf-8')
        self.patch('ANDROID_ID_SOURCE', android_id)
        self.patch('time', self.clock, create=True)
        self.native = {'playerPath': '/data/app/fixture/lib/x86_64/libplayer.so',
                       'libcxxPath': '/data/app/fixture/lib/x86_64/libc++_shared.so',
                       'nativeIdentity': [8, 2, 101, 0x1000000, 8, 2, 102, 0x2000000]}
        self.stack.enter_context(mock.patch.object(self.driver, '_native_maps', return_value=self.native, create=True))
        self.stack.enter_context(mock.patch.object(self.driver, '_transport', side_effect=self.fake_transport))
        source_hashes = {'fixture-source.py': hashlib.sha256((self.root / 'fixture-source.py').read_bytes()).hexdigest()}
        apk_hash = hashlib.sha256(test_apk.read_bytes()).hexdigest()
        review.write_text(json.dumps({'criticalCount': 0, 'requiredCount': 0,
                                     'sourceSha256': source_hashes, 'testApkSha256': apk_hash}), encoding='utf-8')
        self.admission = {'schemaVersion': 1, 'freezeReference': self.driver.FREEZE_REFERENCE,
                          'rootExecutionApproved': True, 'offlineTestsPassed': True,
                          'independentReviewSha256': hashlib.sha256(review.read_bytes()).hexdigest(),
                          'sourceSha256': source_hashes, 'testApkSha256': apk_hash, 'nonce': '1' * 32}
        self.admission_path = self.campaign / 'admission.json'
        self.write_admission()

    def tearDown(self):
        self.release.set()
        self.raw[:] = b'\0' * len(self.raw)
        self.key[:] = b'\0' * len(self.key)
        self.stack.close()

    def patch(self, name, value, create=False):
        self.stack.enter_context(mock.patch.object(self.driver, name, value, create=create))

    def write_admission(self):
        self.admission_path.write_text(json.dumps(self.admission), encoding='utf-8')
        self.admission_sha = hashlib.sha256(self.admission_path.read_bytes()).hexdigest()

    def invoke(self):
        return self.driver.execute_once(self.campaign, self.admission_path, self.admission_sha)

    def metadata(self, inode, size, sha):
        return f'2050 {inode} {size} 100 100 81a4\n{sha}  fixture\n'.encode()

    def fake_transport(self, category, argv, timeout):
        self.assertTrue((self.campaign / 'attempt-consumed.json').is_file())
        self.assertGreater(timeout, 0)
        self.assertLessEqual(timeout, 125 if category == 'instrument' else 15)
        self.calls.append((category, argv, timeout))
        self.clock.value += self.per_command_duration
        if category == self.wall_rollback_category:
            self.clock.wall_offset -= 100000
        if self.block_first and category == 'device_state':
            self.entered.set()
            self.assertTrue(self.release.wait(5))
        if category == self.delay_category:
            self.clock.value += 61
        if category == self.timeout_category:
            raise subprocess.TimeoutExpired(argv, timeout)
        if category == self.failure_category:
            return subprocess.CompletedProcess(argv, 7, b'', b'fake-failure')
        if category in self.mutations:
            return subprocess.CompletedProcess(argv, 0, self.mutations[category], b'')
        if category == 'device_state':
            data = b'device\n'
        elif category == 'android_user':
            data = b'0\n'
        elif category == 'android_id':
            data = b'0123456789abcdef\n'
        elif category == 'page_size':
            data = b'4096\n'
        elif category == 'test_install':
            data = b'Success\n'
        elif category == 'uptime':
            data = b'9000.00 0.00\n'
        elif category == 'instrument':
            if self.instrument_runtime is not None:
                native_seconds = int(argv[argv.index('nativeBudgetMs') + 1]) / 1000
                self.clock.value += native_seconds + self.instrument_runtime
            if self.instrument_late:
                self.clock.value += timeout + 1
            fields = {'status': 'READ_ONLY_OBSERVATION_COMPLETE', 'code': '0',
                      'nonce': self.admission['nonce'], 'manifestHash': self.admission_sha,
                      'phase': 'postcheck', 'record': '-1', 'observedRecords': '4'}
            sent_deadline = int(argv[argv.index('deadlineElapsedRealtimeMs') + 1])
            fields['diagnosisCompletedElapsedRealtimeMs'] = str(sent_deadline - 1)
            if self.completion_proof == 'late':
                fields['diagnosisCompletedElapsedRealtimeMs'] = str(sent_deadline)
            elif self.completion_proof == 'invalid':
                fields['diagnosisCompletedElapsedRealtimeMs'] = '-1'
            elif self.completion_proof == 'missing':
                fields.pop('diagnosisCompletedElapsedRealtimeMs')
            if self.native_unknown:
                fields['status'] = 'UNKNOWN'
            for index in range(4):
                fields.update({f'record{index}_complete': 'false', f'record{index}_indexZero': 'true',
                               f'record{index}_tempCode': '3'})
            if self.instrument_missing_terminal:
                fields.pop('observedRecords')
            data = ''.join(f'INSTRUMENTATION_RESULT: {key}={value}\n' for key, value in fields.items()).encode()
            data += b'INSTRUMENTATION_CODE: 0\n'
        else:
            stem = category.split('_', 1)[1]
            if stem == 'pid':
                data = b'5362\n' if self.change_pid_after_install and category.startswith('attach_') else b'5361\n'
            elif stem == 'process':
                stat = '5361 (is.xyz.mpv) ' + ' '.join(['S'] + ['0'] * 18 + ['13219078'] + ['0'] * 8)
                data = ('STAT\n' + stat + '\nUID\nUid:\t10100\t10100\t10100\t10100\nCMDLINE\nis.xyz.mpv\0\nBOOT_ID\n'
                        + self.driver.EXPECTED_BOOT + '\n').encode()
            elif stem == 'package':
                data = b'PATH\npackage:/data/app/fixture/base.apk\nMETADATA\n  userId=10100\n  codePath=/data/app/fixture\n  versionCode=8046\n'
            elif stem == 'apk':
                data = self.metadata(201, self.driver.APK_BYTES, self.driver.APK_SHA)
            elif stem in ('local_meta', 'local_meta_after'):
                data = (self.metadata(301, 583, hashlib.sha256(self.raw).hexdigest())
                        + self.metadata(302, 32, hashlib.sha256(self.key).hexdigest())
                        + self.metadata(303, 0, hashlib.sha256(b'').hexdigest())
                        + self.metadata(304, 939, self.driver.EXPECTED_CONFIG_SHA))
            elif stem.startswith('registry_'):
                data = bytes(self.raw)
            elif stem.startswith('key_'):
                data = bytes(self.key)
            elif stem == 'business':
                data = b'SERVICES\n(no services)\nACTIVITIES\n(no activities)\nMEDIA\n(no sessions)\n'
            elif stem == 'maps':
                data = b'01000000-01001000 r-xp 00000000 08:02 101 /data/app/fixture/lib/x86_64/libplayer.so\n02000000-02001000 r-xp 00000000 08:02 102 /data/app/fixture/lib/x86_64/libc++_shared.so\n'
            elif stem == 'player':
                data = self.metadata(101, 2315104, self.driver.NATIVE_SHAS['libplayer.so'])
            elif stem == 'libcxx':
                data = self.metadata(102, 1400000, self.driver.NATIVE_SHAS['libc++_shared.so'])
            else:
                raise AssertionError('未约定的假传输category: ' + category)
        return subprocess.CompletedProcess(argv, 0, data, b'')

    def test_combined_entry_complete_exact_four_control_flow(self):
        result = self.invoke()
        self.assertEqual(result['status'], 'READ_ONLY_OBSERVATION_COMPLETE_OF_EXACT_FOUR_ONLY', result)
        categories = [item[0] for item in self.calls]
        self.assertEqual(categories.count('test_install'), 1)
        self.assertEqual(categories.count('instrument'), 1)
        self.assertTrue(any(category.startswith('post_') for category in categories))
        self.assertEqual(self.invoke()['status'], 'NOT_RUN')
        self.assertEqual(categories, [item[0] for item in self.calls])

    def test_new_exact_identity_is_bound_to_actual_process_commands_and_instrument(self):
        self.assertEqual(self.driver.SERIAL, '100.89.227.112:5556')
        self.assertEqual(self.driver.EXPECTED_PID, '5361')
        self.assertEqual(self.driver.EXPECTED_TICKS, '13219078')
        result = self.invoke()
        self.assertEqual(result['status'], 'READ_ONLY_OBSERVATION_COMPLETE_OF_EXACT_FOUR_ONLY', result)
        for category, argv, _ in self.calls:
            self.assertEqual(argv[1:3], ['-s', '100.89.227.112:5556'])
            if category.endswith('_process'):
                self.assertIn('/proc/5361/stat', argv[-1])
                self.assertNotIn('/proc/55760/', argv[-1])
        instrument = next(argv for category, argv, _ in self.calls if category == 'instrument')
        self.assertEqual(instrument[instrument.index('expectedPid') + 1], '5361')
        self.assertEqual(instrument[instrument.index('expectedStartTicks') + 1], '13219078')

    def test_old_pid_old_ticks_and_mixed_identity_stop_before_install(self):
        process = ('STAT\n5361 (is.xyz.mpv) ' + ' '.join(['S'] + ['0'] * 18 + ['13219078'] + ['0'] * 8)
                   + '\nUID\nUid:\t10100\t10100\t10100\t10100\nCMDLINE\nis.xyz.mpv\0\nBOOT_ID\n'
                   + self.driver.EXPECTED_BOOT + '\n').encode()
        cases = [('pre_pid', b'55760\n'),
                 ('pre_process', process.replace(b'13219078', b'6527092')),
                 ('pre_process', process.replace(b'5361 (', b'55760 (')),
                 ('pre_process', process.replace(b'5361 (', b'55760 (').replace(b'13219078', b'6527092'))]
        for index, (category, data) in enumerate(cases):
            with self.subTest(category=category, index=index):
                if index:
                    self.tearDown()
                    self.setUp()
                self.mutations[category] = data
                result = self.invoke()
                self.assertEqual(result['status'], 'UNKNOWN', result)
                self.assertEqual(self.calls[-1][0], category)
                self.assertFalse(any(item[0] in ('test_install', 'instrument') for item in self.calls))
                count = len(self.calls)
                self.assertEqual(self.invoke()['status'], 'NOT_RUN')
                self.assertEqual(len(self.calls), count)

    def test_c01_activity_error_at_each_checkpoint_stops_without_retry(self):
        cases = [activity_record(facts='state=RESUMED visible=true stopped=false mVisibleRequested=true'),
                 activity_record(facts='state=STOPPED visible=false stopped=true'),
                 activity_record(facts='state=STOPPED visible=false stopped=true mStopped=false mVisibleRequested=false')]
        index = 0
        for stage in ['pre', 'attach', 'post']:
            for records in cases:
                with self.subTest(stage=stage, records=records):
                    if index:
                        self.tearDown()
                        self.setUp()
                    index += 1
                    category = stage + '_business'
                    self.mutations[category] = activity_business(records).encode()
                    result = self.invoke()
                    self.assertEqual(result['status'], 'UNKNOWN', result)
                    self.assertEqual(result['firstError']['category'], category)
                    categories = [item[0] for item in self.calls]
                    self.assertEqual(categories[-1], category)
                    self.assertEqual(categories.count(category), 1)
                    self.assertEqual(categories.count('test_install'), 0 if stage == 'pre' else 1)
                    self.assertEqual(categories.count('instrument'), 1 if stage == 'post' else 0)
                    count = len(self.calls)
                    self.assertEqual(self.invoke()['status'], 'NOT_RUN')
                    self.assertEqual(len(self.calls), count)

    def test_c01_stopped_history_passes_all_three_checkpoints(self):
        for stage in ['pre', 'attach', 'post']:
            self.mutations[stage + '_business'] = activity_business(activity_record()).encode()
        result = self.invoke()
        self.assertEqual(result['status'], 'READ_ONLY_OBSERVATION_COMPLETE_OF_EXACT_FOUR_ONLY', result)
        categories = [item[0] for item in self.calls]
        self.assertEqual(categories.count('instrument'), 1)
        for stage in ['pre', 'attach', 'post']:
            self.assertEqual(categories.count(stage + '_business'), 1)

    def test_c02_result_alone_and_wrong_campaign_cannot_reopen_budget(self):
        (self.campaign / 'result.json').write_text('{"status":"UNKNOWN"}', encoding='utf-8')
        result = self.invoke()
        self.assertEqual(result['status'], 'NOT_RUN', result)
        self.assertEqual(self.calls, [])
        wrong = self.root / 'different-campaign'
        wrong.mkdir()
        result = self.driver.execute_once(wrong, self.admission_path, self.admission_sha)
        self.assertEqual(result['status'], 'NOT_RUN', result)
        self.assertEqual(self.calls, [])

    def test_each_stage_first_command_error_stops_without_salvage(self):
        for index, category in enumerate(['device_state', 'android_user', 'android_id', 'pre_pid',
                'pre_process', 'pre_package', 'pre_apk', 'pre_local_meta', 'pre_registry_a',
                'pre_key_a', 'pre_registry_b', 'pre_key_b', 'pre_local_meta_after', 'pre_business', 'pre_maps',
                'pre_player', 'pre_libcxx', 'test_install', 'attach_pid', 'attach_local_meta',
                'uptime', 'instrument', 'post_pid']):
            with self.subTest(category=category):
                if index:
                    self.tearDown()
                    self.setUp()
                self.failure_category = category
                result = self.invoke()
                self.assertEqual(result['status'], 'UNKNOWN', result)
                self.assertEqual(self.calls[-1][0], category, result)
                self.assertEqual([item[0] for item in self.calls].count(category), 1)
                count = len(self.calls)
                self.assertEqual(self.invoke()['status'], 'NOT_RUN')
                self.assertEqual(len(self.calls), count)

    def test_install_pid_change_stops_before_instrument(self):
        self.change_pid_after_install = True
        result = self.invoke()
        self.assertEqual(result['status'], 'UNKNOWN', result)
        self.assertNotIn('instrument', [item[0] for item in self.calls])
        self.assertFalse(any(item[0].startswith('post_') for item in self.calls))

    def test_oldest_actual_fact_over_sixty_seconds_refuses_attach(self):
        self.per_command_duration = 2.1
        result = self.invoke()
        self.assertEqual(result['status'], 'UNKNOWN', result)
        self.assertNotIn('instrument', [item[0] for item in self.calls])

    def test_host_wall_clock_rollback_does_not_extend_or_expire_monotonic_window(self):
        self.wall_rollback_category = 'uptime'
        result = self.invoke()
        self.assertEqual(result['status'], 'READ_ONLY_OBSERVATION_COMPLETE_OF_EXACT_FOUR_ONLY', result)

    def test_remainder_below_145_seconds_still_uses_formula_and_succeeds(self):
        self.per_command_duration = 1.1
        result = self.invoke()
        self.assertEqual(result['status'], 'READ_ONLY_OBSERVATION_COMPLETE_OF_EXACT_FOUR_ONLY', result)
        instrument = next(item for item in self.calls if item[0] == 'instrument')
        native_ms = int(instrument[1][instrument[1].index('nativeBudgetMs') + 1])
        self.assertGreater(native_ms, 0)
        self.assertLess(native_ms, 120000)
        self.assertAlmostEqual(instrument[2], (native_ms + 5000) / 1000)

    def test_exhausted_reserved_postcheck_stops_without_new_window(self):
        self.delay_category = 'post_pid'
        result = self.invoke()
        self.assertEqual(result['status'], 'UNKNOWN', result)
        self.assertEqual(self.calls[-1][0], 'post_pid')
        self.assertEqual([item[0] for item in self.calls].count('instrument'), 1)

    def test_admission_cannot_supply_relabelled_stale_facts(self):
        self.admission['sampledAtUtc'] = '2099-01-01T00:00:00Z'
        self.write_admission()
        result = self.invoke()
        self.assertEqual(result['status'], 'NOT_RUN', result)
        self.assertEqual(len(self.calls), 0)

    def test_local_source_changed_after_review_refuses_before_device_read(self):
        (self.root / 'fixture-source.py').write_bytes(b'changed-after-review')
        result = self.invoke()
        self.assertEqual(result['status'], 'NOT_RUN', result)
        self.assertEqual(len(self.calls), 0)

    def test_existing_corrupt_budget_never_reissues_transport(self):
        (self.campaign / 'attempt-consumed.json').write_bytes(b'corrupt-budget')
        result = self.invoke()
        self.assertEqual(result['status'], 'NOT_RUN', result)
        self.assertEqual(len(self.calls), 0)

    def test_instrument_timeout_never_issues_postcheck(self):
        self.timeout_category = 'instrument'
        self.assert_unknown_without_postcheck()

    def test_install_timeout_never_changes_install_method(self):
        self.timeout_category = 'test_install'
        result = self.invoke()
        self.assertEqual(result['status'], 'UNKNOWN', result)
        self.assertEqual(self.calls[-1][0], 'test_install')
        self.assertEqual([item[0] for item in self.calls].count('test_install'), 1)

    def test_late_instrument_return_never_issues_postcheck(self):
        self.instrument_late = True
        self.assert_unknown_without_postcheck()

    def test_timely_target_completion_with_finish_grace_arrival_allows_postcheck(self):
        self.instrument_runtime = 0.1
        result = self.invoke()
        self.assertEqual(result['status'], 'READ_ONLY_OBSERVATION_COMPLETE_OF_EXACT_FOUR_ONLY', result)
        self.assertTrue(any(item[0].startswith('post_') for item in self.calls))

    def test_missing_invalid_or_late_target_completion_never_issues_postcheck(self):
        for index, proof in enumerate(['missing', 'invalid', 'late']):
            with self.subTest(proof=proof):
                if index:
                    self.tearDown()
                    self.setUp()
                self.completion_proof = proof
                self.assert_unknown_without_postcheck()

    def test_native_late_unknown_terminal_never_issues_postcheck(self):
        self.instrument_runtime = 0.1
        self.native_unknown = True
        self.assert_unknown_without_postcheck()

    def test_timely_terminal_allows_reserved_postcheck_after_diagnosis_deadline(self):
        self.instrument_runtime = -0.1
        result = self.invoke()
        self.assertEqual(result['status'], 'READ_ONLY_OBSERVATION_COMPLETE_OF_EXACT_FOUR_ONLY', result)
        self.assertTrue(any(item[0].startswith('post_') for item in self.calls))

    def test_missing_terminal_never_issues_postcheck(self):
        self.instrument_missing_terminal = True
        self.assert_unknown_without_postcheck()

    def assert_unknown_without_postcheck(self):
        result = self.invoke()
        self.assertEqual(result['status'], 'UNKNOWN', result)
        self.assertEqual([item[0] for item in self.calls].count('instrument'), 1)
        self.assertFalse(any(item[0].startswith('post_') for item in self.calls))

    def test_bad_registry_hmac_stops_at_real_parser_boundary(self):
        bad = self.raw.copy()
        bad[-1] ^= 1
        self.mutations['pre_registry_b'] = bytes(bad)
        result = self.invoke()
        self.assertEqual(result['status'], 'UNKNOWN', result)
        self.assertNotIn('test_install', [item[0] for item in self.calls])

    def test_same_snapshot_key_lock_or_config_identity_drift_refuses(self):
        local_after = (self.metadata(301, 583, hashlib.sha256(self.raw).hexdigest())
                       + self.metadata(999, 32, hashlib.sha256(self.key).hexdigest())
                       + self.metadata(303, 0, hashlib.sha256(b'').hexdigest())
                       + self.metadata(304, 939, self.driver.EXPECTED_CONFIG_SHA))
        self.mutations['pre_local_meta_after'] = local_after
        result = self.invoke()
        self.assertEqual(result['status'], 'UNKNOWN', result)
        self.assertNotIn('test_install', [item[0] for item in self.calls])

    def test_wrong_uid_cmdline_and_multiple_pid_are_rejected(self):
        for index, (category, output) in enumerate([
                ('pre_pid', b'5361 5362\n'),
                ('pre_process', b'STAT\nwrong\nUID\nUid:\t10101 10100 10100 10100\nCMDLINE\nother\0\nBOOT_ID\nwrong\n'),
                ('pre_package', b'PATH\npackage:/data/app/other/base.apk\nMETADATA\nuserId=unknown\n')]):
            with self.subTest(category=category):
                if index:
                    self.tearDown()
                    self.setUp()
                self.mutations[category] = output
                result = self.invoke()
                self.assertEqual(result['status'], 'UNKNOWN', result)
                self.assertEqual(self.calls[-1][0], category)
                self.assertNotIn('test_install', [item[0] for item in self.calls])

    def test_changed_or_reordered_record_hashes_refuse(self):
        self.patch('EXPECTED_RECORD_SHAS', self.record_hashes[::-1])
        result = self.invoke()
        self.assertEqual(result['status'], 'UNKNOWN', result)
        self.assertNotIn('test_install', [item[0] for item in self.calls])

    def test_copied_stale_summary_cannot_replace_live_receipts(self):
        (self.campaign / 'old-result.json').write_text(json.dumps({'sampledAtUtc': '2099-01-01',
            'status': 'TRUSTED_RETAINED_SNAPSHOT'}), encoding='utf-8')
        self.failure_category = 'device_state'
        result = self.invoke()
        self.assertEqual(result['status'], 'UNKNOWN', result)
        self.assertEqual(len(self.calls), 1)

    def test_concurrent_duplicate_consumption_never_reissues_transport(self):
        self.block_first = True
        with concurrent.futures.ThreadPoolExecutor(max_workers=2) as pool:
            first = pool.submit(self.invoke)
            self.assertTrue(self.entered.wait(5))
            second = pool.submit(self.invoke)
            self.assertEqual(second.result(timeout=5)['status'], 'NOT_RUN')
            self.release.set()
            self.assertEqual(first.result(timeout=10)['status'], 'READ_ONLY_OBSERVATION_COMPLETE_OF_EXACT_FOUR_ONLY')
        self.assertEqual([item[0] for item in self.calls].count('device_state'), 1)
        self.assertEqual([item[0] for item in self.calls].count('instrument'), 1)


if __name__ == '__main__':
    unittest.main(verbosity=2)
