#!/usr/bin/env python3
"""EOF 切片的 Windows 单动作控制器；只消费已审核的固定 GO。"""

import argparse
import ast
from contextlib import contextmanager
import ctypes
from datetime import datetime, timezone
import hashlib
import json
import math
import os
from pathlib import Path, PurePosixPath
import re
import shutil
import stat
import subprocess
import sys
import time
import traceback


SCOPE_REL = "tmp/data/delivery-20261026/core-no-load-reason-diagnosis-01/wire-execution-04"
PLAN_REL = "tmp/data/delivery-20261026/core-no-load-reason-diagnosis-01/wire-execution-04/eof-remediation-plan-v9.json"
PLAN_SHA256 = "c730c340e3b8b0e6e9954a7cfd1177cc7679603b3933f4d0b67533ec675828f9"
FREEZE = "C5-SEEK-COMPLETION-CORE-S1-20261023-32db9a04-V1"
WINDOWS_PROJECT = Path("E:/Qin/ai/redroid_player")
LINUX_PROJECT = Path("/mnt/e/Qin/ai/redroid_player")
PROJECT = WINDOWS_PROJECT if os.name == "nt" else LINUX_PROJECT
SCOPE = PROJECT / SCOPE_REL
CONTROLLER_REL = SCOPE_REL + "/controller-v4/root_execute_step.py"
SUPERVISOR_REL = SCOPE_REL + "/controller-v4/root_owned_action.py"
WORKER_REL = SCOPE_REL + "/controller-v4/root_windows_worker.py"
OBSERVER_PROTOCOL = {
    "version": "ROOT_WORKER_EXIT_OBSERVER_V4",
    "deadlineAuthority": "PARENT_FROZEN_WINDOWS_MONOTONIC_NO_RESET",
    "successBoundary": "WORKER_ALL_WRITES_AND_PROCESS_EXIT_BEFORE_ORIGINAL_DEADLINE",
    "observerEvidence": "POST_EXIT_EXTERNAL_FACT_RECORD_NOT_ACTION_DEADLINE_EXTENSION",
    "parentMutex": "ORIGINAL_ROOT_MUTEX_HELD_THROUGH_WORKER_EXIT_AND_OBSERVER_PUBLICATION",
    "workerAdmission": "EXACT_PARENT_AND_CHILD_CREATION_IDENTITY_TWO_PHASE_PERMIT",
    "parentEntryValidation": "NATIVE_WMI_EXACT_PYTHON_CONTROLLER_ACTION_GO_COMMAND_LINE",
    "predecessorAdmission": "EXACT_GO_BOUND_PARENT_OBSERVER_REQUIRED_BEFORE_NEXT_ACTION",
}
LEDGER_REL = SCOPE_REL + "/actions/heavy-lease-ledger-v1.jsonl"
MUTEX_NAME = r"Global\RedroidPlayer-CoreS1-EOF-Wire04-v1"
LOCK_REL = "build_assets/mpv_seek_completion/source-lock-v1.json"
HELPER_REL = "build_assets/mpv_seek_completion/materialize_and_build.py"
RUNNER_REL = "build_assets/mpv_seek_completion/run_core_behavior_tests.py"
C_REL = "github/mpv-android/app/src/test/cpp/mpv_seek_completion_core_test.c"
PATCH_RELS = (
    "docs/provenance/timeline-v2-stage0b/mpv-vaapi-android.patch",
    "build_assets/mpv_seek_completion/seek-completion-v1.patch",
)
WRITER_RELS = (PATCH_RELS[1], LOCK_REL, HELPER_REL, RUNNER_REL, C_REL)
INPUT_RELS = (LOCK_REL, HELPER_REL, RUNNER_REL, C_REL, *PATCH_RELS)
SOURCE_NAMES = {"mpv", "ffmpeg", "libplacebo", "freetype", "fribidi", "harfbuzz", "libass"}
GIB = 1024 ** 3
SHA_PATTERN = re.compile(r"[0-9a-f]{64}")


def action_spec(phase, action, suffix, seconds, run_id=None):
    number = "09" if phase == "diagnostic" else "10"
    return {
        "phase": phase,
        "action": action,
        "seconds": seconds,
        "goName": "root-eof-" + phase + "-" + suffix + "-go-v1.json",
        "windowsRoot": "E:/Qin/ai/redroid_player/tmp/data/seek-completion-build/core-s1-20261023-" + number + "/host",
        "ownedRoot": "/mnt/e-meta/Qin/ai/redroid_player/tmp/data/seek-completion-build/core-s1-20261023-" + number + "/host",
        "runId": run_id,
    }


ACTIONS = {
    "diagnostic-prepare-20261027-02": action_spec("diagnostic", "prepare-mpv", "prepare", 120),
    "diagnostic-materialize-20261027-01": action_spec("diagnostic", "materialize-deps", "materialize", 900),
    "diagnostic-build-20261027-01": action_spec("diagnostic", "build", "build", 1800),
    "diagnostic-wire-positive-20261027-01": action_spec("diagnostic", "behavior", "wire-positive", 100, "diagnostic-wire-positive-20261027-01"),
    "diagnostic-tail-20261027-01": action_spec("diagnostic", "behavior", "tail", 100, "eof-causal-diagnostic-20261027-01"),
    "repair-prepare-20261027-01": action_spec("repair", "prepare-mpv", "prepare", 120),
    "repair-materialize-20261027-01": action_spec("repair", "materialize-deps", "materialize", 900),
    "repair-build-20261027-01": action_spec("repair", "build", "build", 1800),
    "repair-tail-20261027-01": action_spec("repair", "behavior", "tail", 100, "eof-no-frame-green-20261027-01"),
}
ACTIONS["diagnostic-wire-positive-20261027-01"]["goName"] = "root-wire-positive-09-go-v1.json"
ACTIONS["diagnostic-prepare-20261027-02"]["goName"] = "root-eof-diagnostic-prepare-reentry-go-v1.json"
ACTION_IDS = tuple(ACTIONS)
FIRST_ACTION = ACTION_IDS[0]
GO_FIELDS = {
    "status", "freezeReference", "planPath", "planSha256", "planReview", "planReviewSha256",
    "controllerReview", "controllerReviewSha256", "actionId", "action", "allowedActions",
    "ownedRoot", "windowsRoot", "sourceLockPath", "sourceLockSha256", "inputIdentities",
    "controllerPath", "controllerSha256", "supervisorPath", "supervisorSha256",
    "implementationHandoff", "implementationHandoffSha256", "sourceClosure", "sourceClosureSha256",
    "workerPath", "workerSha256", "observerProtocol",
    "actionDeadlineSeconds", "expiresUtc", "predecessorBinding", "predecessorBindingSha256",
    "predecessorObserver", "predecessorObserverSha256",
}
TEST_GO_FIELDS = {
    "runId", "testGroup", "testSourcePath", "testSourceSha256", "runnerSha256",
    "compileSeconds", "behaviorSeconds", "terminationSeconds", "prepareReceipt",
    "prepareReceiptSha256", "sourcesReceipt", "sourcesReceiptSha256", "buildReceipt",
    "buildReceiptSha256", "library", "librarySha256", "buildSourceReview", "buildSourceReviewSha256",
}
LEDGER_BASE = {
    "sequence", "previousEventSha256", "event", "createdUtc", "planSha256",
    "controllerSha256", "supervisorSha256", "projectRoot", "scope",
    "actionId", "ownedRoot", "goSha256", "windowsBootId",
}
LEDGER_PAYLOAD = {
    "INITIALIZED": {"initialState", "resources", "heavyGate"},
    "PREPARED": {"go", "sourceClosure"},
    "ACQUIRED": {"outerProcess", "supervisorReady"},
    "RELEASED": {"outerProcess", "outerExit", "supervisorResult", "completion", "releasedMonotonic", "outerDeadlineMonotonic"},
    "BLOCKED": {"outerProcess", "outerExit", "firstCause"},
    "RECOVERY_CLOSED": {"closedEventSha256", "clearance", "recoveryGo"},
}


def require(ok, message):
    if not ok:
        raise RuntimeError(message)


def exact_keys(value, expected, message):
    require(type(value) is dict and set(value) == set(expected), message)


def reject_duplicate_keys(pairs):
    result = {}
    for key, value in pairs:
        require(key not in result, "JSON 含重复字段：" + key)
        result[key] = value
    return result


def read_json(path):
    no_links(path)
    with path.open("r", encoding="utf-8-sig") as stream:
        return json.load(stream, object_pairs_hook=reject_duplicate_keys,
                         parse_constant=lambda value: require(False, "JSON 含非有限数字：" + value))


def sha256(path):
    no_links(path)
    value = hashlib.sha256()
    with path.open("rb") as stream:
        while chunk := stream.read(1024 * 1024):
            value.update(chunk)
    return value.hexdigest()


def typed_json(value):
    return json.dumps(value, ensure_ascii=False, sort_keys=True, separators=(",", ":"), allow_nan=False)


def no_links(path):
    path = Path(path).absolute()
    for item in (path, *path.parents):
        try:
            info = item.lstat()
        except FileNotFoundError:
            continue
        require(not stat.S_ISLNK(info.st_mode), "路径含链接：" + str(item))
        if os.name == "nt":
            require(not (getattr(info, "st_file_attributes", 0) & 0x400),
                    "路径含 Windows reparse point：" + str(item))


def project_file(relative):
    require(type(relative) is str and relative and "\\" not in relative,
            "项目相对路径格式不符")
    parts = Path(relative).parts
    require(not Path(relative).is_absolute() and all(p not in ("", ".", "..") for p in parts),
            "项目相对路径越界")
    result = PROJECT / relative
    no_links(result)
    require(result.absolute().is_relative_to(PROJECT), "项目相对路径逃逸")
    return result


def file_record(path, relative=None):
    path = Path(path)
    no_links(path)
    info = path.stat()
    require(stat.S_ISREG(info.st_mode), "对象不是普通文件：" + str(path))
    return {"path": relative if relative is not None else str(path),
            "bytes": info.st_size, "sha256": sha256(path)}


def checked_record(record, expected_relative=None):
    exact_keys(record, {"path", "bytes", "sha256"}, "文件记录字段不符")
    require(type(record["bytes"]) is int and record["bytes"] >= 0 and
            type(record["sha256"]) is str and SHA_PATTERN.fullmatch(record["sha256"]),
            "文件记录类型不符")
    if expected_relative is not None:
        require(record["path"] == expected_relative, "文件记录不是固定路径")
    path = project_file(record["path"])
    require(file_record(path, record["path"]) == record, "实际文件与记录不符：" + record["path"])
    return path


def write_new_json(path, value):
    no_links(path)
    raw = (json.dumps(value, ensure_ascii=False, indent=2, allow_nan=False) + "\n").encode("utf-8")
    pending = path.with_name(path.name + ".pending")
    no_links(pending)
    with pending.open("xb") as stream:
        stream.write(raw)
        stream.flush()
        os.fsync(stream.fileno())
    # 硬链接发布是原子 CreateNew；对端不会读到尚未写完的握手 JSON。
    os.link(pending, path, follow_symlinks=False)
    pending.unlink()


def utc_now():
    return datetime.now(timezone.utc).isoformat()


def action_output(action_id):
    require(action_id in ACTIONS, "拒绝未冻结 actionId")
    return SCOPE / "actions" / action_id


def phase_record(phase, kind):
    return SCOPE_REL + "/" + phase + "-" + kind + "-v1.json"


PLAN_REVIEW_REL = SCOPE_REL + "/independent-plan-review-v9-v2.json"
PLAN_REVIEW_SHA256 = "45388ffeddd5388338fe4b3a53e844758ea8358384b0edd6c0e47ca8aebbb889"


def validate_plan_review(path):
    require(path == project_file(PLAN_REVIEW_REL) and sha256(path) == PLAN_REVIEW_SHA256,
            "计划审核不是本轮实际原件")
    value = read_json(path)
    require(value.get("reviewedPlan") == PLAN_REL and value.get("reviewedPlanSha256") == PLAN_SHA256 and
            value.get("status") == "PASS" and type(value.get("counts")) is dict and
            all(type(value["counts"].get(k)) is int and value["counts"][k] == 0
                for k in ("critical", "required")) and
            type(value.get("reviewer")) is str and value["reviewer"] and
            type(value.get("author")) is str and value["author"] and
            value["reviewer"] != value["author"], "V9 真实审核 schema/主题/独立性不符")
    return value


def validate_review(path, expected_status, expected_subject):
    review = read_json(path)
    require(review.get("status") == expected_status and review.get("planSha256") == PLAN_SHA256 and
            type(review.get("critical")) is int and review["critical"] == 0 and
            type(review.get("required")) is int and review["required"] == 0 and
            type(review.get("reviewer")) is str and review["reviewer"] and
            type(review.get("author")) is str and review["author"] and
            review["reviewer"] != review["author"], "独立审核未关闭 Critical/Required")
    for key, value in expected_subject.items():
        require(review.get(key) == value, "审核主题身份不符：" + key)
    return review


def input_identities(spec):
    lock_path = project_file(LOCK_REL)
    lock = read_json(lock_path)
    require(lock["freezeReference"] == FREEZE and
            lock["stage"] == "PRODUCTION_DRAFT_NOT_BUILT_NOT_TESTED" and
            "testOnlyRebind" not in lock, "冻结、阶段或测试重绑边界变化")
    require(lock["ownedRoots"] == {"windows": spec["windowsRoot"], "wsl": spec["ownedRoot"]} and
            lock["heavyExecution"]["goRecordFields"]["ownedRoot"] == spec["ownedRoot"],
            "source-lock owned root 不符")
    require([r["path"] for r in lock["productionInputs"]] == [HELPER_REL, RUNNER_REL, C_REL] and
            [r["path"] for r in lock["patches"]] == list(PATCH_RELS) and
            type(lock["snapshotPatchAllowlist"]) is list and len(lock["snapshotPatchAllowlist"]) == 12 and
            len(set(lock["snapshotPatchAllowlist"])) == 12, "source-lock writer/patch/12路径边界变化")
    records = [file_record(project_file(relative), relative) for relative in INPUT_RELS]
    by_path = {r["path"]: r for r in records}
    for row in lock["productionInputs"] + lock["patches"]:
        require(row == by_path[row["path"]], "source-lock 与当前生产输入不符：" + row["path"])
    return lock, records


