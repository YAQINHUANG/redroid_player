"""固定四记录的一次组合入口；不启动 App，不把局部观察称为全 NAS 空闲。"""

from pathlib import Path
import ast
import hashlib
import hmac
import datetime
import json
import os
import re
import shlex
import stat
import struct
import subprocess
import sys
import time
import traceback

PROJECT_ROOT = Path(r"E:\Qin\ai\redroid_player")
CAMPAIGN_RELATIVE = "tmp/data/delivery-20261021/r1-marker-rebind-01"
CAMPAIGN = PROJECT_ROOT / CAMPAIGN_RELATIVE
ADB = r"D:\Dev\Android\sdk\platform-tools\adb.exe"
SERIAL = "100.89.227.112:5556"
DATA_DIRECTORY = "/data/user/0/is.xyz.mpv"
LOCAL_PATHS = [DATA_DIRECTORY + "/no_backup/recovery-registry.bin", DATA_DIRECTORY + "/no_backup/recovery-registry.key",
               DATA_DIRECTORY + "/no_backup/recovery-registry.lock", DATA_DIRECTORY + "/shared_prefs/smb_roots_manual.xml"]
AST_SOURCE = PROJECT_ROOT / "tmp/data/delivery-20261020/r1-device-preflight-01/verify_retained_snapshot.py"
AST_SHA = "C2C74F2BA6A78FFE795D1E85E65761916B7C421E537DC964C6179EDB893019D7"
EXPECTED_PID = "5361"
EXPECTED_TICKS = "13219078"
EXPECTED_UID = "10100"
EXPECTED_BOOT = "4c69afd1-16e1-4c18-8509-8c1903427cde"
EXPECTED_REGISTRY_SHA = "4cc74259c6c4ba93ea3af5f5d91d51214248b62cd7b65dfe54cd3b1139e728f4"
EXPECTED_CONFIG_SHA = "e484bb3362d021e7fb154c03f170ba71b3f3f209a3bcb530faa5b21d64584998"
EXPECTED_RECORD_SHAS = [
    "6b006a96d6bf709482383ab5ec46f080e85d2e94480744ff1ddaae9da02c5612",
    "99b4ae83cade3f49bcae9ea7159c52de4088d0609a06e6b21d5e0d5a904fd8ca",
    "c114edb614c4cd25d4d33d84f18a5a5a77789991ec0bb753a1c80a2334a8e81a",
    "f35869eefbe51a52846140686eea84a0b1e95537c1fae090a7de150b55ce2ad7",
]
APK_SHA = "abc6aa7c0a0921459d5df5af8f721be764c385a616c2732f192644528463080d"
APK_BYTES = 45380405
FREEZE_REFERENCE = "C5-R1-MARKER-EXACT-FOUR-REBIND-20261021-32db9a04-V1"
TEST_APK = PROJECT_ROOT / "github/mpv-android/app/build/outputs/apk/androidTest/default/qa/app-default-qa-androidTest.apk"
REVIEW_PATH = CAMPAIGN / "independent-code-review.json"
ANDROID_ID_SOURCE = PROJECT_ROOT / "tmp/data/delivery-20261018/resume-02/capture-terminal-device-summary.ps1"
ELF_PATHS = {
    "libplayer.so": PROJECT_ROOT / "tmp/data/delivery-20261018/recovery-startup/r0-native-build-1019-01/apk-native-inspection/candidate/libplayer.so",
    "libc++_shared.so": PROJECT_ROOT / "tmp/data/delivery-20261018/recovery-startup/r0-native-build-1019-01/apk-native-inspection/candidate/libc++_shared.so",
}
NATIVE_SHAS = {"libplayer.so": "8a2446d96f3f38b7a328034e96d3b0d60063bbe3dd62d3e45b4a5f25265a44b3",
               "libc++_shared.so": "e28cb9e0f456caf8498d0e8562b3ac3f73bf78c07555a52b5602396f240abec3"}
