#!/usr/bin/env python3
"""Core S1 固定输入准备与串行构建；重任务须持 Root 的同范围交接记录。"""

import argparse
import copy
from datetime import datetime, timezone
import hashlib
import importlib.util
import json
import math
import os
from pathlib import Path, PurePosixPath
import posixpath
import re
import shutil
import signal
import stat
import subprocess
import sys
import tarfile
import time


ASSET_DIR = Path(__file__).resolve().parent
PROJECT = ASSET_DIR.parents[1]
LOCK_PATH = ASSET_DIR / "source-lock-v1.json"
V9_SCOPE = "tmp/data/delivery-20261026/core-no-load-reason-diagnosis-01/wire-execution-04"
V9_PREPARE_IDS = {
    "diagnostic": "diagnostic-prepare-20261027-02",
    "repair": "repair-prepare-20261027-01",
}
V9_ACTIONS = {
    action_id: (number, action, seconds)
    for phase, number in (("diagnostic", "09"), ("repair", "10"))
    for action_id, action, seconds in (
        (V9_PREPARE_IDS[phase], "prepare-mpv", 120),
        (phase + "-materialize-20261027-01", "materialize-deps", 900),
        (phase + "-build-20261027-01", "build", 1800),
    )
}
V9_CONTEXT = None


def deadline_check():
    if V9_CONTEXT is not None and time.monotonic() >= V9_CONTEXT["deadline"]:
        V9_CONTEXT.setdefault("firstCause", "ACTION_DEADLINE")
        raise RuntimeError(V9_CONTEXT["firstCause"])


def require(condition, message):
    deadline_check()
    if not condition:
        if V9_CONTEXT is not None:
            V9_CONTEXT.setdefault("firstCause", message)
        raise RuntimeError(message)


def sha256(path):
    deadline_check()
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        while chunk := stream.read(1024 * 1024):
            digest.update(chunk)
            deadline_check()
    return digest.hexdigest()


def read_json(path):
    deadline_check()
    value = json.loads(path.read_text(encoding="utf-8-sig"))
    deadline_check()
    return value


def project_path(relative):
    path = PROJECT / relative.replace("\\", "/")
    require(path.resolve().is_relative_to(PROJECT), "输入路径越出项目")
    return path


def apply_operations(document, operations):
    # 严格执行已冻结的 RFC6902 子集，不用递归合并猜测方案。
    for operation in operations:
        parts = operation["path"].split("/")[1:]
        require(parts, "不支持替换方案根")
        parts = [p.replace("~1", "/").replace("~0", "~") for p in parts]
        parent = document
        for part in parts[:-1]:
            parent = parent[int(part)] if isinstance(parent, list) else parent[part]
        key = parts[-1]
        kind = operation["op"]
        value = copy.deepcopy(operation["value"])
        if isinstance(parent, list):
            if kind == "add":
                index = len(parent) if key == "-" else int(key)
                require(0 <= index <= len(parent), "数组追加位置无效")
                parent.insert(index, value)
            else:
                index = int(key)
                require(0 <= index < len(parent), "数组替换位置无效")
                if kind == "test":
                    require(parent[index] == value, "方案 test 不匹配")
                else:
                    require(kind == "replace", "不支持的方案操作")
                    parent[index] = value
        else:
            require(kind in ("add", "replace", "test"), "不支持的方案操作")
            if kind != "add":
                require(key in parent, "方案替换路径不存在")
            if kind == "test":
                require(parent[key] == value, "方案 test 不匹配")
            else:
                parent[key] = value
    return document


def check_inputs(lock):
    require(lock["stage"] == "PRODUCTION_DRAFT_NOT_BUILT_NOT_TESTED", "阶段已变化，须重审入口")
    for record in lock["immutableInputs"] + lock["authorityRecords"] + lock["patches"] + lock["productionInputs"]:
        path = project_path(record["path"])
        require(path.stat().st_size == record["bytes"] and
                sha256(path) == record["sha256"], f"冻结输入变化：{path}")
    inputs = {Path(r["path"].replace("\\", "/")).name: project_path(r["path"])
              for r in lock["immutableInputs"]}
    plan = read_json(inputs["plan-v1.json"])
    apply_operations(plan, read_json(inputs["plan-v2.json"])["operations"])
    combined = {"plan": plan, "proofAddendum": read_json(inputs["c4-proof-addendum-v1.json"])}
    apply_operations(combined, read_json(inputs["plan-v3.json"])["operations"])
    contract = read_json(inputs["core-s1-contract-addendum-v1.json"])
    # 合同单列保存其明确覆盖，不生成或保存 effective 全文。
    require(set(contract["composition"]["limitedOverrides"]) == set(lock["contractOverridePaths"]),
            "合同覆盖边界变化")
    require(combined["plan"]["candidateExactWriteAllowlist"]["insideOwnedMpvSnapshotOnly"] ==
            lock["snapshotPatchAllowlist"], "12 路径边界变化")
    return combined, contract


def protected_source_state(lock):
    # Windows 工作树身份独立于 Git archive；不拿后者覆盖 C4 的前者。
    state = []
    for record in lock["windowsWorktreeBinding"]:
        path = project_path(record["path"])
        require(not path.is_symlink() and path.is_file(), f"原件类型变化：{path}")
        actual = {"path": record["path"], "bytes": path.stat().st_size, "sha256": sha256(path)}
        require(actual["bytes"] == record["bytes"] and actual["sha256"] == record["sha256"],
                f"原件偏离 C4：{path}")
        state.append(actual)
    return state


def relative_name(name):
    path = PurePosixPath(name)
    require(not path.is_absolute() and name and "\\" not in name and
            all(p not in ("", ".", "..", ".git") for p in path.parts),
            f"归档路径不安全：{name}")
    require(not re.match(r"^[A-Za-z]:", name), "归档盘符路径不安全")
    return path


def extract_new_archive(archive, destination):
    destination.mkdir()  # 只接受全新的 source；不覆盖失败输出。
    links, directories, seen = [], [], set()
    with tarfile.open(archive, "r:") as source:
        for member in source:
            relative = relative_name(member.name.rstrip("/"))
            require(str(relative) not in seen, "归档含重复路径")
            seen.add(str(relative))
            target = destination.joinpath(*relative.parts)
            require(target.resolve().is_relative_to(destination), "归档目标逃出 owned source")
            target.parent.mkdir(parents=True, exist_ok=True)
            require(not (member.mode & 0o7000), "不接受特殊权限位")
            if member.isdir():
                target.mkdir(exist_ok=True)
                directories.append((target, member.mode))
            elif member.isfile():
                data = source.extractfile(member)
                require(data is not None, "归档文件缺失")
                with data, target.open("xb") as output:
                    while chunk := data.read(1024 * 1024):
                        output.write(chunk)
                os.chmod(target, member.mode)
            elif member.issym():
                normalized = posixpath.normpath(posixpath.join(str(relative.parent), member.linkname))
                relative_name(normalized)
                require(not PurePosixPath(member.linkname).is_absolute(), "归档链接目标为绝对路径")
                links.append((target, member.linkname))
            else:
                raise RuntimeError(f"不接受的归档类型：{member.name}")
    # 全部普通文件完成后才创建链接，避免经链接写到源树之外。
    for target, link in links:
        require(not target.exists() and not target.is_symlink(), "链接目标已存在")
        target.symlink_to(link)
    for target, mode in reversed(directories):
        os.chmod(target, mode)


def extract_whitelist_archive(archive, destination, whitelist):
    # libplacebo 父归档把 gitlink 子模块物化为空占位目录；白名单子树落在其下。
    require(not destination.exists() or (destination.is_dir() and not any(destination.iterdir())),
            "白名单目标已存在且非空")
    destination.mkdir(parents=True, exist_ok=True)
    expected = set(whitelist)
    seen = set()
    with tarfile.open(archive, "r:") as source:
        for member in source:
            if member.isdir():
                continue
            require(member.isfile(), f"白名单归档含非普通文件：{member.name}")
            relative = relative_name(member.name.rstrip("/"))
            key = str(relative)
            require(key in expected and key not in seen, f"白名单归档越界或重复：{key}")
            seen.add(key)
            require(not (member.mode & 0o7000), "不接受特殊权限位")
            target = destination.joinpath(*relative.parts)
            require(target.resolve().is_relative_to(destination), "白名单归档目标逃逸")
            target.parent.mkdir(parents=True, exist_ok=True)
            data = source.extractfile(member)
            require(data is not None, "归档文件缺失")
            with data, target.open("xb") as output:
                while chunk := data.read(1024 * 1024):
                    output.write(chunk)
            os.chmod(target, member.mode)
    require(seen == expected, "白名单闭包与归档不符")


def export_manifest(source):
    records = []
    for path in sorted(source.rglob("*")):
        relative = path.relative_to(source).as_posix()
        mode = path.lstat().st_mode & 0o7777
        if path.is_symlink():
            records.append({"path": relative, "type": "symlink", "mode": mode,
                            "target": os.readlink(path)})
        elif path.is_file():
            records.append({"path": relative, "type": "file", "mode": mode,
                            "bytes": path.stat().st_size, "sha256": sha256(path)})
        else:
            require(path.is_dir(), f"未知导出对象：{path}")
    return records


def write_new_json(path, value):
    # 首错与命令退出原件允许在清退时落盘；成功凭据仍受原动作期限约束。
    failure_record = path.name in ("first-error.json", "preparation-failed-v1.json")
    result_record = path.name.endswith("-result.json")
    if failure_record and V9_CONTEXT is not None:
        V9_CONTEXT.setdefault("firstCause", value["error"])
        value = {**value, "firstCause": V9_CONTEXT["firstCause"],
                 "actionDeadlineMonotonic": V9_CONTEXT["deadline"],
                 "observedMonotonic": time.monotonic()}
    if not failure_record and not result_record:
        deadline_check()
    with path.open("x", encoding="utf-8", newline="\n") as output:
        json.dump(value, output, ensure_ascii=False, indent=2)
        output.write("\n")
    if not failure_record and not result_record:
        deadline_check()


def run_step(argv, cwd, environment, logs, name, timeout):
    # 每条命令只有一次执行，超时只终止本工具创建的进程组。
    if V9_CONTEXT is not None:
        cap = 600 if V9_CONTEXT["action"] == "build" else 120
        timeout = min(timeout, cap, V9_CONTEXT["deadline"] - time.monotonic() - 2)
        require(timeout > 0, "命令启动前原动作预算已耗尽")
    write_new_json(logs / (name + "-command.json"), {
        "argv": [str(a) for a in argv], "cwd": str(cwd), "timeoutSeconds": timeout,
        "startedUtc": datetime.now(timezone.utc).isoformat()})
    stdout_path = logs / (name + "-stdout.log")
    stderr_path = logs / (name + "-stderr.log")
    started = time.monotonic()
    timed_out = False
    code = None
    error = None
    try:
        with stdout_path.open("xb") as output, stderr_path.open("xb") as errors:
            process = subprocess.Popen([str(a) for a in argv], cwd=cwd, env=environment,
                                       stdout=output, stderr=errors,
                                       start_new_session=os.name == "posix")
            try:
                code = process.wait(timeout=timeout)
            except subprocess.TimeoutExpired:
                timed_out = True
                try:
                    if os.name == "posix":
                        os.killpg(process.pid, signal.SIGKILL)
                    else:
                        process.kill()
                except ProcessLookupError:
                    pass
                code = process.wait()
    except OSError as failure:
        error = str(failure)
    write_new_json(logs / (name + "-result.json"), {
        "exitCode": code, "timedOut": timed_out, "error": error,
        "elapsedSeconds": round(time.monotonic() - started, 3),
        "stdout": str(stdout_path), "stderr": str(stderr_path)})
    if V9_CONTEXT is not None and timed_out:
        V9_CONTEXT.setdefault("firstCause", "COMMAND_TIMEOUT:" + name)
    require(code == 0 and not timed_out and error is None,
            f"首错停止：{name}，exit={code}，timeout={timed_out}，日志={logs}")
    return stdout_path.read_bytes()


