"""03变化窄控制；只在Root测试GO后执行，夹具报告不代表真实Gradle任务证据。"""
import copy
import hashlib
import importlib.util
import json
from pathlib import Path
import subprocess
import sys
import time
import traceback
import types
import zipfile

sys.dont_write_bytecode = True
HERE = Path(__file__).resolve().parent
ROOT = HERE.parent
RUN = Path('/home/huang/build/redroid_player-delivery-20261018-01/tmp/data/delivery-20261025/android-native-rebind-03/tests/build-dependency-controls-01')
PREPARER = ROOT/'cache-preparation-01/prepare_owned_cache_v1.py'
OLD_ROOT = Path('/home/huang/build/redroid_player-delivery-20261018-01/tmp/data/delivery-20261018/recovery-startup/jvm-linux-ext4-map-01')
BASE_ROOT = Path('/home/huang/build/redroid_player-delivery-20261018-01/tmp/data/delivery-20261025/android-native-rebind-02/cache-preparation-02')


def load(name, path):
    spec = importlib.util.spec_from_file_location(name, path)
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


def write(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, ensure_ascii=False, indent=2), encoding='utf-8')


def row(module, path, relative):
    return {'path':relative, 'bytes':path.stat().st_size, 'sha256':module.sha(path)}


def fixture(name):
    module = load('profile03_owned_' + name.replace('-', '_'), PREPARER)
    base = RUN/name
    module.ROOT = base/'package'
    module.OUT = module.ROOT/'cache-preparation-01'
    module.OUT.mkdir(parents=True)
    module.SOURCE = base/'source'
    module.PROJECT = base/'project'
    module.SEED = base/'seed'
    module.SNAPSHOT = module.SEED/'snapshot'
    module.INIT = module.OUT/'resolve_build_dependencies_v1.gradle'
    module.INIT.write_bytes((ROOT/'cache-preparation-01/resolve_build_dependencies_v1.gradle').read_bytes())
    module.INITIAL_CACHE = base/'old-cache'
    module.BASE_CACHE = base/'base02-cache'
    module.INITIAL_LOCK = base/'old-lock.json'
    module.BASE_LOCK = base/'base-lock.json'
    module.PROFILE_FREEZE = base/'freeze.json'
    module.FROZEN_PS_MANIFEST = base/'ps-manifest.json'
    module.INPUT_SNAPSHOT = module.OUT/'build-input-snapshot-v1.json'
    # 只用owned普通字节验证身份/复制边界，不读取或声称真实密钥。
    module.GOLDEN_KEY = base/'dummy-golden.bin'
    module.GOLDEN_KEY.write_bytes(b'owned non-key fixture')
    signing = {'sha256':module.sha(module.GOLDEN_KEY), 'certificateSha256':module.GOLDEN_CERTIFICATE}
    source = module.SOURCE/'github/mpv-android/owned-source.txt'
    source.parent.mkdir(parents=True)
    source.write_bytes(b'owned source')
    source_rows = [row(module, source, 'github/mpv-android/owned-source.txt')]
    write(module.ROOT/'source-paths.json', [r['path'] for r in source_rows])
    write(module.ROOT/'source-before.json', source_rows)
    with zipfile.ZipFile(module.ROOT/'source.zip', 'x') as archive:
        archive.write(source, source_rows[0]['path'])
    binding = {'packageRoot':module.PACKAGE_ROOT, 'sourceFiles':1, 'sourceBytes':source.stat().st_size}
    for file, field in [('source-paths.json','sourcePathsSha256'), ('source-before.json','manifestSha256'), ('source.zip','packageSha256')]:
        binding[field] = module.sha(module.ROOT/file)
    write(module.ROOT/'package-binding.json', binding)
    write(module.ROOT/'package-go.json', {'packageRoot':module.PACKAGE_ROOT, 'freezeReference':module.FREEZE,
        'sourceWritersClosed':True, 'helperReviewPassed':True})
    write(module.PROFILE_FREEZE, {'freezeReference':module.FREEZE})
    write(module.FROZEN_PS_MANIFEST, {'owned':'archived PS identity fixture'})
    # 1070共享小文件，22项base新增；两真实Jar只从下列固定owned来源复制，需执行GO另准。
    common_paths = ['gradle-home/wrapper/owned.bin', 'robolectric-jars/owned.bin'] + [
        'gradle-home/caches/modules-2/files-2.1/owned/common/1/hash/%04d.jar' % i for i in range(1068)]
    for relative in common_paths:
        for directory in [module.BASE_CACHE, module.INITIAL_CACHE]:
            path = directory/relative
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(b'owned immutable fixture')
    for i in range(21):
        path = module.BASE_CACHE/('gradle-home/caches/modules-2/files-2.1/owned/added/1/hash/%02d.jar' % i)
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_bytes(b'owned base addition')
    for actual, relative, destination, expected_bytes, expected_sha in [
        (BASE_ROOT/module.JAR_RELATIVE, module.JAR_RELATIVE.as_posix(), module.BASE_CACHE, 3149, module.JAR_SHA256),
        (OLD_ROOT/module.LINUX_JAR['path'], module.LINUX_JAR['path'], module.INITIAL_CACHE,
         module.LINUX_JAR['bytes'], module.LINUX_JAR['sha256'])]:
        assert actual.stat().st_size == expected_bytes and module.sha(actual) == expected_sha
        target = destination/relative
        target.parent.mkdir(parents=True, exist_ok=True)
        with target.open('xb') as stream:
            stream.write(actual.read_bytes())
    base_rows, _ = module.cache_inventory(module.BASE_CACHE, time.monotonic()+60)
    old_rows, _ = module.cache_inventory(module.INITIAL_CACHE, time.monotonic()+60)
    external = base/'external.bin'
    external.write_bytes(b'owned external input')
    write(module.INITIAL_LOCK, {'cacheInputs':old_rows, 'externalInputs':[
        row(module, external, str(external.resolve()))]})
    write(module.BASE_LOCK, {'packageRoot':'E:/Qin/ai/redroid_player/tmp/data/delivery-20261025/android-native-rebind-02',
        'cacheInputs':base_rows, 'goldenSigning':signing})
    module.INITIAL_LOCK_SHA256 = module.sha(module.INITIAL_LOCK)
    module.BASE_LOCK_SHA256 = module.sha(module.BASE_LOCK)
    snapshot = {'freezeReference':module.FREEZE, 'sources':[]}
    for identity, directory in [('base02',module.BASE_CACHE), ('linux-aapt2',module.INITIAL_CACHE)]:
        source_row = {'id':identity, 'sourceRoot':str(directory)}
        source_row['rows'] = module.source_inventory(source_row, time.monotonic()+60)
        snapshot['sources'].append(source_row)
    write(module.INPUT_SNAPSHOT, snapshot)
    go = dict(binding, approved=True, freezeReference=module.FREEZE, seedRoot=str(module.SEED),
        snapshot=str(module.SNAPSHOT), goldenSigning=signing)
    for path, field in [(PREPARER,'preparerSha256'), (module.INIT,'initSha256'),
        (Path(module.stage_helper.__file__),'prepareHelperSha256'), (module.INPUT_SNAPSHOT,'inputSnapshotSha256'),
        (module.PROFILE_FREEZE,'profileFreezeSha256'), (module.FROZEN_PS_MANIFEST,'frozenPsManifestSha256'),
        (module.ROOT/'package-go.json','packageGoSha256'), (module.INITIAL_LOCK,'initialCacheLockSha256'),
        (module.BASE_LOCK,'baseCacheLockSha256')]:
        go[field] = module.sha(path)
    write(module.OUT/'preparation-go.json', go)
    return module, go, snapshot


