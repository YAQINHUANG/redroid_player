"""同一已锁定 fresh 源码镜像的后续 JVM 阶段；旧报告原位归档，不借结果。"""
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

ARCHIVE = Path('/mnt/e/Qin/ai/redroid_player/tmp/data/delivery-20261021/root-directory-identity')
BASE = Path('/home/huang/build/redroid_player-delivery-20261018-01/tmp/data/delivery-20261021/root-directory-identity/green-first-02')
NAME = sys.argv[1]
OUT = ARCHIVE / NAME
STAGE = BASE / 'executions' / NAME
APP = BASE / 'snapshot/github/mpv-android'

def sha(p):
    digest = hashlib.sha256()
    with p.open('rb') as f:
        for block in iter(lambda: f.read(1024 * 1024), b''):
            digest.update(block)
    return digest.hexdigest()

def save(name, value):
    with (OUT / name).open('x', encoding='utf-8') as f:
        json.dump(value, f, ensure_ascii=False, indent=2)

def main():
    OUT.mkdir(exist_ok=False)
    STAGE.mkdir(parents=True, exist_ok=False)
    origin = ARCHIVE / 'green-first-02'
    rows = json.loads((origin / 'source-before.json').read_text())
    binding = json.loads((origin / 'package-binding.json').read_text())
    assert sha(origin / 'source-before.json') == binding['manifestSha256']
    assert sha(origin / 'source.zip') == binding['packageSha256']
    shutil.copyfile(origin / 'source-before.json', OUT / 'source-before.json')
    shutil.copyfile(origin / 'package-binding.json', OUT / 'package-binding.json')
    def verify():
        result = []
        for row in rows:
            p = BASE / 'snapshot' / row['path']
            assert p.is_file() and not p.is_symlink() and p.stat().st_size == row['bytes']
            assert sha(p) == row['sha256']
            result.append(row)
        actual = {str(p.relative_to(BASE / 'snapshot')) for p in (APP / 'app/src').rglob('*') if p.is_file()}
        expected = {r['path'] for r in rows if r['path'].startswith('github/mpv-android/app/src/')}
        assert actual == expected
        return result
    verify()
    mem = Path('/proc/meminfo').read_text()
    assert int(next(x.split()[1] for x in mem.splitlines() if x.startswith('MemAvailable:'))) >= 4 * 1024**2
    save('resources-before.json', {'linuxMeminfo': mem, 'diskFree': shutil.disk_usage(BASE).free})
    assert shutil.disk_usage(BASE).free > 5 * 1024**3
    # 同镜像上轮结果保留到本阶段专属目录，确保失败时不会读到旧 XML。
    results = APP / 'app/build/test-results/testDefaultQaUnitTest'
    if results.exists():
        assert results.resolve().is_relative_to(BASE.resolve())
        shutil.move(str(results), str(STAGE / 'prior-test-results'))
    env = json.loads((origin / 'command.json').read_text())['environment']
    process_env = os.environ.copy()
    process_env.update(env)
    command = ['bash', './gradlew', ':app:testDefaultQaUnitTest', '--offline', '--no-daemon', '--rerun-tasks', '--no-build-cache', '--max-workers=1', '--info', '--stacktrace']
    for test in sys.argv[2:]:
        command += ['--tests', test]
    save('command.json', {'argv': command, 'cwd': str(APP), 'environment': env,
        'sourceSnapshot': str(BASE / 'snapshot'), 'sourcePackage': str(origin / 'source.zip'),
        'manifestSha256': binding['manifestSha256'], 'packageSha256': binding['packageSha256'],
        'runnerSha256': sha(Path(__file__)), 'startedEpoch': time.time()})
    with (OUT / 'gradle.log').open('x') as log:
        result = subprocess.run(command, cwd=APP, env=process_env, stdout=log, stderr=subprocess.STDOUT)
    save('mirror-after.json', verify())
    assert sha(origin / 'source.zip') == binding['packageSha256']
    (OUT / 'test-results').mkdir()
    counts = {'tests': 0, 'failures': 0, 'errors': 0, 'skipped': 0}
    identities, failures = [], []
    for xml in sorted(results.glob('TEST-*.xml')):
        shutil.copyfile(xml, OUT / 'test-results' / xml.name)
        suite = ET.parse(xml).getroot()
        for k in counts:
            counts[k] += int(suite.attrib.get(k, 0))
        for case in suite.findall('testcase'):
            identities.append([suite.attrib.get('name'), case.attrib.get('classname'), case.attrib.get('name')])
            for failure in list(case.findall('failure')) + list(case.findall('error')):
                failures.append({'class': case.attrib.get('classname'), 'test': case.attrib.get('name'), 'message': failure.attrib.get('message'), 'trace': failure.text})
    save('test-identities.json', identities)
    save('failures.json', failures)
    save('result.json', {'exitCode': result.returncode, 'counts': counts, 'sourceFiles': len(rows),
        'mirrorUnchanged': True, 'packageUnchanged': True, 'originalSource': 'PENDING_WINDOWS_POST_HASH',
        'sourceSnapshot': str(BASE / 'snapshot'), 'endedEpoch': time.time()})
    print(json.dumps({'exitCode': result.returncode, 'counts': counts, 'out': str(OUT)}), flush=True)
    return result.returncode

try:
    raise SystemExit(main())
except Exception:
    if OUT.exists():
        save('first-error.json', {'traceback': traceback.format_exc()})
    raise
