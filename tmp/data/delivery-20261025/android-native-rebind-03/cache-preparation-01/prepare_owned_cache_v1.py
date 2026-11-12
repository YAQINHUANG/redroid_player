"""固定03源包的离线构建依赖准备；准备APK只作闭包副产物。"""
from collections import Counter
import json
import os
from pathlib import Path, PurePosixPath
import re
import shutil
import subprocess
import sys
import time
import traceback
import zipfile

sys.dont_write_bytecode = True
sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import prepare_android_native_v1 as stage_helper
from prepare_android_native_v1 import ROOT, PROJECT, RELATIVE_ROOT, SOURCE, sha, save, regular_file, verify_mirror, resource_gate, immutable_cache

OUT = ROOT / 'cache-preparation-01'
SEED = PROJECT / RELATIVE_ROOT / 'cache-preparation-01'
SNAPSHOT = SEED / 'snapshot'
INIT = OUT / 'resolve_build_dependencies_v1.gradle'
INITIAL_CACHE = PROJECT / 'tmp/data/delivery-20261018/recovery-startup/jvm-linux-ext4-map-01'
INITIAL_LOCK = SOURCE / 'tmp/data/delivery-20261025/android-native-rebind/source-package-lock.json'
INITIAL_LOCK_SHA256 = '6c9ddb723b644570f922c73a4d7a2c109233e9dd61460073cf076c0f62640d49'
BASE_CACHE = PROJECT / 'tmp/data/delivery-20261025/android-native-rebind-02/cache-preparation-02'
BASE_LOCK = SOURCE / 'tmp/data/delivery-20261025/android-native-rebind-02/source-package-lock.json'
BASE_LOCK_SHA256 = '4a1e2b671aa046e62554779b0c2e6a7843404de855b23eae4a1030897233aca0'
FREEZE = 'C5-ANDROID-BUILD-DEPENDENCY-CLOSURE-20261025-f61c4c8-V1'
INPUT_SNAPSHOT = OUT / 'build-input-snapshot-v1.json'
PROFILE_FREEZE = SOURCE / 'tmp/data/delivery-20261025/android-native-rebind-02/build-tool-diagnosis-01/local-c4-c5-profile03-freeze-v1.json'
FROZEN_PS_MANIFEST = ROOT / 'frozen-before-profile03-01/manifest.json'
PACKAGE_ROOT = 'E:/Qin/ai/redroid_player/tmp/data/delivery-20261025/android-native-rebind-03'
JAR_RELATIVE = Path('gradle-home/caches/modules-2/files-2.1/com.google.guava/listenablefuture/1.0/c949a840a6acbc5268d088e47b04177bf90b3cad/listenablefuture-1.0.jar')
JAR_SHA256 = 'e4ad7607e5c0477c6f890ef26a49cb8d1bb4dffb650bab4502afee64644e3069'
LINUX_JAR = {'path':'gradle-home/caches/modules-2/files-2.1/com.android.tools.build/aapt2/9.1.1-14792394/d462fcfbc3386124d52e8cdffee6bee2f39b816e/aapt2-9.1.1-14792394-linux.jar', 'bytes':2331128, 'sha256':'e7ae17af6e4093c771243e82d66462353de87befaac206bfb43e557ac1c34440'}
GOLDEN_KEY = Path('/mnt/c/Users/huang/.android/debug.keystore')
GOLDEN_CERTIFICATE = '09105C54ED0BB5ED979C5AC18BD3BE5CF5506C7C18FE2813527FDC87CFE41347'
CONFIGURATIONS = {'defaultQaRuntimeClasspath', 'defaultQaAndroidTestRuntimeClasspath', 'defaultDebugRuntimeClasspath', 'defaultReleaseRuntimeClasspath'}
CACHE_DIRECTORIES = ['gradle-home/caches/modules-2', 'gradle-home/wrapper', 'robolectric-jars']
ASSEMBLE_TASKS = [':app:assembleDefaultQa', ':app:assembleDefaultQaAndroidTest', ':app:assembleDefaultDebug', ':app:assembleDefaultRelease']


def remaining(deadline):
    seconds = deadline - time.monotonic()
    if seconds <= 0:
        raise TimeoutError('构建依赖准备总时限1800秒已到')
    return seconds