def rejected(call, function):
    try:
        call()
    except AssertionError as error:
        assert any(Path(f.filename) == PREPARER and f.name == function for f in traceback.extract_tb(error.__traceback__))
        return traceback.format_exc()
    raise AssertionError('目标坏例未拒绝')


def runtime_report(module):
    guava = module.SEED/module.JAR_RELATIVE
    tool = module.SEED/module.LINUX_JAR['path']
    selected = {'group':'com.google.guava', 'module':'listenablefuture', 'version':'1.0',
        **row(module, guava, str(guava.resolve()))}
    report = {'status':'PASS', 'failures':[], 'gradleVersion':'9.3.1', 'javaVersion':'owned-validator-fixture', 'configurations':[]}
    for name in sorted(module.CONFIGURATIONS):
        item = {'name':name, 'status':'PASS', 'failures':[], 'artifacts':[{'fixtureOnly':True}],
            'artifactFiles':[row(module, guava, str(guava.resolve()))]}
        if name == 'defaultQaRuntimeClasspath': item['selectedListenablefuture'] = selected
        report['configurations'].append(item)
    report['linuxAapt2'] = {'group':'com.android.tools.build', 'module':'aapt2', 'version':'9.1.1-14792394',
        'classifier':'linux', 'extension':'jar', 'entry':'aapt2', 'elfMagic':'7f454c46', 'elfClass':2, 'elfMachine':62,
        **row(module, tool, str(tool.resolve()))}
    return report


