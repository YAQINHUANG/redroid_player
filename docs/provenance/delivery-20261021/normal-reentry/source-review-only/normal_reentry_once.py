"""固定实例的一次正常启动观察；不判定 NAS 空闲，不取得后续诊断许可。"""

import ast
import datetime
from decimal import Decimal
import hashlib
import hmac
import json
import os
from pathlib import Path
import re
import shlex
import stat
import subprocess
import sys
import time
import traceback

PROJECT_ROOT = Path(r"E:\Qin\ai\redroid_player")
CAMPAIGN_RELATIVE = "tmp/data/delivery-20261021/r1-normal-reentry-01"
CAMPAIGN = PROJECT_ROOT / CAMPAIGN_RELATIVE
DRIVER_PATH = Path(__file__).resolve()
PYTHON_EXECUTABLE = Path(r"C:\Users\huang\AppData\Local\Programs\Python\Python313\python.exe")
PYTHON_SHA = "D932E5E2F324D57F392E8FD063DCF6D0185BE8A664C57C6D24E7762ED02C28CA"
ADB = r"D:\Dev\Android\sdk\platform-tools\adb.exe"
ADB_SHA = "957E46B8615F7AF5B7292A2DDABE98D2E61940C3FB2B0545756507F080613E71"
SERIAL = "100.89.227.112:5556"
PACKAGE = "is.xyz.mpv"
EXPECTED_UID = "10100"
EXPECTED_BOOT = "4c69afd1-16e1-4c18-8509-8c1903427cde"
ANDROID_ID_SHA = "5AFBEA618C64452B9B07FB723F57874342FD4EF615ACC30783B26D4716A9B192"
APK_BYTES = 45380405
APK_SHA = "abc6aa7c0a0921459d5df5af8f721be764c385a616c2732f192644528463080d"
EXPECTED_REGISTRY_SHA = "4cc74259c6c4ba93ea3af5f5d91d51214248b62cd7b65dfe54cd3b1139e728f4"
EXPECTED_CONFIG_SHA = "e484bb3362d021e7fb154c03f170ba71b3f3f209a3bcb530faa5b21d64584998"
EXPECTED_RECORD_SHAS = [
    "6b006a96d6bf709482383ab5ec46f080e85d2e94480744ff1ddaae9da02c5612",
    "99b4ae83cade3f49bcae9ea7159c52de4088d0609a06e6b21d5e0d5a904fd8ca",
    "c114edb614c4cd25d4d33d84f18a5a5a77789991ec0bb753a1c80a2334a8e81a",
    "f35869eefbe51a52846140686eea84a0b1e95537c1fae090a7de150b55ce2ad7",
]
LOCAL_PATHS = ["/data/user/0/is.xyz.mpv/no_backup/recovery-registry.bin",
               "/data/user/0/is.xyz.mpv/no_backup/recovery-registry.key",
               "/data/user/0/is.xyz.mpv/no_backup/recovery-registry.lock",
               "/data/user/0/is.xyz.mpv/shared_prefs/smb_roots_manual.xml"]
AST_SOURCE = PROJECT_ROOT / "tmp/data/delivery-20261020/r1-device-preflight-01/verify_retained_snapshot.py"
AST_SHA = "C2C74F2BA6A78FFE795D1E85E65761916B7C421E537DC964C6179EDB893019D7"
FREEZE_REFERENCE = "C5-R1-NORMAL-REENTRY-20261021-32db9a04-V1"
REVIEW_PATH = CAMPAIGN / "independent-code-review.json"
SOURCE_PATHS = (CAMPAIGN_RELATIVE + "/normal_reentry_once.py", CAMPAIGN_RELATIVE + "/test_normal_reentry_once.py",
                "tmp/data/delivery-20261020/r1-device-preflight-01/verify_retained_snapshot.py",
                "github/mpv-android/app/src/main/java/is/xyz/mpv/smb/SmbRecoveryService.kt",
                "github/mpv-android/app/src/main/java/is/xyz/mpv/smb/SmbRepository.kt",
                "github/mpv-android/app/src/main/java/is/xyz/mpv/smb/SmbErrorCode.kt")