def snapshot_sources(snapshot):
    assert snapshot['freezeReference'] == FREEZE
    sources = snapshot['sources']
    expected = [('base02', BASE_CACHE), ('linux-aapt2', INITIAL_CACHE)]
    assert len(sources) == len(expected)
    for source, (identity, root) in zip(sources, expected):
        assert source['id'] == identity and source['sourceRoot'] == str(root)
        rows = source['rows']
        assert rows and [row['path'] for row in rows] == sorted(set(row['path'] for row in rows))
        for row in rows:
            path = PurePosixPath(row['path'])
            assert path.parts and path.as_posix() == row['path'] and not path.is_absolute() and '..' not in path.parts and '\\' not in row['path'] and ':' not in row['path']
            assert set(row) == {'path', 'bytes', 'sha256'} and type(row['bytes']) is int and row['bytes'] >= 0
            assert len(row['sha256']) == 64 and all(char in '0123456789abcdef' for char in row['sha256'])
            assert any(row['path'].startswith(directory + '/') for directory in CACHE_DIRECTORIES)
        if identity == 'linux-aapt2':
            assert rows == [LINUX_JAR], '仅允许恢复旧锁精确Linux AAPT2'
    return sources


def source_inventory(source, deadline):
    base = Path(source['sourceRoot'])
    assert base.is_dir() and not any(path.is_symlink() for path in [base, *base.parents])
    if source['id'] == 'base02':
        artifacts, metadata = cache_inventory(base, deadline)
        return sorted(artifacts + metadata, key=lambda row:row['path'])
    assert source['id'] == 'linux-aapt2'
    path = base / LINUX_JAR['path']; regular_file(path); remaining(deadline)
    return [{'path':LINUX_JAR['path'], 'bytes':path.stat().st_size, 'sha256':sha(path)}]


def snapshot_cache_rows(snapshot):
    rows = []
    for source in snapshot_sources(snapshot):
        for row in source['rows']:
            name = PurePosixPath(row['path']).name
            if row['path'].startswith('gradle-home/caches/modules-2/') and (name.endswith('.lock') or name == 'gc.properties'):
                continue
            rows.append(row)
    return sorted(rows, key=lambda row:row['path'])


def expected_cache_inputs(initial, base):
    old_rows = initial['cacheInputs']; base_rows = base['cacheInputs']
    assert len(old_rows) == 1071 and len(base_rows) == 1092
    def multiset(rows):
        return Counter((row['path'], row['bytes'], row['sha256']) for row in rows)
    union = multiset(old_rows) | multiset(base_rows)
    assert sum(union.values()) == 1093 and len({row[0] for row in union}) == 1093, '旧新锁完整并集必须1093且无同路径冲突'
    rows = sorted([{'path':path, 'bytes':size, 'sha256':digest} for path, size, digest in union.elements()], key=lambda row:row['path'])
    assert [row for row in rows if row not in base_rows] == [LINUX_JAR]
    return rows


