#!/usr/bin/env python3
"""固定08动作的Linux后代监督器；不提供任意命令入口。"""

import argparse
import ctypes
import hashlib
import json
import os
from pathlib import Path
import signal
import subprocess
import sys
import time
import traceback


def require(ok, message):
    if not ok:
        raise RuntimeError(message)


def enable_subreaper():
    require(sys.platform == "linux", "监督器只支持Linux")
    libc = ctypes.CDLL(None, use_errno=True)
    require(libc.prctl(36, 1, 0, 0, 0) == 0, "PR_SET_CHILD_SUBREAPER失败")
    value = ctypes.c_int()
    require(libc.prctl(37, ctypes.byref(value), 0, 0, 0) == 0 and value.value == 1,
            "child-subreaper后验失败")


def helper_spawn_options():
    if os.name != "posix" or not hasattr(os, "geteuid") or os.geteuid() != 0:
        return {}
    import pwd
    account = pwd.getpwnam("huang")
    require((account.pw_uid, account.pw_gid, account.pw_dir) == (1000, 1000, "/home/huang"),
            "root监督器要求冻结的Ubuntu默认用户身份")
    environment = os.environ.copy()
    environment.update(HOME=account.pw_dir, USER=account.pw_name, LOGNAME=account.pw_name)
    return {"user": account.pw_uid, "group": account.pw_gid, "extra_groups": [], "env": environment}


def process_snapshot():
    records = {}
    for directory in Path("/proc").iterdir():
        if not directory.name.isdecimal():
            continue
        try:
            raw = (directory / "stat").read_text()
        except (FileNotFoundError, ProcessLookupError):
            continue
        fields = raw.rsplit(")", 1)[1].split()
        pid = int(directory.name)
        records[pid] = {"pid": pid, "ppid": int(fields[1]), "pgid": int(fields[2]),
                        "sid": int(fields[3]), "starttime": int(fields[19]), "state": fields[0]}
    return records


def identity(row):
    return row["pid"], row["starttime"]


class Descendants:
    def __init__(self):
        self.pid = os.getpid()
        snapshot = process_snapshot()
        self.supervisor = snapshot[self.pid]
        require(not any(row["ppid"] == self.pid for row in snapshot.values()),
                "监督器启动前已有子进程")
        self.known = {}
        self.groups = set()
        self.reaped = []
        self.uncertain = []
        self.helper_pid = None
        self.helper_exit = None
        self.helper_reaped_at = None

    def sample(self):
        snapshot = process_snapshot()
        require(identity(snapshot[self.pid]) == identity(self.supervisor), "监督器身份变化")
        owned = {pid: row for pid, row in snapshot.items() if identity(row) in self.known}
        # 本进程只spawn一次helper；基线无子进程，故后来直属子进程均为本次或subreaper收养者。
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
            key = identity(row)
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
            if not pid:
                return
            code = os.waitstatus_to_exitcode(status)
            self.reaped.append({"pid": pid, "exitCode": code})
            if pid == self.helper_pid:
                self.helper_exit = code
                self.helper_reaped_at = time.monotonic()

    def group_members(self, snapshot, group):
        return {pid: row for pid, row in snapshot.items()
                if (row["pgid"], row["sid"]) == group}

    def signal_owned(self, number):
        snapshot, owned = self.sample()
        for group in sorted(self.groups):
            members = self.group_members(snapshot, group)
            if not members:
                continue
            if self.pid in members or any(identity(row) not in self.known for row in members.values()):
                self.uncertain.append({"group": list(group), "reason": "组内存在未确证归属的进程"})
                continue
            # 紧邻发信号前重读，拒绝PID复用、会话迁移和未能核清的成员变化。
            fresh, current = self.sample()
            fresh_members = self.group_members(fresh, group)
            if ({identity(row) for row in fresh_members.values()} !=
                    {identity(row) for row in members.values()} or
                    any(pid not in current for pid in fresh_members)):
                self.uncertain.append({"group": list(group), "reason": "发信号前组身份变化"})
                continue
            try:
                os.killpg(group[0], number)
            except ProcessLookupError:
                pass
            except OSError as error:
                self.uncertain.append({"group": list(group), "reason": repr(error)})

    def gone(self):
        snapshot, owned = self.sample()
        self.reap()
        snapshot, owned = self.sample()
        remaining = [row for group in self.groups for row in self.group_members(snapshot, group).values()]
        return not owned and not remaining and self.helper_exit is not None


