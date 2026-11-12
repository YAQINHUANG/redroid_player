#!/usr/bin/env python3
"""Windows Root的固定08单动作入口；仅消费经独立审核的新Go。"""

import argparse
from contextlib import contextmanager
import copy
import ctypes
from datetime import datetime, timezone
import hashlib
import json
import math
import os
from pathlib import Path, PurePosixPath
import re
import shutil
import subprocess
import sys
import time
import traceback


PROJECT = Path(__file__).absolute().parents[5]
SCOPE_REL = "tmp/data/delivery-20261026/core-no-load-reason-diagnosis-01/lifecycle-barrier-supplement-01"
SCOPE = PROJECT / SCOPE_REL
WSL_PROJECT = PurePosixPath("/mnt/e-meta/Qin/ai/redroid_player")
EXPECTED_PROJECT = Path("E:/Qin/ai/redroid_player") if os.name == "nt" else Path(WSL_PROJECT)
WSL_SCOPE = WSL_PROJECT / SCOPE_REL
ROOT_TEXT = "/mnt/e-meta/Qin/ai/redroid_player/tmp/data/seek-completion-build/core-s1-20261023-08/host"
ROOT = PurePosixPath(ROOT_TEXT) if os.name == "nt" else Path(ROOT_TEXT)
WINDOWS_ROOT = "E:/Qin/ai/redroid_player/tmp/data/seek-completion-build/core-s1-20261023-08/host"
PARENT_FREEZE = "C5-SEEK-COMPLETION-CORE-S1-20261023-32db9a04-V1"
SUPPLEMENT = "C5-CORE-S1-LIFECYCLE-ADMISSION-DRAIN-20261026-V2"
LOCK_REL = "build_assets/mpv_seek_completion/source-lock-v1.json"
HELPER_REL = "build_assets/mpv_seek_completion/materialize_and_build.py"
RUNNER_REL = "build_assets/mpv_seek_completion/run_core_behavior_tests.py"
C_REL = "tmp/data/delivery-20261025/core-s1-resume/mpv_seek_completion_core_test.production-draft.c"
CONTROLLER_REL = SCOPE_REL + "/root_execute_step.py"
SUPERVISOR_REL = SCOPE_REL + "/root_owned_action.py"
PATCH_RELS = ("docs/provenance/timeline-v2-stage0b/mpv-vaapi-android.patch",
              "build_assets/mpv_seek_completion/seek-completion-v1.patch")
ACTIONS = ("prepare-mpv", "materialize-deps", "build")
BUDGETS = dict(zip(ACTIONS, (900, 3600, 64800)))
BASE_LOCK_SHA = "c8adc850aba3d20bc9c30feae573ea5a507974336d230077768dcf0b7df478ae"
GIB = 1024 ** 3
RESERVED = 15 * GIB
HEAVY_NAMES = {"java", "gradle", "ninja", "make", "cc", "cc1", "cc1plus", "gcc", "g++",
               "clang", "clang++", "ld", "cmake", "core-test", "ffmpeg"}
PYTHON_HEAVY = ("materialize_and_build.py", "run_core_behavior_tests.py", "prepare_owned_cache_v1.py",
                "prepare_android_native_v1.py", "root_owned_action.py", "root_execute_step.py")
OBSERVER_POLL_SECONDS = 5
OBSERVER_HEARTBEAT_SECONDS = 30


def require(ok, message):
    if not ok:
        raise RuntimeError(message)


def no_links(path):
    for item in (path, *path.parents):
        require(not item.is_symlink() and not getattr(item, "is_junction", lambda: False)(),
                "拒绝链接路径：" + str(item))


def digest(path):
    no_links(path)
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def read_json(path):
    no_links(path)
    return json.loads(path.read_text(encoding="utf-8-sig"))


def write_new(path, value):
    no_links(path)
    with path.open("x", encoding="utf-8", newline="\n") as stream:
        json.dump(value, stream, ensure_ascii=False, indent=2)
        stream.write("\n")
        stream.flush()
        os.fsync(stream.fileno())


def file_record(path, relative=None):
    no_links(path)
    require(path.is_file(), "缺固定文件：" + str(path))
    return {"path": relative or str(path), "bytes": path.stat().st_size, "sha256": digest(path)}


def scalar_differences(old, new, pointer=""):
    if type(old) is not type(new):
        return [pointer]
    if isinstance(old, dict):
        if old.keys() != new.keys():
            return [pointer + "/KEY_SET"]
        return [p for key in old for p in scalar_differences(old[key], new[key], pointer + "/" + key)]
    if isinstance(old, list):
        if len(old) != len(new):
            return [pointer + "/LENGTH"]
        return [p for index in range(len(old)) for p in
                scalar_differences(old[index], new[index], pointer + "/" + str(index))]
    return [] if old == new else [pointer]