def git_archive_argv(repository, archive, commit):
    return ["git", "-c", "core.autocrlf=false", "-c", "core.eol=lf",
            "-c", "tar.umask=0022", "-C", str(repository), "archive",
            "--format=tar", "--output=" + str(archive), commit]


def owned_root(lock):
    if os.name == "nt":
        root = Path(lock["ownedRoots"]["windows"])
        anchor = project_path(lock["ownedExistingAnchorRelative"])
        require(anchor.resolve() == Path(lock["ownedExistingAnchorAbsolute"]),
                "Windows owned 基目录真实路径变化")
    else:
        require(sys.platform == "linux", "只支持已绑定 Windows/WSL")
        root = Path(lock["ownedRoots"]["wsl"])
        anchor = Path(lock["wslExistingAnchor"])
        require(anchor.resolve() == anchor, "WSL owned 基目录真实路径变化")
    require(anchor.is_dir() and not anchor.is_symlink(), "owned 基目录不满足绑定")
    require(root.is_absolute() and root.resolve().is_relative_to(anchor.resolve()),
            "owned 输出越出绑定基目录")
    parent = anchor
    for part in root.relative_to(anchor).parts:
        parent = parent / part
        require(not parent.is_symlink(), "owned 路径含链接")
        if parent.exists():
            require(parent.is_dir(), "owned 路径不是目录")
    return root, anchor


def start_v9_action(arguments):
    global V9_CONTEXT
    require(V9_CONTEXT is None and arguments.action_id in V9_ACTIONS,
            "V9动作身份缺失或重复初始化")
    number, action, seconds = V9_ACTIONS[arguments.action_id]
    deadline = arguments.action_deadline_monotonic
    require(sys.platform == "linux" and os.name == "posix" and
            arguments.action == action and deadline is not None and
            math.isfinite(deadline) and 0 < deadline - time.monotonic() <= seconds,
            "V9动作或原始有限单调期限不符")
    # 先接入监督者的原期限，再读取锁、GO、源码和审核；绝不重置计时。
    V9_CONTEXT = {"deadline": deadline, "action": action}
    require(arguments.heavy_go is not None, "V9缺单动作Root GO")
    go_path = Path(arguments.heavy_go).absolute()
    negative_zero_no_links(go_path)
    go = read_json(go_path)
    controller_path = PROJECT / (V9_SCOPE + "/controller-v4/root_execute_step.py")
    negative_zero_no_links(controller_path)
    require(go["controllerPath"] == controller_path.relative_to(PROJECT).as_posix() and
            sha256(controller_path) == go["controllerSha256"], "V9 controller身份不符")
    spec = importlib.util.spec_from_file_location("v9_materializer_contract", controller_path)
    controller = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(controller)
    require(controller.PROJECT == PROJECT, "V9 controller项目路径不符")
    checked_go, go_sha, lock = controller.validate_go(go_path, arguments.action_id)
    action_spec = controller.ACTIONS[arguments.action_id]
    expected_windows = "E:/Qin/ai/redroid_player/tmp/data/seek-completion-build/core-s1-20261023-" + number + "/host"
    expected_wsl = "/mnt/e-meta/Qin/ai/redroid_player/tmp/data/seek-completion-build/core-s1-20261023-" + number + "/host"
    require(checked_go == go and sha256(go_path) == go_sha and
            action_spec["action"] == action and action_spec["seconds"] == seconds and
            lock["ownedRoots"] == {"windows": expected_windows, "wsl": expected_wsl} and
            go["ownedRoot"] == expected_wsl and go["windowsRoot"] == expected_windows and
            "testOnlyRebind" not in lock, "V9固定-09/-10根、锁或动作变化")
    ready = read_json(controller.action_output(arguments.action_id) / "supervisor-ready-v1.json")
    controller.ready_identity(ready, go, go_sha)
    require(ready["monotonicDeadline"] == deadline and
            ready["linuxBootId"] == Path("/proc/sys/kernel/random/boot_id").read_text().strip() and
            ready["supervisor"]["pid"] == os.getppid(), "V9期限、boot或监督父进程不符")
    require(os.path.realpath(sys.executable) == os.path.realpath("/usr/bin/python3"),
            "必须使用已绑定系统Python")
    root, anchor = owned_root(lock)
    # 保留原资源门；prepare尚无root时检查其既有anchor所在卷。
    require(shutil.disk_usage(root if root.exists() else anchor).free >= 4 * 1024 ** 3,
            "owned卷剩余空间小于4GiB")
    V9_CONTEXT.update({"controller": controller, "go": go, "goPath": go_path,
                       "goSha256": go_sha, "lock": lock, "spec": action_spec,
                       "ready": ready, "actionId": arguments.action_id,
                       "helperSha256": sha256(Path(__file__))})
    require(sha256(LOCK_PATH) == go["sourceLockSha256"], "V9根仓锁身份变化")
    if action != "prepare-mpv":
        copy_path = root / "logs/source-lock-v1.json"
        negative_zero_no_links(copy_path)
        require(sha256(copy_path) == go["sourceLockSha256"] and read_json(copy_path) == lock,
                "V9 owned锁副本不符")
        # 复用冻结controller对前序真实receipt、RELEASED/GONE和来源闭包的严格校验。
        previous = "prepare-mpv" if action == "materialize-deps" else "materialize-deps"
        controller.artifact_records(go, dict(action_spec, action=previous))
        lock = read_json(copy_path)
    deadline_check()
    return lock


def v9_receipt_fields(root):
    if V9_CONTEXT is None:
        return {}
    context = V9_CONTEXT
    require(sha256(LOCK_PATH) == sha256(root / "logs/source-lock-v1.json") ==
            context["go"]["sourceLockSha256"] and
            sha256(Path(__file__)) == context["helperSha256"] and
            sha256(context["goPath"]) == context["goSha256"], "V9动作期间锁、GO或helper变化")
    patch_set = json.dumps(context["lock"]["patches"], ensure_ascii=False,
                           sort_keys=True, separators=(",", ":")).encode("utf-8")
    written = time.monotonic()
    require(written < context["deadline"], "成功receipt写入已超期限")
    return {"actionId": context["actionId"], "ownedRoot": str(root),
            "sourceLockPath": "logs/source-lock-v1.json",
            "sourceLockSha256": context["go"]["sourceLockSha256"],
            "patchSetSha256": hashlib.sha256(patch_set).hexdigest(),
            "materializerSha256": context["helperSha256"],
            "linuxBootId": context["ready"]["linuxBootId"],
            "actionDeadlineMonotonic": context["deadline"],
            "receiptWrittenMonotonic": written, "completedBeforeDeadline": True}


def prepare_mpv(lock):
    root, anchor = owned_root(lock)
    require(not root.exists() and not root.is_symlink(), "owned 输出已存在，禁止覆盖或续写")
    before = protected_source_state(lock)
    repository = project_path(lock["mpv"]["repository"])
    commit = lock["mpv"]["commit"]
    environment = os.environ.copy()
    environment["GIT_OPTIONAL_LOCKS"] = "0"
    environment["GIT_NO_REPLACE_OBJECTS"] = "1"
    parent = anchor
    for part in root.relative_to(anchor).parts[:-1]:
        parent = parent / part
        require(not parent.is_symlink(), "owned 父路径含链接")
        if parent.exists():
            require(parent.is_dir(), "owned 父路径不是目录")
        else:
            parent.mkdir()
    root.mkdir()
    for name in ("src", "build", "prefix", "fixtures", "logs", "tmp"):
        (root / name).mkdir()
    if V9_CONTEXT is not None:
        source_bytes = LOCK_PATH.read_bytes()
        with (root / "logs/source-lock-v1.json").open("xb") as output:
            output.write(source_bytes)
        require(sha256(root / "logs/source-lock-v1.json") == V9_CONTEXT["go"]["sourceLockSha256"],
                "prepare CreateNew锁副本字节不符")
    environment["TMP"] = environment["TEMP"] = str(root / "tmp")
    archive = root / "logs" / "mpv-fixed-commit.tar"
    require(not archive.exists(), "归档已存在")
    try:
        result = run_step(["git", "-C", repository, "rev-parse", "--verify", commit + "^{commit}"],
                          root, environment, root / "logs", "mpv-rev-parse", 30)
        require(result.decode("ascii").strip() == commit, "固定提交解析不匹配")
        run_step(git_archive_argv(repository, archive, commit), root, environment,
                 root / "logs", "mpv-archive", 120)
        extract_new_archive(archive, root / "src" / "mpv")
        exported = export_manifest(root / "src" / "mpv")
        by_path = {r["path"]: r for r in exported}
        for expected in lock["gitBlobSource12"]:
            actual = by_path[expected["path"]]
            require(all(actual[k] == expected[k] for k in ("path", "type", "bytes", "sha256")),
                    "固定提交导出12路径字节身份不匹配")
        tar_records = []
        with tarfile.open(archive, "r:") as source:
            for expected in lock["gitBlobSource12"]:
                member = source.getmember(expected["path"])
                require(member.mode == expected["mode"],
                        "固定提交归档12路径模式身份不匹配")
                tar_records.append({"path": expected["path"], "type": "file", "bytes": member.size,
                                    "mode": member.mode, "sha256": by_path[expected["path"]]["sha256"]})
        after = protected_source_state(lock)
        require(before == after, "只读原件在导出期间变化")
        write_new_json(root / "logs" / "mpv-export-receipt-v1.json", {
            "status": "PREPARATION_BASE_EXPORT_ONLY_PATCH_NOT_APPLIED",
            "freezeReference": lock["freezeReference"], "commit": commit,
            "archiveSha256": sha256(archive), "archiveBytes": archive.stat().st_size,
            "gitArchiveSource12": tar_records,
            "materializedFilesystemSource12": [by_path[p] for p in lock["snapshotPatchAllowlist"]],
            "gitBlobSource12": lock["gitBlobSource12"], "exportPolicy": lock["mpv"]["exportPolicy"],
            "windowsWorktreeBefore": before, "windowsWorktreeAfter": after,
            "entries": exported, "modeQualification": "Windows mode 由 tar 保真记录，实际 POSIX mode 待 WSL 导出核验",
            "patchOrderPending": [r["path"] for r in lock["patches"]],
            "dependencies": "NOT_MATERIALIZED", "build": "NOT_RUN", "behavior": "NOT_RUN",
            **({"prepareGoPath": V9_CONTEXT["goPath"].relative_to(PROJECT).as_posix(),
                "prepareGoSha256": V9_CONTEXT["goSha256"], "originalSourceUnchanged": True,
                **v9_receipt_fields(root)} if V9_CONTEXT is not None else {})})
    except BaseException:
        # 失败的新输出原样保留，不能删掉首错证据或拿旧目录重试覆盖。
        failure = str(sys.exc_info()[1])
        try:
            after = protected_source_state(lock)
        except (RuntimeError, OSError) as check_error:
            after = {"sourceVerificationError": str(check_error)}
        write_new_json(root / "logs" / "preparation-failed-v1.json", {
            "status": "FAILED_OUTPUT_RETAINED", "sourceUnchanged": before == after,
            "error": failure, "sourceAfter": after})
        raise
    print(json.dumps({"status": "PREPARATION_BASE_EXPORT_ONLY", "ownedRoot": str(root),
                      "receipt": str(root / "logs" / "mpv-export-receipt-v1.json")}, ensure_ascii=False))