FROZEN_INPUTS = (
    (PROJECT_ROOT / "tmp/data/delivery-20261021/r1-normal-reentry-plan/plan-v2.json",
     "9C21AF8B915EAF89DFBEFB2C3CA4D2FC77ECE5EEC678066B156CB93CF256C036"),
    (PROJECT_ROOT / "tmp/data/delivery-20261021/r1-normal-reentry-plan/review-v2.json",
     "23AFE3E073CF28BC23FCB74FAEF168194C2DE3C5D1F403BCD346977785357090"),
    (PROJECT_ROOT / "tmp/data/delivery-20261021/r1-normal-reentry-plan/local-c4-c5-implementation-freeze-v1.json",
     "04200700D5DA60C5D2BEC3B7D9FA1DD1092D82826625FB58497657343D92291B"),
)
OBSERVATION_SECONDS = 180
LOG_CAP_BYTES = 65536


class ObservationStopped(Exception):
    """只携带固定错误码；不保存原始异常和敏感正文。"""


def _require(condition, code):
    if not condition:
        raise ObservationStopped(code)


def _sha(raw):
    return hashlib.sha256(raw).hexdigest()


def _canonical(value):
    return json.dumps(value, sort_keys=True, separators=(",", ":"), allow_nan=False).encode()


def _write_json(path, value):
    # 与原入口相同：独占创建，损坏或写入失败的锁也永不删除。
    with path.open("x", encoding="utf-8", newline="\n") as stream:
        json.dump(value, stream, ensure_ascii=False, indent=2, allow_nan=False)
        stream.write("\n")
        stream.flush()
        os.fsync(stream.fileno())


def _fixed_inputs():
    return {"endpoint": SERIAL, "package": PACKAGE, "user": 0, "uid": EXPECTED_UID,
            "boot": EXPECTED_BOOT, "androidIdSha256": ANDROID_ID_SHA, "apkBytes": APK_BYTES,
            "apkSha256": APK_SHA, "registrySha256": EXPECTED_REGISTRY_SHA,
            "recordSha256": EXPECTED_RECORD_SHAS, "configSha256": EXPECTED_CONFIG_SHA,
            "registryBytes": 583, "keyBytes": 32, "configBytes": 939,
            "totalSeconds": OBSERVATION_SECONDS, "maxFactAgeSeconds": 60, "launchBudget": 1,
            "logCapBytes": LOG_CAP_BYTES, "maxPostGroups": 2, "postReserveSeconds": 30}