def build_report(module):
    path = module.SEED/module.JAR_RELATIVE
    return {'status':'PASS', 'failures':[], 'gradleVersion':'9.3.1', 'javaVersion':'owned-validator-fixture',
        'seedRoot':str(module.SEED), 'snapshot':str(module.SNAPSHOT), 'requestedTasks':module.ASSEMBLE_TASKS,
        'rerunTasks':True, 'tasks':[{'path':p,'graphPresent':True,'executed':True,'failure':None,'status':'PASS'} for p in module.ASSEMBLE_TASKS],
        'resolvedArtifacts':[row(module,path,str(path.resolve()))]}


def main_failure_control(name):
    module, _, _ = fixture(name)
    module.verify_bootstrap_inputs()  # 先证明前置合同可达。
    calls = []
    def check_output(argv, **kwargs):
        assert argv[0] == 'findmnt' and 0 < kwargs['timeout'] <= 10
        return 'ext4\n'
    def run(argv, **kwargs):
        calls.append(argv)
        if argv[0].endswith('/bin/keytool'):
            assert name in ['phase2-failure','phase2-timeout']
            text = ':'.join(module.GOLDEN_CERTIFICATE[i:i+2] for i in range(0,64,2))
            return types.SimpleNamespace(returncode=0, stdout='SHA256: '+text, stderr='')
        assert argv[:2] == ['bash','./gradlew'] and 0 < kwargs['timeout'] <= 1800
        if ':app:verifyDeliveryBuildDependencies' in argv:
            if name == 'phase1-failure': return types.SimpleNamespace(returncode=1)
            # 外部进程边界夹具，只为走到真实main的phase2失败分支；不充真实任务PASS。
            write(module.OUT/'runtime-artifacts-report.json', runtime_report(module))
            return types.SimpleNamespace(returncode=0)
        assert argv[2:6] == module.ASSEMBLE_TASKS and '--rerun-tasks' in argv
        if name == 'phase2-timeout':
            raise subprocess.TimeoutExpired(argv, kwargs['timeout'])
        return types.SimpleNamespace(returncode=1)
    module.resource_gate = lambda *_: None  # 系统资源边界另用真实resource_gate控制。
    module.subprocess = types.SimpleNamespace(run=run, check_output=check_output, STDOUT=subprocess.STDOUT)
    module.sys = types.SimpleNamespace(argv=['prepare_owned_cache_v1.py'])
    code = module.main()
    terminal = json.loads((module.OUT/'prepare-owned-cache-outer-result.json').read_text())
    assert code != 0 and terminal['status'] == 'FAILED_NOT_PUBLISHED' and terminal['guardError'] is None
    assert terminal['firstError']['phase'] == ('phase1-gradle' if name == 'phase1-failure' else 'phase2-gradle')
    if name == 'phase2-timeout':
        assert code == 124 and terminal['descendantsStatus'] == 'UNKNOWN_BLOCK_NEXT_HEAVY' and terminal['childExitCode'] is None
    gradle_calls = [argv for argv in calls if argv[0] == 'bash']
    assert len(gradle_calls) == (1 if name == 'phase1-failure' else 2)
    assert not (module.OUT/'preparation-apks.json').exists()
    return {'case':name+'-actual-main-no-publication','status':'PASS','terminal':terminal,
        'controlledExternalCalls':calls,'actualGradleOrKeytoolCalls':0}