def heavy_context(lock, action, go_path):
    require(sys.platform == "linux" and os.name == "posix", "重任务仅准入绑定 WSL")
    root, _ = owned_root(lock)
    require(root.is_dir(), "须先在 WSL prepare-mpv")
    require(go_path is not None, "缺 Root 的同范围重任务交接记录")
    go_file = Path(go_path).resolve()
    require(go_file.is_relative_to(PROJECT) or go_file.is_relative_to(root), "重任务记录不在项目或 owned 范围")
    go = read_json(go_file)
    require(go["status"] == "GO_CORE_S1_HEAVY" and
            go["freezeReference"] == lock["freezeReference"] and
            go["ownedRoot"] == str(root) and action in go["allowedActions"], "重任务交接范围不匹配")
    if V9_CONTEXT is not None:
        require(go == V9_CONTEXT["go"] and action == V9_CONTEXT["action"] and
                sha256(go_file) == V9_CONTEXT["goSha256"] and go["allowedActions"] == [action],
                "V9重任务不是本轮单动作GO")
    expires = datetime.fromisoformat(go["expiresUtc"].replace("Z", "+00:00"))
    require(expires.tzinfo is not None and expires > datetime.now(timezone.utc), "重任务交接已过期")
    require(shutil.disk_usage(root).free >= 4 * 1024 ** 3, "owned 卷剩余空间小于4GiB")
    require(os.path.realpath(sys.executable) == os.path.realpath("/usr/bin/python3"),
            "必须使用已绑定系统 Python")
    receipt = read_json(root / "logs" / "mpv-export-receipt-v1.json")
    require(receipt["status"] == "PREPARATION_BASE_EXPORT_ONLY_PATCH_NOT_APPLIED" and
            receipt["commit"] == lock["mpv"]["commit"] and
            receipt["freezeReference"] == lock["freezeReference"], "缺真实基底准备成功凭据")
    logs = root / "logs" / (action + "-v1")
    logs.mkdir()  # 不续写旧尝试，不用重试抹掉首错。
    environment = os.environ.copy()
    for key in ("PYTHONPATH", "PYTHONHOME", "VIRTUAL_ENV", "CONDA_PREFIX", "CPATH",
                "C_INCLUDE_PATH", "CPLUS_INCLUDE_PATH", "LIBRARY_PATH", "CFLAGS", "CXXFLAGS",
                "CPPFLAGS", "LDFLAGS", "LD_PRELOAD", "PKG_CONFIG_SYSROOT_DIR"):
        environment.pop(key, None)
    prefix = root / "prefix"
    environment.update({
        "PATH": "/usr/bin:/bin", "CC": "/usr/bin/cc", "CXX": "/usr/bin/c++",
        "AR": "/usr/bin/ar", "RANLIB": "/usr/bin/ranlib", "PKG_CONFIG": "/usr/bin/pkg-config",
        "TMPDIR": str(root / "tmp"), "TMP": str(root / "tmp"), "TEMP": str(root / "tmp"),
        "XDG_CACHE_HOME": str(root / "tmp" / "cache"), "PYTHONNOUSERSITE": "1",
        "PYTHONDONTWRITEBYTECODE": "1", "GIT_OPTIONAL_LOCKS": "0", "GIT_NO_REPLACE_OBJECTS": "1",
        "GIT_CEILING_DIRECTORIES": str(root / "src"), "GIT_CONFIG_NOSYSTEM": "1",
        "GIT_CONFIG_GLOBAL": "/dev/null", "PKG_CONFIG_PATH": str(prefix / "lib" / "pkgconfig"),
        "PKG_CONFIG_LIBDIR": str(prefix / "lib" / "pkgconfig") +
            ":/usr/lib/x86_64-linux-gnu/pkgconfig:/usr/lib/pkgconfig:/usr/share/pkgconfig",
        "LD_LIBRARY_PATH": str(prefix / "lib"),
        "MESON_PACKAGE_CACHE_DIR": str(root / "tmp" / "meson-package-cache")})
    write_new_json(logs / "context.json", {
        "freezeReference": lock["freezeReference"], "heavyGo": str(go_file), "action": action,
        "ownedRoot": str(root), "environment": {k: environment[k] for k in (
            "PATH", "CC", "CXX", "TMPDIR", "PKG_CONFIG_PATH", "PKG_CONFIG_LIBDIR",
            "LD_LIBRARY_PATH", "GIT_CEILING_DIRECTORIES", "MESON_PACKAGE_CACHE_DIR")},
        "leaseCheck": "仅动作启动时核有效期；不按到期时间终止外部或用户进程"})
    return root, logs, environment


def check_toolchain(root, logs, environment):
    probes = [
        (["/usr/bin/meson", "--version"], "meson", "1.10.1"),
        (["/usr/bin/python3", "--version"], "python", "Python 3.14.4"),
        (["/usr/bin/cc", "-dumpfullversion"], "cc", "15.2.0"),
        (["/usr/bin/c++", "-dumpfullversion"], "cxx", "15.2.0"),
        (["/usr/bin/ninja", "--version"], "ninja", "1.13.2")]
    for argv, name, expected in probes:
        result = run_step(argv, root, environment, logs, "tool-" + name, 30)
        require(result.decode().strip() == expected, f"工具版本变化：{name}")
    code = ("import importlib.metadata as m,json; print(json.dumps({n:m.version(n) "
            "for n in ['Jinja2','MarkupSafe','Mako']},sort_keys=True))")
    result = run_step(["/usr/bin/python3", "-c", code], root, environment, logs, "tool-python-modules", 30)
    require(json.loads(result) == {"Jinja2": "3.1.6", "MarkupSafe": "3.0.3", "Mako": "1.3.10.dev0"},
            "系统 Python 模块版本变化")


def snapshot_state(source, specification):
    require(source.is_dir() and not source.is_symlink(), "非 Git 源根类型变化")
    expected = {r["path"]: r for r in specification["entries"]}
    require(len(expected) == len(specification["entries"]), "非 Git 清单有重复路径")
    found = set()
    for directory, dirs, files in os.walk(source, topdown=True, followlinks=False):
        here = Path(directory)
        if here == source:
            excluded = specification["excludedExactTopLevelDirectory"]
            require(excluded == "_build_x86_64", "非 Git 排除范围变化")
            dirs[:] = [n for n in dirs if n != excluded]
        for name in list(dirs) + files:
            path = here / name
            info = path.lstat()
            relative = path.relative_to(source).as_posix()
            if stat.S_ISDIR(info.st_mode):
                continue
            require(relative in expected, f"非 Git 源出现清单外对象：{relative}")
            record = expected[relative]
            relative_name(relative)
            require(info.st_mode & 0o7777 == record["mode"], f"非 Git 源模式变化：{relative}")
            if record["type"] == "file":
                require(stat.S_ISREG(info.st_mode) and info.st_size == record["bytes"] and
                        sha256(path) == record["sha256"], f"非 Git 源字节变化：{relative}")
            else:
                require(record["type"] == "symlink" and stat.S_ISLNK(info.st_mode) and
                        os.readlink(path) == record["target"], f"非 Git 源链接变化：{relative}")
                target = posixpath.normpath(posixpath.join(str(PurePosixPath(relative).parent), record["target"]))
                relative_name(target)
                require(not PurePosixPath(record["target"]).is_absolute(), "非 Git 源链接目标越界")
                require(path.resolve().is_relative_to(source.resolve()), "非 Git 源链接链逃出源根")
                if name in dirs:
                    dirs.remove(name)
            found.add(relative)
    require(found == set(expected), "非 Git 源清单项目缺失")
    return specification["entries"]


def copy_snapshot(specification, destination):
    source = Path(specification["sourceRoot"])
    snapshot_state(source, specification)
    destination.mkdir()
    links = []
    for record in specification["entries"]:
        relative = relative_name(record["path"])
        target = destination.joinpath(*relative.parts)
        target.parent.mkdir(parents=True, exist_ok=True)
        if record["type"] == "symlink":
            links.append((target, record["target"]))
        else:
            with (source / record["path"]).open("rb") as incoming, target.open("xb") as outgoing:
                shutil.copyfileobj(incoming, outgoing)
            os.chmod(target, record["mode"])
            require(target.stat().st_size == record["bytes"] and sha256(target) == record["sha256"],
                    f"非 Git owned 副本字节不符：{record['path']}")
    for target, link in links:
        target.symlink_to(link)
    snapshot_state(destination, specification)
    snapshot_state(source, specification)  # 原件复制前后仍等于冻结清单。


def materialize_dependencies(lock, go_path):
    root, logs, environment = heavy_context(lock, "materialize-deps", go_path)
    before = protected_source_state(lock)
    try:
        check_toolchain(root, logs, environment)
        source_records = {}
        for item in lock["dependencies"]["fixedGit"]:
            whitelist = item.get("whitelist")
            if whitelist:
                # 白名单子树条目（如 libplacebo 的 3rdparty 闭包）不建独立 src 目录，
                # 不查 sourceDirectories；宿主目录名由 exportInto 解析。
                name = item["name"]
            else:
                name = lock["sourceDirectories"][item["name"]]
            repository = Path(item["path"])
            require(repository.is_dir(), f"固定 Git 源缺失：{repository}")
            commit = item["commit"]
            result = run_step(["/usr/bin/git", "-C", repository, "rev-parse", "--verify", commit + "^{commit}"],
                              root, environment, logs, name + "-rev-parse", 30)
            require(result.decode("ascii").strip() == commit, f"固定 Git 提交不符：{name}")
            archive = logs / (name + ".tar")
            whitelist = item.get("whitelist")
            if whitelist:
                # 白名单子树导出：只按固定 commit 的文件级路径出 tar，不接触脏工作树；
                # 并入宿主源（如 libplacebo 的 3rdparty 子模块闭包）后重算宿主清单。
                host = lock["sourceDirectories"][item["exportInto"]]
                require(host in source_records, f"白名单宿主尚未物化：{host}")
                run_step(git_archive_argv(repository, archive, commit) + list(whitelist),
                         root, environment, logs, name + "-archive-whitelist", 120)
                destination = root / "src" / host / "3rdparty" / item["name"]
                extract_whitelist_archive(archive, destination, whitelist)
                entries = export_manifest(destination)
                require([record["path"] for record in entries] == sorted(whitelist),
                        f"白名单导出闭包不符：{name}")
                prior = source_records[host]
                prior.setdefault("nestedInputs", []).append({
                    "name": item["name"], "provenance": "FIXED_GIT_COMMIT_ARCHIVE_WHITELIST",
                    "commit": commit, "archiveSha256": sha256(archive), "entries": entries})
                prior["entries"] = export_manifest(root / "src" / host)
                continue
            run_step(git_archive_argv(repository, archive, commit), root, environment, logs,
                     name + "-archive", 120)
            destination = root / "src" / name
            extract_new_archive(archive, destination)
            source_records[name] = {"provenance": "FIXED_GIT_COMMIT_ARCHIVE_NOT_WORKTREE_COPY",
                                    "commit": commit, "archiveSha256": sha256(archive),
                                    "entries": export_manifest(destination)}
        manifest = read_json(project_path(lock["dependencies"]["nonGitManifest"]["path"]))
        for item in manifest["sources"]:
            name = item["name"]
            require(name in ("fribidi", "harfbuzz"), "非 Git 源超出已冻两项")
            destination = root / "src" / name
            copy_snapshot(item, destination)
            source_records[name] = {"provenance": item["provenance"], "sourceRoot": item["sourceRoot"],
                                    "entries": export_manifest(destination)}
        mpv = root / "src" / "mpv"
        require(export_manifest(mpv) == read_json(root / "logs" / "mpv-export-receipt-v1.json")["entries"],
                "mpv 基底在应用 patch 前变化")
        # patch 的 dry-run 与应用只在新 owned mpv 内；不调用原仓 checkout/apply。
        for index, item in enumerate(lock["patches"]):
            patch = project_path(item["path"])
            common = ["/usr/bin/patch", "--batch", "--forward", "--fuzz=0",
                      "--no-backup-if-mismatch", "-p1", "--input=" + str(patch)]
            run_step(common + ["--dry-run"], mpv, environment, logs, f"patch-{index}-check", 30)
            run_step(common, mpv, environment, logs, f"patch-{index}-apply", 30)
        source_records["mpv"] = {"commit": lock["mpv"]["commit"], "patches": lock["patches"],
                                  "entries": export_manifest(mpv)}
        require(before == protected_source_state(lock), "原 mpv 工作树在物化期间变化")
        write_new_json(root / "logs" / "materialized-sources-v1.json", {
            "status": "MATERIALIZED_PATCHED_NOT_BUILT", "freezeReference": lock["freezeReference"],
            "patches": lock["patches"], "sources": source_records, "originalSourceUnchanged": True,
            **({"prepareGoSha256": read_json(root / "logs/mpv-export-receipt-v1.json")["prepareGoSha256"],
                "materializeGoSha256": V9_CONTEXT["goSha256"],
                "prepareReceipt": "logs/mpv-export-receipt-v1.json",
                "prepareReceiptSha256": sha256(root / "logs/mpv-export-receipt-v1.json"),
                "prepareBindingSha256": sha256(V9_CONTEXT["controller"].action_output(
                    V9_PREPARE_IDS[V9_CONTEXT["spec"]["phase"]]) / "step-binding-v1.json"),
                **v9_receipt_fields(root)} if V9_CONTEXT is not None else {})})
    except BaseException as error:
        write_new_json(logs / "first-error.json", {"status": "FAILED_OUTPUT_RETAINED", "error": str(error)})
        raise