def _validate_admission(admission_path, expected_sha):
    _require(CAMPAIGN.absolute() == (PROJECT_ROOT / CAMPAIGN_RELATIVE).absolute()
             and CAMPAIGN.resolve() == CAMPAIGN.absolute(), "CAMPAIGN_PATH_MISMATCH")
    _require(admission_path.absolute() == (CAMPAIGN / "admission.json").absolute()
             and admission_path.resolve() == admission_path.absolute(), "ADMISSION_PATH_MISMATCH")
    raw = admission_path.read_bytes()
    _require(len(raw) <= LOG_CAP_BYTES and _sha(raw) == expected_sha.lower(), "ADMISSION_SHA_MISMATCH")
    admission = json.loads(raw)
    sources = {path: _sha((PROJECT_ROOT / path).read_bytes()) for path in SOURCE_PATHS}
    _require(_sha(DRIVER_PATH.read_bytes()) == sources[CAMPAIGN_RELATIVE + "/normal_reentry_once.py"],
             "DRIVER_SOURCE_MISMATCH")
    for path, digest in FROZEN_INPUTS:
        _require(_sha(path.read_bytes()) == digest.lower(), "FROZEN_INPUT_CHANGED")
    _require(Path(sys.executable).resolve() == PYTHON_EXECUTABLE.resolve()
             and _sha(PYTHON_EXECUTABLE.read_bytes()) == PYTHON_SHA.lower()
             and _sha(Path(ADB).read_bytes()) == ADB_SHA.lower(), "CLI_IDENTITY_CHANGED")
    review_raw = REVIEW_PATH.read_bytes()
    _require(len(review_raw) <= LOG_CAP_BYTES, "REVIEW_TOO_LARGE")
    review = json.loads(review_raw)
    _require(type(review.get("criticalCount")) is int and review["criticalCount"] == 0
             and type(review.get("requiredCount")) is int and review["requiredCount"] == 0
             and review.get("sourceSha256") == sources and review.get("interpreterSha256") == PYTHON_SHA.lower()
             and review.get("adbSha256") == ADB_SHA.lower(), "REVIEW_BINDING_MISMATCH")
    fixed = {"schemaVersion": 1, "freezeReference": FREEZE_REFERENCE, "campaignDirectory": CAMPAIGN_RELATIVE,
             "rootExecutionApproved": True, "deviceExecutionApproved": True, "offlineTestsPassed": True,
             "sourceSha256": sources, "independentReviewSha256": _sha(review_raw),
             "interpreterSha256": PYTHON_SHA.lower(), "adbSha256": ADB_SHA.lower(),
             "fixedInputsSha256": _sha(_canonical(_fixed_inputs()))}
    _require(isinstance(admission, dict) and set(admission) == set(fixed)
             and all(type(admission[key]) is type(value) and admission[key] == value for key, value in fixed.items()),
             "ADMISSION_BINDING_MISMATCH")
    return admission


def load_registry_parser():
    source = AST_SOURCE.read_bytes()
    _require(_sha(source) == AST_SHA.lower(), "REGISTRY_PARSER_SOURCE_CHANGED")
    names = {"clear_buffer", "validate_retained_registry"}
    definitions = [node for node in ast.parse(source).body if isinstance(node, ast.FunctionDef) and node.name in names]
    _require(len(definitions) == 2 and {node.name for node in definitions} == names, "REGISTRY_PARSER_DEFINITIONS")
    namespace = {"hashlib": hashlib, "hmac": hmac}
    exec(compile(ast.Module(body=definitions, type_ignores=[]), str(AST_SOURCE), "exec"), namespace)
    return {name: namespace[name] for name in names}


def _transport(argv, timeout):
    return subprocess.run(argv, cwd=str(PROJECT_ROOT), stdout=subprocess.PIPE, stderr=subprocess.PIPE,
                          timeout=timeout, check=False, shell=False)


def _clear(raw):
    raw[:] = b"\0" * len(raw)
    raw.clear()


def _text(raw):
    try:
        return raw.decode("utf-8", errors="strict")
    finally:
        _clear(raw)


def _shell(command):
    return ["exec-out", "su", "0", "sh", "-o", "pipefail", "-c", command]