def verify_bootstrap_inputs(deadline=None):
    # 最终source-package-lock依赖本次预检结果；bootstrap只消费已封包及Root准备GO。
    go_path = OUT / 'preparation-go.json'
    regular_file(go_path)
    go = json.loads(go_path.read_text(encoding='utf-8-sig'))
    assert go['approved'] is True and go['freezeReference'] == FREEZE
    assert go['packageRoot'] == PACKAGE_ROOT and go['seedRoot'] == str(SEED) and go['snapshot'] == str(SNAPSHOT)
    for path, field in [(INPUT_SNAPSHOT, 'inputSnapshotSha256'), (PROFILE_FREEZE, 'profileFreezeSha256'), (FROZEN_PS_MANIFEST, 'frozenPsManifestSha256')]:
        regular_file(path)
        assert sha(path) == go[field]
    freeze = json.loads(PROFILE_FREEZE.read_text(encoding='utf-8-sig'))
    assert freeze['freezeReference'] == FREEZE
    regular_file(ROOT / 'package-go.json')
    assert sha(ROOT / 'package-go.json') == go['packageGoSha256']
    package_go = json.loads((ROOT / 'package-go.json').read_text(encoding='utf-8-sig'))
    assert package_go['freezeReference'] == FREEZE and package_go['packageRoot'] == PACKAGE_ROOT
    assert package_go['sourceWritersClosed'] is True and package_go['helperReviewPassed'] is True
    snapshot = json.loads(INPUT_SNAPSHOT.read_text(encoding='utf-8-sig'))
    snapshot_sources(snapshot)
    for path, field in [(Path(__file__), 'preparerSha256'), (INIT, 'initSha256'), (Path(stage_helper.__file__), 'prepareHelperSha256')]:
        regular_file(path)
        assert sha(path) == go[field]
    binding = json.loads((ROOT / 'package-binding.json').read_text(encoding='utf-8-sig'))
    assert binding['packageRoot'] == PACKAGE_ROOT
    for name, field in [('source-paths.json', 'sourcePathsSha256'), ('source-before.json', 'manifestSha256'), ('source.zip', 'packageSha256')]:
        path = ROOT / name; regular_file(path)
        assert sha(path) == go[field] == binding[field]
    paths = json.loads((ROOT / 'source-paths.json').read_text(encoding='utf-8-sig'))
    rows = json.loads((ROOT / 'source-before.json').read_text(encoding='utf-8-sig'))
    assert paths and paths == sorted(set(paths)) == [row['path'] for row in rows]
    assert len(rows) == binding['sourceFiles'] and sum(row['bytes'] for row in rows) == binding['sourceBytes']
    for row in rows:
        if deadline is not None:
            remaining(deadline)
        path = PurePosixPath(row['path'])
        assert not path.is_absolute() and '..' not in path.parts and '\\' not in row['path'] and ':' not in row['path']
        source = SOURCE / row['path']; regular_file(source)
        assert source.stat().st_size == row['bytes'] and sha(source) == row['sha256']
    regular_file(INITIAL_LOCK)
    assert sha(INITIAL_LOCK) == go['initialCacheLockSha256'] == INITIAL_LOCK_SHA256
    initial = json.loads(INITIAL_LOCK.read_text())
    for row in initial['externalInputs']:
        if deadline is not None:
            remaining(deadline)
        path = Path(row['path']); regular_file(path)
        assert path.stat().st_size == row['bytes'] and sha(path) == row['sha256']
    regular_file(BASE_LOCK)
    assert sha(BASE_LOCK) == go['baseCacheLockSha256'] == BASE_LOCK_SHA256
    base = json.loads(BASE_LOCK.read_text(encoding='utf-8-sig'))
    assert base['packageRoot'] == 'E:/Qin/ai/redroid_player/tmp/data/delivery-20261025/android-native-rebind-02'
    expected = expected_cache_inputs(initial, base)
    assert [row for row in snapshot_cache_rows(snapshot) if immutable_cache(row['path'])] == expected
    selected = [row for row in snapshot_cache_rows(snapshot) if row['path'] == JAR_RELATIVE.as_posix()]
    assert selected == [{'path':JAR_RELATIVE.as_posix(), 'bytes':3149, 'sha256':JAR_SHA256}]
    regular_file(GOLDEN_KEY)
    assert sha(GOLDEN_KEY) == base['goldenSigning']['sha256'] and base['goldenSigning']['certificateSha256'] == GOLDEN_CERTIFICATE
    assert go['goldenSigning'] == base['goldenSigning']
    inventory_deadline = deadline if deadline is not None else time.monotonic() + 1800
    for source in snapshot_sources(snapshot):
        assert source_inventory(source, inventory_deadline) == source['rows'], '补充缓存源集合或字节变化：' + source['id']
    return go, rows, initial, snapshot


def cache_inventory(base, deadline):
    artifacts = []; metadata = []
    for directory in CACHE_DIRECTORIES:
        cache_root = base / directory
        assert cache_root.is_dir() and not any(path.is_symlink() for path in [cache_root, *cache_root.parents])
        for path in sorted(cache_root.rglob('*')):
            remaining(deadline)
            assert not path.is_symlink(), str(path)
            if path.is_dir():
                continue
            regular_file(path)
            relative = path.relative_to(base).as_posix()
            row = {'path':relative, 'bytes':path.stat().st_size, 'sha256':sha(path)}
            (artifacts if immutable_cache(relative) else metadata).append(row)
    return sorted(artifacts, key=lambda row:row['path']), sorted(metadata, key=lambda row:row['path'])


