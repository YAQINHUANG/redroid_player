"""只准备固定三 stage；复用旧 prepare-build 的镜像、缓存和签名隔离。"""
import hashlib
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

SOURCE = Path('/mnt/e/Qin/ai/redroid_player')
RELATIVE_ROOT = Path('tmp/data/delivery-20261025/android-native-rebind-03')
ROOT = SOURCE / RELATIVE_ROOT
PROJECT = Path('/home/huang/build/redroid_player-delivery-20261018-01')
OLD = PROJECT / 'tmp/data/delivery-20261025/android-native-rebind-03/cache-offline-validation-01'
STAGES = {'QaSeam': 'build-qa-01', 'Candidate': 'build-candidate-01', 'ReleaseCheck': 'build-release-01'}
HELPERS = ['package_android_source_v1.ps1', 'prepare_android_native_v1.py', 'launch_android_native_v1.py']
GOLDEN = '09105C54ED0BB5ED979C5AC18BD3BE5CF5506C7C18FE2813527FDC87CFE41347'
POWERSHELL = '/mnt/d/Dev/PowerShell/7.6.4/pwsh.exe'


def sha(path):
    digest = hashlib.sha256()
    with path.open('rb') as stream:
        for block in iter(lambda: stream.read(1024 * 1024), b''):
            digest.update(block)
    return digest.hexdigest()


def save(directory, name, value):
    with (directory / name).open('x', encoding='utf-8') as stream:
        json.dump(value, stream, ensure_ascii=False, indent=2)


def regular_file(path):
    assert path.is_file() and not any(p.is_symlink() for p in [path, *path.parents]), str(path)


