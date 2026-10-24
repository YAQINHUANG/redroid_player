import hashlib, hmac, json, re, shlex, subprocess, time
from pathlib import Path

ADB = r'D:\Dev\Android\sdk\platform-tools\adb.exe'
SERIAL = '100.66.1.2:5556'
REGISTRY_PATH = '/data/user/0/is.xyz.mpv/no_backup/recovery-registry.bin'
KEY_PATH = '/data/user/0/is.xyz.mpv/no_backup/recovery-registry.key'
CONFIG_PATH = '/data/user/0/is.xyz.mpv/shared_prefs/smb_roots_manual.xml'
EXPECTED_CONFIG_SHA = 'e484bb3362d021e7fb154c03f170ba71b3f3f209a3bcb530faa5b21d64584998'
EXPECTED_APK_SHA = 'abc6aa7c0a0921459d5df5af8f721be764c385a616c2732f192644528463080d'
EXPECTED_APK_SIZE = 45380405
EXPECTED_VERSION = 8046
MAX_TIMEOUT_SECONDS = 15
RESULT_PATH = Path(__file__).resolve().with_name('result.json')
SCRIPT_SHA256 = hashlib.sha256(Path(__file__).read_bytes()).hexdigest()
commands = []
trace = []
phase = 'initialization'
first_error = None
sensitive_buffers = []


def clear_buffer(buf):
    if isinstance(buf, bytearray):
        buf[:] = b'\x00' * len(buf)
        buf.clear()


def adb(category, tail, output_limit, timeout=MAX_TIMEOUT_SECONDS):
    global phase, first_error
    phase = category
    started = time.monotonic()
    timed_out = False
    try:
        proc = subprocess.run([ADB, '-s', SERIAL, *tail], stdout=subprocess.PIPE,
                              stderr=subprocess.DEVNULL, timeout=timeout, check=False)
        captured = proc.stdout
        out = bytearray(captured[:output_limit + 1])
        code = proc.returncode
        del captured, proc
    except subprocess.TimeoutExpired as exc:
        captured = exc.stdout or b''
        out = bytearray(captured[:output_limit + 1])
        code = None
        timed_out = True
        del captured, exc
    elapsed = round((time.monotonic() - started) * 1000)
    exceeded = len(out) > output_limit
    record = {'category': category, 'exitCode': code, 'timedOut': timed_out,
              'outputLimitExceeded': exceeded, 'stdoutBytes': len(out), 'elapsedMs': elapsed}
    commands.append(record)
    trace.append({'phase': category, 'state': 'UNKNOWN' if timed_out or code != 0 or exceeded else 'COMPLETE',
                  'exitCode': code, 'elapsedMs': elapsed})
    if first_error is None and (timed_out or code != 0 or exceeded):
        first_error = {'category': category, 'exitCode': code, 'timedOut': timed_out,
                       'outputLimitExceeded': exceeded, 'elapsedMs': elapsed}
    return record, out


def shell_capped(category, command, max_bytes):
    global first_error
    cap = max_bytes + 1
    rec, out = adb(category, ['shell', 'sh', '-o', 'pipefail', '-c', shlex.quote(f'{command} | head -c {cap}')], cap)
    if len(out) >= cap:
        rec['outputLimitExceeded'] = True
        if trace and trace[-1]['phase'] == category:
            trace[-1]['state'] = 'UNKNOWN'
        if first_error is None:
            first_error = {'category': category, 'exitCode': rec['exitCode'], 'timedOut': rec['timedOut'],
                           'outputLimitExceeded': True, 'elapsedMs': rec['elapsedMs']}
        clear_buffer(out)
    return rec, out


