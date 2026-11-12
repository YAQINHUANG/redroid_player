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
RELATIVE_ROOT = Path('tmp/data/delivery-20261030/android-source-closure-04')
ROOT = SOURCE / RELATIVE_ROOT
PROJECT = Path('/home/huang/build/redroid_player-delivery-20261018-01')
OLD = PROJECT / 'tmp/data/delivery-20261030/android-source-closure-04/cache-offline-validation-01'
STAGES = {'QaSeam': 'build-qa-01', 'Candidate': 'build-candidate-01', 'ReleaseCheck': 'build-release-01'}
HELPERS = ['package_android_source_v1.ps1', 'prepare_android_native_v1.py', 'launch_android_native_v1.py']
GOLDEN = '09105C54ED0BB5ED979C5AC18BD3BE5CF5506C7C18FE2813527FDC87CFE41347'
POWERSHELL = '/mnt/d/Dev/PowerShell/7.6.4/pwsh.exe'
FREEZE = 'C5-ANDROID-SOURCE-CLOSURE-04-S1-S4-20261030-V1'
JAVA_HOME = Path('/usr/lib/jvm/java-17-openjdk-amd64')
SDK_SOURCE = Path('/home/huang/android-sdk')
GRADLE_DISTRIBUTION = PROJECT / 'tmp/data/delivery-20261018/recovery-startup/jvm-linux-ext4-map-01/gradle-home/wrapper/dists/gradle-9.3.1-bin/23ovyewtku6u96viwx3xl3oks/gradle-9.3.1'
SDK_PACKAGES = ('platforms/android-35', 'build-tools/36.0.0', 'licenses')


def sha(path):
    digest = hashlib.sha256()
    with path.open('rb') as stream:
        for block in iter(lambda: stream.read(1024 * 1024), b''):
            digest.update(block)
        if sys.platform == 'linux':
            os.posix_fadvise(stream.fileno(), 0, 0, os.POSIX_FADV_DONTNEED)
    return digest.hexdigest()


def save(directory, name, value):
    with (directory / name).open('x', encoding='utf-8') as stream:
        json.dump(value, stream, ensure_ascii=False, indent=2)


def regular_file(path):
    assert path.is_file() and not any(p.is_symlink() for p in [path, *path.parents]), str(path)


def load_tool_inputs(go, deadline):
    path = ROOT / 'tool-inputs-v1.json'
    regular_file(path)
    assert sha(path) == go['toolInputsSha256'], '工具清单与当次GO不符'
    tools = json.loads(path.read_text(encoding='utf-8'))
    assert tools['schemaVersion'] == 1 and tools['freezeReference'] == FREEZE
    assert tools['gradleDistribution']['root'] == str(GRADLE_DISTRIBUTION)
    assert tools['jdk']['root'] == str(JAVA_HOME) and tools['sdk']['sourceRoot'] == str(SDK_SOURCE)
    assert [package['path'] for package in tools['sdk']['packages']] == list(SDK_PACKAGES)
    assert {'bin/java', 'bin/javac', 'bin/jmod', 'bin/jlink', 'bin/keytool', 'lib/modules'} <= {row['path'] for row in tools['jdk']['files']}
    assert tools['aapt2']['entry'] == 'aapt2' and tools['aapt2']['jarRelative'].endswith('/aapt2-9.1.1-14792394-linux.jar')
    verify_tool_inputs(tools, deadline)
    jar = GRADLE_DISTRIBUTION.parents[5] / tools['aapt2']['jarRelative']
    regular_file(jar)
    with zipfile.ZipFile(jar) as archive:
        assert archive.namelist().count('aapt2') == 1
        raw = archive.read('aapt2')
    assert len(raw) == tools['aapt2']['bytes'] and hashlib.sha256(raw).hexdigest() == tools['aapt2']['sha256'], 'AAPT实际exe策略未绑定锁定JAR条目'
    return tools