def build_commands(lock, root):
    prefix = root / "prefix"
    commands = []
    for name in lock["buildOrder"][:-1]:
        directory = lock["sourceDirectories"][name]
        source = root / "src" / directory
        build = root / "build" / directory
        if name == "FFmpeg":
            configure = [str(source / "configure"), "--prefix=" + str(prefix),
                         "--libdir=" + str(prefix / "lib")] + lock["configureOptions"][name]
            configure.append("--extra-ldflags=-Wl,-rpath," + str(prefix / "lib"))
            steps = [("configure", configure, build, 600),
                     ("compile", ["/usr/bin/make", "-j2"], build, 7200),
                     ("install", ["/usr/bin/make", "install"], build, 600)]
        else:
            common = ["/usr/bin/meson", "setup", str(build), str(source),
                      "--prefix=" + str(prefix), "--libdir=lib", "--wrap-mode=nofallback",
                      "--buildtype=debugoptimized", "-Ddefault_library=shared", "-Dauto_features=disabled",
                      "-Dc_link_args=" + json.dumps(["-Wl,-rpath," + str(prefix / "lib")]),
                      "-Dcpp_link_args=" + json.dumps(["-Wl,-rpath," + str(prefix / "lib")])]
            steps = [("configure", common + lock["configureOptions"][name], root, 600),
                     ("compile", ["/usr/bin/ninja", "-C", str(build), "-j2"], root, 7200),
                     ("install", ["/usr/bin/meson", "install", "-C", str(build), "--no-rebuild"], root, 600)]
        for operation, argv, cwd, timeout in steps:
            commands.append({"name": directory + "-" + operation, "argv": argv,
                             "cwd": str(cwd), "timeoutSeconds": timeout})
    return commands


def build_owned(lock, go_path):
    root, logs, environment = heavy_context(lock, "build", go_path)
    before = protected_source_state(lock)
    try:
        check_toolchain(root, logs, environment)
        receipt = read_json(root / "logs" / "materialized-sources-v1.json")
        require(receipt["status"] == "MATERIALIZED_PATCHED_NOT_BUILT" and
                receipt["freezeReference"] == lock["freezeReference"] and receipt["patches"] == lock["patches"],
                "物化凭据与本次 patch 范围不符")
        for name, item in receipt["sources"].items():
            require(export_manifest(root / "src" / name) == item["entries"], f"owned 源在构建前变化：{name}")
        commands = build_commands(lock, root)
        write_new_json(logs / "command-chain.json", commands)
        for command in commands:
            if command["name"].endswith("-configure"):
                directory = command["name"].removesuffix("-configure")
                (root / "build" / directory).mkdir()
            run_step(command["argv"], Path(command["cwd"]), environment, logs,
                     command["name"], command["timeoutSeconds"])
        # 真实 pkg-config 版本、ELF 链接及解析结果仅留执行证据，不冒行为通过。
        packages = ["libavcodec", "libavfilter", "libavformat", "libavutil", "libswresample",
                    "libswscale", "libplacebo", "freetype2", "fribidi", "harfbuzz", "libass", "mpv"]
        for package in packages:
            directory = run_step(["/usr/bin/pkg-config", "--variable=libdir", package], root,
                                 environment, logs, "pc-dir-" + package, 30).decode().strip()
            require(Path(directory).resolve() == (root / "prefix" / "lib").resolve(),
                    f"pkg-config 指向私有 prefix 外：{package}")
            run_step(["/usr/bin/pkg-config", "--modversion", package], root, environment, logs,
                     "pc-version-" + package, 30)
        library = root / "prefix" / "lib" / "libmpv.so"
        require(library.is_file() and library.resolve().is_relative_to(root / "prefix"), "缺私有真实 libmpv")
        with library.open("rb") as stream:
            elf_header = stream.read(64)
        require(elf_header[:6] == b"\x7fELF\x02\x01" and
                int.from_bytes(elf_header[18:20], "little") == 62, "libmpv 不是 Linux x86_64 ELF64")
        elf_info = run_step(["/usr/bin/readelf", "-h", "-d", str(library)], root,
                            environment, logs, "libmpv-elf", 30).decode()
        require(re.search(r"\((?:RUNPATH|RPATH)\).*" + re.escape(str(root / "prefix" / "lib")), elf_info),
                "真实 libmpv 未带私有 prefix RPATH/RUNPATH")
        ldd = run_step(["/usr/bin/ldd", str(library)], root, environment, logs, "libmpv-ldd", 30).decode()
        require("not found" not in ldd, "真实 libmpv 动态依赖未解析")
        owned_libraries = ("libavcodec", "libavfilter", "libavformat", "libavutil", "libswresample",
                           "libswscale", "libplacebo", "libfreetype", "libfribidi", "libharfbuzz", "libass")
        for line in ldd.splitlines():
            if any(line.strip().startswith(name + ".so") for name in owned_libraries):
                require("=>" in line and Path(line.split("=>", 1)[1].strip().split()[0]).resolve().is_relative_to(
                    root / "prefix" / "lib"), "真实 libmpv 加载了私有 prefix 外的六依赖")
        for name, item in receipt["sources"].items():
            require(export_manifest(root / "src" / name) == item["entries"], f"构建修改了 owned 输入源：{name}")
        require(before == protected_source_state(lock), "原 mpv 工作树在构建期间变化")
        if V9_CONTEXT is not None:
            write_new_json(root / "logs/build-log-manifest-v1.json", {
                "entries": [{"path": p.relative_to(root).as_posix(), "bytes": p.stat().st_size,
                             "sha256": sha256(p)} for p in sorted(logs.rglob("*")) if p.is_file()]})
        write_new_json(root / "logs" / "build-receipt-v1.json", {
            "status": "BUILT_LINKED_BEHAVIOR_NOT_RUN", "freezeReference": lock["freezeReference"],
            "library": str(library.resolve()), "librarySha256": sha256(library),
            "sourcesReceipt": str(root / "logs" / "materialized-sources-v1.json"),
            "logs": str(logs), "harness": "NOT_RUN", "businessRED": "NOT_RUN",
            "AndroidIntegration": "NOT_RUN", "originalSourceUnchanged": True,
            **({"patches": lock["patches"], "buildGoSha256": V9_CONTEXT["goSha256"],
                "sourcesReceipt": "logs/materialized-sources-v1.json",
                "sourcesReceiptSha256": sha256(root / "logs/materialized-sources-v1.json"),
                "buildLogManifest": "logs/build-log-manifest-v1.json",
                "buildLogManifestSha256": sha256(root / "logs/build-log-manifest-v1.json"),
                "prepareReceiptSha256": sha256(root / "logs/mpv-export-receipt-v1.json"),
                **v9_receipt_fields(root)} if V9_CONTEXT is not None else {})})
    except BaseException as error:
        write_new_json(logs / "first-error.json", {"status": "FAILED_OUTPUT_RETAINED", "error": str(error)})
        raise


NEGATIVE_ZERO_ROOT = Path("/home/huang/build/redroid_player-delivery-20261018-01/seek-completion-core-s1-20261023-06/host")
NEGATIVE_ZERO_BASE = "tmp/data/delivery-20261025/core-s1-resume/"
NEGATIVE_ZERO_PARENT_LOCK = NEGATIVE_ZERO_BASE + "production-before-negative-zero-fix-01/source-lock-v1.json"
NEGATIVE_ZERO_PARENT_LOCK_SHA256 = "152839b4541cc844a0dfd696fae8f539964dbaad8ae65861196f0c39dc7f3690"
NEGATIVE_ZERO_PARENT_BUILD_SHA256 = "0fe5a4190b7fc075208d4cff735d55b6f126a52fee69ae8c1f11d4cd578b9164"
NEGATIVE_ZERO_PARENT_SOURCES_SHA256 = "54da22346c0bc44f48567a667779e7d8109544a7431b0b6043409a8a22c18e49"
NEGATIVE_ZERO_PARENT_LIBRARY_SHA256 = "4f2c3fcafaa752244836b811b81143fe67e8b6e1b46b64b81981aff002044546"
NEGATIVE_ZERO_OLD_COMMAND_SHA256 = "884754a76b69ef06ff066292e7e423bdf0418a957eb4c084088bae3f7096b18e"
NEGATIVE_ZERO_NEW_COMMAND_SHA256 = "79e5993fa575b8a407072332ca3a2ce8118581e5c6e5de71fe02eb88bea38b63"
NEGATIVE_ZERO_DELTA_SHA256 = "971f9c8b90835b15c091417016eec0fed6481a55a850f2acfe0a3b1aeeaed28d"
NEGATIVE_ZERO_SUPPLEMENT = "C4-CORE06-FIXED-NEGATIVE-ZERO-REPAIR-20261025-V1"
NO_LOAD_COUPLING_BASE = "tmp/data/delivery-20261026/core-no-load-reason-diagnosis-01/"


def negative_zero_no_links(path):
    require(path.is_absolute() and all(not item.is_symlink() for item in (path, *path.parents)),
            f"补修路径有链接或不是绝对路径：{path}")


