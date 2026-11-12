"""真实launcher及resource_gate拒绝链；仅外部边界替身和自建小child。"""
import importlib.util
import json
from pathlib import Path
import shutil
import subprocess
import sys
import time
import traceback
import types

sys.dont_write_bytecode = True
HERE = Path(__file__).resolve().parent
RUN = HERE / 'launcher-controls-01'
spec = importlib.util.spec_from_file_location('helper_controls', HERE/'helper_behavior_green_v1.py')
base = importlib.util.module_from_spec(spec)
spec.loader.exec_module(base)
base.RUN = RUN


def controlled_boundaries(f, child):
    ns = f.ns
    base.functions(base.HELPERS/'launch_android_native_v1.py', ns)
    calls = {'resource':[], 'child':[]}
    host = {'windowsFreeKiB':8*1024**2, 'hostDFreeBytes':30*base.GIB, 'hostEFreeBytes':30*base.GIB,
            'vhdxPath':'D:/fixture/ext4.vhdx', 'vhdxHostFreeBytes':30*base.GIB, 'windowsHeavy':[],
            'hostDVolumeIdentity':'volume-d', 'hostEVolumeIdentity':'volume-e', 'vhdxHostVolumeIdentity':'volume-d'}
    class Proc:
        def read_text(self): return 'MemAvailable: 8388608 kB\n'
        def iterdir(self): return iter(())
    ns['Path'] = lambda value:Proc() if str(value) in ['/proc','/proc/meminfo'] else Path(value)
    ns['os'] = types.SimpleNamespace(getpid=lambda:100, getppid=lambda:1)
    ns['shutil'] = types.SimpleNamespace(disk_usage=lambda _:types.SimpleNamespace(free=30*base.GIB))
    def check_output(args, **kwargs):
        calls['resource'].append({'argv':args, 'timeout':kwargs.get('timeout')})
        assert 0 < kwargs['timeout'] <= 20
        return json.dumps(host)
    def run(args, **kwargs):
        calls['child'].append({'argv':args,'timeout':kwargs.get('timeout')})
        assert 0 < kwargs['timeout'] <= 1800
        return child(args,kwargs)
    ns['subprocess'] = types.SimpleNamespace(check_output=check_output, run=run, STDOUT=subprocess.STDOUT)
    ns['sys'] = types.SimpleNamespace(argv=['helper','QaSeam','build'])
    go = json.loads((f.out/'run-go.json').read_text(encoding='utf-8'))
    go['resourceBudget'] = {'basis':'互不重叠的各项增量','vhdxPath':host['vhdxPath'],
        'hostDAdditionalBytes':base.GIB,'hostEAdditionalBytes':base.GIB,
        'vhdxHostAdditionalBytes':base.GIB,'ext4AdditionalBytes':base.GIB}
    base.write(f.out/'run-go.json',go)
    return calls,go


def terminal(out):
    return json.loads((out/'build-outer-result.json').read_text(encoding='utf-8'))


def preflight(name):
    f = base.fixture('launch-' + name)
    calls,_ = controlled_boundaries(f,lambda *_:types.SimpleNamespace(returncode=0))
    target = {'mirror':f.mirror,'external':f.external,'artifact':f.artifact,'metadata':f.metadata}[name]
    target.write_bytes(b'changed bytes')
    outer = f.ns['main']()
    result = terminal(f.out)
    if name == 'metadata':
        assert outer == 0 and result['outerExitCode'] == 0 and result['childExitCode'] == 0
        assert len(calls['child']) == len(calls['resource']) == 1
    else:
        assert outer != 0 and result['childExitCode'] is None and result['firstError']['phase'] == 'preflight'
        assert not calls['child'] and not calls['resource']
    return {'terminal':result,'calls':calls}


def postguard(name, child_exit):
    f = base.fixture(name)
    def child(*_):
        (f.mirror if child_exit == 0 else f.external).write_bytes(b'changed after child')
        return types.SimpleNamespace(returncode=child_exit)
    calls,_ = controlled_boundaries(f,child)
    outer = f.ns['main']()
    result = terminal(f.out)
    raw = json.loads((f.out/'build-raw-helper-exit.json').read_text(encoding='utf-8'))
    assert outer != 0 and result['childExitCode'] == raw['exitCode'] == child_exit
    assert result['guardError']['phase'] == 'postguard' and len(calls['child']) == 1
    if child_exit:
        assert result['firstError'] == {'phase':'child','exitCode':child_exit}
    else:
        assert result['firstError']['phase'] == 'postguard'
    return {'terminal':result,'raw':raw,'calls':calls}