def lock_transition():
    archive = SCOPE / "source-lock-07-before-08-v1.json"
    require(digest(archive) == BASE_LOCK_SHA, "原07锁归档身份不符")
    old, current = read_json(archive), read_json(PROJECT / LOCK_REL)
    require(current["ownedRoots"] == {"windows": WINDOWS_ROOT, "wsl": str(ROOT)} and
            current["heavyExecution"]["goRecordFields"]["ownedRoot"] == str(ROOT), "08根字段不符")
    allowed = {"/ownedRoots/windows", "/ownedRoots/wsl", "/heavyExecution/goRecordFields/ownedRoot", "/wslExistingAnchor"}
    require(current['wslExistingAnchor'] == str(WSL_PROJECT / 'tmp/data'), '08 anchor不符')
    restored = copy.deepcopy(current)
    restored['wslExistingAnchor'] = old['wslExistingAnchor']
    restored["ownedRoots"] = copy.deepcopy(old["ownedRoots"])
    restored["heavyExecution"]["goRecordFields"]["ownedRoot"] = old["heavyExecution"]["goRecordFields"]["ownedRoot"]
    for relative in (RUNNER_REL, C_REL):
        indexes = [i for i, row in enumerate(old["productionInputs"]) if row["path"] == relative]
        require(len(indexes) == 1, "原输入记录不唯一")
        index = indexes[0]
        require(current["productionInputs"][index]["path"] == relative, "输入路径或顺序变化")
        for key in ("bytes", "sha256"):
            allowed.add(f"/productionInputs/{index}/{key}")
            restored["productionInputs"][index][key] = old["productionInputs"][index][key]
    changed = scalar_differences(old, current)
    require(set(changed) == allowed and len(changed) == 8 and not scalar_differences(old, restored),
            "锁差分超出八个精确标量或不可逆")
    require(current["freezeReference"] == PARENT_FREEZE and "testOnlyRebind" not in current, "父冻结或重绑边界变化")
    return {"baselineSha256": BASE_LOCK_SHA, "currentSha256": digest(PROJECT / LOCK_REL),
            "changedScalars": changed, "restoredTypedStructureEqualsOriginal": True}


def input_identities():
    lock = read_json(PROJECT / LOCK_REL)
    require([row["path"] for row in lock["productionInputs"]] == [HELPER_REL, RUNNER_REL, C_REL],
            "productionInputs路径集合或顺序不符")
    require([row["path"] for row in lock["patches"]] == list(PATCH_RELS), "补丁路径集合不符")
    result = {relative: file_record(PROJECT / relative, relative)
              for relative in (LOCK_REL, HELPER_REL, RUNNER_REL, C_REL, *PATCH_RELS)}
    for row in lock["productionInputs"] + lock["patches"]:
        require(row == result[row["path"]], "生产输入与锁不符：" + row["path"])
    return result


def action_output(action):
    return SCOPE / "actions" / (action + "-v1")


def check_predecessor(action, go=None):
    index = ACTIONS.index(action)
    if not index:
        if os.name != "nt":
            no_links(ROOT)
            require(not ROOT.exists(), "08根已存在，禁止prepare覆盖或续写")
        return
    path = action_output(ACTIONS[index - 1]) / "step-binding-v1.json"
    prior = read_json(path)
    require(prior["status"] == "PASS" and prior["ownedTerminal"] == "GONE" and
            prior["action"] == ACTIONS[index - 1] and prior["outerExit"] == 0 and prior["helperExit"] == 0 and
            prior["inputIdentities"] == input_identities(), "前序动作未成功或输入变化，阻止下一heavy")
    require(prior["controllerSha256"] == digest(PROJECT / CONTROLLER_REL) and
            prior["supervisorSha256"] == digest(PROJECT / SUPERVISOR_REL), "前序控制脚本身份变化")
    if go is not None:
        require(go["predecessorBindingSha256"] == digest(path), "前序binding摘要不符")
    prior_go_relative = SCOPE_REL + "/root-" + ACTIONS[index - 1] + "-go-v1.json"
    require(prior["go"] == file_record(PROJECT / prior_go_relative, prior_go_relative), "前序Go原件变化")
    expected_post = {"inputIdentities": prior["inputIdentities"], "goSha256": prior["go"]["sha256"],
                     "controllerSha256": prior["controllerSha256"], "supervisorSha256": prior["supervisorSha256"]}
    require(prior.get("postcheck") == expected_post and "postcheckError" not in prior, "前序动作后身份核对缺失或失败")
    supervisor_relative = SCOPE_REL + "/actions/" + ACTIONS[index - 1] + "-v1/supervisor-result.json"
    supervisor_path = PROJECT / supervisor_relative
    require(prior["supervisorResult"] == file_record(supervisor_path, supervisor_relative), "前序监督器原件变化")
    result = read_json(supervisor_path)
    check_gone_result(result)
    check_post_resources(prior, result)
    check_action_timing(result, ACTIONS[index - 1])
    check_outer_observations(prior, ACTIONS[index - 1])
    require(result["status"] == "PASS" and result["helperExit"] == 0 and result["firstCause"] is None and
            result.get("postcheck") == expected_post and "postcheckError" not in result,
            "前序监督器未证明成功及动作后身份")
    if os.name != "nt":
        require(prior["artifacts"] == linux_artifacts(ACTIONS[index - 1]), "前序产物实际身份变化")


def validate_go(path, action, expected_sha=None):
    require(PROJECT == EXPECTED_PROJECT, "拒绝其它项目副本执行生产动作")
    expected = SCOPE / ("root-" + action + "-go-v1.json")
    require(path.absolute() == expected, "只接受本动作固定Go路径")
    before = digest(path)
    require(expected_sha is None or before == expected_sha, "Go运输摘要不符")
    go = read_json(path)
    require(digest(path) == before, "读取Go期间变化")
    require(go["status"] == "GO_CORE_S1_HEAVY" and go["freezeReference"] == PARENT_FREEZE and
            go["supplementReference"] == SUPPLEMENT and go["ownedRoot"] == str(ROOT) and
            go["windowsRoot"] == WINDOWS_ROOT and go["allowedActions"] == [action] and
            type(go["actionDeadlineSeconds"]) is int and go["actionDeadlineSeconds"] == BUDGETS[action],
            "Go动作/根/冻结/deadline不符")
    require(not any(key in go for key in ("testOnlyRebind", "testOnlyRebindMode", "buildSourceLock", "buildSourceLockSha256")),
            "08拒绝测试重绑")
    expiry = datetime.fromisoformat(go["expiresUtc"].replace("Z", "+00:00"))
    require(expiry.tzinfo is not None and (expiry - datetime.now(timezone.utc)).total_seconds() >= BUDGETS[action] + 60,
            "Go有效窗不足动作deadline及60秒收尾")
    require(go["controllerPath"] == CONTROLLER_REL and go["supervisorPath"] == SUPERVISOR_REL and
            go["controllerSha256"] == digest(PROJECT / CONTROLLER_REL) and
            go["supervisorSha256"] == digest(PROJECT / SUPERVISOR_REL), "控制器/监督器身份不符")
    require(go["inputIdentities"] == input_identities() and
            go["sourceLockSha256"] == digest(PROJECT / LOCK_REL), "Go源码输入身份不符")
    lock_transition()
    metadata_view_gate()
    check_predecessor(action, go)
    return go, before