def validate_handoff_and_closure(go, spec):
    phase = spec["phase"]
    handoff_rel = (SCOPE_REL + "/v9-implementation-handoff-v1.json"
                   if phase == "diagnostic" else SCOPE_REL + "/eof-repair-implementation-handoff-v1.json")
    closure_rel = phase_record(phase, "source-closure")
    require(go["implementationHandoff"] == handoff_rel and go["sourceClosure"] == closure_rel,
            "handoff/source closure 不是本轮固定路径")
    handoff_path = project_file(handoff_rel)
    closure_path = project_file(closure_rel)
    require(sha256(handoff_path) == go["implementationHandoffSha256"] and
            sha256(closure_path) == go["sourceClosureSha256"], "handoff/source closure 摘要不符")
    handoff, closure = read_json(handoff_path), read_json(closure_path)
    require(handoff.get("status") == "READY" and handoff.get("planSha256") == PLAN_SHA256 and
            handoff.get("freezeReference") == FREEZE and handoff.get("phase") == phase and
            handoff.get("issueNumber") == 28 and handoff.get("writerPaths") == list(WRITER_RELS) and
            handoff.get("controllerSha256") == go["controllerSha256"] and
            handoff.get("supervisorSha256") == go["supervisorSha256"],
            "implementation handoff 未明确开放本轮精确写窗")
    checked_record(handoff["inputArchiveManifest"])
    require(closure.get("status") == "READY_FOR_CORE_S1_ACTIONS" and
            closure.get("planSha256") == PLAN_SHA256 and closure.get("phase") == phase and
            closure.get("implementationHandoffSha256") == go["implementationHandoffSha256"] and
            closure.get("inputIdentities") == go["inputIdentities"] and
            closure.get("sourceLockSha256") == go["sourceLockSha256"],
            "源码闭窗记录未绑定最终输入")
    review_inputs = {
        "mediumReview": {RUNNER_REL, C_REL},
        "highReview": {HELPER_REL, PATCH_RELS[1]},
        "finalLockReview": set(INPUT_RELS),
    }
    for name, paths in review_inputs.items():
        path = checked_record(closure[name])
        validate_review(path, "PASS_SOURCE_INCREMENT_REVIEW",
                        {"inputIdentities": [row for row in go["inputIdentities"] if row["path"] in paths]})
    controls_path = checked_record(closure["bindingControls"])
    controls = read_json(controls_path)
    if phase == "diagnostic":
        # 局部 API 夹具没有 owned action 进程，终态必须如实记录为不适用。
        controls_complete = (
            type(controls.get("failed")) is int and controls["failed"] == 0 and
            type(controls.get("notRun")) is int and controls["notRun"] == 0 and
            controls.get("executionKind") == "LOCAL_API_FIXTURE_ONLY" and
            controls.get("ownedTerminal") == "NOT_APPLICABLE" and
            all(controls.get(name) is False for name in (
                "externalProcessStarted", "goCreated", "ledgerCreated",
                "buildStarted", "behaviorStarted", "deviceOrNasTouched")))
    else:
        controls_complete = (controls.get("failed") == 0 and controls.get("notRun") == 0 and
                             controls.get("ownedTerminal") == "GONE")
    require(controls.get("status") == "PASS_BINDING_CONTROLS" and
            controls.get("planSha256") == PLAN_SHA256 and
            controls.get("inputIdentities") == go["inputIdentities"] and
            controls_complete, "正反向绑定控制未完成")
    if phase == "repair":
        diagnosis_path = checked_record(closure["diagnosisReview"])
        diagnosis = read_json(diagnosis_path)
        require(diagnosis.get("status") == "ROOT_CAUSE_CONFIRMED" and
                diagnosis.get("planSha256") == PLAN_SHA256 and
                diagnosis.get("critical") == 0 and diagnosis.get("required") == 0 and
                diagnosis.get("reviewer") != diagnosis.get("author"),
                "修复轮缺独立根因确认")
    return handoff, closure


def validate_go(go_path, action_id, expected_sha256=None):
    require(action_id in ACTIONS, "未冻结 actionId")
    spec = ACTIONS[action_id]
    expected = SCOPE / spec["goName"]
    require(Path(go_path).absolute() == expected.absolute(), "GO 不是本动作固定路径")
    before = sha256(expected)
    require(expected_sha256 is None or before == expected_sha256, "GO 运输摘要不符")
    go = read_json(expected)
    require(sha256(expected) == before, "读取 GO 时文件变化")
    exact_keys(go, GO_FIELDS | (TEST_GO_FIELDS if spec["action"] == "behavior" else set()),
               "GO 字段集合不符")
    require(go["planPath"] == PLAN_REL and go["planSha256"] == PLAN_SHA256 and
            sha256(project_file(PLAN_REL)) == PLAN_SHA256 and
            go["freezeReference"] == FREEZE and go["actionId"] == action_id and
            go["action"] == spec["action"] and go["ownedRoot"] == spec["ownedRoot"] and
            go["windowsRoot"] == spec["windowsRoot"] and
            go["sourceLockPath"] == LOCK_REL and
            type(go["actionDeadlineSeconds"]) is int and
            go["actionDeadlineSeconds"] == spec["seconds"], "GO 冻结、根、动作或期限不符")
    expected_actions = (["compile-core-test", "run-core-test"] if spec["action"] == "behavior"
                        else [spec["action"]])
    require(go["allowedActions"] == expected_actions and go["status"] ==
            ("GO_CORE_S1_TESTS" if spec["action"] == "behavior" else "GO_CORE_S1_HEAVY"),
            "GO 动作权限不符")
    expiry = datetime.fromisoformat(go["expiresUtc"].replace("Z", "+00:00"))
    require(expiry.tzinfo is not None and
            (expiry - datetime.now(timezone.utc)).total_seconds() >= spec["seconds"] + 60,
            "GO 有效窗口不足本动作期限及收尾")
    for relative, path_key, sha_key in (
            (CONTROLLER_REL, "controllerPath", "controllerSha256"),
            (SUPERVISOR_REL, "supervisorPath", "supervisorSha256"),
            (WORKER_REL, "workerPath", "workerSha256")):
        require(go[path_key] == relative and sha256(project_file(relative)) == go[sha_key],
                "controller/supervisor 实际摘要不符")
    require(go["observerProtocol"] == OBSERVER_PROTOCOL, "GO 未绑定V4观察协议")
    plan_review = project_file(go["planReview"])
    controller_review = project_file(go["controllerReview"])
    require(sha256(plan_review) == go["planReviewSha256"] and
            sha256(controller_review) == go["controllerReviewSha256"], "审核原件摘要不符")
    validate_plan_review(plan_review)
    validate_v8_failure()
    validate_review(controller_review, "PASS_CONTROLLER_REVIEW",
                    {"controllerSha256": go["controllerSha256"],
                     "supervisorSha256": go["supervisorSha256"],
                     "workerSha256": go["workerSha256"], "observerProtocol": OBSERVER_PROTOCOL})
    lock, identities = input_identities(spec)
    require(go["inputIdentities"] == identities and go["sourceLockSha256"] == sha256(project_file(LOCK_REL)),
            "GO 未绑定当前最终源码/锁")
    validate_handoff_and_closure(go, spec)
    validate_predecessor(go, action_id)
    if spec["action"] == "behavior":
        require(go["runId"] == spec["runId"] and go["testGroup"] == behavior_group(spec) and
                go["testSourcePath"] == C_REL and go["testSourceSha256"] == sha256(project_file(C_REL)) and
                go["runnerSha256"] == sha256(project_file(RUNNER_REL)) and
                (go["compileSeconds"], go["behaviorSeconds"], go["terminationSeconds"]) == (30, 65, 2),
                "行为 GO 不是固定组、源或预算")
        for key, expected_path in (("prepareReceipt", "logs/mpv-export-receipt-v1.json"),
                                   ("sourcesReceipt", "logs/materialized-sources-v1.json"),
                                   ("buildReceipt", "logs/build-receipt-v1.json"),
                                   ("library", "prefix/lib/libmpv.so.2.5.0")):
            require(go[key] == expected_path, "行为 GO 注入了非固定产物路径")
        source_review_path = project_file(go["buildSourceReview"])
        require(sha256(source_review_path) == go["buildSourceReviewSha256"],
                "构建来源独审摘要不符")
        validate_review(source_review_path, "PASS_BUILD_SOURCE_REVIEW", {
            "ownedRoot": spec["ownedRoot"], "sourceLockSha256": go["sourceLockSha256"],
            "prepareReceiptSha256": go["prepareReceiptSha256"],
            "sourcesReceiptSha256": go["sourcesReceiptSha256"],
            "buildReceiptSha256": go["buildReceiptSha256"], "librarySha256": go["librarySha256"],
        })
    return go, before, lock


def behavior_group(spec):
    return "wire-positive" if spec["runId"] == "diagnostic-wire-positive-20261027-01" else "tail-reentry"


def validate_v8_failure():
    plan = read_json(project_file(PLAN_REL))
    old = plan["v8FailureRecord"]
    for item in (old["rootProcess"], old["independentResultReview"]):
        require(sha256(project_file(item["path"])) == item["sha256"], "V8 失败原件摘要变化")
    root = read_json(project_file(old["rootProcess"]["path"]))
    review = read_json(project_file(old["independentResultReview"]["path"]))
    require(root.get("outerExitCode") == 1 and root.get("sameProcessHandleWaitedToExit") is True and
            review.get("conclusion") == "BLOCKED" and
            review["execution_evidence"]["behavior_result"]["sha256"] == old["runnerResult"]["sha256"] and
            review["execution_evidence"]["behavior_result"]["status"] == "PREPARATION_NOT_READY" and
            review["execution_evidence"]["behavior_result"]["exit_code"] == 77 and
            review["gates_and_next_steps"]["may_change_this_result_to_PASS"] is False,
            "V8 失败输入被改标或不完整")
    # Windows 只读已审原件；Linux 准入还核对真实历史文件，不运行旧动作。
    if os.name != "nt":
        require(sha256(Path(old["runnerResult"]["path"])) == old["runnerResult"]["sha256"] and
                sha256(Path(old["traceEvidence"]["logPath"])) == old["traceEvidence"]["logSha256"],
                "历史 Linux 失败原件变化")


def validate_pass_binding(previous, previous_id, rows):
    require(previous.get("status") == "PASS" and previous.get("actionId") == previous_id and
            previous.get("ownedTerminal") == "GONE" and previous.get("outerExit") == 0 and
            previous.get("planSha256") == PLAN_SHA256, "前序 binding 不是本轮 PASS/GONE")
    matches = [(v, digest) for v, digest in rows if v["actionId"] == previous_id and v["event"] == "RELEASED"]
    require(len(matches) == 1, "前序缺唯一权威 RELEASED")
    released, digest = matches[0]
    require(previous.get("releasedEventSha256") == digest and released["outerExit"] == 0 and
            released["goSha256"] == previous["goSha256"] and
            released["releasedMonotonic"] < released["outerDeadlineMonotonic"] and
            not any(v["actionId"] == previous_id and v["event"] == "BLOCKED" for v, _ in rows),
            "前序 PASS 未绑定期限内 RELEASED，或已失败阻断")
    completion = read_json(checked_record(released["completion"]))
    require(completion.get("status") == "VERIFIED_PENDING_RELEASE" and
            {k: v for k, v in previous.items() if k not in ("status", "releasedEventSha256")} ==
            {k: v for k, v in completion.items() if k != "status"}, "PASS 与 RELEASED completion 不一致")
    validate_finalization(previous, previous_id, released, digest)
    return released


def validate_predecessor(go, action_id):
    index = ACTION_IDS.index(action_id)
    if index == 0:
        require(go["predecessorBinding"] is None and go["predecessorBindingSha256"] is None and
                go["predecessorObserver"] is None and go["predecessorObserverSha256"] is None,
                "首动作不得要求旧59d PASS")
        return
    previous_id = ACTION_IDS[index - 1]
    relative = SCOPE_REL + "/actions/" + previous_id + "/step-binding-v1.json"
    require(go["predecessorBinding"] == relative, "前序不是固定动作")
    path = project_file(relative)
    require(sha256(path) == go["predecessorBindingSha256"], "前序 binding 摘要不符")
    previous = read_json(path)
    rows = ledger_rows()
    recovered_failure = action_id == "repair-prepare-20261027-01" and previous.get("status") == "FAILED"
    observer_name = "worker-observer-failed-v4.json" if recovered_failure else "worker-observer-v4.json"
    observer_relative = SCOPE_REL + "/actions/" + previous_id + "/" + observer_name
    require(go["predecessorObserver"] == observer_relative and
            type(go["predecessorObserverSha256"]) is str and
            SHA_PATTERN.fullmatch(go["predecessorObserverSha256"]), "前序observer路径或摘要不符")
    observer_path = project_file(observer_relative)
    require(sha256(observer_path) == go["predecessorObserverSha256"], "前序observer实际摘要不符")
    observer = read_json(observer_path)
    if recovered_failure:
        closures = [(index,value,digest) for index,(value,digest) in enumerate(rows)
                    if value["event"] == "RECOVERY_CLOSED" and value["actionId"] == previous_id]
        require(previous.get("ownedTerminal") == "GONE" and len(closures) == 1,
                "失败诊断缺唯一独立恢复关闭")
        closed_index,closed,closed_sha = closures[0]
        require(closed["goSha256"] == previous["goSha256"], "恢复关闭不是同一失败GO")
        suffix = rows[closed_index+1:]
        require(len(suffix) <= 1, "恢复关闭后含额外事件，禁止复核放行")
        if suffix:
            current = suffix[0][0]
            current_go_path = SCOPE / ACTIONS[action_id]["goName"]
            current_go = file_record(current_go_path,current_go_path.relative_to(PROJECT).as_posix())
            require(current["event"] == "PREPARED" and current["sequence"] == closed["sequence"]+1 and
                    current["previousEventSha256"] == closed_sha and
                    all(current[key] == go[key] for key in
                        ("actionId","ownedRoot","controllerSha256","supervisorSha256")) and
                    current["goSha256"] == current_go["sha256"] and current["go"] == current_go and
                    read_json(current_go_path) == go and current["sourceClosure"] ==
                    file_record(project_file(go["sourceClosure"]),go["sourceClosure"]),
                    "恢复后仅允许紧邻且绑定同一repair-prepare GO的唯一PREPARED")
        validate_failed_worker_observer(observer, previous, previous_id, rows)
        clearance = read_json(checked_record(closed["clearance"]))
        require(clearance["failedObserver"] == file_record(observer_path,observer_relative) and
                clearance["failedBinding"] == file_record(path,relative), "恢复关闭未绑定当前失败observer/binding")
    else:
        released = validate_pass_binding(previous, previous_id, rows)
        validate_success_worker_observer(observer, previous, previous_id, released, rows)
    require(sha256(observer_path) == go["predecessorObserverSha256"] and
            sha256(path) == go["predecessorBindingSha256"], "前序observer/binding在准入期间变化")
    if action_id == "diagnostic-tail-20261027-01":
        review_path = project_file(SCOPE_REL + "/independent-result-review-diagnostic-wire-positive-v1.json")
        validate_review(review_path, "PASS_WIRE_POSITIVE_RESULT_REVIEW", {
            "actionId": previous_id, "runId": ACTIONS[previous_id]["runId"],
            "stepBindingSha256": sha256(path), "releasedEventSha256": previous["releasedEventSha256"],
            "ownedRoot": ACTIONS[previous_id]["ownedRoot"],
            "sourceLockSha256": go["sourceLockSha256"],
        })


