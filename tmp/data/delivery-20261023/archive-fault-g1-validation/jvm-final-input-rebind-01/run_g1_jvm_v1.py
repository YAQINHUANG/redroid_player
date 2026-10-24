"""冻结范围内的当前源码镜像及单次 JVM 执行；旧输入只读复用。"""
import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
import time
import traceback
import xml.etree.ElementTree as ET
import zipfile

SOURCE = Path('/mnt/e/Qin/ai/redroid_player')
PROJECT = Path('/home/huang/build/redroid_player-delivery-20261018-01')
OLD = PROJECT / 'tmp/data/delivery-20261018/recovery-startup/jvm-linux-ext4-map-01'
NAME = sys.argv[1]
OUT = SOURCE / 'tmp/data/delivery-20261023/archive-fault-g1-validation' / NAME
RUN = PROJECT / 'tmp/data/delivery-20261023/archive-fault-g1-validation' / NAME
SNAP = RUN / 'snapshot'
EXPECTED_MANIFEST_SHA256='9035cca833634d63f84184c79b27e95e56e2d0c5eb1c50b71416eeee8fd9d404'
EXPECTED_PACKAGE_SHA256='0f947f6fd255ab62c37b87da0693f660d8e8c1750a249611457f10ac8442f945'
assert NAME in ['related-jvm-01','full-jvm-01','build-qa-01','build-candidate-01','build-release-01']
TESTS = sys.argv[2:]
PREPARE_ONLY = '--prepare-only' in TESTS
TESTS = [x for x in TESTS if x != '--prepare-only']

def sha(path):
    h = hashlib.sha256()
    with path.open('rb') as f:
        for block in iter(lambda: f.read(1024 * 1024), b''):
            h.update(block)
    return h.hexdigest()

def save(name, data):
    with (OUT / name).open('x', encoding='utf-8') as f:
        json.dump(data, f, ensure_ascii=False, indent=2)

def source_paths():
    app = SOURCE / 'github/mpv-android'
    paths = [SOURCE / p for p in ['AGENTS.md', 'docs/PROJECT-PROGRESS.md', 'docs/THIRD-PARTY-NOTICES.md']]
    paths += [app / p for p in ['build.gradle', 'settings.gradle', 'gradle.properties', 'app/build.gradle', 'gradlew', 'gradlew.bat', 'gradle/wrapper/gradle-wrapper.jar', 'gradle/wrapper/gradle-wrapper.properties']]
    paths += [app / 'app/libs' / p for p in ['asn-one-0.6.0.jar', 'bcprov-jdk18on-1.78.1.jar', 'mbassador-1.3.2.jar', 'slf4j-api-1.7.36.jar', 'smbj-0.13.0.jar']]
    for directory, dirs, files in os.walk(app / 'app/src', followlinks=False):
        base = Path(directory)
        if base == app / 'app/src/main':
            dirs[:] = [d for d in dirs if d != 'obj']
        for name in dirs + files:
            if (base / name).is_symlink():
                raise RuntimeError('源码存在链接：' + str(base / name))
        paths += [base / name for name in files]
    return sorted(paths)

def manifest(paths, base):
    rows = []
    for p in paths:
        if not p.is_file() or p.is_symlink():
            raise RuntimeError('不是普通文件：' + str(p))
        rows.append({'path': str(p.relative_to(base)), 'bytes': p.stat().st_size, 'sha256': sha(p)})
    return rows

