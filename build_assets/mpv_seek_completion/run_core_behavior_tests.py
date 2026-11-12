#!/usr/bin/env python3
"""真实 libmpv 行为入口；准备、运输失败与业务断言分开记录。"""

import argparse
from datetime import datetime, timezone
import hashlib
import importlib.util
import json
import math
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
CANDIDATE = PROJECT / "tmp/data/delivery-20261025/core-s1-resume/mpv_seek_completion_core_test.production-draft.c"
CORE06_ROOT = Path("/home/huang/build/redroid_player-delivery-20261018-01/seek-completion-core-s1-20261023-06/host")
CORE08_ROOT = Path("/mnt/e-meta/Qin/ai/redroid_player/tmp/data/seek-completion-build/core-s1-20261023-08/host")
CORE09_ROOT = Path("/mnt/e-meta/Qin/ai/redroid_player/tmp/data/seek-completion-build/core-s1-20261023-09/host")
CORE10_ROOT = Path("/mnt/e-meta/Qin/ai/redroid_player/tmp/data/seek-completion-build/core-s1-20261023-10/host")
V9_SCOPE = "tmp/data/delivery-20261026/core-no-load-reason-diagnosis-01/wire-execution-04"
V9_ACTIONS = {
    "diagnostic-wire-positive-20261027-01": (CORE09_ROOT, "wire-positive", "diagnostic-wire-positive-20261027-01"),
    "diagnostic-tail-20261027-01": (CORE09_ROOT, "tail-reentry", "eof-causal-diagnostic-20261027-01"),
    "repair-tail-20261027-01": (CORE10_ROOT, "tail-reentry", "eof-no-frame-green-20261027-01"),
}
CORE08_FREEZE = "C5-CORE-S1-LIFECYCLE-ADMISSION-DRAIN-20261026-V2"
CORE08_SCOPE = "tmp/data/delivery-20261026/core-no-load-reason-diagnosis-01/lifecycle-barrier-supplement-01"
GROUPS = ("wire-positive", "vo-roots", "lifecycle", "counters", "demux-cache", "tail-reentry")


GROUP_CASES = {
    "wire-positive": {
        *(f"{kind}_{repeat}_HACKS_{hacks}" for hacks in (0, 1)
          for kind in ("POINT", "SAME_POINT", "POINT_3_2") for repeat in ("FIRST", "SECOND")),
        "TYPED_NAN", "TYPED_POSITIVE_INFINITY", "TYPED_NEGATIVE_INFINITY",
        "INVALID_REJECTION_NO_ID_CONSUMPTION", "NEGATIVE_ZERO_CANONICAL", "SAME_URI_NEW_GENERATION",
        "SHORT_3_2_FIRST", "SHORT_3_2_SECOND", "EOF_LAST_FRAME_FIRST", "EOF_LAST_FRAME_SECOND",
        "AUDIO_ONLY_FIRST", "AUDIO_ONLY_SECOND", "NO_ACTIVE_LOAD", "ORDINARY_COMMAND_COMPATIBILITY",
        "WIRE_NAN_INFINITY_TYPED_INPUT_AND_MP_NOPTS_ACTUAL", "REPLY_BEFORE_SUBMIT_RETURN"},
    "vo-roots": {"OWNED_AF_NO_EARLY_SUCCESS", "OWNED_AR_NO_EARLY_SUCCESS",
        "RUNNING_B_SURVIVES_C_RESET_STICKY_FAILURE", "LEGACY_HINT_COMPATIBILITY_OBSERVATION",
        "QUEUED_B_SUPERSEDED_NO_C_FRAME_BORROW", "VO_A_QUEUED_BEFORE_RENDER_AND_DISCARD",
        "VO_C_OVERLAPPING_OLD_NEW_INCARNATION", "VO_D_RESET_BATCH_BEFORE_AFTER_FLAG_TAKE",
        "VO_E_STALE_WAKEUP_WRONG_GENERATION", "VO_F_HARDWARE_GPU_REAL_DISPLAY",
        "VO_G_HACKS_FALSE_ORIGINAL_SYNC_WAIT_BOUNDARY"},
    "lifecycle": {"ABORT_RUNNING_FRAME", "ABORT_RUNNING_RESET", "NONLAST_DESTROY_RUNNING_FRAME",
        "NONLAST_DESTROY_RUNNING_RESET", "ABORT_REGISTERED_BEFORE_CALLBACK_RETRIGGER",
        "ABORT_AFTER_CALLBACK_BEFORE_HANDSHAKE", "D03_DESTROY_BEFORE_HANDSHAKE_ZERO_SIDE_EFFECT", "D03_DESTROYED_CLIENT_RESULT_SCHEMA_RESERVATION_PROOF",
        "D03_ABORT_BEFORE_REGISTRATION_ORIGINAL_NO_EFFECT", "D03_RESERVED_REPLY_ABORT_LIST_ASAN_UAF",
        "NO_LOAD_ABORT_REGISTERED_BEFORE_CALLBACK", "NO_LOAD_ABORT_AFTER_CALLBACK_BEFORE_HANDSHAKE",
        "NO_LOAD_NONLAST_CLOSING_ZERO_SIDE_EFFECT", "NO_LOAD_CLIENT_DESTROYING_RESULT_SCHEMA",
        "LAST_STRONG_HANDLE_SHUTDOWN_INFLIGHT"},
    "counters": {"UINT64_CROSS_SIGNED_BOUNDARY", "OPERATION_MAX_ONCE_AND_ORDINARY_SURVIVES",
        "REVISION_MAX_ONCE_AND_ORDINARY_SURVIVES", "GENERATION_LIMIT_RELOAD_ORDINARY_SURVIVES",
        "INTERNAL_ID_EXHAUSTION", "ACTIVE_REVISION_EXHAUSTION_RETAINS_ROOT_AND_NONE_TERMINAL",
        "ACTIVE_LOAD_EXHAUSTION_RETAINS_OLD_ROOT", "PRIVATE_VO_FRAME_RESET_ID_EXHAUSTION"},
    "demux-cache": {"REAL_BACKWARD_TWO_OWNED_SEEKS", "REAL_CACHE_ENABLED_TWO_DIRECTION_SEEK_SEQUENCE",
        "REAL_SELECTED_EXTERNAL_AUDIO_DEMUX_SUCCESS", "DEMUX_RUNNING_NO_EARLY_SUCCESS_AND_BUSY", "DEMUX_RUNNING_ABORT_TOMBSTONE_RETIREMENT",
        "D01_CACHE_HIT_RESTART_WITH_CACHE_RESUME_QUEUED", "D01_FLUSH_QUEUED_KEEP_RUNNING",
        "D01_SAME_OWNER_OLD_INCARNATION_RUNNING", "D01_SELECTED_EXTERNAL_DEMUX_PARTIAL_FAILURE",
        "D01_INITIAL_BACKWARD_SEED_RECHECK_RESUME", "D01_ORDINARY_BACKWARD_NEXT_WINDOW_UNOWNED",
        "D01_RANGE_JOIN_TRACK_REFRESH_UNOWNED", "D01_NORMAL_CACHE_MAINTENANCE_FINITE"},
    "tail-reentry": {"CMD_LIST_REENTER_SEEK", "CMD_LIST_REENTER_LOAD", "CMD_LIST_REENTER_STOP",
        "SEALED_DETACHED_BEFORE_COMPLETE_NEXT_REQUEST", "TAIL_REFRESH_QUEUED_CURRENT_RESTART_THREE_BRANCHES",
        "TAIL_AO_UPDATE_PTS_RESET_FILTER_RECONFIG_FAILURE", "TAIL_UNLOAD_HOOK_ADMISSION_CLOSE",
        "TAIL_DEMUX_DECODE_OUTPUT_FAIL_STICKY", "TAIL_SEAL_STALE_VO_SNAPSHOT_ATOMICITY",
        "TAIL_EOF_WITHOUT_FRAME_FAILURE"},
}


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