SOURCE_PATHS = (
    "github/mpv-android/app/src/androidTest/java/is/xyz/mpv/archive/R1RetainedReadOnlyInstrumentation.kt",
    "github/mpv-android/app/src/androidTest/java/is/xyz/mpv/archive/R1RetainedMarkerParser.kt",
    "github/mpv-android/app/src/androidTest/AndroidManifest.xml",
    "github/mpv-android/app/src/androidTest/jni/r1_retained_readonly.h",
    "github/mpv-android/app/src/androidTest/jni/r1_retained_readonly.cpp",
    "github/mpv-android/app/src/test/cpp/r1_retained_readonly_test.cpp",
    "github/mpv-android/app/src/test/kotlinHost/is/xyz/mpv/archive/R1RetainedMarkerParserHostTest.kt",
    "github/mpv-android/app/src/test/scripts/build_r1_retained_readonly.ps1",
    "tmp/data/delivery-20261021/r1-marker-rebind-01/phase_two_once.py",
    "tmp/data/delivery-20261021/r1-marker-rebind-01/test_phase_two_once.py",
    "tmp/data/delivery-20261018/resume-02/capture-terminal-device-summary.ps1",
)
FROZEN_INPUTS = (
    (PROJECT_ROOT / "tmp/data/delivery-20261020/r1-process-rebind-plan/phase-two-exact-four-current-process-proposed-v2.json",
     "3D92D40B28A72E4E67E2DAF9DE434CB955C6B7F53B3EA676B83030DA6C6EA90A"),
    (PROJECT_ROOT / "tmp/data/delivery-20261020/r1-process-rebind-plan/local-c4-phase-two-clock-adjudication-v1.json",
     "D490B6B5A67A2870CC9B4441B0666F68DD523D35AF8C49549A05109096F34411"),
    (PROJECT_ROOT / "tmp/data/delivery-20261020/r1-process-rebind-review/phase-two-exact-four-plan-v2-independent-review-01.json",
     "4387E32A7F80695112E28BEE2B9A9E8320810E0E9899B812FEB8EA455A90BD1D"),
    (PROJECT_ROOT / "tmp/data/delivery-20261020/r1-process-rebind-plan/local-c4-and-phase-two-freeze-v1.json",
     "1CD023EA697DDFE3A0CDB4082F232E7BA2D46F508DF52D9B5E35AADB1E51E332"),
    (PROJECT_ROOT / "tmp/data/delivery-20261020/r1-process-rebind-plan/local-c4-phase-two-finish-evidence-v1.json",
     "C24F004C2A2573227DD12BD428ACA7F2772945F4F8B2CCB22615C745A601DBD2"),
    (PROJECT_ROOT / "tmp/data/delivery-20261021/activity-gate-plan/code-review-v1.json",
     "A9BBAB0DE0F0E56974412EE9A9AE9ACBF2BE47C89C23758EA4721050FFC91E10"),
    (PROJECT_ROOT / "tmp/data/delivery-20261021/r1-normal-reentry-01/pre-receipt.json",
     "F6189BA45E489AAB1CCCB2D94E3D109F8A346A446090D0F1561B7E90414C7942"),
    (PROJECT_ROOT / "tmp/data/delivery-20261021/r1-normal-reentry-01/result.json",
     "9A0EA65707D0C9B80674EA74927C14B7F2285EA3D3B7F83D4806199FD83F0205"),
    (PROJECT_ROOT / "tmp/data/delivery-20261021/r1-log-scope-01/result.json",
     "B1DCDC50794D3683FF49EA7B9AE33432E5203D32CB96444530C0B9E573DEC502"),
    (PROJECT_ROOT / "tmp/data/delivery-20261020/r1-device-preflight-01/verify_retained_snapshot.py",
     "C2C74F2BA6A78FFE795D1E85E65761916B7C421E537DC964C6179EDB893019D7"),
    (PROJECT_ROOT / "tmp/data/delivery-20261021/r1-marker-rebind-plan/plan-v1.json",
     "1052A7B18CA6D94DFAAA13959243E919FBF15274E7EBFBB1A6A72550F44CBCAB"),
    (PROJECT_ROOT / "tmp/data/delivery-20261021/r1-marker-rebind-plan/independent-plan-review-v1.json",
     "A2EF55ADDE33633CC9B549BBA94C3861F904561552C0CED974E2541615BC770B"),
    (PROJECT_ROOT / "tmp/data/delivery-20261021/r1-marker-rebind-plan/local-c4-c5-implementation-freeze-v1.json",
     "3E36522A4A9A5CA3A5FDF3E5926CDC0BD4E5514FA7DFAD3E8293749E881A4763"),
)


def native_budget(remaining_ms):
    if type(remaining_ms) is not int or remaining_ms <= 25000:
        raise ValueError("INSUFFICIENT_DIAGNOSIS_BUDGET")
    native = min(120000, remaining_ms - 25000)
    return native, native + 5000


def load_registry_parser():
    source = AST_SOURCE.read_bytes()
    if hashlib.sha256(source).hexdigest().upper() != AST_SHA.upper():
        raise ValueError("REGISTRY_PARSER_SOURCE_CHANGED")
    parsed = ast.parse(source)
    names = {"clear_buffer", "validate_retained_registry"}
    definitions = [node for node in parsed.body if isinstance(node, ast.FunctionDef) and node.name in names]
    if len(definitions) != 2 or {node.name for node in definitions} != names:
        raise ValueError("REGISTRY_PARSER_DEFINITION_MISMATCH")
    namespace = {"hashlib": hashlib, "hmac": hmac}
    # 只执行两个已锁定原函数定义；原模块顶层的采集入口不会运行。
    exec(compile(ast.Module(body=definitions, type_ignores=[]), str(AST_SOURCE), "exec"), namespace)
    return {name: namespace[name] for name in names}


def _transport(category, argv, timeout):
    return subprocess.run(argv, stdout=subprocess.PIPE, stderr=subprocess.PIPE, timeout=timeout, check=False)


class ObservationStopped(Exception):
    """固定错误码；异常消息、凭据和原始敏感缓冲不进入证据。"""


def _sha(raw):
    return hashlib.sha256(raw).hexdigest()


def _require(condition, code):
    if not condition:
        raise ObservationStopped(code)


def _write_json(path, value):
    with path.open("x", encoding="utf-8", newline="\n") as stream:
        json.dump(value, stream, ensure_ascii=False, indent=2, allow_nan=False)
        stream.write("\n")
        stream.flush()
        os.fsync(stream.fileno())