def validate_runtime_report(report):
    assert report['status'] == 'PASS' and not report['failures'] and report['gradleVersion'] == '9.3.1' and report['javaVersion']
    configurations = report['configurations']
    assert len(configurations) == 4 and {item['name'] for item in configurations} == CONFIGURATIONS
    for item in configurations:
        assert item['status'] == 'PASS' and not item['failures'] and item['artifacts'] and item['artifactFiles']
        for row in item['artifactFiles']:
            path = Path(row['path']); regular_file(path)
            assert path.is_absolute() and path.resolve().is_relative_to(SEED.resolve())
            assert row['bytes'] > 0 and path.stat().st_size == row['bytes'] and sha(path) == row['sha256']
        if item['name'] == 'defaultQaRuntimeClasspath':
            selected = item['selectedListenablefuture']
            assert (selected['group'], selected['module'], selected['version']) == ('com.google.guava', 'listenablefuture', '1.0')
            assert selected['bytes'] == 3149 and selected['sha256'] == JAR_SHA256
            path = Path(selected['path']); regular_file(path)
            assert path.resolve().is_relative_to(SEED.resolve()) and path.stat().st_size == 3149 and sha(path) == JAR_SHA256
            assert any(row['path'] == selected['path'] and row['sha256'] == JAR_SHA256 for row in item['artifactFiles'])
    tool = report['linuxAapt2']
    assert (tool['group'], tool['module'], tool['version'], tool['classifier'], tool['extension']) == ('com.android.tools.build', 'aapt2', '9.1.1-14792394', 'linux', 'jar')
    assert tool['bytes'] == LINUX_JAR['bytes'] and tool['sha256'] == LINUX_JAR['sha256']
    path = Path(tool['path']); regular_file(path)
    assert path == SEED / LINUX_JAR['path'] and path.stat().st_size == tool['bytes'] and sha(path) == tool['sha256']
    assert (tool['entry'], tool['elfMagic'], tool['elfClass'], tool['elfMachine']) == ('aapt2', '7f454c46', 2, 62)
    with zipfile.ZipFile(path) as package:
        assert package.namelist().count('aapt2') == 1
        with package.open('aapt2') as executable:
            header = executable.read(20)
        assert header[:4] == b'\x7fELF' and header[4] == 2 and header[5] == 1 and int.from_bytes(header[18:20], 'little') == 62
    return report


def validate_build_report(report):
    assert report['status'] == 'PASS' and not report['failures'] and report['gradleVersion'] == '9.3.1' and report['javaVersion']
    assert report['seedRoot'] == str(SEED) and report['snapshot'] == str(SNAPSHOT)
    assert report['requestedTasks'] == ASSEMBLE_TASKS and report['rerunTasks'] is True
    tasks = report['tasks']
    assert len(tasks) == 4 and {row['path'] for row in tasks} == set(ASSEMBLE_TASKS)
    for row in tasks:
        assert row['graphPresent'] is True and row['executed'] is True and row['failure'] is None and row['status'] == 'PASS'
    assert report['resolvedArtifacts']
    regular_file(INITIAL_LOCK)
    assert sha(INITIAL_LOCK) == INITIAL_LOCK_SHA256
    external = {row['path']:row for row in json.loads(INITIAL_LOCK.read_text(encoding='utf-8-sig'))['externalInputs']}
    for row in report['resolvedArtifacts']:
        path = Path(row['path']); regular_file(path)
        assert path.is_absolute()
        if not path.resolve().is_relative_to(SEED.resolve()):
            assert {'path':row['path'], 'bytes':row['bytes'], 'sha256':row['sha256']} == external[row['path']], '构建工件不在owned seed或原锁外部工具白名单'
        assert row['bytes'] > 0 and path.stat().st_size == row['bytes'] and sha(path) == row['sha256']
    return report