def resource_gate(out, action, go):
    previous_root = SOURCE / 'tmp/data/delivery-20261025/android-native-rebind-02'
    for cache_terminal in [ROOT / 'cache-acquire-01/prepare-owned-cache-outer-result.json',
                           ROOT / 'cache-acquire-02/prepare-owned-cache-outer-result.json',
                           ROOT / 'cache-acquire-03/prepare-owned-cache-outer-result.json',
                           ROOT / 'cache-acquire-03/resource-reentry-01/prepare-owned-cache-outer-result.json',
                           ROOT / 'cache-offline-validation-01/prepare-owned-cache-outer-result.json',
                           ROOT / 'cache-preparation-01/prepare-owned-cache-outer-result.json',
                           previous_root / 'cache-preparation-01/prepare-owned-cache-outer-result.json',
                           previous_root / 'cache-preparation-02/prepare-owned-cache-outer-result.json']:
        if cache_terminal.exists():
            assert json.loads(cache_terminal.read_text())['descendantsStatus'] != 'UNKNOWN_BLOCK_NEXT_HEAVY', 'CACHE_PREPARATION_DESCENDANTS_UNKNOWN'
    for evidence_root in [previous_root, ROOT]:
        for stage in STAGES.values():
            for previous_action in ['prepare', 'build', 'prepare-helper']:
                terminal = evidence_root / stage / (previous_action + '-outer-result.json')
                if terminal.exists():
                    assert json.loads(terminal.read_text())['descendantsStatus'] != 'UNKNOWN_BLOCK_NEXT_HEAVY', 'PREVIOUS_CHILD_DESCENDANTS_UNKNOWN'
    # 读取 Ubuntu 实际 VHDX 所在卷；逻辑 ext4 空闲不能替代宿主余量。
    command = r"""$os=Get-CimInstance Win32_OperatingSystem
$ubuntu=@(Get-ChildItem HKCU:/Software/Microsoft/Windows/CurrentVersion/Lxss | Get-ItemProperty | Where-Object DistributionName -eq 'Ubuntu')
if($ubuntu.Count -ne 1){throw 'Ubuntu注册身份不唯一'}
$vhd=Get-Item -LiteralPath (Join-Path $ubuntu[0].BasePath 'ext4.vhdx')
$volume=Get-Volume -FilePath $vhd.FullName
$dVolume=Get-Volume -DriveLetter D
$eVolume=Get-Volume -DriveLetter E
$heavy=@(Get-CimInstance Win32_Process | Where-Object {$_.Name -match '^(java|javac|clang|clang\+\+|cc1plus|ninja|cmake)\.exe$'} | Select-Object ProcessId,Name)
@{windowsFreeKiB=[long]$os.FreePhysicalMemory;hostDFreeBytes=[long]$dVolume.SizeRemaining;hostEFreeBytes=[long]$eVolume.SizeRemaining;hostDVolumeIdentity=[string]$dVolume.UniqueId;hostEVolumeIdentity=[string]$eVolume.UniqueId;vhdxPath=$vhd.FullName;vhdxHostFreeBytes=[long]$volume.SizeRemaining;vhdxHostVolumeIdentity=[string]$volume.UniqueId;windowsHeavy=$heavy}|ConvertTo-Json -Depth 5 -Compress"""
    host = json.loads(subprocess.check_output([POWERSHELL, '-NoProfile', '-NonInteractive', '-Command', command], text=True, timeout=20))
    available = int(next(line.split()[1] for line in Path('/proc/meminfo').read_text().splitlines() if line.startswith('MemAvailable:')))
    heavy = []
    own_chain = {os.getpid()}
    parent = os.getppid()
    while parent > 1:
        own_chain.add(parent)
        parent = int(next(line.split()[1] for line in (Path('/proc') / str(parent) / 'status').read_text().splitlines() if line.startswith('PPid:')))
    for proc in Path('/proc').iterdir():
        if proc.name.isdigit() and int(proc.name) not in own_chain:
            try:
                comm = (proc / 'comm').read_text().strip()
                argv = (proc / 'cmdline').read_bytes().replace(b'\0', b' ').decode(errors='replace')
                if comm in ['java', 'javac', 'clang', 'clang++', 'cc1plus', 'smbd', 'ndk-build', 'ninja', 'cmake'] or re.search(r'(?:prepare_android_native|launch_android_native|run_[A-Za-z0-9_]*(?:jvm|android_debug|native))_v[0-9]+\.py', argv):
                    heavy.append({'pid':proc.name, 'comm':comm})
            except FileNotFoundError:
                pass
    sample = {'epoch':time.time(), **host, 'wslMemAvailableKiB':available, 'guestDiskFree':shutil.disk_usage(PROJECT).free, 'heavy':heavy}
    save(out, action + '-resource-before.json', sample)
    budget = go['resourceBudget']
    assert budget['basis'] and all(isinstance(budget[key], int) and budget[key] >= 0 for key in ['hostDAdditionalBytes', 'hostEAdditionalBytes', 'vhdxHostAdditionalBytes', 'ext4AdditionalBytes'])
    assert host['vhdxPath'] == budget['vhdxPath']
    assert host['windowsFreeKiB'] >= 4194304 and available >= 4194304 and not heavy and not host['windowsHeavy'], 'RESOURCE_OR_SINGLE_HEAVY_GATE_NOT_MET'
    assert host['hostDFreeBytes'] - budget['hostDAdditionalBytes'] >= 10 * 1024**3
    assert host['hostEFreeBytes'] - budget['hostEAdditionalBytes'] >= 5 * 1024**3
    assert host['vhdxHostFreeBytes'] - budget['vhdxHostAdditionalBytes'] >= 5 * 1024**3
    # 三项预算表示互不重叠的增量；同卷合计，并采用该卷适用的最高底线。
    volumes = {}
    for identity, free, additional, floor in [
        (host['hostDVolumeIdentity'], host['hostDFreeBytes'], budget['hostDAdditionalBytes'], 10 * 1024**3),
        (host['hostEVolumeIdentity'], host['hostEFreeBytes'], budget['hostEAdditionalBytes'], 5 * 1024**3),
        (host['vhdxHostVolumeIdentity'], host['vhdxHostFreeBytes'], budget['vhdxHostAdditionalBytes'], 5 * 1024**3),
    ]:
        assert identity
        previous = volumes.get(identity, (free, 0, floor))
        volumes[identity] = (min(previous[0], free), previous[1] + additional, max(previous[2], floor))
    assert all(free - additional >= floor for free, additional, floor in volumes.values()), 'SAME_VOLUME_BUDGET_NOT_MET'
    assert sample['guestDiskFree'] - budget['ext4AdditionalBytes'] > 5 * 1024**3


