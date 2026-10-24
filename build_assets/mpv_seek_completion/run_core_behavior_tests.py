#!/usr/bin/env python3
"""真实 libmpv 行为入口；准备、运输失败与业务断言分开记录。"""

import argparse
from datetime import datetime, timezone
import hashlib
import importlib.util
import json
import os
from pathlib import Path
import re
import signal
import subprocess
import sys
import time
import traceback


ASSETS = Path(__file__).resolve().parent
PROJECT = ASSETS.parents[1]
CANDIDATE = PROJECT / "tmp/data/seek-completion-build/core-s1-test-preparation-01/mpv_seek_completion_core_test.c"


def require(ok, message):
    if not ok:
        raise RuntimeError(message)


def read_json(path):
    return json.loads(path.read_text(encoding="utf-8-sig"))


def digest(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def write_new(path, value):
    with path.open("x", encoding="utf-8", newline="\n") as stream:
        json.dump(value, stream, ensure_ascii=False, indent=2)
        stream.write("\n")


def no_links(path):
    for item in (path, *path.parents):
        require(not item.is_symlink(), f"不接受链接路径：{item}")


class RunFailure(RuntimeError):
    def __init__(self, record):
        self.record = record
        super().__init__(record["firstCause"]["message"])


def run(output, env, deadline, name, command, seconds):
    # 给自己创建的进程组清退预留预算；超时首因不能被退出竞态覆盖。
    budget = min(seconds, deadline - time.monotonic() - 2)
    require(budget > 0, "总进程预算不足，须保留有界清退时间")
    write_new(output / (name + "-command.json"), {"argv": command, "timeoutSeconds": budget})
    record = {"pid": None, "processGroup": None, "exitCode": None, "returncode": None,
              "timedOut": False, "firstCause": None, "secondaryErrors": [],
              "log": str(output / (name + ".log")), "cleanup": "NOT_NEEDED"}
    process = None
    try:
        with (output / (name + ".log")).open("xb") as log:
            process = subprocess.Popen(command, cwd=output, env=env, stdout=log,
                                       stderr=subprocess.STDOUT, start_new_session=True)
            record["pid"] = record["processGroup"] = process.pid
            try:
                process.wait(timeout=budget)
            except BaseException as error:
                record["timedOut"] = isinstance(error, subprocess.TimeoutExpired)
                record["firstCause"] = {"type": type(error).__name__, "message": str(error),
                                        "traceback": traceback.format_exc()}
    except BaseException as error:
        if record["firstCause"] is None:
            record["firstCause"] = {"type": type(error).__name__, "message": str(error),
                                    "traceback": traceback.format_exc()}
        else:
            record["secondaryErrors"].append(traceback.format_exc())
    finally:
        if process is not None:
            # 只查/清退本函数 start_new_session 创建的组，不枚举或扩大进程范围。
            try:
                os.killpg(process.pid, 0)
                group_exists = True
            except ProcessLookupError:
                group_exists = False
                record["cleanup"] = "OWN_GROUP_ALREADY_GONE"
            except OSError:
                group_exists = False
                record["cleanup"] = "UNKNOWN_GROUP_STATE"
                record["secondaryErrors"].append(traceback.format_exc())
            if group_exists:
                try:
                    os.killpg(process.pid, signal.SIGKILL)
                    record["cleanup"] = "OWN_GROUP_KILL_SENT"
                except ProcessLookupError:
                    record["cleanup"] = "OWN_GROUP_EXITED_DURING_CLEANUP"
                except OSError:
                    record["cleanup"] = "UNKNOWN_KILL_FAILED"
                    record["secondaryErrors"].append(traceback.format_exc())
            try:
                remaining = min(2, max(0, deadline - time.monotonic()))
                process.wait(timeout=remaining)
            except BaseException:
                record["cleanup"] = "UNKNOWN_REAP_NOT_CONFIRMED"
                record["secondaryErrors"].append(traceback.format_exc())
            record["returncode"] = record["exitCode"] = process.poll()
            if record["returncode"] is not None:
                try:
                    os.killpg(process.pid, 0)
                    record["cleanup"] = "UNKNOWN_OWN_GROUP_STILL_PRESENT"
                except ProcessLookupError:
                    record["cleanup"] = "OWN_GROUP_GONE_REAPED"
                except OSError:
                    record["cleanup"] = "UNKNOWN_FINAL_GROUP_STATE"
                    record["secondaryErrors"].append(traceback.format_exc())
        if record["cleanup"].startswith("UNKNOWN") and record["firstCause"] is None:
            record["firstCause"] = {"type": "CleanupUnconfirmed", "message": record["cleanup"],
                                    "traceback": ""}
        # 正常、非零、超时、启动错误均保实际退出；CreateNew 不覆盖既有证据。
        try:
            write_new(output / (name + "-exit.json"), record)
        except BaseException as error:
            record["secondaryErrors"].append(traceback.format_exc())
            if record["firstCause"] is None:
                record["firstCause"] = {"type": type(error).__name__, "message": str(error),
                                        "traceback": traceback.format_exc()}
    if record["firstCause"] is not None:
        raise RunFailure(record)
    return record["returncode"]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("action", choices=("inspect", "run"))
    parser.add_argument("--go", type=Path)
    parser.add_argument("--run-id")
    parser.add_argument("--source", type=Path, default=CANDIDATE)
    args = parser.parse_args()
    # 复用生产入口的精确 RFC6902 组合与输入锁核对，不自由合并协议。
    spec = importlib.util.spec_from_file_location("core_materializer", ASSETS / "materialize_and_build.py")
    materializer = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(materializer)
    lock = read_json(ASSETS / "source-lock-v1.json")
    materializer.check_inputs(lock)
    source = args.source.absolute()
    require(source.resolve() in (CANDIDATE.resolve(),
            (PROJECT / "github/mpv-android/app/src/test/cpp/mpv_seek_completion_core_test.c").resolve()),
            "仅允许已审候选或获准应用后的实际测试源")
    no_links(source)
    require(source.is_file(), "缺测试候选")
    if args.action == "inspect":
        print(json.dumps({"status": "PREPARATION_ONLY_NOT_RUN", "source": str(source),
                          "freezeReference": lock["freezeReference"], "heavy": "NOT_RUN"}, ensure_ascii=False))
        return
    require(sys.platform == "linux", "真实执行只在已绑定 Linux Host 内")
    require(args.go and args.run_id and re.fullmatch(r"[a-z0-9][a-z0-9-]{0,63}", args.run_id), "缺 Root 执行交接或合法新 runId")
    root = Path(lock["ownedRoots"]["wsl"])
    no_links(root)
    require(root.resolve() == root and root.is_dir(), "Host owned 根不匹配")
    go = read_json(args.go)
    require(go["status"] == "GO_CORE_S1_TESTS" and go["ownedRoot"] == str(root)
            and go["freezeReference"] == lock["freezeReference"]
            and go["allowedActions"] == ["compile-core-test", "run-core-test"]
            and go["testSourceSha256"] == digest(source), "执行交接范围或候选身份不匹配")
    expiry = datetime.fromisoformat(go["expiresUtc"].replace("Z", "+00:00"))
    require(expiry.tzinfo is not None and datetime.now(timezone.utc) < expiry, "执行交接已过期")
    receipt = read_json(root / "logs/build-receipt-v1.json")
    library = Path(receipt["library"])
    no_links(library)
    require(receipt["status"] == "BUILT_LINKED_BEHAVIOR_NOT_RUN"
            and receipt["freezeReference"] == lock["freezeReference"]
            and library.resolve().is_relative_to(root / "prefix/lib")
            and library.is_file() and digest(library) == receipt["librarySha256"], "缺真实本轮库来源")
    tests = root / "tests"
    no_links(tests)
    tests.mkdir(exist_ok=True)
    output = tests / args.run_id
    output.mkdir(exist_ok=False)
    deadline = time.monotonic() + 100
    env = dict(os.environ, LD_LIBRARY_PATH=str(root / "prefix/lib"), LC_ALL="C")
    # 不继承任意旧 gate，harness 自建唯一 socket；不读取用户 mpv 配置。
    env.pop("NASPLAYER_SEEK_TEST_DEMUX_FD", None)
    env.pop("NASPLAYER_SEEK_TEST_VO_FD", None)

    try:
        fixture = output / "fixture.y4m"
        with fixture.open("xb") as stream:
            stream.write(b"YUV4MPEG2 W64 H64 F10:1 Ip A1:1 C420jpeg\n")
            for frame in range(80):
                stream.write(b"FRAME\n" + bytes([16 + frame % 200]) * 4096 + bytes([128]) * 2048)
        executable = output / "core-test"
        compile_command = ["/usr/bin/cc", "-std=c11", "-O0", "-g", "-Wall", "-Wextra", "-Werror",
                           "-I" + str(root / "src/mpv/include"), str(source), "-ldl", "-lm", "-o", str(executable)]
        require(run(output, env, deadline, "compile", compile_command, 30) == 0,
                "PREPARATION：编译失败，不是业务 RED")
        code = run(output, env, deadline, "behavior", [str(executable), str(library), str(fixture)], 65)
        status = {0: "PARTIAL_REAL_CASES_PASSED_MATRIX_NOT_READY", 1: "BUSINESS_ASSERTION_FAILED",
                  77: "PREPARATION_NOT_READY"}.get(code, "FIXTURE_OR_PROCESS_FAILED")
        write_new(output / "result.json", {"status": status, "exitCode": code,
                  "library": str(library), "librarySha256": digest(library),
                  "testSourceSha256": digest(source), "freezeReference": lock["freezeReference"],
                  "fullMatrix": "NOT_READY_OWNED_MECHANISM_AND_CONTROLLED_COUNTER_GATES_REQUIRED",
                  "AndroidIntegration": "NOT_RUN"})
        require(code == 0, status)
    except BaseException as error:
        write_new(output / "first-error.json", {"status": "STOPPED_FIRST_ERROR", "error": str(error),
                  "traceback": traceback.format_exc(),
                  "process": error.record if isinstance(error, RunFailure) else None})
        raise


if __name__ == "__main__":
    main()