def read_small_file(category, path, max_expected):
    global first_error
    rec, out = adb(category, ['exec-out', 'su', '0', 'sh', '-c', f'head -c {max_expected + 1} {path}'], max_expected + 1)
    rec['outputLimitExceeded'] = len(out) >= max_expected + 1
    if rec['outputLimitExceeded'] and first_error is None:
        first_error = {'category': category, 'exitCode': rec['exitCode'], 'timedOut': rec['timedOut'],
                       'outputLimitExceeded': True, 'elapsedMs': rec['elapsedMs']}
    if trace and trace[-1]['phase'] == category and rec['outputLimitExceeded']:
        trace[-1]['state'] = 'UNKNOWN'
    if rec['outputLimitExceeded']:
        clear_buffer(out)
    return rec, out


def file_facts(category, path):
    global first_error
    q = shlex.quote(path)
    command = f'(stat -c %s {q} && sha256sum {q}) | head -c 513'
    rec, out = adb(category, ['exec-out', 'su', '0', 'sh', '-o', 'pipefail', '-c', command], 513)
    size, sha = None, None
    if len(out) >= 513:
        rec['outputLimitExceeded'] = True
        if trace and trace[-1]['phase'] == category:
            trace[-1]['state'] = 'UNKNOWN'
        if first_error is None:
            first_error = {'category': category, 'exitCode': rec['exitCode'], 'timedOut': rec['timedOut'],
                           'outputLimitExceeded': True, 'elapsedMs': rec['elapsedMs']}
    if rec['exitCode'] == 0 and not rec['timedOut'] and not rec['outputLimitExceeded'] and len(out) < 513:
        lines = out.decode('ascii', errors='replace').strip().splitlines()
        if len(lines) >= 2 and lines[0].isdigit() and re.match(r'^[0-9a-fA-F]{64}\s', lines[1]):
            size = int(lines[0])
            sha = lines[1].split()[0].lower()
    clear_buffer(out)
    return rec, size, sha


def as_text(buf):
    value = buf.decode('utf-8', errors='replace')
    clear_buffer(buf)
    return value


def successful(rec):
    return rec is not None and rec['exitCode'] == 0 and not rec['timedOut'] and not rec['outputLimitExceeded']


