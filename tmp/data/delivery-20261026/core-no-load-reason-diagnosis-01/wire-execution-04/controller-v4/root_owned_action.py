#!/usr/bin/env python3
"""EOF 固定动作的 Linux 后代监督器；取得 Root permit 后只启动一个 helper。"""

import time

ENTRY_MONOTONIC = time.monotonic()

import argparse
import ctypes
import fcntl
import hashlib
import json
import math
import os
from pathlib import Path
import signal
import shutil
import subprocess
import sys
import traceback


def require(ok, message):
    if not ok:
        raise RuntimeError(message)


def boot_id():
    value = Path("/proc/sys/kernel/random/boot_id").read_text(encoding="ascii").strip()
    require(len(value) == 36 and all(c in "0123456789abcdef-" for c in value), "Linux boot id 无效")
    return value


def proc_snapshot():
    result = {}
    for directory in Path("/proc").iterdir():
        if not directory.name.isdecimal():
            continue
        try:
            raw = (directory / "stat").read_text(encoding="ascii")
        except (FileNotFoundError, ProcessLookupError):
            continue
        fields = raw.rsplit(")", 1)[1].split()
        require(len(fields) >= 20, "Linux process stat 结构不完整")
        result[int(directory.name)] = {
            "pid": int(directory.name), "ppid": int(fields[1]), "pgid": int(fields[2]),
            "sid": int(fields[3]), "starttime": int(fields[19]), "state": fields[0],
        }
    return result


def process_identity(row):
    return row["pid"], row["starttime"]


def public_identity(row):
    return {key: row[key] for key in ("pid", "starttime", "pgid", "sid")}


def enable_subreaper():
    require(sys.platform == "linux", "监督器仅支持 Linux")
    libc = ctypes.CDLL(None, use_errno=True)
    require(libc.prctl(36, 1, 0, 0, 0) == 0, "PR_SET_CHILD_SUBREAPER 失败")
    value = ctypes.c_int()
    require(libc.prctl(37, ctypes.byref(value), 0, 0, 0) == 0 and value.value == 1,
            "subreaper 后验失败")
    require(hasattr(os, "pidfd_open") and hasattr(signal, "pidfd_send_signal"),
            "缺精确 PID 身份发信号能力，禁止启动 helper")


class Descendants:
    """只收养本次唯一 helper 的后代；发信号使用 pidfd 避免 PID 复用。"""

    def __init__(self):
        self.pid = os.getpid()
        snapshot = proc_snapshot()
        self.supervisor = snapshot[self.pid]
        require(not any(row["ppid"] == self.pid for row in snapshot.values()),
                "监督器已有未知子进程")
        self.known = {}
        self.groups = set()
        self.reaped = []
        self.uncertainty = []
        self.helper_pid = None
        self.helper_exit = None
        self.helper_reaped_monotonic = None

    def sample(self):
        snapshot = proc_snapshot()
        require(self.pid in snapshot and
                process_identity(snapshot[self.pid]) == process_identity(self.supervisor),
                "监督器本身身份变化")
        owned = {pid: row for pid, row in snapshot.items()
                 if process_identity(row) in self.known}
        for pid, row in snapshot.items():
            if row["ppid"] == self.pid:
                owned[pid] = row
        changed = True
        while changed:
            changed = False
            for pid, row in snapshot.items():
                if pid not in owned and row["ppid"] in owned:
                    owned[pid] = row
                    changed = True
        for row in owned.values():
            key = process_identity(row)
            if key not in self.known:
                self.known[key] = dict(row, adopted=row["ppid"] == self.pid and row["pid"] != self.helper_pid)
            elif row["ppid"] == self.pid and row["pid"] != self.helper_pid:
                self.known[key]["adopted"] = True
            self.groups.add((row["pgid"], row["sid"]))
        return snapshot, owned

    def reap(self):
        while True:
            try:
                pid, status = os.waitpid(-1, os.WNOHANG)
            except ChildProcessError:
                return
            if pid == 0:
                return
            matches = [key for key in self.known if key[0] == pid]
            if len(matches) != 1:
                self.uncertainty.append({"pid": pid, "reason": "waitpid 身份未唯一采集"})
            code = os.waitstatus_to_exitcode(status)
            self.reaped.append({"pid": pid, "identity": list(matches[0]) if len(matches) == 1 else None,
                                "exitCode": code})
            if pid == self.helper_pid:
                self.helper_exit = code
                self.helper_reaped_monotonic = time.monotonic()

    def group_members(self, snapshot):
        return {str(pgid) + ":" + str(sid): [row for row in snapshot.values()
                                             if (row["pgid"], row["sid"]) == (pgid, sid)]
                for pgid, sid in sorted(self.groups)
                if any((row["pgid"], row["sid"]) == (pgid, sid) for row in snapshot.values())}

    def signal_owned(self, number):
        snapshot, owned = self.sample()
        for row in owned.values():
            key = process_identity(row)
            if row["state"] == "Z":
                continue
            descriptor = None
            try:
                descriptor = os.pidfd_open(row["pid"], 0)
                fresh = proc_snapshot().get(row["pid"])
                require(fresh is not None and process_identity(fresh) == key and key in self.known,
                        "发信号前 PID 身份变化")
                signal.pidfd_send_signal(descriptor, number, None, 0)
            except ProcessLookupError:
                pass
            except BaseException as error:
                self.uncertainty.append({"identity": list(key), "reason": str(error)})
            finally:
                if descriptor is not None:
                    os.close(descriptor)

    def gone(self):
        self.sample()
        self.reap()
        snapshot, owned = self.sample()
        groups = self.group_members(snapshot)
        for members in groups.values():
            if any(process_identity(row) not in self.known for row in members):
                self.uncertainty.append({"reason": "已记录组含未确证归属进程", "members": members})
        direct = [row for row in snapshot.values() if row["ppid"] == self.pid]
        proof = {
            "liveOwned": list(owned.values()),
            "groupMembers": groups,
            "directChildren": direct,
            "helperReaped": self.helper_exit is not None and
                any(row["pid"] == self.helper_pid for row in self.reaped),
            "sampledMonotonic": time.monotonic(),
        }
        return (not owned and not groups and not direct and proof["helperReaped"] and
                not self.uncertainty), proof