def immutable_cache(relative):
    relative = str(relative).replace('\\', '/')
    return relative.startswith(('gradle-home/caches/modules-2/files-2.1/', 'gradle-home/wrapper/', 'robolectric-jars/')) and not relative.endswith(('.lock', '.lck', '.ok', '.part'))


def verify_inputs():
    lock = json.loads((ROOT / 'source-package-lock.json').read_text(encoding='utf-8-sig'))
    binding = json.loads((ROOT / 'package-binding.json').read_text(encoding='utf-8-sig'))
    assert lock['freezeReference'] == 'C5-ANDROID-BUILD-DEPENDENCY-CLOSURE-20261025-f61c4c8-V1'
    assert lock['packageRoot'] == binding['packageRoot'] == 'E:/Qin/ai/redroid_player/' + RELATIVE_ROOT.as_posix()
    assert lock['stages'] == STAGES
    for name, field in [('source-paths.json', 'sourcePathsSha256'), ('source-before.json', 'manifestSha256'), ('source.zip', 'packageSha256')]:
        regular_file(ROOT / name)
        assert sha(ROOT / name) == lock[field] == binding[field]
    assert {row['path'] for row in lock['helpers']} == set(HELPERS)
    for row in lock['helpers']:
        path = ROOT / row['path']; regular_file(path)
        assert path.stat().st_size == row['bytes'] and sha(path) == row['sha256']
    paths = json.loads((ROOT / 'source-paths.json').read_text(encoding='utf-8-sig'))
    rows = json.loads((ROOT / 'source-before.json').read_text(encoding='utf-8-sig'))
    assert paths == sorted(set(paths)) == [row['path'] for row in rows]
    assert len(rows) == binding['sourceFiles'] and sum(row['bytes'] for row in rows) == binding['sourceBytes']
    for row in rows:
        relative = PurePosixPath(row['path'])
        assert not relative.is_absolute() and '..' not in relative.parts and '\\' not in row['path'] and ':' not in row['path']
        path = SOURCE / row['path']; regular_file(path)
        assert path.stat().st_size == row['bytes'] and sha(path) == row['sha256'], row['path']
    assert lock['externalInputs']
    for row in lock['externalInputs']:
        path = Path(row['path']); regular_file(path)
        assert path.is_absolute() and path.stat().st_size == row['bytes'] and sha(path) == row['sha256'], row['path']
    for mode, stage in STAGES.items():
        snapshot = PROJECT / RELATIVE_ROOT / stage / 'snapshot'
        if snapshot.exists():
            verify_mirror(snapshot, rows, mode != 'QaSeam')
            copied = ROOT / stage / 'cache-inputs.json'
            assert copied.is_file(), '镜像缺不可变依赖记录'
            assert json.loads(copied.read_text()) == lock['cacheInputs']
            actual_paths = []
            for directory in ['gradle-home/caches/modules-2', 'gradle-home/wrapper', 'robolectric-jars']:
                actual_paths.extend(str(path.relative_to(snapshot.parent)).replace('\\', '/') for path in (snapshot.parent / directory).rglob('*') if path.is_file() and immutable_cache(path.relative_to(snapshot.parent)))
            assert sorted(actual_paths) == sorted(row['path'] for row in lock['cacheInputs']), '不可变依赖集合变化'
            for row in lock['cacheInputs']:
                assert immutable_cache(row['path']) and '..' not in PurePosixPath(row['path']).parts
                path = snapshot.parent / row['path']; regular_file(path)
                assert path.stat().st_size == row['bytes'] and sha(path) == row['sha256'], row['path']
    return lock, binding, rows


def verify_mirror(snapshot, rows, allow_native_replacement=False):
    for row in rows:
        path = snapshot / row['path']; regular_file(path)
        if allow_native_replacement and row['path'] == 'github/mpv-android/app/src/main/jniLibs/x86_64/libplayer.so':
            continue
        assert path.stat().st_size == row['bytes'] and sha(path) == row['sha256'], row['path']
    return {'files': len(rows), 'mirrorMatch': True, 'packageMatch': True, 'originalSourceMatch': True}