def local_root(spec):
    return Path(spec["windowsRoot"] if os.name == "nt" else spec["ownedRoot"])


def validate_receipt_fields(value, required_fields, message):
    require(type(value) is dict and set(required_fields).issubset(value), message)


def verify_source_manifest(source, entries):
    require(type(entries) is list and entries and len({r["path"] for r in entries}) == len(entries),
            "owned source 清单为空或重复")
    found = []
    for directory, dirs, files in os.walk(source, followlinks=False):
        for name in sorted(dirs + files):
            path = Path(directory) / name
            rel = path.relative_to(source).as_posix()
            if path.is_symlink():
                require(path.resolve().is_relative_to(source.resolve()), "source 链接逃逸")
                row = {"path": rel, "type": "symlink", "mode": path.lstat().st_mode & 0o7777,
                       "target": os.readlink(path)}
                if name in dirs:
                    dirs.remove(name)
            elif path.is_file():
                row = {"path": rel, "type": "file", "mode": path.stat().st_mode & 0o7777,
                       "bytes": path.stat().st_size, "sha256": sha256(path)}
            else:
                require(path.is_dir(), "source 未知类型")
                continue
            found.append(row)
    expected = sorted(entries, key=lambda r:r["path"])
    found.sort(key=lambda r:r["path"])
    if os.name == "nt":
        # Windows 核字节和目标；Linux supervisor 后验仍必须核真实 POSIX mode。
        found = [{k:v for k,v in r.items() if k != "mode"} for r in found]
        expected = [{k:v for k,v in r.items() if k != "mode"} for r in expected]
    require(found == expected, "owned source 实际清单变化：" + str(source))


def verify_sources(root, sources, lock):
    require(set(sources) == SOURCE_NAMES, "七源集合不符")
    nested_expected = {r["name"]:r for r in lock["dependencies"]["fixedGit"] if r.get("whitelist")}
    nested_seen = set()
    for frozen in lock["dependencies"]["fixedGit"]:
        if frozen.get("whitelist"):
            continue
        name = lock["sourceDirectories"][frozen["name"]]
        item = sources[name]
        require(item.get("commit") == frozen["commit"] and
                item.get("provenance") == "FIXED_GIT_COMMIT_ARCHIVE_NOT_WORKTREE_COPY" and
                sha256(root / "logs/materialize-deps-v1" / (name+".tar")) == item["archiveSha256"],
                "固定Git源/归档不符")
    non_git = read_json(checked_record(lock["dependencies"]["nonGitManifest"]))
    for frozen in non_git["sources"]:
        item = sources[frozen["name"]]
        require(item.get("provenance") == frozen["provenance"] and item.get("sourceRoot") == frozen["sourceRoot"] and
                item["entries"] == frozen["entries"], "非Git输入不等于冻结清单")
    for name, item in sources.items():
        verify_source_manifest(root / "src" / name, item["entries"])
        for nested in item.get("nestedInputs", []):
            key = nested["name"]
            require(key in nested_expected and key not in nested_seen, "nestedInputs 缺失/重复/额外")
            frozen = nested_expected[key]
            require(lock["sourceDirectories"][frozen["exportInto"]] == name and
                    nested["commit"] == frozen["commit"] and
                    nested["provenance"] == "FIXED_GIT_COMMIT_ARCHIVE_WHITELIST" and
                    sorted(r["path"] for r in nested["entries"]) == sorted(frozen["whitelist"]),
                    "nestedInputs 冻结身份不符")
            archive = root / "logs/materialize-deps-v1" / (key + ".tar")
            require(sha256(archive) == nested["archiveSha256"], "nested archive 摘要不符")
            verify_source_manifest(root / "src" / name / "3rdparty" / key, nested["entries"])
            nested_seen.add(key)
    require(nested_seen == set(nested_expected), "nestedInputs 冻结闭包缺失")


def verify_build_logs(root, lock, spec):
    manifest = read_json(root / "logs/build-log-manifest-v1.json")
    exact_keys(manifest, {"entries"}, "build log manifest schema 不符")
    logroot = root / "logs/build-v1"
    paths = sorted(logroot.rglob("*"))
    for path in paths:
        no_links(path)
        require(path.is_file() or path.is_dir(), "日志含未知对象")
    actual = [file_record(p, p.relative_to(root).as_posix()) for p in paths if p.is_file()]
    require(actual and manifest["entries"] == actual, "完整构建日志清单不符")
    # build_commands 是纯函数；按当前已绑定 helper 源码的函数 AST 复用，不执行其余模块。
    tree = ast.parse(project_file(HELPER_REL).read_text(encoding="utf-8-sig"))
    function = next(n for n in tree.body if isinstance(n, ast.FunctionDef) and n.name == "build_commands")
    namespace = {"json": json}
    exec(compile(ast.Module(body=[function], type_ignores=[]), str(project_file(HELPER_REL)), "exec"), namespace)
    commands = namespace["build_commands"](lock, PurePosixPath(spec["ownedRoot"]))
    expected_names = {n+"-"+op for n in SOURCE_NAMES for op in ("configure", "compile", "install")}
    require({r["name"] for r in commands} == expected_names and len(commands) == len(expected_names),
            "必需 configure/compile/install 命令缺失")
    require(read_json(logroot / "command-chain.json") == commands, "构建命令链不等于绑定 helper")
    # 从已绑定 helper 的 check_toolchain 实际字面量推导额外探测命令，不扩大允许集合。
    tool_function = next(n for n in tree.body if isinstance(n, ast.FunctionDef) and n.name == "check_toolchain")
    literals = {node.targets[0].id: ast.literal_eval(node.value) for node in tool_function.body
                if isinstance(node, ast.Assign) and len(node.targets) == 1 and
                isinstance(node.targets[0], ast.Name) and node.targets[0].id in {"probes", "code"}}
    tool_probes = [("tool-"+name, argv) for argv,name,_ in literals["probes"]]
    tool_probes.append(("tool-python-modules", ["/usr/bin/python3", "-c", literals["code"]]))
    require(len({name for name,_ in tool_probes}) == len(tool_probes), "helper 工具探测命令重复")
    package_names = ("libavcodec", "libavfilter", "libavformat", "libavutil", "libswresample", "libswscale",
                     "libplacebo", "freetype2", "fribidi", "harfbuzz", "libass", "mpv")
    allowed_commands = expected_names | {name for name,_ in tool_probes} | {"libmpv-elf", "libmpv-ldd"} | {
        "pc-"+label+"-"+package for package in package_names for label in ("dir", "version")}
    allowed_files = {"context.json", "command-chain.json"} | {
        name+suffix for name in allowed_commands for suffix in
        ("-command.json", "-result.json", "-stdout.log", "-stderr.log")}
    require({p.relative_to(logroot).as_posix() for p in paths if p.is_file()} == allowed_files,
            "build 日志存在未知、缺失或额外命令/辅助文件")
    context = read_json(logroot / "context.json")
    require(context.get("action") == "build" and context.get("ownedRoot") == spec["ownedRoot"] and
            context.get("freezeReference") == FREEZE, "build context 辅助文件身份不符")
    for name, argv in tool_probes:
        verify_command(logroot, name, argv, spec["ownedRoot"], 30)
    for command in commands:
        verify_command(logroot, command["name"], command["argv"], command["cwd"], 600)
    packages = ("libavcodec", "libavfilter", "libavformat", "libavutil", "libswresample", "libswscale",
                "libplacebo", "freetype2", "fribidi", "harfbuzz", "libass", "mpv")
    for package in packages:
        for label, flag in (("dir", "--variable=libdir"), ("version", "--modversion")):
            name = "pc-" + label + "-" + package
            verify_command(logroot, name, ["/usr/bin/pkg-config", flag, package], spec["ownedRoot"], 30)
            value = (logroot / (name+"-stdout.log")).read_text(encoding="utf-8").strip()
            require(value == spec["ownedRoot"]+"/prefix/lib" if label == "dir" else bool(value),
                    "pkg-config 后验结果不符")
    library = spec["ownedRoot"]+"/prefix/lib/libmpv.so"
    verify_command(logroot, "libmpv-elf", ["/usr/bin/readelf", "-h", "-d", library], spec["ownedRoot"], 30)
    verify_command(logroot, "libmpv-ldd", ["/usr/bin/ldd", library], spec["ownedRoot"], 30)
    elf = (logroot / "libmpv-elf-stdout.log").read_text(encoding="utf-8")
    require(re.search(r"\((?:RUNPATH|RPATH)\).*"+re.escape(spec["ownedRoot"]+"/prefix/lib"), elf), "缺私有 RPATH")
    ldd = (logroot / "libmpv-ldd-stdout.log").read_text(encoding="utf-8")
    require("not found" not in ldd, "ldd 缺依赖")
    for name in ("libavcodec", "libavfilter", "libavformat", "libavutil", "libswresample", "libswscale",
                 "libplacebo", "libfreetype", "libfribidi", "libharfbuzz", "libass"):
        lines = [line for line in ldd.splitlines() if line.strip().startswith(name+".so")]
        require(len(lines) == 1 and "=> " + spec["ownedRoot"]+"/prefix/lib/" in lines[0], "六依赖加载闭包不符")


def verify_command(logroot, name, argv, cwd, cap):
    command = read_json(logroot / (name+"-command.json"))
    result = read_json(logroot / (name+"-result.json"))
    require(command.get("argv") == argv and command.get("cwd") == cwd and
            type(command.get("timeoutSeconds")) in (int,float) and 0 < command["timeoutSeconds"] <= cap,
            "必需命令/预算不符："+name)
    require(result.get("exitCode") == 0 and result.get("timedOut") is False and result.get("error") is None and
            type(result.get("elapsedSeconds")) in (int,float) and math.isfinite(result["elapsedSeconds"]) and
            0 <= result["elapsedSeconds"] <= command["timeoutSeconds"], "必需命令未成功："+name)
    for kind in ("stdout", "stderr"):
        require(Path(result[kind]).name == name+"-"+kind+".log", "命令日志路径注入")
        file_record(logroot / (name+"-"+kind+".log"))


def verify_behavior(root, go, spec, result):
    require(result.get("exitCode") == 0 and result.get("testGroup") == behavior_group(spec) and
            result.get("status") == "PARTIAL_GROUP_CASES_PASSED_FULL_MATRIX_NOT_READY" and
            result.get("sourceLockSha256") == go["sourceLockSha256"] and
            result.get("testSourceSha256") == go["testSourceSha256"] and
            result.get("runnerSha256") == go["runnerSha256"] and
            result.get("goSha256") == sha256(SCOPE / spec["goName"]) and
            result.get("librarySha256") == go["librarySha256"], "行为结果或来源不符")
    output = root / "tests" / spec["runId"]
    lines = (output / "behavior.log").read_text(encoding="utf-8").splitlines()
    cases = [json.loads(line[len("MATRIX_CASE "):], object_pairs_hook=reject_duplicate_keys)
             for line in lines if line.startswith("MATRIX_CASE ")]
    terminals = [json.loads(line[len("MATRIX_TERMINAL "):], object_pairs_hook=reject_duplicate_keys)
                 for line in lines if line.startswith("MATRIX_TERMINAL ")]
    require(result.get("cases") == cases and result.get("terminal") == terminals,
            "result 与原始行为日志不符")
    for name in ("compile", "behavior"):
        record = read_json(output / (name+"-exit.json"))
        require(record.get("returncode") == 0 and record.get("cleanup") == "OWN_GROUP_GONE_REAPED" and
                record.get("timedOut") is False and record.get("firstCause") is None,
                "compile/behavior 退出或清退不符")
    if behavior_group(spec) == "wire-positive":
        gate = read_json(project_file(PLAN_REL))["wirePositiveSuccessGate"]
        cases = result.get("cases", [])
        require(len(cases) == len(gate["exactCaseIds"]) == 28 and
                {r["id"] for r in cases} == set(gate["exactCaseIds"]) and
                all(r["status"] == ("NOT_RUN" if r["id"] in gate["mustBeNotRun"] else "PASS") for r in cases),
                "wire-positive 精确28项/23 PASS/5 NOT_RUN不符")
        require(result.get("terminal") == [{k:v for k,v in gate["terminal"].items() if k != "count"}],
                "wire-positive 唯一 terminal 不符")


def validate_prepare_receipt(export, root, go, spec, prepare_inflight=None):
    prepare_id = ("diagnostic-prepare-20261027-02" if spec["phase"] == "diagnostic"
                  else "repair-prepare-20261027-01")
    prepare_spec = ACTIONS[prepare_id]
    output = action_output(prepare_id)
    go_path = SCOPE / prepare_spec["goName"]
    prepare_go = read_json(go_path)
    prepare_sha = sha256(go_path)
    ready_path = output / "supervisor-ready-v1.json"
    ready = read_json(ready_path)
    ready_identity(ready, prepare_go, prepare_sha)
    start = ready["monotonicStart"]
    deadline, written = (export.get(k) for k in ("actionDeadlineMonotonic", "receiptWrittenMonotonic"))
    require(all(type(v) in (int,float) and math.isfinite(v) for v in (start,deadline,written)) and
            export.get("linuxBootId") == ready["linuxBootId"] and
            start == ready["monotonicStart"] and deadline == ready["monotonicDeadline"] and
            deadline == start + prepare_spec["seconds"] and start <= written < deadline and
            export.get("prepareGoSha256") == prepare_sha and prepare_go["ownedRoot"] == spec["ownedRoot"] and
            prepare_go["sourceLockSha256"] == go["sourceLockSha256"],
            "prepare receipt boot/start/deadline/GO 与真实 ready 不符")
    if prepare_inflight is not None:
        require(go["actionId"] == prepare_id and spec["action"] == "prepare-mpv" and
                prepare_inflight == ready, "inflight 仅允许本prepare真实ready")
        return
    result_path = output / "supervisor-result-v1.json"
    result = read_json(result_path)
    check_gone_result(result, prepare_go, prepare_sha)
    require(result["status"] == "PASS" and result["helperExit"] == 0 and result["firstCause"] is None and
            result["linuxBootId"] == ready["linuxBootId"] and result["supervisor"] == ready["supervisor"] and
            result["monotonicStart"] == start and result["monotonicDeadline"] == deadline and
            type(result.get("helperCompletedMonotonic")) in (int,float) and
            math.isfinite(result["helperCompletedMonotonic"]) and
            written <= result["helperCompletedMonotonic"] <= result["firstGoneMonotonic"] and
            result["completedMonotonic"] < deadline, "prepare receipt/result 期限或身份不符")
    if go["actionId"] != prepare_id:
        binding = read_json(output / "step-binding-v1.json")
        released = validate_pass_binding(binding, prepare_id, ledger_rows())
        expected_result = file_record(result_path,result_path.relative_to(PROJECT).as_posix())
        require(binding.get("supervisorResult") == expected_result == released["supervisorResult"] and
                binding.get("linuxBootId") == ready["linuxBootId"] and
                binding.get("ownedRoot") == spec["ownedRoot"] and
                binding.get("goSha256") == prepare_sha and
                file_record(root / "logs/mpv-export-receipt-v1.json", "logs/mpv-export-receipt-v1.json") in binding["artifacts"],
                "prepare receipt 未精确绑定已完成 PASS/RELEASED 链")