def linux_resources_and_heavy(contract, spec):
    values = {}
    for line in Path("/proc/meminfo").read_text(encoding="ascii").splitlines():
        key, value = line.split(":", 1)
        values[key] = int(value.strip().split()[0]) * 1024
    require(values.get("MemAvailable", 0) >= 4 * contract.GIB, "WSL 可用内存不足 4GiB")
    root = Path(spec["ownedRoot"])
    contract.no_links(root)
    anchor = root
    while not anchor.exists():
        anchor = anchor.parent
    require(anchor.is_dir(), "owned 现有 anchor 不是目录")
    free = {"root": shutil.disk_usage("/").free, "owned": shutil.disk_usage(anchor).free}
    require(all(value >= 5 * contract.GIB for value in free.values()), "WSL root/owned 空间不足 5GiB")
    heavy = []
    for pid, row in proc_snapshot().items():
        if pid == os.getpid():
            continue
        try:
            name = Path(f"/proc/{pid}/comm").read_text(encoding="utf-8").strip()
            command = Path(f"/proc/{pid}/cmdline").read_bytes().replace(b"\0", b" ").decode("utf-8", "replace")
        except (FileNotFoundError, ProcessLookupError):
            continue
        if contract.process_is_heavy(name, command):
            heavy.append({"pid": pid, "starttime": row["starttime"], "name": name})
    require(not heavy, "WSL 发现既有重任务：" + contract.typed_json(heavy))
    return {"memAvailableBytes": values["MemAvailable"], "freeDiskBytes": free,
            "existingOwnedAnchor": str(anchor), "heavyGate": {"status": "NO_EXISTING_HEAVY", "matched": heavy}}


