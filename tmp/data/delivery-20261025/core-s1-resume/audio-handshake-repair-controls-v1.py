#!/usr/bin/env python3
"""固定音频补修文件控制；须有本次独立 Root GO，不执行真实构建。"""

import argparse
import copy
from datetime import datetime, timezone
import hashlib
import json
from pathlib import Path
import shutil
import sys
from unittest.mock import patch

HERE = Path(__file__).resolve().parent
PROJECT = HERE.parents[3]
ASSETS = PROJECT / "build_assets/mpv_seek_completion"
OUTPUT = HERE / "audio-handshake-repair-controls-output-01"
OLD_CONTROLS = HERE / "negative-zero-repair-controls-v1.py"


def digest(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def load(name, path):
    import importlib.util
    spec = importlib.util.spec_from_file_location(name, path)
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


def save(path, value):
    path.write_text(json.dumps(value, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


def pad_json(path, size):
    data = path.read_bytes()
    assert len(data) <= size
    path.write_bytes(data + b" " * (size - len(data)))


def runner_fixture(old, root):
    lock, go, lock_sha, constants = old.fixture(root)
    parent_sources = root / "logs/materialized-sources-negative-zero-v1.json"
    parent_build = root / "logs/build-receipt-negative-zero-v1.json"
    archive = root / "logs/audio-handshake-before-repair-01"
    archive.mkdir()
    library = root / "prefix/lib/libmpv.so.2.5.0"
    command = root / "src/mpv/player/command.c"
    shutil.copyfile(library, archive / library.name)
    (archive / "sources/player").mkdir(parents=True)
    shutil.copyfile(command, archive / "sources/player/command.c")
    old.write_new(archive / "source-lock-v1.json", lock)
    old.write_new(archive / "current-test-source-lock-v1.json", dict(lock, testOnlyRebind={}))
    shutil.copyfile(parent_build, archive / "build-receipt-v1.json")
    shutil.copyfile(parent_sources, archive / "materialized-sources-v1.json")
    constants.update(TEST_BUILD_LOCK_SHA256=lock_sha,
                     TEST_RECEIPT_SHA256=digest(parent_build),
                     TEST_SOURCES_SHA256=digest(parent_sources),
                     TEST_LIBRARY_SHA256=digest(library),
                     AUDIO_TEST_LOCK_SHA256=digest(archive / "current-test-source-lock-v1.json"),
                     AUDIO_OLD_COMMAND_SHA256=digest(command))
    # 旧夹具以固定占位锁摘要表示958d；此处改成真实归档摘要并同步原父receipt。
    constants["TEST_BUILD_LOCK_SHA256"] = digest(archive / "source-lock-v1.json")
    old.replace_json(parent_build, lambda value: value.update(sourceLockSha256=constants["TEST_BUILD_LOCK_SHA256"]))
    shutil.copyfile(parent_build, archive / "build-receipt-v1.json")
    constants["TEST_RECEIPT_SHA256"] = digest(parent_build)
    command.write_bytes(b"audio repaired command bytes\n")
    library.write_bytes(b"audio repaired library fixture\n")
    constants["AUDIO_NEW_COMMAND_SHA256"] = digest(command)
    lock = copy.deepcopy(lock)
    lock["patches"][0]["sha256"] = "6" * 64
    sources = json.loads(parent_sources.read_text())
    sources.update(sourceLockSha256=lock_sha, patches=lock["patches"],
                   parentBuildReceiptSha256=constants["TEST_RECEIPT_SHA256"],
                   parentSourcesReceiptSha256=constants["TEST_SOURCES_SHA256"],
                   parentSourceLockSha256=constants["TEST_BUILD_LOCK_SHA256"],
                   parentCurrentTestLockSha256=constants["AUDIO_TEST_LOCK_SHA256"])
    sources["sources"]["mpv"]["patches"] = lock["patches"]
    sources["sources"]["mpv"]["entries"][0].update(bytes=command.stat().st_size, sha256=digest(command))
    source_path = root / "logs/materialized-sources-audio-handshake-v1.json"
    old.write_new(source_path, sources)
    receipt = {"status": "BUILT_LINKED_BEHAVIOR_NOT_RUN", "freezeReference": old.FREEZE,
               "sourceLockSha256": lock_sha, "patchSha256": "6" * 64,
               "library": str(library), "librarySha256": digest(library),
               "sourcesReceipt": str(source_path), "sourcesReceiptSha256": digest(source_path),
               "parentBuildReceiptSha256": constants["TEST_RECEIPT_SHA256"],
               "parentSourcesReceiptSha256": constants["TEST_SOURCES_SHA256"],
               "parentSourceLockSha256": constants["TEST_BUILD_LOCK_SHA256"],
               "parentCurrentTestLockSha256": constants["AUDIO_TEST_LOCK_SHA256"],
               "parentCurrentTestLockArchive": str(archive / "current-test-source-lock-v1.json"),
               "parentLibrarySha256": constants["TEST_LIBRARY_SHA256"],
               "parentLibraryArchive": str(archive / library.name)}
    receipt_path = root / "logs/build-receipt-audio-handshake-v1.json"
    old.write_new(receipt_path, receipt)
    go.update(buildReceipt="logs/build-receipt-audio-handshake-v1.json",
              buildReceiptSha256=digest(receipt_path), librarySha256=digest(library),
              sourcesReceiptSha256=digest(source_path),
              parentSourcesReceiptSha256=constants["TEST_SOURCES_SHA256"])
    return lock, go, lock_sha, constants


def runner_controls(old, runner):
    records = []
    cases = ("legal-audio-full-parent-chain", "old-receipt-borrows-new-library", "wrong-parent-5305",
             "wrong-parent-958d", "wrong-history-14de", "wrong-parent-receipt", "wrong-earlier-parent",
             "wrong-new-lock", "wrong-source-receipt", "extra-command-delta", "six-source-change",
             "linked-parent-library", "test-rebind-for-new-library", "arbitrary-receipt")
    for name in cases:
        root = OUTPUT / ("runner-" + name)
        lock, go, lock_sha, constants = runner_fixture(old, root)
        receipt_path = root / go["buildReceipt"]
        sources_path = root / "logs/materialized-sources-audio-handshake-v1.json"
        if name == "old-receipt-borrows-new-library":
            go.update(buildReceipt="logs/build-receipt-negative-zero-v1.json",
                      buildReceiptSha256=constants["TEST_RECEIPT_SHA256"])
        elif name in ("wrong-parent-5305", "wrong-parent-958d", "wrong-history-14de"):
            filename = {"wrong-parent-5305": "libmpv.so.2.5.0", "wrong-parent-958d": "source-lock-v1.json",
                        "wrong-history-14de": "current-test-source-lock-v1.json"}[name]
            (root / "logs/audio-handshake-before-repair-01" / filename).write_bytes(b"tampered\n")
        elif name == "wrong-parent-receipt":
            old.replace_json(receipt_path, lambda value: value.update(parentBuildReceiptSha256="0" * 64))
        elif name == "wrong-earlier-parent":
            (root / "logs/negative-zero-before-repair-01/libmpv.so.2.5.0").write_bytes(b"wrong earlier library\n")
        elif name == "wrong-new-lock":
            go["sourceLockSha256"] = "0" * 64
        elif name == "wrong-source-receipt":
            go["sourcesReceiptSha256"] = "0" * 64
        elif name in ("extra-command-delta", "six-source-change"):
            def mutate(value):
                if name == "extra-command-delta":
                    value["sources"]["mpv"]["entries"][1]["sha256"] = "0" * 64
                else:
                    value["sources"]["ffmpeg"]["entries"][0]["sha256"] = "0" * 64
            old.replace_json(sources_path, mutate)
            old.replace_json(receipt_path, lambda value: value.update(sourcesReceiptSha256=digest(sources_path)))
            go["sourcesReceiptSha256"] = digest(sources_path)
        elif name == "linked-parent-library":
            path = root / "logs/audio-handshake-before-repair-01/libmpv.so.2.5.0"
            path.rename(path.with_suffix(".saved"))
            path.symlink_to(path.with_suffix(".saved").name)
        elif name == "test-rebind-for-new-library":
            go["testOnlyRebindMode"] = runner.TEST_REBIND_MODE
        elif name == "arbitrary-receipt":
            go["buildReceipt"] = "logs/latest.json"
        if name != "old-receipt-borrows-new-library":
            go["buildReceiptSha256"] = digest(receipt_path)
        before, rejected = old.file_state(root), None
        with patch.multiple(runner, **constants):
            try:
                receipt, library = runner.validated_build_receipt(root, lock, go, lock_sha)
            except RuntimeError as error:
                rejected = str(error)
        assert (rejected is None) == (name == "legal-audio-full-parent-chain"), (name, rejected)
        expected_rejections = {
            "old-receipt-borrows-new-library": "缺真实本轮库来源",
            "wrong-parent-5305": "audio 固定父归档身份不符：" + str(root / "logs/audio-handshake-before-repair-01/libmpv.so.2.5.0"),
            "wrong-parent-958d": "audio 固定父归档身份不符：" + str(root / "logs/audio-handshake-before-repair-01/source-lock-v1.json"),
            "wrong-history-14de": "audio 固定父归档身份不符：" + str(root / "logs/audio-handshake-before-repair-01/current-test-source-lock-v1.json"),
            "wrong-parent-receipt": "audio 新构建或双父锁来源不符",
            "wrong-earlier-parent": "负零补修父 receipt、原库归档或原锁身份不符",
            "wrong-new-lock": "audio 新构建或双父锁来源不符",
            "wrong-source-receipt": "audio 新构建或双父锁来源不符",
            "extra-command-delta": "audio 存在额外源码差分或重复路径",
            "six-source-change": "audio 改变六依赖来源",
            "linked-parent-library": "不接受链接路径：" + str(root / "logs/audio-handshake-before-repair-01/libmpv.so.2.5.0"),
            "test-rebind-for-new-library": "测试重绑缺当前测试锁",
            "arbitrary-receipt": "只准原始或两个固定补修 receipt",
        }
        if name in expected_rejections:
            assert rejected == expected_rejections[name], (name, rejected, expected_rejections[name])
        assert old.file_state(root) == before, name
        records.append({"case": name, "status": "PASS_REAL_RUNNER_FILE_GUARD", "rejection": rejected})
    return records


def materializer_fixture(old, helper, workspace):
    root, common, old_go, go_path, constants = old.materializer_fixture(helper, workspace)
    project = constants["PROJECT"]
    profile = helper._fixed_repair_profile("repair-audio-handshake")
    old_archive = root / "logs/negative-zero-before-repair-01"
    (old_archive / "sources/player").mkdir(parents=True)
    for source, target in ((root / "prefix/lib/libmpv.so.2.5.0", old_archive / "libmpv.so.2.5.0"),
                           (root / "src/mpv/player/command.c", old_archive / "sources/player/command.c"),
                           (project / helper.NEGATIVE_ZERO_PARENT_LOCK, old_archive / "source-lock-v1.json"),
                           (root / "logs/build-receipt-v1.json", old_archive / "build-receipt-v1.json"),
                           (root / "logs/materialized-sources-v1.json", old_archive / "materialized-sources-v1.json")):
        with source.open("rb") as incoming, target.open("xb") as outgoing:
            shutil.copyfileobj(incoming, outgoing)
        assert source.read_bytes() == target.read_bytes()
    command = root / "src/mpv/player/command.c"
    command.write_bytes(b"negative zero repaired command\n")
    library = root / "prefix/lib/libmpv.so.2.5.0"
    library.write_bytes(b"negative zero repaired library fixture\n")
    parent_lock = copy.deepcopy(common)
    parent_lock.pop("negativeZeroRepair")
    parent_lock["patches"] = [{"path": "dummy.patch", "bytes": 1, "sha256": "8" * 64},
                              {"path": "build_assets/mpv_seek_completion/seek-completion-v1.patch",
                               "bytes": 1, "sha256": "9" * 64}]
    parent_lock["productionInputs"] = [{"path": "build_assets/mpv_seek_completion/" + name,
                                        "bytes": 1, "sha256": "a" * 64}
                                       for name in ("materialize_and_build.py", "run_core_behavior_tests.py")]
    parent_lock_path = project / profile["parentLock"]
    parent_lock_path.parent.mkdir(parents=True)
    old.write_new(parent_lock_path, parent_lock)
    pad_json(parent_lock_path, 34507)
    original_sources_path = root / "logs/materialized-sources-v1.json"
    original = json.loads(original_sources_path.read_text())
    sources = copy.deepcopy(original)
    sources.update(patches=parent_lock["patches"], sourceLockSha256=digest(parent_lock_path),
                   parentBuildReceiptSha256=constants["NEGATIVE_ZERO_PARENT_BUILD_SHA256"],
                   parentSourcesReceiptSha256=constants["NEGATIVE_ZERO_PARENT_SOURCES_SHA256"],
                   changedPaths=["mpv/player/command.c"])
    sources["sources"]["mpv"].update(patches=parent_lock["patches"], entries=helper.export_manifest(root / "src/mpv"))
    source_path = root / profile["parentSources"]
    old.write_new(source_path, sources)
    build = {"status": "BUILT_LINKED_BEHAVIOR_NOT_RUN", "freezeReference": old.FREEZE,
             "library": str(library), "librarySha256": digest(library),
             "sourceLockSha256": digest(parent_lock_path), "sourcesReceipt": str(source_path),
             "sourcesReceiptSha256": digest(source_path), "patchSha256": parent_lock["patches"][1]["sha256"],
             "parentBuildReceiptSha256": constants["NEGATIVE_ZERO_PARENT_BUILD_SHA256"],
             "parentSourcesReceiptSha256": constants["NEGATIVE_ZERO_PARENT_SOURCES_SHA256"],
             "parentSourceLockSha256": constants["NEGATIVE_ZERO_PARENT_LOCK_SHA256"],
             "parentLibrarySha256": constants["NEGATIVE_ZERO_PARENT_LIBRARY_SHA256"],
             "parentLibraryArchive": str(old_archive / "libmpv.so.2.5.0")}
    old.write_new(root / profile["parentBuild"], build)
    history = copy.deepcopy(parent_lock)
    history["testOnlyRebind"] = {}
    history_path = project / profile["testLock"]
    history_path.parent.mkdir(parents=True)
    old.write_new(history_path, history)
    pad_json(history_path, 35161)
    delta = project / profile["delta"]
    old.bytes_file(delta, b"diff --git a/player/command.c b/player/command.c\n"
                   b"--- a/player/command.c\n+++ b/player/command.c\n@@ -1 +1 @@\n"
                   b"-negative zero repaired command\n+audio repaired command\n")
    delta.write_bytes(delta.read_bytes() + b"\n" * (1249 - delta.stat().st_size))
    lock = copy.deepcopy(parent_lock)
    lock["patches"][1] = {"path": "build_assets/mpv_seek_completion/seek-completion-v1.patch", "bytes": 78078,
                          "sha256": "876e78c9080909620f199275b04be02c29407d855503495f5af5c53dbbb83dca"}
    for row, real in zip(lock["productionInputs"], (ASSETS / "materialize_and_build.py", ASSETS / "run_core_behavior_tests.py")):
        target = project / row["path"]
        target.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(real, target)
        row.update(bytes=target.stat().st_size, sha256=digest(target))
    lock["audioHandshakeRepair"] = {"supplementReference": profile["supplement"],
                                    "inputs": [{"path": profile["delta"], "bytes": delta.stat().st_size,
                                                "sha256": digest(delta)}]}
    save(constants["LOCK_PATH"], lock)
    profile.update(parentLockSha256=digest(parent_lock_path), parentBuildSha256=digest(root / profile["parentBuild"]),
                   parentSourcesSha256=digest(source_path), parentLibrarySha256=digest(library),
                   oldCommandSha256=digest(command), newCommandSha256=hashlib.sha256(b"audio repaired command\n").hexdigest(),
                   deltaSha256=digest(delta), testLockSha256=digest(history_path))
    meta = lock["audioHandshakeRepair"]
    meta.update(action=profile["action"], parentSourceLockSha256=profile["parentLockSha256"],
                parentCurrentTestLockSha256=profile["testLockSha256"], parentBuildReceiptSha256=profile["parentBuildSha256"],
                parentSourcesReceiptSha256=profile["parentSourcesSha256"], parentLibrarySha256=profile["parentLibrarySha256"],
                oldCommandSha256=profile["oldCommandSha256"], newCommandSha256=profile["newCommandSha256"],
                newSourcesReceipt="logs/materialized-sources-audio-handshake-v1.json",
                newBuildReceipt="logs/build-receipt-audio-handshake-v1.json",
                oldArtifactsArchive="logs/audio-handshake-before-repair-01")
    inputs = []
    for name in ("root-audio-handshake-repair-c4-freeze-v1.json", "audio-handshake-fix-plan-review-v1.json",
                 "audio-handshake-code-review-v1.json"):
        source, destination = HERE / name, project / helper.NEGATIVE_ZERO_BASE / name
        destination.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(source, destination)
        inputs.append({"path": helper.NEGATIVE_ZERO_BASE + name, "bytes": destination.stat().st_size,
                       "sha256": digest(destination)})
    inputs.extend({"path": str(path.relative_to(project)).replace("\\", "/"), "bytes": path.stat().st_size,
                   "sha256": digest(path)} for path in (delta, parent_lock_path, history_path))
    meta["inputs"] = inputs
    save(constants["LOCK_PATH"], lock)
    constants["NEGATIVE_ZERO_NEW_COMMAND_SHA256"] = digest(command)
    go = dict(old_go, allowedActions=["repair-audio-handshake"], supplementReference=profile["supplement"],
              sourceLockSha256=digest(constants["LOCK_PATH"]), deltaSha256=profile["deltaSha256"],
              parentSourceLockSha256=profile["parentLockSha256"], parentBuildReceiptSha256=profile["parentBuildSha256"],
              parentSourcesReceiptSha256=profile["parentSourcesSha256"], parentLibrarySha256=profile["parentLibrarySha256"],
              parentCurrentTestLockSha256=profile["testLockSha256"], oldCommandSha256=profile["oldCommandSha256"],
              newCommandSha256=profile["newCommandSha256"], helperSha256=lock["productionInputs"][0]["sha256"],
              runnerSha256=lock["productionInputs"][1]["sha256"])
    save(go_path, go)
    return root, lock, go, go_path, constants, profile


def materializer_controls(old, helper):
    records = []
    cases = ("legal-audio-preflight", "wrong-delta", "extra-delta-path", "occupied-output", "linked-output",
             "changed-six-source", "compile-error", "compile-timeout")
    original_profile = helper._fixed_repair_profile
    for name in cases:
        root, lock, go, go_path, constants, profile = materializer_fixture(old, helper, OUTPUT / ("helper-" + name))
        delta = constants["PROJECT"] / profile["delta"]
        if name == "wrong-delta":
            delta.write_bytes(b"wrong delta\n")
        elif name == "extra-delta-path":
            with delta.open("ab") as stream:
                stream.write(b"diff --git a/player/core.h b/player/core.h\n--- a/player/core.h\n+++ b/player/core.h\n")
            profile["deltaSha256"] = go["deltaSha256"] = digest(delta)
            inputs = lock["audioHandshakeRepair"]["inputs"]
            delta_rows = [row for row in inputs if row["path"] == profile["delta"]]
            assert len(delta_rows) == 1
            other_inputs = copy.deepcopy([row for row in inputs if row["path"] != profile["delta"]])
            delta_rows[0].update(bytes=delta.stat().st_size, sha256=digest(delta))
            assert other_inputs == [row for row in inputs if row["path"] != profile["delta"]]
            save(constants["LOCK_PATH"], lock)
            go["sourceLockSha256"] = digest(constants["LOCK_PATH"])
        elif name == "occupied-output":
            (root / "logs/repair-audio-handshake-v1").mkdir()
        elif name == "linked-output":
            (root / "logs/repair-audio-handshake-v1").symlink_to(root / "build", target_is_directory=True)
        elif name == "changed-six-source":
            (root / "src/ffmpeg/source.txt").write_bytes(b"unexpected dependency change\n")
        save(go_path, go)
        rejected, calls, before = None, [], old.file_state(root)
        # 仅把固定profile身份映射到隔离文件；所有guard、归档、patch与run_step均用真实函数。
        def fixture_profile(action):
            return profile if action == "repair-audio-handshake" else original_profile(action)
        with patch.multiple(helper, **constants), patch.object(helper, "_fixed_repair_profile", fixture_profile):
            if name in ("compile-error", "compile-timeout"):
                original_run = helper.run_step
                def controlled_step(argv, cwd, environment, logs, operation, timeout):
                    calls.append(operation)
                    if operation == "mpv-compile":
                        command = ["/usr/bin/python3", "-c", "raise SystemExit(7)" if name == "compile-error"
                                   else "import time; time.sleep(2)"]
                        return original_run(command, cwd, environment, logs, operation,
                                            timeout if name == "compile-error" else .05)
                    return original_run(argv, cwd, environment, logs, operation, timeout)
                with patch.object(helper, "run_step", controlled_step):
                    try:
                        helper.repair_audio_handshake(lock, go_path)
                    except RuntimeError as error:
                        rejected = str(error)
                assert rejected and "mpv-compile" in calls and "mpv-install" not in calls, (name, rejected, calls)
                expected = "首错停止：mpv-compile，exit=" + ("7，timeout=False，日志=" if name == "compile-error" else "-9，timeout=True，日志=")
                assert rejected == expected + str(root / "logs/repair-audio-handshake-v1"), (name, rejected)
                result = json.loads((root / "logs/repair-audio-handshake-v1/mpv-compile-result.json").read_text())
                assert result["timedOut"] if name == "compile-timeout" else result["exitCode"] == 7 and not result["timedOut"]
                assert not (root / "logs/build-receipt-audio-handshake-v1.json").exists()
                assert not (root / "logs/repair-audio-handshake-v1/mpv-install-command.json").exists()
                assert digest(root / "prefix/lib/libmpv.so.2.5.0") == profile["parentLibrarySha256"]
            else:
                try:
                    facts = helper.audio_handshake_inputs(lock, go_path)
                except RuntimeError as error:
                    rejected = str(error)
                assert (rejected is None) == (name == "legal-audio-preflight"), (name, rejected)
                expected_rejections = {
                    "wrong-delta": "补修技术输入变化",
                    "extra-delta-path": "补修delta包含额外目标",
                    "occupied-output": "补修输出已占用，禁止续写",
                    "linked-output": "补修路径有链接或不是绝对路径：" + str(root / "logs/repair-audio-handshake-v1"),
                    "changed-six-source": "补修前完整src偏离旧manifest：ffmpeg",
                }
                if name in expected_rejections:
                    assert rejected == expected_rejections[name], (name, rejected, expected_rejections[name])
                assert old.file_state(root) == before, name
        records.append({"case": name, "status": "PASS_REAL_AUDIO_FILE_CONTROL", "rejection": rejected, "calls": calls})
    root, lock, go, go_path, constants, profile = materializer_fixture(old, helper, OUTPUT / "audio-transitions")
    parent = json.loads((root / profile["parentSources"]).read_text())
    (root / "src/mpv/player/command.c").write_bytes(b"audio repaired command\n")
    with patch.multiple(helper, **constants), patch.object(helper, "_fixed_repair_profile", lambda action: profile):
        rows = {key: helper.export_manifest(root / "src" / key) for key in parent["sources"]}
        helper.audio_handshake_source_transition(parent, rows, profile["newCommandSha256"])
        records.append({"case": "audio-command-only-transition", "status": "PASS_REAL_MANIFEST_GUARD"})
        prefix_before = helper.export_manifest(root / "prefix")
        (root / "prefix/lib/libmpv.so.2.5.0").write_bytes(b"audio installed library fixture\n")
        helper.audio_handshake_prefix_transition(prefix_before, helper.export_manifest(root / "prefix"))
        records.append({"case": "audio-libmpv-only-prefix", "status": "PASS_REAL_MANIFEST_GUARD"})
        for dependency in ("ffmpeg", "libplacebo", "libass", "freetype", "fribidi", "harfbuzz"):
            bad = copy.deepcopy(rows)
            bad[dependency][0]["sha256"] = "0" * 64
            try:
                helper.audio_handshake_source_transition(parent, bad, profile["newCommandSha256"])
            except RuntimeError as error:
                assert str(error) == "补修改变了command窄差异之外的来源", (dependency, str(error))
            else:
                raise AssertionError("未拒绝依赖源变化：" + dependency)
            target = root / "prefix/lib" / (dependency + ".so")
            original = target.read_bytes()
            target.write_bytes(b"changed installed dependency\n")
            try:
                helper.audio_handshake_prefix_transition(prefix_before, helper.export_manifest(root / "prefix"))
            except RuntimeError as error:
                assert str(error) == "补修改变了非libmpv安装工件", (dependency, str(error))
            else:
                raise AssertionError("未拒绝依赖安装变化：" + dependency)
            target.write_bytes(original)
            records.append({"case": "audio-six-source-and-prefix-" + dependency, "status": "PASS_REAL_MANIFEST_GUARD"})
    return records


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--go", required=True, type=Path)
    args = parser.parse_args()
    assert sys.platform == "linux"
    assert args.go.resolve().parent == HERE and all(not item.is_symlink() for item in (args.go, *args.go.parents))
    go = json.loads(args.go.read_text(encoding="utf-8-sig"))
    assert go["status"] == "GO_CORE_S1_AUDIO_HANDSHAKE_REPAIR_CONTROLS"
    for key, path in (("controlsSha256", Path(__file__)), ("runnerSha256", ASSETS / "run_core_behavior_tests.py"),
                      ("materializerSha256", ASSETS / "materialize_and_build.py"),
                      ("sourceLockSha256", ASSETS / "source-lock-v1.json"), ("legacyControlsSha256", OLD_CONTROLS)):
        assert go[key] == digest(path), key
    expiry = datetime.fromisoformat(go["expiresUtc"].replace("Z", "+00:00"))
    assert expiry.tzinfo and datetime.now(timezone.utc) < expiry
    assert not OUTPUT.exists() and all(not item.is_symlink() for item in (OUTPUT, *OUTPUT.parents))
    OUTPUT.mkdir()
    sys.dont_write_bytecode = True
    old = load("negative_zero_controls_reference", OLD_CONTROLS)
    old.OUTPUT = OUTPUT / "negative-zero-regression"
    old.OUTPUT.mkdir()
    runner = load("audio_actual_runner", ASSETS / "run_core_behavior_tests.py")
    helper = load("audio_actual_materializer", ASSETS / "materialize_and_build.py")
    records = runner_controls(old, runner) + materializer_controls(old, helper)
    # 恰好旧22项：旧9个runner文件控制与13个共享机械guard控制；不跑53步或41项旧证明。
    regressions = old.runner_controls(runner) + old.materializer_controls(helper)
    assert len(regressions) == 22
    old.write_new(OUTPUT / "result.json", {"status": "PASS_TARGETED_FILE_CONTROLS_ONLY", "cases": records,
                  "legacyRegression": regressions, "actualRepair": "NOT_RUN", "actualLibrary": "NOT_BUILT_OR_LOADED",
                  "business": "NOT_RUN", "fullMatrix": "NOT_READY"})


if __name__ == "__main__":
    main()