def validate_retained_registry(raw_a, raw_b, key_a, key_b):
    # 格式与字段约束来自 SmbRecoveryRegistry/SmbRecoveryRecord；不判断业务恢复结果。
    raw_stable = hmac.compare_digest(raw_a, raw_b)
    key_stable = len(key_a) == 32 and len(key_b) == 32 and hmac.compare_digest(key_a, key_b)
    key_valid = len(key_a) == 32 and any(key_a)
    payload_length = int.from_bytes(raw_a[5:9], 'big') if len(raw_a) >= 9 else None
    header_valid = (43 <= len(raw_a) <= 2097152 and raw_a[:4] == b'SMR1' and raw_a[4] == 1
                    and payload_length >= 2 and 9 + payload_length + 32 == len(raw_a))
    hmac_valid = False
    if header_valid and key_valid:
        mac_buf = bytearray(hmac.new(key_a, memoryview(raw_a)[:9 + payload_length], hashlib.sha256).digest())
        try:
            hmac_valid = hmac.compare_digest(memoryview(mac_buf), memoryview(raw_a)[9 + payload_length:])
        finally:
            clear_buffer(mac_buf)
    count = int.from_bytes(raw_a[9:11], 'big') if header_valid else None
    records = []
    schema_valid = False
    if header_valid and hmac_valid and count <= 256:
        offset, end, tokens = 11, 9 + payload_length, set()
        try:
            for _ in range(count):
                start = offset
                if end - offset < 118:
                    raise ValueError('record_truncated')
                root_id = int.from_bytes(raw_a[offset:offset + 8], 'big', signed=True)
                kind, record_phase = raw_a[offset + 8:offset + 10]
                epoch = int.from_bytes(raw_a[offset + 10:offset + 18], 'big', signed=True)
                generation = int.from_bytes(raw_a[offset + 18:offset + 26], 'big', signed=True)
                mappings = int.from_bytes(raw_a[offset + 26:offset + 28], 'big')
                target_available = any(raw_a[offset + 60:offset + 68])
                token = bytes(raw_a[offset + 68:offset + 84])
                authorized = any(raw_a[offset + 84:offset + 116])
                directory_length = int.from_bytes(raw_a[offset + 116:offset + 118], 'big')
                offset += 118
                if directory_length > 4095 or offset + directory_length > end:
                    raise ValueError('directory_length')
                directory = raw_a[offset:offset + directory_length].decode('utf-8', errors='strict')
                parts = directory.split('/')
                safe_path = (not ('//' in directory or (directory != '/' and directory.endswith('/')))
                             and not any(c in '\\:\x00' or 1 <= ord(c) <= 31 or 127 <= ord(c) <= 159 for c in directory)
                             and all(p not in ('.', '..') for p in parts)
                             and all(not p.isspace() and not p.endswith(('.', ' ')) and len(p.encode('utf-8')) <= 255
                                     for p in parts if p))
                if (root_id < 0 or kind not in (1, 2) or record_phase not in (1, 2, 3)
                        or epoch <= 0 or generation <= 0 or not target_available
                        or mappings > (999 if kind == 1 else 3) or token in tokens or not safe_path):
                    raise ValueError('record_schema')
                tokens.add(token)
                offset += directory_length
                records.append({'recordSha256': hashlib.sha256(memoryview(raw_a)[start:offset]).hexdigest(),
                                'kind': kind, 'phase': record_phase, 'generation': generation,
                                'authorized': bool(authorized), 'mappingCount': mappings,
                                'rootIdValid': True, 'storageIdentityFormatValid': True,
                                'targetIndexAvailable': bool(target_available), 'sessionEpochValid': True,
                                'directorySchemaValid': True, 'tokenFormatValid': True})
                del directory, token
            schema_valid = offset == end
        except (ValueError, UnicodeError):
            schema_valid = False
        finally:
            tokens.clear()
    if not schema_valid:
        records = []
    trusted = bool(raw_stable and key_stable and key_valid and header_valid and hmac_valid and schema_valid)
    return {'registrySizeBytes': len(raw_a), 'registrySha256': hashlib.sha256(raw_a).hexdigest(),
            'registryRawStableBeforeAfter': raw_stable, 'keyStableBeforeAfter': key_stable,
            'keyValid32Nonzero': bool(key_valid), 'registryHeaderAndLengthValid': bool(header_valid),
            'registryPayloadLength': payload_length, 'registryRecordCount': count,
            'registryHmacValidWithCurrentKey': hmac_valid, 'registryRecordSchemaValid': schema_valid,
            'records': records, 'authorizedRecordCount': sum(r['authorized'] for r in records) if schema_valid else None,
            'bindingFieldsSchemaValidCount': len(records) if schema_valid else None,
            'bindingToConfiguredRootOrNas': 'NOT_EVALUATED',
            'authorizedDefinition': 'NONZERO_MARKER_DIGEST_ONLY_NOT_RECOVERY_AUTHORIZATION_PROOF',
            'subsetMembership': 'UNKNOWN', 'subsetMembershipReason': 'NO_FROZEN_PER_RECORD_DIGEST_LIST',
            'trustedRetainedSnapshot': bool(trusted and count == 4)}


