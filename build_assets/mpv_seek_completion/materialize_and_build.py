#!/usr/bin/env python3
"""Core S1 固定输入准备与串行构建；重任务须持 Root 的同范围交接记录。"""

import argparse
import copy
from datetime import datetime, timezone
import hashlib
import json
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


def require(condition, message):
    if not condition:
        raise RuntimeError(message)


def sha256(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def read_json(path):
    return json.loads(path.read_text(encoding="utf-8-sig"))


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
    require(lock["stage"] == "PREPARATION_NO_HEAVY", "阶段已变化，须重审入口")
    for record in lock["immutableInputs"] + lock["authorityRecords"] + lock["patches"]:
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
    with path.open("x", encoding="utf-8", newline="\n") as output:
        json.dump(value, output, ensure_ascii=False, indent=2)
        output.write("\n")


def run_step(argv, cwd, environment, logs, name, timeout):
    # 每条命令只有一次执行，超时只终止本工具创建的进程组。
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
            "dependencies": "NOT_MATERIALIZED", "build": "NOT_RUN", "behavior": "NOT_RUN"})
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
            "patches": lock["patches"], "sources": source_records, "originalSourceUnchanged": True})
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
        write_new_json(root / "logs" / "build-receipt-v1.json", {
            "status": "BUILT_LINKED_BEHAVIOR_NOT_RUN", "freezeReference": lock["freezeReference"],
            "library": str(library.resolve()), "librarySha256": sha256(library),
            "sourcesReceipt": str(root / "logs" / "materialized-sources-v1.json"),
            "logs": str(logs), "harness": "NOT_RUN", "businessRED": "NOT_RUN",
            "AndroidIntegration": "NOT_RUN", "originalSourceUnchanged": True})
    except BaseException as error:
        write_new_json(logs / "first-error.json", {"status": "FAILED_OUTPUT_RETAINED", "error": str(error)})
        raise


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("action", choices=("inspect", "prepare-mpv", "build-plan", "materialize-deps", "build"))
    parser.add_argument("--heavy-go", help="Root 的同冻结范围、同 owned 根重任务交接 JSON")
    arguments = parser.parse_args()
    lock = read_json(LOCK_PATH)
    combined, contract = check_inputs(lock)
    if arguments.action == "prepare-mpv":
        prepare_mpv(lock)
    elif arguments.action == "materialize-deps":
        materialize_dependencies(lock, arguments.heavy_go)
    elif arguments.action == "build":
        build_owned(lock, arguments.heavy_go)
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


if __name__ == "__main__":
    try:
        main()
    except (RuntimeError, OSError, ValueError, KeyError, subprocess.CalledProcessError) as error:
        print(str(error), file=sys.stderr)
        sys.exit(1)