def is_heavy(name, command):
    name = name.lower().removesuffix(".exe")
    if name == "wsl":
        tokens = [quoted or bare for quoted, bare in re.findall(r'"([^"]*)"|(\S+)', command)]
        positions = [index for index, token in enumerate(tokens) if token in ("--exec", "-e")]
        if len(positions) != 1 or positions[0] + 1 >= len(tokens):
            return False
        arguments = tokens[positions[0] + 1:]
        program = arguments[0].replace("\\", "/").split("/")[-1].casefold()
        if not re.fullmatch(r"python(?:\d+(?:\.\d+)*)?(?:\.exe)?", program):
            return False
        for argument in arguments[1:]:
            if argument in ("-c", "-m"):
                return False
            if not argument.startswith("-"):
                return argument.replace("\\", "/").split("/")[-1].casefold() in (
                    "root_owned_action.py", "root_execute_step.py")
        return False
    return name in HEAVY_NAMES or (name.startswith("python") and any(token in command for token in PYTHON_HEAVY))


def popen_identity(process):
    result = {"pid": process.pid, "observedAtMonotonic": time.monotonic()}
    if os.name == "nt":
        values = [ctypes.c_ulonglong() for _ in range(4)]
        require(ctypes.windll.kernel32.GetProcessTimes(ctypes.c_void_p(int(process._handle)),
                *(ctypes.byref(value) for value in values)), "无法核验原Popen创建时间")
        result["creationTime100ns"] = values[0].value
    else:
        fields = Path(f"/proc/{process.pid}/stat").read_text().rsplit(")", 1)[1].split()
        result.update(starttime=int(fields[19]), pgid=int(fields[2]), sid=int(fields[3]))
    return result


def supervisor_terminal(path):
    if not path.exists():
        return False
    result = read_json(path)
    if result["ownedTerminal"] != "GONE":
        return False
    check_gone_result(result)
    return True


def observe_process(process, seconds, output, phase, record, streams, terminal=None):
    """超时只锁存首因，继续持有同一个Popen及调用者mutex，不发终止信号。"""
    started = time.monotonic()
    deadline = started + seconds
    errors = []
    timed_out = False
    offsets = {name: 0 for name in streams}
    try:
        process_id = popen_identity(process)
    except BaseException as error:
        process_id = {"pid": process.pid, "verification": "UNKNOWN", "error": repr(error)}
        errors.append(repr(error))
        record.setdefault("firstCause", {"type": "POPEN_IDENTITY_UNKNOWN", "phase": phase, "message": repr(error)})
    try:
        journal = (output / (phase + "-observation.jsonl")).open("x", encoding="utf-8", newline="\n")
    except OSError as error:
        journal = None
        errors.append(repr(error))

    def event(value):
        value.update(phase=phase, processIdentity=process_id, monotonic=time.monotonic())
        if journal is not None:
            try:
                journal.write(json.dumps(value, ensure_ascii=False) + "\n")
                journal.flush()
                os.fsync(journal.fileno())
            except OSError as error:
                errors.append(repr(error))
        try:
            print(json.dumps(value, ensure_ascii=False), flush=True)
        except (OSError, ValueError) as error:
            errors.append(repr(error))

    event({"state": "OBSERVING_ORIGINAL_POPEN", "observationDeadline": deadline})
    heartbeat = started
    result_error = None
    try:
        while True:
            code = process.poll()
            observed = time.monotonic()
            ready = terminal is None
            if code is not None and terminal is not None:
                try:
                    ready = terminal()
                    result_error = None
                except Exception as error:
                    result_error = repr(error)
            observed = time.monotonic()
            if observed >= deadline and not timed_out:
                timed_out = True
                record.setdefault("firstCause", {"type": "OUTER_OBSERVATION_TIMEOUT", "phase": phase,
                                  "seconds": seconds, "processIdentity": process_id, "monotonic": observed})
                record["status"] = "UNKNOWN_BLOCK_NEXT_HEAVY"
                event({"state": "UNKNOWN_BLOCK_NEXT_HEAVY", "reason": "等待超时，继续原Popen及原结果观察，不重跑/不杀会话"})
            for name, path in streams.items():
                try:
                    if path.exists():
                        with path.open("rb") as stream:
                            stream.seek(offsets[name])
                            chunk = stream.read(65536)
                            offsets[name] += len(chunk)
                        if chunk:
                            event({"state": "PROCESS_OUTPUT", "channel": name,
                                   "text": chunk.decode("utf-8", errors="replace")})
                except OSError as error:
                    errors.append(repr(error))
            if code is not None and ready:
                terminal_at = observed
                event({"state": "ORIGINAL_POPEN_EXITED_TERMINAL_CONFIRMED", "exitCode": code,
                       "timedOut": timed_out})
                break
            if observed - heartbeat >= OBSERVER_HEARTBEAT_SECONDS:
                event({"state": "UNKNOWN_BLOCK_NEXT_HEAVY" if timed_out or code is not None else "RUNNING",
                       "exitCode": code, "terminalConfirmed": ready, "resultError": result_error})
                heartbeat = observed
            try:
                if code is None:
                    remaining = deadline - time.monotonic()
                    process.wait(timeout=max(.01, min(OBSERVER_POLL_SECONDS, remaining)) if not timed_out
                                 else OBSERVER_POLL_SECONDS)
                else:
                    time.sleep(min(OBSERVER_POLL_SECONDS, 1))
            except subprocess.TimeoutExpired:
                pass
            except BaseException as error:
                # 无法观察时仍保留Popen；禁止沿异常路径释放mutex或丢失活会话。
                record.setdefault("firstCause", {"type": "ORIGINAL_POPEN_OBSERVATION_ERROR", "phase": phase,
                                  "message": repr(error), "processIdentity": process_id})
                event({"state": "UNKNOWN_BLOCK_NEXT_HEAVY", "error": repr(error)})
    finally:
        if journal is not None:
            journal.close()
    result = {"phase": phase, "processIdentity": process_id, "exitCode": code,
              "timedOut": timed_out, "observationStart": started, "observationDeadline": deadline,
              "observationSeconds": seconds, "terminalObservedMonotonic": terminal_at, "outputErrors": errors}
    record.setdefault("processObservations", []).append(result)
    return result


