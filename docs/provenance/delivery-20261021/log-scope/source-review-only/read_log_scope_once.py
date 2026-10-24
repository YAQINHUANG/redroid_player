"""固定三命令的单次只读日志补充；原窗口和原结果始终保持 UNKNOWN。"""

import ast
import datetime
from decimal import Decimal
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import time
import traceback

ROOT = Path(r"E:\Qin\ai\redroid_player")
CAMPAIGN = ROOT / "tmp/data/delivery-20261021/r1-log-scope-01"
DRIVER_PATH = Path(__file__).resolve()
PLAN_PATH = ROOT / "tmp/data/delivery-20261021/r1-log-scope-plan/plan-v1.json"
PLAN_SHA = "CC369246E05A539BE76EAA85B5D7C8FA237CCC67E0BF3F1BFD8AAF9C4526847B"
REVIEW_PATH = PLAN_PATH.parent / "independent-plan-review-v1.json"
REVIEW_SHA = "24707B59951B899C45D5AB7F8DF03591113AB0D8CEFD566B04490102CEEA2008"
SOURCE_PATH = ROOT / "tmp/data/delivery-20261021/r1-normal-reentry-01/normal_reentry_once.py"
SOURCE_SHA = "4CC7F4761192473BF37903FD9F22DC2782CBF98195E92706DE2209A323C8BD53"
ORIGINAL_RESULT = SOURCE_PATH.parent / "result.json"
ORIGINAL_RESULT_SHA = "9A0EA65707D0C9B80674EA74927C14B7F2285EA3D3B7F83D4806199FD83F0205"
PYTHON_EXECUTABLE = Path(r"C:\Users\huang\AppData\Local\Programs\Python\Python313\python.exe")
PYTHON_SHA = "D932E5E2F324D57F392E8FD063DCF6D0185BE8A664C57C6D24E7762ED02C28CA"
ADB = r"D:\Dev\Android\sdk\platform-tools\adb.exe"
ADB_SHA = "957E46B8615F7AF5B7292A2DDABE98D2E61940C3FB2B0545756507F080613E71"
SERIAL, PID, TICKS, UID = "100.89.227.112:5556", "5361", "13219078", "10100"
BOOT = "4c69afd1-16e1-4c18-8509-8c1903427cde"
LOWER = "1792550046.746829949"
IDENTITY_COMMAND = ("printf 'USER\\n' && am get-current-user && printf '\\nPID\\n' && pidof is.xyz.mpv"
                    " && printf '\\nSTAT\\n' && cat /proc/5361/stat && printf '\\nUID\\n' && grep '^Uid:' /proc/5361/status"
                    " && printf '\\nCMDLINE\\n' && cat /proc/5361/cmdline && printf '\\nBOOT_ID\\n'"
                    " && cat /proc/sys/kernel/random/boot_id && printf '\\nEPOCH\\n' && date +%s.%N")
IDENTITY_ARGV = [ADB, "-s", SERIAL, "exec-out", "su", "0", "sh", "-o", "pipefail", "-c", IDENTITY_COMMAND]
LOG_ARGV = [ADB, "-s", SERIAL, "shell", "logcat", "-d", "-v", "epoch", "--pid=5361", "-T", LOWER, "SmbRecovery:I", "*:S"]
COMMANDS = (IDENTITY_ARGV, LOG_ARGV, IDENTITY_ARGV)
CATEGORIES = ("identity_and_epoch_before", "one_existing_smbrecovery_log_read", "identity_and_epoch_after")
PHASES = {"registry_load", "session_skipped", "record_begin", "preparation", "preparation_failed", "native_call",
          "native_return", "native_call_failed", "response_invalid", "response", "residual_retained", "cleanup_remove",
          "cleanup_confirmed", "cleanup_unconfirmed", "batch_complete", "batch_aborted", "batch_cancelled"}


class ScopeStopped(Exception):
    """仅包含固定错误码。"""


def _require(value, code):
    if not value:
        raise ScopeStopped(code)


def _sha(raw):
    return hashlib.sha256(raw).hexdigest()