class _Window:
    def __init__(self):
        self.started = time.monotonic()
        self.end = self.started + OBSERVATION_SECONDS
        self.started_utc = datetime.datetime.fromtimestamp(time.time(), datetime.timezone.utc).isoformat()
        self.receipts = []
        self.output_bytes = 0

    def query(self, category, tail, allowed=(0,), launch=False):
        start = time.monotonic()
        remaining = self.end - start
        timeout = min(60, remaining - 30) if launch else min(15, remaining)
        _require(timeout > 0, "COMMAND_BUDGET_EXPIRED")
        argv = [ADB, "-s", SERIAL, *tail]
        receipt = {"category": category, "argv": argv, "startedMonotonicOffsetSeconds": start - self.started,
                   "timeoutSeconds": timeout, "exitCode": None, "timedOut": False, "factsValidated": False}
        self.receipts.append(receipt)
        data = bytearray()
        try:
            proc = _transport(argv, timeout)
            receipt["exitCode"] = proc.returncode
            data = bytearray(proc.stdout or b"")
            stderr = proc.stderr or b""
            self.output_bytes += len(data) + len(stderr)
            receipt.update(stdoutBytes=len(data), stdoutSha256=_sha(data), stderrBytes=len(stderr), stderrSha256=_sha(stderr))
            del proc, stderr
            _require(self.output_bytes <= LOG_CAP_BYTES, "COMMAND_OUTPUT_LIMIT")
            ended = time.monotonic()
            _require(start <= ended <= self.end and ended - start <= timeout, "COMMAND_LATE")
            _require(receipt["exitCode"] in allowed, "COMMAND_NONZERO")
            return data
        except subprocess.TimeoutExpired:
            receipt["timedOut"] = True
            _clear(data)
            raise ObservationStopped("COMMAND_TIMEOUT") from None
        except BaseException:
            _clear(data)
            raise
        finally:
            receipt["endedMonotonicOffsetSeconds"] = time.monotonic() - self.started


def _fact_command(path):
    quoted = shlex.quote(path)
    return "stat -c '%d %i %s %Y %Z %f' " + quoted + " && sha256sum " + quoted


def _metadata(text):
    lines = text.strip().splitlines()
    _require(len(lines) == 2, "FILE_FACT_SCHEMA")
    fields = lines[0].split()
    _require(len(fields) == 6 and all(re.fullmatch(r"0|[1-9][0-9]*", n) for n in fields[:5])
             and re.fullmatch(r"[0-9a-fA-F]+", fields[5]), "FILE_FACT_NUMERIC")
    digest = lines[1].split()[0]
    _require(stat.S_ISREG(int(fields[5], 16)) and re.fullmatch(r"[0-9a-f]{64}", digest), "FILE_FACT_TYPE_SHA")
    return {"identity": [int(n) for n in fields[:5]], "sha256": digest}


def _device(window, stage):
    def text(name, tail):
        return _text(window.query(stage + "_" + name, tail)).strip()
    _require(text("state", ["get-state"]) == "device", "DEVICE_NOT_READY")
    _require(text("user", ["shell", "am", "get-current-user"]) == "0", "USER_CHANGED")
    android_id = text("android_id", ["shell", "settings", "--user", "0", "get", "secure", "android_id"])
    _require(re.fullmatch(r"[0-9a-f]{16}", android_id) and _sha(android_id.encode()) == ANDROID_ID_SHA.lower(),
             "ANDROID_ID_CHANGED")
    _require(text("boot", ["shell", "cat", "/proc/sys/kernel/random/boot_id"]) == EXPECTED_BOOT, "BOOT_CHANGED")
    package_path = text("package_path", ["shell", "pm", "path", "--user", "0", PACKAGE])
    match = re.fullmatch(r"package:(/data/app/[A-Za-z0-9_./+=~-]+/base\.apk)", package_path)
    _require(match is not None and "/../" not in match[1], "PACKAGE_PATH_INVALID")
    path = match[1]
    metadata = text("package", _shell("dumpsys package " + PACKAGE
                    + " | grep -E '^[[:space:]]*(userId=|codePath=|versionCode=)'"))
    _require(len(metadata.splitlines()) == 3
             and re.findall(r"(?m)^[ \t]*userId=(\d+)[ \t]*$", metadata) == [EXPECTED_UID]
             and re.findall(r"(?m)^[ \t]*codePath=(\S+)[ \t]*$", metadata) == [path.rsplit("/", 1)[0]]
             and re.findall(r"(?m)^[ \t]*versionCode=(\d+)(?:[ \t]+[^\n]*)?$", metadata) == ["8046"],
             "PACKAGE_IDENTITY_CHANGED")
    apk = _metadata(text("apk", _shell(_fact_command(path))))
    _require(apk["identity"][2] == APK_BYTES and apk["sha256"] == APK_SHA, "APK_IDENTITY_CHANGED")
    apk["packagePathSha256"] = _sha(path.encode())
    return apk