def key_certificate(path, environment, deadline):
    private_env = os.environ.copy(); private_env.update(environment); private_env['G1_DEBUG_KEY_PASSWORD'] = 'android'
    command = [environment['JAVA_HOME'] + '/bin/keytool', '-list', '-v', '-keystore', str(path), '-storepass:env', 'G1_DEBUG_KEY_PASSWORD', '-alias', 'androiddebugkey']
    result = subprocess.run(command, capture_output=True, text=True, env=private_env, timeout=min(30, remaining(deadline)))
    assert result.returncode == 0, '既有debug key证书读取失败'
    certificates = re.findall(r'SHA256:\s*([0-9A-Fa-f:]{95})', result.stdout)
    assert len(certificates) == 1
    return certificates[0].replace(':', '').upper()


def prepare_signing(environment, signing, deadline):
    regular_file(GOLDEN_KEY)
    assert sha(GOLDEN_KEY) == signing['sha256'] and key_certificate(GOLDEN_KEY, environment, deadline) == GOLDEN_CERTIFICATE
    copies = []
    for path in [SEED / 'android-user/debug.keystore', SEED / 'home/.android/debug.keystore']:
        path.parent.mkdir(parents=True, exist_ok=True)
        with GOLDEN_KEY.open('rb') as source, path.open('xb') as target:
            shutil.copyfileobj(source, target)
        path.chmod(0o600)
        assert path.stat().st_mode & 0o777 == 0o600
        assert sha(path) == signing['sha256'] and key_certificate(path, environment, deadline) == GOLDEN_CERTIFICATE
        copies.append({'path':str(path), 'sha256':sha(path), 'certificateSha256':GOLDEN_CERTIFICATE, 'mode':'0600'})
    assert sha(GOLDEN_KEY) == signing['sha256']
    return {'source':str(GOLDEN_KEY), **signing, 'copies':copies, 'newKeyGenerated':False, 'status':'EXISTING_GOLDEN_COPIED_PRIVATE_ONLY'}


def verify_preparation_signing(record, environment, deadline):
    assert sha(GOLDEN_KEY) == record['sha256'] and key_certificate(GOLDEN_KEY, environment, deadline) == GOLDEN_CERTIFICATE
    for row in record['copies']:
        path = Path(row['path']); regular_file(path)
        assert sha(path) == row['sha256'] and path.stat().st_mode & 0o777 == 0o600
        assert key_certificate(path, environment, deadline) == GOLDEN_CERTIFICATE


def preparation_apks(environment, deadline):
    apks = []
    for path in sorted((SNAPSHOT / 'github/mpv-android/app/build/outputs/apk').rglob('*.apk')):
        regular_file(path); remaining(deadline)
        command = [environment['ANDROID_HOME'] + '/build-tools/36.0.0/apksigner', 'verify', '--print-certs', str(path)]
        private_env = os.environ.copy(); private_env.update(environment)
        result = subprocess.run(command, capture_output=True, text=True, env=private_env, timeout=min(30, remaining(deadline)))
        unsigned = 'release' in path.parts
        certificates = re.findall(r'certificate SHA-256 digest:\s*([0-9A-Fa-f]{64})', result.stdout)
        if unsigned:
            assert result.returncode != 0 and not certificates, '准备Release必须保持unsigned'
        else:
            assert result.returncode == 0 and certificates and all(value.upper() == GOLDEN_CERTIFICATE for value in certificates)
        apks.append({'path':str(path), 'bytes':path.stat().st_size, 'sha256':sha(path), 'status':'PREPARATION_ONLY', 'unsigned':unsigned, 'certificateSha256':[value.upper() for value in certificates], 'signingCommand':command, 'signingExitCode':result.returncode, 'signingStdout':result.stdout, 'signingStderr':result.stderr})
    assert apks and any(row['unsigned'] for row in apks) and any(not row['unsigned'] for row in apks)
    return {'status':'PREPARATION_ONLY_NOT_CANDIDATE', 'nativeBuild':'NOT_RUN', 'installed':False, 'apks':apks}


