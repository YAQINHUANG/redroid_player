#!/usr/bin/env python3
"""仅验证固定测试重绑的真实文件与 JSON 守卫，不模拟播放器事件。"""

import argparse
from datetime import datetime, timezone
import hashlib
import importlib.util
import json
from pathlib import Path
import time
import traceback


HERE = Path(__file__).resolve().parent
PROJECT = HERE.parents[3]
ASSETS = PROJECT / "build_assets/mpv_seek_completion"
OUTPUT = HERE / "load-test-rebind-controls-output-01"
ARCHIVE = HERE / "test-before-load-fixture-fix-01"
RUNNER = ASSETS / "run_core_behavior_tests.py"
SOURCE = HERE / "mpv_seek_completion_core_test.production-draft.c"
LOCK = ASSETS / "source-lock-v1.json"


def require(ok, message):
    if not ok:
        raise RuntimeError(message)


def digest(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def read_json(path):
    return json.loads(path.read_text(encoding="utf-8-sig"))


def write_new(path, value):
    with path.open("x", encoding="utf-8", newline="\n") as stream:
        json.dump(value, stream, ensure_ascii=False, indent=2)
        stream.write("\n")


def no_links(path):
    for part in (path, *path.parents):
        require(not part.is_symlink(), f"拒绝链接：{part}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--go", type=Path, required=True)
    args = parser.parse_args()
    go = read_json(args.go)
    protected = (Path(__file__), RUNNER, SOURCE, LOCK,
                 ASSETS / "materialize_and_build.py", ASSETS / "seek-completion-v1.patch",
                 ARCHIVE / "source-lock-v1.json")
    before = {}
    for path in protected:
        no_links(path)
        before[str(path)] = digest(path)
    require(go["status"] == "GO_LOAD_TEST_REBIND_CONTROLS" and
            go["controlsSha256"] == before[str(Path(__file__))] and
            go["runnerSha256"] == before[str(RUNNER)] and
            go["testSourceSha256"] == before[str(SOURCE)] and
            go["sourceLockSha256"] == before[str(LOCK)], "控制 Go 身份不符")
    expiry = datetime.fromisoformat(go["expiresUtc"].replace("Z", "+00:00"))
    require(expiry.tzinfo is not None and datetime.now(timezone.utc) < expiry, "控制 Go 已过期")
    no_links(OUTPUT)
    require(not OUTPUT.exists(), "固定控制输出已存在")
    OUTPUT.mkdir()
    deadline = time.monotonic() + 180
    spec = importlib.util.spec_from_file_location("load_rebind_runner", RUNNER)
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    current = read_json(LOCK)
    base_go = {
        "sourceLockSha256": digest(LOCK), "testOnlyRebindMode": module.TEST_REBIND_MODE,
        "buildSourceLock": module.TEST_BUILD_LOCK,
        "buildSourceLockSha256": module.TEST_BUILD_LOCK_SHA256,
        "testSourceSha256": digest(SOURCE), "runnerSha256": digest(RUNNER),
        "buildReceipt": "logs/build-receipt-negative-zero-v1.json",
        "buildReceiptSha256": module.TEST_RECEIPT_SHA256,
        "sourcesReceiptSha256": module.TEST_SOURCES_SHA256,
        "librarySha256": module.TEST_LIBRARY_SHA256,
        "parentSourcesReceiptSha256": module.OLD_SOURCES_RECEIPT_SHA256,
    }
    rows = []

    def record(name, action, reject):
        require(time.monotonic() < deadline, "控制总窗口耗尽")
        try:
            action()
        except (RuntimeError, KeyError, TypeError, ValueError, OSError) as error:
            require(reject, f"阳性控制失败 {name}: {error}")
            rows.append({"id": name, "status": "PASS", "actual": "REJECTED",
                         "errorType": type(error).__name__, "message": str(error)})
        else:
            require(not reject, f"负性控制被错误接受：{name}")
            rows.append({"id": name, "status": "PASS", "actual": "ACCEPTED"})
        print(json.dumps(rows[-1], ensure_ascii=False), flush=True)

    def fixture(name, mutate=None, reject=True):
        # 只重定向隔离文件根；固定摘要、白名单及实际守卫函数均保原。
        project = OUTPUT / name
        assets = project / "build_assets/mpv_seek_completion"
        assets.mkdir(parents=True)
        old = project / module.TEST_BUILD_LOCK
        old.parent.mkdir(parents=True)
        with old.open("xb") as stream:
            stream.write((ARCHIVE / "source-lock-v1.json").read_bytes())
        for relative in module.TEST_RECORD_PATHS:
            target = project / relative
            target.parent.mkdir(parents=True, exist_ok=True)
            with target.open("xb") as stream:
                stream.write((PROJECT / relative).read_bytes())
        lock = json.loads(json.dumps(current))
        request = dict(base_go)
        if mutate:
            mutate(lock, request, old)
        lock_path = assets / "source-lock-v1.json"
        write_new(lock_path, lock)
        actual_sha = digest(lock_path)
        if name != "wrong-current-go":
            request["sourceLockSha256"] = actual_sha
        saved = module.PROJECT, module.ASSETS
        module.PROJECT, module.ASSETS = project, assets
        try:
            record(name, lambda: module.validated_test_rebind(lock, request, actual_sha), reject)
        finally:
            module.PROJECT, module.ASSETS = saved

    def change_top(key, value):
        return lambda lock, request, old: lock.__setitem__(key, value)

    def change_meta(key, value):
        return lambda lock, request, old: lock["testOnlyRebind"].__setitem__(key, value)

    def change_go(key, value):
        return lambda lock, request, old: request.__setitem__(key, value)

    try:
        fixture("legal-two-record-rebind", reject=False)
        fixture("runtime-field-change", change_top("stage", "CHANGED"))
        fixture("bool-int-type-change", change_top("schemaVersion", True))
        fixture("int-float-type-change", change_top("schemaVersion", 1.0))
        fixture("extra-top-field", change_top("unapproved", 1))
        fixture("row-order-change", lambda lock, request, old: lock["productionInputs"].reverse())
        fixture("row-removal", lambda lock, request, old: lock["productionInputs"].pop())
        fixture("row-duplicate", lambda lock, request, old:
                lock["productionInputs"].append(dict(lock["productionInputs"][-1])))
        for field, value in (("path", "tmp/other.c"), ("bytes", True),
                             ("sha256", "0" * 64), ("extra", 1)):
            fixture("test-row-" + field, lambda lock, request, old, field=field, value=value:
                    lock["productionInputs"][-1].__setitem__(field, value))
        fixture("dependency-record-change", lambda lock, request, old:
                lock["productionInputs"][0].__setitem__("sha256", "0" * 64))
        fixture("patch-change", lambda lock, request, old:
                lock["patches"][0].__setitem__("sha256", "0" * 64))
        fixture("runtime-root-change", lambda lock, request, old:
                lock["ownedRoots"].__setitem__("wsl", "/tmp/other"))
        for field in current["testOnlyRebind"]:
            fixture("metadata-" + field, change_meta(field, "wrong"))
        fixture("metadata-extra", change_meta("extra", 1))
        fixture("build-lock-tamper", lambda lock, request, old:
                old.write_bytes(old.read_bytes() + b"\n"))
        fixture("wrong-current-go", change_go("sourceLockSha256", "0" * 64))
        for field in ("testOnlyRebindMode", "buildSourceLock", "buildSourceLockSha256",
                      "testSourceSha256", "runnerSha256", "sourcesReceiptSha256",
                      "librarySha256", "buildReceiptSha256"):
            fixture("go-" + field, change_go(field, "wrong"))
        fixture("go-old-receipt", change_go("buildReceipt", "logs/build-receipt-v1.json"))
        fixture("go-arbitrary-receipt", change_go("buildReceipt", "logs/other.json"))
        # 完整阳性调用读取真实5305及两代来源链，但不写真实 owned 根。
        root = Path(current["ownedRoots"]["wsl"])
        no_links(root)
        record("real-fixed-library-parent-chain", lambda: module.validated_build_receipt(
            root, current, base_go, digest(LOCK)), False)
        old_go = {key: value for key, value in base_go.items()
                  if key not in ("testOnlyRebindMode", "buildSourceLock", "buildSourceLockSha256")}
        old_go.update(buildReceipt="logs/build-receipt-v1.json",
                      buildReceiptSha256=module.OLD_BUILD_RECEIPT_SHA256,
                      sourceLockSha256=module.TEST_BUILD_LOCK_SHA256)
        record("old-receipt-cannot-cover-new-library", lambda: module.validated_build_receipt(
            root, read_json(ARCHIVE / "source-lock-v1.json"), old_go,
            module.TEST_BUILD_LOCK_SHA256), True)
        # 直接调用 main 使用的写出函数，证明旧 receipt 不被新增诊断字段破坏。
        old_receipt_path = root / "logs/build-receipt-v1.json"
        new_receipt_path = root / base_go["buildReceipt"]
        old_receipt, new_receipt = read_json(old_receipt_path), read_json(new_receipt_path)
        require("sourcesReceiptSha256" not in old_receipt, "原旧 receipt 形状已改变")
        receipt_hashes = digest(old_receipt_path), digest(new_receipt_path)
        library = Path(new_receipt["library"])
        old_output, new_output, missing_output = (OUTPUT / name for name in
            ("identity-old-branch", "identity-rebind-branch", "identity-missing-source"))
        for directory in (old_output, new_output, missing_output):
            directory.mkdir()

        def write_old_identity():
            module.write_test_build_identities(old_output,
                read_json(ARCHIVE / "source-lock-v1.json"), old_receipt,
                old_go, root, SOURCE, library)
            require(not list(old_output.iterdir()), "旧分支不应新增身份诊断文件")

        def write_new_identity():
            module.write_test_build_identities(new_output, current, new_receipt,
                base_go, root, SOURCE, library)
            actual = read_json(new_output / "test-build-identities.json")
            expected = {
                "currentTestSourceLockSha256": digest(LOCK),
                "buildSourceLockSha256": module.TEST_BUILD_LOCK_SHA256,
                "testSourceSha256": digest(SOURCE), "runnerSha256": digest(RUNNER),
                "buildReceiptSha256": digest(new_receipt_path),
                "sourcesReceiptSha256": module.TEST_SOURCES_SHA256,
                "librarySha256": digest(library),
            }
            require(actual == expected, "重绑分支实际诊断内容不符")

        record("identity-old-receipt-no-new-field-no-write", write_old_identity, False)
        record("identity-rebind-actual-file-content", write_new_identity, False)
        saved_identity_sha = digest(new_output / "test-build-identities.json")
        record("identity-rebind-create-new-no-overwrite", lambda:
            module.write_test_build_identities(new_output, current, new_receipt,
                base_go, root, SOURCE, library), True)
        require(digest(new_output / "test-build-identities.json") == saved_identity_sha,
                "已有诊断文件被覆盖")
        missing = dict(new_receipt)
        del missing["sourcesReceiptSha256"]
        record("identity-rebind-missing-source-no-default", lambda:
            module.write_test_build_identities(missing_output, current, missing,
                base_go, root, SOURCE, library), True)
        require(not list(missing_output.iterdir()), "缺来源摘要不得写出身份文件")
        require(receipt_hashes == (digest(old_receipt_path), digest(new_receipt_path)),
                "原新旧 receipt 被写入")
        after = {str(path): digest(path) for path in protected}
        require(before == after, "受保护输入发生变化")
        write_new(OUTPUT / "result.json", {
            "status": "GUARD_CONTROLS_PREPARATION_ONLY", "cases": rows,
            "before": before, "after": after, "loadBehavior": "NOT_RUN",
            "fullMatrix": "NOT_READY", "ownedChildren": "NONE_CREATED"})
    except BaseException as error:
        write_new(OUTPUT / "first-error.json", {"status": "STOPPED_FIRST_ERROR",
                  "error": str(error), "traceback": traceback.format_exc(), "cases": rows})
        raise


if __name__ == "__main__":
    main()