def wait_permit(contract, output, go, go_sha, prepared_sha, ready, deadline):
    permit_path = output / "start-permit-v1.json"
    stop_path = output / "stop-request-v1.json"
    while not permit_path.exists():
        require(time.monotonic() < deadline, "等待 Root start-permit 超时")
        require(not stop_path.exists(), "Root 在 helper 启动前请求停止")
        time.sleep(0.02)
    permit = contract.read_json(permit_path)
    contract.exact_keys(permit, {
        "status", "actionId", "ownedRoot", "goSha256", "preparedEventSha256",
        "acquiredEventSha256", "outerProcess", "supervisorReadySha256",
        "controllerSha256", "supervisorSha256",
    }, "Root start-permit 字段不符")
    require(permit["status"] == "START_ONE_HELPER" and permit["actionId"] == go["actionId"] and
            permit["ownedRoot"] == go["ownedRoot"] and permit["goSha256"] == go_sha and
            permit["preparedEventSha256"] == prepared_sha and
            permit["controllerSha256"] == go["controllerSha256"] and
            permit["supervisorSha256"] == go["supervisorSha256"] and
            permit["supervisorReadySha256"] == contract.sha256(output / "supervisor-ready-v1.json"),
            "Root start-permit 身份不符")
    rows = contract.ledger_rows()
    require(len(rows) >= 2 and rows[-2][1] == prepared_sha and
            rows[-1][1] == permit["acquiredEventSha256"] and
            rows[-1][0]["event"] == "ACQUIRED" and
            rows[-1][0]["actionId"] == go["actionId"] and rows[-1][0]["goSha256"] == go_sha and
            rows[-1][0]["outerProcess"] == permit["outerProcess"] and
            rows[-1][0]["supervisorReady"]["sha256"] == permit["supervisorReadySha256"],
            "start-permit 未绑定持久 ACQUIRED 事件")
    require(boot_id() == ready["linuxBootId"] and time.monotonic() < deadline,
            "许可核验期间 boot/deadline 变化")
    return permit


def sanitized_environment(output):
    environment = os.environ.copy()
    for key in (
            "PYTHONPATH", "PYTHONHOME", "VIRTUAL_ENV", "CONDA_PREFIX", "LD_PRELOAD",
            "CPATH", "C_INCLUDE_PATH", "CPLUS_INCLUDE_PATH", "LIBRARY_PATH", "CFLAGS",
            "CXXFLAGS", "CPPFLAGS", "LDFLAGS", "PKG_CONFIG_SYSROOT_DIR",
            "NASPLAYER_SEEK_TEST_DEMUX_FD", "NASPLAYER_SEEK_TEST_VO_FD", "NASPLAYER_SEEK_TEST_CORE_FD"):
        environment.pop(key, None)
    temporary = output / "supervisor-tmp"
    temporary.mkdir()
    environment.update({"PATH": "/usr/bin:/bin", "LC_ALL": "C", "PYTHONNOUSERSITE": "1",
                        "PYTHONDONTWRITEBYTECODE": "1", "TMPDIR": str(temporary),
                        "TMP": str(temporary), "TEMP": str(temporary)})
    return environment


