"""抽取真实函数并隔离外部边界；不调用prepare、不创建真实构建或读取密钥。"""
import ast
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
import types
import zipfile

HERE = Path(__file__).resolve().parent
HELPERS = HERE.parent
RUN = HERE / 'green-01'
NAMES = ['package_android_source_v1.ps1', 'prepare_android_native_v1.py', 'launch_android_native_v1.py']
STAGES = {'QaSeam': 'build-qa-01', 'Candidate': 'build-candidate-01', 'ReleaseCheck': 'build-release-01'}
REL = Path('tmp/data/delivery-20261025/android-native-rebind-02')
GIB = 1024**3


def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def write(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, ensure_ascii=False, indent=2), encoding='utf-8')


def functions(path, namespace):
    tree = ast.parse(path.read_text(encoding='utf-8-sig'))
    # 只执行原函数定义；不执行模块入口、顶层导入或prepare。
    selected = ast.Module(body=[n for n in tree.body if isinstance(n, ast.FunctionDef)], type_ignores=[])
    exec(compile(selected, str(path), 'exec'), namespace)
    return namespace


def fixture(name):
    base = RUN / name
    source = base / 'source'
    root = source / REL
    root.mkdir(parents=True)
    project = base / 'ext4'
    snapshot = project / REL / STAGES['QaSeam'] / 'snapshot'
    snapshot.mkdir(parents=True)
    source_file = source / 'fixture/input.cpp'
    source_file.parent.mkdir(parents=True)
    source_file.write_bytes(b'original source')
    mirror = snapshot / 'fixture/input.cpp'
    mirror.parent.mkdir(parents=True)
    mirror.write_bytes(source_file.read_bytes())
    external = base / 'prefix/fixture.so'
    external.parent.mkdir(parents=True)
    external.write_bytes(b'locked prefix')
    relative_artifact = 'gradle-home/caches/modules-2/files-2.1/fixture.jar'
    artifact = snapshot.parent / relative_artifact
    artifact.parent.mkdir(parents=True)
    artifact.write_bytes(b'locked jar')
    metadata = snapshot.parent / 'gradle-home/caches/modules-2/metadata.bin'
    metadata.write_bytes(b'normal metadata')
    helpers = []
    for name in NAMES:
        data = (HELPERS / name).read_bytes()
        (root / name).write_bytes(data)
        helpers.append({'path':name, 'bytes':len(data), 'sha256':digest(root / name)})
    rows = [{'path':'fixture/input.cpp', 'bytes':source_file.stat().st_size, 'sha256':digest(source_file)}]
    write(root / 'source-paths.json', ['fixture/input.cpp'])
    write(root / 'source-before.json', rows)
    with zipfile.ZipFile(root / 'source.zip', 'x') as package:
        package.write(source_file, 'fixture/input.cpp')
    binding = {'packageRoot':'E:/Qin/ai/redroid_player/' + REL.as_posix(), 'sourceFiles':1,
               'sourceBytes':source_file.stat().st_size}
    for file, key in [('source-paths.json','sourcePathsSha256'), ('source-before.json','manifestSha256'), ('source.zip','packageSha256')]:
        binding[key] = digest(root / file)
    lock = dict(binding, freezeReference='C5-ANDROID-OFFLINE-CACHE-COMPLETE-20261025-f61c4c8-V1',
                stages=STAGES, helpers=helpers,
                externalInputs=[{'path':str(external.resolve()), 'bytes':external.stat().st_size, 'sha256':digest(external)}],
                cacheInputs=[{'path':relative_artifact, 'bytes':artifact.stat().st_size, 'sha256':digest(artifact)}])
    write(root / 'package-binding.json', binding)
    write(root / 'source-package-lock.json', lock)
    out = root / STAGES['QaSeam']
    out.mkdir()
    write(out / 'cache-inputs.json', lock['cacheInputs'])
    write(out / 'preparation-result.json', {'status':'PREPARED_ONLY_NOT_TEST_PASS', 'mode':'QaSeam'})
    write(out / 'run-go.json', {'approved':True, 'mode':'QaSeam', 'stage':STAGES['QaSeam'],
          'snapshot':str(snapshot), 'sourcePackageLockSha256':digest(root / 'source-package-lock.json'), 'actions':['build']})
    ns = dict(hashlib=hashlib, json=json, os=os, Path=Path, PurePosixPath=PurePosixPath,
              re=re, shutil=shutil, subprocess=subprocess, sys=sys, time=time,
              traceback=traceback, zipfile=zipfile, SOURCE=source, ROOT=root, PROJECT=project,
              RELATIVE_ROOT=REL, STAGES=STAGES, HELPERS=NAMES, POWERSHELL='BOUNDARY_ONLY',
              __file__=str(HELPERS / 'launch_android_native_v1.py'))
    functions(HELPERS / 'prepare_android_native_v1.py', ns)
    return types.SimpleNamespace(ns=ns, root=root, out=out, snapshot=snapshot,
                                 mirror=mirror, external=external, artifact=artifact, metadata=metadata)