OLD_BUILD_RECEIPT_SHA256 = "0fe5a4190b7fc075208d4cff735d55b6f126a52fee69ae8c1f11d4cd578b9164"
OLD_SOURCES_RECEIPT_SHA256 = "54da22346c0bc44f48567a667779e7d8109544a7431b0b6043409a8a22c18e49"
OLD_SOURCE_LOCK_SHA256 = "152839b4541cc844a0dfd696fae8f539964dbaad8ae65861196f0c39dc7f3690"
OLD_LIBRARY_SHA256 = "4f2c3fcafaa752244836b811b81143fe67e8b6e1b46b64b81981aff002044546"
OLD_COMMAND_SHA256 = "884754a76b69ef06ff066292e7e423bdf0418a957eb4c084088bae3f7096b18e"

TEST_REBIND_MODE = "LOAD_FIXTURE_START_ENTRY_TEST_REBIND_V1"
TEST_BUILD_LOCK = "tmp/data/delivery-20261025/core-s1-resume/test-before-load-fixture-fix-01/source-lock-v1.json"
TEST_BUILD_LOCK_SHA256 = "958d88670f3364e954ce18b47030d1500d598782ae9a4dbccb741ddd69e82cea"
TEST_LIBRARY_SHA256 = "53051bd8deca9ac102f861b1c21fbd3a2942d18956f88c4cdd27627ddf3ef130"
TEST_RECEIPT_SHA256 = "0fe3f0786a3ccf49e3dbef9f408f028013676d83ec5fa722da99958094872360"
TEST_SOURCES_SHA256 = "79f74196ee7109d0fad82c458738cd90dc70201207902ab3599e3aa6a8b69db6"
TEST_RECORD_PATHS = (
    "tmp/data/delivery-20261025/core-s1-resume/mpv_seek_completion_core_test.production-draft.c",
    "build_assets/mpv_seek_completion/run_core_behavior_tests.py",
)
AUDIO_TEST_LOCK_SHA256 = "14de66c18ddded44e773be5410f3e5449cccb1d5dc7c6124ae9d5fc2ac455bb9"
AUDIO_OLD_COMMAND_SHA256 = "79e5993fa575b8a407072332ca3a2ce8118581e5c6e5de71fe02eb88bea38b63"
AUDIO_NEW_COMMAND_SHA256 = "3f3f38454cbe0e2b0fecf9db8daeaa7bfb7b49fa31ebbd1cde255e91569569b1"
NO_LOAD_REBIND_MODE = "NO_LOAD_END_FILE_FIXTURE_TEST_REBIND_V1"
NO_LOAD_BUILD_LOCK = "tmp/data/delivery-20261026/core-no-load-diagnosis-01/test-before-no-load-fixture-fix-01/source-lock-v1.json"
NO_LOAD_BUILD_LOCK_SHA256 = "d36a869f0e21bd36c9029a4b117cd2a1619edf5094ea9e45cebed930a542ee9d"
NO_LOAD_LIBRARY_SHA256 = "d58ec9023b8f5db5be252f87a4986e412e768ee2174ccfd6c4dda0a79966b1f7"
NO_LOAD_RECEIPT_SHA256 = "94d114f35b7e7e0212e73212d26d68307e09a1369e3ca347923a7de6878c2176"
NO_LOAD_SOURCES_SHA256 = "d0c25989a571e25e8b5d8a8dbca3ade620d0c6f9ec843c945a32f0578992c739"
COUPLING_TEST_LOCK_SHA256 = "2f48db91ce6d87e07a09413834dd15dbda6276450cf0e5a0e107ae7a9da0faf4"
COUPLING_COMMAND_SHA256 = "c13551c009c3a9523b0bda9741ef50af887ba4fcd9500cdbf60de893ce845afc"
COUPLING_SCOPE = "C5-CORE-S1-NO-LOAD-COUPLING-SCOPE-20261026-V1"


def typed_json(value):
    # JSON 序列化保留 bool/int/float 区别，并保留数组顺序。
    return json.dumps(value, sort_keys=True, ensure_ascii=False, allow_nan=False)


def _test_rebind_profile(mode):
    # 只选择两个已冻结身份，不接受任意父锁或产物映射。
    if mode == NO_LOAD_REBIND_MODE:
        return {
            "mode": NO_LOAD_REBIND_MODE, "buildSourceLock": NO_LOAD_BUILD_LOCK,
            "buildSourceLockSha256": NO_LOAD_BUILD_LOCK_SHA256,
            "librarySha256": NO_LOAD_LIBRARY_SHA256, "buildReceiptSha256": NO_LOAD_RECEIPT_SHA256,
            "sourcesReceiptSha256": NO_LOAD_SOURCES_SHA256,
            "supplementReference": "C4-CORE06-NO-LOAD-END-FILE-FIXTURE-TEST-REBIND-20261026-V1",
        }
    require(mode == TEST_REBIND_MODE, "未知测试重绑模式")
    return {
        "mode": TEST_REBIND_MODE, "buildSourceLock": TEST_BUILD_LOCK,
        "buildSourceLockSha256": TEST_BUILD_LOCK_SHA256,
        "librarySha256": TEST_LIBRARY_SHA256, "buildReceiptSha256": TEST_RECEIPT_SHA256,
        "sourcesReceiptSha256": TEST_SOURCES_SHA256,
        "supplementReference": "C4-CORE06-LOAD-FIXTURE-TEST-REBIND-20261025-V1",
    }