def verify_tool_inputs(tools, deadline):
    # Ubuntu JDK自带conf链接；只接纳Root清单绑定的准确真实目标，不扩大到任意路径。
    groups = [(GRADLE_DISTRIBUTION, tools['gradleDistribution']['files'], False),
              (JAVA_HOME, tools['jdk']['files'], True)]
    groups += [(SDK_SOURCE / package['path'], package['files'], False) for package in tools['sdk']['packages']]
    for root, rows, jdk_links in groups:
        paths = [row['path'] for row in rows]
        assert paths == sorted(set(paths)) and paths
        for row in rows:
            assert time.monotonic() < deadline, '工具核对超过总预算'
            relative = PurePosixPath(row['path'])
            assert not relative.is_absolute() and '..' not in relative.parts and '\\' not in row['path']
            path = root / row['path']
            if jdk_links:
                assert path.is_file() and str(path.resolve(strict=True)) == row['canonicalPath']
            else:
                regular_file(path)
            assert path.stat().st_size == row['bytes'] and sha(path) == row['sha256'], str(path)
        if not jdk_links:
            actual = []
            for path in root.rglob('*'):
                assert not path.is_symlink(), str(path)
                if path.is_file():
                    actual.append(path.relative_to(root).as_posix())
            assert sorted(actual) == paths, '固定工具目录出现未声明文件：' + str(root)
    assert {row['path'] for row in tools['gradleDistribution']['files'] if row['path'].startswith('init.d/')} == {'init.d/readme.txt'}


def clean_environment(run):
    # 主Gradle、keytool、apksigner均只使用这一份显式环境，拒绝继承注入入口。
    forbidden = ('JAVA_OPTS', 'GRADLE_OPTS', '_JAVA_OPTIONS', 'JDK_JAVA_OPTIONS', 'JAVA_TOOL_OPTIONS',
                 'HTTP_PROXY', 'HTTPS_PROXY', 'ALL_PROXY', 'http_proxy', 'https_proxy', 'all_proxy')
    assert not any(os.environ.get(name) for name in forbidden), '外部环境含JVM/Gradle/代理注入'
    assert not any(name.startswith('ORG_GRADLE_PROJECT_') for name in os.environ), '外部环境含Gradle项目属性注入'
    writable = {'HOME':'home', 'GRADLE_USER_HOME':'gradle-home', 'ANDROID_USER_HOME':'android-user',
                'XDG_CACHE_HOME':'xdg-cache', 'XDG_CONFIG_HOME':'xdg-config', 'XDG_DATA_HOME':'xdg-data',
                'TMPDIR':'tmp', 'TMP':'tmp', 'TEMP':'tmp'}
    environment = {name:str(run / relative) for name, relative in writable.items()}
    environment.update({'PATH':str(JAVA_HOME / 'bin') + ':/usr/bin:/bin', 'LANG':'C.UTF-8', 'LC_ALL':'C.UTF-8',
                        'JAVA_HOME':str(JAVA_HOME), 'ANDROID_HOME':str(run / 'sdk'), 'ANDROID_SDK_ROOT':str(run / 'sdk'),
                        'PYTHONDONTWRITEBYTECODE':'1',
                        'JAVA_TOOL_OPTIONS':f'-XX:+PerfDisableSharedMem -Djava.io.tmpdir={run}/tmp -Duser.home={run}/home -Drobolectric.offline=true -Drobolectric.dependency.dir={run}/robolectric-jars'})
    return environment


def overlay_bytes(run):
    return {
        'snapshot/github/mpv-android/local.properties':f'sdk.dir={run}/sdk\n'.encode('utf-8'),
        'gradle-home/gradle.properties':(
            'org.gradle.java.installations.auto-download=false\n'
            'org.gradle.java.installations.auto-detect=false\n'
            f'org.gradle.java.installations.paths={JAVA_HOME}\n'
            'org.gradle.java.installations.fromEnv=\n'
            'kotlin.compiler.execution.strategy=in-process\n'
            f'org.gradle.jvmargs=-Xmx3G -XX:+PerfDisableSharedMem -Djava.io.tmpdir={run}/tmp -Duser.home={run}/home\n').encode('utf-8'),
        'snapshot/github/mpv-android/gradle/verification-metadata.xml':(ROOT / 'verification-metadata.xml').read_bytes(),
    }