def _local(window, stage, parser, before=None):
    command = " && ".join(_fact_command(path) for path in LOCAL_PATHS)
    def metadata(label):
        lines = _text(window.query(stage + "_" + label, _shell(command))).strip().splitlines()
        _require(len(lines) == 8, "LOCAL_METADATA_SCHEMA")
        return [_metadata("\n".join(lines[i:i + 2])) for i in range(0, 8, 2)]
    facts = metadata("local_meta")
    _require(43 <= facts[0]["identity"][2] <= 583 and facts[1]["identity"][2] == 32
             and facts[3]["identity"][2] == 939 and facts[3]["sha256"] == EXPECTED_CONFIG_SHA,
             "LOCAL_FIXED_IDENTITY")
    owned = []
    try:
        for name, index, limit in (("registry_a", 0, 584), ("key_a", 1, 33), ("registry_b", 0, 584), ("key_b", 1, 33)):
            owned.append(window.query(stage + "_" + name, _shell("head -c " + str(limit) + " " + shlex.quote(LOCAL_PATHS[index]))))
            _require(len(owned[-1]) == facts[index]["identity"][2], "LOCAL_READ_LENGTH_MISMATCH")
        raw_a, key_a, raw_b, key_b = owned
        parsed = parser["validate_retained_registry"](raw_a, raw_b, key_a, key_b)
        _require(all(parsed[name] for name in ("registryRawStableBeforeAfter", "keyStableBeforeAfter", "keyValid32Nonzero",
                     "registryHeaderAndLengthValid", "registryHmacValidWithCurrentKey", "registryRecordSchemaValid")),
                 "REGISTRY_UNTRUSTED")
        _require(parsed["registrySha256"] == facts[0]["sha256"] and _sha(key_a) == facts[1]["sha256"],
                 "REGISTRY_METADATA_DISAGREES")
        records = [record["recordSha256"] for record in parsed["records"]]
        indexes = [EXPECTED_RECORD_SHAS.index(record) if record in EXPECTED_RECORD_SHAS else -1 for record in records]
        _require(-1 not in indexes and indexes == sorted(set(indexes)), "REGISTRY_NOT_ORDERED_SUBSET")
        if before is None:
            _require(parsed["trustedRetainedSnapshot"] and facts[0]["identity"][2] == 583
                     and facts[0]["sha256"] == EXPECTED_REGISTRY_SHA and records == EXPECTED_RECORD_SHAS,
                     "REGISTRY_NOT_EXACT_FOUR")
        else:
            _require(all(facts[i] == before["metadata"][i] for i in (1, 2, 3)), "KEY_CONFIG_LOCK_CHANGED")
        _require(metadata("local_meta_after") == facts, "LOCAL_CHANGED_DURING_READ")
        return {"metadata": facts, "recordSha256": records, "registryRecordCount": parsed["registryRecordCount"],
                "trustedRetainedSnapshot": parsed["trustedRetainedSnapshot"], "hmacSchemaStable": True,
                "orderedSubsetCandidate": True}
    finally:
        for raw in owned:
            parser["clear_buffer"](raw)


def _epoch(window, stage):
    value = _text(window.query(stage + "_epoch", ["shell", "date", "+%s.%N"])).strip()
    _require(re.fullmatch(r"[1-9][0-9]{9,}\.[0-9]{3,9}", value), "DEVICE_EPOCH_INVALID")
    return value