def _fixed_repair_profile(action):
    # 仅三个已冻结动作；不从交接或锁生成任务、根或输出路径。
    if action == "repair-negative-zero":
        return {
            "action": action, "key": "negativeZeroRepair", "stem": "negative-zero",
            "supplement": NEGATIVE_ZERO_SUPPLEMENT, "parentLock": NEGATIVE_ZERO_PARENT_LOCK,
            "parentLockSha256": NEGATIVE_ZERO_PARENT_LOCK_SHA256,
            "parentBuild": "logs/build-receipt-v1.json", "parentBuildSha256": NEGATIVE_ZERO_PARENT_BUILD_SHA256,
            "parentSources": "logs/materialized-sources-v1.json", "parentSourcesSha256": NEGATIVE_ZERO_PARENT_SOURCES_SHA256,
            "parentLibrarySha256": NEGATIVE_ZERO_PARENT_LIBRARY_SHA256,
            "oldCommandSha256": NEGATIVE_ZERO_OLD_COMMAND_SHA256,
            "newCommandSha256": NEGATIVE_ZERO_NEW_COMMAND_SHA256,
            "delta": NEGATIVE_ZERO_BASE + "negative-zero-command-delta-v1.patch",
            "deltaSha256": NEGATIVE_ZERO_DELTA_SHA256,
        }
    if action == "repair-no-load-coupling":
        return {
            "action": action, "key": "noLoadCouplingRepair", "stem": "no-load-coupling",
            "supplement": "C5-CORE-S1-NO-LOAD-COUPLING-SCOPE-20261026-V1",
            "parentLock": "tmp/data/delivery-20261026/core-no-load-diagnosis-01/test-before-no-load-fixture-fix-01/source-lock-v1.json",
            "parentLockSha256": "d36a869f0e21bd36c9029a4b117cd2a1619edf5094ea9e45cebed930a542ee9d",
            "parentBuild": "logs/build-receipt-audio-handshake-v1.json",
            "parentBuildSha256": "94d114f35b7e7e0212e73212d26d68307e09a1369e3ca347923a7de6878c2176",
            "parentSources": "logs/materialized-sources-audio-handshake-v1.json",
            "parentSourcesSha256": "d0c25989a571e25e8b5d8a8dbca3ade620d0c6f9ec843c945a32f0578992c739",
            "parentLibrarySha256": "d58ec9023b8f5db5be252f87a4986e412e768ee2174ccfd6c4dda0a79966b1f7",
            "oldCommandSha256": "3f3f38454cbe0e2b0fecf9db8daeaa7bfb7b49fa31ebbd1cde255e91569569b1",
            "newCommandSha256": "c13551c009c3a9523b0bda9741ef50af887ba4fcd9500cdbf60de893ce845afc",
            "delta": NO_LOAD_COUPLING_BASE + "no-load-coupling-command-delta-v1.patch",
            "deltaSha256": "f19bd2c1363597e0e35c955c59175da8d14c261f6946a33df92c47d3576fb226",
            "testLock": NO_LOAD_COUPLING_BASE + "before-runtime-implementation-01/source-lock-v1.json",
            "testLockSha256": "2f48db91ce6d87e07a09413834dd15dbda6276450cf0e5a0e107ae7a9da0faf4",
        }
    require(action == "repair-audio-handshake", "只允许三个固定补修动作")
    return {
        "action": action, "key": "audioHandshakeRepair", "stem": "audio-handshake",
        "supplement": "C4-CORE06-FIXED-AUDIO-HANDSHAKE-REPAIR-20261026-V1",
        "parentLock": NEGATIVE_ZERO_BASE + "test-before-load-fixture-fix-01/source-lock-v1.json",
        "parentLockSha256": "958d88670f3364e954ce18b47030d1500d598782ae9a4dbccb741ddd69e82cea",
        "parentBuild": "logs/build-receipt-negative-zero-v1.json",
        "parentBuildSha256": "0fe3f0786a3ccf49e3dbef9f408f028013676d83ec5fa722da99958094872360",
        "parentSources": "logs/materialized-sources-negative-zero-v1.json",
        "parentSourcesSha256": "79f74196ee7109d0fad82c458738cd90dc70201207902ab3599e3aa6a8b69db6",
        "parentLibrarySha256": "53051bd8deca9ac102f861b1c21fbd3a2942d18956f88c4cdd27627ddf3ef130",
        "oldCommandSha256": "79e5993fa575b8a407072332ca3a2ce8118581e5c6e5de71fe02eb88bea38b63",
        "newCommandSha256": "3f3f38454cbe0e2b0fecf9db8daeaa7bfb7b49fa31ebbd1cde255e91569569b1",
        "delta": NEGATIVE_ZERO_BASE + "audio-handshake-command-delta-v1.patch",
        "deltaSha256": "925feea6ac6af2adda6194f8ff3b99c08b2d21fa4f6e5cb2d62715df6843a8cd",
        "testLock": NEGATIVE_ZERO_BASE + "production-before-audio-handshake-fix-01/source-lock-v1.json",
        "testLockSha256": "14de66c18ddded44e773be5410f3e5449cccb1d5dc7c6124ae9d5fc2ac455bb9",
    }


def _fixed_source_transition(parent, sources, new_command_sha256, profile):
    require(set(sources) == set(parent["sources"]), "补修来源集合变化")
    result = copy.deepcopy(parent)
    changed = []
    for name, records in sources.items():
        previous = parent["sources"][name]["entries"]
        require([r["path"] for r in records] == [r["path"] for r in previous], "补修来源成员或顺序变化")
        for old, new in zip(previous, records):
            if old == new:
                continue
            require(name == "mpv" and old["path"] == "player/command.c" and
                    old["type"] == new["type"] == "file" and old["mode"] == new["mode"] and
                    set(old) == set(new) and old["sha256"] == profile["oldCommandSha256"] and
                    new["sha256"] == new_command_sha256 == profile["newCommandSha256"],
                    "补修改变了command窄差异之外的来源")
            changed.append(name + "/" + old["path"])
        result["sources"][name]["entries"] = records
    require(changed == ["mpv/player/command.c"], "补修必须恰好改变原command源")
    result["changedPaths"] = changed
    return result


def _fixed_prefix_transition(before, after, profile):
    require([r["path"] for r in before] == [r["path"] for r in after], "补修安装成员变化")
    changed = []
    for old, new in zip(before, after):
        if old == new:
            continue
        require(old["path"] == "lib/libmpv.so.2.5.0" and old["type"] == new["type"] == "file" and
                old["mode"] == new["mode"] and set(old) == set(new) and
                old["sha256"] == profile["parentLibrarySha256"] and
                new["sha256"] != old["sha256"], "补修改变了非libmpv安装工件")
        changed.append(old["path"])
    require(changed == ["lib/libmpv.so.2.5.0"], "补修没有生成新的真实libmpv")


def _audio_lock_transition(lock, go, profile):
    require("testOnlyRebind" not in lock and not any(key in go for key in
            ("testOnlyRebindMode", "buildSourceLock", "buildSourceLockSha256")), "新生产修复禁止测试重绑")
    historical_path = project_path(profile["testLock"])
    negative_zero_no_links(historical_path)
    require(sha256(historical_path) == go["parentCurrentTestLockSha256"] == profile["testLockSha256"],
            "历史测试锁不是原14de")
    historical = read_json(historical_path)
    expected_inputs = [
        ("root-audio-handshake-repair-c4-freeze-v1.json", 2662, "68e3f875ed6b6e50ac5023ed04a102be7a463b816c4caa65786f667c11d0655e"),
        ("audio-handshake-fix-plan-review-v1.json", 10090, "36e506a2d49e970b389a71e760f7a47083661f7e2a776c72fe330d6ecc80b666"),
        ("audio-handshake-code-review-v1.json", 2796, "d99484f6dddf276194c7fa5f8193e090a36b8a0f92bbd5243f018560f3004b4f"),
        ("audio-handshake-command-delta-v1.patch", 1249, profile["deltaSha256"]),
        ("test-before-load-fixture-fix-01/source-lock-v1.json", 34507, profile["parentLockSha256"]),
        ("production-before-audio-handshake-fix-01/source-lock-v1.json", 35161, profile["testLockSha256"]),
    ]
    rows = lock["audioHandshakeRepair"]["inputs"]
    require(len(rows) == len(expected_inputs), "音频补修技术输入集合变化")
    for row, (name, size, digest) in zip(rows, expected_inputs):
        require(set(row) == {"path", "bytes", "sha256"} and row["path"] == NEGATIVE_ZERO_BASE + name and
                type(row["bytes"]) is int and row["bytes"] == size and row["sha256"] == digest,
                "音频补修缺固定C4、独审、delta或两父锁绑定")
    meta = lock["audioHandshakeRepair"]
    for field, expected in {
        "action":profile["action"], "parentSourceLockSha256":profile["parentLockSha256"],
        "parentCurrentTestLockSha256":profile["testLockSha256"], "parentBuildReceiptSha256":profile["parentBuildSha256"],
        "parentSourcesReceiptSha256":profile["parentSourcesSha256"], "parentLibrarySha256":profile["parentLibrarySha256"],
        "oldCommandSha256":profile["oldCommandSha256"], "newCommandSha256":profile["newCommandSha256"],
        "newSourcesReceipt":"logs/materialized-sources-audio-handshake-v1.json",
        "newBuildReceipt":"logs/build-receipt-audio-handshake-v1.json", "oldArtifactsArchive":"logs/audio-handshake-before-repair-01",
    }.items():
        require(meta[field] == expected, "音频补修技术绑定字段不符：" + field)
    candidate = copy.deepcopy(lock)
    del candidate["audioHandshakeRepair"]
    candidate["testOnlyRebind"] = historical["testOnlyRebind"]
    require(len(candidate["patches"]) == len(historical["patches"]), "音频补修改变补丁集合")
    changed = []
    for index, (row, original) in enumerate(zip(candidate["patches"], historical["patches"])):
        if row == original:
            continue
        require(row == {"path": "build_assets/mpv_seek_completion/seek-completion-v1.patch", "bytes": 78078,
                        "sha256": "876e78c9080909620f199275b04be02c29407d855503495f5af5c53dbbb83dca"} and
                row["path"] == original["path"], "音频补修只允许已审876e补丁")
        changed.append(row["path"])
        candidate["patches"][index] = original
    require(changed == ["build_assets/mpv_seek_completion/seek-completion-v1.patch"], "缺已审音频补丁差分")
    rows, originals = candidate["productionInputs"], historical["productionInputs"]
    require(len(rows) == len(originals), "音频补修改变生产输入集合")
    changed = []
    for index, (row, original) in enumerate(zip(rows, originals)):
        require(row.keys() == original.keys() and row["path"] == original["path"], "音频补修输入字段或顺序改变")
        if row["path"] in ("build_assets/mpv_seek_completion/materialize_and_build.py",
                           "build_assets/mpv_seek_completion/run_core_behavior_tests.py"):
            source = project_path(row["path"])
            negative_zero_no_links(source)
            require(type(row["bytes"]) is int and source.stat().st_size == row["bytes"] and
                    sha256(source) == row["sha256"] == go[
                        "helperSha256" if source.name == "materialize_and_build.py" else "runnerSha256"],
                    "音频补修入口实际身份或GO不符")
            changed.append(row["path"])
            rows[index] = original
    typed = lambda value: json.dumps(value, sort_keys=True, ensure_ascii=False, allow_nan=False)
    require(len(changed) == 2 and typed(candidate) == typed(historical), "音频补修含额外配置或类型差分")
    return historical_path