def metadata_view_gate():
    """只读复核已完成预检及本次 Windows/原视图/metadata 输入同一性。"""
    proof_path = SCOPE / 'drvfs-metadata-preflight-01/preflight-metadata-result-v1.json'
    require(digest(proof_path) == '8ddc1dea08390819560b27a9806e036a4404bc66244818d9c7c0086dcabecf7b',
            'metadata完整预检结果身份不符')
    proof = read_json(proof_path)
    require(proof['pass'] is True and proof['overallPass'] is True and proof['status'] == 'PASS'
            and proof['windowsAclComparison'] == 'PASS', 'metadata完整预检未通过')
    folder = proof_path.parent
    require(digest(folder / 'preflight-metadata-v1.py') == proof['toolSha256']
            and digest(folder / 'mount-state-v1.json') == proof['mountStateSha256']
            and digest(folder / 'preflight-metadata-console-v1.log') == proof['linuxConsoleSha256'],
            'metadata预检输入或Linux日志变化')
    linux = read_json(folder / 'preflight-metadata-console-v1.log')
    for name, filename in (('windows', 'windows-marker-v1.bin'), ('wsl', 'wsl-marker-v1.bin')):
        require(digest(folder / filename) == proof['windowsEvidence']['markers'][name]['sha256'],
                'metadata预检marker字节变化')
    if os.name == 'nt':
        return
    require(os.environ.get('WSL_DISTRO_NAME') == 'Ubuntu' and PROJECT == Path(WSL_PROJECT),
            '08仅使用默认Ubuntu的metadata项目视图')
    lines = Path('/proc/self/mountinfo').read_text().splitlines()
    for target, source in (('/mnt/e-meta', 'E:'), ('/mnt/e', 'E:\\')):
        selected = [line for line in lines if line.split()[4] == target]
        expected = linux['finalMountIdentity'][target]
        require(len(selected) == 1 and selected[0] == expected['raw']
                and expected['source'] == source and expected['fstype'] == '9p',
                '08挂载身份或原/mnt/e发生变化')
    state = read_json(folder / 'mount-state-v1.json')['currentMount']
    for config, key in (('/etc/wsl.conf', 'wslConfSha256'), ('/etc/fstab', 'fstabSha256')):
        require(digest(Path(config)) == state[key], 'WSL持久配置变化')
    # Go由Windows核验全部inputIdentities；Linux再与Go核验，并补原/mnt/e实际字节。
    for relative in (LOCK_REL, HELPER_REL, RUNNER_REL, C_REL, *PATCH_RELS,
                     SCOPE_REL + '/drvfs-metadata-preflight-01/windows-marker-v1.bin',
                     SCOPE_REL + '/drvfs-metadata-preflight-01/wsl-marker-v1.bin'):
        require(digest(PROJECT / relative) == digest(Path('/mnt/e/Qin/ai/redroid_player') / relative),
                '原/mnt/e与metadata输入字节不同：' + relative)

def linux_resources():
    metadata_view_gate()
    values = dict(line.split(":", 1) for line in Path("/proc/meminfo").read_text().splitlines())
    anchor = ROOT
    while not anchor.exists():
        anchor = anchor.parent
    no_links(anchor)
    return {"availableMemoryBytes": int(values["MemAvailable"].split()[0]) * 1024,
            "ownedDiskFreeBytes": shutil.disk_usage(anchor).free,
            "projectDiskFreeBytes": shutil.disk_usage(PROJECT).free, "ownedDiskProbe": str(anchor),
            "ext4RootFreeBytes": shutil.disk_usage("/").free, "observedMonotonic": time.monotonic()}


def check_linux_resources(value):
    require(value['ext4RootFreeBytes'] >= 5 * GIB, 'WSL实际ext4根不足5GiB')
    require(value["availableMemoryBytes"] >= 4 * GIB, "WSL可用内存低于4GiB")
    require(min(value["ownedDiskFreeBytes"], value["projectDiskFreeBytes"]) >= RESERVED + 5 * GIB,
            "WSL owned或项目卷扣累计预算后不足5GiB")