def prepare(mode):
    assert mode in STAGES
    out = ROOT / STAGES[mode]
    run = PROJECT / RELATIVE_ROOT / STAGES[mode]
    snapshot = run / 'snapshot'
    assert out.is_dir() and not run.exists()
    lock, binding, rows = verify_inputs()
    # 只能由固定 launch 入口在当次资源门通过后调用；缺许可不能准备。
    go = json.loads((out / 'run-go.json').read_text(encoding='utf-8-sig'))
    assert go['approved'] is True and go['mode'] == mode and go['stage'] == STAGES[mode]
    assert go['sourcePackageLockSha256'] == sha(ROOT / 'source-package-lock.json')
    assert go['snapshot'] == str(snapshot)
    assert 'prepare' in go['actions']
    resource_gate(out, 'prepare-helper', go)
    assert subprocess.check_output(['findmnt', '-n', '-o', 'FSTYPE', '-T', str(PROJECT)], text=True, timeout=10).strip() == 'ext4'
    snapshot.mkdir(parents=True)
    with zipfile.ZipFile(ROOT / 'source.zip') as package:
        assert len(package.namelist()) == len(rows) and set(package.namelist()) == {row['path'] for row in rows}
        for row in rows:
            destination = snapshot / row['path']; destination.parent.mkdir(parents=True, exist_ok=True)
            with package.open(row['path']) as source, destination.open('xb') as target:
                shutil.copyfileobj(source, target)
    save(out, 'mirror-before-validation.json', verify_mirror(snapshot, rows))
    cache_rows = []
    cache_metadata = []
    cache_sources = []
    for directory in ['gradle-home/caches/modules-2', 'gradle-home/wrapper', 'robolectric-jars']:
        assert (OLD / directory).is_dir()
        cache_sources.extend(path for path in (OLD / directory).rglob('*') if path.is_file())
    assert sorted(str(path.relative_to(OLD)) for path in cache_sources if immutable_cache(path.relative_to(OLD))) == sorted(row['path'] for row in lock['cacheInputs'])
    locked_cache = {row['path']:row for row in lock['cacheInputs']}
    for source in sorted(cache_sources):
        regular_file(source)
        row = {'path':str(source.relative_to(OLD)), 'sha256':sha(source), 'bytes':source.stat().st_size}
        if immutable_cache(source.relative_to(OLD)):
            assert row == locked_cache[row['path']]
        destination = run / source.relative_to(OLD); destination.parent.mkdir(parents=True, exist_ok=True)
        with source.open('rb') as stream, destination.open('xb') as target:
            shutil.copyfileobj(stream, target)
        assert sha(destination) == row['sha256'] == sha(source)
        (cache_rows if immutable_cache(source.relative_to(OLD)) else cache_metadata).append(row)
    save(out, 'cache-inputs.json', cache_rows)
    # modules-2.lock、metadata 等只记复制时身份；stage 内正常更新不冒充依赖损坏。
    save(out, 'cache-metadata-before.json', cache_metadata)
    writable = {'HOME':'home', 'GRADLE_USER_HOME':'gradle-home', 'ANDROID_USER_HOME':'android-user', 'XDG_CACHE_HOME':'xdg-cache', 'XDG_CONFIG_HOME':'xdg-config', 'XDG_DATA_HOME':'xdg-data', 'TMPDIR':'tmp', 'TMP':'tmp', 'TEMP':'tmp'}
    environment = {key: str(run / value) for key, value in writable.items()}
    environment.update({'JAVA_HOME':'/usr/lib/jvm/java-17-openjdk-amd64', 'ANDROID_HOME':'/home/huang/android-sdk', 'ANDROID_SDK_ROOT':'/home/huang/android-sdk', 'PYTHONDONTWRITEBYTECODE':'1', 'JAVA_TOOL_OPTIONS':f'-XX:+PerfDisableSharedMem -Djava.io.tmpdir={run}/tmp -Duser.home={run}/home -Drobolectric.offline=true -Drobolectric.dependency.dir={run}/robolectric-jars'})
    assert len(environment) == 14
    for value in set(writable.values()):
        (run / value).mkdir(exist_ok=True)
    golden = Path('/mnt/c/Users/huang/.android/debug.keystore'); regular_file(golden)
    golden_hash = sha(golden)
    assert golden_hash == lock['goldenSigning']['sha256'] and lock['goldenSigning']['certificateSha256'] == GOLDEN
    def certificate(path):
        private_env = os.environ.copy(); private_env['G1_DEBUG_KEY_PASSWORD'] = 'android'
        result = subprocess.run([environment['JAVA_HOME'] + '/bin/keytool', '-list', '-v', '-keystore', str(path), '-storepass:env', 'G1_DEBUG_KEY_PASSWORD', '-alias', 'androiddebugkey'], capture_output=True, text=True, env=private_env, timeout=30)
        assert result.returncode == 0, '既有 debug key 证书读取失败'
        matches = re.findall(r'SHA256:\s*([0-9A-Fa-f:]{95})', result.stdout)
        assert len(matches) == 1
        return matches[0].replace(':', '').upper()
    cert = certificate(golden)
    assert cert == GOLDEN
    copies = []
    if mode != 'ReleaseCheck':
        for destination in [run / 'android-user/debug.keystore', run / 'home/.android/debug.keystore']:
            destination.parent.mkdir(parents=True, exist_ok=True)
            with golden.open('rb') as source, destination.open('xb') as target:
                shutil.copyfileobj(source, target)
            destination.chmod(0o600)
            assert sha(destination) == golden_hash and certificate(destination) == cert
            copies.append({'path': str(destination), 'sha256': golden_hash})
    assert sha(golden) == golden_hash
    with (snapshot / 'github/mpv-android/local.properties').open('x', encoding='utf-8') as stream:
        stream.write('sdk.dir=/home/huang/android-sdk\n')
    save(out, 'build-environment.json', {'mode':mode, 'stage':STAGES[mode], 'packageRoot':binding['packageRoot'], 'environment':environment, 'snapshot':str(snapshot), 'sourceManifestSha256':binding['manifestSha256'], 'packageSha256':binding['packageSha256'], 'sourcePackageLockSha256':sha(ROOT / 'source-package-lock.json'), 'goldenSigning':{'source':str(golden), 'sha256':golden_hash, 'certificateSha256':cert, 'copies':copies}})
    save(out, 'mirror-after-preparation-validation.json', verify_mirror(snapshot, rows))
    verify_inputs()
    save(out, 'preparation-result.json', {'status':'PREPARED_ONLY_NOT_TEST_PASS', 'mode':mode, 'sourceFiles':len(rows), 'cacheInputs':len(cache_rows), 'build':'NOT_RUN'})
    return 0