def _process(window, stage, expected=None):
    pid = _text(window.query(stage + "_pid", ["shell", "pidof", PACKAGE])).strip()
    _require(re.fullmatch(r"[1-9][0-9]*", pid), "PID_NOT_EXACT_SINGLE")
    command = ("printf 'STAT\\n'; cat /proc/" + pid + "/stat; printf '\\nUID\\n'; grep '^Uid:' /proc/" + pid
               + "/status; printf '\\nCMDLINE\\n'; cat /proc/" + pid + "/cmdline; printf '\\nBOOT_ID\\n'; cat /proc/sys/kernel/random/boot_id")
    text = _text(window.query(stage + "_process", _shell(command))).replace("\n\n", "\n")
    match = re.fullmatch(r"STAT\n([^\n]+)\nUID\nUid:\s*(\d+)\s+(\d+)\s+(\d+)\s+(\d+)\s*\nCMDLINE\n([^\n]*)\nBOOT_ID\n([^\n]+)\n?", text)
    _require(match is not None, "PROCESS_SCHEMA")
    values = match[1][match[1].rfind(")") + 2:].split()
    _require(match[1].startswith(pid + " (") and len(values) > 19 and re.fullmatch(r"[1-9][0-9]*", values[19]),
             "PROCESS_START_IDENTITY")
    _require(all(match[i] == EXPECTED_UID for i in range(2, 6))
             and [part for part in match[6].split("\0") if part] == [PACKAGE] and match[7] == EXPECTED_BOOT,
             "PROCESS_UID_BOOT_CMDLINE")
    identity = {"pid": pid, "startTicks": values[19], "uid": EXPECTED_UID, "boot": EXPECTED_BOOT}
    _require(expected is None or identity == expected, "PROCESS_CHANGED")
    return identity


def _events(raw, pid, lower, upper):
    text = _text(raw)
    events = []
    for line in text.splitlines():
        if re.fullmatch(r"--------- beginning of (main|system|crash)", line):
            continue
        match = re.fullmatch(r"\s*([0-9]+\.[0-9]+)\s+([0-9]+)\s+([0-9]+)\s+I\s+SmbRecovery\s*:\s*phase=([a-z_]+) code=([0-9]+) count=([0-9]+)\s*", line)
        _require(match is not None, "RECOVERY_LOG_SCHEMA")
        epoch, log_pid, _, phase, code, count = match.groups()
        _require(log_pid == pid and Decimal(lower) <= Decimal(epoch) <= Decimal(upper), "RECOVERY_LOG_SCOPE")
        _require(int(code) in (*range(21), 99), "RECOVERY_LOG_UNKNOWN_CODE")
        _require(not events or Decimal(epoch) >= Decimal(events[-1]["epoch"]), "RECOVERY_LOG_ORDER")
        events.append({"epoch": epoch, "phase": phase, "code": int(code), "count": int(count)})
    _require(events, "RECOVERY_LOG_EMPTY")
    return events


def _closed_recovery(events):
    # 只接受当前源码明确输出的单批次及逐条闭合顺序。
    position = 0
    def take(phase, code=None, count=None):
        nonlocal position
        _require(position < len(events), "RECOVERY_INCOMPLETE")
        event = events[position]
        _require(event["phase"] == phase and (code is None or event["code"] == code)
                 and (count is None or event["count"] == count), "RECOVERY_SEQUENCE")
        position += 1
        return event
    take("registry_load", 0, 4)
    cleared = []
    for index in range(4):
        _require(position < len(events), "RECOVERY_INCOMPLETE")
        if events[position]["phase"] == "session_skipped":
            take("session_skipped", 0, 1)
            continue
        take("record_begin", 0, index + 1)
        preparation = take("preparation", count=1)
        if preparation["code"] != 0:
            take("preparation_failed", preparation["code"], 1)
            continue
        take("native_call", 0, 1)
        returned = take("native_return", count=1)
        if returned["code"] != 0:
            take("native_call_failed", returned["code"], 1)
            continue
        _require(position < len(events), "RECOVERY_INCOMPLETE")
        if events[position]["phase"] == "response_invalid":
            take("response_invalid", 8, 1)
            continue
        response = take("response")
        _require(response["count"] <= 999, "RECOVERY_COUNT")
        if response["count"]:
            take("residual_retained", response["code"], response["count"])
        elif response["code"] in (0, 3):
            take("cleanup_remove", 0, 1)
            take("cleanup_confirmed", 0, 1)
            cleared.append(index + 1)
    take("batch_complete", 0, len(cleared))
    _require(position == len(events), "RECOVERY_LATE_OR_NEW_BATCH")
    return cleared