def rejected(call):
    try:
        call()
    except (AssertionError, ValueError, RuntimeError) as error:
        return True, type(error).__name__ + ':' + str(error)
    return False, None


def input_case(kind):
    f = fixture('R01-' + kind)
    f.ns['verify_inputs']()  # 先验证夹具可达，避免把准备错误当RED。
    target = {'mirror':f.mirror, 'external':f.external, 'artifact':f.artifact, 'metadata':f.metadata}[kind]
    target.write_bytes(b'changed fixture bytes')
    refused, error = rejected(f.ns['verify_inputs'])
    expected = kind != 'metadata'
    return refused == expected, {'expectedReject':expected, 'actualReject':refused, 'error':error,
                                 'function':'verify_inputs', 'changed':str(target), 'buildCalls':0}


def launch_case(kind):
    f = fixture('R02-' + kind)
    functions(HELPERS / 'launch_android_native_v1.py', f.ns)
    calls = []
    def child(*args, **kwargs):
        calls.append({'argv':args[0], 'timeout':kwargs.get('timeout')})
        if kind == 'timeout':
            # 不挂起真实进程；边界替身报告真实TimeoutExpired，检查调用方是否已提供有限时限。
            raise subprocess.TimeoutExpired(args[0], kwargs.get('timeout', 0))
        return types.SimpleNamespace(returncode=0)
    real_verify = f.ns['verify_inputs']
    verifies = []
    def verify_boundary():
        verifies.append(True)
        if kind == 'postguard' and len(verifies) == 2:
            raise AssertionError('CONTROLLED_POST_BUILD_GUARD_FAILURE')
        return real_verify()
    f.ns['verify_inputs'] = verify_boundary
    f.ns['subprocess'] = types.SimpleNamespace(run=child, STDOUT=subprocess.STDOUT)
    f.ns['resource_gate'] = lambda *args: None
    f.ns['sys'] = types.SimpleNamespace(argv=['helper', 'QaSeam', 'build'])
    result = None
    exception = None
    try:
        result = f.ns['main']()
    except BaseException as error:
        exception = type(error).__name__ + ':' + str(error)
    records = {p.name:json.loads(p.read_text(encoding='utf-8')) for p in f.out.glob('*.json')}
    # 合同要求外层终态与子exit分开；当前helper没有外层终态文件，不能拿traceback冒充。
    terminal = [value for value in records.values() if isinstance(value, dict) and
                value.get('outerExitCode', value.get('outerExit', 0)) != 0 and value.get('firstError')]
    raw = records.get('build-raw-helper-exit.json')
    finite = bool(calls) and isinstance(calls[0]['timeout'], (int, float)) and 0 < calls[0]['timeout'] < 86400
    passed = bool(terminal) and (finite if kind == 'timeout' else raw is not None and raw['exitCode'] == 0)
    return passed, {'function':'launch.main', 'controlledChildCalls':calls, 'finiteTimeout':finite,
                    'returned':result, 'exception':exception, 'childRawExit':raw,
                    'outerTerminalRecords':terminal, 'files':sorted(records), 'realBuildCalls':0}