def unknown_controls():
    old = ROOT.parent/'android-native-rebind-02/tests/helper_launcher_controls_v1.py'
    controls = load('profile03_resource_boundaries', old)
    controls.base.HELPERS = ROOT
    controls.base.REL = Path('tmp/data/delivery-20261025/android-native-rebind-03')
    controls.base.RUN = RUN
    results = []
    for name, preparation, state in [('03-unknown','local','UNKNOWN_BLOCK_NEXT_HEAVY'),
        ('02-unknown','old','UNKNOWN_BLOCK_NEXT_HEAVY'),('03-bad-json','local',None),
        ('03-failed-exited','local','DIRECT_CHILD_EXITED')]:
        fixture = controls.base.fixture(name)
        lock_path = fixture.root/'source-package-lock.json'
        lock = json.loads(lock_path.read_text()); lock['freezeReference']='C5-ANDROID-BUILD-DEPENDENCY-CLOSURE-20261025-f61c4c8-V1'
        write(lock_path, lock)
        go_path = fixture.out/'run-go.json'
        go = json.loads(go_path.read_text()); go['sourcePackageLockSha256']=controls.base.digest(lock_path)
        write(go_path, go)
        # 旧02桥的SOURCE根也重定位为owned source，不读取实际失败原件。
        root = fixture.root if preparation == 'local' else fixture.ns['SOURCE']/'tmp/data/delivery-20261025/android-native-rebind-02'
        terminal_path = root/'cache-preparation-01/prepare-owned-cache-outer-result.json'
        terminal_path.parent.mkdir(parents=True)
        if state is None: terminal_path.write_text('{broken',encoding='utf-8')
        else: write(terminal_path, {'status':'FAILED_NOT_PUBLISHED','descendantsStatus':state})
        calls, _ = controls.controlled_boundaries(fixture,lambda *_:types.SimpleNamespace(returncode=0))
        code = fixture.ns['main']()
        terminal = controls.terminal(fixture.out)
        if state == 'DIRECT_CHILD_EXITED':
            assert code == 0 and len(calls['resource']) == len(calls['child']) == 1
        else:
            assert code != 0 and not calls['resource'] and not calls['child']
        results.append({'case':name,'status':'PASS','terminal':terminal,
            'resourceCalls':len(calls['resource']),'childCalls':len(calls['child'])})
    return results