def supervise(argv, cwd, output, seconds):
    """只有测试直接传入轻量argv；生产main仅使用固定helper命令。"""
    enable_subreaper()  # 必须先于任何helper或本函数输出。
    tracker = Descendants()
    started = time.monotonic()
    deadline = started + seconds
    first = None
    helper = None
    first_gone = None

    def confirmed_gone():
        nonlocal first_gone
        value = tracker.gone()
        observed = time.monotonic()
        if value and not tracker.uncertain and first_gone is None:
            first_gone = observed
        return value

    try:
        with (output / "helper-stdout.log").open("xb") as stdout, (output / "helper-stderr.log").open("xb") as stderr:
            helper = subprocess.Popen(argv, cwd=cwd, stdout=stdout, stderr=stderr,
                                      start_new_session=True, **helper_spawn_options())
            tracker.helper_pid = helper.pid
            tracker.sample()
            while True:
                tracker.sample()
                tracker.reap()
                gone = confirmed_gone()
                # 完成确认必须严格早于deadline；不能先见零退出就绕过时限。
                if gone:
                    if first_gone is None or first_gone >= deadline:
                        first = {"type": "TIMEOUT", "deadlineSeconds": seconds,
                                 "firstGoneMonotonic": first_gone}
                    break
                if time.monotonic() >= deadline:
                    first = {"type": "TIMEOUT", "deadlineSeconds": seconds,
                             "firstGoneMonotonic": first_gone}
                    break
                if tracker.helper_exit is not None:
                    first = {"type": "DESCENDANTS_OUTLIVED_HELPER", "helperExit": tracker.helper_exit}
                    break
                time.sleep(.02)
            if first is None and tracker.helper_exit != 0:
                first = {"type": "HELPER_FAILED", "exitCode": tracker.helper_exit}
    except BaseException as error:
        first = {"type": type(error).__name__, "message": str(error), "traceback": traceback.format_exc()}
    finally:
        if helper is not None:
            try:
                if not confirmed_gone():
                    tracker.signal_owned(signal.SIGTERM)
                    until = time.monotonic() + 1
                    while time.monotonic() < until and not confirmed_gone():
                        time.sleep(.02)
                    if not confirmed_gone():
                        tracker.signal_owned(signal.SIGKILL)
                    until = time.monotonic() + 8
                    while time.monotonic() < until and not confirmed_gone():
                        time.sleep(.02)
            except BaseException as error:
                tracker.uncertain.append({"reason": repr(error), "traceback": traceback.format_exc()})
            helper.returncode = tracker.helper_exit
    try:
        gone = helper is not None and confirmed_gone() and not tracker.uncertain
        snapshot, live = tracker.sample()
        proof = {"liveOwned": list(live.values()),
                 "groupMembers": {f"{pgid}:{sid}": list(tracker.group_members(snapshot, (pgid, sid)).values())
                                  for pgid, sid in sorted(tracker.groups)},
                 "helperReaped": any(row["pid"] == tracker.helper_pid for row in tracker.reaped),
                 "sampledAtMonotonic": time.monotonic()}
        gone = gone and not proof["liveOwned"] and not any(proof["groupMembers"].values()) and proof["helperReaped"]
    except BaseException as error:
        tracker.uncertain.append({"reason": repr(error)})
        gone = False
        proof = None
    if first is None and (first_gone is None or first_gone >= deadline):
        first = {"type": "TIMEOUT", "deadlineSeconds": seconds, "firstGoneMonotonic": first_gone}
    status = "PASS" if gone and first is None and tracker.helper_exit == 0 and first_gone < deadline else (
        "TIMEOUT" if gone and first and first["type"] == "TIMEOUT" else "FAILED")
    if not gone:
        status = "UNKNOWN_BLOCK_NEXT_HEAVY"
    return {"status": status, "firstCause": first, "helperExit": tracker.helper_exit,
            "ownedTerminal": "GONE" if gone else "UNKNOWN_BLOCK_NEXT_HEAVY",
            "monotonicStart": started, "monotonicEnd": time.monotonic(), "monotonicDeadline": deadline,
            "helperCompletedMonotonic": tracker.helper_reaped_at, "firstGoneMonotonic": first_gone,
            "deadlineSeconds": seconds,
            "supervisor": tracker.supervisor, "helperPid": tracker.helper_pid,
            "processes": list(tracker.known.values()), "groups": [list(group) for group in sorted(tracker.groups)],
            "reaped": tracker.reaped, "uncertainty": tracker.uncertain, "subreaper": True, "goneProof": proof}