def validated_test_rebind(lock, go, current_sha256):
    meta = _test_rebind_profile(lock["testOnlyRebind"]["mode"])
    require(typed_json(lock["testOnlyRebind"]) == typed_json(meta), "测试重绑元数据不符")
    current_path = ASSETS / "source-lock-v1.json"
    no_links(current_path)
    require(digest(current_path) == current_sha256 == go["sourceLockSha256"] and
            typed_json(read_json(current_path)) == typed_json(lock), "当前测试锁或 GO 身份不符")
    require(go["testOnlyRebindMode"] == meta["mode"] and
            go["buildSourceLock"] == meta["buildSourceLock"] and
            go["buildSourceLockSha256"] == meta["buildSourceLockSha256"] and
            go["buildReceipt"] == ("logs/build-receipt-audio-handshake-v1.json"
                                    if meta["mode"] == NO_LOAD_REBIND_MODE
                                    else "logs/build-receipt-negative-zero-v1.json") and
            go["buildReceiptSha256"] == meta["buildReceiptSha256"] and
            go["sourcesReceiptSha256"] == meta["sourcesReceiptSha256"] and
            go["librarySha256"] == meta["librarySha256"], "不接受其它测试重绑链")
    old_path = PROJECT / meta["buildSourceLock"]
    no_links(old_path)
    require(digest(old_path) == meta["buildSourceLockSha256"], "旧构建锁不是固定原件")
    old = read_json(old_path)
    require("testOnlyRebind" not in old, "禁止叠加测试重绑")
    candidate = json.loads(typed_json(lock))
    del candidate["testOnlyRebind"]
    rows, originals = candidate["productionInputs"], old["productionInputs"]
    require(type(rows) is list and len(rows) == len(originals), "测试记录集合改变")
    seen = []
    for index, (row, original) in enumerate(zip(rows, originals)):
        require(type(row) is dict and row.keys() == original.keys() and
                typed_json(row["path"]) == typed_json(original["path"]), "测试记录路径、字段或顺序改变")
        if row["path"] in TEST_RECORD_PATHS:
            require(set(row) == {"path", "bytes", "sha256"} and type(row["bytes"]) is int and
                    row["bytes"] > 0 and type(row["sha256"]) is str and
                    re.fullmatch(r"[0-9a-f]{64}", row["sha256"]), "测试记录类型不符")
            path = PROJECT / row["path"]
            no_links(path)
            require(path.stat().st_size == row["bytes"] and digest(path) == row["sha256"],
                    "测试记录与实际文件不符")
            require(go["testSourceSha256" if row["path"] == TEST_RECORD_PATHS[0]
                       else "runnerSha256"] == row["sha256"], "GO 未绑定当前测试文件")
            seen.append(row["path"])
            rows[index] = original
    require(len(seen) == 2 and set(seen) == set(TEST_RECORD_PATHS) and
            typed_json(candidate) == typed_json(old), "测试重绑含额外运行时或类型差分")
    return old


def load_core08_controller(path):
    spec = importlib.util.spec_from_file_location("core08_root_contract", path)
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


def validated_core08_receipt(root, lock, go, lock_sha256):
    require(go['supplementReference'] == CORE08_FREEZE, '08行为Go补充冻结不符')
    require(root == CORE08_ROOT and lock["ownedRoots"]["wsl"] == str(CORE08_ROOT) and
            lock["ownedRoots"]["windows"] ==
            "E:/Qin/ai/redroid_player/tmp/data/seek-completion-build/core-s1-20261023-08/host" and
            lock["heavyExecution"]["goRecordFields"]["ownedRoot"] == str(CORE08_ROOT), "08根映射不符")
    require("testOnlyRebind" not in lock and not any(key in go for key in
            ("testOnlyRebind", "testOnlyRebindMode", "buildSourceLock", "buildSourceLockSha256")),
            "08普通构建拒绝测试重绑")
    require(go["buildReceipt"] == "logs/build-receipt-v1.json" and
            go["buildBinding"] == CORE08_SCOPE + "/build-binding-v1.json" and
            go["sourceLockSha256"] == lock_sha256, "08只接受固定普通receipt及Root binding")
    controller_path = PROJECT / (CORE08_SCOPE + "/root_execute_step.py")
    supervisor_path = PROJECT / (CORE08_SCOPE + "/root_owned_action.py")
    for path, path_field, sha_field in ((controller_path, "controllerPath", "controllerSha256"),
                                       (supervisor_path, "supervisorPath", "supervisorSha256")):
        no_links(path)
        require(go[path_field] == path.relative_to(PROJECT).as_posix() and path.is_file() and
                digest(path) == go[sha_field], "08控制脚本路径或实际摘要不符")
    controller = load_core08_controller(controller_path)
    require(controller.PROJECT == PROJECT and controller.ROOT == root, "08控制器项目或根不符")
    receipt, library = controller.validate_completed_build(PROJECT / go["buildBinding"], go["buildBindingSha256"])
    require(digest(PROJECT / "build_assets/mpv_seek_completion/source-lock-v1.json") == lock_sha256 and
            digest(root / "logs/build-receipt-v1.json") == go["buildReceiptSha256"] and
            digest(root / "logs/materialized-sources-v1.json") == go["sourcesReceiptSha256"] and
            digest(library) == go["librarySha256"], "08实际锁/来源/receipt/SO与行为Go不符")
    return receipt, library