def main():
    assert ROOT == Path('/mnt/e/Qin/ai/redroid_player/tmp/data/delivery-20261025/android-native-rebind-03')
    assert RUN.is_absolute() and RUN.parent == Path('/home/huang/build/redroid_player-delivery-20261018-01/tmp/data/delivery-20261025/android-native-rebind-03/tests')
    assert not RUN.exists(), '不覆盖控制输出'
    RUN.mkdir(parents=True)
    results = []
    paths = [PREPARER, ROOT/'cache-preparation-01/resolve_build_dependencies_v1.gradle', ROOT/'prepare_android_native_v1.py', Path(__file__)]
    before = {str(p):hashlib.sha256(p.read_bytes()).hexdigest() for p in paths}
    try:
        module, go, snapshot = fixture('admission')
        actual = module.verify_bootstrap_inputs()
        assert actual[0] == go and actual[3] == snapshot and not module.SEED.exists()
        initial = json.loads(module.INITIAL_LOCK.read_text())
        base = json.loads(module.BASE_LOCK.read_text())
        union = module.expected_cache_inputs(initial,base)
        assert len(union) == 1093 and module.snapshot_cache_rows(snapshot) == union
        results.append({'case':'normal-bootstrap-and-exact1093-union','status':'PASS'})
        for name in ['missing-old-tool','wrong-tool-hash','wrong-classifier']:
            mutated = copy.deepcopy(initial)
            tool = next(r for r in mutated['cacheInputs'] if r['path'] == module.LINUX_JAR['path'])
            if name == 'missing-old-tool': mutated['cacheInputs'].remove(tool)
            elif name == 'wrong-tool-hash': tool['sha256'] = '0'*64
            else: tool['path'] = tool['path'].replace('-linux.jar','-windows.jar')
            trace = rejected(lambda:module.expected_cache_inputs(mutated,base),'expected_cache_inputs')
            results.append({'case':name,'status':'PASS','trace':trace})
        for name, key, value in [('wrong-package-root','packageRoot','E:/Qin/ai/redroid_player/tmp/data/delivery-20261025/android-native-rebind-02'),
            ('wrong-freeze','freezeReference','C5-ANDROID-OFFLINE-CACHE-COMPLETE-20261025-f61c4c8-V1'),
            ('wrong-helper-hash','prepareHelperSha256','0'*64)]:
            bad = dict(go); bad[key] = value
            write(module.OUT/'preparation-go.json',bad)
            trace = rejected(module.verify_bootstrap_inputs,'verify_bootstrap_inputs')
            results.append({'case':name,'status':'PASS','trace':trace})
        write(module.OUT/'preparation-go.json',go)
        # 报告validator只用已核工件副本，不把控制报告冒真实Gradle执行证据。
        module.SEED.mkdir()
        for source in snapshot['sources']:
            for item in source['rows']:
                destination = module.SEED/item['path']
                destination.parent.mkdir(parents=True,exist_ok=True)
                with destination.open('xb') as stream: stream.write((Path(source['sourceRoot'])/item['path']).read_bytes())
        runtime = runtime_report(module)
        module.validate_runtime_report(runtime)
        results.append({'case':'normal-runtime-tool-validator','status':'PASS','realGradle':False})
        for name in ['classifier','hash','detached-failure','missing-runtime']:
            bad = copy.deepcopy(runtime)
            if name == 'classifier': bad['linuxAapt2']['classifier'] = 'windows'
            elif name == 'hash': bad['linuxAapt2']['sha256'] = '0'*64
            elif name == 'detached-failure': bad['status']='FAIL'; bad['failures']=[{'message':'controlled detached resolution failure'}]
            else: bad['configurations'].pop()
            trace = rejected(lambda:module.validate_runtime_report(bad),'validate_runtime_report')
            results.append({'case':'runtime-'+name,'status':'PASS','trace':trace})
        build = build_report(module)
        module.validate_build_report(build)
        results.append({'case':'normal-build-report-validator','status':'PASS','realAssemble':False})
        external_report = copy.deepcopy(build)
        external_report['resolvedArtifacts'] = json.loads(module.INITIAL_LOCK.read_text())['externalInputs']
        module.validate_build_report(external_report)
        results.append({'case':'build-exact-old-external-whitelist','status':'PASS'})
        for name in ['failed-task','missing-task','not-executed','top-failure','wrong-root','not-rerun']:
            bad = copy.deepcopy(build)
            if name == 'failed-task': bad['tasks'][0]['failure']={'message':'controlled task failure'}
            elif name == 'missing-task': bad['tasks'].pop()
            elif name == 'not-executed': bad['tasks'][0]['executed']=False
            elif name == 'top-failure': bad['failures']=[{'message':'controlled build failure'}]
            elif name == 'wrong-root': bad['seedRoot']=str(BASE_ROOT)
            else: bad['rerunTasks']=False
            trace = rejected(lambda:module.validate_build_report(bad),'validate_build_report')
            results.append({'case':'build-'+name,'status':'PASS','trace':trace})
        results.append(main_failure_control('phase1-failure'))
        results.append(main_failure_control('phase2-failure'))
        results.append(main_failure_control('phase2-timeout'))
        results.extend(unknown_controls())
    except Exception:
        write(RUN/'first-error.json', {'status':'FAIL','completed':results,'trace':traceback.format_exc()})
        raise
    after = {str(p):hashlib.sha256(p.read_bytes()).hexdigest() for p in paths}
    assert before == after
    write(RUN/'results.json',{'status':'PASS_OWNED_CONTROLS_ONLY','count':len(results),'results':results,
        'sourceBefore':before,'sourceAfter':after,'actualGradleNativeKeyNetworkCalls':0,
        'realTaskExecutionEvidence':'NOT_RUN; these reports exercise validators only'})
    return 0


if __name__ == '__main__':
    raise SystemExit(main())