def main():
    start = time.time(); deadline = time.monotonic() + 1800
    first_error = None; guard_error = None; child_exit = None; outer_exit = 1
    descendants = 'NOT_STARTED'; before = None; source_rows = None; go_hash = None; input_snapshot = None
    signing = None; environment = None; phase_exits = []; phase = 'prepare'; seed_started = False
    try:
        assert len(sys.argv) == 1 and OUT.is_dir() and not SEED.exists()
        for name in ['prepare-owned-cache-outer-result.json', 'runtime-artifacts-report.json', 'build-dependencies-report.json', 'preflight-command.json', 'assemble-command.json', 'gradle-phase1.log', 'gradle-phase2.log', 'cache-original-before.json', 'cache-original-after.json', 'cache-inputs-after.json', 'cache-metadata-after.json', 'bootstrap-inputs.json', 'runtime-env.json', 'raw-phase1-gradle-exit.json', 'raw-phase2-gradle-exit.json', 'source-mirror-after.json', 'preparation-signing.json', 'preparation-apks.json']:
            assert not (OUT / name).exists(), '不覆盖准备证据：' + name
        go, source_rows, initial, input_snapshot = verify_bootstrap_inputs(deadline)
        remaining(deadline)
        go_hash = sha(OUT / 'preparation-go.json')
        resource_gate(OUT, 'cache-preparation', go)
        assert subprocess.check_output(['findmnt', '-n', '-o', 'FSTYPE', '-T', str(PROJECT)], text=True, timeout=min(10, remaining(deadline))).strip() == 'ext4'
        before = cache_inventory(INITIAL_CACHE, deadline)
        assert before[0] == sorted(initial['cacheInputs'], key=lambda row:row['path'])
        save(OUT, 'cache-original-before.json', {'artifacts':before[0], 'metadata':before[1], 'source':str(INITIAL_CACHE)})
        save(OUT, 'bootstrap-inputs.json', {'preparationGoSha256':go_hash, 'initialCacheLockSha256':INITIAL_LOCK_SHA256, 'baseCacheLockSha256':BASE_LOCK_SHA256, 'inputSnapshotSha256':go['inputSnapshotSha256'], 'preparerSha256':sha(Path(__file__)), 'initSha256':sha(INIT), 'prepareHelperPath':str(stage_helper.__file__), 'prepareHelperSha256':sha(Path(stage_helper.__file__)), 'sourcePathsSha256':go['sourcePathsSha256'], 'manifestSha256':go['manifestSha256'], 'packageSha256':go['packageSha256'], 'goldenSigning':go['goldenSigning'], 'cacheSources':input_snapshot['sources']})
        SNAPSHOT.mkdir(parents=True)
        seed_started = True
        with zipfile.ZipFile(ROOT / 'source.zip') as package:
            assert len(package.namelist()) == len(source_rows) and set(package.namelist()) == {row['path'] for row in source_rows}
            for row in source_rows:
                remaining(deadline)
                destination = SNAPSHOT / row['path']; destination.parent.mkdir(parents=True, exist_ok=True)
                with package.open(row['path']) as source, destination.open('xb') as target:
                    shutil.copyfileobj(source, target)
        verify_mirror(SNAPSHOT, source_rows)
        for cache_source in snapshot_sources(input_snapshot):
            for row in cache_source['rows']:
                remaining(deadline)
                name = PurePosixPath(row['path']).name
                if row['path'].startswith('gradle-home/caches/modules-2/') and (name.endswith('.lock') or name == 'gc.properties'):
                    continue
                source = Path(cache_source['sourceRoot']) / row['path']
                destination = SEED / row['path']
                regular_file(source)
                assert source.stat().st_size == row['bytes'] and sha(source) == row['sha256']
                destination.parent.mkdir(parents=True, exist_ok=True)
                with source.open('rb') as stream, destination.open('xb') as target:
                    shutil.copyfileobj(stream, target)
                assert destination.stat().st_size == row['bytes'] and sha(destination) == row['sha256'] == sha(source)
        for cache_source in snapshot_sources(input_snapshot):
            assert source_inventory(cache_source, deadline) == cache_source['rows'], '复制期间补充缓存源变化：' + cache_source['id']
        seed_before = cache_inventory(SEED, deadline)
        expected_rows = snapshot_cache_rows(input_snapshot)
        assert seed_before == ([row for row in expected_rows if immutable_cache(row['path'])], [row for row in expected_rows if not immutable_cache(row['path'])]), '完整seed复制集合不符'
        writable = {'HOME':'home', 'GRADLE_USER_HOME':'gradle-home', 'ANDROID_USER_HOME':'android-user', 'XDG_CACHE_HOME':'xdg-cache', 'XDG_CONFIG_HOME':'xdg-config', 'XDG_DATA_HOME':'xdg-data', 'TMPDIR':'tmp', 'TMP':'tmp', 'TEMP':'tmp'}
        environment = {key:str(SEED / value) for key, value in writable.items()}
        environment.update({'JAVA_HOME':'/usr/lib/jvm/java-17-openjdk-amd64', 'ANDROID_HOME':'/home/huang/android-sdk', 'ANDROID_SDK_ROOT':'/home/huang/android-sdk', 'PYTHONDONTWRITEBYTECODE':'1', 'JAVA_TOOL_OPTIONS':f'-XX:+PerfDisableSharedMem -Djava.io.tmpdir={SEED}/tmp -Duser.home={SEED}/home -Drobolectric.offline=true -Drobolectric.dependency.dir={SEED}/robolectric-jars'})
        assert len(environment) == 14
        for directory in set(writable.values()):
            (SEED / directory).mkdir(exist_ok=True)
        with (SNAPSHOT / 'github/mpv-android/local.properties').open('x') as stream:
            stream.write('sdk.dir=/home/huang/android-sdk\n')
        save(OUT, 'runtime-env.json', environment)
        phase = 'phase1-gradle'
        options = ['--init-script', str(INIT), '--offline', '--no-daemon', '--no-build-cache', '--no-configuration-cache', '--max-workers=1', '--stacktrace']
        command = ['bash', './gradlew', ':app:verifyDeliveryBuildDependencies'] + options
        save(OUT, 'preflight-command.json', {'argv':command, 'cwd':str(SNAPSHOT / 'github/mpv-android'), 'environment':environment, 'startEpoch':start, 'timeoutSeconds':remaining(deadline), 'networkActions':0})
        current = os.environ.copy(); current.update(environment)
        with (OUT / 'gradle-phase1.log').open('x') as log:
            result = subprocess.run(command, cwd=SNAPSHOT / 'github/mpv-android', env=current, stdout=log, stderr=subprocess.STDOUT, timeout=remaining(deadline))
        child_exit = result.returncode; descendants = 'DIRECT_CHILD_EXITED'
        phase_exits.append({'phase':phase, 'exitCode':child_exit})
        if child_exit != 0:
            first_error = {'phase':phase, 'exitCode':child_exit}
        save(OUT, 'raw-phase1-gradle-exit.json', {'exitCode':child_exit, 'endEpoch':time.time()})
        if child_exit == 0:
            validate_runtime_report(json.loads((OUT / 'runtime-artifacts-report.json').read_text(encoding='utf-8')))
            phase = 'phase2-signing'
            signing = prepare_signing(environment, go['goldenSigning'], deadline)
            save(OUT, 'preparation-signing.json', signing)
            resource_gate(OUT, 'cache-assemble', go)
            phase = 'phase2-gradle'
            command = ['bash', './gradlew'] + ASSEMBLE_TASKS + options + ['--rerun-tasks']
            save(OUT, 'assemble-command.json', {'argv':command, 'cwd':str(SNAPSHOT / 'github/mpv-android'), 'environment':environment, 'startEpoch':time.time(), 'timeoutSeconds':remaining(deadline), 'networkActions':0, 'outputs':'PREPARATION_ONLY_NOT_CANDIDATE', 'nativeBuild':'NOT_RUN'})
            child_exit = None
            with (OUT / 'gradle-phase2.log').open('x') as log:
                result = subprocess.run(command, cwd=SNAPSHOT / 'github/mpv-android', env=current, stdout=log, stderr=subprocess.STDOUT, timeout=remaining(deadline))
            child_exit = result.returncode; descendants = 'DIRECT_CHILD_EXITED'
            phase_exits.append({'phase':phase, 'exitCode':child_exit})
            if child_exit != 0:
                first_error = {'phase':phase, 'exitCode':child_exit}
            save(OUT, 'raw-phase2-gradle-exit.json', {'exitCode':child_exit, 'endEpoch':time.time()})
            if child_exit == 0:
                phase = 'phase2-postbuild'
                validate_build_report(json.loads((OUT / 'build-dependencies-report.json').read_text(encoding='utf-8')))
                save(OUT, 'preparation-apks.json', preparation_apks(environment, deadline))
    except Exception as error:
        first_error = first_error or {'phase':phase, 'type':type(error).__name__, 'message':str(error), 'traceback':traceback.format_exc()}
        if type(error).__name__ in ['TimeoutExpired', 'TimeoutError']:
            descendants = 'UNKNOWN_BLOCK_NEXT_HEAVY'
    finally:
        try:
            if source_rows is not None:
                remaining(deadline)
                verify_bootstrap_inputs(deadline)
                assert sha(OUT / 'preparation-go.json') == go_hash
                if SNAPSHOT.exists():
                    save(OUT, 'source-mirror-after.json', verify_mirror(SNAPSHOT, source_rows))
            if before is not None:
                after = cache_inventory(INITIAL_CACHE, deadline)
                save(OUT, 'cache-original-after.json', {'artifacts':after[0], 'metadata':after[1]})
                assert after == before, '原缓存前后变化'
            if input_snapshot is not None:
                for source in snapshot_sources(input_snapshot):
                    assert source_inventory(source, deadline) == source['rows'], '预检后补充缓存源变化：' + source['id']
            if seed_started:
                if signing is not None:
                    verify_preparation_signing(signing, environment, deadline)
                else:
                    for key in [SEED / 'android-user/debug.keystore', SEED / 'home/.android/debug.keystore']:
                        if key.exists():
                            regular_file(key)
                            assert sha(key) == go['goldenSigning']['sha256'] and key.stat().st_mode & 0o777 == 0o600
                artifacts, metadata = cache_inventory(SEED, deadline)
                save(OUT, 'cache-inputs-after.json', artifacts)
                save(OUT, 'cache-metadata-after.json', metadata)
                expected = [row for row in snapshot_cache_rows(input_snapshot) if immutable_cache(row['path'])]
                assert artifacts == expected, 'seed不可变工件变化或缺项'
            if child_exit == 0 and len(phase_exits) == 2:
                report = json.loads((OUT / 'runtime-artifacts-report.json').read_text())
                validate_runtime_report(report)
                validate_build_report(json.loads((OUT / 'build-dependencies-report.json').read_text()))
                assert (OUT / 'preparation-apks.json').is_file() and signing is not None
                remaining(deadline)
        except Exception as error:
            guard_error = {'phase':'postguard', 'type':type(error).__name__, 'message':str(error), 'traceback':traceback.format_exc()}
            first_error = first_error or guard_error
            if type(error).__name__ in ['TimeoutExpired', 'TimeoutError']:
                descendants = 'UNKNOWN_BLOCK_NEXT_HEAVY'
        outer_exit = 0 if len(phase_exits) == 2 and all(row['exitCode'] == 0 for row in phase_exits) and first_error is None and guard_error is None else child_exit if child_exit is not None and child_exit > 0 else 1
        if descendants == 'UNKNOWN_BLOCK_NEXT_HEAVY':
            outer_exit = 124
        terminal = {'status':'BUILD_DEPENDENCIES_VERIFIED_PREPARATION_ONLY' if outer_exit == 0 else 'FAILED_NOT_PUBLISHED', 'outerExitCode':outer_exit, 'childExitCode':child_exit, 'phaseExits':phase_exits, 'firstError':first_error, 'guardError':guard_error, 'descendantsStatus':descendants, 'startEpoch':start, 'endEpoch':time.time(), 'networkActions':0, 'nativeBuild':'NOT_RUN', 'build':'PREPARATION_ASSEMBLE_ATTEMPTED' if len(phase_exits) == 2 or phase == 'phase2-gradle' else 'NOT_RUN', 'signing':'EXISTING_GOLDEN_PRIVATE_ONLY' if signing is not None else 'NOT_COMPLETED', 'candidate':'NOT_CREATED', 'installed':False}
        if OUT.is_dir():
            try:
                save(OUT, 'prepare-owned-cache-outer-result.json', terminal)
            except Exception as error:
                terminal['recordError'] = {'type':type(error).__name__, 'message':str(error)}
                terminal['firstError'] = first_error or terminal['recordError']
                terminal['outerExitCode'] = outer_exit = outer_exit or 1
                terminal['status'] = 'FAILED_NOT_PUBLISHED'
        print(json.dumps(terminal, ensure_ascii=False), flush=True)
    return outer_exit


if __name__ == '__main__':
    raise SystemExit(main())