def _audio_parent_chain(root, lock, sources, build, parent_lock, profile):
    # 父库从旧归档验证，绝不把已复用的prefix当作更早父库。
    original_sources_path = root / "logs/materialized-sources-v1.json"
    original_build_path = root / "logs/build-receipt-v1.json"
    old_archive = root / "logs/negative-zero-before-repair-01"
    originals = [(original_sources_path, NEGATIVE_ZERO_PARENT_SOURCES_SHA256),
                 (original_build_path, NEGATIVE_ZERO_PARENT_BUILD_SHA256),
                 (old_archive / "materialized-sources-v1.json", NEGATIVE_ZERO_PARENT_SOURCES_SHA256),
                 (old_archive / "build-receipt-v1.json", NEGATIVE_ZERO_PARENT_BUILD_SHA256),
                 (old_archive / "libmpv.so.2.5.0", NEGATIVE_ZERO_PARENT_LIBRARY_SHA256),
                 (old_archive / "source-lock-v1.json", NEGATIVE_ZERO_PARENT_LOCK_SHA256),
                 (old_archive / "sources/player/command.c", NEGATIVE_ZERO_OLD_COMMAND_SHA256)]
    for path, expected in originals:
        negative_zero_no_links(path)
        require(path.is_file() and sha256(path) == expected, "音频补修更早父链原件变化")
    original_build, original_sources = read_json(original_build_path), read_json(original_sources_path)
    original_lock = read_json(old_archive / "source-lock-v1.json")
    require(build["sourceLockSha256"] == sources["sourceLockSha256"] == profile["parentLockSha256"] and
            build["sourcesReceiptSha256"] == profile["parentSourcesSha256"] and
            build["patchSha256"] == parent_lock["patches"][1]["sha256"] and
            build["parentBuildReceiptSha256"] == NEGATIVE_ZERO_PARENT_BUILD_SHA256 and
            sources["parentBuildReceiptSha256"] == NEGATIVE_ZERO_PARENT_BUILD_SHA256 and
            build["parentSourcesReceiptSha256"] == sources["parentSourcesReceiptSha256"] == NEGATIVE_ZERO_PARENT_SOURCES_SHA256 and
            build["parentSourceLockSha256"] == NEGATIVE_ZERO_PARENT_LOCK_SHA256 and
            build["parentLibrarySha256"] == NEGATIVE_ZERO_PARENT_LIBRARY_SHA256 and
            build["parentLibraryArchive"] == str(old_archive / "libmpv.so.2.5.0") and
            original_build["status"] == "BUILT_LINKED_BEHAVIOR_NOT_RUN" and
            original_build["freezeReference"] == original_sources["freezeReference"] == lock["freezeReference"] and
            original_build["librarySha256"] == NEGATIVE_ZERO_PARENT_LIBRARY_SHA256 and
            original_build["sourcesReceipt"] == str(original_sources_path) and
            original_sources["patches"] == original_lock["patches"], "音频补修更早父构建链不符")
    entries = {name: item["entries"] for name, item in sources["sources"].items()}
    expected = negative_zero_source_transition(original_sources, entries, NEGATIVE_ZERO_NEW_COMMAND_SHA256)
    expected["sources"]["mpv"]["patches"] = parent_lock["patches"]
    require(expected["sources"] == sources["sources"] and sources["changedPaths"] == ["mpv/player/command.c"],
            "音频父来源未保持负零唯一command差分")
    negative_zero_no_links(old_archive)
    return [path for path, _ in originals] + [old_archive]


def _coupling_lock_transition(lock, go, profile):
    require("testOnlyRebind" not in lock and not any(key in go for key in
            ("testOnlyRebindMode", "buildSourceLock", "buildSourceLockSha256")), "新coupling生产修复禁止测试重绑")
    historical_path = project_path(profile["testLock"])
    parent_path = project_path(profile["parentLock"])
    for path, expected in ((historical_path, profile["testLockSha256"]),
                           (parent_path, profile["parentLockSha256"])):
        negative_zero_no_links(path)
        require(path.is_file() and sha256(path) == expected, "coupling历史锁身份变化")
    require(go["parentCurrentTestLockSha256"] == profile["testLockSha256"], "coupling GO历史测试锁不是2f")
    historical, parent = read_json(historical_path), read_json(parent_path)
    typed = lambda value: json.dumps(value, sort_keys=True, ensure_ascii=False, allow_nan=False)
    require("testOnlyRebind" not in parent and historical["testOnlyRebind"] == {
        "mode":"NO_LOAD_END_FILE_FIXTURE_TEST_REBIND_V1", "buildSourceLock":profile["parentLock"],
        "buildSourceLockSha256":profile["parentLockSha256"], "librarySha256":profile["parentLibrarySha256"],
        "buildReceiptSha256":profile["parentBuildSha256"], "sourcesReceiptSha256":profile["parentSourcesSha256"],
        "supplementReference":"C4-CORE06-NO-LOAD-END-FILE-FIXTURE-TEST-REBIND-20261026-V1"},
        "coupling父测试锁不是原两测试重绑")
    restored = copy.deepcopy(historical)
    del restored["testOnlyRebind"]
    require(len(restored["productionInputs"]) == len(parent["productionInputs"]), "历史两锁输入集合变化")
    test_paths = {"build_assets/mpv_seek_completion/run_core_behavior_tests.py",
                  "tmp/data/delivery-20261025/core-s1-resume/mpv_seek_completion_core_test.production-draft.c"}
    seen = []
    for index, (row, original) in enumerate(zip(restored["productionInputs"], parent["productionInputs"])):
        require(row.keys() == original.keys() and row["path"] == original["path"], "历史两锁输入路径或字段变化")
        if row["path"] in test_paths:
            seen.append(row["path"])
            restored["productionInputs"][index] = original
    require(set(seen) == test_paths and len(seen) == 2 and typed(restored) == typed(parent),
            "历史2f并非仅d36的两测试记录差分")
    meta = lock["noLoadCouplingRepair"]
    expected_inputs = [
        (NO_LOAD_COUPLING_BASE + "minimal-coupling-scope-plan-v1.json", 10207, "e4b30dc6fb6c5f0074ba0d901fbe12a09a9812392d3872e0512b5d4f93279623"),
        (NO_LOAD_COUPLING_BASE + "independent-coupling-plan-review-v1.json", 10330, "70ce36a1b6dbc83cfc34022c41cdf5b580e7c63aa26bd7b5876be8de377ca429"),
        (NO_LOAD_COUPLING_BASE + "local-c5-scope-freeze-v1.json", 3051, "7caebe23e7a3dbaf07f4a7c3db4575cd8208ef46c07c42929c88ed88e1b49807"),
        (profile["delta"], 519, profile["deltaSha256"]),
        (NO_LOAD_COUPLING_BASE + "runtime-source-equivalence-v1.json", 2751, "0a4f6a461621445a3cb683bd50b535a76045cf5b406404e986e515e43d6e8556"),
        (profile["parentLock"], 37227, profile["parentLockSha256"]),
        (profile["testLock"], 37907, profile["testLockSha256"]),
    ]
    require(typed(meta["inputs"]) == typed([{"path":name, "bytes":size, "sha256":digest}
            for name, size, digest in expected_inputs]), "coupling缺新风险3冻结、独审、来源等价或父锁绑定")
    for field, expected in {
        "action":profile["action"], "freezeReference":profile["supplement"],
        "supplementReference":profile["supplement"], "parentFreezeReference":lock["freezeReference"],
        "parentSourceLockSha256":profile["parentLockSha256"], "parentCurrentTestLockSha256":profile["testLockSha256"],
        "parentBuildReceiptSha256":profile["parentBuildSha256"], "parentSourcesReceiptSha256":profile["parentSourcesSha256"],
        "parentLibrarySha256":profile["parentLibrarySha256"], "oldCommandSha256":profile["oldCommandSha256"],
        "newCommandSha256":profile["newCommandSha256"], "newSourcesReceipt":"logs/materialized-sources-no-load-coupling-v1.json",
        "newBuildReceipt":"logs/build-receipt-no-load-coupling-v1.json", "oldArtifactsArchive":"logs/no-load-coupling-before-repair-01",
    }.items():
        require(meta[field] == expected, "coupling新范围固定绑定不符：" + field)
    candidate = copy.deepcopy(lock)
    del candidate["noLoadCouplingRepair"]
    candidate["testOnlyRebind"] = historical["testOnlyRebind"]
    require(len(candidate["patches"]) == len(historical["patches"]), "coupling补丁集合变化")
    changed = []
    for index, (row, original) in enumerate(zip(candidate["patches"], historical["patches"])):
        if row == original:
            continue
        require(row == {"path":"build_assets/mpv_seek_completion/seek-completion-v1.patch", "bytes":78502,
                        "sha256":"0a6dd66e4e6015e41f7e55151548aaae68d57d20d17de41d503bb0b459dc4f9b"} and
                row["path"] == original["path"], "coupling只准本次累计补丁")
        changed.append(row["path"])
        candidate["patches"][index] = original
    require(changed == ["build_assets/mpv_seek_completion/seek-completion-v1.patch"], "coupling缺唯一runtime补丁差分")
    require(len(candidate["productionInputs"]) == len(historical["productionInputs"]), "coupling生产输入集合变化")
    seen = []
    for index, (row, original) in enumerate(zip(candidate["productionInputs"], historical["productionInputs"])):
        require(row.keys() == original.keys() and row["path"] == original["path"], "coupling生产输入路径或字段变化")
        source = project_path(row["path"])
        negative_zero_no_links(source)
        require(type(row["bytes"]) is int and row["bytes"] > 0 and source.stat().st_size == row["bytes"] and
                sha256(source) == row["sha256"] == go[
                    "testSourceSha256" if row["path"] in test_paths and source.suffix == ".c" else
                    "runnerSha256" if source.name == "run_core_behavior_tests.py" else "helperSha256"],
                "coupling当前生产输入实际身份或GO不符")
        seen.append(row["path"])
        candidate["productionInputs"][index] = original
    require(len(seen) == 3 and set(seen) == test_paths | {"build_assets/mpv_seek_completion/materialize_and_build.py"} and
            typed(candidate) == typed(historical), "coupling含其它运行配置、来源或类型差分")
    return historical_path


def _coupling_parent_chain(root, lock, sources, build, parent_lock, profile):
    audio = _fixed_repair_profile("repair-audio-handshake")
    archive = root / "logs/audio-handshake-before-repair-01"
    parent_build_path = root / audio["parentBuild"]
    parent_sources_path = root / audio["parentSources"]
    originals = [(parent_build_path, audio["parentBuildSha256"]),
                 (parent_sources_path, audio["parentSourcesSha256"]),
                 (archive / "build-receipt-v1.json", audio["parentBuildSha256"]),
                 (archive / "materialized-sources-v1.json", audio["parentSourcesSha256"]),
                 (archive / "source-lock-v1.json", audio["parentLockSha256"]),
                 (archive / "current-test-source-lock-v1.json", audio["testLockSha256"]),
                 (archive / "libmpv.so.2.5.0", audio["parentLibrarySha256"]),
                 (archive / "sources/player/command.c", audio["oldCommandSha256"])]
    for path, expected in originals:
        negative_zero_no_links(path)
        require(path.is_file() and sha256(path) == expected, "coupling父audio归档身份变化")
    require(build["sourceLockSha256"] == sources["sourceLockSha256"] == profile["parentLockSha256"] and
            build["sourcesReceiptSha256"] == profile["parentSourcesSha256"] and
            build["patchSha256"] == parent_lock["patches"][1]["sha256"] and
            build["parentBuildReceiptSha256"] == sources["parentBuildReceiptSha256"] == audio["parentBuildSha256"] and
            build["parentSourcesReceiptSha256"] == sources["parentSourcesReceiptSha256"] == audio["parentSourcesSha256"] and
            build["parentSourceLockSha256"] == sources["parentSourceLockSha256"] == audio["parentLockSha256"] and
            build["parentCurrentTestLockSha256"] == sources["parentCurrentTestLockSha256"] == audio["testLockSha256"] and
            build["parentCurrentTestLockArchive"] == str(archive / "current-test-source-lock-v1.json") and
            build["parentLibrarySha256"] == audio["parentLibrarySha256"] and
            build["parentLibraryArchive"] == str(archive / "libmpv.so.2.5.0"), "coupling父audio构建或双锁声明不符")
    previous_sources, previous_build = read_json(parent_sources_path), read_json(parent_build_path)
    previous_lock = read_json(archive / "source-lock-v1.json")
    preserved = _audio_parent_chain(root, parent_lock, previous_sources, previous_build, previous_lock, audio)
    entries = {name:item["entries"] for name,item in sources["sources"].items()}
    expected = _fixed_source_transition(previous_sources, entries, audio["newCommandSha256"], audio)
    expected["sources"]["mpv"]["patches"] = parent_lock["patches"]
    require(expected["sources"] == sources["sources"] and sources["changedPaths"] == ["mpv/player/command.c"],
            "coupling父audio来源存在额外差分")
    return preserved + [path for path, _ in originals] + [archive]