def main():
    assert OUT.is_dir()
    assert not RUN.exists()
    assert subprocess.check_output(['findmnt', '-n', '-o', 'FSTYPE', '-T', str(PROJECT)], text=True).strip() == 'ext4'
    assert shutil.disk_usage(PROJECT).free > 5 * 1024**3
    mem = Path('/proc/meminfo').read_text()
    assert int(next(x.split()[1] for x in mem.splitlines() if x.startswith('MemAvailable:'))) > 4 * 1024**2
    save('resource-before.json', {'linuxMeminfo': mem, 'diskFree': shutil.disk_usage(PROJECT).free, 'utc': time.time()})
    binding = json.loads((OUT / 'package-binding.json').read_text())
    assert sha(OUT / 'source-before.json') == binding['manifestSha256'] == EXPECTED_MANIFEST_SHA256
    assert sha(OUT / 'source.zip') == binding['packageSha256'] == EXPECTED_PACKAGE_SHA256
    before = json.loads((OUT / 'source-before.json').read_text())
    SNAP.mkdir(parents=True)
    with zipfile.ZipFile(OUT / 'source.zip') as package:
        assert set(package.namelist()) == {r['path'] for r in before}
        for row in before:
            rel = Path(row['path'])
            assert not rel.is_absolute() and '..' not in rel.parts and '\\' not in row['path']
            dst = SNAP / rel
            dst.parent.mkdir(parents=True, exist_ok=True)
            with package.open(row['path']) as src, dst.open('xb') as output:
                shutil.copyfileobj(src, output)
    assert manifest([SNAP / r['path'] for r in before], SNAP) == before
    save('source-copy-verified.json', {'files': len(before), 'bytes': sum(r['bytes'] for r in before), 'originalAndMirrorIdentical': True})
    # 复制独立缓存字节；绝不将旧缓存作为当前源码或测试结果。
    cache_rows = []
    for directory in ['gradle-home/caches/modules-2', 'gradle-home/wrapper', 'robolectric-jars']:
        old_dir = OLD / directory
        files = sorted(p for p in old_dir.rglob('*') if p.is_file())
        rows = manifest(files, OLD)
        for row in rows:
            src, dst = OLD / row['path'], RUN / row['path']
            dst.parent.mkdir(parents=True, exist_ok=True)
            shutil.copy2(src, dst)
            assert sha(dst) == row['sha256']
        assert manifest(files, OLD) == rows
        cache_rows += rows
    save('cache-inputs.json', cache_rows)
    env = json.loads((OLD / 'runtime-env.json').read_text())
    env = {k: v.replace(str(OLD), str(RUN)) for k, v in env.items()}
    for key in ['HOME', 'ANDROID_USER_HOME', 'XDG_CACHE_HOME', 'XDG_CONFIG_HOME', 'XDG_DATA_HOME', 'TMPDIR']:
        Path(env[key]).mkdir(exist_ok=True)
    current = os.environ.copy()
    current.update(env)
    app = SNAP / 'github/mpv-android'
    (app / 'local.properties').write_text('sdk.dir=/home/huang/android-sdk\n')
    save('build-environment.json', {'environment':env,'sourceManifestSha256':binding['manifestSha256'],'packageSha256':binding['packageSha256'],'snapshot':str(SNAP)})
    if PREPARE_ONLY:
        assert NAME in ['build-qa-01','build-candidate-01','build-release-01'] and not TESTS
        save('preparation-result.json',{'status':'PREPARED_ONLY_NOT_TEST_PASS','sourceFiles':len(before),'sourceCopyVerified':True,'cacheInputs':len(cache_rows),'build':'NOT_RUN'})
        return 0
    assert NAME in ['related-jvm-01','full-jvm-01']
    for selector in TESTS:
        if selector.endswith('.*'):
            assert list((SNAP/'github/mpv-android/app/src/test/java'/selector[:-2].replace('.','/')).glob('*Test.kt'))
            continue
        cls=selector
        path=SNAP/'github/mpv-android/app/src/test/java'/(cls.replace('.','/')+'.kt')
        if not path.is_file():
            cls,method=selector.rsplit('.',1)
            path=SNAP/'github/mpv-android/app/src/test/java'/(cls.replace('.','/')+'.kt')
            assert path.is_file() and ('fun '+method+'(') in path.read_text()
        assert ('class '+cls.rsplit('.',1)[1]) in path.read_text()
    task = ':app:testDefaultQaUnitTest'
    command = ['bash', './gradlew', task, '--offline', '--no-daemon', '--rerun-tasks', '--no-build-cache', '--no-configuration-cache', '--max-workers=1', '--info', '--stacktrace']
    for test in TESTS:
        command += ['--tests', test]
    save('command.json', {'argv': command, 'cwd': str(app), 'environment': env, 'startEpoch': time.time(), 'runnerSha256': sha(Path(__file__))})
    with (OUT / 'gradle.log').open('x') as log:
        result = subprocess.run(command, cwd=app, env=current, stdout=log, stderr=subprocess.STDOUT)
    # 失败也完整保留输入和 XML，不重跑、不隐藏首错。
    mirror = manifest([SNAP / r['path'] for r in before], SNAP)
    save('mirror-after.json', mirror)
    assert mirror == before and sha(OUT / 'source.zip') == binding['packageSha256'] == EXPECTED_PACKAGE_SHA256, '执行期间输入改变'
    xml_dir = app / 'app/build/test-results/testDefaultQaUnitTest'
    identities = []
    failures = []
    counts = {'tests': 0, 'failures': 0, 'errors': 0, 'skipped': 0}
    (OUT / 'test-results').mkdir()
    for xml in sorted(xml_dir.glob('TEST-*.xml')):
        shutil.copyfile(xml, OUT / 'test-results' / xml.name)
        tree = ET.parse(xml).getroot()
        for key in counts:
            counts[key] += int(tree.attrib.get(key, 0))
        for case in tree.findall('testcase'):
            identities.append([tree.attrib.get('name'), case.attrib.get('classname'), case.attrib.get('name')])
            for failure in list(case.findall('failure')) + list(case.findall('error')):
                failures.append({'classname': case.attrib.get('classname'), 'test': case.attrib.get('name'), 'message': failure.attrib.get('message'), 'trace': failure.text})
    save('test-identities.json', identities)
    save('failures.json', failures)
    save('result.json', {'exitCode': result.returncode, 'counts': counts, 'sourceFiles': len(before), 'sourceUnchanged': 'PENDING_WINDOWS_POST_HASH', 'packageUnchanged': True, 'mirrorUnchanged': mirror == before, 'endEpoch': time.time(), 'status': 'PASS_PENDING_ORIGINAL_VALIDATION' if result.returncode == 0 and counts['tests'] > 0 and not any(counts[k] for k in ['failures', 'errors', 'skipped']) else 'FAILED_REQUIRES_CLASSIFICATION'})
    print(json.dumps({'exitCode': result.returncode, 'counts': counts, 'out': str(OUT)}, ensure_ascii=False), flush=True)
    return result.returncode

try:
    raise SystemExit(main())
except Exception:
    if OUT.exists():
        save('first-error.json', {'traceback': traceback.format_exc()})
    raise