def budget_case(name, volume, d_free, e_free, v_free, d_add, e_add, v_add, expect_reject):
    f = fixture('R03-' + name)
    host = {'windowsFreeKiB':8*1024**2, 'hostDFreeBytes':d_free*GIB,
            'hostEFreeBytes':e_free*GIB, 'vhdxPath':volume + ':/fixture/ext4.vhdx',
            'vhdxHostFreeBytes':v_free*GIB, 'windowsHeavy':[]}
    # 同卷身份一并供真实函数读取；旧实现没有消费这些信息。
    host.update(hostDVolumeIdentity='D', hostEVolumeIdentity='E', vhdxHostVolumeIdentity=volume)
    class Proc:
        def __init__(self, path): self.path = path
        def read_text(self): return 'MemAvailable: 8388608 kB\n'
        def iterdir(self): return iter(())
    def controlled_path(value):
        return Proc(value) if str(value) in ['/proc', '/proc/meminfo'] else Path(value)
    f.ns['Path'] = controlled_path
    f.ns['os'] = types.SimpleNamespace(getpid=lambda:100, getppid=lambda:1)
    f.ns['shutil'] = types.SimpleNamespace(disk_usage=lambda _:types.SimpleNamespace(free=30*GIB))
    external_calls = []
    def check_output(*args, **kwargs):
        external_calls.append({'argv':args[0], 'timeout':kwargs.get('timeout')})
        return json.dumps(host)
    f.ns['subprocess'] = types.SimpleNamespace(check_output=check_output)
    go = {'resourceBudget':{'basis':'互不重叠的各项新增预算', 'vhdxPath':host['vhdxPath'],
          'hostDAdditionalBytes':d_add*GIB, 'hostEAdditionalBytes':e_add*GIB,
          'vhdxHostAdditionalBytes':v_add*GIB, 'ext4AdditionalBytes':GIB}}
    refused, error = rejected(lambda:f.ns['resource_gate'](f.out, 'control', go))
    return refused == expect_reject, {'function':'resource_gate', 'host':host, 'budget':go['resourceBudget'],
        'expectedReject':expect_reject, 'actualReject':refused, 'error':error,
        'externalCalls':len(external_calls), 'realExternalCalls':0}


def main():
    assert not RUN.exists(), '不覆盖或重试已有run'
    RUN.mkdir()
    before = {name:digest(HELPERS / name) for name in NAMES}
    write(RUN / 'helper-before.json', before)
    cases = [(f'R01-{kind}', lambda kind=kind:input_case(kind)) for kind in ['mirror','external','artifact','metadata']]
    cases += [(f'R02-{kind}', lambda kind=kind:launch_case(kind)) for kind in ['timeout','postguard']]
    cases += [('R03-VHDX-D', lambda:budget_case('vhdx-d', 'D',12,20,12,0,0,3,True)),
              ('R03-VHDX-E', lambda:budget_case('vhdx-e', 'E',20,9,9,0,2,3,True)),
              ('R03-INDEPENDENT-PASS', lambda:budget_case('independent', 'F',12,9,9,1,2,3,False)),
              ('R03-SAME-D-LEGAL', lambda:budget_case('same-d-legal', 'D',15,20,15,1,0,3,False))]
    results = []
    for name, call in cases:
        try:
            passed, observed = call()
        except BaseException:
            results.append({'id':name, 'status':'UNKNOWN_FIXTURE_FAILURE', 'traceback':traceback.format_exc()})
            break
        results.append({'id':name, 'status':'PASS' if passed else 'FAIL_CONTRACT_RED', **observed})
        print(name, results[-1]['status'], flush=True)
    after = {name:digest(HELPERS / name) for name in NAMES}
    write(RUN / 'helper-after.json', after)
    assert before == after
    report = {'status':'RED' if any(r['status']=='FAIL_CONTRACT_RED' for r in results) else 'PASS',
              'results':results, 'helperUnchanged':True, 'realBuildOrKeyOrDeviceCalls':0,
              'testSourceSha256':digest(Path(__file__)), 'argv':sys.argv, 'cwd':str(Path.cwd()),
              'outerExitCode':1 if any(r['status']!='PASS' for r in results) else 0,
              'boundary':'真实函数行为控制；不等于Native/Android/APK/设备验收'}
    write(RUN / 'behavior-results.json', report)
    return report['outerExitCode']


if __name__ == '__main__':
    raise SystemExit(main())