def _clear(raw):
    raw[:] = b"\0" * len(raw)
    raw.clear()


def _identity(raw):
    try:
        text = raw.decode("utf-8", errors="strict").replace("\n\n", "\n")
        match = re.fullmatch(r"USER\n0\nPID\n5361\nSTAT\n([^\n]+)\nUID\nUid:\s*(\d+)\s+(\d+)\s+(\d+)\s+(\d+)\s*\nCMDLINE\n([^\n]*)\nBOOT_ID\n([^\n]+)\nEPOCH\n([1-9][0-9]{9,}\.[0-9]{3,9})\n?", text)
        _require(match is not None, "IDENTITY_SCHEMA_OR_USER_PID")
        values = match[1][match[1].rfind(")") + 2:].split()
        _require(match[1].startswith(PID + " (") and len(values) > 19 and values[19] == TICKS, "IDENTITY_TICKS")
        _require(all(match[index] == UID for index in range(2, 6)), "IDENTITY_UID")
        _require([part for part in match[6].split("\0") if part] == ["is.xyz.mpv"] and match[7] == BOOT,
                 "IDENTITY_CMDLINE_BOOT")
        return match[8]
    finally:
        _clear(raw)


def load_pure():
    raw = SOURCE_PATH.read_bytes()
    _require(_sha(raw) == SOURCE_SHA.lower(), "PURE_SOURCE_CHANGED")
    tree = ast.parse(raw)
    names = {"ObservationStopped", "_require", "_closed_recovery"}
    definitions = [node for node in tree.body if isinstance(node, (ast.FunctionDef, ast.ClassDef)) and node.name in names]
    _require(len(definitions) == 3, "PURE_DEFINITIONS")
    namespace = {}
    exec(compile(ast.Module(body=definitions, type_ignores=[]), str(SOURCE_PATH), "exec"), namespace)
    event_function = next(node for node in tree.body if isinstance(node, ast.FunctionDef) and node.name == "_events")
    patterns = [node.value.args[0].value for node in ast.walk(event_function)
                if isinstance(node, ast.Assign) and any(isinstance(target, ast.Name) and target.id == "match" for target in node.targets)
                and isinstance(node.value, ast.Call) and isinstance(node.value.args[0], ast.Constant)]
    _require(len(patterns) == 1, "PURE_EVENT_PATTERN")
    return patterns[0], namespace["_closed_recovery"]


def _parse_events(raw, pattern, new_pre):
    events = []
    for line in raw.decode("utf-8", errors="strict").splitlines():
        if re.fullmatch(r"--------- beginning of (main|system|crash)", line):
            continue
        match = re.fullmatch(pattern, line)
        _require(match is not None, "LOG_SCHEMA")
        epoch, pid, _, phase, code, count = match.groups()
        _require(pid == PID, "PID_MISMATCH")
        _require(phase in PHASES and int(code) in (*range(21), 99), "LOG_UNKNOWN_PHASE_OR_CODE")
        _require(not events or Decimal(epoch) >= Decimal(events[-1]["epoch"]), "LOG_ORDER")
        events.append({"epoch": epoch, "pid": pid, "phase": phase, "code": int(code), "count": int(count),
                       "fractionDigits": len(epoch.partition(".")[2]), "rangeClassification": ["PID_MATCH",
                       "DISPLAY_EPOCH_BEFORE_ORIGINAL_LOWER" if Decimal(epoch) < Decimal(LOWER)
                       else "DISPLAY_EPOCH_AT_OR_AFTER_ORIGINAL_LOWER", "ORIGINAL_UPPER_RELATION_UNKNOWN"]})
    _require(events, "LOG_EMPTY")
    return events


def _transport(argv, timeout):
    return subprocess.run(argv, cwd=str(ROOT), stdout=subprocess.PIPE, stderr=subprocess.PIPE,
                          timeout=timeout, check=False, shell=False)