def prepare_main():
    start = time.time(); out = None; first_error = None; exit_code = 1
    descendants = 'NOT_STARTED'
    try:
        assert len(sys.argv) == 2 and sys.argv[1] in STAGES
        out = ROOT / STAGES[sys.argv[1]]
        exit_code = prepare(sys.argv[1])
        descendants = 'INTERNAL_COMMANDS_EXITED'
    except Exception as error:
        first_error = {'type':type(error).__name__, 'message':str(error), 'traceback':traceback.format_exc()}
        if type(error).__name__ == 'TimeoutExpired':
            exit_code = 124
            descendants = 'UNKNOWN_BLOCK_NEXT_HEAVY'
    finally:
        terminal = {'outerExitCode':exit_code, 'childExitCode':None, 'firstError':first_error, 'guardError':None, 'descendantsStatus':descendants, 'startEpoch':start, 'endEpoch':time.time(), 'status':'PREPARED_ONLY_NOT_TEST_PASS' if exit_code == 0 else 'FAILED_NOT_PUBLISHED'}
        if out is not None and out.is_dir():
            try:
                save(out, 'prepare-helper-outer-result.json', terminal)
            except Exception as error:
                terminal['recordError'] = {'type':type(error).__name__, 'message':str(error)}
                if first_error is None:
                    terminal['firstError'] = terminal['recordError']
                terminal['outerExitCode'] = exit_code = exit_code or 1
                terminal['status'] = 'FAILED_NOT_PUBLISHED'
        print(json.dumps(terminal, ensure_ascii=False), flush=True)
    return exit_code


if __name__ == '__main__':
    raise SystemExit(prepare_main())