def validated_v9_receipt(root, lock, go, lock_sha256, args):
    require(args.action_id in V9_ACTIONS and
            V9_ACTIONS[args.action_id] == (root, args.group, args.run_id),
            "V9动作、固定根、组或runId不符")
    require(args.action_deadline_monotonic is not None and
            math.isfinite(args.action_deadline_monotonic) and
            0 < args.action_deadline_monotonic - time.monotonic() <= 100,
            "V9缺原动作的有限单调期限")
    require("testOnlyRebind" not in lock and not any(key in go for key in
            ("testOnlyRebind", "testOnlyRebindMode", "buildSourceLock", "buildSourceLockSha256")),
            "V9普通锁禁止测试重绑")
    require(args.source.absolute() == PROJECT / "github/mpv-android/app/src/test/cpp/mpv_seek_completion_core_test.c",
            "V9只接受正式C源")
    controller_path = PROJECT / (V9_SCOPE + "/controller-v4/root_execute_step.py")
    no_links(controller_path)
    require(go["controllerPath"] == controller_path.relative_to(PROJECT).as_posix() and
            digest(controller_path) == go["controllerSha256"], "V9 controller身份不符")
    controller = load_core08_controller(controller_path)
    require(controller.PROJECT == PROJECT, "V9 controller项目不符")
    checked_go, checked_sha, checked_lock = controller.validate_go(args.go, args.action_id)
    require(checked_go == go and checked_sha == digest(args.go) and checked_lock == lock and
            checked_go["sourceLockSha256"] == lock_sha256, "V9准入期间GO或锁变化")
    spec = controller.ACTIONS[args.action_id]
    require(spec["action"] == "behavior" and spec["seconds"] == 100 and
            spec["ownedRoot"] == str(root), "V9行为动作预算或根不符")
    ready_path = controller.action_output(args.action_id) / "supervisor-ready-v1.json"
    no_links(ready_path)
    ready = read_json(ready_path)
    controller.ready_identity(ready, go, checked_sha)
    require(args.action_deadline_monotonic == ready["monotonicDeadline"] and
            ready["linuxBootId"] == Path("/proc/sys/kernel/random/boot_id").read_text().strip() and
            ready["supervisor"]["pid"] == os.getppid(), "V9期限、boot或监督父进程不符")
    # 复用已独审的普通构建来源闭包；行为结果此时尚不存在。
    controller.artifact_records(go, dict(spec, action="build"))
    for path_key, sha_key in (("prepareReceipt", "prepareReceiptSha256"),
                              ("sourcesReceipt", "sourcesReceiptSha256"),
                              ("buildReceipt", "buildReceiptSha256"), ("library", "librarySha256")):
        path = root / go[path_key]
        no_links(path)
        require(digest(path) == go[sha_key], "V9行为GO产物身份不符")
    require(time.monotonic() < args.action_deadline_monotonic, "V9前验已超原动作期限")
    return read_json(root / "logs/build-receipt-v1.json"), root / "prefix/lib/libmpv.so.2.5.0"


def validated_build_receipt(root, lock, go, lock_sha256):
    require(root in (CORE06_ROOT, CORE08_ROOT), "拒绝任意owned根")
    if root == CORE08_ROOT:
        return validated_core08_receipt(root, lock, go, lock_sha256)
    rebound = "testOnlyRebind" in lock
    rebind_mode = None
    if rebound:
        rebind_mode = lock["testOnlyRebind"]["mode"]
        lock = validated_test_rebind(lock, go, lock_sha256)
        lock_sha256 = _test_rebind_profile(rebind_mode)["buildSourceLockSha256"]
    else:
        require("testOnlyRebindMode" not in go and "buildSourceLock" not in go and
                "buildSourceLockSha256" not in go, "测试重绑缺当前测试锁")
    # 只接受四个固定名字；不找最新记录，也不让 GO 注入任意路径。
    selected = go["buildReceipt"]
    require(selected in ("logs/build-receipt-v1.json", "logs/build-receipt-negative-zero-v1.json",
                         "logs/build-receipt-audio-handshake-v1.json",
                         "logs/build-receipt-no-load-coupling-v1.json"),
            "只准原始或三个固定补修 receipt")
    receipt_path = root / selected
    no_links(receipt_path)
    require(digest(receipt_path) == go["buildReceiptSha256"], "build receipt 实际摘要不符")
    receipt = read_json(receipt_path)
    library = Path(receipt["library"])
    no_links(library)
    require(receipt["status"] == "BUILT_LINKED_BEHAVIOR_NOT_RUN"
            and receipt["freezeReference"] == lock["freezeReference"]
            and library.resolve().is_relative_to(root / "prefix/lib")
            and library.is_file() and digest(library) == receipt["librarySha256"]
            and go["librarySha256"] == receipt["librarySha256"], "缺真实本轮库来源")
    if selected == "logs/build-receipt-v1.json":
        require(go["buildReceiptSha256"] == OLD_BUILD_RECEIPT_SHA256 and
                receipt["librarySha256"] == OLD_LIBRARY_SHA256, "原 receipt 不能为新库背书")
        return receipt, library
    if selected == "logs/build-receipt-no-load-coupling-v1.json":
        require(not rebound, "coupling 新生产构建禁止测试重绑")
        return validated_coupling_receipt(root, lock, go, lock_sha256, receipt, library)
    if selected == "logs/build-receipt-audio-handshake-v1.json":
        require(not rebound or rebind_mode == NO_LOAD_REBIND_MODE,
                "audio 只允许已验证的新固定测试重绑")
        return validated_audio_receipt(root, lock, go, lock_sha256, receipt, library, rebind_mode)
    return _validated_negative_zero_chain(root, lock, go, lock_sha256, receipt, library,
                                          rebound, root / "src/mpv/player/command.c")


def _validated_negative_zero_chain(root, lock, go, lock_sha256, receipt, library,
                                   rebound, command):
    # audio 父链传入固定归档 command；旧入口仍验证当前 command。
    sources_path = root / "logs/materialized-sources-negative-zero-v1.json"
    old_sources_path = root / "logs/materialized-sources-v1.json"
    old_build_path = root / "logs/build-receipt-v1.json"
    archive = root / "logs/negative-zero-before-repair-01"
    old_library_path = archive / "libmpv.so.2.5.0"
    old_lock_path = archive / "source-lock-v1.json"
    for path in (sources_path, old_sources_path, old_build_path, old_library_path, old_lock_path):
        no_links(path)
    require(receipt["sourceLockSha256"] == lock_sha256 ==
            go["buildSourceLockSha256" if rebound else "sourceLockSha256"] and
            receipt["patchSha256"] == next(item["sha256"] for item in lock["patches"]
                                           if item["path"] == "build_assets/mpv_seek_completion/seek-completion-v1.patch") and
            receipt["sourcesReceipt"] == str(sources_path) and
            digest(sources_path) == receipt["sourcesReceiptSha256"], "新 receipt 未绑定实际新锁、补丁或固定新来源")
    if rebound:
        require(str(library) == str(root / "prefix/lib/libmpv.so.2.5.0") and
                receipt["sourcesReceiptSha256"] == TEST_SOURCES_SHA256 and
                sources_path.is_file() and digest(sources_path) == TEST_SOURCES_SHA256,
                "测试重绑必须复用固定5305/0fe3/79f7产物")
    require(receipt["parentBuildReceiptSha256"] == OLD_BUILD_RECEIPT_SHA256 == digest(old_build_path) and
            receipt["parentLibrarySha256"] == OLD_LIBRARY_SHA256 == digest(old_library_path) and
            receipt["parentLibraryArchive"] == str(old_library_path) and
            receipt["parentSourceLockSha256"] == OLD_SOURCE_LOCK_SHA256 == digest(old_lock_path) and
            receipt["librarySha256"] != OLD_LIBRARY_SHA256, "负零补修父 receipt、原库归档或原锁身份不符")
    require(go["parentSourcesReceiptSha256"] == OLD_SOURCES_RECEIPT_SHA256 == digest(old_sources_path),
            "父来源 receipt 不是原真实构建来源")
    sources = read_json(sources_path)
    old_sources = read_json(old_sources_path)
    old_build = read_json(old_build_path)
    old_lock = read_json(old_lock_path)
    require(old_build["status"] == "BUILT_LINKED_BEHAVIOR_NOT_RUN" and
            old_build["librarySha256"] == OLD_LIBRARY_SHA256 and
            old_build["sourcesReceipt"] == str(old_sources_path) and
            old_lock["patches"] == old_sources["patches"] and
            sources["status"] == "MATERIALIZED_PATCHED_NOT_BUILT" and
            sources["freezeReference"] == old_sources["freezeReference"] == lock["freezeReference"] and
            sources["parentSourcesReceiptSha256"] == OLD_SOURCES_RECEIPT_SHA256 and
            sources["changedPaths"] == ["mpv/player/command.c"] and
            sources["patches"] == lock["patches"], "负零补修来源父链或唯一差分声明不符")
    before, after = old_sources["sources"], sources["sources"]
    require(before.keys() == after.keys(), "补修改变来源集合")
    for name in before:
        if name != "mpv":
            require(before[name] == after[name], "补修来源改变六依赖")
    require(before["mpv"]["commit"] == after["mpv"]["commit"] == lock["mpv"]["commit"] and
            after["mpv"]["patches"] == lock["patches"], "补修改变固定 mpv 提交或补丁映射")
    previous = {item["path"]: item for item in before["mpv"]["entries"]}
    current = {item["path"]: item for item in after["mpv"]["entries"]}
    require(len(previous) == len(before["mpv"]["entries"]) and
            len(current) == len(after["mpv"]["entries"]) and previous.keys() == current.keys(),
            "补修 mpv 清单路径重复或增减")
    changed = [name for name in previous if previous[name] != current[name]]
    require(changed == ["player/command.c"], "补修有额外 mpv 源码变化")
    original, repaired = previous[changed[0]], current[changed[0]]
    require(original["sha256"] == OLD_COMMAND_SHA256 and
            all(original[key] == repaired[key] for key in ("path", "type", "mode")) and
            original["type"] == "file" and repaired["sha256"] != original["sha256"],
            "补修 command 原摘要、类型、模式或差分不符")
    no_links(command)
    require(command.stat().st_size == repaired["bytes"] and digest(command) == repaired["sha256"],
            "实际补修 command 与新来源 receipt 不同")
    return receipt, library