def artifact_records(go, spec, prepare_inflight=None):
    root = local_root(spec)
    no_links(root)
    action = spec["action"]
    names = ["logs/source-lock-v1.json", "logs/mpv-export-receipt-v1.json"]
    if action in ("materialize-deps", "build", "behavior"):
        names.append("logs/materialized-sources-v1.json")
    if action in ("build", "behavior"):
        names += ["logs/build-receipt-v1.json", "logs/build-log-manifest-v1.json",
                  "prefix/lib/libmpv.so.2.5.0"]
    if action == "behavior":
        names += ["tests/" + spec["runId"] + "/result.json"]
    records = [file_record(root / name, name) for name in names]
    by_path = {r["path"]: r for r in records}
    require(by_path["logs/source-lock-v1.json"]["sha256"] == go["sourceLockSha256"],
            "owned root 锁副本与 GO 不同")
    owned_lock = read_json(root / "logs/source-lock-v1.json")
    require(typed_json(owned_lock) == typed_json(read_json(project_file(LOCK_REL))),
            "owned root 锁副本不是本轮当前锁")
    export = read_json(root / "logs/mpv-export-receipt-v1.json")
    prepare_id = ("diagnostic-prepare-20261027-02" if spec["phase"] == "diagnostic"
                  else "repair-prepare-20261027-01")
    prepare_go_rel = SCOPE_REL + "/" + ACTIONS[prepare_id]["goName"]
    required_export = {
        "status", "freezeReference", "actionId", "ownedRoot", "sourceLockPath", "sourceLockSha256",
        "patchSetSha256", "prepareGoPath", "prepareGoSha256", "materializerSha256", "commit",
        "archiveSha256", "archiveBytes", "gitArchiveSource12", "materializedFilesystemSource12",
        "windowsWorktreeBefore", "windowsWorktreeAfter", "originalSourceUnchanged", "linuxBootId",
        "actionDeadlineMonotonic", "receiptWrittenMonotonic", "completedBeforeDeadline",
    }
    validate_receipt_fields(export, required_export, "prepare receipt 字段不完整")
    require(export["status"] == "PREPARATION_BASE_EXPORT_ONLY_PATCH_NOT_APPLIED" and
            export["freezeReference"] == FREEZE and export["ownedRoot"] == spec["ownedRoot"] and
            export["sourceLockPath"] == "logs/source-lock-v1.json" and
            export["sourceLockSha256"] == go["sourceLockSha256"] and
            export["actionId"] == prepare_id and export["prepareGoPath"] == prepare_go_rel and
            export["prepareGoSha256"] == sha256(project_file(prepare_go_rel)) and
            export["materializerSha256"] == next(r["sha256"] for r in go["inputIdentities"]
                                                if r["path"] == HELPER_REL) and
            export["commit"] == owned_lock["mpv"]["commit"] and
            export["originalSourceUnchanged"] is True and
            export["windowsWorktreeBefore"] == export["windowsWorktreeAfter"] and
            export["completedBeforeDeadline"] is True and
            type(export["receiptWrittenMonotonic"]) in (int, float) and
            type(export["actionDeadlineMonotonic"]) in (int, float) and
            math.isfinite(export["receiptWrittenMonotonic"]) and
            math.isfinite(export["actionDeadlineMonotonic"]) and
            export["receiptWrittenMonotonic"] < export["actionDeadlineMonotonic"] and
            len(export["gitArchiveSource12"]) == len(export["materializedFilesystemSource12"]) == 12,
            "prepare receipt 来源或期限事实不符")
    validate_prepare_receipt(export, root, go, spec, prepare_inflight)
    archive = root / "logs/mpv-fixed-commit.tar"
    require(archive.is_file() and archive.stat().st_size == export["archiveBytes"] and
            sha256(archive) == export["archiveSha256"], "prepare 固定提交归档身份不符")
    expected12 = {row["path"]: row for row in owned_lock["gitBlobSource12"]}
    archive12 = {row["path"]: row for row in export["gitArchiveSource12"]}
    filesystem12 = {row["path"]: row for row in export["materializedFilesystemSource12"]}
    require(len(expected12) == len(archive12) == len(filesystem12) == 12 and
            set(expected12) == set(archive12) == set(filesystem12), "prepare 12 路径集合不符")
    for name, expected in expected12.items():
        require(all(archive12[name][key] == expected[key] and filesystem12[name][key] == expected[key]
                    for key in ("path", "type", "bytes", "sha256", "mode")),
                "prepare 12 路径字节/模式不符：" + name)
    if action == "prepare-mpv":
        verify_source_manifest(root / "src/mpv", export["entries"])
    patch_set = hashlib.sha256(typed_json(owned_lock["patches"]).encode("utf-8")).hexdigest()
    require(export["patchSetSha256"] == patch_set, "prepare patch 集摘要不符")
    if action in ("materialize-deps", "build", "behavior"):
        sources = read_json(root / "logs/materialized-sources-v1.json")
        required_sources = {
            "status", "freezeReference", "sourceLockPath", "sourceLockSha256", "patches",
            "patchSetSha256", "materializerSha256", "prepareGoSha256", "materializeGoSha256",
            "prepareReceipt", "prepareReceiptSha256", "prepareBindingSha256", "sources",
            "originalSourceUnchanged",
        }
        validate_receipt_fields(sources, required_sources, "materialized receipt 字段不完整")
        require(sources["status"] == "MATERIALIZED_PATCHED_NOT_BUILT" and
                sources["freezeReference"] == FREEZE and
                sources["sourceLockSha256"] == go["sourceLockSha256"] and
                sources["sourceLockPath"] == "logs/source-lock-v1.json" and
                sources["materializerSha256"] == export["materializerSha256"] and
                sources["prepareGoSha256"] == export["prepareGoSha256"] and
                sources["materializeGoSha256"] == sha256(
                    SCOPE / ACTIONS[spec["phase"] + "-materialize-20261027-01"]["goName"]) and
                sources["patches"] == owned_lock["patches"] and sources["patchSetSha256"] == patch_set and
                sources["prepareReceipt"] == "logs/mpv-export-receipt-v1.json" and
                sources["prepareReceiptSha256"] == by_path["logs/mpv-export-receipt-v1.json"]["sha256"] and
                set(sources["sources"]) == SOURCE_NAMES and sources["originalSourceUnchanged"] is True,
                "materialized receipt 来源链不符")
        verify_sources(root, sources["sources"], owned_lock)
        prepare_binding = action_output(prepare_id) / "step-binding-v1.json"
        require(sources["prepareBindingSha256"] == sha256(prepare_binding),
                "materialized receipt 未绑定真实 prepare PASS/GONE")
    if action in ("build", "behavior"):
        build = read_json(root / "logs/build-receipt-v1.json")
        required_build = {
            "status", "freezeReference", "sourceLockPath", "sourceLockSha256", "patches",
            "patchSetSha256", "materializerSha256", "buildGoSha256", "sourcesReceipt",
            "sourcesReceiptSha256", "buildLogManifest", "buildLogManifestSha256",
            "prepareReceiptSha256", "library", "librarySha256", "originalSourceUnchanged",
        }
        validate_receipt_fields(build, required_build, "build receipt 字段不完整")
        require(build["status"] == "BUILT_LINKED_BEHAVIOR_NOT_RUN" and
                build["freezeReference"] == FREEZE and build["sourceLockSha256"] == go["sourceLockSha256"] and
                build["patches"] == owned_lock["patches"] and build["patchSetSha256"] == patch_set and
                build["sourceLockPath"] == "logs/source-lock-v1.json" and
                build["materializerSha256"] == export["materializerSha256"] and
                build["buildGoSha256"] == sha256(
                    SCOPE / ACTIONS[spec["phase"] + "-build-20261027-01"]["goName"]) and
                build["sourcesReceipt"] == "logs/materialized-sources-v1.json" and
                build["sourcesReceiptSha256"] == by_path["logs/materialized-sources-v1.json"]["sha256"] and
                build["prepareReceiptSha256"] == by_path["logs/mpv-export-receipt-v1.json"]["sha256"] and
                build["buildLogManifest"] == "logs/build-log-manifest-v1.json" and
                build["buildLogManifestSha256"] == by_path["logs/build-log-manifest-v1.json"]["sha256"] and
                build["library"] == spec["ownedRoot"] + "/prefix/lib/libmpv.so.2.5.0" and
                build["librarySha256"] == by_path["prefix/lib/libmpv.so.2.5.0"]["sha256"] and
                build["originalSourceUnchanged"] is True, "build receipt 来源链不符")
        verify_build_logs(root, owned_lock, spec)
    if action == "behavior":
        for path_key, sha_key in (("prepareReceipt", "prepareReceiptSha256"),
                                  ("sourcesReceipt", "sourcesReceiptSha256"),
                                  ("buildReceipt", "buildReceiptSha256"), ("library", "librarySha256")):
            require(by_path[go[path_key]]["sha256"] == go[sha_key], "行为 GO 产物摘要不符")
        result = read_json(root / ("tests/" + spec["runId"] + "/result.json"))
        verify_behavior(root, go, spec, result)
    return records


def helper_command(go, spec, go_path, deadline):
    common = ["--action-id", go["actionId"], "--action-deadline-monotonic", repr(deadline)]
    if spec["action"] == "behavior":
        return ["/usr/bin/python3", "-B", "-u", str(LINUX_PROJECT / RUNNER_REL), "run",
                "--go", str(go_path), "--run-id", spec["runId"], "--group", behavior_group(spec),
                "--source", str(LINUX_PROJECT / C_REL), *common]
    return ["/usr/bin/python3", "-B", "-u", str(LINUX_PROJECT / HELPER_REL), spec["action"],
            "--heavy-go", str(go_path), *common]


def process_is_heavy(name, command):
    name = name.casefold().removesuffix(".exe")
    exact = {"cc", "c++", "gcc", "g++", "clang", "clang++", "cc1", "cc1plus",
             "ninja", "make", "gmake", "cmake", "meson", "javac"}
    if name in exact:
        return True
    text = command.casefold()
    if name in {"java", "javaw"}:
        return any(token in text for token in ("org.gradle", "gradledaemon", "kotlincompiler"))
    if name.startswith("python") or name == "wsl":
        return any(token in text for token in (
            "materialize_and_build.py", "run_core_behavior_tests.py",
            "root_owned_action.py", "prepare_owned_cache_v1.py", "gradlew"))
    return False


def windows_resources_and_processes():
    require(os.name == "nt", "Windows Root 控制器只能在 Windows 运行")
    executable = shutil.which("pwsh")
    require(executable is not None, "缺 PowerShell 7，只读前验未运行")
    script = (
        "[Console]::OutputEncoding=[Text.UTF8Encoding]::new($false);"
        "$ErrorActionPreference='Stop';"
        "$o=Get-CimInstance Win32_OperatingSystem;"
        "$p=@(Get-CimInstance Win32_Process|ForEach-Object {"
        "[ordered]@{pid=[int]$_.ProcessId;name=[string]$_.Name;command=[string]$_.CommandLine}});"
        "[ordered]@{bootUtc=$o.LastBootUpTime.ToUniversalTime().ToString('o');"
        "freeMemoryBytes=[long]$o.FreePhysicalMemory*1024;processes=$p}|ConvertTo-Json -Depth 4 -Compress"
    )
    result = subprocess.run([executable, "-NoLogo", "-NoProfile", "-NonInteractive", "-Command", script],
                            capture_output=True, timeout=60, creationflags=subprocess.CREATE_NO_WINDOW)
    require(result.returncode == 0, "Windows 资源/进程只读采集失败")
    snapshot = json.loads(result.stdout.decode("utf-8-sig"), object_pairs_hook=reject_duplicate_keys)
    require(type(snapshot["freeMemoryBytes"]) is int and snapshot["freeMemoryBytes"] >= 4 * GIB,
            "Windows 可用内存不足 4GiB")
    disks = {letter: shutil.disk_usage(letter + ":/").free for letter in ("D", "E")}
    require(disks["D"] >= 10 * GIB and disks["E"] >= 5 * GIB,
            "Windows D/E 空间低于冻结门槛")
    heavy = [{"pid": row["pid"], "name": row["name"]}
             for row in snapshot["processes"] if process_is_heavy(row["name"], row["command"])]
    require(not heavy, "发现既有重任务，拒绝本次动作：" + typed_json(heavy))
    return {"freeMemoryBytes": snapshot["freeMemoryBytes"], "freeDiskBytes": disks,
            "windowsBootId": snapshot["bootUtc"]}, {"status": "NO_EXISTING_HEAVY", "matched": heavy}


def windows_process_identity(process):
    values = [ctypes.c_ulonglong() for _ in range(4)]
    kernel32 = ctypes.WinDLL("kernel32", use_last_error=True)
    kernel32.GetProcessTimes.argtypes = [ctypes.c_void_p] + [ctypes.POINTER(ctypes.c_ulonglong)] * 4
    kernel32.GetProcessTimes.restype = ctypes.c_int
    require(kernel32.GetProcessTimes(ctypes.c_void_p(int(process._handle)),
                                    *(ctypes.byref(value) for value in values)) != 0,
            "无法读取本次 Popen 创建时间")
    return {"pid": process.pid, "creationTime100ns": values[0].value,
            "observedMonotonic": time.monotonic()}


@contextmanager
def windows_mutex():
    require(os.name == "nt", "只有 Windows Root 可取得重任务 mutex")
    kernel32 = ctypes.WinDLL("kernel32", use_last_error=True)
    kernel32.CreateMutexW.argtypes = [ctypes.c_void_p, ctypes.c_int, ctypes.c_wchar_p]
    kernel32.CreateMutexW.restype = ctypes.c_void_p
    kernel32.WaitForSingleObject.argtypes = [ctypes.c_void_p, ctypes.c_ulong]
    kernel32.WaitForSingleObject.restype = ctypes.c_ulong
    kernel32.ReleaseMutex.argtypes = [ctypes.c_void_p]
    kernel32.ReleaseMutex.restype = ctypes.c_int
    kernel32.CloseHandle.argtypes = [ctypes.c_void_p]
    kernel32.CloseHandle.restype = ctypes.c_int
    handle = kernel32.CreateMutexW(None, 0, MUTEX_NAME)
    require(handle, "无法创建固定 OS mutex")
    acquired = False
    try:
        outcome = kernel32.WaitForSingleObject(handle, 30000)
        require(outcome == 0, "固定 OS mutex 未正常取得；超时/abandoned 均阻断")
        acquired = True
        yield
    finally:
        if acquired:
            kernel32.ReleaseMutex(handle)
        kernel32.CloseHandle(handle)