def capture_post_resources(contract, result):
    """只在本次helper整棵进程树确认GONE之后进行fresh资源后验。"""
    require(result['ownedTerminal'] == 'GONE', '后代未GONE，禁止把后验采样作为完成证据')
    try:
        result['postResources'] = contract.linux_resources()
        contract.check_linux_resources(result['postResources'])
        require(result['postResources']['observedMonotonic'] >= result['firstGoneMonotonic'],
                '监督器资源采样早于GONE')
    except BaseException as error:
        result['postResourcesError'] = str(error)
        raise

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--action", choices=("prepare-mpv", "materialize-deps", "build"), required=True)
    parser.add_argument("--go", type=Path, required=True)
    parser.add_argument("--go-sha256", required=True)
    args = parser.parse_args()
    enable_subreaper()
    # 在导入另一控制脚本前，独立核验Go及这两个精确脚本。
    for item in (args.go, *args.go.parents):
        require(not item.is_symlink(), "监督器拒绝Go链接路径")
    raw = args.go.read_bytes()
    require(hashlib.sha256(raw).hexdigest() == args.go_sha256, "监督器Go摘要不符")
    go = json.loads(raw.decode("utf-8-sig"))
    directory = Path(__file__).absolute().parent
    for name, field in (("root_owned_action.py", "supervisorSha256"),
                        ("root_execute_step.py", "controllerSha256")):
        path = directory / name
        for item in (path, *path.parents):
            require(not item.is_symlink(), "监督器拒绝控制脚本链接路径")
        require(hashlib.sha256(path.read_bytes()).hexdigest() == go[field], "监督器启动前控制脚本摘要不符")
    import root_execute_step as contract
    contract.validate_go(args.go, args.action, args.go_sha256)
    resources = contract.linux_resources()
    contract.check_linux_resources(resources)
    contract.check_linux_heavy()
    contract.check_predecessor(args.action)
    output = contract.action_output(args.action)
    require(output.is_dir(), "缺Windows控制器创建的精确输出目录")
    import fcntl
    with (directory / "owned-heavy.lock").open("a+b") as lease:
        fcntl.flock(lease.fileno(), fcntl.LOCK_EX | fcntl.LOCK_NB)
        before = contract.input_identities()
        argv = contract.helper_command(args.action, args.go)
        result = supervise(argv, contract.PROJECT, output, contract.BUDGETS[args.action])
        result.update({"action": args.action, "goSha256": args.go_sha256,
                       "resources": resources, "argv": argv, "inputIdentities": before,
                       "controllerSha256": go["controllerSha256"], "supervisorSha256": go["supervisorSha256"],
                       "helperConsumedGo": args.action != "prepare-mpv"})
        try:
            if result["ownedTerminal"] == "GONE":
                capture_post_resources(contract, result)
            post = {"inputIdentities": contract.input_identities(), "goSha256": contract.digest(args.go),
                    "controllerSha256": contract.digest(directory / "root_execute_step.py"),
                    "supervisorSha256": contract.digest(directory / "root_owned_action.py")}
            result["postcheck"] = post
            require(post["inputIdentities"] == before and post["goSha256"] == args.go_sha256 and
                    post["controllerSha256"] == go["controllerSha256"] and
                    post["supervisorSha256"] == go["supervisorSha256"], "动作后输入/Go/控制脚本变化")
            if result["status"] == "PASS":
                result["artifacts"] = contract.linux_artifacts(args.action)
        except BaseException as error:
            result["postcheckError"] = str(error)
            result["firstCause"] = result["firstCause"] or {"type": "POSTCHECK_FAILED", "message": str(error)}
            result["status"] = "FAILED" if result["ownedTerminal"] == "GONE" else "UNKNOWN_BLOCK_NEXT_HEAVY"
        contract.write_new(output / "supervisor-result.json", result)
        print(json.dumps(result, ensure_ascii=False))
        return 0 if result["status"] == "PASS" else 1


if __name__ == "__main__":
    try:
        sys.exit(main())
    except Exception:
        traceback.print_exc()
        sys.exit(1)