def validated_audio_receipt(root, lock, go, lock_sha256, receipt, library, rebind_mode=None,
                            coupling_parent=False):
    require(rebind_mode in (None, NO_LOAD_REBIND_MODE), "audio 测试重绑模式不符")
    require(not coupling_parent or rebind_mode is None, "coupling 父库禁止测试重绑")
    archive = root / "logs/audio-handshake-before-repair-01"
    sources_path = root / "logs/materialized-sources-audio-handshake-v1.json"
    parent_build_path = root / "logs/build-receipt-negative-zero-v1.json"
    parent_sources_path = root / "logs/materialized-sources-negative-zero-v1.json"
    parent_lock_path = archive / "source-lock-v1.json"
    test_lock_path = archive / "current-test-source-lock-v1.json"
    parent_library = archive / "libmpv.so.2.5.0"
    parent_command = archive / "sources/player/command.c"
    identities = ((parent_build_path, TEST_RECEIPT_SHA256),
                  (parent_sources_path, TEST_SOURCES_SHA256),
                  (archive / "build-receipt-v1.json", TEST_RECEIPT_SHA256),
                  (archive / "materialized-sources-v1.json", TEST_SOURCES_SHA256),
                  (parent_lock_path, TEST_BUILD_LOCK_SHA256),
                  (test_lock_path, AUDIO_TEST_LOCK_SHA256),
                  (parent_library, TEST_LIBRARY_SHA256),
                  (parent_command, AUDIO_OLD_COMMAND_SHA256))
    for path, expected in identities:
        no_links(path)
        require(path.is_file() and digest(path) == expected, "audio 固定父归档身份不符：" + str(path))
    no_links(sources_path)
    expected_library = root / ("logs/no-load-coupling-before-repair-01/libmpv.so.2.5.0"
                               if coupling_parent else "prefix/lib/libmpv.so.2.5.0")
    require(str(library) == str(expected_library) and
            receipt["librarySha256"] != TEST_LIBRARY_SHA256 and
            receipt["sourceLockSha256"] == lock_sha256 ==
            go["buildSourceLockSha256" if rebind_mode == NO_LOAD_REBIND_MODE else "sourceLockSha256"] and
            receipt["patchSha256"] == next(item["sha256"] for item in lock["patches"]
                                           if item["path"] == "build_assets/mpv_seek_completion/seek-completion-v1.patch") and
            receipt["sourcesReceipt"] == str(sources_path) and
            digest(sources_path) == receipt["sourcesReceiptSha256"] == go["sourcesReceiptSha256"] and
            receipt["parentBuildReceiptSha256"] == TEST_RECEIPT_SHA256 and
            receipt["parentSourcesReceiptSha256"] == go["parentSourcesReceiptSha256"] == TEST_SOURCES_SHA256 and
            receipt["parentSourceLockSha256"] == TEST_BUILD_LOCK_SHA256 and
            receipt["parentCurrentTestLockSha256"] == AUDIO_TEST_LOCK_SHA256 and
            receipt["parentCurrentTestLockArchive"] == str(test_lock_path) and
            receipt["parentLibrarySha256"] == TEST_LIBRARY_SHA256 and
            receipt["parentLibraryArchive"] == str(parent_library), "audio 新构建或双父锁来源不符")
    parent_lock = read_json(parent_lock_path)
    require("testOnlyRebind" not in parent_lock and "testOnlyRebind" not in lock,
            "audio 构建必须使用正常单锁来源")
    parent_build = read_json(parent_build_path)
    require(parent_build["status"] == "BUILT_LINKED_BEHAVIOR_NOT_RUN" and
            parent_build["freezeReference"] == lock["freezeReference"] and
            parent_build["library"] == str(root / "prefix/lib/libmpv.so.2.5.0") and
            parent_build["librarySha256"] == TEST_LIBRARY_SHA256,
            "audio 父构建不能借当前 prefix 冒充5305")
    # 父 prefix 已复用，只用归档真实字节验证父库和父 command；继续核更早负零完整链。
    parent_go = {"sourceLockSha256": TEST_BUILD_LOCK_SHA256,
                 "parentSourcesReceiptSha256": OLD_SOURCES_RECEIPT_SHA256}
    _validated_negative_zero_chain(root, parent_lock, parent_go, TEST_BUILD_LOCK_SHA256,
                                   parent_build, parent_library, False, parent_command)
    sources, parent = read_json(sources_path), read_json(parent_sources_path)
    require(sources["status"] == "MATERIALIZED_PATCHED_NOT_BUILT" and
            sources["freezeReference"] == lock["freezeReference"] and
            sources["sourceLockSha256"] == lock_sha256 and
            sources["parentBuildReceiptSha256"] == TEST_RECEIPT_SHA256 and
            sources["parentSourcesReceiptSha256"] == TEST_SOURCES_SHA256 and
            sources["parentSourceLockSha256"] == TEST_BUILD_LOCK_SHA256 and
            sources["parentCurrentTestLockSha256"] == AUDIO_TEST_LOCK_SHA256 and
            sources["changedPaths"] == ["mpv/player/command.c"] and
            sources["patches"] == lock["patches"], "audio 新来源声明或父链不符")
    before, after = parent["sources"], sources["sources"]
    require(before.keys() == after.keys(), "audio 改变来源集合")
    for name in before:
        if name != "mpv":
            require(typed_json(before[name]) == typed_json(after[name]), "audio 改变六依赖来源")
    require(before["mpv"]["commit"] == after["mpv"]["commit"] == lock["mpv"]["commit"] and
            after["mpv"]["patches"] == lock["patches"], "audio 改变 mpv 提交或补丁映射")
    previous = {item["path"]: item for item in before["mpv"]["entries"]}
    current = {item["path"]: item for item in after["mpv"]["entries"]}
    require(len(previous) == len(before["mpv"]["entries"]) and
            len(current) == len(after["mpv"]["entries"]) and previous.keys() == current.keys() and
            [name for name in previous if typed_json(previous[name]) != typed_json(current[name])] ==
            ["player/command.c"], "audio 存在额外源码差分或重复路径")
    original, repaired = previous["player/command.c"], current["player/command.c"]
    require(original["sha256"] == AUDIO_OLD_COMMAND_SHA256 and
            repaired["sha256"] == AUDIO_NEW_COMMAND_SHA256 and original["type"] == "file" and
            original.keys() == repaired.keys() and
            all(typed_json(original[key]) == typed_json(repaired[key])
                for key in original if key not in ("bytes", "sha256")), "audio command 差分不符")
    command = root / ("logs/no-load-coupling-before-repair-01/sources/player/command.c"
                      if coupling_parent else "src/mpv/player/command.c")
    no_links(command)
    require(command.stat().st_size == repaired["bytes"] and digest(command) == AUDIO_NEW_COMMAND_SHA256,
            "audio 实际新 command 与来源不符")
    return receipt, library