def ledger_rows(allow_missing=False):
    path = project_file(LEDGER_REL)
    if not path.exists():
        require(allow_missing, "持久 ledger 缺失")
        return []
    raw = path.read_bytes()
    require(raw and raw.endswith(b"\n") and b"\r" not in raw, "ledger 空、残行或换行不符")
    return validate_ledger_bytes(raw)


def validate_ledger_bytes(raw):
    require(raw and raw.endswith(b"\n") and b"\r" not in raw, "ledger 格式不符")
    rows, prior_sha = [], None
    for number, line in enumerate(raw.splitlines(), 1):
        require(line, "ledger 含空行")
        value = json.loads(line.decode("utf-8"), object_pairs_hook=reject_duplicate_keys,
                           parse_constant=lambda token: require(False, "ledger 含非有限数字：" + token))
        event = value.get("event")
        require(event in LEDGER_PAYLOAD, "ledger 含未知事件")
        exact_keys(value, LEDGER_BASE | LEDGER_PAYLOAD[event], "ledger 事件字段不符")
        require(value["sequence"] == number and value["previousEventSha256"] == prior_sha and
                value["planSha256"] == PLAN_SHA256 and value["scope"] == SCOPE_REL and
                value["projectRoot"] == WINDOWS_PROJECT.as_posix() and value["actionId"] in ACTIONS and
                value["ownedRoot"] == ACTIONS[value["actionId"]]["ownedRoot"] and
                SHA_PATTERN.fullmatch(value["goSha256"]) and
                value["controllerSha256"] == sha256(project_file(CONTROLLER_REL)) and
                value["supervisorSha256"] == sha256(project_file(SUPERVISOR_REL)),
                "ledger 链、计划、root 或 controller 身份不符")
        if not rows:
            require(event == "INITIALIZED" and value["actionId"] == FIRST_ACTION,
                    "ledger 缺合法首动作初始化")
        else:
            previous = rows[-1][0]
            allowed = {
                "INITIALIZED": {"PREPARED"}, "PREPARED": {"ACQUIRED", "BLOCKED", "RECOVERY_CLOSED"},
                "ACQUIRED": {"RELEASED", "BLOCKED", "RECOVERY_CLOSED"}, "RELEASED": {"PREPARED", "BLOCKED"},
                "BLOCKED": {"RECOVERY_CLOSED"}, "RECOVERY_CLOSED": {"PREPARED"},
            }[previous["event"]]
            require(event in allowed, "ledger 状态转移不符")
            if previous["event"] == "INITIALIZED":
                require(value["actionId"] == previous["actionId"] and
                        value["goSha256"] == previous["goSha256"],
                        "首次 INITIALIZED/PREPARED 身份不一致")
            if event == "PREPARED" and previous["event"] in {"RELEASED", "RECOVERY_CLOSED"}:
                require(ACTION_IDS.index(value["actionId"]) == ACTION_IDS.index(previous["actionId"]) + 1,
                        "ledger 禁止跳步或复用动作")
            if event in {"ACQUIRED", "RELEASED", "BLOCKED", "RECOVERY_CLOSED"}:
                require(value["actionId"] == previous["actionId"] and
                        value["goSha256"] == previous["goSha256"],
                        "ledger 同动作身份发生跳换")
        if event == "RELEASED":
            require(value["outerExit"] == 0 and type(value["releasedMonotonic"]) in (int,float) and
                    type(value["outerDeadlineMonotonic"]) in (int,float) and
                    math.isfinite(value["releasedMonotonic"]) and math.isfinite(value["outerDeadlineMonotonic"]) and
                    value["releasedMonotonic"] < value["outerDeadlineMonotonic"], "RELEASED 退出/期限不符")
            completion = read_json(checked_record(value["completion"]))
            result = read_json(checked_record(value["supervisorResult"]))
            require(completion.get("status") == "VERIFIED_PENDING_RELEASE" and
                    completion.get("actionId") == value["actionId"] and completion.get("goSha256") == value["goSha256"] and
                    completion.get("outerExit") == 0 and completion.get("ownedTerminal") == "GONE" and
                    completion.get("firstCause") is None and result.get("status") == "PASS" and
                    result.get("helperExit") == 0 and result.get("firstCause") is None and
                    result.get("firstGoneMonotonic") < result.get("monotonicDeadline") and
                    result.get("completedMonotonic") < result.get("monotonicDeadline"), "RELEASED 成功闭包不符")
            check_gone_result(result, {"actionId":value["actionId"],
                              "actionDeadlineSeconds":ACTIONS[value["actionId"]]["seconds"]}, value["goSha256"])
        if event == "RECOVERY_CLOSED":
            validate_recovery_event(value, prior_sha, rows[-1][0])
        prior_sha = hashlib.sha256(line + b"\n").hexdigest()
        rows.append((value, prior_sha))
    return rows


def validate_recovery_event(event, blocked_sha, prior=None):
    require(event["closedEventSha256"] == blocked_sha, "恢复关闭未绑定上一行")
    clearance_path = checked_record(event["clearance"])
    recovery_go_path = checked_record(event["recoveryGo"])
    clearance, recovery_go = read_json(clearance_path), read_json(recovery_go_path)
    require(prior is not None and prior["event"] in {"PREPARED", "ACQUIRED", "BLOCKED"} and
            clearance.get("closedActionId") == prior["actionId"] and clearance.get("ownedRoot") == prior["ownedRoot"] and
            clearance.get("closedWindowsBootId") == prior["windowsBootId"] and
            clearance.get("closedEvent") == prior["event"] and
            type(clearance.get("reviewer")) is str and bool(clearance["reviewer"]) and
            type(clearance.get("author")) is str and bool(clearance["author"]) and
            type(clearance.get("critical")) is int and type(clearance.get("required")) is int,
            "恢复审核未绑定旧身份/状态/独立作者")
    require(clearance.get("status") == "PASS_INDEPENDENT_RECOVERY_GONE_REVIEW" and
            clearance.get("planSha256") == PLAN_SHA256 and
            clearance.get("closedEventSha256") == blocked_sha and
            clearance.get("ownedTerminal") == "GONE" and clearance.get("outerTerminal") == "GONE" and
            clearance.get("critical") == 0 and clearance.get("required") == 0 and
            clearance.get("reviewer") != clearance.get("author"),
            "恢复关闭缺独立身份/GONE 审核")
    require(recovery_go.get("status") == "GO_CORE_S1_FENCE_RECOVERY" and
            recovery_go.get("planSha256") == PLAN_SHA256 and
            recovery_go.get("closedEventSha256") == blocked_sha and
            recovery_go.get("actionId") == event["actionId"] and
            recovery_go.get("ownedRoot") == event["ownedRoot"] and
            recovery_go.get("clearanceSha256") == event["clearance"]["sha256"] and
            recovery_go.get("controllerSha256") == event["controllerSha256"] and
            recovery_go.get("supervisorSha256") == event["supervisorSha256"],
            "恢复 GO 未绑定旧事件与独立关闭证据")
    if event["actionId"] == "diagnostic-tail-20261027-01":
        output_rel = SCOPE_REL + "/actions/" + event["actionId"] + "/"
        failed_path = checked_record(clearance["failedObserver"],output_rel+"worker-observer-failed-v4.json")
        binding_path = checked_record(clearance["failedBinding"],output_rel+"step-binding-v1.json")
        failed, binding = read_json(failed_path), read_json(binding_path)
        require(failed.get("status") == "FAILED_OBSERVER" and binding.get("status") == "FAILED" and
                failed.get("actionId") == binding.get("actionId") == event["actionId"] and
                failed.get("goSha256") == binding.get("goSha256") == event["goSha256"] and
                binding.get("ownedTerminal") == "GONE" and failed.get("stepBinding") == clearance["failedBinding"],
                "诊断恢复关闭缺精确失败observer/FAILED binding；PASS不得借恢复推进")
    expires = datetime.fromisoformat(recovery_go["expiresUtc"].replace("Z", "+00:00"))
    created = datetime.fromisoformat(event["createdUtc"].replace("Z", "+00:00"))
    require(expires.tzinfo is not None and created < expires, "恢复 GO 在写入时已过期")


def ledger_event(event, go, go_sha, boot_id, payload, rows):
    require(event in LEDGER_PAYLOAD and set(payload) == LEDGER_PAYLOAD[event],
            "待追加 ledger payload 字段不符")
    result = {
        "sequence": len(rows) + 1, "previousEventSha256": rows[-1][1] if rows else None,
        "event": event, "createdUtc": utc_now(), "planSha256": PLAN_SHA256,
        "controllerSha256": go["controllerSha256"], "supervisorSha256": go["supervisorSha256"],
        "projectRoot": WINDOWS_PROJECT.as_posix(), "scope": SCOPE_REL, "actionId": go["actionId"],
        "ownedRoot": go["ownedRoot"], "goSha256": go_sha, "windowsBootId": boot_id,
    }
    result.update(payload)
    raw = (typed_json(result) + "\n").encode("utf-8")
    return result, raw, hashlib.sha256(raw).hexdigest()


def append_event(event, go, go_sha, boot_id, payload):
    rows = ledger_rows()
    value, raw, digest = ledger_event(event, go, go_sha, boot_id, payload, rows)
    path = project_file(LEDGER_REL)
    before = path.read_bytes()
    require(validate_ledger_bytes(before) == rows, "写前 ledger 快照变化")
    validate_ledger_bytes(before + raw)  # 非法状态/恢复授权绝不先落盘。
    with path.open("ab") as stream:
        stream.write(raw)
        stream.flush()
        os.fsync(stream.fileno())
    require(ledger_rows()[-1] == (value, digest), "追加 ledger 后复读不一致")
    return digest


def prepare_ledger(go, go_sha, resources, heavy_gate):
    rows = ledger_rows(allow_missing=True)
    actions_dir = SCOPE / "actions"
    no_links(actions_dir)
    if not rows:
        require(go["actionId"] == FIRST_ACTION and not (PROJECT / LEDGER_REL).exists(),
                "只有首动作可初始化缺失 ledger；已有空文件不得接纳")
        require(not actions_dir.exists() or {p.name for p in actions_dir.iterdir()} <=
                {"wire-positive-current-59d-20261027-01"},
                "缺 ledger 但已有非V8失败归档输出")
        validate_v8_failure()
        actions_dir.mkdir(exist_ok=True)
        init, init_raw, init_sha = ledger_event(
            "INITIALIZED", go, go_sha, resources["windowsBootId"],
            {"initialState": "NO_PRIOR_ACTION_FRESH_GATES_PASSED",
             "resources": resources, "heavyGate": heavy_gate}, [])
        prepared, prepared_raw, prepared_sha = ledger_event(
            "PREPARED", go, go_sha, resources["windowsBootId"],
            {"go": file_record(SCOPE / ACTIONS[go["actionId"]]["goName"],
                               SCOPE_REL + "/" + ACTIONS[go["actionId"]]["goName"]),
             "sourceClosure": file_record(project_file(go["sourceClosure"]), go["sourceClosure"])},
            [(init, init_sha)])
        validate_ledger_bytes(init_raw + prepared_raw)
        with project_file(LEDGER_REL).open("xb") as stream:
            stream.write(init_raw + prepared_raw)
            stream.flush()
            os.fsync(stream.fileno())
        require(ledger_rows() == [(init, init_sha), (prepared, prepared_sha)],
                "首次 ledger 初始化复读不符")
        return prepared_sha
    require(rows[-1][0]["event"] in {"RELEASED", "RECOVERY_CLOSED"},
            "持久 fence 未关闭，禁止下一 heavy")
    return append_event(
        "PREPARED", go, go_sha, resources["windowsBootId"],
        {"go": file_record(SCOPE / ACTIONS[go["actionId"]]["goName"],
                           SCOPE_REL + "/" + ACTIONS[go["actionId"]]["goName"]),
         "sourceClosure": file_record(project_file(go["sourceClosure"]), go["sourceClosure"])})


def ready_identity(ready, go, go_sha):
    exact_keys(ready, {"status", "actionId", "ownedRoot", "goSha256", "planSha256",
                       "controllerSha256", "supervisorSha256", "linuxBootId", "supervisor",
                       "monotonicStart", "monotonicDeadline", "deadlineSeconds"},
               "supervisor-ready 字段不符")
    require(ready["status"] == "WAIT_ROOT_START" and ready["actionId"] == go["actionId"] and
            ready["ownedRoot"] == go["ownedRoot"] and ready["goSha256"] == go_sha and
            ready["planSha256"] == PLAN_SHA256 and
            ready["controllerSha256"] == go["controllerSha256"] and
            ready["supervisorSha256"] == go["supervisorSha256"] and
            ready["deadlineSeconds"] == go["actionDeadlineSeconds"] and
            type(ready["linuxBootId"]) is str and ready["linuxBootId"],
            "supervisor-ready 身份不符")
    exact_keys(ready["supervisor"], {"pid", "starttime", "pgid", "sid"}, "Linux supervisor 身份字段不符")
    require(all(type(v) is int and v > 0 for v in ready["supervisor"].values()) and
            type(ready["monotonicStart"]) in (int, float) and
            type(ready["monotonicDeadline"]) in (int, float) and
            math.isfinite(ready["monotonicStart"]) and math.isfinite(ready["monotonicDeadline"]) and
            abs(ready["monotonicDeadline"] - ready["monotonicStart"] -
                go["actionDeadlineSeconds"]) < 0.000001,
            "supervisor-ready 时钟或进程身份无效")


def check_gone_result(result, go, go_sha):
    require(result.get("actionId") == go["actionId"] and result.get("goSha256") == go_sha and
            result.get("planSha256") == PLAN_SHA256 and result.get("ownedTerminal") == "GONE" and
            result.get("subreaper") is True and result.get("uncertainty") == [] and
            result.get("goneProof", {}).get("liveOwned") == [] and
            result.get("goneProof", {}).get("groupMembers") == {} and
            result.get("goneProof", {}).get("directChildren") == [] and
            result.get("goneProof", {}).get("helperReaped") is True,
            "Linux supervisor 未证明全部 owned GONE")
    require(all(type(result.get(k)) in (int,float) and math.isfinite(result[k]) for k in
                ("monotonicStart", "monotonicDeadline", "completedMonotonic", "firstGoneMonotonic")) and
            result["monotonicStart"] <= result["firstGoneMonotonic"] <= result["completedMonotonic"],
            "Linux action 单调时钟不完整或无效")
    require(result.get("linuxBootId") == result.get("readyLinuxBootId") and
            result.get("monotonicDeadline") == result.get("monotonicStart") + go["actionDeadlineSeconds"],
            "Linux action boot/deadline 不一致")