def main():
    global phase
    values = {}
    # 先排他创建执行元信息，失败时不得连接设备。
    with RESULT_PATH.with_name('meta.json').open('x', encoding='utf-8', newline='\n') as stream:
        json.dump({'scriptSha256': SCRIPT_SHA256, 'serial': SERIAL, 'timeoutCapSeconds': MAX_TIMEOUT_SECONDS,
                   'samplingScope': 'READ_ONLY_RETAINED_SNAPSHOT',
                   'schemaSourceSha256': hashlib.sha256(Path('github/mpv-android/app/src/main/java/is/xyz/mpv/smb/SmbRecoveryRegistry.kt').read_bytes()).hexdigest(),
                   'pathPolicySourceSha256': hashlib.sha256(Path('github/mpv-android/app/src/main/java/is/xyz/mpv/smb/SmbPathPolicy.kt').read_bytes()).hexdigest()}, stream, ensure_ascii=False, indent=2)
        stream.write('\n')

    if RESULT_PATH.exists():
        raise FileExistsError('result_exists')
    phase = 'trusted_identity_reference'
    trusted_ref = Path(r'tmp/data/delivery-20261018/resume-02/capture-terminal-device-summary.ps1').read_text(encoding='utf-8')
    match = re.search(r"\$androidIdExpected\s*=\s*'([0-9a-f]+)'", trusted_ref)
    expected_android_id = match.group(1) if match else None
    del trusted_ref

    r_state, b_state = adb('device_get_state', ['get-state'], 64)
    state_text = as_text(b_state)
    values['deviceOnline'] = successful(r_state) and state_text.strip() == 'device'
    del state_text

    r_user, b_user = shell_capped('android_current_user', 'am get-current-user', 32)
    user_text = as_text(b_user)
    values['androidUserIsZero'] = successful(r_user) and user_text.strip() == '0'
    del user_text

    r_id, b_id = shell_capped('android_id_compare', 'settings get secure android_id', 64)
    id_text = as_text(b_id)
    values['androidIdMatchesPriorTarget'] = successful(r_id) and expected_android_id is not None and id_text.strip() == expected_android_id
    del id_text, expected_android_id

    r_pm, b_pm = shell_capped('package_path', 'pm path is.xyz.mpv', 1024)
    pm_text = as_text(b_pm) if successful(r_pm) else ''
    pm_paths = [line.strip()[8:] for line in pm_text.splitlines() if line.strip().startswith('package:')]
    apk_path = pm_paths[0] if len(pm_paths) == 1 and pm_paths[0].endswith('/base.apk') else None
    del pm_text, pm_paths

    r_pkg, b_pkg = shell_capped('package_metadata', 'dumpsys package is.xyz.mpv', 131072)
    pkg_text = as_text(b_pkg) if successful(r_pkg) else ''
    user_ids = sorted(set(re.findall(r'(?m)^\s*userId=(\d+)\s*$', pkg_text)))
    code_paths = sorted(set(re.findall(r'(?m)^\s*codePath=(\S+)\s*$', pkg_text)))
    versions = sorted(set(re.findall(r'\bversionCode=(\d+)\b', pkg_text)))
    package_uid = int(user_ids[0]) if len(user_ids) == 1 else None
    package_uid_known = package_uid is not None
    package_code_path = code_paths[0] if len(code_paths) == 1 else None
    package_version = int(versions[0]) if len(versions) == 1 else None
    package_metadata_match = successful(r_pm) and successful(r_pkg) and apk_path is not None and package_code_path is not None and package_uid_known and package_version == EXPECTED_VERSION and apk_path.rsplit('/', 1)[0] == package_code_path
    values['packageUidKnown'] = package_uid_known
    values['packageMetadataAndVersionMatch'] = package_metadata_match
    del pkg_text, user_ids, code_paths, versions

    apk_size = apk_sha = None
    r_apk = None
    if apk_path is not None:
        r_apk, apk_size, apk_sha = file_facts('installed_apk_identity', apk_path)
    values['installedNewApkMatches'] = successful(r_apk) and apk_size == EXPECTED_APK_SIZE and apk_sha == EXPECTED_APK_SHA
    values['installedApkSizeBytes'] = apk_size
    values['installedApkSha256'] = apk_sha
    del apk_path

    r_cfg_a, cfg_size_a, cfg_sha_a = file_facts('smb_config_before', CONFIG_PATH)
    r_raw_a, raw_a = read_small_file('retained_registry_before', REGISTRY_PATH, 2097152)
    r_key_a, key_a = read_small_file('key_before', KEY_PATH, 32)
    sensitive_buffers.extend([raw_a, key_a])
    r_cfg_b, cfg_size_b, cfg_sha_b = file_facts('smb_config_after', CONFIG_PATH) if successful(r_cfg_a) else (None, None, None)
    r_key_b, key_b = read_small_file('key_after', KEY_PATH, 32) if successful(r_key_a) else (None, bytearray())
    r_raw_b, raw_b = read_small_file('retained_registry_after', REGISTRY_PATH, 2097152) if successful(r_raw_a) else (None, bytearray())
    sensitive_buffers.extend([raw_b, key_b])
    snapshot = validate_retained_registry(raw_a, raw_b, key_a, key_b)
    values.update(snapshot)
    config_stable = successful(r_cfg_a) and successful(r_cfg_b) and cfg_size_a == cfg_size_b and cfg_sha_a == cfg_sha_b
    config_matches = config_stable and cfg_size_a == 939 and cfg_sha_a == EXPECTED_CONFIG_SHA
    complete = all(successful(r) for r in (r_state, r_user, r_id, r_pm, r_pkg, r_apk, r_cfg_a, r_cfg_b, r_raw_a, r_raw_b, r_key_a, r_key_b))
    verified = complete and values['deviceOnline'] and values['androidUserIsZero'] and values['androidIdMatchesPriorTarget'] and package_metadata_match and values['installedNewApkMatches'] and config_matches and snapshot['trustedRetainedSnapshot']
    values.update({
        'sampledAtUtc': time.strftime('%Y-%m-%dT%H:%M:%SZ', time.gmtime()),
        'samplingScope': 'NEW_APK_AND_RETAINED_REGISTRY_ONLY',
        'smbConfigSizeBytes': cfg_size_a,
        'smbConfigSha256': cfg_sha_a,
        'smbConfigStableBeforeAfter': config_stable,
        'smbConfigMatchesKnownSnapshot': config_matches,
        'newApkAndTrustedRetainedSnapshotConfirmed': bool(verified),
        'idleEvaluated': False,
        'r1BusinessOutcome': 'NOT_EVALUATED',
        's2Outcome': 'NOT_EVALUATED',
        'installationPerformed': False,
        'applicationStartedOrStopped': False,
        'status': 'TRUSTED_RETAINED_SNAPSHOT' if verified else 'UNKNOWN',
    })
    return values

