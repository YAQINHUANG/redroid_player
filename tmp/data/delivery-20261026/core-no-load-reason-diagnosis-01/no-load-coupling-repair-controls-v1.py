#!/usr/bin/env python3
"""第三个固定补修的真实来源控制；不以文件夹具冒充播放器运行。"""

import argparse
import copy
from datetime import datetime, timezone
import hashlib
import importlib.util
import json
from pathlib import Path
import shutil
import sys
import time
import traceback
from unittest.mock import patch

HERE = Path(__file__).resolve().parent
PROJECT = HERE.parents[3]
ASSETS = PROJECT / "build_assets/mpv_seek_completion"
OLD = PROJECT / "tmp/data/delivery-20261025/core-s1-resume"
OUTPUT = HERE / "no-load-coupling-repair-controls-output-01"


def load(name, path):
    spec = importlib.util.spec_from_file_location(name, path)
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def read(path):
    return json.loads(path.read_text(encoding="utf-8-sig"))


def save(path, value):
    path.write_text(json.dumps(value, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


def copy_new(source, target):
    target.parent.mkdir(parents=True, exist_ok=True)
    with source.open("rb") as incoming, target.open("xb") as outgoing:
        shutil.copyfileobj(incoming, outgoing)
    assert source.read_bytes() == target.read_bytes()


def helper_fixture(old, audio, helper, workspace):
    root, audio_lock, _, go_path, constants, audio_profile = audio.materializer_fixture(old, helper, workspace)
    project = constants["PROJECT"]
    profile = helper._fixed_repair_profile("repair-no-load-coupling")
    archive = root / "logs/audio-handshake-before-repair-01"
    archive.mkdir()
    for source, target in ((root / "prefix/lib/libmpv.so.2.5.0", archive / "libmpv.so.2.5.0"),
                           (root / audio_profile["parentBuild"], archive / "build-receipt-v1.json"),
                           (root / audio_profile["parentSources"], archive / "materialized-sources-v1.json"),
                           (project / audio_profile["parentLock"], archive / "source-lock-v1.json"),
                           (project / audio_profile["testLock"], archive / "current-test-source-lock-v1.json")):
        copy_new(source, target)
    for name in audio_lock["snapshotPatchAllowlist"]:
        copy_new(root / "src/mpv" / name, archive / "sources" / name)
    command = root / "src/mpv/player/command.c"
    command.write_bytes(b"audio repaired command\n")
    library = root / "prefix/lib/libmpv.so.2.5.0"
    library.write_bytes(b"audio installed fixture library\n")
    source_relative = "tmp/data/delivery-20261025/core-s1-resume/mpv_seek_completion_core_test.production-draft.c"
    copy_new(PROJECT / source_relative, project / source_relative)
    parent_lock = copy.deepcopy(audio_lock)
    parent_lock["productionInputs"].append({"path": source_relative, "bytes": 1, "sha256": "b" * 64})
    parent_path = project / profile["parentLock"]
    parent_path.parent.mkdir(parents=True, exist_ok=True)
    old.write_new(parent_path, parent_lock)
    audio.pad_json(parent_path, 37227)
    sources = read(root / audio_profile["parentSources"])
    sources.update(patches=parent_lock["patches"], sourceLockSha256=digest(parent_path),
                   parentBuildReceiptSha256=audio_profile["parentBuildSha256"],
                   parentSourcesReceiptSha256=audio_profile["parentSourcesSha256"],
                   parentSourceLockSha256=audio_profile["parentLockSha256"],
                   parentCurrentTestLockSha256=audio_profile["testLockSha256"])
    sources["sources"]["mpv"].update(patches=parent_lock["patches"], entries=helper.export_manifest(root / "src/mpv"))
    source_path = root / profile["parentSources"]
    old.write_new(source_path, sources)
    build = {"status": "BUILT_LINKED_BEHAVIOR_NOT_RUN", "freezeReference": parent_lock["freezeReference"],
             "sourceLockSha256": digest(parent_path), "patchSha256": parent_lock["patches"][1]["sha256"],
             "library": str(library), "librarySha256": digest(library),
             "sourcesReceipt": str(source_path), "sourcesReceiptSha256": digest(source_path),
             "parentBuildReceiptSha256": audio_profile["parentBuildSha256"],
             "parentSourcesReceiptSha256": audio_profile["parentSourcesSha256"],
             "parentSourceLockSha256": audio_profile["parentLockSha256"],
             "parentCurrentTestLockSha256": audio_profile["testLockSha256"],
             "parentCurrentTestLockArchive": str(archive / "current-test-source-lock-v1.json"),
             "parentLibrarySha256": audio_profile["parentLibrarySha256"],
             "parentLibraryArchive": str(archive / "libmpv.so.2.5.0")}
    old.write_new(root / profile["parentBuild"], build)
    delta = project / profile["delta"]
    old.bytes_file(delta, b"diff --git a/player/command.c b/player/command.c\n"
                   b"--- a/player/command.c\n+++ b/player/command.c\n@@ -1 +1 @@\n"
                   b"-audio repaired command\n+coupling repaired command\n")
    delta.write_bytes(delta.read_bytes() + b"\n" * (519 - delta.stat().st_size))
    profile.update(parentLockSha256=digest(parent_path), parentSourcesSha256=digest(source_path),
                   parentBuildSha256=digest(root / profile["parentBuild"]), parentLibrarySha256=digest(library),
                   oldCommandSha256=digest(command), newCommandSha256=hashlib.sha256(b"coupling repaired command\n").hexdigest(),
                   deltaSha256=digest(delta))
    historical = copy.deepcopy(parent_lock)
    historical["testOnlyRebind"] = {
        "mode": "NO_LOAD_END_FILE_FIXTURE_TEST_REBIND_V1", "buildSourceLock": profile["parentLock"],
        "buildSourceLockSha256": profile["parentLockSha256"], "librarySha256": profile["parentLibrarySha256"],
        "buildReceiptSha256": profile["parentBuildSha256"], "sourcesReceiptSha256": profile["parentSourcesSha256"],
        "supplementReference": "C4-CORE06-NO-LOAD-END-FILE-FIXTURE-TEST-REBIND-20261026-V1"}
    history_path = project / profile["testLock"]
    history_path.parent.mkdir(parents=True, exist_ok=True)
    old.write_new(history_path, historical)
    audio.pad_json(history_path, 37907)
    profile["testLockSha256"] = digest(history_path)
    lock = copy.deepcopy(parent_lock)
    lock["patches"][1] = {"path": "build_assets/mpv_seek_completion/seek-completion-v1.patch", "bytes": 78502,
                          "sha256": "0a6dd66e4e6015e41f7e55151548aaae68d57d20d17de41d503bb0b459dc4f9b"}
    for row in lock["productionInputs"]:
        actual = project / row["path"]
        row.update(bytes=actual.stat().st_size, sha256=digest(actual))
    inputs = []
    for name in ("minimal-coupling-scope-plan-v1.json", "independent-coupling-plan-review-v1.json",
                 "local-c5-scope-freeze-v1.json"):
        source, target = HERE / name, project / helper.NO_LOAD_COUPLING_BASE / name
        copy_new(source, target)
        inputs.append({"path": helper.NO_LOAD_COUPLING_BASE + name, "bytes": target.stat().st_size, "sha256": digest(target)})
    inputs.append({"path": profile["delta"], "bytes": delta.stat().st_size, "sha256": digest(delta)})
    name = "runtime-source-equivalence-v1.json"
    copy_new(HERE / name, project / helper.NO_LOAD_COUPLING_BASE / name)
    inputs.append({"path": helper.NO_LOAD_COUPLING_BASE + name, "bytes": (HERE / name).stat().st_size, "sha256": digest(HERE / name)})
    inputs.extend({"path": str(path.relative_to(project)).replace("\\", "/"), "bytes": path.stat().st_size,
                   "sha256": digest(path)} for path in (parent_path, history_path))
    lock["noLoadCouplingRepair"] = {
        "action": profile["action"], "freezeReference": profile["supplement"], "supplementReference": profile["supplement"],
        "parentFreezeReference": lock["freezeReference"], "parentSourceLockSha256": profile["parentLockSha256"],
        "parentCurrentTestLockSha256": profile["testLockSha256"], "parentBuildReceiptSha256": profile["parentBuildSha256"],
        "parentSourcesReceiptSha256": profile["parentSourcesSha256"], "parentLibrarySha256": profile["parentLibrarySha256"],
        "oldCommandSha256": profile["oldCommandSha256"], "newCommandSha256": profile["newCommandSha256"],
        "newSourcesReceipt": "logs/materialized-sources-no-load-coupling-v1.json",
        "newBuildReceipt": "logs/build-receipt-no-load-coupling-v1.json",
        "oldArtifactsArchive": "logs/no-load-coupling-before-repair-01", "inputs": inputs}
    save(constants["LOCK_PATH"], lock)
    row_by_path = {row["path"]: row for row in lock["productionInputs"]}
    go = {"status": "GO_CORE_S1_HEAVY", "allowedActions": [profile["action"]], "ownedRoot": str(root),
          "freezeReference": lock["freezeReference"], "supplementReference": profile["supplement"],
          "expiresUtc": "2099-01-01T00:00:00+00:00", "sourceLockSha256": digest(constants["LOCK_PATH"]),
          "deltaSha256": profile["deltaSha256"], "parentSourceLockSha256": profile["parentLockSha256"],
          "parentCurrentTestLockSha256": profile["testLockSha256"], "parentBuildReceiptSha256": profile["parentBuildSha256"],
          "parentSourcesReceiptSha256": profile["parentSourcesSha256"], "parentLibrarySha256": profile["parentLibrarySha256"],
          "oldCommandSha256": profile["oldCommandSha256"], "newCommandSha256": profile["newCommandSha256"],
          "helperSha256": row_by_path["build_assets/mpv_seek_completion/materialize_and_build.py"]["sha256"],
          "runnerSha256": row_by_path["build_assets/mpv_seek_completion/run_core_behavior_tests.py"]["sha256"],
          "testSourceSha256": row_by_path[source_relative]["sha256"]}
    save(go_path, go)
    return root, lock, go, go_path, constants, profile, audio_profile


def runner_fixture(old, audio, root):
    lock, go, lock_sha, constants = audio.runner_fixture(old, root)
    archive = root / "logs/no-load-coupling-before-repair-01"
    archive.mkdir()
    library, command = root / "prefix/lib/libmpv.so.2.5.0", root / "src/mpv/player/command.c"
    parent_build = root / "logs/build-receipt-audio-handshake-v1.json"
    parent_sources = root / "logs/materialized-sources-audio-handshake-v1.json"
    old.write_new(archive / "source-lock-v1.json", lock)
    parent_lock_sha = digest(archive / "source-lock-v1.json")
    old.replace_json(parent_sources, lambda value: value.update(sourceLockSha256=parent_lock_sha))
    old.replace_json(parent_build, lambda value: value.update(sourceLockSha256=parent_lock_sha,
                                                            sourcesReceiptSha256=digest(parent_sources)))
    old.write_new(archive / "current-test-source-lock-v1.json", dict(lock, testOnlyRebind={}))
    for source, target in ((library, archive / library.name), (command, archive / "sources/player/command.c"),
                           (parent_build, archive / "build-receipt-v1.json"),
                           (parent_sources, archive / "materialized-sources-v1.json")):
        copy_new(source, target)
    constants.update(NO_LOAD_BUILD_LOCK_SHA256=parent_lock_sha, NO_LOAD_LIBRARY_SHA256=digest(library),
                     NO_LOAD_RECEIPT_SHA256=digest(parent_build), NO_LOAD_SOURCES_SHA256=digest(parent_sources),
                     COUPLING_TEST_LOCK_SHA256=digest(archive / "current-test-source-lock-v1.json"))
    library.write_bytes(b"coupling new library fixture\n")
    command.write_bytes(b"coupling repaired command bytes\n")
    constants["COUPLING_COMMAND_SHA256"] = digest(command)
    lock = copy.deepcopy(lock)
    lock["patches"][0]["sha256"] = "7" * 64
    lock["noLoadCouplingRepair"] = {"supplementReference": "C5-CORE-S1-NO-LOAD-COUPLING-SCOPE-20261026-V1"}
    sources = read(parent_sources)
    sources.update(patches=lock["patches"], sourceLockSha256=lock_sha,
                   parentBuildReceiptSha256=constants["NO_LOAD_RECEIPT_SHA256"],
                   parentSourcesReceiptSha256=constants["NO_LOAD_SOURCES_SHA256"],
                   parentSourceLockSha256=constants["NO_LOAD_BUILD_LOCK_SHA256"],
                   parentCurrentTestLockSha256=constants["COUPLING_TEST_LOCK_SHA256"])
    sources["sources"]["mpv"]["patches"] = lock["patches"]
    sources["sources"]["mpv"]["entries"][0].update(bytes=command.stat().st_size, sha256=digest(command))
    sources_path = root / "logs/materialized-sources-no-load-coupling-v1.json"
    old.write_new(sources_path, sources)
    receipt = {"status": "BUILT_LINKED_BEHAVIOR_NOT_RUN", "freezeReference": lock["freezeReference"],
               "supplementReference": lock["noLoadCouplingRepair"]["supplementReference"],
               "sourceLockSha256": lock_sha, "patchSha256": "7" * 64,
               "library": str(library), "librarySha256": digest(library),
               "sourcesReceipt": str(sources_path), "sourcesReceiptSha256": digest(sources_path),
               "parentBuildReceiptSha256": constants["NO_LOAD_RECEIPT_SHA256"],
               "parentSourcesReceiptSha256": constants["NO_LOAD_SOURCES_SHA256"],
               "parentSourceLockSha256": constants["NO_LOAD_BUILD_LOCK_SHA256"],
               "parentCurrentTestLockSha256": constants["COUPLING_TEST_LOCK_SHA256"],
               "parentCurrentTestLockArchive": str(archive / "current-test-source-lock-v1.json"),
               "parentLibrarySha256": constants["NO_LOAD_LIBRARY_SHA256"], "parentLibraryArchive": str(archive / library.name)}
    receipt_path = root / "logs/build-receipt-no-load-coupling-v1.json"
    old.write_new(receipt_path, receipt)
    go.update(buildReceipt="logs/build-receipt-no-load-coupling-v1.json", buildReceiptSha256=digest(receipt_path),
              librarySha256=digest(library), sourcesReceiptSha256=digest(sources_path),
              parentSourcesReceiptSha256=constants["NO_LOAD_SOURCES_SHA256"])
    return lock, go, lock_sha, constants


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--go", type=Path, required=True)
    args = parser.parse_args()
    assert sys.platform == "linux" and args.go.resolve().parent == HERE
    go = read(args.go)
    assert go["status"] == "GO_NO_LOAD_COUPLING_REPAIR_CONTROLS"
    protected = [Path(__file__), ASSETS / "run_core_behavior_tests.py", ASSETS / "materialize_and_build.py",
                 ASSETS / "source-lock-v1.json", ASSETS / "seek-completion-v1.patch",
                 OLD / "mpv_seek_completion_core_test.production-draft.c",
                 OLD / "negative-zero-repair-controls-v1.py", OLD / "audio-handshake-repair-controls-v1.py"]
    before = {str(path): digest(path) for path in protected}
    for key, path in (("controlsSha256", protected[0]), ("runnerSha256", protected[1]),
                      ("helperSha256", protected[2]), ("sourceLockSha256", protected[3]),
                      ("testSourceSha256", protected[5]), ("legacyControlsSha256", protected[6]),
                      ("audioControlsSha256", protected[7])):
        assert go[key] == digest(path), key
    expires = datetime.fromisoformat(go["expiresUtc"].replace("Z", "+00:00"))
    assert expires.tzinfo and datetime.now(timezone.utc) < expires
    assert not OUTPUT.exists() and all(not p.is_symlink() for p in (OUTPUT, *OUTPUT.parents))
    OUTPUT.mkdir()
    sys.dont_write_bytecode = True
    old = load("coupling_old_fixture", protected[6])
    audio = load("coupling_audio_fixture", protected[7])
    helper = load("coupling_actual_helper", protected[2])
    runner = load("coupling_actual_runner", protected[1])
    deadline = time.monotonic() + 180
    records = []

    def record(name, action, expected=None):
        assert time.monotonic() < deadline
        try:
            action()
        except (RuntimeError, KeyError, ValueError, TypeError, OSError) as error:
            assert expected is not None and expected in str(error), (name, type(error).__name__, str(error), expected)
            row = {"id": name, "status": "PASS_REAL_FILE_GUARD", "rejection": str(error)}
        else:
            assert expected is None, name
            row = {"id": name, "status": "PASS_REAL_FILE_GUARD", "rejection": None}
        records.append(row)
        print(json.dumps(row, ensure_ascii=False), flush=True)

    try:
        runner_cases = {"valid-new-chain": None, "wrong-parent-library": "coupling 固定父归档身份不符",
                        "wrong-history-test-lock": "coupling 固定父归档身份不符",
                        "wrong-archive-command": "coupling 固定父归档身份不符",
                        "wrong-build-lock": "coupling 固定父归档身份不符",
                        "wrong-current-lock": "coupling 新构建或父锁来源不符",
                        "wrong-new-library": "缺真实本轮库来源", "old-audio-borrows-new-library": "缺真实本轮库来源",
                        "extra-source": "coupling 存在额外源码差分或重复路径",
                        "six-dependency-source": "coupling 改变六依赖来源",
                        "go-test-rebind-without-meta": "测试重绑缺当前测试锁"}
        for name, expected in runner_cases.items():
            root = OUTPUT / ("runner-" + name)
            lock, request, lock_sha, constants = runner_fixture(old, audio, root)
            receipt_path = root / request["buildReceipt"]
            sources_path = root / "logs/materialized-sources-no-load-coupling-v1.json"
            if name in ("wrong-parent-library", "wrong-history-test-lock", "wrong-archive-command", "wrong-build-lock"):
                relative = {"wrong-parent-library": "libmpv.so.2.5.0", "wrong-history-test-lock": "current-test-source-lock-v1.json",
                            "wrong-archive-command": "sources/player/command.c", "wrong-build-lock": "source-lock-v1.json"}[name]
                (root / "logs/no-load-coupling-before-repair-01" / relative).write_bytes(b"wrong parent\n")
            elif name == "wrong-current-lock":
                request["sourceLockSha256"] = "0" * 64
            elif name == "wrong-new-library":
                (root / "prefix/lib/libmpv.so.2.5.0").write_bytes(b"wrong current library\n")
            elif name == "old-audio-borrows-new-library":
                request.update(buildReceipt="logs/build-receipt-audio-handshake-v1.json",
                               buildReceiptSha256=constants["NO_LOAD_RECEIPT_SHA256"])
            elif name in ("extra-source", "six-dependency-source"):
                def change(value):
                    if name == "extra-source":
                        value["sources"]["mpv"]["entries"][1]["sha256"] = "0" * 64
                    else:
                        value["sources"]["ffmpeg"]["entries"][0]["sha256"] = "0" * 64
                old.replace_json(sources_path, change)
                old.replace_json(receipt_path, lambda value: value.update(sourcesReceiptSha256=digest(sources_path)))
                request.update(buildReceiptSha256=digest(receipt_path), sourcesReceiptSha256=digest(sources_path))
            elif name == "go-test-rebind-without-meta":
                request["testOnlyRebindMode"] = runner.NO_LOAD_REBIND_MODE
            snapshot = old.file_state(root)
            with patch.multiple(runner, **constants):
                record("runner-" + name, lambda: runner.validated_build_receipt(root, lock, request, lock_sha), expected)
            assert old.file_state(root) == snapshot

        original_profile = helper._fixed_repair_profile
        helper_cases = {"valid-inputs": None, "wrong-delta": "补修技术输入变化",
                        "extra-delta-path": "补修delta包含额外目标", "occupied-output": "补修输出已占用",
                        "linked-output": "补修路径有链接", "extra-config": "补修改变了未授权构建输入",
                        "production-lock-with-test-meta": "新coupling生产修复禁止测试重绑",
                        "six-source-changed": "补修前完整src偏离旧manifest",
                        "compile-error": "首错停止：mpv-compile，exit=7，timeout=False",
                        "compile-timeout": "首错停止：mpv-compile，exit=-9，timeout=True"}
        for name, expected in helper_cases.items():
            root, lock, request, request_path, constants, profile, audio_profile = helper_fixture(old, audio, helper, OUTPUT / ("helper-" + name))
            delta = constants["PROJECT"] / profile["delta"]
            if name == "wrong-delta":
                delta.write_bytes(b"wrong delta\n")
            elif name == "extra-delta-path":
                with delta.open("ab") as stream:
                    stream.write(b"diff --git a/player/core.h b/player/core.h\n--- a/player/core.h\n+++ b/player/core.h\n")
                profile["deltaSha256"] = request["deltaSha256"] = digest(delta)
                next(row for row in lock["noLoadCouplingRepair"]["inputs"] if row["path"] == profile["delta"]).update(
                    bytes=delta.stat().st_size, sha256=digest(delta))
            elif name == "occupied-output":
                (root / "logs/repair-no-load-coupling-v1").mkdir()
            elif name == "linked-output":
                (root / "logs/repair-no-load-coupling-v1").symlink_to(root / "build", target_is_directory=True)
            elif name == "extra-config":
                lock["configureOptions"]["unauthorized"] = True
            elif name == "production-lock-with-test-meta":
                lock["testOnlyRebind"] = {}
            elif name == "six-source-changed":
                (root / "src/ffmpeg/source.txt").write_bytes(b"changed dependency\n")
            save(constants["LOCK_PATH"], lock)
            request["sourceLockSha256"] = digest(constants["LOCK_PATH"])
            save(request_path, request)
            def fixture_profile(action):
                return profile if action == "repair-no-load-coupling" else audio_profile if action == "repair-audio-handshake" else original_profile(action)
            with patch.multiple(helper, **constants), patch.object(helper, "_fixed_repair_profile", fixture_profile):
                if name.startswith("compile-"):
                    original_run = helper.run_step
                    calls = []
                    def controlled_step(argv, cwd, environment, logs, operation, timeout):
                        calls.append(operation)
                        if operation == "mpv-compile":
                            command = ["/usr/bin/python3", "-c", "raise SystemExit(7)" if name == "compile-error" else "import time;time.sleep(2)"]
                            return original_run(command, cwd, environment, logs, operation, timeout if name == "compile-error" else .05)
                        return original_run(argv, cwd, environment, logs, operation, timeout)
                    with patch.object(helper, "run_step", controlled_step):
                        record("helper-" + name, lambda: helper.repair_no_load_coupling(lock, request_path), expected)
                    assert "mpv-compile" in calls and "mpv-install" not in calls
                    assert not (root / "logs/build-receipt-no-load-coupling-v1.json").exists()
                    assert not (root / "logs/repair-no-load-coupling-v1/mpv-install-command.json").exists()
                    assert digest(root / "prefix/lib/libmpv.so.2.5.0") == profile["parentLibrarySha256"]
                else:
                    snapshot = old.file_state(root)
                    record("helper-" + name, lambda: helper.no_load_coupling_inputs(lock, request_path), expected)
                    assert old.file_state(root) == snapshot

        root, lock, request, request_path, constants, profile, audio_profile = helper_fixture(old, audio, helper, OUTPUT / "transitions")
        parent = read(root / profile["parentSources"])
        (root / "src/mpv/player/command.c").write_bytes(b"coupling repaired command\n")
        with patch.multiple(helper, **constants), patch.object(helper, "_fixed_repair_profile", lambda action:
                profile if action == "repair-no-load-coupling" else audio_profile if action == "repair-audio-handshake" else original_profile(action)):
            manifests = {name: helper.export_manifest(root / "src" / name) for name in parent["sources"]}
            record("command-only-source-transition", lambda: helper.no_load_coupling_source_transition(parent, manifests, profile["newCommandSha256"]))
            prefix = helper.export_manifest(root / "prefix")
            (root / "prefix/lib/libmpv.so.2.5.0").write_bytes(b"coupling installed library\n")
            record("libmpv-only-prefix-transition", lambda: helper.no_load_coupling_prefix_transition(prefix, helper.export_manifest(root / "prefix")))
            for dependency in ("ffmpeg", "libplacebo", "libass", "freetype", "fribidi", "harfbuzz"):
                bad = copy.deepcopy(manifests)
                bad[dependency][0]["sha256"] = "0" * 64
                record("source-" + dependency, lambda: helper.no_load_coupling_source_transition(parent, bad, profile["newCommandSha256"]),
                       "补修改变了command窄差异之外的来源")
                target = root / "prefix/lib" / (dependency + ".so")
                original = target.read_bytes()
                target.write_bytes(b"changed installed dependency\n")
                record("prefix-" + dependency, lambda: helper.no_load_coupling_prefix_transition(prefix, helper.export_manifest(root / "prefix")),
                       "补修改变了非libmpv安装工件")
                target.write_bytes(original)

        # 两历史profile只回归受影响入口证明；不拿当前prefix冒5305，也不重跑旧大组。
        for mode in (runner.TEST_REBIND_MODE, runner.NO_LOAD_REBIND_MODE):
            meta = runner._test_rebind_profile(mode)
            project = OUTPUT / ("legacy-proof-" + mode.lower())
            project.mkdir()
            parent = PROJECT / meta["buildSourceLock"]
            copy_new(parent, project / meta["buildSourceLock"])
            historical = read(parent)
            for relative in runner.TEST_RECORD_PATHS:
                copy_new(PROJECT / relative, project / relative)
            for row in historical["productionInputs"]:
                if row["path"] in runner.TEST_RECORD_PATHS:
                    p = project / row["path"]
                    row.update(bytes=p.stat().st_size, sha256=digest(p))
            historical["testOnlyRebind"] = meta
            current_path = project / "build_assets/mpv_seek_completion/source-lock-v1.json"
            old.write_new(current_path, historical)
            request = {"sourceLockSha256": digest(current_path), "testOnlyRebindMode": mode,
                       "buildSourceLock": meta["buildSourceLock"], "buildSourceLockSha256": meta["buildSourceLockSha256"],
                       "buildReceipt": "logs/build-receipt-negative-zero-v1.json" if mode == runner.TEST_REBIND_MODE
                                       else "logs/build-receipt-audio-handshake-v1.json",
                       "buildReceiptSha256": meta["buildReceiptSha256"], "sourcesReceiptSha256": meta["sourcesReceiptSha256"],
                       "librarySha256": meta["librarySha256"], "testSourceSha256": digest(OLD / "mpv_seek_completion_core_test.production-draft.c"),
                       "runnerSha256": digest(ASSETS / "run_core_behavior_tests.py")}
            with patch.object(runner, "PROJECT", project), patch.object(runner, "ASSETS", project / "build_assets/mpv_seek_completion"):
                record("legacy-profile-" + mode, lambda: runner.validated_test_rebind(historical, request, digest(current_path)))
        # 构建前真实d58仍在固定prefix；正常非重绑audio入口也保留完整只读阳性。
        actual_root = Path("/home/huang/build/redroid_player-delivery-20261018-01/seek-completion-core-s1-20261023-06/host")
        actual_build_lock = read(PROJECT / runner.NO_LOAD_BUILD_LOCK)
        actual_request = {"buildReceipt": "logs/build-receipt-audio-handshake-v1.json",
                          "buildReceiptSha256": runner.NO_LOAD_RECEIPT_SHA256,
                          "sourceLockSha256": runner.NO_LOAD_BUILD_LOCK_SHA256,
                          "sourcesReceiptSha256": runner.NO_LOAD_SOURCES_SHA256,
                          "librarySha256": runner.NO_LOAD_LIBRARY_SHA256,
                          "parentSourcesReceiptSha256": runner.TEST_SOURCES_SHA256}
        record("real-normal-audio-current-d58-regression", lambda: runner.validated_build_receipt(
            actual_root, actual_build_lock, actual_request, runner.NO_LOAD_BUILD_LOCK_SHA256))
        assert before == {str(path): digest(path) for path in protected}
        old.write_new(OUTPUT / "result.json", {"status": "PASS_TARGETED_COUPLING_FILE_CONTROLS_ONLY", "count": len(records),
                      "cases": records, "sourcesUnchanged": True, "actualRepair": "NOT_RUN", "mpvSpawned": False,
                      "runtimeEventsSimulated": False, "preCoupledPublicRuntime": "NOT_RUN_NO_PUBLIC_INJECTION",
                      "fullMatrix": "NOT_READY"})
    except BaseException as error:
        old.write_new(OUTPUT / "first-error.json", {"status": "STOPPED_FIRST_ERROR", "error": str(error),
                      "traceback": traceback.format_exc(), "completedCases": records})
        raise


if __name__ == "__main__":
    main()