def observe_same_process(process, deadline, timeout_callback, errors):
    # 不依赖任何证据写成功；同一对象的 poll/wait 失败也保持 lease，继续观察。
    timed_out = False
    while True:
        try:
            if process.poll() is not None:
                return process.wait()
            if time.monotonic() >= deadline and not timed_out:
                timed_out = True
                try:
                    timeout_callback()
                except BaseException as error:
                    errors.append(str(error))
            time.sleep(0.05)
        except BaseException as error:
            errors.append(str(error))


def validate_finalization(binding, action_id, released, released_sha):
    output = action_output(action_id)
    binding_path = output / "step-binding-v1.json"
    final = read_json(output / "step-finalization-v3.json")
    exact_keys(final, {"status", "planSha256", "actionId", "goSha256", "releasedEventSha256",
                       "outerDeadlineMonotonic", "postLinkMonotonic", "stepBinding",
                       "controllerSha256", "supervisorSha256"}, "finalization 字段不符")
    go_path = SCOPE / ACTIONS[action_id]["goName"]
    go = read_json(go_path)
    require(final["status"] == "PASS_FINALIZATION" and final["planSha256"] == PLAN_SHA256 and
            final["actionId"] == action_id and final["goSha256"] == binding["goSha256"] == released["goSha256"] == sha256(go_path) and
            final["releasedEventSha256"] == released_sha == binding["releasedEventSha256"] and
            final["outerDeadlineMonotonic"] == released["outerDeadlineMonotonic"] and
            type(final["postLinkMonotonic"]) in (int,float) and math.isfinite(final["postLinkMonotonic"]) and
            released["releasedMonotonic"] <= final["postLinkMonotonic"] < final["outerDeadlineMonotonic"] and
            final["stepBinding"] == file_record(binding_path,binding_path.relative_to(PROJECT).as_posix()) and
            read_json(binding_path) == binding and go.get("actionId") == action_id and
            go.get("actionDeadlineSeconds") == ACTIONS[action_id]["seconds"] and
            final["controllerSha256"] == binding["controllerSha256"] == released["controllerSha256"] == go["controllerSha256"] and
            final["supervisorSha256"] == binding["supervisorSha256"] == released["supervisorSha256"] == go["supervisorSha256"],
            "缺少精确、期限内的 post-link finalization；禁止后续heavy")
    return final


def write_finalization(path, value):
    # fsync 成功后才发布；不做发布后的清理写入。共享文件系统原子性仍未实机验证。
    raw = (json.dumps(value, ensure_ascii=False, indent=2, allow_nan=False)+"\n").encode("utf-8")
    pending = path.with_name(path.name+".pending")
    no_links(pending)
    with pending.open("xb") as stream:
        stream.write(raw)
        stream.flush()
        os.fsync(stream.fileno())
    os.link(pending, path, follow_symlinks=False)


def publish_pass_binding(path, binding, deadline):
    raw = (json.dumps(binding, ensure_ascii=False, indent=2, allow_nan=False)+"\n").encode("utf-8")
    pending = path.with_name(path.name+".pending")
    no_links(pending)
    with pending.open("xb") as stream:
        stream.write(raw)
        stream.flush()
        os.fsync(stream.fileno())
    require(time.monotonic() < deadline, "PASS 发布前已到期限")
    os.link(pending, path, follow_symlinks=False)
    post_link = time.monotonic()
    in_time = post_link < deadline
    final = {
        "status": "PASS_FINALIZATION" if in_time else "FAILED_POST_LINK_DEADLINE",
        "planSha256": PLAN_SHA256, "actionId": binding["actionId"], "goSha256": binding["goSha256"],
        "releasedEventSha256": binding["releasedEventSha256"],
        "outerDeadlineMonotonic": deadline, "postLinkMonotonic": post_link,
        "stepBinding": file_record(path,path.relative_to(PROJECT).as_posix()),
        "controllerSha256": binding["controllerSha256"], "supervisorSha256": binding["supervisorSha256"],
    }
    write_finalization(path.with_name("step-finalization-v3.json"),final)
    require(in_time, "PASS link 返回时已跨deadline；finalization失败或缺失均禁止后续heavy")


def release_success(output, binding, go, go_sha, boot_id, deadline):
    require(binding["outerExit"] == 0 and binding["ownedTerminal"] == "GONE" and
            binding["firstCause"] is None and time.monotonic() < deadline,
            "失败/超时不准产生 RELEASED/PASS")
    result = read_json(project_file(binding["supervisorResult"]["path"]))
    check_gone_result(result, go, go_sha)
    require(result["status"] == "PASS" and result["helperExit"] == 0 and result["firstCause"] is None and
            result["firstGoneMonotonic"] < result["monotonicDeadline"] and
            result["completedMonotonic"] < result["monotonicDeadline"], "helper 或期限未通过")
    completion_path = output / "completion-v2.json"
    completion = dict(binding, status="VERIFIED_PENDING_RELEASE")
    write_new_json(completion_path, completion)
    require(time.monotonic() < deadline, "completion 写入超时")
    digest = append_event("RELEASED", go, go_sha, boot_id, {
        "outerProcess": binding["outerProcess"], "outerExit": 0,
        "supervisorResult": binding["supervisorResult"],
        "completion": file_record(completion_path, completion_path.relative_to(PROJECT).as_posix()),
        "releasedMonotonic": time.monotonic(), "outerDeadlineMonotonic": deadline})
    require(time.monotonic() < deadline, "RELEASED 持久化超时")
    publish_pass_binding(output / "step-binding-v1.json", dict(binding, status="PASS", releasedEventSha256=digest), deadline)


def worker_action(go_path, action_id, launch):
    require(os.name == "nt" and Path(__file__).absolute() == WINDOWS_PROJECT / CONTROLLER_REL,
            "worker只接受固定根仓contract")
    go, go_sha, _ = validate_go(go_path,action_id)
    spec = ACTIONS[action_id]
    actual_parent = windows_pid_identity(os.getppid())
    validate_worker_launch(launch,go,go_sha,actual_parent,time.monotonic())
    validate_parent_entry(query_windows_parent_entry(actual_parent["pid"],launch["monotonicDeadline"]),
                          actual_parent,action_id,go_path)
    resources = launch["resources"]
    prepared_sha = launch["preparedEventSha256"]
    rows = ledger_rows()
    require(rows and rows[-1][1] == prepared_sha and rows[-1][0]["event"] == "PREPARED" and
            rows[-1][0]["actionId"] == action_id and rows[-1][0]["goSha256"] == go_sha,
            "worker缺父进程持久PREPARED")
    output = action_output(action_id)
    require(output.is_dir(), "worker不得自行创建动作输出/取得Root mutex")
    process = outer_identity = outer_exit = ready = supervisor_result = None
    first, errors = None, []
    blocked = False
    started = launch["monotonicStart"]
    deadline = launch["monotonicDeadline"]

    def safe(call):
        try:
            return call()
        except BaseException as error:
            errors.append(str(error))
            return None

    def latch(kind, message):
        nonlocal first
        if first is None:
            first = {"type":kind, "message":message, "monotonic":time.monotonic()}
            safe(lambda: write_new_json(output / "root-first-error-v1.json", first))

    def block():
        nonlocal blocked
        if not blocked:
            digest = safe(lambda: append_event("BLOCKED", go, go_sha, resources["windowsBootId"], {
                "outerProcess":outer_identity, "outerExit":outer_exit,
                "firstCause":first or {"type":"UNKNOWN", "message":"证据写入失败"}}))
            blocked = digest is not None

    def stop():
        latch("OUTER_OBSERVATION_TIMEOUT", "期限到期；持有原句柄直到退出")
        safe(lambda: write_new_json(output / "stop-request-v1.json", {
            "status":"STOP_OWNED_HELPER", "actionId":action_id, "goSha256":go_sha, "firstCause":first}))
        block()

    try:
        wsl = Path(os.environ.get("SystemRoot", "C:/Windows")) / "System32/wsl.exe"
        require(wsl.is_file(), "缺固定 Windows wsl.exe")
        argv = [str(wsl), "-d", "Ubuntu", "--exec", "/usr/bin/python3", "-B", "-u",
                str(LINUX_PROJECT / SUPERVISOR_REL), "--action-id", action_id,
                "--go", str(LINUX_PROJECT / SCOPE_REL / spec["goName"]), "--go-sha256", go_sha,
                "--prepared-event-sha256", prepared_sha]
        write_new_json(output / "outer-command-v1.json", {"argv":argv, "cwd":str(PROJECT)})
        with (output / "outer-stdout.log").open("xb") as stdout, (output / "outer-stderr.log").open("xb") as stderr:
            process = subprocess.Popen(argv, cwd=PROJECT, stdout=stdout, stderr=stderr,
                                       creationflags=subprocess.CREATE_NO_WINDOW)
            outer_identity = windows_process_identity(process)
            ready_path = output / "supervisor-ready-v1.json"
            while not ready_path.exists():
                require(process.poll() is None, "WSL 在 ready 前退出")
                require(time.monotonic() < started+min(60,spec["seconds"]), "ready 握手超时")
                time.sleep(0.02)
            ready = read_json(ready_path)
            ready_identity(ready,go,go_sha)
            acquired = append_event("ACQUIRED", go, go_sha, resources["windowsBootId"], {
                "outerProcess":outer_identity,
                "supervisorReady":file_record(ready_path,ready_path.relative_to(PROJECT).as_posix())})
            write_new_json(output / "start-permit-v1.json", {
                "status":"START_ONE_HELPER", "actionId":action_id, "ownedRoot":go["ownedRoot"],
                "goSha256":go_sha, "preparedEventSha256":prepared_sha, "acquiredEventSha256":acquired,
                "outerProcess":outer_identity, "supervisorReadySha256":sha256(ready_path),
                "controllerSha256":go["controllerSha256"], "supervisorSha256":go["supervisorSha256"]})
            outer_exit = observe_same_process(process, deadline, stop, errors)
        require(not errors and first is None, "外层观察或证据失败")
    except BaseException as error:
        latch(type(error).__name__,str(error))
        safe(lambda: write_new_json(output / "stop-request-v1.json", {
            "status":"STOP_OWNED_HELPER", "actionId":action_id, "goSha256":go_sha,"firstCause":first}))
        block()
    finally:
        # 先无条件观察原 Process，再做可能失败的终态证据写入；mutex 仍在外层持有。
        if process is not None:
            outer_exit = observe_same_process(process, deadline, stop, errors)
        result_path = output / "supervisor-result-v1.json"
        owned_terminal = "UNKNOWN_BLOCK_NEXT_HEAVY"
        try:
            supervisor_result = read_json(result_path)
            check_gone_result(supervisor_result,go,go_sha)
            require(ready is not None and supervisor_result["linuxBootId"] == ready["linuxBootId"] and
                    supervisor_result["supervisor"] == ready["supervisor"] and
                    supervisor_result["monotonicStart"] == ready["monotonicStart"] and
                    supervisor_result["monotonicDeadline"] == ready["monotonicDeadline"], "ready/result 身份变化")
            owned_terminal = "GONE"
            require(first is None and not errors and outer_exit == 0 and time.monotonic() < deadline and
                    not (output / "supervisor-write-overrun-v1.json").exists(), "外层失败或期限不符")
            _, after = input_identities(spec)
            require(after == go["inputIdentities"] and sha256(go_path) == go_sha and
                    sha256(project_file(CONTROLLER_REL)) == go["controllerSha256"] and
                    sha256(project_file(SUPERVISOR_REL)) == go["supervisorSha256"], "后验输入变化")
            artifacts = artifact_records(go,spec)
            binding = {"status":"VERIFIED_PENDING_RELEASE", "planSha256":PLAN_SHA256,
                "actionId":action_id,"action":spec["action"],"ownedRoot":go["ownedRoot"],
                "ownedTerminal":"GONE","goSha256":go_sha,"preparedEventSha256":prepared_sha,
                "outerProcess":outer_identity,"outerExit":outer_exit,
                "supervisorResult":file_record(result_path,result_path.relative_to(PROJECT).as_posix()),
                "inputIdentities":go["inputIdentities"],"artifacts":artifacts,"firstCause":None,
                "controllerSha256":go["controllerSha256"],"supervisorSha256":go["supervisorSha256"],
                "linuxBootId":ready["linuxBootId"],"createdUtc":utc_now()}
            write_new_json(output / "root-process-v2.json", {
                "actionId":action_id,"outerProcess":outer_identity,"outerExit":outer_exit,
                "sameProcessHandleWaitedToExit":process is not None and outer_exit is not None,
                "ownedTerminal":owned_terminal,"firstCause":first,"evidenceErrors":errors,
                "completedMonotonic":time.monotonic(),"outerDeadlineMonotonic":deadline})
            release_success(output,binding,go,go_sha,resources["windowsBootId"],deadline)
        except BaseException as error:
            latch(type(error).__name__,str(error))
            block()
            safe(lambda: write_new_json(output / "step-binding-v1.json", {
                "status":"FAILED","planSha256":PLAN_SHA256,"actionId":action_id,
                "ownedRoot":go["ownedRoot"],"ownedTerminal":owned_terminal,"goSha256":go_sha,
                "outerProcess":outer_identity,"outerExit":outer_exit,"firstCause":first,
                "evidenceErrors":errors,"createdUtc":utc_now()}))
        if first is not None and not (output / "root-process-v2.json").exists():
            safe(lambda: write_new_json(output / "root-process-v2.json", {
            "actionId":action_id,"outerProcess":outer_identity,"outerExit":outer_exit,
            "sameProcessHandleWaitedToExit": process is not None and outer_exit is not None,
            "ownedTerminal":owned_terminal,"firstCause":first,"evidenceErrors":errors,
            "completedMonotonic":time.monotonic(),"outerDeadlineMonotonic":deadline}))
    return 0 if first is None and not errors else 1



def exact_process_identity(value):
    exact_keys(value, {"pid", "creationTime100ns"}, "Windows Process 创建身份字段不符")
    require(all(type(v) is int and v > 0 for v in value.values()), "Windows Process 创建身份无效")
    return value


def creation_identity(process):
    value = windows_process_identity(process)
    return exact_process_identity({key:value[key] for key in ("pid", "creationTime100ns")})