def _utc():
    return datetime.datetime.fromtimestamp(time.time(), datetime.timezone.utc).isoformat()


def _shell(command):
    return ["exec-out", "su", "0", "sh", "-o", "pipefail", "-c", command]


class _Window:
    def __init__(self):
        self.started = time.monotonic()
        self.started_utc = _utc()
        self.end = self.started + 180
        self.receipts = []

    def query(self, category, tail, cap, stage_end, instrument_wait_ms=None):
        started = time.monotonic()
        remaining = min(self.end, stage_end) - started
        timeout = min(15, remaining) if instrument_wait_ms is None else instrument_wait_ms / 1000
        _require(timeout > 0 and timeout <= remaining, "COMMAND_BUDGET_EXPIRED")
        if instrument_wait_ms is not None:
            _require(timeout <= self.end - started - 20, "POSTCHECK_RESERVE_LOST")
        argv = [ADB, "-s", SERIAL, *tail]
        receipt = {"category": category, "startedAtUtc": _utc(), "startedMonotonicOffsetSeconds": started - self.started,
                   "argvSha256": _sha(json.dumps(argv, separators=(",", ":")).encode()), "timeoutSeconds": timeout,
                   "exitCode": None, "timedOut": False}
        self.receipts.append(receipt)
        data = bytearray()
        try:
            proc = _transport(category, argv, timeout)
            receipt["exitCode"] = proc.returncode
            # 敏感输出只归当前内存所有者；证据只保存长度和摘要。
            data = bytearray(proc.stdout or b"")
            receipt["stderrBytes"] = len(proc.stderr or b"")
            receipt["stderrSha256"] = _sha(proc.stderr or b"")
            del proc
            receipt["stdoutBytes"] = len(data)
            receipt["stdoutSha256"] = _sha(data)
            _require(receipt["exitCode"] == 0, "COMMAND_NONZERO")
            _require(len(data) <= cap, "COMMAND_OUTPUT_LIMIT")
            ended = time.monotonic()
            _require(ended - started <= timeout and ended <= min(self.end, stage_end), "COMMAND_LATE")
            return data
        except subprocess.TimeoutExpired:
            receipt["timedOut"] = True
            raise ObservationStopped("COMMAND_TIMEOUT") from None
        except BaseException:
            data[:] = b"\0" * len(data)
            data.clear()
            raise
        finally:
            receipt["endedAtUtc"] = _utc()
            receipt["endedMonotonicOffsetSeconds"] = time.monotonic() - self.started


def _text(raw):
    try:
        return raw.decode("utf-8", errors="strict")
    finally:
        raw[:] = b"\0" * len(raw)
        raw.clear()


def _metadata(text):
    lines = text.strip().splitlines()
    _require(len(lines) == 2, "FILE_FACT_SCHEMA")
    fields = lines[0].split()
    _require(len(fields) == 6 and all(re.fullmatch(r"0|[1-9][0-9]*", n) for n in fields[:5])
             and re.fullmatch(r"[0-9a-fA-F]+", fields[5]) is not None, "FILE_FACT_NUMERIC")
    numbers = [int(n) for n in fields[:5]]
    _require(all(n <= 9223372036854775807 for n in numbers) and stat.S_ISREG(int(fields[5], 16)), "FILE_NOT_REGULAR")
    digest = lines[1].split()[0]
    _require(re.fullmatch(r"[0-9a-f]{64}", digest) is not None, "FILE_FACT_SHA")
    return {"identity": numbers, "sha256": digest}


def _fact_command(path):
    quoted = shlex.quote(path)
    return "stat -c '%d %i %s %Y %Z %f' " + quoted + " && sha256sum " + quoted


def _process(text):
    match = re.fullmatch(r"STAT\n([^\n]+)\nUID\nUid:\s*(\d+)\s+(\d+)\s+(\d+)\s+(\d+)\s*\nCMDLINE\n([^\n]*)\nBOOT_ID\n([^\n]+)\n?", text)
    _require(match is not None, "PROCESS_RECEIPT_SCHEMA")
    proc_stat = match[1]
    values = proc_stat[proc_stat.rfind(")") + 2:].split()
    _require(proc_stat.startswith(EXPECTED_PID + " (") and len(values) > 19 and values[19] == EXPECTED_TICKS,
             "PROCESS_START_IDENTITY")
    _require(all(match[i] == EXPECTED_UID for i in range(2, 6)), "PROCESS_UID_IDENTITY")
    _require([part for part in match[6].split("\0") if part] == ["is.xyz.mpv"] and match[7] == EXPECTED_BOOT,
             "PROCESS_BOOT_CMDLINE_IDENTITY")


def _elf_loads(path, expected_sha):
    raw = path.read_bytes()
    _require(_sha(raw) == expected_sha, "LOCAL_ELF_SHA_CHANGED")
    _require(raw[:6] == b"\x7fELF\x02\x01" and len(raw) >= 64, "LOCAL_ELF_HEADER")
    offset = struct.unpack_from("<Q", raw, 32)[0]
    entry_size, count = struct.unpack_from("<HH", raw, 54)
    _require(entry_size >= 56 and count > 0 and offset + entry_size * count <= len(raw), "LOCAL_ELF_PHDR")
    loads = []
    for index in range(count):
        start = offset + index * entry_size
        if struct.unpack_from("<I", raw, start)[0] == 1:
            file_offset, address, _, size = struct.unpack_from("<QQQQ", raw, start + 8)
            if size:
                loads.append((file_offset, address, size))
    _require(bool(loads), "LOCAL_ELF_NO_LOAD")
    return loads