def _validate_pre_receipt(receipt, window):
    now = time.monotonic() - window.started
    rows = receipt["receipts"]
    _require(rows and all(row["factsValidated"] and 0 <= row["startedMonotonicOffsetSeconds"]
             <= row["endedMonotonicOffsetSeconds"] <= now
             and now - row["startedMonotonicOffsetSeconds"] <= 60 for row in rows), "PREFLIGHT_FACT_STALE")
    _require(time.monotonic() < window.end, "OBSERVATION_DEADLINE")


def execute_once(admission_path, expected_admission_sha256):
    admission_path = Path(admission_path)
    result = {"schemaVersion": 1, "freezeReference": FREEZE_REFERENCE, "campaignDirectory": CAMPAIGN_RELATIVE,
              "status": "NOT_RUN", "launchAttemptsConsumed": 0, "launchAttempted": False,
              "recoveryTerminal": "UNKNOWN", "nasIdle": "NOT_EVALUATED"}
    lock_path, result_path = CAMPAIGN / "attempt-consumed.json", CAMPAIGN / "result.json"
    if os.path.lexists(lock_path) or os.path.lexists(result_path):
        return dict(result, errorCode="BUDGET_ALREADY_CONSUMED")
    consumed = False
    window = None
    failure = None
    try:
        admission = _validate_admission(admission_path, expected_admission_sha256)
        parser = load_registry_parser()
        attempt = {"freezeReference": FREEZE_REFERENCE, "campaignDirectory": CAMPAIGN_RELATIVE,
                   "admissionSha256": expected_admission_sha256.lower(), "launchBudget": 1,
                   "launchAttemptsConsumed": 1, "sourceSha256": admission["sourceSha256"]}
        try:
            _write_json(lock_path, attempt)
        except FileExistsError:
            return dict(result, errorCode="BUDGET_ALREADY_CONSUMED")
        consumed = True
        result["launchAttemptsConsumed"] = 1
        _require(json.loads(lock_path.read_bytes()) == attempt, "CONSUMPTION_READBACK_MISMATCH")
        window = _Window()
        result.update(startedAtUtc=window.started_utc, receipts=window.receipts)
        apk = _device(window, "pre")
        local = _local(window, "pre", parser)
        lower = _epoch(window, "pre")
        absent = _text(window.query("pre_pid", ["shell", "pidof", PACKAGE], allowed=(0, 1))).strip()
        if absent or window.receipts[-1]["exitCode"] != 1:
            _require(re.fullmatch(r"[1-9][0-9]*", absent), "PID_ABSENCE_UNPROVEN")
            result["existingProcess"] = _process(window, "existing")
            raise ObservationStopped("NO_LAUNCH_EXISTING_PROCESS")
        for row in window.receipts:
            row["factsValidated"] = True
        pre = {"freezeReference": FREEZE_REFERENCE, "attemptSha256": _sha(lock_path.read_bytes()),
               "receipts": list(window.receipts), "apk": apk, "local": local, "lowerEpoch": lower}
        _validate_pre_receipt(pre, window)
        pre_path = CAMPAIGN / "pre-receipt.json"
        _write_json(pre_path, pre)
        pre_sha = _sha(pre_path.read_bytes())
        _require(json.loads(pre_path.read_bytes()) == pre, "PREFLIGHT_RECEIPT_READBACK")
        _validate_admission(admission_path, expected_admission_sha256)
        _validate_pre_receipt(pre, window)
        _require(_sha(pre_path.read_bytes()) == pre_sha and _sha(lock_path.read_bytes()) == pre["attemptSha256"],
                 "PREFLIGHT_RECEIPT_CHANGED")
        result["preReceiptSha256"] = pre_sha
        launch = ["shell", "am", "start", "-W", "--user", "0", "-a", "android.intent.action.MAIN",
                  "-c", "android.intent.category.LAUNCHER", "-n", "is.xyz.mpv/.home.HomeActivity"]
        output = _text(window.query("launch", launch, launch=True))
        _require(re.search(r"(?m)^Status: ok\s*$", output), "NORMAL_LAUNCH_UNCONFIRMED")
        identity = _process(window, "post0")
        result["currentProcess"] = identity
        previous_events = None
        for group in range(2):
            if group:
                _require(time.monotonic() + 30 < window.end, "OBSERVATION_RESERVE_LOST")
                time.sleep(30)
                _process(window, "post1", identity)
            upper = _epoch(window, "post" + str(group))
            _require(Decimal(upper) >= Decimal(lower), "DEVICE_EPOCH_REVERSED")
            events = _events(window.query("post" + str(group) + "_logs", ["shell", "logcat", "-d", "-v", "epoch",
                             "--pid=" + identity["pid"], "-T", lower, "SmbRecovery:I", "*:S"]), identity["pid"], lower, upper)
            cleared = _closed_recovery(events)
            _require(previous_events is None or events == previous_events, "RECOVERY_LATE_OR_NEW_BATCH")
            previous_events = events
            result["events"] = events
        post_apk = _device(window, "post")
        _require(post_apk == apk, "APK_CHANGED_AFTER_LAUNCH")
        post_local = _local(window, "post", parser, local)
        retained = [index for index in range(1, 5) if index not in cleared]
        _require(post_local["registryRecordCount"] == len(retained)
                 and post_local["recordSha256"] == [EXPECTED_RECORD_SHAS[index - 1] for index in retained],
                 "RECOVERY_REGISTRY_DISAGREES")
        _process(window, "final", identity)
        _require(time.monotonic() <= window.end, "OBSERVATION_DEADLINE")
        result.update(status="BOUNDED_OBSERVATION_COMPLETE", recoveryTerminal="OBSERVED_SINGLE_BATCH",
                      postLocal=post_local, clearedCount=len(cleared),
                      clearedRecordIndexes=cleared, retainedRecordIndexes=retained)
    except ObservationStopped as exc:
        failure = exc
        result.update(status="UNKNOWN" if consumed else "NOT_RUN", errorCode=str(exc))
    except Exception as exc:
        failure = exc
        result.update(status="UNKNOWN" if consumed else "NOT_RUN", errorCode="UNEXPECTED_LOCAL_ERROR",
                      errorType=type(exc).__name__)
    finally:
        if failure is not None:
            result.update(firstErrorCode=result["errorCode"], errorType=type(failure).__name__,
                          firstErrorCategory=window.receipts[-1]["category"] if window and window.receipts else "local_admission",
                          trace=[{"file": Path(frame.filename).name, "line": frame.lineno, "function": frame.name}
                                 for frame in traceback.extract_tb(failure.__traceback__)])
        if window is not None:
            result["elapsedSeconds"] = time.monotonic() - window.started
            result["launchAttempted"] = any(row["category"] == "launch" for row in window.receipts)
        if consumed:
            try:
                _write_json(result_path, result)
            except Exception as exc:
                result.update(status="UNKNOWN", errorCode="RESULT_WRITE_FAILED", errorType=type(exc).__name__)
    return result


def main():
    _require(len(sys.argv) == 3, "CLI_ARGUMENTS")
    result = execute_once(Path(sys.argv[1]), sys.argv[2])
    print(json.dumps(result, ensure_ascii=False, allow_nan=False))
    return 0 if result["status"] == "BOUNDED_OBSERVATION_COMPLETE" else 1


if __name__ == "__main__":
    sys.exit(main())