def check_linux_heavy():
    rows = {}
    for path in Path("/proc").iterdir():
        if not path.name.isdecimal():
            continue
        try:
            fields = (path / "stat").read_text().rsplit(")", 1)[1].split()
            rows[int(path.name)] = (int(fields[1]), (path / "comm").read_text().strip(),
                                    (path / "cmdline").read_bytes().replace(b"\0", b" ").decode(errors="replace"))
        except (FileNotFoundError, ProcessLookupError):
            continue
    ancestors, pid = set(), os.getpid()
    while pid in rows and pid not in ancestors:
        ancestors.add(pid)
        pid = rows[pid][0]
    require(not any(pid not in ancestors and is_heavy(name, command)
                    for pid, (_, name, command) in rows.items()), "WSL已有其它heavy进程")


def windows_resources():
    class Memory(ctypes.Structure):
        _fields_ = [("length", ctypes.c_ulong), ("load", ctypes.c_ulong)] + [
            (name, ctypes.c_ulonglong) for name in ("total", "available", "pageTotal", "pageAvailable", "virtualTotal", "virtualAvailable", "extended")]
    memory = Memory()
    memory.length = ctypes.sizeof(memory)
    require(ctypes.windll.kernel32.GlobalMemoryStatusEx(ctypes.byref(memory)), "Windows内存读取失败")
    import winreg
    bases = []
    with winreg.OpenKey(winreg.HKEY_CURRENT_USER, r"Software\Microsoft\Windows\CurrentVersion\Lxss") as registry:
        for index in range(winreg.QueryInfoKey(registry)[0]):
            with winreg.OpenKey(registry, winreg.EnumKey(registry, index)) as distro:
                if winreg.QueryValueEx(distro, "DistributionName")[0] == "Ubuntu":
                    bases.append(Path(winreg.QueryValueEx(distro, "BasePath")[0]).resolve())
    require(len(bases) == 1 and (bases[0] / "ext4.vhdx").is_file(), "Ubuntu VHDX宿主路径无法唯一确认")
    return {"availableMemoryBytes": memory.available, "dFreeBytes": shutil.disk_usage("D:/").free,
            "eFreeBytes": shutil.disk_usage("E:/").free, "vhdxHost": str(bases[0]),
            "vhdxHostFreeBytes": shutil.disk_usage(bases[0]).free, "observedMonotonic": time.monotonic()}


def check_windows_resources(value):
    require(value["availableMemoryBytes"] >= 4 * GIB, "Windows可用内存低于4GiB")
    require(value["dFreeBytes"] >= 9 * GIB + 10 * GIB, "D盘扣Android及证据预算后不足10GiB")
    require(value["eFreeBytes"] >= RESERVED + 5 * GIB and value["vhdxHostFreeBytes"] >= 5 * GIB,
            "E或VHDX宿主扣累计预算后不足5GiB")


def check_post_resources(step, result):
    """成功/GONE 后的三份资源采样缺一不可，不能以启动前资源代替。"""
    require(result['ownedTerminal'] == 'GONE' and 'postResourcesError' not in result
            and 'postResourcesError' not in step, '动作后资源或GONE证据缺失')
    supervisor = result['postResources']
    windows, independent = step['postResources']['windows'], step['postResources']['wsl']
    check_linux_resources(supervisor)
    check_linux_resources(independent)
    check_windows_resources(windows)
    require(supervisor['observedMonotonic'] >= result['firstGoneMonotonic']
            and independent['observedMonotonic'] >= result['firstGoneMonotonic']
            and windows['observedMonotonic'] >= step['processObservations'][0]['terminalObservedMonotonic'],
            '动作后资源采样早于确认GONE')

def check_windows_heavy():
    command = "[Console]::OutputEncoding=[Text.UTF8Encoding]::new($false); Get-CimInstance Win32_Process | Select-Object ProcessId,ParentProcessId,Name,CommandLine | ConvertTo-Json -Compress"
    result = subprocess.run(["pwsh", "-NoProfile", "-Command", command], capture_output=True, check=True, timeout=30)
    rows = json.loads(result.stdout.decode("utf-8-sig"))
    rows = rows if isinstance(rows, list) else [rows]
    parents = {row["ProcessId"]: row["ParentProcessId"] for row in rows}
    ancestors, pid = set(), os.getpid()
    while pid in parents and pid not in ancestors:
        ancestors.add(pid)
        pid = parents[pid]
    require(not any(row["ProcessId"] not in ancestors and
                    is_heavy(row["Name"], row["CommandLine"] or "") for row in rows), "Windows已有其它heavy进程")


def helper_command(action, go_path):
    command = ["/usr/bin/python3", "-B", "-u", str(WSL_PROJECT / HELPER_REL), action]
    if action != "prepare-mpv":
        command += ["--heavy-go", str(go_path)]
    return command


def wsl_root_python(*arguments):
    return ["wsl.exe", "-d", "Ubuntu", "--user", "root", "--exec", "/usr/bin/python3", *arguments]


def linux_artifacts(action):
    export = ROOT / "logs/mpv-export-receipt-v1.json"
    original = read_json(export)
    lock = read_json(PROJECT / LOCK_REL)
    require(original["status"] == "PREPARATION_BASE_EXPORT_ONLY_PATCH_NOT_APPLIED" and
            original["freezeReference"] == PARENT_FREEZE and original["commit"] == lock["mpv"]["commit"], "08基底receipt不符")
    result = {"exportReceipt": file_record(export)}
    if action != "prepare-mpv":
        source = ROOT / "logs/materialized-sources-v1.json"
        sources = read_json(source)
        require(sources["status"] == "MATERIALIZED_PATCHED_NOT_BUILT" and sources["freezeReference"] == PARENT_FREEZE and
                sources["patches"] == lock["patches"] and sources["originalSourceUnchanged"] is True and
                set(sources["sources"]) == set(lock["sourceDirectories"].values()) and
                sources["sources"]["mpv"]["commit"] == lock["mpv"]["commit"], "08七源receipt不符")
        result["sourcesReceipt"] = file_record(source)
    if action == "build":
        build = ROOT / "logs/build-receipt-v1.json"
        library = ROOT / "prefix/lib/libmpv.so.2.5.0"
        receipt = read_json(build)
        require(receipt["status"] == "BUILT_LINKED_BEHAVIOR_NOT_RUN" and receipt["freezeReference"] == PARENT_FREEZE and
                receipt["library"] == str(library) and receipt["sourcesReceipt"] == str(source) and
                receipt["librarySha256"] == digest(library) and receipt["originalSourceUnchanged"] is True,
                "08普通build receipt不符")
        result.update(buildReceipt=file_record(build), library=file_record(library))
    return result