def supervise(contract, output, go, go_sha, spec, deadline, tracker, ready):
    first = None
    helper = None
    first_gone = None
    gone_proof = None
    resources = None
    artifacts = None
    argv = None

    def latch(kind, message):
        nonlocal first
        if first is None:
            first = {"type": kind, "message": message, "monotonic": time.monotonic()}
        return first

    def check_gone():
        nonlocal first_gone, gone_proof
        gone, proof = tracker.gone()
        gone_proof = proof
        if gone and first_gone is None:
            first_gone = time.monotonic()
        return gone

    try:
        require(time.monotonic() < deadline, "启动 helper 前总期限已耗尽")
        resources = linux_resources_and_heavy(contract, spec)
        environment = sanitized_environment(output)
        argv = contract.helper_command(go, spec, contract.SCOPE / spec["goName"], deadline)
        contract.write_new_json(output / "helper-command-v1.json", {
            "argv": argv, "cwd": str(contract.PROJECT), "monotonicDeadline": deadline,
            "environment": {key: environment[key] for key in
                            ("PATH", "LC_ALL", "PYTHONNOUSERSITE", "TMPDIR", "TMP", "TEMP")}})
        require(time.monotonic() < deadline, "helper 记录写入后已超总期限")
        with (output / "helper-stdout.log").open("xb") as stdout, \
                (output / "helper-stderr.log").open("xb") as stderr:
            helper = subprocess.Popen(argv, cwd=contract.PROJECT, env=environment,
                                      stdout=stdout, stderr=stderr, start_new_session=True)
            tracker.helper_pid = helper.pid
            tracker.sample()
            while True:
                tracker.sample()
                tracker.reap()
                gone = check_gone()
                now = time.monotonic()
                if gone:
                    if now >= deadline:
                        latch("TIMEOUT", "全部 GONE 的首次证明未早于 deadline")
                    elif tracker.helper_exit != 0:
                        latch("HELPER_FAILED", "helper exit=" + str(tracker.helper_exit))
                    break
                stop_path = output / "stop-request-v1.json"
                if stop_path.exists():
                    stop = contract.read_json(stop_path)
                    require(stop.get("status") == "STOP_OWNED_HELPER" and
                            stop.get("actionId") == go["actionId"] and stop.get("goSha256") == go_sha,
                            "stop-request 身份不符")
                    latch("ROOT_STOP_REQUESTED", "Root 已锁存首错并请求清退本次 helper")
                    break
                if now >= deadline:
                    latch("TIMEOUT", "Linux action 总 deadline 到期")
                    break
                if tracker.helper_exit is not None:
                    latch("DESCENDANTS_OUTLIVED_HELPER", "helper 已退出但后代未 GONE")
                    break
                time.sleep(0.02)
        if first is None:
            require(boot_id() == ready["linuxBootId"], "action 期间 Linux boot 变化")
            _, identities = contract.input_identities(spec)
            require(identities == go["inputIdentities"] and
                    contract.sha256(contract.SCOPE / spec["goName"]) == go_sha and
                    contract.sha256(contract.project_file(contract.CONTROLLER_REL)) == go["controllerSha256"] and
                    contract.sha256(contract.project_file(contract.SUPERVISOR_REL)) == go["supervisorSha256"],
                    "action 后源码/GO/controller 身份变化")
            require(time.monotonic() < deadline, "后验输入核验越过 deadline")
            artifacts = contract.artifact_records(go, spec, prepare_inflight=ready if spec["action"] == "prepare-mpv" else None)
            require(time.monotonic() < deadline, "receipt/产物后验越过 deadline")
    except BaseException as error:
        latch(type(error).__name__, str(error))
    finally:
        if helper is not None:
            try:
                if not check_gone():
                    if spec["action"] == "behavior":
                        term_seconds, kill_seconds = 0.5, 1.5
                    else:
                        term_seconds, kill_seconds = 1.0, 8.0
                    tracker.signal_owned(signal.SIGTERM)
                    until = time.monotonic() + term_seconds
                    while time.monotonic() < until and not check_gone():
                        time.sleep(0.02)
                    if not check_gone():
                        tracker.signal_owned(signal.SIGKILL)
                    until = time.monotonic() + kill_seconds
                    while time.monotonic() < until and not check_gone():
                        time.sleep(0.02)
            except BaseException as error:
                tracker.uncertainty.append({"reason": str(error), "traceback": traceback.format_exc()})
            helper.returncode = tracker.helper_exit
    try:
        gone = helper is not None and check_gone()
    except BaseException as error:
        tracker.uncertainty.append({"reason": str(error)})
        gone = False
    completed = time.monotonic()
    if first is None and (not gone or completed >= deadline):
        latch("TIMEOUT" if gone else "OWNED_TERMINAL_UNKNOWN",
              "最终完成未同时满足 GONE 与总期限")
    status = "PASS" if gone and first is None and tracker.helper_exit == 0 else "FAILED"
    if not gone or tracker.uncertainty:
        status = "UNKNOWN_BLOCK_NEXT_HEAVY"
    return {
        "status": status, "planSha256": contract.PLAN_SHA256, "actionId": go["actionId"],
        "action": spec["action"], "ownedRoot": go["ownedRoot"], "goSha256": go_sha,
        "ownedTerminal": "GONE" if gone and not tracker.uncertainty else "UNKNOWN_BLOCK_NEXT_HEAVY",
        "firstCause": first, "helperExit": tracker.helper_exit,
        "linuxBootId": boot_id(), "readyLinuxBootId": ready["linuxBootId"],
        "supervisor": ready["supervisor"], "subreaper": True,
        "monotonicStart": ENTRY_MONOTONIC, "monotonicDeadline": deadline,
        "completedMonotonic": completed, "firstGoneMonotonic": first_gone,
        "helperCompletedMonotonic": tracker.helper_reaped_monotonic,
        "deadlineSeconds": spec["seconds"], "helperPid": tracker.helper_pid,
        "processes": list(tracker.known.values()), "groups": [list(group) for group in sorted(tracker.groups)],
        "reaped": tracker.reaped, "uncertainty": tracker.uncertainty,
        "goneProof": gone_proof, "resources": resources, "argv": argv, "artifacts": artifacts,
        "controllerSha256": go["controllerSha256"], "supervisorSha256": go["supervisorSha256"],
        "successRequiresOuterExitZero": True,
    }


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--action-id", required=True)
    parser.add_argument("--go", type=Path, required=True)
    parser.add_argument("--go-sha256", required=True)
    parser.add_argument("--prepared-event-sha256", required=True)
    args = parser.parse_args()
    require(sys.platform == "linux" and os.name == "posix", "监督器只在 Linux 运行")
    raw = args.go.read_bytes()
    require(hashlib.sha256(raw).hexdigest() == args.go_sha256, "导入 controller 前 GO 摘要不符")
    shallow_go = json.loads(raw.decode("utf-8-sig"))
    directory = Path(__file__).absolute().parent
    for name, field in (("root_execute_step.py", "controllerSha256"),
                        ("root_owned_action.py", "supervisorSha256")):
        path = directory / name
        require(not path.is_symlink() and path.is_file() and
                hashlib.sha256(path.read_bytes()).hexdigest() == shallow_go[field],
                "导入 controller 前固定脚本摘要不符")
    import root_execute_step as contract
    require(Path(__file__).absolute() == contract.LINUX_PROJECT / contract.SUPERVISOR_REL and
            contract.PROJECT == contract.LINUX_PROJECT, "拒绝其它项目副本的 supervisor")
    require(args.action_id in contract.ACTIONS, "拒绝未冻结 actionId")
    spec = contract.ACTIONS[args.action_id]
    deadline = ENTRY_MONOTONIC + spec["seconds"]
    enable_subreaper()
    tracker = Descendants()
    go, go_sha, _ = contract.validate_go(args.go, args.action_id, args.go_sha256)
    require(time.monotonic() < deadline, "监督器前验已超总 deadline")
    resources = linux_resources_and_heavy(contract, spec)
    rows = contract.ledger_rows()
    require(rows and rows[-1][1] == args.prepared_event_sha256 and
            rows[-1][0]["event"] == "PREPARED" and rows[-1][0]["actionId"] == args.action_id and
            rows[-1][0]["goSha256"] == go_sha, "缺本次持久 PREPARED")
    output = contract.action_output(args.action_id)
    contract.no_links(output)
    require(output.is_dir(), "缺 Windows Root CreateNew action 输出")
    ready = {
        "status": "WAIT_ROOT_START", "actionId": args.action_id, "ownedRoot": go["ownedRoot"],
        "goSha256": go_sha, "planSha256": contract.PLAN_SHA256,
        "controllerSha256": go["controllerSha256"], "supervisorSha256": go["supervisorSha256"],
        "linuxBootId": boot_id(), "supervisor": public_identity(tracker.supervisor),
        "monotonicStart": ENTRY_MONOTONIC, "monotonicDeadline": deadline,
        "deadlineSeconds": spec["seconds"],
    }
    lock_path = contract.SCOPE / "actions/owned-heavy.lock"
    contract.no_links(lock_path)
    with lock_path.open("a+b") as lease:
        fcntl.flock(lease.fileno(), fcntl.LOCK_EX | fcntl.LOCK_NB)
        contract.write_new_json(output / "linux-preflight-v1.json", resources)
        contract.write_new_json(output / "supervisor-ready-v1.json", ready)
        wait_permit(contract, output, go, go_sha, args.prepared_event_sha256, ready, deadline)
        result = supervise(contract, output, go, go_sha, spec, deadline, tracker, ready)
        contract.write_new_json(output / "supervisor-result-v1.json", result)
        if time.monotonic() >= deadline and result["status"] == "PASS":
            contract.write_new_json(output / "supervisor-write-overrun-v1.json", {
                "status": "TIMEOUT", "actionId": args.action_id, "goSha256": go_sha,
                "monotonicDeadline": deadline, "observedMonotonic": time.monotonic()})
            return 1
        return 0 if result["status"] == "PASS" else 1


if __name__ == "__main__":
    try:
        sys.exit(main())
    except BaseException as error:
        print(str(error), file=sys.stderr)
        sys.exit(1)