def _fixed_repair_inputs(lock, go_path, profile):
    root = Path(lock["ownedRoots"]["wsl"])
    require(root == NEGATIVE_ZERO_ROOT, "补修仅接受已冻结06根")
    negative_zero_no_links(root)
    require(root.is_dir() and go_path is not None, "缺补修根或Root GO")
    go_file = Path(go_path).absolute()
    negative_zero_no_links(go_file)
    require(go_file.resolve() == go_file, "补修GO路径未规范化")
    require(go_file.is_relative_to(PROJECT) or go_file.is_relative_to(root), "补修GO越界")
    negative_zero_no_links(go_file)
    go = read_json(go_file)
    require(go["status"] == "GO_CORE_S1_HEAVY" and go["allowedActions"] == [profile["action"]] and
            go["ownedRoot"] == str(root) and go["freezeReference"] == lock["freezeReference"] and
            go["supplementReference"] == profile["supplement"] and
            go["sourceLockSha256"] == sha256(LOCK_PATH), "补修GO范围或新锁身份不匹配")
    expiry = datetime.fromisoformat(go["expiresUtc"].replace("Z", "+00:00"))
    require(expiry.tzinfo is not None and datetime.now(timezone.utc) < expiry, "补修GO已过期")
    supplement = lock[profile["key"]]
    require(supplement["supplementReference"] == profile["supplement"], "缺固定补修技术绑定")
    for row in supplement["inputs"]:
        path = project_path(row["path"])
        negative_zero_no_links(path)
        require(path.is_file() and path.stat().st_size == row["bytes"] and sha256(path) == row["sha256"],
                "补修技术输入变化")
    delta = project_path(profile["delta"])
    require(sha256(delta) == go["deltaSha256"] == profile["deltaSha256"], "补修delta身份变化")
    text = delta.read_text(encoding="utf-8")
    require(re.findall(r"^diff --git (.+)$", text, re.M) == ["a/player/command.c b/player/command.c"] and
            re.findall(r"^--- (.+)$", text, re.M) == ["a/player/command.c"] and
            re.findall(r"^\+\+\+ (.+)$", text, re.M) == ["b/player/command.c"], "补修delta包含额外目标")
    outputs = [profile["action"] + "-v1", profile["stem"] + "-before-repair-01",
               "materialized-sources-" + profile["stem"] + "-v1.json",
               "build-receipt-" + profile["stem"] + "-v1.json"]
    for name in outputs:
        path = root / "logs" / name
        negative_zero_no_links(path)
        require(not path.exists(), "补修输出已占用，禁止续写")
    old_lock_path = project_path(profile["parentLock"])
    old_sources_path = root / profile["parentSources"]
    old_build_path = root / profile["parentBuild"]
    library = root / "prefix/lib/libmpv.so.2.5.0"
    command = root / "src/mpv/player/command.c"
    for path, field, expected in [
        (old_lock_path, "parentSourceLockSha256", profile["parentLockSha256"]),
        (old_sources_path, "parentSourcesReceiptSha256", profile["parentSourcesSha256"]),
        (old_build_path, "parentBuildReceiptSha256", profile["parentBuildSha256"]),
        (library, "parentLibrarySha256", profile["parentLibrarySha256"]),
        (command, "oldCommandSha256", profile["oldCommandSha256"]),
    ]:
        negative_zero_no_links(path)
        require(path.is_file() and sha256(path) == go[field] == expected, "补修原件身份不匹配：" + field)
    require(go["newCommandSha256"] == profile["newCommandSha256"], "补修新command身份不匹配")
    old_lock = read_json(old_lock_path)
    old_sources = read_json(old_sources_path)
    old_build = read_json(old_build_path)
    require(old_build["status"] == "BUILT_LINKED_BEHAVIOR_NOT_RUN" and
            old_build["freezeReference"] == lock["freezeReference"] and
            old_build["library"] == str(library) and old_build["librarySha256"] == profile["parentLibrarySha256"] and
            old_build["sourcesReceipt"] == str(old_sources_path), "缺补修父构建成功链")
    require(old_sources["status"] == "MATERIALIZED_PATCHED_NOT_BUILT" and
            old_sources["freezeReference"] == lock["freezeReference"] and
            old_sources["patches"] == old_lock["patches"], "原物化来源与旧锁不符")
    for field in ("freezeReference", "mpv", "dependencies", "configureOptions", "buildProfile",
                  "toolchain", "sourceDirectories", "snapshotPatchAllowlist", "gitBlobSource12"):
        require(old_lock[field] == lock[field], "补修改变了未授权构建输入：" + field)
    for name, item in old_sources["sources"].items():
        require(export_manifest(root / "src" / name) == item["entries"], "补修前完整src偏离旧manifest：" + name)
    preserved = []
    if profile["action"] == "repair-audio-handshake":
        historical_path = _audio_lock_transition(lock, go, profile)
        require(set(old_sources["sources"]) == {"mpv", "ffmpeg", "libplacebo", "freetype", "fribidi", "harfbuzz", "libass"},
                "音频补修必须核对完整七源")
        preserved = _audio_parent_chain(root, lock, old_sources, old_build, old_lock, profile)
        preserved += [historical_path, old_lock_path, old_sources_path, old_build_path, delta, LOCK_PATH]
        preserved += [project_path(row["path"]) for row in supplement["inputs"]]
    elif profile["action"] == "repair-no-load-coupling":
        historical_path = _coupling_lock_transition(lock, go, profile)
        require(set(old_sources["sources"]) == {"mpv", "ffmpeg", "libplacebo", "freetype", "fribidi", "harfbuzz", "libass"},
                "coupling补修必须核对完整七源")
        preserved = _coupling_parent_chain(root, lock, old_sources, old_build, old_lock, profile)
        preserved += [historical_path, old_lock_path, old_sources_path, old_build_path, delta, LOCK_PATH]
        preserved += [project_path(row["path"]) for row in supplement["inputs"]]
    preserved = {path: export_manifest(path) if path.is_dir() else sha256(path) for path in preserved}
    return {"root":root, "go":go, "sources":old_sources, "build":old_build,
            "oldLock":old_lock, "delta":delta, "prefix":export_manifest(root / "prefix"), "preserved":preserved}


def negative_zero_no_running_children(root):
    for process in Path("/proc").iterdir():
        if not process.name.isdigit() or int(process.name) == os.getpid():
            continue
        try:
            command = (process / "cmdline").read_bytes().replace(b"\0", b" ").decode(errors="replace")
            name = (process / "comm").read_text().strip()
            require(not (str(root) in command and name in
                    ("ninja", "meson", "cc", "cc1", "cc1plus", "c++", "ld", "ld.bfd", "core-test")),
                    "旧owned执行尚存活：" + process.name)
        except FileNotFoundError:
            pass