def check_gone_result(result):
    proof = result["goneProof"]
    require(result["ownedTerminal"] == "GONE" and result["subreaper"] is True and not result["uncertainty"] and
            proof["liveOwned"] == [] and proof["helperReaped"] is True and
            set(proof["groupMembers"]) == {f"{pgid}:{sid}" for pgid, sid in result["groups"]} and
            not any(proof["groupMembers"].values()) and result["processes"] and
            any(row["pid"] == result["helperPid"] for row in result["reaped"]), "缺完整后代/组GONE后验")


def check_action_timing(result, action):
    start, end = result["monotonicStart"], result["monotonicEnd"]
    deadline = result["monotonicDeadline"]
    helper, gone = result["helperCompletedMonotonic"], result["firstGoneMonotonic"]
    require(all(type(value) in (int, float) and math.isfinite(value) for value in (start, end, deadline, helper, gone)) and
            result["deadlineSeconds"] == BUDGETS[action] and deadline == start + BUDGETS[action] and
            start <= helper <= gone < deadline and gone <= end <= deadline + 60,
            "监督器完成时间越过动作deadline或单调区间不符")


def check_outer_observations(record, action):
    rows = record.get("processObservations", [])
    require("firstCause" not in record and [row["phase"] for row in rows] == ["action", "artifact-recheck"],
            "外层超时/首因或同会话观察记录缺失")
    for row, seconds in zip(rows, (BUDGETS[action] + 60, 30)):
        require(row["timedOut"] is False and row["exitCode"] == 0 and not row["outputErrors"] and
                row["observationSeconds"] == seconds and
                row["observationDeadline"] == row["observationStart"] + seconds and
                row["observationStart"] <= row["terminalObservedMonotonic"] < row["observationDeadline"],
                "外层原会话超时或完成观察区间不符")


def validate_completed_build(binding_path, binding_sha):
    metadata_view_gate()
    require(binding_path == SCOPE / "build-binding-v1.json" and digest(binding_path) == binding_sha,
            "08固定build binding摘要或路径不符")
    binding = read_json(binding_path)
    inputs = input_identities()
    require(binding["status"] == "PASS_CORE08_BUILD_BOUND_NOT_BEHAVIOR" and
            binding["freezeReference"] == PARENT_FREEZE and binding["supplementReference"] == SUPPLEMENT and
            binding["ownedRoot"] == str(ROOT) and binding["windowsRoot"] == WINDOWS_ROOT and
            binding["inputIdentities"] == inputs and binding["lockTransition"] == lock_transition(), "08外部构建binding身份不符")
    require(binding["controller"] == file_record(PROJECT / CONTROLLER_REL, CONTROLLER_REL) and
            binding["supervisor"] == file_record(PROJECT / SUPERVISOR_REL, SUPERVISOR_REL), "08控制脚本实际身份不符")
    require([item["action"] for item in binding["actions"]] == list(ACTIONS), "08必须精确包含三个串行动作")
    previous_sha = None
    for action, item in zip(ACTIONS, binding["actions"]):
        relative = SCOPE_REL + "/actions/" + action + "-v1/step-binding-v1.json"
        path = PROJECT / relative
        require(item == {"action": action, **file_record(path, relative)}, "08动作binding摘要或路径不符")
        step = read_json(path)
        check_outer_observations(step, action)
        require(step["action"] == action and step["status"] == "PASS" and step["ownedTerminal"] == "GONE" and
                step["helperExit"] == 0 and step["outerExit"] == 0 and step["inputIdentities"] == inputs and
                step["controllerSha256"] == binding["controller"]["sha256"] and
                step["supervisorSha256"] == binding["supervisor"]["sha256"] and
                step["helperConsumedGo"] is (action != "prepare-mpv") and
                step["actionDeadlineSeconds"] == BUDGETS[action] and
                0 <= step["elapsedSeconds"] <= BUDGETS[action] + 60,
                "08动作未证明成功/GONE、deadline或Go消费事实不符")
        go_relative = SCOPE_REL + "/root-" + action + "-go-v1.json"
        go_path = PROJECT / go_relative
        require(step["go"] == file_record(go_path, go_relative), "08已消费Go原件摘要不符")
        go = read_json(go_path)
        require(go["status"] == "GO_CORE_S1_HEAVY" and go["freezeReference"] == PARENT_FREEZE and
                go["supplementReference"] == SUPPLEMENT and go["ownedRoot"] == str(ROOT) and
                go["windowsRoot"] == WINDOWS_ROOT and go["allowedActions"] == [action] and
                go["actionDeadlineSeconds"] == BUDGETS[action] and go["inputIdentities"] == inputs and
                go["sourceLockSha256"] == inputs[LOCK_REL]["sha256"] and
                go["controllerPath"] == CONTROLLER_REL and go["supervisorPath"] == SUPERVISOR_REL and
                go["controllerSha256"] == binding["controller"]["sha256"] and
                go["supervisorSha256"] == binding["supervisor"]["sha256"] and
                not any(key in go for key in ("testOnlyRebind", "testOnlyRebindMode", "buildSourceLock", "buildSourceLockSha256")),
                "07历史动作Go范围或身份不符")
        start = datetime.fromisoformat(step["startedUtc"].replace("Z", "+00:00"))
        expiry = datetime.fromisoformat(go["expiresUtc"].replace("Z", "+00:00"))
        require(start.tzinfo is not None and expiry.tzinfo is not None and
                (expiry - start).total_seconds() >= BUDGETS[action] + 60, "08动作Go启动窗证据不符")
        if previous_sha is not None:
            require(go["predecessorBindingSha256"] == previous_sha, "07串行动作前序摘要不符")
        previous_sha = item["sha256"]
        supervisor_relative = SCOPE_REL + "/actions/" + action + "-v1/supervisor-result.json"
        supervisor_path = PROJECT / supervisor_relative
        require(step["supervisorResult"] == file_record(supervisor_path, supervisor_relative), "07监督器原始结果摘要不符")
        result = read_json(supervisor_path)
        check_gone_result(result)
        check_post_resources(step, result)
        check_action_timing(result, action)
        require(result["status"] == "PASS" and result["ownedTerminal"] == "GONE" and result["subreaper"] is True and
                result["helperExit"] == 0 and not result["uncertainty"] and result["firstCause"] is None and
                result["inputIdentities"] == inputs and result["goSha256"] == step["go"]["sha256"] and
                result["controllerSha256"] == binding["controller"]["sha256"] and
                result["supervisorSha256"] == binding["supervisor"]["sha256"], "07监督器未提供完整GONE证据")
        expected_post = {"inputIdentities": inputs, "goSha256": step["go"]["sha256"],
                         "controllerSha256": binding["controller"]["sha256"],
                         "supervisorSha256": binding["supervisor"]["sha256"]}
        require(result["postcheck"] == step["postcheck"] == expected_post and
                "postcheckError" not in result and "postcheckError" not in step, "08动作后身份核对缺失或失败")
    artifacts = linux_artifacts("build")
    require(binding["artifacts"] == artifacts and step["artifacts"] == artifacts and result["artifacts"] == artifacts,
            "07实际来源/普通receipt/SO与build binding不符")
    return read_json(ROOT / "logs/build-receipt-v1.json"), ROOT / "prefix/lib/libmpv.so.2.5.0"


