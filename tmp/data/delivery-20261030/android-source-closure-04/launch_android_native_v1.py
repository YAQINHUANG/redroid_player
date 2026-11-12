"""固定三 Mode 的一次 prepare/build 包装；首错保留，不自动重试。"""
import json
from pathlib import Path
import subprocess
import sys
import time
import traceback

sys.dont_write_bytecode = True
from prepare_android_native_v1 import ROOT, PROJECT, RELATIVE_ROOT, STAGES, POWERSHELL, sha, save, verify_inputs, resource_gate, immutable_cache



def main():
    start = time.time()
    out = None; action = None; args = None; child_exit = None
    first_error = None; guard_error = None; outer_exit = 1; phase = 'preflight'
    descendants = 'NOT_STARTED'
    try:
        assert len(sys.argv) == 3 and sys.argv[1] in STAGES and sys.argv[2] in ['prepare', 'build']
        mode, action = sys.argv[1:]
        stage = STAGES[mode]; out = ROOT / stage; snapshot = PROJECT / RELATIVE_ROOT / stage / 'snapshot'
        assert out.is_dir() and not (out / (action + '-launch.json')).exists()
        lock, binding, rows = verify_inputs()
        go = json.loads((out / 'run-go.json').read_text(encoding='utf-8-sig'))
        assert go['approved'] is True and go['mode'] == mode and go['stage'] == stage and go['snapshot'] == str(snapshot)
        assert go['sourcePackageLockSha256'] == sha(ROOT / 'source-package-lock.json')
        assert action in go['actions']
        if action == 'prepare':
            assert not snapshot.parent.exists()
            args = ['python3', '-B', '-u', str(ROOT / 'prepare_android_native_v1.py'), mode]
        else:
            assert snapshot.is_dir()
            prepared = json.loads((out / 'preparation-result.json').read_text())
            assert prepared['status'] == 'PREPARED_ONLY_NOT_TEST_PASS' and prepared['mode'] == mode
            args = [POWERSHELL, '-NoProfile', '-NonInteractive', '-File', 'E:/Qin/ai/redroid_player/github/mpv-android/app/src/test/scripts/build_archive_variants.ps1', '-Mode', mode, '-WslSnapshot', str(snapshot), '-GradleEnvironmentJson', 'E:/Qin/ai/redroid_player/' + RELATIVE_ROOT.as_posix() + '/' + stage + '/build-environment.json']
        resource_gate(out, action, go)
        timeout = 900 if action == 'prepare' else 1800
        save(out, action + '-launch.json', {'argv':args, 'cwd':str(ROOT), 'mode':mode, 'stage':stage, 'startEpoch':start, 'timeoutSeconds':timeout, 'runnerSha256':sha(Path(__file__)), 'sourcePackageLockSha256':sha(ROOT / 'source-package-lock.json')})
        phase = 'child'
        with (out / (action + '-raw.log')).open('x', encoding='utf-8') as log:
            result = subprocess.run(args, cwd=ROOT, stdout=log, stderr=subprocess.STDOUT, timeout=timeout)
        child_exit = result.returncode
        descendants = 'DIRECT_CHILD_EXITED'
        if child_exit != 0:
            first_error = {'phase':'child', 'exitCode':child_exit}
        save(out, action + '-raw-helper-exit.json', {'exitCode':child_exit, 'startEpoch':start, 'endEpoch':time.time()})
        helper_terminal = out / 'prepare-helper-outer-result.json'
        if action == 'prepare' and helper_terminal.exists() and json.loads(helper_terminal.read_text())['descendantsStatus'] == 'UNKNOWN_BLOCK_NEXT_HEAVY':
            descendants = 'UNKNOWN_BLOCK_NEXT_HEAVY'
        phase = 'postguard'
        cache_metadata = []
        for directory in ['gradle-home/caches/modules-2', 'gradle-home/wrapper', 'robolectric-jars']:
            for path in sorted((snapshot.parent / directory).rglob('*')):
                if path.is_file() and not immutable_cache(path.relative_to(snapshot.parent)):
                    cache_metadata.append({'path':str(path.relative_to(snapshot.parent)), 'bytes':path.stat().st_size, 'sha256':sha(path)})
        save(out, action + '-cache-metadata-after.json', cache_metadata)
        verify_inputs()
        outer_exit = child_exit if child_exit >= 0 else 1
        if descendants == 'UNKNOWN_BLOCK_NEXT_HEAVY':
            outer_exit = 124
    except Exception as error:
        failure = {'phase':phase, 'type':type(error).__name__, 'message':str(error), 'traceback':traceback.format_exc()}
        if phase == 'postguard':
            guard_error = failure
        if first_error is None:
            first_error = failure
        outer_exit = child_exit if child_exit is not None and child_exit > 0 else 1
        if type(error).__name__ == 'TimeoutExpired':
            outer_exit = 124
            descendants = 'UNKNOWN_BLOCK_NEXT_HEAVY'
    finally:
        terminal = {'outerExitCode':outer_exit, 'childExitCode':child_exit, 'firstError':first_error, 'guardError':guard_error, 'descendantsStatus':descendants, 'argv':args, 'startEpoch':start, 'endEpoch':time.time(), 'status':'OUTER_COMPLETED' if outer_exit == 0 else 'FAILED_NOT_PUBLISHED'}
        if out is not None and out.is_dir():
            try:
                save(out, action + '-outer-result.json', terminal)
            except Exception as error:
                # 保存故障本身不得覆盖首错或真实 child exit；终端仍输出可读终态。
                terminal['recordError'] = {'type':type(error).__name__, 'message':str(error)}
                if first_error is None:
                    terminal['firstError'] = terminal['recordError']
                terminal['outerExitCode'] = outer_exit = outer_exit or 1
                terminal['status'] = 'FAILED_NOT_PUBLISHED'
        print(json.dumps(terminal, ensure_ascii=False), flush=True)
    return outer_exit


if __name__ == '__main__':
    raise SystemExit(main())