def windows_pid_identity(pid):
    require(os.name == "nt" and type(pid) is int and pid > 0, "只查询明确Windows PID身份")
    kernel32 = ctypes.WinDLL("kernel32", use_last_error=True)
    kernel32.OpenProcess.argtypes = [ctypes.c_ulong, ctypes.c_int, ctypes.c_ulong]
    kernel32.OpenProcess.restype = ctypes.c_void_p
    kernel32.GetProcessTimes.argtypes = [ctypes.c_void_p] + [ctypes.POINTER(ctypes.c_ulonglong)]*4
    kernel32.GetProcessTimes.restype = ctypes.c_int
    kernel32.CloseHandle.argtypes = [ctypes.c_void_p]
    kernel32.CloseHandle.restype = ctypes.c_int
    handle = kernel32.OpenProcess(0x1000 | 0x100000, 0, pid)
    require(handle, "无法查询指定Windows Process")
    try:
        values = [ctypes.c_ulonglong() for _ in range(4)]
        require(kernel32.GetProcessTimes(handle, *(ctypes.byref(v) for v in values)), "读取Process创建时间失败")
        return exact_process_identity({"pid":pid,"creationTime100ns":values[0].value})
    finally:
        kernel32.CloseHandle(handle)


def windows_command_line_to_argv(command_line):
    require(os.name == "nt" and type(command_line) is str and bool(command_line.strip()), "父进程命令行不可用")
    shell32 = ctypes.WinDLL("shell32", use_last_error=True)
    kernel32 = ctypes.WinDLL("kernel32", use_last_error=True)
    shell32.CommandLineToArgvW.argtypes = [ctypes.c_wchar_p,ctypes.POINTER(ctypes.c_int)]
    shell32.CommandLineToArgvW.restype = ctypes.POINTER(ctypes.c_wchar_p)
    kernel32.LocalFree.argtypes = [ctypes.c_void_p]
    kernel32.LocalFree.restype = ctypes.c_void_p
    count = ctypes.c_int()
    values = shell32.CommandLineToArgvW(command_line,ctypes.byref(count))
    require(values and count.value > 0,"Windows解析父命令行失败")
    try:
        return [values[index] for index in range(count.value)]
    finally:
        kernel32.LocalFree(ctypes.cast(values,ctypes.c_void_p))


def query_windows_parent_entry(pid, deadline):
    # Win32_Process.CommandLine/ExecutablePath与GetProcessTimes创建身份前后核对。
    # 来源：https://learn.microsoft.com/en-us/windows/win32/cimwin32prov/win32-process
    before = windows_pid_identity(pid)
    kernel32 = ctypes.WinDLL("kernel32", use_last_error=True)
    kernel32.GetSystemDirectoryW.argtypes = [ctypes.c_wchar_p,ctypes.c_uint]
    kernel32.GetSystemDirectoryW.restype = ctypes.c_uint
    buffer = ctypes.create_unicode_buffer(32768)
    size = kernel32.GetSystemDirectoryW(buffer,len(buffer))
    require(0 < size < len(buffer),"Windows系统目录查询失败")
    system = Path(buffer.value)
    # 本机已只读发现的PS7固定路径优先；仅未安装时回退Windows平台自带入口。
    powershell7 = Path("D:/Dev/PowerShell/7.6.4/pwsh.exe")
    no_links(powershell7)
    powershell = powershell7 if powershell7.is_file() else system / "WindowsPowerShell/v1.0/powershell.exe"
    no_links(powershell)
    require(powershell.is_file(),"缺少已绑定PowerShell WMI查询入口")
    remaining = deadline-time.monotonic()
    require(remaining > 0,"父命令行查询前已到原deadline")
    script = (
        "$ErrorActionPreference='Stop';"
        "[Console]::OutputEncoding=[Text.UTF8Encoding]::new($false);"
        "$p=@(CimCmdlets\\Get-CimInstance -ClassName Win32_Process -Filter 'ProcessId="+str(pid)+"');"
        "if($p.Count -ne 1){throw 'Parent Process not unique'};"
        "[ordered]@{pid=[int]$p[0].ProcessId;executablePath=[string]$p[0].ExecutablePath;"
        "commandLine=[string]$p[0].CommandLine}|ConvertTo-Json -Compress"
    )
    environment = os.environ.copy()
    environment["PSModulePath"] = str(powershell.parent / "Modules") + os.pathsep + str(system / "WindowsPowerShell/v1.0/Modules")
    value = subprocess.run([str(powershell),"-NoLogo","-NoProfile","-NonInteractive","-Command",script],
                           capture_output=True,timeout=min(10,remaining),env=environment,
                           creationflags=subprocess.CREATE_NO_WINDOW)
    after = windows_pid_identity(pid)
    require(value.returncode == 0 and before == after,"查询父命令行失败或PID创建身份变化")
    row = json.loads(value.stdout.decode("utf-8-sig"),object_pairs_hook=reject_duplicate_keys)
    exact_keys(row,{"pid","executablePath","commandLine"},"Windows父命令行查询字段不符")
    require(row["pid"] == pid and time.monotonic() < deadline,"父命令行查询身份或原deadline不符")
    return {"process":after,"executablePath":row["executablePath"],"commandLine":row["commandLine"]}


def parent_entry_argv(action_id, go_path):
    require(action_id in ACTIONS,"父入口actionId未冻结")
    return [sys.executable,"-B","-u",str(WINDOWS_PROJECT / CONTROLLER_REL),
            "--action-id",action_id,"--go",str(Path(go_path).absolute())]


def validate_parent_entry(proof, actual_parent, action_id, go_path):
    exact_keys(proof,{"process","executablePath","commandLine"},"父入口证明字段不符")
    exact_process_identity(actual_parent)
    require(proof["process"] == actual_parent,"父入口证明未绑定实际创建身份")
    argv = windows_command_line_to_argv(proof["commandLine"])
    expected = parent_entry_argv(action_id,go_path)
    canonical = lambda value: os.path.normcase(os.path.abspath(value))
    require(type(proof["executablePath"]) is str and
            canonical(proof["executablePath"]) == canonical(sys.executable) and len(argv) == 8 and
            canonical(argv[0]) == canonical(expected[0]) and argv[1:3] == expected[1:3] and
            canonical(argv[3]) == canonical(expected[3]) and
            argv[4:7] == expected[4:7] and
            Path(argv[7]).is_absolute() and canonical(argv[7]) == canonical(expected[7]),
            "实际父Process不是固定Root父入口及同一action/GO；拒绝直接worker调用")
    return proof


def validate_worker_launch(launch, go, go_sha, actual_parent, now):
    exact_keys(launch, {"status", "actionId", "goSha256", "preparedEventSha256", "windowsBootId",
                        "parentProcess", "monotonicStart", "monotonicDeadline", "deadlineSeconds",
                        "controllerSha256", "workerSha256", "supervisorSha256", "observerProtocol", "resources"},
               "worker launch 字段不符")
    exact_process_identity(actual_parent)
    require(launch["status"] == "WAIT_EXACT_CHILD_READY" and
            launch["actionId"] == go["actionId"] and launch["goSha256"] == go_sha and
            launch["parentProcess"] == actual_parent and
            launch["observerProtocol"] == go["observerProtocol"] == OBSERVER_PROTOCOL and
            all(launch[key] == go[key] for key in ("controllerSha256","workerSha256","supervisorSha256")) and
            type(launch["windowsBootId"]) is str and bool(launch["windowsBootId"]) and
            type(launch["preparedEventSha256"]) is str and SHA_PATTERN.fullmatch(launch["preparedEventSha256"]) and
            launch["resources"].get("windowsBootId") == launch["windowsBootId"], "worker launch 来源或父身份不符")
    require(all(type(launch[k]) in (int,float) and math.isfinite(launch[k]) for k in
                ("monotonicStart","monotonicDeadline")) and
            launch["deadlineSeconds"] == go["actionDeadlineSeconds"] == ACTIONS[go["actionId"]]["seconds"] and
            launch["monotonicDeadline"] == launch["monotonicStart"] + launch["deadlineSeconds"] and
            launch["monotonicStart"] <= now < launch["monotonicDeadline"], "worker 原deadline无效或已到期")
    return launch


def validate_worker_ready(ready, launch, launch_sha, actual_child):
    exact_process_identity(actual_child)
    exact_keys(ready, {"status","actionId","goSha256","launchSha256","parentProcess","childProcess",
                       "monotonicStart","monotonicDeadline","controllerSha256","workerSha256","supervisorSha256","parentEntry"},
               "worker ready 字段不符")
    require(ready["status"] == "WAIT_PARENT_START_PERMIT" and ready["launchSha256"] == launch_sha and
            ready["childProcess"] == actual_child and
            all(ready[key] == launch[key] for key in ("actionId","goSha256","parentProcess","monotonicStart",
                    "monotonicDeadline","controllerSha256","workerSha256","supervisorSha256")),
            "worker ready未绑定真实child创建身份/原deadline")
    validate_parent_entry(ready["parentEntry"],launch["parentProcess"],launch["actionId"],
                          SCOPE / ACTIONS[launch["actionId"]]["goName"])


def validate_worker_permit(permit, launch, launch_sha, ready, ready_sha, actual_parent, actual_child, now):
    exact_keys(permit, {"status","actionId","goSha256","preparedEventSha256","launchSha256","readySha256",
                        "parentProcess","childProcess","monotonicStart","monotonicDeadline","observerProtocol"},
               "worker启动许可字段不符")
    validate_worker_ready(ready,launch,launch_sha,actual_child)
    require(permit["status"] == "START_ONE_EXACT_WINDOWS_WORKER" and
            permit["launchSha256"] == launch_sha and permit["readySha256"] == ready_sha and
            permit["parentProcess"] == launch["parentProcess"] == actual_parent and
            permit["childProcess"] == actual_child == ready["childProcess"] and
            all(permit[key] == launch[key] for key in ("actionId","goSha256","preparedEventSha256",
                                                     "monotonicStart","monotonicDeadline","observerProtocol")) and
            launch["monotonicStart"] <= now < launch["monotonicDeadline"],
            "worker缺少绑定父/子Process身份的许可，或原deadline已到期")
    return launch["monotonicStart"], launch["monotonicDeadline"]


def wait_worker_exit(process, deadline):
    errors = []
    timed_out = time.monotonic() >= deadline
    try:
        code = process.wait(timeout=max(0,deadline-time.monotonic()))
        observed = time.monotonic()  # 必须紧接同一Popen.wait返回，不做I/O或后验再采样。
    except BaseException as error:
        errors.append({"type":type(error).__name__,"message":str(error)})
        timed_out = timed_out or isinstance(error,subprocess.TimeoutExpired)
        code = observe_same_process(process,deadline,lambda:None,errors)
        observed = time.monotonic()
    return {"exitCode":code,"exitObservedMonotonic":observed,"deadlineHit":timed_out,
            "waitErrors":errors,"sameProcessHandleWaitedToExit":True}


def worker_exit_receipt(launch, launch_record, ready_record, permit_record, child, observation,
                        go_record, released, released_sha, binding_record, final_record):
    exact_process_identity(child)
    require(observation.get("sameProcessHandleWaitedToExit") is True and
            observation.get("exitCode") == 0 and observation.get("waitErrors") == [] and
            observation.get("deadlineHit") is False and
            type(observation.get("exitObservedMonotonic")) in (int,float) and
            math.isfinite(observation["exitObservedMonotonic"]) and
            launch["monotonicStart"] <= observation["exitObservedMonotonic"] < launch["monotonicDeadline"],
            "worker未被同一父句柄确认原期限内exit0")
    require(released["event"] == "RELEASED" and released["actionId"] == launch["actionId"] and
            released["goSha256"] == launch["goSha256"] == go_record["sha256"] and
            released["outerDeadlineMonotonic"] == launch["monotonicDeadline"] and
            released["releasedMonotonic"] <= observation["exitObservedMonotonic"] and
            all(released[key] == launch[key] for key in ("controllerSha256","supervisorSha256","windowsBootId")),
            "worker退出事实未绑定原RELEASED/GO/boot/deadline")
    return {
        "status":"OBSERVED_WORKER_EXIT_BEFORE_ORIGINAL_DEADLINE", "planSha256":PLAN_SHA256,
        "observerProtocol":OBSERVER_PROTOCOL,"actionId":launch["actionId"],"goSha256":launch["goSha256"],
        "go":go_record,"windowsBootId":launch["windowsBootId"],"parentProcess":launch["parentProcess"],
        "childProcess":child,"monotonicStart":launch["monotonicStart"],"monotonicDeadline":launch["monotonicDeadline"],
        "deadlineSeconds":launch["deadlineSeconds"],"childExitCode":observation["exitCode"],
        "exitObservedMonotonic":observation["exitObservedMonotonic"],"waitErrors":[],
        "sameProcessHandleWaitedToExit":True,"preparedEventSha256":launch["preparedEventSha256"],
        "releasedEventSha256":released_sha,"stepBinding":binding_record,"finalization":final_record,
        "launch":launch_record,"ready":ready_record,"permit":permit_record,
        "controllerSha256":launch["controllerSha256"],"workerSha256":launch["workerSha256"],
        "supervisorSha256":launch["supervisorSha256"],
        "evidenceBoundary":"POST_EXIT_EXTERNAL_FACT_RECORD_NOT_ACTION_DEADLINE_EXTENSION",
    }


def observer_file_records(action_id):
    output = action_output(action_id)
    records = {}
    for key,name in (("launch","worker-launch-v4.json"),("ready","worker-ready-v4.json"),
                     ("permit","worker-start-permit-v4.json"),("stepBinding","step-binding-v1.json"),
                     ("finalization","step-finalization-v3.json")):
        path = output / name
        no_links(path)
        records[key] = file_record(path,path.relative_to(PROJECT).as_posix()) if path.exists() else None
    return records