def _write_json(path, value, end=None):
    # 只使用本次独占创建的句柄；绝不打开或覆盖已有结果。
    with path.open("x", encoding="utf-8", newline="\n") as stream:
        json.dump(value, stream, ensure_ascii=False, indent=2)
        stream.write("\n")
        stream.flush()
        os.fsync(stream.fileno())
        if end is not None and time.monotonic() > end:
            value.update(status="UNKNOWN", batchConclusion="UNKNOWN", saveErrorCode="TOTAL_DEADLINE_DURING_SAVE")
            value.setdefault("errorCode", "TOTAL_DEADLINE_DURING_SAVE")
            value.setdefault("firstErrorCategory", "result_save")
            value.setdefault("firstErrorCode", value["errorCode"])
            stream.seek(0)
            stream.truncate()
            json.dump(value, stream, ensure_ascii=False, indent=2)
            stream.write("\n")
            stream.flush()
            os.fsync(stream.fileno())


def execute_once():
    result = {"status": "NOT_RUN", "batchConclusion": "UNKNOWN", "originalUpperEpoch": None,
              "originalUpperRelation": "ORIGINAL_UPPER_RELATION_UNKNOWN", "originalWindow": "UNKNOWN",
              "registryNasVerification": "NOT_EVALUATED", "receipts": []}
    raw_log, started, consumed = bytearray(), None, False
    stage, pure_error = "local_binding", ScopeStopped
    try:
        _require(CAMPAIGN == ROOT / "tmp/data/delivery-20261021/r1-log-scope-01"
                 and CAMPAIGN.resolve() == CAMPAIGN.absolute(), "CAMPAIGN_MISMATCH")
        if os.path.lexists(CAMPAIGN / "meta.json") or os.path.lexists(CAMPAIGN / "result.json"):
            raise ScopeStopped("READ_ATTEMPT_ALREADY_CONSUMED")
        for path, digest in ((PLAN_PATH, PLAN_SHA), (REVIEW_PATH, REVIEW_SHA), (SOURCE_PATH, SOURCE_SHA),
                             (ORIGINAL_RESULT, ORIGINAL_RESULT_SHA), (PYTHON_EXECUTABLE, PYTHON_SHA), (Path(ADB), ADB_SHA)):
            _require(_sha(path.read_bytes()) == digest.lower(), "BOUND_INPUT_CHANGED")
        _require(Path(sys.executable).resolve() == PYTHON_EXECUTABLE.resolve(), "INTERPRETER_MISMATCH")
        plan = json.loads(PLAN_PATH.read_bytes())
        _require([row["argv"] for row in plan["fixedCommands"]] == list(COMMANDS), "COMMAND_BINDING")
        pattern, closed = load_pure()
        pure_error = closed.__globals__["ObservationStopped"]
        started = time.monotonic()
        end = started + 30
        _write_json(CAMPAIGN / "meta.json", {"planSha256": PLAN_SHA, "reviewSha256": REVIEW_SHA,
                    "scriptSha256": _sha(DRIVER_PATH.read_bytes()), "sourceSha256": SOURCE_SHA,
                    "originalResultSha256": ORIGINAL_RESULT_SHA, "interpreterSha256": PYTHON_SHA, "adbSha256": ADB_SHA,
                    "startedAtUtc": datetime.datetime.fromtimestamp(time.time(), datetime.timezone.utc).isoformat(),
                    "totalSeconds": 30, "commands": COMMANDS})
        consumed, total_bytes = True, 0
        for index, argv in enumerate(COMMANDS):
            stage = CATEGORIES[index]
            before = time.monotonic()
            timeout = min(8, end - before)
            _require(timeout > 0, "TOTAL_DEADLINE")
            receipt = {"category": stage, "argv": argv, "timeoutSeconds": timeout,
                       "startedMonotonicOffsetSeconds": before - started, "exitCode": None, "timedOut": False}
            result["receipts"].append(receipt)
            raw = bytearray()
            try:
                proc = _transport(argv, timeout)
                raw = bytearray(proc.stdout or b"")
                stderr = proc.stderr or b""
                receipt.update(exitCode=proc.returncode, stdoutBytes=len(raw), stdoutSha256=_sha(raw),
                               stderrBytes=len(stderr), stderrSha256=_sha(stderr))
                total_bytes += len(raw) + len(stderr)
                del proc, stderr
                _require(total_bytes <= 65536, "OUTPUT_LIMIT")
                _require(before <= time.monotonic() <= min(end, before + timeout), "COMMAND_LATE")
                _require(receipt["exitCode"] == 0, "COMMAND_NONZERO")
                if index == 0:
                    result["newPreEpoch"] = _identity(raw)
                elif index == 1:
                    raw_log, raw = raw, bytearray()
                    result["events"] = _parse_events(raw_log, pattern, result["newPreEpoch"])
                    result["originalLogDigestMatches"] = len(raw_log) == 890 and _sha(raw_log) == "214014949cda66d5f83828ac6a45d83ac7a097d51b27209cf9abdbc96d9b76a1"
                else:
                    result["newPostEpoch"] = _identity(raw)
            except subprocess.TimeoutExpired:
                receipt["timedOut"] = True
                raise ScopeStopped("COMMAND_TIMEOUT") from None
            finally:
                _clear(raw)
                receipt["endedMonotonicOffsetSeconds"] = time.monotonic() - started
            _require(time.monotonic() <= end, "TOTAL_DEADLINE")
        stage = "range_and_closure"
        _require(Decimal(result["newPostEpoch"]) >= Decimal(result["newPreEpoch"]), "DEVICE_EPOCH_REVERSED")
        future = False
        for event in result["events"]:
            epoch = Decimal(event["epoch"])
            label = ("AT_OR_BEFORE_NEW_PRE_EPOCH" if epoch <= Decimal(result["newPreEpoch"]) else
                     "AFTER_NEW_PRE_BEFORE_OR_AT_NEW_POST" if epoch <= Decimal(result["newPostEpoch"]) else "AFTER_NEW_POST_EPOCH")
            event["rangeClassification"].append(label)
            future |= label == "AFTER_NEW_POST_EPOCH"
        _require(not future, "LOG_AFTER_NEW_POST")
        cleared = closed(result["events"])
        _require(_sha(SOURCE_PATH.read_bytes()) == SOURCE_SHA.lower()
                 and _sha(ORIGINAL_RESULT.read_bytes()) == ORIGINAL_RESULT_SHA.lower(), "OLD_EVIDENCE_CHANGED")
        _require(time.monotonic() <= end, "TOTAL_DEADLINE")
        result.update(status="AS_OF_LOG_FACTS", batchConclusion="LOGGED_SINGLE_BATCH_CLOSED",
                      clearedRecordIndexes=cleared, retainedRecordIndexes=[index for index in range(1, 5) if index not in cleared])
    except Exception as exc:
        result.update(status="UNKNOWN" if consumed else "NOT_RUN", batchConclusion="UNKNOWN",
                      errorCode=str(exc) if isinstance(exc, (ScopeStopped, pure_error)) else "LOCAL_ERROR",
                      errorType=type(exc).__name__, firstErrorCategory=stage,
                      trace=[{"file": Path(frame.filename).name, "line": frame.lineno, "function": frame.name}
                             for frame in traceback.extract_tb(exc.__traceback__)])
        result["firstErrorCode"] = result["errorCode"]
    finally:
        _clear(raw_log)
        if consumed:
            result["elapsedSeconds"] = time.monotonic() - started
            try:
                _write_json(CAMPAIGN / "result.json", result, started + 30)
            except Exception as exc:
                result.update(status="UNKNOWN", batchConclusion="UNKNOWN", saveErrorCode="RESULT_WRITE_FAILED")
                result.setdefault("errorCode", "RESULT_WRITE_FAILED")
                result.setdefault("firstErrorCode", result["errorCode"])
                result.setdefault("firstErrorCategory", "result_save")
                result.setdefault("trace", [{"file": Path(frame.filename).name, "line": frame.lineno, "function": frame.name}
                                            for frame in traceback.extract_tb(exc.__traceback__)])
    return result


if __name__ == "__main__":
    value = execute_once()
    print(json.dumps(value, ensure_ascii=False))
    sys.exit(0 if value["status"] == "AS_OF_LOG_FACTS" else 1)