def start_failure():
    f = base.fixture('start-failure')
    def child(*_): raise OSError('CONTROLLED_START_FAILURE')
    calls,_ = controlled_boundaries(f,child)
    outer = f.ns['main']()
    result = terminal(f.out)
    assert outer != 0 and result['childExitCode'] is None and result['firstError']['type'] == 'OSError'
    assert result['firstError']['phase'] == 'child' and len(calls['child']) == 1
    return {'terminal':result,'calls':calls}


def timeout_blocks_next_stage():
    f = base.fixture('timeout-block-next')
    owned = []
    def child(args,kwargs):
        # 只创建无后代的固定Python小进程；库超时只终止本次自建child。
        start = time.time()
        try:
            subprocess.run([sys.executable,'-B','-c','import time; print("CONTROLLED_CHILD", flush=True); time.sleep(5)'],
                stdout=kwargs['stdout'],stderr=subprocess.STDOUT,timeout=0.1)
            raise AssertionError('小child应超时')
        except subprocess.TimeoutExpired as error:
            owned.append({'actualChildArgv':error.cmd,'actualTimeoutSeconds':error.timeout,
                          'elapsedSeconds':time.time()-start,'directChildKilledAndWaitedBySubprocessRun':True})
            raise
    calls,go = controlled_boundaries(f,child)
    outer = f.ns['main']()
    result = terminal(f.out)
    assert outer == 124 and result['descendantsStatus'] == 'UNKNOWN_BLOCK_NEXT_HEAVY'
    assert result['firstError']['type'] == 'TimeoutExpired' and len(owned) == 1
    assert owned[0]['elapsedSeconds'] < 10
    # 新stage具有合法镜像和输入；唯一阻断原因必须是上一次超时的持久终态。
    candidate_out = f.root/base.STAGES['Candidate']
    candidate_out.mkdir()
    candidate_run = f.snapshot.parent.parent/base.STAGES['Candidate']
    shutil.copytree(f.snapshot.parent,candidate_run)
    base.write(candidate_out/'cache-inputs.json',json.loads((f.out/'cache-inputs.json').read_text(encoding='utf-8')))
    base.write(candidate_out/'preparation-result.json',{'status':'PREPARED_ONLY_NOT_TEST_PASS','mode':'Candidate'})
    go.update(mode='Candidate',stage=base.STAGES['Candidate'],snapshot=str(candidate_run/'snapshot'))
    base.write(candidate_out/'run-go.json',go)
    f.ns['sys'].argv = ['helper','Candidate','build']
    next_outer = f.ns['main']()
    blocked = terminal(candidate_out)
    assert next_outer != 0 and blocked['childExitCode'] is None
    assert blocked['firstError']['phase'] == 'preflight'
    assert blocked['firstError']['message'] == 'PREVIOUS_CHILD_DESCENDANTS_UNKNOWN'
    assert len(calls['child']) == len(calls['resource']) == 1
    return {'timeoutTerminal':result,'blockedNextTerminal':blocked,'calls':calls,'ownedChild':owned}


def main():
    assert not RUN.exists(), '不覆盖已有run'
    RUN.mkdir()
    before = {name:base.digest(base.HELPERS/name) for name in base.NAMES}
    cases = [(name,lambda name=name:preflight(name)) for name in ['mirror','external','artifact','metadata']]
    cases += [('child0-mirror-postguard',lambda:postguard('child0-mirror-postguard',0)),
              ('child17-first-error-preserved',lambda:postguard('child17-first-error-preserved',17)),
              ('start-failure',start_failure),('timeout-block-next-stage',timeout_blocks_next_stage)]
    results = []
    for name,call in cases:
        try:
            results.append({'id':name,'status':'PASS','observed':call()})
            print('LAUNCHER_CONTROL',name,'PASS',flush=True)
        except BaseException:
            results.append({'id':name,'status':'FAIL_STOPPED','traceback':traceback.format_exc()})
            print('LAUNCHER_CONTROL',name,'FAIL_STOPPED',flush=True)
            break
    after = {name:base.digest(base.HELPERS/name) for name in base.NAMES}
    assert before == after
    report = {'status':'PASS_LIGHTWEIGHT_ONLY' if len(results)==8 and all(r['status']=='PASS' for r in results) else 'FAIL',
        'results':results,'helperBefore':before,'helperAfter':after,'testSha256':base.digest(Path(__file__)),
        'argv':sys.argv,'cwd':str(Path.cwd()),'realBuildOrResourcesOrKeyOrDeviceCalls':0,
        'ownedTinyPythonChildCount':sum(len(r.get('observed',{}).get('ownedChild',[])) for r in results)}
    base.write(RUN/'launcher-control-results.json',report)
    return 0 if report['status'].startswith('PASS') else 1


if __name__ == '__main__':
    raise SystemExit(main())