def _repair_fixed(lock, go_path, action):
    profile = _fixed_repair_profile(action)
    deadline = time.monotonic() + 900
    facts = _fixed_repair_inputs(lock, go_path, profile)  # 所有新输出占用和旧来源先于首次写入核验。
    negative_zero_no_running_children(facts["root"])
    root, logs, environment = heavy_context(lock, action, go_path)
    require(root == facts["root"], "补修根在准入后变化")
    before = protected_source_state(lock)
    def step(argv, cwd, name, cap):
        remaining = deadline - time.monotonic()
        require(remaining > 0, "补修总900秒已到")
        return run_step(argv, cwd, environment, logs, name, min(cap, remaining))
    try:
        # 固定版本沿原入口，使用同run_step并逐次扣除本补修900秒总额。
        for argv, name, expected in [
            (["/usr/bin/meson", "--version"], "meson", "1.10.1"),
            (["/usr/bin/python3", "--version"], "python", "Python 3.14.4"),
            (["/usr/bin/cc", "-dumpfullversion"], "cc", "15.2.0"),
            (["/usr/bin/c++", "-dumpfullversion"], "cxx", "15.2.0"),
            (["/usr/bin/ninja", "--version"], "ninja", "1.13.2")]:
            require(step(argv, root, "tool-" + name, 30).decode().strip() == expected, "补修工具版本变化")
        code = "import importlib.metadata as m,json; print(json.dumps({n:m.version(n) for n in ['Jinja2','MarkupSafe','Mako']},sort_keys=True))"
        require(json.loads(step(["/usr/bin/python3", "-c", code], root, "tool-python-modules", 30)) ==
                {"Jinja2":"3.1.6", "MarkupSafe":"3.0.3", "Mako":"1.3.10.dev0"}, "补修系统Python模块版本变化")
        archive = root / "logs" / (profile["stem"] + "-before-repair-01")
        archive.mkdir()
        originals = [(root / "prefix/lib/libmpv.so.2.5.0", archive / "libmpv.so.2.5.0"),
                     (root / profile["parentBuild"], archive / "build-receipt-v1.json"),
                     (root / profile["parentSources"], archive / "materialized-sources-v1.json"),
                     (project_path(profile["parentLock"]), archive / "source-lock-v1.json")]
        originals += [(root / "src/mpv" / name, archive / "sources" / name)
                      for name in lock["snapshotPatchAllowlist"]]
        if action in ("repair-audio-handshake", "repair-no-load-coupling"):
            originals.append((project_path(profile["testLock"]), archive / "current-test-source-lock-v1.json"))
        archived = []
        for source, target in originals:
            require(time.monotonic() < deadline, "补修归档超过总时限")
            negative_zero_no_links(source)
            digest = sha256(source)
            target.parent.mkdir(parents=True, exist_ok=True)
            with source.open("rb") as incoming, target.open("xb") as outgoing:
                shutil.copyfileobj(incoming, outgoing)
            os.chmod(target, source.stat().st_mode & 0o7777)
            require(sha256(target) == digest == sha256(source), "补修原件归档字节变化")
            archived.append({"originalPath":str(source), "archivedPath":str(target),
                             "bytes":target.stat().st_size, "sha256":digest})
        archive_record = {"status":"ORIGINAL_BYTES_PRESERVED",
                          "parentBuildReceiptSha256":profile["parentBuildSha256"], "files":archived}
        if action in ("repair-audio-handshake", "repair-no-load-coupling"):
            archive_record.update({"parentBuildSourceLockSha256":profile["parentLockSha256"],
                                   "parentCurrentTestLockSha256":profile["testLockSha256"]})
        write_new_json(archive / "manifest.json", archive_record)
        archive_before = export_manifest(archive)
        write_new_json(logs / "prefix-before.json", facts["prefix"])
        mpv = root / "src/mpv"
        require(sha256(facts["delta"]) == profile["deltaSha256"], "补修delta在执行前变化")
        argv = ["/usr/bin/patch", "--batch", "--forward", "--fuzz=0", "--no-backup-if-mismatch",
                "-p1", "--input=" + str(facts["delta"])]
        step(argv + ["--dry-run"], mpv, "command-delta-check", 30)
        step(argv, mpv, "command-delta-apply", 30)
        sources = {name:export_manifest(root / "src" / name) for name in facts["sources"]["sources"]}
        updated = _fixed_source_transition(facts["sources"], sources, facts["go"]["newCommandSha256"], profile)
        updated.update({"patches":lock["patches"], "parentSourcesReceiptSha256":profile["parentSourcesSha256"],
                        "parentBuildReceiptSha256":profile["parentBuildSha256"],
                        "sourceLockSha256":sha256(LOCK_PATH), "equivalence":"旧patch加固定command delta等于已审新patch"})
        updated["sources"]["mpv"]["patches"] = lock["patches"]
        if action in ("repair-audio-handshake", "repair-no-load-coupling"):
            updated.update({"parentSourceLockSha256":profile["parentLockSha256"],
                            "parentCurrentTestLockSha256":profile["testLockSha256"]})
        sources_receipt = root / "logs" / ("materialized-sources-" + profile["stem"] + "-v1.json")
        write_new_json(sources_receipt, updated)
        output = step(["/usr/bin/ninja", "-C", str(root / "build/mpv"), "-j2"], root, "mpv-compile", 600).decode()
        objects = re.findall(r"Compiling [^\r\n]+? object (\S+)", output)
        require(objects == ["libmpv.so.2.5.0.p/player_command.c.o"] and
                re.findall(r"Linking target (\S+)", output) == ["libmpv.so.2.5.0"] and
                not re.search(r"Regenerating build files|Running.*meson|meson setup", output, re.I),
                "补修出现意外重配/其它源码编译或未实际重编command")
        step(["/usr/bin/meson", "install", "-C", str(root / "build/mpv"), "--no-rebuild"], root, "mpv-install", 120)
        prefix_after = export_manifest(root / "prefix")
        write_new_json(logs / "prefix-after.json", prefix_after)
        _fixed_prefix_transition(facts["prefix"], prefix_after, profile)
        for name, item in updated["sources"].items():
            require(export_manifest(root / "src" / name) == item["entries"], "补修构建改变了输入源：" + name)
        for package in ["libavcodec", "libavfilter", "libavformat", "libavutil", "libswresample",
                        "libswscale", "libplacebo", "freetype2", "fribidi", "harfbuzz", "libass", "mpv"]:
            directory = step(["/usr/bin/pkg-config", "--variable=libdir", package], root, "pc-dir-" + package, 30).decode().strip()
            require(Path(directory).resolve() == (root / "prefix/lib").resolve(), "补修pkg-config逃出私有prefix")
            step(["/usr/bin/pkg-config", "--modversion", package], root, "pc-version-" + package, 30)
        library = root / "prefix/lib/libmpv.so.2.5.0"
        header = library.read_bytes()[:64]
        require(header[:6] == b"\x7fELF\x02\x01" and int.from_bytes(header[18:20], "little") == 62,
                "补修库不是Linux x86_64 ELF64")
        elf = step(["/usr/bin/readelf", "-h", "-d", str(library)], root, "libmpv-elf", 30).decode()
        require(re.search(r"\((?:RUNPATH|RPATH)\).*" + re.escape(str(root / "prefix/lib")), elf), "补修库缺私有RPATH")
        dependencies = step(["/usr/bin/ldd", str(library)], root, "libmpv-ldd", 30).decode()
        require("not found" not in dependencies, "补修库动态依赖缺失")
        for line in dependencies.splitlines():
            if any(line.strip().startswith(name + ".so") for name in ("libavcodec", "libavfilter", "libavformat",
                   "libavutil", "libswresample", "libswscale", "libplacebo", "libfreetype", "libfribidi", "libharfbuzz", "libass")):
                require("=>" in line and Path(line.split("=>", 1)[1].strip().split()[0]).resolve().is_relative_to(root / "prefix/lib"),
                        "补修库解析到了私有prefix外的六依赖")
        require(before == protected_source_state(lock), "补修改变了原第三方工作树")
        require(export_manifest(archive) == archive_before, "补修归档在执行期间变化")
        for path, expected in facts["preserved"].items():
            negative_zero_no_links(path)
            require((export_manifest(path) if path.is_dir() else sha256(path)) == expected,
                    "音频补修旧记录、锁或技术输入在执行期间变化")
        require(sha256(root / profile["parentBuild"]) == profile["parentBuildSha256"] and
                sha256(root / profile["parentSources"]) == profile["parentSourcesSha256"] and
                sha256(LOCK_PATH) == facts["go"]["sourceLockSha256"] and
                sha256(facts["delta"]) == profile["deltaSha256"] and
                time.monotonic() < deadline, "补修旧receipt变化或总时限已到")
        result = {
            "status":"BUILT_LINKED_BEHAVIOR_NOT_RUN", "freezeReference":lock["freezeReference"],
            "supplementReference":profile["supplement"], "library":str(library), "librarySha256":sha256(library),
            "sourcesReceipt":str(sources_receipt), "sourcesReceiptSha256":sha256(sources_receipt),
            "parentBuildReceiptSha256":profile["parentBuildSha256"],
            "parentSourcesReceiptSha256":profile["parentSourcesSha256"],
            "parentSourceLockSha256":profile["parentLockSha256"],
            "parentLibrarySha256":profile["parentLibrarySha256"],
            "parentLibraryArchive":str(archive / "libmpv.so.2.5.0"),
            "sourceLockSha256":sha256(LOCK_PATH), "patchSha256":lock["patches"][1]["sha256"],
            "logs":str(logs), "sixDependencies":"REUSED_UNCHANGED_NOT_REBUILT", "originalSourceUnchanged":True,
            "harness":"NOT_RUN", "businessRED":"NOT_RUN", "AndroidIntegration":"NOT_RUN"}
        if action in ("repair-audio-handshake", "repair-no-load-coupling"):
            result.update({"parentCurrentTestLockSha256":profile["testLockSha256"],
                           "parentCurrentTestLockArchive":str(archive / "current-test-source-lock-v1.json")})
        write_new_json(root / "logs" / ("build-receipt-" + profile["stem"] + "-v1.json"), result)
    except BaseException as error:
        write_new_json(logs / "first-error.json", {"status":"FAILED_OUTPUT_RETAINED", "error":str(error)})
        raise


def negative_zero_source_transition(parent, sources, new_command_sha256):
    return _fixed_source_transition(parent, sources, new_command_sha256, _fixed_repair_profile("repair-negative-zero"))


def audio_handshake_source_transition(parent, sources, new_command_sha256):
    return _fixed_source_transition(parent, sources, new_command_sha256, _fixed_repair_profile("repair-audio-handshake"))


def no_load_coupling_source_transition(parent, sources, new_command_sha256):
    return _fixed_source_transition(parent, sources, new_command_sha256, _fixed_repair_profile("repair-no-load-coupling"))


def negative_zero_prefix_transition(before, after):
    return _fixed_prefix_transition(before, after, _fixed_repair_profile("repair-negative-zero"))


def audio_handshake_prefix_transition(before, after):
    return _fixed_prefix_transition(before, after, _fixed_repair_profile("repair-audio-handshake"))


def no_load_coupling_prefix_transition(before, after):
    return _fixed_prefix_transition(before, after, _fixed_repair_profile("repair-no-load-coupling"))


def negative_zero_inputs(lock, go_path):
    return _fixed_repair_inputs(lock, go_path, _fixed_repair_profile("repair-negative-zero"))


def audio_handshake_inputs(lock, go_path):
    return _fixed_repair_inputs(lock, go_path, _fixed_repair_profile("repair-audio-handshake"))


def no_load_coupling_inputs(lock, go_path):
    return _fixed_repair_inputs(lock, go_path, _fixed_repair_profile("repair-no-load-coupling"))


def repair_negative_zero(lock, go_path):
    return _repair_fixed(lock, go_path, "repair-negative-zero")


def repair_audio_handshake(lock, go_path):
    return _repair_fixed(lock, go_path, "repair-audio-handshake")


def repair_no_load_coupling(lock, go_path):
    return _repair_fixed(lock, go_path, "repair-no-load-coupling")



def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("action", choices=("inspect", "prepare-mpv", "build-plan", "materialize-deps", "build", "repair-negative-zero", "repair-audio-handshake", "repair-no-load-coupling"))
    parser.add_argument("--heavy-go", help="Root 的同冻结范围、同 owned 根重任务交接 JSON")
    parser.add_argument("--action-id", choices=tuple(V9_ACTIONS))
    parser.add_argument("--action-deadline-monotonic", type=float)
    arguments = parser.parse_args()
    if arguments.action_id is not None:
        lock = start_v9_action(arguments)
    else:
        require(arguments.action_deadline_monotonic is None, "单调期限必须绑定V9 actionId")
        lock = read_json(LOCK_PATH)
        require(arguments.action in ("inspect", "build-plan") or not any(
            "core-s1-20261023-" + number + "/host" in lock["ownedRoots"]["wsl"]
            for number in ("09", "10")), "-09/-10只允许V9监督动作入口")
    combined, contract = check_inputs(lock)
    if arguments.action == "prepare-mpv":
        prepare_mpv(lock)
    elif arguments.action == "materialize-deps":
        materialize_dependencies(lock, arguments.heavy_go)
    elif arguments.action == "build":
        build_owned(lock, arguments.heavy_go)
    elif arguments.action == "repair-negative-zero":
        repair_negative_zero(lock, arguments.heavy_go)
    elif arguments.action == "repair-audio-handshake":
        repair_audio_handshake(lock, arguments.heavy_go)
    elif arguments.action == "repair-no-load-coupling":
        repair_no_load_coupling(lock, arguments.heavy_go)
    elif arguments.action == "build-plan":
        print(json.dumps({"status": "NOT_RUN_HEAVY_HANDOFF_REQUIRED",
                          "inputs": lock["dependencies"], "toolchain": lock["toolchain"],
                          "profile": lock["buildProfile"], "ownedRoots": lock["ownedRoots"],
                          "order": lock["buildOrder"], "patches": lock["patches"],
                          "commands": build_commands(lock, Path(lock["ownedRoots"]["wsl"])),
                          "execution": "可执行 materialize-deps/build，必须 Linux 系统 Python 和 Root 同范围 --heavy-go；本轮未执行。"},
                         ensure_ascii=False, indent=2))
    else:
        print(json.dumps({"status": lock["stage"], "planId": combined["plan"]["planId"],
                          "contract": contract["addendumId"], "freezeReference": lock["freezeReference"],
                          "sourceInputs": "LOCKS_PARSED_COMPOSITION_CHECKED",
                          "build": "NOT_RUN", "behavior": "NOT_RUN"}, ensure_ascii=False))
    deadline_check()


if __name__ == "__main__":
    try:
        main()
    except (RuntimeError, OSError, ValueError, KeyError, subprocess.CalledProcessError) as error:
        print(str(error), file=sys.stderr)
        sys.exit(1)