def install_owned_tools(run, tools, deadline):
    sdk = run / 'sdk'
    sdk.mkdir()
    for package in tools['sdk']['packages']:
        for row in package['files']:
            assert time.monotonic() < deadline, 'SDK复制超过原总预算'
            source = SDK_SOURCE / package['path'] / row['path']
            destination = sdk / package['path'] / row['path']
            destination.parent.mkdir(parents=True, exist_ok=True)
            with source.open('rb') as reader, destination.open('xb') as writer:
                shutil.copyfileobj(reader, writer)
            destination.chmod(source.stat().st_mode & 0o777)
            assert destination.stat().st_size == row['bytes'] and sha(destination) == row['sha256'], 'owned SDK复制字节不符'
    overlays = overlay_bytes(run)
    expected = tools['ownedOverlays'][run.relative_to(PROJECT / RELATIVE_ROOT).as_posix()]
    actual = [{'path':name, 'bytes':len(raw), 'sha256':hashlib.sha256(raw).hexdigest()} for name,raw in sorted(overlays.items())]
    assert actual == expected, '门前派生overlay未准确声明'
    for name, raw in overlays.items():
        path = run / name
        path.parent.mkdir(parents=True, exist_ok=True)
        with path.open('xb') as writer:
            writer.write(raw)
    return actual


def verify_prepared_mirror(snapshot, rows, overlays):
    verify_mirror(snapshot, rows)
    extra = {row['path'][len('snapshot/'):] for row in overlays if row['path'].startswith('snapshot/')}
    expected = {row['path'] for row in rows} | extra
    actual = {path.relative_to(snapshot).as_posix() for path in snapshot.rglob('*') if path.is_file()}
    assert actual == expected, '门前mirror出现未声明额外文件'


def resource_gate(out, action, go):
    previous_root = SOURCE / 'tmp/data/delivery-20261025/android-native-rebind-02'
    legacy_root = SOURCE / 'tmp/data/delivery-20261025/android-native-rebind-03'
    for cache_terminal in [legacy_root / 'cache-acquire-01/prepare-owned-cache-outer-result.json',
                           legacy_root / 'cache-acquire-02/prepare-owned-cache-outer-result.json',
                           legacy_root / 'cache-acquire-03/prepare-owned-cache-outer-result.json',
                           legacy_root / 'cache-acquire-03/resource-reentry-01/prepare-owned-cache-outer-result.json',
                           legacy_root / 'cache-offline-validation-01/prepare-owned-cache-outer-result.json',
                           legacy_root / 'cache-preparation-01/prepare-owned-cache-outer-result.json',
                           ROOT / 'cache-offline-preparation-01/prepare-owned-cache-outer-result.json',
                           ROOT / 'cache-offline-validation-01/prepare-owned-cache-outer-result.json',
                           previous_root / 'cache-preparation-01/prepare-owned-cache-outer-result.json',
                           previous_root / 'cache-preparation-02/prepare-owned-cache-outer-result.json']:
        if cache_terminal.exists():
            assert json.loads(cache_terminal.read_text())['descendantsStatus'] != 'UNKNOWN_BLOCK_NEXT_HEAVY', 'CACHE_PREPARATION_DESCENDANTS_UNKNOWN'
    for evidence_root in [previous_root, legacy_root, ROOT]:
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
    assert lock['freezeReference'] == 'C5-ANDROID-SOURCE-CLOSURE-04-S1-S4-20261030-V1'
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
    deadline = time.monotonic() + 900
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
    tools = load_tool_inputs(go,deadline)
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
    environment = clean_environment(run)
    for value in set(writable.values()):
        (run / value).mkdir(exist_ok=True)
    overlays = install_owned_tools(run,tools,deadline)
    verify_prepared_mirror(snapshot,rows,overlays)
    golden = Path('/mnt/c/Users/huang/.android/debug.keystore'); regular_file(golden)
    golden_hash = sha(golden)
    assert golden_hash == lock['goldenSigning']['sha256'] and lock['goldenSigning']['certificateSha256'] == GOLDEN
    def certificate(path):
        private_env = dict(environment, G1_DEBUG_KEY_PASSWORD='android')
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
    save(out, 'build-environment.json', {'mode':mode, 'stage':STAGES[mode], 'packageRoot':binding['packageRoot'], 'environment':environment, 'toolInputsSha256':sha(ROOT / 'tool-inputs-v1.json'), 'ownedOverlays':overlays, 'gradleLauncher':str(GRADLE_DISTRIBUTION / 'bin/gradle'), 'snapshot':str(snapshot), 'sourceManifestSha256':binding['manifestSha256'], 'packageSha256':binding['packageSha256'], 'sourcePackageLockSha256':sha(ROOT / 'source-package-lock.json'), 'goldenSigning':{'source':str(golden), 'sha256':golden_hash, 'certificateSha256':cert, 'copies':copies}})
    save(out, 'mirror-after-preparation-validation.json', verify_mirror(snapshot, rows))
    verify_inputs()
    verify_tool_inputs(tools,deadline)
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