def recorded_worker_inputs(receipt, action_id, rows):
    # 后验只核父进程已经验证过的原件；Linux读取方不重新调用Windows WMI。
    parent,child = exact_process_identity(receipt["parentProcess"]),exact_process_identity(receipt["childProcess"])
    records = observer_file_records(action_id)
    require(all(receipt[key] == value for key,value in records.items()) and
            all(records[key] is not None for key in ("launch","ready","permit","stepBinding")),
            "observer未精确绑定现存launch/ready/permit/binding/finalization")
    go_path = checked_record(receipt["go"],SCOPE_REL+"/"+ACTIONS[action_id]["goName"])
    go = read_json(go_path)
    exact_keys(go,GO_FIELDS | (TEST_GO_FIELDS if ACTIONS[action_id]["action"] == "behavior" else set()),
               "前序observer的GO字段不符")
    require(go["actionId"] == action_id and receipt["goSha256"] == receipt["go"]["sha256"] and
            go["observerProtocol"] == OBSERVER_PROTOCOL and
            all(go[field] == receipt[field] == sha256(project_file(relative)) for relative,field in
                ((CONTROLLER_REL,"controllerSha256"),(WORKER_REL,"workerSha256"),(SUPERVISOR_REL,"supervisorSha256"))),
            "observer的GO/控制器原件身份不符")
    launch = read_json(checked_record(records["launch"]))
    validate_worker_launch(launch,go,receipt["goSha256"],parent,launch["monotonicStart"])
    ready = read_json(checked_record(records["ready"]))
    expected_ready = {"status":"WAIT_PARENT_START_PERMIT","actionId":action_id,"goSha256":receipt["goSha256"],
        "launchSha256":records["launch"]["sha256"],"parentProcess":parent,"childProcess":child,
        **{key:launch[key] for key in ("monotonicStart","monotonicDeadline","controllerSha256","workerSha256","supervisorSha256")}}
    exact_keys(ready,set(expected_ready)|{"parentEntry"},"observer的ready字段不符")
    proof = ready["parentEntry"]
    exact_keys(proof,{"process","executablePath","commandLine"},"observer的父入口证明字段不符")
    require({key:ready[key] for key in expected_ready} == expected_ready and proof["process"] == parent and
            all(type(proof[key]) is str and bool(proof[key].strip()) for key in ("executablePath","commandLine")),
            "observer的ready/父入口创建身份不符")
    permit = read_json(checked_record(records["permit"]))
    expected_permit = {"status":"START_ONE_EXACT_WINDOWS_WORKER","launchSha256":records["launch"]["sha256"],
        "readySha256":records["ready"]["sha256"],"parentProcess":parent,"childProcess":child,
        **{key:launch[key] for key in ("actionId","goSha256","preparedEventSha256","monotonicStart","monotonicDeadline","observerProtocol")}}
    require(permit == expected_permit,"observer的许可未绑定原父/子进程与deadline")
    prepared = [(value,digest) for value,digest in rows if value["event"] == "PREPARED" and value["actionId"] == action_id]
    require(len(prepared) == 1 and prepared[0][1] == launch["preparedEventSha256"] and
            prepared[0][0]["go"] == receipt["go"] and
            prepared[0][0]["goSha256"] == launch["goSha256"] and
            all(prepared[0][0][key] == launch[key] for key in ("windowsBootId","controllerSha256","supervisorSha256")),
            "observer未绑定唯一原PREPARED事件")
    return launch,records


def validate_success_worker_observer(receipt, binding, action_id, released, rows):
    failed_path = action_output(action_id) / "worker-observer-failed-v4.json"
    no_links(failed_path)
    require(not failed_path.exists(),
            "同一动作已有失败observer，不得消费成功候选")
    launch,records = recorded_worker_inputs(receipt,action_id,rows)
    require(records["finalization"] is not None and read_json(checked_record(records["stepBinding"])) == binding,
            "成功observer缺精确binding/finalization")
    final = read_json(checked_record(records["finalization"]))
    observation = {"sameProcessHandleWaitedToExit":receipt["sameProcessHandleWaitedToExit"],
        "exitCode":receipt["childExitCode"],"waitErrors":receipt["waitErrors"],"deadlineHit":False,
        "exitObservedMonotonic":receipt["exitObservedMonotonic"]}
    expected = worker_exit_receipt(launch,records["launch"],records["ready"],records["permit"],
        receipt["childProcess"],observation,receipt["go"],released,binding["releasedEventSha256"],
        records["stepBinding"],records["finalization"])
    require(receipt == expected and final["postLinkMonotonic"] <= receipt["exitObservedMonotonic"],
            "缺少绑定同一worker原期限内退出的成功observer；禁止下一动作")


def worker_failure_receipt(launch, go_record, child, observation, records, first):
    exact_process_identity(launch["parentProcess"])
    exact_process_identity(child)
    exact_keys(observation,{"exitCode","exitObservedMonotonic","deadlineHit","waitErrors","sameProcessHandleWaitedToExit"},
               "失败observer退出观察字段不符")
    exact_keys(first,{"type","message"},"失败observer首错字段不符")
    require(observation["sameProcessHandleWaitedToExit"] is True and type(observation["exitCode"]) is int and
            type(observation["deadlineHit"]) is bool and type(observation["waitErrors"]) is list and
            type(observation["exitObservedMonotonic"]) in (int,float) and
            math.isfinite(observation["exitObservedMonotonic"]) and
            launch["monotonicStart"] <= observation["exitObservedMonotonic"] and
            all(type(first[key]) is str for key in first) and bool(first["type"]) and
            go_record["sha256"] == launch["goSha256"] and records["launch"] is not None,
            "失败observer缺同一Popen实际退出或原GO/launch")
    return {"status":"FAILED_OBSERVER","planSha256":PLAN_SHA256,"observerProtocol":OBSERVER_PROTOCOL,
        "actionId":launch["actionId"],"goSha256":launch["goSha256"],"go":go_record,
        "windowsBootId":launch["windowsBootId"],"parentProcess":launch["parentProcess"],"childProcess":child,
        "monotonicStart":launch["monotonicStart"],"monotonicDeadline":launch["monotonicDeadline"],
        "deadlineSeconds":launch["deadlineSeconds"],"preparedEventSha256":launch["preparedEventSha256"],
        "observation":observation,"firstCause":first,**records,
        **{key:launch[key] for key in ("controllerSha256","workerSha256","supervisorSha256")},
        "evidenceBoundary":"POST_EXIT_FAILURE_FACT_NOT_PASS_NOT_DEADLINE_EXTENSION"}


def validate_failed_worker_observer(receipt, binding, action_id, rows):
    require(action_id == "diagnostic-tail-20261027-01" and binding.get("status") == "FAILED" and
            binding.get("actionId") == action_id and binding.get("planSha256") == PLAN_SHA256 and
            binding.get("ownedRoot") == ACTIONS[action_id]["ownedRoot"] and binding.get("ownedTerminal") == "GONE",
            "失败observer仅可供已独立关闭的诊断FAILED/GONE恢复，不得替代PASS")
    success_path = action_output(action_id) / "worker-observer-v4.json"
    no_links(success_path)
    require(not success_path.exists(),
            "失败恢复不得混用成功observer候选")
    launch,records = recorded_worker_inputs(receipt,action_id,rows)
    require(binding.get("goSha256") == launch["goSha256"] and
            read_json(checked_record(records["stepBinding"])) == binding,
            "失败observer未绑定当前精确FAILED binding")
    expected = worker_failure_receipt(launch,receipt["go"],receipt["childProcess"],receipt["observation"],records,receipt["firstCause"])
    require(receipt == expected and receipt["observation"]["exitCode"] != 0,
            "失败observer身份/退出观察/文件记录不符，或FAILED binding的worker未非零退出")


def publish_observer_receipt(path, receipt):
    # 这份外部观察材料在worker退出后发布；它不为worker加时，也不自证父进程的退出。
    write_finalization(path,receipt)


def worker_entry(go_path, action_id, launch_path, launch_sha):
    require(os.name == "nt", "Windows worker仅允许Windows")
    go,go_sha,_ = validate_go(go_path,action_id)
    output = action_output(action_id)
    require(launch_path.absolute() == (output / "worker-launch-v4.json").absolute() and
            sha256(launch_path) == launch_sha,"worker launch路径或摘要不符")
    launch = read_json(launch_path)
    parent = windows_pid_identity(os.getppid())
    child = windows_pid_identity(os.getpid())
    validate_worker_launch(launch,go,go_sha,parent,time.monotonic())
    parent_entry = validate_parent_entry(query_windows_parent_entry(parent["pid"],launch["monotonicDeadline"]),
                                         parent,action_id,go_path)
    rows = ledger_rows()
    require(rows and rows[-1][1] == launch["preparedEventSha256"] and
            rows[-1][0]["event"] == "PREPARED" and rows[-1][0]["actionId"] == action_id,
            "worker启动前无父进程PREPARED")
    ready = {"status":"WAIT_PARENT_START_PERMIT","actionId":action_id,"goSha256":go_sha,
             "launchSha256":launch_sha,"parentProcess":parent,"childProcess":child,"parentEntry":parent_entry,
             "monotonicStart":launch["monotonicStart"],"monotonicDeadline":launch["monotonicDeadline"],
             "controllerSha256":go["controllerSha256"],"workerSha256":go["workerSha256"],
             "supervisorSha256":go["supervisorSha256"]}
    ready_path = output / "worker-ready-v4.json"
    write_new_json(ready_path,ready)
    permit_path = output / "worker-start-permit-v4.json"
    while not permit_path.exists():
        require(time.monotonic() < launch["monotonicDeadline"],"等待父worker许可已到原deadline")
        require(windows_pid_identity(os.getppid()) == parent,"等待期间实际父Process身份变化")
        time.sleep(0.02)
    permit = read_json(permit_path)
    validate_worker_permit(permit,launch,launch_sha,ready,sha256(ready_path),
                           windows_pid_identity(os.getppid()),windows_pid_identity(os.getpid()),time.monotonic())
    require(sha256(launch_path) == launch_sha,"worker准入时launch变化")
    return worker_action(go_path,action_id,launch)


def run_action(go_path, action_id):
    require(os.name == "nt" and Path(__file__).absolute() == WINDOWS_PROJECT / CONTROLLER_REL,
            "父观察器只接受固定Windows Root入口")
    # 唯一Root named mutex由父持有；worker不再次取得它。
    with windows_mutex():
        rows = ledger_rows(allow_missing=True)
        if rows:
            require(rows[-1][0]["event"] in {"RELEASED","RECOVERY_CLOSED"},"持久fence尚未关闭")
        go,go_sha,_ = validate_go(go_path,action_id)
        spec = ACTIONS[action_id]
        resources,heavy_gate = windows_resources_and_processes()
        root = local_root(spec)
        no_links(root)
        require(not root.exists() if spec["action"] == "prepare-mpv" else root.is_dir(),"owned root状态不符")
        prepared_sha = prepare_ledger(go,go_sha,resources,heavy_gate)
        output = action_output(action_id)
        no_links(output)
        output.mkdir()
        started = time.monotonic()
        deadline = started + spec["seconds"]
        process = child = observation = ready = None
        first = None
        launch = {
            "status":"WAIT_EXACT_CHILD_READY","actionId":action_id,"goSha256":go_sha,
            "preparedEventSha256":prepared_sha,"windowsBootId":resources["windowsBootId"],
            "parentProcess":windows_pid_identity(os.getpid()),"monotonicStart":started,
            "monotonicDeadline":deadline,"deadlineSeconds":spec["seconds"],
            "controllerSha256":go["controllerSha256"],"workerSha256":go["workerSha256"],
            "supervisorSha256":go["supervisorSha256"],"observerProtocol":OBSERVER_PROTOCOL,"resources":resources}
        launch_path = output / "worker-launch-v4.json"
        ready_path = output / "worker-ready-v4.json"
        permit_path = output / "worker-start-permit-v4.json"
        try:
            write_new_json(launch_path,launch)
            argv = [sys.executable,"-B","-u",str(project_file(WORKER_REL)),"--action-id",action_id,
                    "--go",str(go_path),"--launch",str(launch_path),"--launch-sha256",sha256(launch_path)]
            require(time.monotonic() < deadline,"启动worker前已到原deadline")
            with (output / "worker-stdout-v4.log").open("xb") as stdout, (output / "worker-stderr-v4.log").open("xb") as stderr:
                process = subprocess.Popen(argv,cwd=PROJECT,stdout=stdout,stderr=stderr,
                                           creationflags=subprocess.CREATE_NO_WINDOW)
                child = creation_identity(process)
                while not ready_path.exists():
                    require(process.poll() is None,"worker在ready前退出")
                    require(time.monotonic() < deadline,"worker ready等待已到原deadline")
                    time.sleep(0.02)
                ready = read_json(ready_path)
                validate_worker_ready(ready,launch,sha256(launch_path),child)
                write_new_json(permit_path,{
                    "status":"START_ONE_EXACT_WINDOWS_WORKER","actionId":action_id,"goSha256":go_sha,
                    "preparedEventSha256":prepared_sha,"launchSha256":sha256(launch_path),"readySha256":sha256(ready_path),
                    "parentProcess":launch["parentProcess"],"childProcess":child,"monotonicStart":started,
                    "monotonicDeadline":deadline,"observerProtocol":OBSERVER_PROTOCOL})
                observation = wait_worker_exit(process,deadline)
        except BaseException as error:
            first = {"type":type(error).__name__,"message":str(error)}
        finally:
            # 任何证据/许可/身份错误均先观察同一子进程至退出，再考虑写失败材料。
            if process is not None and observation is None:
                observation = wait_worker_exit(process,deadline)
        try:
            require(first is None and process is not None and child is not None and ready is not None,
                    "父观察器启动/许可/证据失败")
            require(creation_identity(process) == child,"同一worker句柄创建身份变化")
            binding_path = output / "step-binding-v1.json"
            final_path = output / "step-finalization-v3.json"
            binding = read_json(binding_path)
            rows = ledger_rows()
            released = validate_pass_binding(binding,action_id,rows)
            released_sha = binding["releasedEventSha256"]
            require(go_sha == sha256(go_path) and all(sha256(project_file(relative)) == go[field] for relative,field in
                    ((CONTROLLER_REL,"controllerSha256"),(WORKER_REL,"workerSha256"),(SUPERVISOR_REL,"supervisorSha256"))),
                    "父观察器退出后GO/源身份漂移")
            def rec(path):return file_record(path,path.relative_to(PROJECT).as_posix())
            receipt = worker_exit_receipt(launch,rec(launch_path),rec(ready_path),rec(permit_path),child,observation,
                        rec(go_path),released,released_sha,rec(binding_path),rec(final_path))
            publish_observer_receipt(output / "worker-observer-v4.json",receipt)
            return 0
        except BaseException as error:
            first = first or {"type":type(error).__name__,"message":str(error)}
            try:
                current = ledger_rows()
                if current[-1][0]["event"] in {"PREPARED","ACQUIRED","RELEASED"}:
                    append_event("BLOCKED",go,go_sha,resources["windowsBootId"],{
                        "outerProcess":child,"outerExit":observation["exitCode"] if observation else None,"firstCause":first})
            except BaseException:
                pass  # 缺少有效observer凭据本身阻断下游，不依赖BLOCKED尽力写入。
            try:
                require(process is not None and child is not None and observation is not None and
                        creation_identity(process) == child,"失败observer缺同一worker句柄退出身份")
                require(go_sha == sha256(go_path) and all(sha256(project_file(relative)) == launch[field] for relative,field in
                        ((CONTROLLER_REL,"controllerSha256"),(WORKER_REL,"workerSha256"),(SUPERVISOR_REL,"supervisorSha256"))),
                        "失败observer发布前GO/源身份变化")
                failed_receipt = worker_failure_receipt(launch,
                    file_record(go_path,go_path.relative_to(PROJECT).as_posix()),child,observation,
                    observer_file_records(action_id),first)
                publish_observer_receipt(output / "worker-observer-failed-v4.json",failed_receipt)
            except BaseException:
                pass
            return 1


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--action-id", choices=ACTION_IDS, required=True)
    parser.add_argument("--go", type=Path, required=True)
    args = parser.parse_args()
    return run_action(args.go, args.action_id)


if __name__ == "__main__":
    try:
        sys.exit(main())
    except (RuntimeError, OSError, ValueError, KeyError, TypeError) as error:
        print(str(error), file=sys.stderr)
        sys.exit(1)