def validated_coupling_receipt(root, lock, go, lock_sha256, receipt, library):
    archive = root / "logs/no-load-coupling-before-repair-01"
    parent_build_path = root / "logs/build-receipt-audio-handshake-v1.json"
    parent_sources_path = root / "logs/materialized-sources-audio-handshake-v1.json"
    parent_lock_path = archive / "source-lock-v1.json"
    test_lock_path = archive / "current-test-source-lock-v1.json"
    parent_library = archive / "libmpv.so.2.5.0"
    parent_command = archive / "sources/player/command.c"
    sources_path = root / "logs/materialized-sources-no-load-coupling-v1.json"
    for path, expected in ((parent_build_path, NO_LOAD_RECEIPT_SHA256),
                           (parent_sources_path, NO_LOAD_SOURCES_SHA256),
                           (archive / "build-receipt-v1.json", NO_LOAD_RECEIPT_SHA256),
                           (archive / "materialized-sources-v1.json", NO_LOAD_SOURCES_SHA256),
                           (parent_lock_path, NO_LOAD_BUILD_LOCK_SHA256),
                           (test_lock_path, COUPLING_TEST_LOCK_SHA256),
                           (parent_library, NO_LOAD_LIBRARY_SHA256),
                           (parent_command, AUDIO_NEW_COMMAND_SHA256)):
        no_links(path)
        require(path.is_file() and digest(path) == expected, "coupling 固定父归档身份不符：" + str(path))
    no_links(sources_path)
    require("testOnlyRebind" not in lock and
            receipt["supplementReference"] == COUPLING_SCOPE == lock["noLoadCouplingRepair"]["supplementReference"] and
            receipt["sourceLockSha256"] == lock_sha256 == go["sourceLockSha256"] and
            receipt["patchSha256"] == next(row["sha256"] for row in lock["patches"]
                                           if row["path"] == "build_assets/mpv_seek_completion/seek-completion-v1.patch") and
            str(library) == str(root / "prefix/lib/libmpv.so.2.5.0") and
            receipt["librarySha256"] != NO_LOAD_LIBRARY_SHA256 and
            receipt["sourcesReceipt"] == str(sources_path) and
            digest(sources_path) == receipt["sourcesReceiptSha256"] == go["sourcesReceiptSha256"] and
            receipt["parentBuildReceiptSha256"] == NO_LOAD_RECEIPT_SHA256 and
            receipt["parentSourcesReceiptSha256"] == go["parentSourcesReceiptSha256"] == NO_LOAD_SOURCES_SHA256 and
            receipt["parentSourceLockSha256"] == NO_LOAD_BUILD_LOCK_SHA256 and
            receipt["parentCurrentTestLockSha256"] == COUPLING_TEST_LOCK_SHA256 and
            receipt["parentCurrentTestLockArchive"] == str(test_lock_path) and
            receipt["parentLibrarySha256"] == NO_LOAD_LIBRARY_SHA256 and
            receipt["parentLibraryArchive"] == str(parent_library), "coupling 新构建或父锁来源不符")
    parent_lock, parent_build = read_json(parent_lock_path), read_json(parent_build_path)
    require(parent_build["status"] == "BUILT_LINKED_BEHAVIOR_NOT_RUN" and
            parent_build["freezeReference"] == lock["freezeReference"] and
            parent_build["library"] == str(root / "prefix/lib/libmpv.so.2.5.0") and
            parent_build["librarySha256"] == NO_LOAD_LIBRARY_SHA256,
            "coupling 父构建不是原d58")
    # 只构造固定父证明，不覆盖当前Go；父库及command必须取具名归档。
    parent_go = {"sourceLockSha256": NO_LOAD_BUILD_LOCK_SHA256,
                 "sourcesReceiptSha256": NO_LOAD_SOURCES_SHA256,
                 "parentSourcesReceiptSha256": TEST_SOURCES_SHA256}
    validated_audio_receipt(root, parent_lock, parent_go, NO_LOAD_BUILD_LOCK_SHA256,
                            parent_build, parent_library, coupling_parent=True)
    sources, parent = read_json(sources_path), read_json(parent_sources_path)
    require(sources["status"] == "MATERIALIZED_PATCHED_NOT_BUILT" and
            sources["freezeReference"] == lock["freezeReference"] and
            sources["sourceLockSha256"] == lock_sha256 and
            sources["parentBuildReceiptSha256"] == NO_LOAD_RECEIPT_SHA256 and
            sources["parentSourcesReceiptSha256"] == NO_LOAD_SOURCES_SHA256 and
            sources["parentSourceLockSha256"] == NO_LOAD_BUILD_LOCK_SHA256 and
            sources["parentCurrentTestLockSha256"] == COUPLING_TEST_LOCK_SHA256 and
            sources["changedPaths"] == ["mpv/player/command.c"] and
            sources["patches"] == lock["patches"], "coupling 新来源声明或父链不符")
    before, after = parent["sources"], sources["sources"]
    require(before.keys() == after.keys(), "coupling 改变来源集合")
    for name in before:
        if name != "mpv":
            require(typed_json(before[name]) == typed_json(after[name]), "coupling 改变六依赖来源")
    require(before["mpv"]["commit"] == after["mpv"]["commit"] == lock["mpv"]["commit"] and
            after["mpv"]["patches"] == lock["patches"], "coupling 改变mpv提交或补丁映射")
    previous = {row["path"]: row for row in before["mpv"]["entries"]}
    current = {row["path"]: row for row in after["mpv"]["entries"]}
    require(len(previous) == len(before["mpv"]["entries"]) and
            len(current) == len(after["mpv"]["entries"]) and previous.keys() == current.keys() and
            [name for name in previous if typed_json(previous[name]) != typed_json(current[name])] ==
            ["player/command.c"], "coupling 存在额外源码差分或重复路径")
    original, repaired = previous["player/command.c"], current["player/command.c"]
    require(original["sha256"] == AUDIO_NEW_COMMAND_SHA256 and repaired["sha256"] == COUPLING_COMMAND_SHA256 and
            original["type"] == "file" and original.keys() == repaired.keys() and
            all(typed_json(original[key]) == typed_json(repaired[key]) for key in original
                if key not in ("bytes", "sha256")), "coupling command差分不符")
    command = root / "src/mpv/player/command.c"
    no_links(command)
    require(command.stat().st_size == repaired["bytes"] and digest(command) == COUPLING_COMMAND_SHA256,
            "coupling 实际新command与来源不符")
    return receipt, library