result = None
try:
    result = main()
except Exception as exc:
    result = {'status': 'UNKNOWN', 'phase': phase, 'errorType': type(exc).__name__,
              'sampledAtUtc': time.strftime('%Y-%m-%dT%H:%M:%SZ', time.gmtime()),
              'installationPerformed': False, 'applicationStartedOrStopped': False}
finally:
    for value in sensitive_buffers:
        clear_buffer(value)
    if result is None:
        result = {'status': 'UNKNOWN', 'phase': phase, 'errorType': 'NoResult',
                  'sampledAtUtc': time.strftime('%Y-%m-%dT%H:%M:%SZ', time.gmtime()),
                  'installationPerformed': False, 'applicationStartedOrStopped': False}
    result['scriptSha256'] = SCRIPT_SHA256
    result['firstError'] = first_error
    result['trace'] = trace
    result['commands'] = commands
    try:
        with RESULT_PATH.open('x', encoding='utf-8', newline='\n') as stream:
            json.dump(result, stream, ensure_ascii=False, indent=2)
            stream.write('\n')
        print(json.dumps(result, ensure_ascii=False, separators=(',', ':')))
    except Exception as write_error:
        print(json.dumps({'status': 'UNKNOWN', 'phase': phase,
                          'errorType': type(write_error).__name__,
                          'resultFileWritten': False,
                          'installationPerformed': False,
                          'applicationStartedOrStopped': False}, separators=(',', ':')))