@contextmanager
def windows_mutex():
    kernel = ctypes.windll.kernel32
    kernel.CreateMutexW.restype = ctypes.c_void_p
    handle = kernel.CreateMutexW(None, False, "Local\\CodexRedroidCoreS1Fixed07Heavy")
    require(handle, "无法创建单heavy互斥体")
    acquired = False
    try:
        acquired = kernel.WaitForSingleObject(ctypes.c_void_p(handle), 0) == 0
        require(acquired, "另一个Root控制器持有heavy互斥体")
        yield
    finally:
        if acquired:
            kernel.ReleaseMutex(ctypes.c_void_p(handle))
        kernel.CloseHandle(ctypes.c_void_p(handle))


def execute(action, go_path):
    require(os.name == "nt", "Root执行入口只允许Windows")
    go, go_sha = validate_go(go_path, action)
    resources = windows_resources()
    check_windows_resources(resources)
    check_windows_heavy()
    with windows_mutex():
        # 获得互斥体后再次核验，防止检查至启动之间发生输入或资源漂移。
        validate_go(go_path, action, go_sha)
        resources = windows_resources()
        check_windows_resources(resources)
        check_windows_heavy()
        output = action_output(action)
        no_links(output)
        output.parent.mkdir(exist_ok=True)
        output.mkdir()
        argv = wsl_root_python("-B", "-u", str(WSL_PROJECT / SUPERVISOR_REL),
                "--action", action, "--go", str(WSL_SCOPE / go_path.name), "--go-sha256", go_sha)
        started_utc = datetime.now(timezone.utc).isoformat()
        start = time.monotonic()
        record = {"action": action, "status": "UNKNOWN_BLOCK_NEXT_HEAVY", "ownedTerminal": "UNKNOWN_BLOCK_NEXT_HEAVY",
                  "inputIdentities": input_identities(), "controllerSha256": go["controllerSha256"],
                  "supervisorSha256": go["supervisorSha256"], "go": file_record(go_path, SCOPE_REL + "/" + go_path.name),
                  "resources": resources, "argv": argv, "startedUtc": started_utc, "monotonicStart": start,
                  "actionDeadlineSeconds": BUDGETS[action], "helperConsumedGo": action != "prepare-mpv"}
        write_new(output / "command.json", record)
        try:
            with (output / "stdout.log").open("xb") as stdout, (output / "stderr.log").open("xb") as stderr:
                process = subprocess.Popen(argv, stdout=stdout, stderr=stderr)
                record["windowsWslPid"] = process.pid
                observation = observe_process(process, BUDGETS[action] + 60, output, "action", record,
                    {"stdout": output / "stdout.log", "stderr": output / "stderr.log",
                     "helper-stdout": output / "helper-stdout.log", "helper-stderr": output / "helper-stderr.log"},
                    terminal=lambda: supervisor_terminal(output / "supervisor-result.json"))
                record["outerExit"] = observation["exitCode"]
            supervisor_path = output / "supervisor-result.json"
            result = read_json(supervisor_path)
            if result["ownedTerminal"] == "GONE":
                check_gone_result(result)
            record.update(supervisorResult=file_record(supervisor_path, str(supervisor_path.relative_to(PROJECT)).replace("\\", "/")),
                          ownedTerminal=result["ownedTerminal"], supervisorStatus=result["status"], helperExit=result["helperExit"])
            require(result['ownedTerminal'] == 'GONE', '后代未GONE，不启动后验采样')
            if result['firstCause'] is not None:
                record.setdefault('firstCause', result['firstCause'])
            record['postResources'] = {'windows': windows_resources()}
            # 先独立取资源，再尝试读取产物；失败动作没有产物也必须保留资源后验。
            code = ("import sys,json\nsys.path.insert(0," + repr(str(WSL_SCOPE)) + ")\n"
                    "import root_execute_step as c\nvalue={'postResources':c.linux_resources()}\n"
                    "try:\n value['artifacts']=c.linux_artifacts(" + repr(action) + ")\n"
                    "except BaseException as error:\n value['artifactError']=repr(error)\n"
                    "print(json.dumps(value,sort_keys=True))")
            check_argv = wsl_root_python("-B", "-c", code)
            with (output / "artifact-stdout.log").open("xb") as stdout, (output / "artifact-stderr.log").open("xb") as stderr:
                checked_process = subprocess.Popen(check_argv, stdout=stdout, stderr=stderr)
                checked = observe_process(checked_process, 30, output, "artifact-recheck", record,
                    {"stdout": output / "artifact-stdout.log", "stderr": output / "artifact-stderr.log"})
            checked_stdout = (output / "artifact-stdout.log").read_bytes()
            checked_stderr = (output / "artifact-stderr.log").read_bytes()
            write_new(output / "artifact-recheck.json", {"argv": check_argv, "observation": checked,
                       "exitCode": checked["exitCode"], "stdout": checked_stdout.decode("utf-8", errors="replace"),
                       "stderr": checked_stderr.decode("utf-8", errors="replace")})
            require(not checked['timedOut'] and not checked['outputErrors'] and checked['exitCode'] == 0,
                    '独立WSL动作后资源采样失败或超时')
            sampled = json.loads(checked_stdout)
            record['postResources']['wsl'] = sampled['postResources']
            check_post_resources(record, result)
            require(not observation["timedOut"] and not observation["outputErrors"] and
                    "firstCause" not in record and record["outerExit"] == 0 and result["status"] == "PASS" and
                    result["helperExit"] == 0 and result["goSha256"] == go_sha and
                    result["inputIdentities"] == record["inputIdentities"] and
                    result["controllerSha256"] == go["controllerSha256"] and result["supervisorSha256"] == go["supervisorSha256"],
                    "监督器未证明动作成功/GONE或身份不符")
            check_action_timing(result, action)
            require(input_identities() == record["inputIdentities"] and digest(go_path) == go_sha and
                    digest(PROJECT / CONTROLLER_REL) == go["controllerSha256"] and
                    digest(PROJECT / SUPERVISOR_REL) == go["supervisorSha256"], "动作后Go/输入/控制脚本变化")
            require('artifactError' not in sampled and sampled['artifacts'] == result['artifacts'],
                    '独立产物后验不符或原会话已超时')
            check_outer_observations(record, action)
            record.update(status="PASS", artifacts=result["artifacts"], lockTransition=lock_transition())
        except BaseException as error:
            record.setdefault("firstCause", {"type": type(error).__name__, "message": str(error), "traceback": traceback.format_exc()})
            if record["ownedTerminal"] == "GONE":
                record["status"] = "FAILED"
        try:
            post = {"inputIdentities": input_identities(), "goSha256": digest(go_path),
                    "controllerSha256": digest(PROJECT / CONTROLLER_REL),
                    "supervisorSha256": digest(PROJECT / SUPERVISOR_REL)}
            record["postcheck"] = post
            require(post == {"inputIdentities": record["inputIdentities"], "goSha256": go_sha,
                            "controllerSha256": go["controllerSha256"], "supervisorSha256": go["supervisorSha256"]},
                    "Windows动作后输入/Go/控制脚本变化")
        except BaseException as error:
            record["postcheckError"] = str(error)
            record["firstCause"] = record.get("firstCause") or {"type": type(error).__name__, "message": str(error)}
            record["status"] = "FAILED" if record["ownedTerminal"] == "GONE" else "UNKNOWN_BLOCK_NEXT_HEAVY"
        record.update(monotonicEnd=time.monotonic(), elapsedSeconds=time.monotonic() - start,
                      finishedUtc=datetime.now(timezone.utc).isoformat())
        write_new(output / "step-binding-v1.json", record)
        if action == "build" and record["status"] == "PASS":
            bindings = [{"action": item, **file_record(action_output(item) / "step-binding-v1.json",
                        SCOPE_REL + "/actions/" + item + "-v1/step-binding-v1.json")} for item in ACTIONS]
            write_new(SCOPE / "build-binding-v1.json", {"status": "PASS_CORE08_BUILD_BOUND_NOT_BEHAVIOR",
                      "freezeReference": PARENT_FREEZE, "supplementReference": SUPPLEMENT,
                      "ownedRoot": str(ROOT), "windowsRoot": WINDOWS_ROOT,
                      "controller": file_record(PROJECT / CONTROLLER_REL, CONTROLLER_REL),
                      "supervisor": file_record(PROJECT / SUPERVISOR_REL, SUPERVISOR_REL),
                      "inputIdentities": record["inputIdentities"], "actions": bindings,
                      "artifacts": record["artifacts"], "lockTransition": record["lockTransition"],
                      "receiptQualification": "来源与build普通receipt无sourceLockSha256或父receipt字段；身份由本Root记录外部绑定"})
        print(json.dumps(record, ensure_ascii=False))
        return 0 if record["status"] == "PASS" else 1


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--action", choices=ACTIONS, required=True)
    parser.add_argument("--go", type=Path, required=True)
    args = parser.parse_args()
    return execute(args.action, args.go)


if __name__ == "__main__":
    try:
        sys.exit(main())
    except Exception:
        traceback.print_exc()
        sys.exit(1)