def write_test_build_identities(output, lock, receipt, go, root, source, library):
    # 本次重绑才增加双锁诊断；原合法 receipt 不要求新增来源摘要字段。
    if "testOnlyRebind" not in lock:
        return
    write_new(output / "test-build-identities.json", {
        "currentTestSourceLockSha256": digest(ASSETS / "source-lock-v1.json"),
        "buildSourceLockSha256": receipt["sourceLockSha256"],
        "testSourceSha256": digest(source), "runnerSha256": digest(Path(__file__)),
        "buildReceiptSha256": digest(root / go["buildReceipt"]),
        "sourcesReceiptSha256": receipt["sourcesReceiptSha256"],
        "librarySha256": digest(library)})


def recovery_failure(lines, exit_code):
    """只分类原始恢复日志；保留exitCode，不把回复窗UNKNOWN解释成生产故障。"""
    kinds = {'REPLY_WINDOW_EXPIRED_UNKNOWN', 'TRANSPORT_ERROR', 'WIRE_SCHEMA_OR_FIELD_FAILURE',
             'RECOVERY_BUSY_CANDIDATE', 'UNEXPECTED_NONBUSY_TERMINAL'}
    stage = None
    for index, line in enumerate(lines, 1):
        if line.startswith('RECOVERY_STATUS '):
            match = re.search(r'\bstatus=([A-Z_]+)\b', line)
            if match and match.group(1) in kinds:
                return {'type': match.group(1), 'line': index, 'raw': line, 'inferredFromStage': False}
        if line.startswith('RECOVERY_STAGE '):
            match = re.search(r'\bphase=([A-Z_]+)\b', line)
            if match:
                phase = match.group(1)
                if phase in ('WIRE_VALIDATE_BEGIN', 'UNIQUE_REPLY_BEGIN', 'BUSY_FIELDS_BEGIN', 'SUCCESS_FIELDS_BEGIN'):
                    stage = {'type': 'WIRE_SCHEMA_OR_FIELD_FAILURE', 'line': index,
                             'raw': line, 'inferredFromStage': True}
                elif phase in ('WIRE_VALIDATE_END', 'UNIQUE_REPLY_END', 'BUSY_FIELDS_END', 'SUCCESS_FIELDS_END'):
                    stage = None
    return stage if exit_code == 1 else None

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("action", choices=("inspect", "run"))
    parser.add_argument("--go", type=Path)
    parser.add_argument("--run-id")
    parser.add_argument("--action-id", choices=tuple(V9_ACTIONS))
    parser.add_argument("--action-deadline-monotonic", type=float)
    parser.add_argument("--source", type=Path, default=CANDIDATE)
    parser.add_argument("--group", choices=GROUPS, required=True)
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
    require(root in (CORE06_ROOT, CORE08_ROOT, CORE09_ROOT, CORE10_ROOT), "生产测试只接受固定owned映射")
    no_links(root)
    require(root.resolve() == root and root.is_dir(), "Host owned 根不匹配")
    no_links(args.go)
    go_sha256 = digest(args.go)
    go = read_json(args.go)
    require(digest(args.go) == go_sha256, "读取行为Go期间变化")
    require(go["status"] == "GO_CORE_S1_TESTS" and go["ownedRoot"] == str(root)
            and go["freezeReference"] == lock["freezeReference"]
            and go["allowedActions"] == ["compile-core-test", "run-core-test"]
            and go["testSourceSha256"] == digest(source)
            and go["runnerSha256"] == digest(Path(__file__))
            and go["sourceLockSha256"] == digest(ASSETS / "source-lock-v1.json")
            and go["runId"] == args.run_id and go["testGroup"] == args.group, "执行交接范围或候选身份不匹配")
    expiry = datetime.fromisoformat(go["expiresUtc"].replace("Z", "+00:00"))
    require(expiry.tzinfo is not None and datetime.now(timezone.utc) < expiry, "执行交接已过期")
    if root in (CORE09_ROOT, CORE10_ROOT):
        receipt, library = validated_v9_receipt(
            root, lock, go, digest(ASSETS / "source-lock-v1.json"), args)
    else:
        require(args.action_id is None and args.action_deadline_monotonic is None,
                "历史根不得借用V9动作或期限")
        receipt, library = validated_build_receipt(
            root, lock, go, digest(ASSETS / "source-lock-v1.json"))
    tests = root / "tests"
    no_links(tests)
    tests.mkdir(exist_ok=True)
    output = tests / args.run_id
    output.mkdir(exist_ok=False)
    deadline = (args.action_deadline_monotonic if root in (CORE09_ROOT, CORE10_ROOT)
                else time.monotonic() + 100)
    env = dict(os.environ, LD_LIBRARY_PATH=str(root / "prefix/lib"), LC_ALL="C")
    # 不继承任意旧 gate，harness 自建唯一 socket；不读取用户 mpv 配置。
    env.pop("NASPLAYER_SEEK_TEST_DEMUX_FD", None)
    env.pop("NASPLAYER_SEEK_TEST_VO_FD", None)
    env.pop("NASPLAYER_SEEK_TEST_CORE_FD", None)
    env.pop("NASPLAYER_SEEK_TEST_COUNTERS", None)
    env.pop("NASPLAYER_SEEK_TEST_DEFER_OWNED", None)

    try:
        no_links(output)
        require(output.resolve().parent == tests.resolve() and output.resolve().is_relative_to(root),
                "测试输出越出 owned 边界")
        temporary = output / "tmp"
        temporary.mkdir(exist_ok=False)
        no_links(temporary)
        require(temporary.resolve().parent == output.resolve(), "临时目录越出 owned 输出")
        for key in ("TMPDIR", "TMP", "TEMP"):
            env[key] = str(temporary)
        write_new(output / "child-environment.json", {
            "source": "EXACT_ENV_MAPPING_PASSED_TO_RUN", "group": args.group,
            "commands": ["compile", "behavior"],
            "environment": {key: env[key] for key in
                            ("TMPDIR", "TMP", "TEMP", "LD_LIBRARY_PATH", "LC_ALL")}})
        write_test_build_identities(output, lock, receipt, go, root, source, library)
        fixture = output / "fixture.y4m"
        with fixture.open("xb") as stream:
            stream.write(b"YUV4MPEG2 W64 H64 F10:1 Ip A1:1 C420jpeg\n")
            for frame in range(80):
                stream.write(b"FRAME\n" + bytes([16 + frame % 200]) * 4096 + bytes([128]) * 2048)
        # 仅有合法 Y4M 头、无 FRAME 的受控文件，真实探测无帧 EOF 可达性。
        with (output / "fixture.y4m.empty.y4m").open("xb") as stream:
            stream.write(b"YUV4MPEG2 W64 H64 F10:1 Ip A1:1 C420jpeg\n")
        short_fixture = output / "short.y4m"
        with short_fixture.open("xb") as stream:
            stream.write(b"YUV4MPEG2 W64 H64 F10:1 Ip A1:1 C420jpeg\n")
            for frame in range(32):
                stream.write(b"FRAME\n" + bytes([16 + frame]) * 4096 + bytes([128]) * 2048)
        # 无视频对照使用标准 PCM WAV，字节由当前 runner 明确生成。
        import struct
        audio_fixture = output / "audio.wav"
        with audio_fixture.open("xb") as stream:
            size = 8000 * 8 * 2
            stream.write(b"RIFF" + struct.pack("<I", size + 36) + b"WAVEfmt " +
                         struct.pack("<IHHIIHH", 16, 1, 1, 8000, 16000, 2, 16) +
                         b"data" + struct.pack("<I", size) + bytes(size))
        executable = output / "core-test"
        compile_command = ["/usr/bin/cc", "-std=c11", "-pthread", "-O0", "-g", "-Wall", "-Wextra", "-Werror",
                           "-I" + str(root / "src/mpv/include"), str(source), "-ldl", "-lm", "-o", str(executable)]
        require(run(output, env, deadline, "compile", compile_command, 30) == 0,
                "PREPARATION：编译失败，不是业务 RED")
        code = run(output, env, deadline, "behavior", [str(executable), str(library), str(fixture), "--production-group", args.group,
                    str(short_fixture), str(audio_fixture)], 65)
        process_record = read_json(output / "behavior-exit.json")
        require(process_record["cleanup"] == "OWN_GROUP_GONE_REAPED" and
                process_record["firstCause"] is None and not process_record["timedOut"] and
                process_record["returncode"] == code, "原行为进程退出或清退不明确")
        lines = (output / "behavior.log").read_text(encoding="utf-8").splitlines()
        cases = [json.loads(line[len("MATRIX_CASE "):]) for line in lines if line.startswith("MATRIX_CASE ")]
        terminals = [json.loads(line[len("MATRIX_TERMINAL "):]) for line in lines
                     if line.startswith("MATRIX_TERMINAL ")]
        recovery = recovery_failure(lines, code)
        status = {0: "PARTIAL_GROUP_CASES_PASSED_FULL_MATRIX_NOT_READY", 1: "BUSINESS_ASSERTION_FAILED",
                  77: "PREPARATION_NOT_READY"}.get(code, "FIXTURE_OR_PROCESS_FAILED")
        if recovery is not None:
            status = recovery["type"]
        if code == 0:
            require(len(terminals) == 1 and terminals[0]["group"] == args.group and
                    terminals[0]["lifecycleReturned"] is True and
                    terminals[0]["fullMatrix"] == "NOT_READY" and cases and
                    len({item["id"] for item in cases}) == len(cases) and
                    {item["id"] for item in cases} == GROUP_CASES[args.group] and
                    terminals[0]["passed"] == sum(item["status"] == "PASS" for item in cases) and
                    terminals[0]["notRun"] == sum(item["status"] != "PASS" for item in cases) and
                    all(item["status"] in ("PASS", "NOT_RUN", "CONSTRAINT_PROOF_REQUIRED") for item in cases),
                    "缺完整分组终态或案例账本")
        require(digest(args.go) == go_sha256, "行为期间Go变化")
        if root == CORE08_ROOT:
            validated_core08_receipt(root, lock, go, digest(ASSETS / "source-lock-v1.json"))
        write_new(output / "result.json", {
            "status": status, "exitCode": code, "recoveryFailure": recovery, "testGroup": args.group, "cases": cases,
            "terminal": terminals, "process": process_record,
            "library": str(library), "librarySha256": digest(library),
            "testSourceSha256": digest(source), "runnerSha256": digest(Path(__file__)),
            "sourceLockSha256": digest(ASSETS / "source-lock-v1.json"),
            "freezeReference": lock["freezeReference"],
            "goSha256": go_sha256,
            "fullMatrix": "NOT_READY_REQUIRES_ALL_GROUPS_AND_INDEPENDENT_EVIDENCE_REVIEW",
            "AndroidIntegration": "NOT_RUN"})
        require(code == 0, status)
    except BaseException as error:
        write_new(output / "first-error.json", {"status": "STOPPED_FIRST_ERROR", "error": str(error),
                  "traceback": traceback.format_exc(),
                  "recoveryFailure": recovery if "recovery" in locals() else None,
                  "process": error.record if isinstance(error, RunFailure) else None})
        raise


if __name__ == "__main__":
    main()