def _native_maps(maps, page_size):
    _require(page_size > 0 and page_size & (page_size - 1) == 0, "PAGE_SIZE_INVALID")
    text = maps.decode("ascii", errors="strict")
    identities, paths = [], []
    for name in ("libplayer.so", "libc++_shared.so"):
        rows = []
        for line in text.splitlines():
            fields = line.split(None, 5)
            if len(fields) == 6 and (fields[5].endswith("/" + name) or fields[5].endswith("/" + name + " (deleted)")):
                _require(not fields[5].endswith(" (deleted)"), "NATIVE_MAPPING_DELETED")
                begin, end = (int(n, 16) for n in fields[0].split("-"))
                major, minor = (int(n, 16) for n in fields[3].split(":"))
                rows.append((begin, end, int(fields[2], 16), major, minor, int(fields[4]), fields[5]))
        _require(bool(rows) and len({(r[3], r[4], r[5], r[6]) for r in rows}) == 1, "NATIVE_MAPPING_IDENTITY")
        loads = _elf_loads(ELF_PATHS[name], NATIVE_SHAS[name])
        first = [r for r in rows if r[2] == 0]
        zero_loads = [load for load in loads if load[0] // page_size == 0]
        _require(len(first) == 1 and len(zero_loads) == 1, "NATIVE_LOAD_BIAS_AMBIGUOUS")
        bias = first[0][0] - zero_loads[0][1] // page_size * page_size
        _require(bias > 0 and bias % page_size == 0, "NATIVE_LOAD_BIAS_INVALID")
        # 与原 Native 相同的文件页关系；最后仍由原已加载实例的 NOLOAD/guard 复核。
        for begin, end, offset, *_ in rows:
            _require(begin < end and begin % page_size == end % page_size == offset % page_size == 0, "NATIVE_MAP_ALIGNMENT")
            covered = begin
            while covered < end:
                next_address = covered
                for file_offset, address, size in loads:
                    load_offset = file_offset // page_size * page_size
                    load_address = bias + address // page_size * page_size
                    load_end = load_address + ((file_offset + size + page_size - 1) // page_size * page_size - load_offset)
                    if load_address <= covered < load_end and offset + covered - begin == load_offset + covered - load_address:
                        next_address = max(next_address, min(end, load_end))
                _require(next_address > covered, "NATIVE_MAP_LOAD_GAP")
                covered = next_address
        major, minor, inode, path = rows[0][3:]
        identities.extend((major, minor, inode, bias))
        paths.append(path)
    return {"playerPath": paths[0], "libcxxPath": paths[1], "nativeIdentity": identities}


def _inactive_activity_records(activities):
    # 摘要只能引用同一条详细记录，不能从相邻记录借用停止或可见性字段。
    lines = activities.splitlines()
    records = {}
    identities = {}
    references = set()
    for index, line in enumerate(lines):
        targets = list(re.finditer(r"is\.xyz\.mpv/([^\s}]+)", line))
        if not targets:
            continue
        matches = list(re.finditer(r"ActivityRecord\{([0-9a-fA-F]+) u(\d+) is\.xyz\.mpv/([^\s}]+) t(\d+)\}", line))
        _require(all(target[1] in (".home.HomeActivity", "is.xyz.mpv.home.HomeActivity")
                     or any(match.start() <= target.start() < match.end() for match in matches)
                     for target in targets), "BUSINESS_ACTIVITY_ACTIVE")
        for match in matches:
            record, user, component, task = match.groups()
            component = "is.xyz.mpv" + component if component.startswith(".") else component
            identity = (user, component, task)
            _require(record not in identities or identities[record] == identity, "BUSINESS_ACTIVITY_ACTIVE")
            identities[record] = identity
            if component == "is.xyz.mpv.home.HomeActivity":
                continue
            references.add(record)
            prefix = line[:match.start()]
            _require(not re.search(r"resumed|topRunningActivity|topActivity|mFocusedActivity", prefix, re.I),
                     "BUSINESS_ACTIVITY_ACTIVE")
            if not re.fullmatch(r"\s*\* Hist #\d+:\s*", prefix):
                continue
            _require(not line[match.end():].strip(), "BUSINESS_ACTIVITY_ACTIVE")
            indent = len(line) - len(line.lstrip())
            details = []
            for detail in lines[index + 1:]:
                if detail.strip() and (len(detail) - len(detail.lstrip()) <= indent or "ActivityRecord{" in detail):
                    break
                details.append(detail)
            detail_text = "\n".join(details)
            names = r"state|mState|stopped|mStopped|visible|mVisible|mVisibleRequested"
            fields = re.findall(r"\b(" + names + r")[ \t]*=[ \t]*([^\s,]*)", detail_text)
            _require(len(fields) == len(re.findall(r"\b(?:" + names + r")\b", detail_text)),
                     "BUSINESS_ACTIVITY_ACTIVE")
            # 同义字段、重复字段都必须一致；未知值和缺字段都不能证明空闲。
            for aliases, expected in ((("state", "mState"), "STOPPED"),
                                      (("stopped", "mStopped"), "true"),
                                      (("visible", "mVisible"), "false"),
                                      (("mVisibleRequested",), "false")):
                _require({value for name, value in fields if name in aliases} == {expected},
                         "BUSINESS_ACTIVITY_ACTIVE")
            records[record] = identity
    _require(references <= records.keys(), "BUSINESS_ACTIVITY_ACTIVE")


def _business(text):
    match = re.fullmatch(r"SERVICES\n(.*?)\nACTIVITIES\n(.*?)\nMEDIA\n(.*)", text, re.S)
    _require(match is not None and all(part.strip() for part in match.groups()), "BUSINESS_OBSERVATION_MISSING")
    services, activities, media = match.groups()
    _require("ServiceRecord{" not in services and "is.xyz.mpv.fileoperation" not in services, "BUSINESS_SERVICE_ACTIVE")
    _require("ACTIVITY MANAGER SERVICES" in services or "(no services)" in services or "(nothing)" in services,
             "BUSINESS_SERVICES_UNRECOGNIZED")
    _inactive_activity_records(activities)
    _require("ACTIVITY MANAGER ACTIVITIES" in activities or "(no activities)" in activities or "(nothing)" in activities,
             "BUSINESS_ACTIVITIES_UNRECOGNIZED")
    _require("is.xyz.mpv" not in media and ("MEDIA SESSION SERVICE" in media or "(no sessions)" in media),
             "BUSINESS_MEDIA_ACTIVE_OR_UNKNOWN")


def _snapshot(stage, window, stage_end, parser, page_size):
    def query(stem, command, cap=65536):
        return window.query(stage + "_" + stem, _shell(command), cap, stage_end)

    _require(_text(query("pid", "pidof is.xyz.mpv", 128)).strip() == EXPECTED_PID, "PID_NOT_EXACT_SINGLE")
    identity_command = ("printf 'STAT\\n'; cat /proc/5361/stat; printf '\\nUID\\n'; grep '^Uid:' /proc/5361/status; "
                        "printf '\\nCMDLINE\\n'; cat /proc/5361/cmdline; printf '\\nBOOT_ID\\n'; cat /proc/sys/kernel/random/boot_id")
    # shell 的分隔空行只用于分段，不允许缺失实际字段。
    process_text = _text(query("process", identity_command, 8192)).replace("\n\n", "\n")
    _process(process_text)
    package_text = _text(query("package", "printf 'PATH\\n'; pm path is.xyz.mpv; printf 'METADATA\\n'; dumpsys package is.xyz.mpv", 131072))
    match = re.fullmatch(r"PATH\npackage:([^\n]+)\nMETADATA\n(.*)", package_text, re.S)
    _require(match is not None, "PACKAGE_RECEIPT_SCHEMA")
    apk_path, metadata = match.groups()
    _require(apk_path.startswith("/data/app/") and apk_path.endswith("/base.apk") and "\n" not in apk_path,
             "PACKAGE_PATH_INVALID")
    _require(set(re.findall(r"(?m)^\s*userId=(\d+)\s*$", metadata)) == {EXPECTED_UID}
             and set(re.findall(r"(?m)^\s*codePath=(\S+)\s*$", metadata)) == {apk_path.rsplit("/", 1)[0]}
             and set(re.findall(r"\bversionCode=(\d+)\b", metadata)) == {"8046"}, "PACKAGE_IDENTITY")
    apk = _metadata(_text(query("apk", _fact_command(apk_path), 1024)))
    _require(apk["identity"][2] == APK_BYTES and apk["sha256"] == APK_SHA, "APK_IDENTITY")
    local_command = " && ".join(_fact_command(path) for path in LOCAL_PATHS)
    local_lines = _text(query("local_meta", local_command, 4096)).strip().splitlines()
    _require(len(local_lines) == 8, "LOCAL_METADATA_SCHEMA")
    local = [_metadata("\n".join(local_lines[index:index + 2])) for index in range(0, 8, 2)]
    _require(local[0]["identity"][2] == 583 and local[0]["sha256"] == EXPECTED_REGISTRY_SHA
             and local[1]["identity"][2] == 32 and local[3]["identity"][2] == 939
             and local[3]["sha256"] == EXPECTED_CONFIG_SHA, "LOCAL_FIXED_IDENTITY")
    owned = []
    try:
        for stem, path, limit in (("registry_a", LOCAL_PATHS[0], 583), ("key_a", LOCAL_PATHS[1], 32),
                                  ("registry_b", LOCAL_PATHS[0], 583), ("key_b", LOCAL_PATHS[1], 32)):
            owned.append(query(stem, "head -c " + str(limit + 1) + " " + shlex.quote(path), limit))
        raw_a, key_a, raw_b, key_b = owned
        facts = parser["validate_retained_registry"](raw_a, raw_b, key_a, key_b)
        _require(facts["trustedRetainedSnapshot"] and facts["registryRecordCount"] == 4
                 and facts["registrySizeBytes"] == 583 and facts["registrySha256"] == EXPECTED_REGISTRY_SHA
                 and [record["recordSha256"] for record in facts["records"]] == EXPECTED_RECORD_SHAS,
                 "REGISTRY_NOT_EXACT_AUTHENTICATED_FOUR")
        _require(_sha(key_a) == local[1]["sha256"], "KEY_METADATA_DISAGREES")
    finally:
        for buffer in owned:
            parser["clear_buffer"](buffer)
    after_lines = _text(query("local_meta_after", local_command, 4096)).strip().splitlines()
    _require(len(after_lines) == 8, "LOCAL_METADATA_AFTER_SCHEMA")
    after_local = [_metadata("\n".join(after_lines[index:index + 2])) for index in range(0, 8, 2)]
    _require(after_local == local, "LOCAL_FILE_IDENTITY_CHANGED_DURING_SNAPSHOT")
    _business(_text(query("business", "printf 'SERVICES\\n'; dumpsys activity services is.xyz.mpv; "
                         "printf '\\nACTIVITIES\\n'; dumpsys activity activities; printf '\\nMEDIA\\n'; dumpsys media_session", 262144)))
    maps = query("maps", "cat /proc/5361/maps", 1048576)
    try:
        native = _native_maps(maps, page_size)
    finally:
        parser["clear_buffer"](maps)
    native_facts = []
    for index, stem, path, name in ((0, "player", native["playerPath"], "libplayer.so"),
                                    (4, "libcxx", native["libcxxPath"], "libc++_shared.so")):
        fact = _metadata(_text(query(stem, _fact_command(path), 1024)))
        device, inode, size = fact["identity"][:3]
        major = ((device >> 8) & 0xfff) | ((device >> 32) & 0xfffff000)
        minor = (device & 0xff) | ((device >> 12) & 0xffffff00)
        _require(fact["sha256"] == NATIVE_SHAS[name] and 0 < size <= 16777216
                 and [major, minor, inode] == native["nativeIdentity"][index:index + 3], "NATIVE_FILE_IDENTITY")
        native_facts.append(fact)
    return {"apkPath": apk_path, "apk": apk, "local": local, "native": native, "nativeFacts": native_facts}


def _validate_terminal(text, nonce, manifest_sha, elapsed_deadline):
    fields = {}
    codes = []
    for line in text.splitlines():
        if line.startswith("INSTRUMENTATION_RESULT: "):
            key, separator, value = line[len("INSTRUMENTATION_RESULT: "):].partition("=")
            _require(separator and key not in fields, "DIAGNOSIS_DUPLICATE_OR_MALFORMED_RESULT")
            fields[key] = value
        elif line.startswith("INSTRUMENTATION_CODE: "):
            codes.append(line[len("INSTRUMENTATION_CODE: "):])
        else:
            _require(not line.strip(), "DIAGNOSIS_UNEXPECTED_OUTPUT")
    required = {"status": "READ_ONLY_OBSERVATION_COMPLETE", "code": "0", "phase": "postcheck", "record": "-1",
                "observedRecords": "4", "nonce": nonce, "manifestHash": manifest_sha}
    _require(codes == ["0"] and all(fields.get(key) == value for key, value in required.items()), "DIAGNOSIS_NOT_COMPLETE")
    completed = fields.get("diagnosisCompletedElapsedRealtimeMs", "")
    _require(re.fullmatch(r"[1-9][0-9]*", completed) is not None
             and int(completed) < elapsed_deadline <= 9223372036854775807, "DIAGNOSIS_COMPLETION_LATE_OR_MISSING")
    allowed = set(required)
    allowed.add("diagnosisCompletedElapsedRealtimeMs")
    result = []
    for index in range(4):
        prefix = "record" + str(index) + "_"
        for suffix in ("complete", "indexZero"):
            _require(fields.get(prefix + suffix) in ("true", "false"), "DIAGNOSIS_RECORD_MISSING")
        code = fields.get(prefix + "tempCode")
        _require(code in ("0", "3"), "DIAGNOSIS_TEMP_CODE")
        allowed.update(prefix + suffix for suffix in ("complete", "indexZero", "tempCode"))
        if code == "0":
            _require(fields.get(prefix + "tempType") == "1" and fields.get(prefix + "tempStorageMatched") == "true",
                     "DIAGNOSIS_TEMP_IDENTITY")
            flags = fields.get(prefix + "tempFlags", "")
            _require(re.fullmatch(r"[1-9][0-9]*", flags) is not None and 1 <= int(flags) <= 15 and int(flags) & 1,
                     "DIAGNOSIS_TEMP_FLAGS")
            for suffix in ("tempSize", "tempMtime", "tempChange"):
                _require(re.fullmatch(r"0|[1-9][0-9]*", fields.get(prefix + suffix, "")) is not None, "DIAGNOSIS_TEMP_METADATA")
            _require(re.fullmatch(r"[0-9a-f]{1,16}", fields.get(prefix + "tempIndex", "")) is not None, "DIAGNOSIS_TEMP_INDEX")
            allowed.update(prefix + suffix for suffix in ("tempType", "tempFlags", "tempStorageMatched", "tempSize",
                                                         "tempMtime", "tempChange", "tempIndex"))
        result.append({key: value for key, value in fields.items() if key.startswith(prefix)})
    _require(set(fields) == allowed, "DIAGNOSIS_UNEXPECTED_FIELDS")
    return result


def _admission(campaign, path, expected_sha):
    _require(campaign.absolute() == CAMPAIGN.absolute() == campaign.resolve(), "CAMPAIGN_PATH_MISMATCH")
    _require(path.absolute() == (CAMPAIGN / "admission.json").absolute() == path.resolve(), "ADMISSION_PATH_MISMATCH")
    _require(isinstance(expected_sha, str) and re.fullmatch(r"[0-9a-fA-F]{64}", expected_sha), "ADMISSION_SHA_INVALID")
    raw = path.read_bytes()
    _require(len(raw) <= 65536 and _sha(raw) == expected_sha.lower(), "ADMISSION_SHA_CHANGED")
    value = json.loads(raw)
    keys = {"schemaVersion", "freezeReference", "rootExecutionApproved", "offlineTestsPassed", "independentReviewSha256",
            "sourceSha256", "testApkSha256", "nonce"}
    _require(isinstance(value, dict) and set(value) == keys and type(value["schemaVersion"]) is int and value["schemaVersion"] == 1
             and value["freezeReference"] == FREEZE_REFERENCE and value["rootExecutionApproved"] is True
             and value["offlineTestsPassed"] is True and re.fullmatch(r"[0-9a-f]{32}", value["nonce"]), "ADMISSION_BINDING")
    sources = {relative: _sha((PROJECT_ROOT / relative).read_bytes()) for relative in SOURCE_PATHS}
    _require(value["sourceSha256"] == sources and value["testApkSha256"] == _sha(TEST_APK.read_bytes()), "SOURCE_OR_TEST_APK_CHANGED")
    for frozen_path, digest in FROZEN_INPUTS:
        _require(_sha(frozen_path.read_bytes()).upper() == digest.upper(), "FROZEN_INPUT_CHANGED")
    review_raw = REVIEW_PATH.read_bytes()
    _require(_sha(review_raw) == value["independentReviewSha256"], "IMPLEMENTATION_REVIEW_CHANGED")
    review = json.loads(review_raw)
    _require(type(review["criticalCount"]) is int and review["criticalCount"] == 0 and type(review["requiredCount"]) is int
             and review["requiredCount"] == 0 and review["sourceSha256"] == sources
             and review["testApkSha256"] == value["testApkSha256"], "IMPLEMENTATION_REVIEW_NOT_BOUND")
    return value


def execute_once(campaign, admission_path, expected_sha):
    """一次消费覆盖前验、单次 test 安装、唯一 no-restart 附加及及时成功后的固定后验。"""
    campaign, admission_path = Path(campaign), Path(admission_path)
    result = {"status": "NOT_RUN", "freezeReference": FREEZE_REFERENCE, "launchPerformed": False,
              "historicalRecoveryTerminal": "UNKNOWN", "globalNasIdle": "NOT_EVALUATED", "receipts": []}
    lock = CAMPAIGN / "attempt-consumed.json"
    result_path = CAMPAIGN / "result.json"
    if os.path.lexists(lock) or os.path.lexists(result_path):
        return {**result, "errorCode": "BUDGET_ALREADY_CONSUMED"}
    window = None
    consumed = False
    try:
        admitted = _admission(campaign, admission_path, expected_sha)
        parser = load_registry_parser()
        android_match = re.search(r"\$androidIdExpected\s*=\s*'([0-9a-f]+)'", ANDROID_ID_SOURCE.read_text(encoding="utf-8"))
        _require(android_match is not None, "TRUSTED_ANDROID_ID_MISSING")
        window = _Window()
        try:
            _write_json(lock, {"freezeReference": FREEZE_REFERENCE, "admissionSha256": expected_sha.lower(),
                               "sourceSha256": admitted["sourceSha256"], "testApkSha256": admitted["testApkSha256"],
                               "independentReviewSha256": admitted["independentReviewSha256"], "nonce": admitted["nonce"],
                               "startedAtUtc": window.started_utc, "mainWindowSeconds": 180, "attemptsConsumed": 1})
        except FileExistsError:
            return {**result, "errorCode": "BUDGET_ALREADY_CONSUMED"}
        consumed = True
        _require(json.loads(lock.read_bytes())["admissionSha256"] == expected_sha.lower(), "CONSUMPTION_READBACK_FAILED")
        result["status"] = "UNKNOWN"
        pre_end = window.started + 60
        _require(_text(window.query("device_state", ["get-state"], 64, pre_end)).strip() == "device", "DEVICE_NOT_READY")
        _require(_text(window.query("android_user", _shell("am get-current-user"), 32, pre_end)).strip() == "0", "ANDROID_USER_CHANGED")
        _require(_text(window.query("android_id", _shell("settings get secure android_id"), 64, pre_end)).strip() == android_match[1],
                 "ANDROID_ID_CHANGED")
        page_text = _text(window.query("page_size", _shell("getconf PAGESIZE"), 32, pre_end)).strip()
        _require(re.fullmatch(r"[1-9][0-9]*", page_text), "PAGE_SIZE_SCHEMA")
        page_size = int(page_text)
        before = _snapshot("pre", window, pre_end, parser, page_size)
        _require(_sha(TEST_APK.read_bytes()) == admitted["testApkSha256"], "TEST_APK_CHANGED_BEFORE_INSTALL")
        install = _text(window.query("test_install", ["install", "-r", "-t", str(TEST_APK)], 65536, pre_end))
        _require(install.strip().splitlines()[-1:] == ["Success"], "TEST_INSTALL_NOT_CONFIRMED")
        attach = _snapshot("attach", window, pre_end, parser, page_size)
        _require(attach == before, "INSTALL_OR_PREATTACH_IDENTITY_DRIFT")
        uptime_start = time.monotonic()
        uptime = _text(window.query("uptime", _shell("cat /proc/uptime"), 128, pre_end)).strip().split()
        _require(len(uptime) == 2 and re.fullmatch(r"[0-9]+\.[0-9]+", uptime[0]), "BOOTTIME_SCHEMA")
        whole, fraction = uptime[0].split(".")
        device_elapsed_ms = int(whole) * 1000 + int((fraction + "000")[:3])
        # 所有本地字节绑定再核一次；不读旧结果或通过改summary时间刷新事实。
        _admission(campaign, admission_path, expected_sha)
        now = time.monotonic()
        _require(now - window.started <= 60, "OLDEST_FACT_TOO_OLD")
        native_ms, wait_ms = native_budget(int((window.end - now) * 1000))
        elapsed_deadline = device_elapsed_ms + native_ms - int((now - uptime_start) * 1000)
        key, local_lock = attach["local"][1:3]
        arguments = {"nonce": admitted["nonce"], "manifestHash": expected_sha.lower(), "expectedPid": EXPECTED_PID,
                     "expectedStartTicks": EXPECTED_TICKS, "expectedUid": EXPECTED_UID, "expectedUser": "0",
                     "expectedBootId": EXPECTED_BOOT, "expectedCmdline": "is.xyz.mpv",
                     "deadlineElapsedRealtimeMs": str(elapsed_deadline), "nativeBudgetMs": str(native_ms),
                     "expectedKeySha256": key["sha256"], "expectedLockSha256": local_lock["sha256"],
                     "expectedKeyIdentity": ",".join(map(str, key["identity"])),
                     "expectedLockIdentity": ",".join(map(str, local_lock["identity"])), "expectedApkPath": attach["apkPath"],
                     "expectedNativeIdentity": ",".join(map(str, attach["native"]["nativeIdentity"]))}
        command = ["shell", "am", "instrument", "--user", "0", "--no-restart", "-w"]
        for name, value in arguments.items():
            command.extend(("-e", name, shlex.quote(value)))
        command.append("is.xyz.mpv.test/is.xyz.mpv.archive.R1RetainedReadOnlyInstrumentation")
        _require(time.monotonic() - window.started <= 60, "OLDEST_FACT_TOO_OLD_AT_ATTACH")
        terminal = _text(window.query("instrument", command, 65536, window.end - 20, wait_ms))
        records = _validate_terminal(terminal, admitted["nonce"], expected_sha.lower(), elapsed_deadline)
        # C4：及时、完整成功后，后验属于原主窗内单独预留的20秒；失败不走这里。
        post_end = min(window.end, time.monotonic() + 20)
        after = _snapshot("post", window, post_end, parser, page_size)
        _require(after == attach, "POSTCHECK_IDENTITY_DRIFT")
        result.update(status="READ_ONLY_OBSERVATION_COMPLETE_OF_EXACT_FOUR_ONLY", records=records,
                      observedRecords=4, nonce=admitted["nonce"], manifestHash=expected_sha.lower())
    except BaseException as exc:
        result["status"] = "UNKNOWN" if consumed or os.path.lexists(lock) else "NOT_RUN"
        result["errorCode"] = str(exc) if isinstance(exc, ObservationStopped) else type(exc).__name__
        result["firstErrorType"] = type(exc).__name__
        result["firstError"] = {"category": window.receipts[-1]["category"] if window and window.receipts else "local_admission",
                                "code": result["errorCode"]}
        result["trace"] = [{"file": Path(frame.filename).name, "line": frame.lineno, "function": frame.name}
                           for frame in traceback.extract_tb(exc.__traceback__)]
    finally:
        if window is not None:
            result["receipts"] = window.receipts
            result["startedAtUtc"] = window.started_utc
            result["elapsedSeconds"] = time.monotonic() - window.started
    if consumed or os.path.lexists(lock):
        try:
            _write_json(result_path, result)
        except Exception as exc:
            result["status"] = "UNKNOWN"
            result["evidenceWriteErrorType"] = type(exc).__name__
    elif result.get("errorCode"):
        try:
            _write_json(CAMPAIGN / "refusal.json", result)
        except FileExistsError:
            pass
        except Exception as exc:
            result["evidenceWriteErrorType"] = type(exc).__name__
    return result


def main():
    if len(sys.argv) != 2:
        print(json.dumps({"status": "NOT_RUN", "errorCode": "EXPECTED_ADMISSION_SHA_REQUIRED"}))
        return 2
    result = execute_once(CAMPAIGN, CAMPAIGN / "admission.json", sys.argv[1])
    print(json.dumps(result, ensure_ascii=False, allow_nan=False))
    return 0 if result["status"] == "READ_ONLY_OBSERVATION_COMPLETE_OF_EXACT_FOUR_ONLY" else 2


if __name__ == "__main__":
    raise SystemExit(main())
