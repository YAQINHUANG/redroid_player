#!/usr/bin/env python3
"""固定负零补修分支定向控制；只在新 Root GO 下运行真实验证函数。"""

import argparse
from datetime import datetime, timedelta, timezone
import hashlib
import importlib.util
import json
from pathlib import Path
import sys
from unittest.mock import patch

HERE = Path(__file__).resolve().parent
PROJECT = HERE.parents[3]
RUNNER = PROJECT / "build_assets/mpv_seek_completion/run_core_behavior_tests.py"
MATERIALIZER = PROJECT / "build_assets/mpv_seek_completion/materialize_and_build.py"
LOCK = PROJECT / "build_assets/mpv_seek_completion/source-lock-v1.json"
OUTPUT = HERE / "negative-zero-repair-controls-output-01"
FREEZE = "C5-SEEK-COMPLETION-CORE-S1-20261023-32db9a04-V1"


def digest(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def write_new(path, value):
    with path.open("x", encoding="utf-8", newline="\n") as stream:
        json.dump(value, stream, ensure_ascii=False, indent=2)
        stream.write("\n")


def module(name, path):
    spec = importlib.util.spec_from_file_location(name, path)
    value = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(value)
    return value


def bytes_file(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    with path.open("xb") as stream:
        stream.write(value)


def fixture(root):
    """仅生成隔离文件；实际验证函数与文件读写函数不替换。"""
    root.mkdir()
    library = root / "prefix/lib/libmpv.so.2.5.0"
    archive = root / "logs/negative-zero-before-repair-01"
    old_library = archive / library.name
    command = root / "src/mpv/player/command.c"
    bytes_file(library, b"new-library-fixture-not-an-executable\n")
    bytes_file(old_library, b"old-library-fixture-not-an-executable\n")
    bytes_file(command, b"new command bytes\n")
    old_command = hashlib.sha256(b"old command bytes\n").hexdigest()
    old_patches = [{"path": "build_assets/mpv_seek_completion/seek-completion-v1.patch", "sha256": "1" * 64}]
    new_patches = [{"path": "build_assets/mpv_seek_completion/seek-completion-v1.patch", "sha256": "2" * 64}]
    old_rows = [{"path": "player/command.c", "type": "file", "mode": 420,
                 "bytes": len(b"old command bytes\n"), "sha256": old_command},
                {"path": "player/core.h", "type": "file", "mode": 420, "bytes": 1, "sha256": "3" * 64}]
    sources = {name: {"entries": [{"path": "unchanged", "type": "file", "mode": 420,
                                  "bytes": 1, "sha256": "4" * 64}]}
               for name in ("ffmpeg", "libplacebo", "libass", "freetype", "fribidi", "harfbuzz")}
    sources["mpv"] = {"commit": "e5486b96d7d06dd148337899bfdc46bf25101663",
                      "patches": old_patches, "entries": old_rows}
    old_sources = {"status": "MATERIALIZED_PATCHED_NOT_BUILT", "freezeReference": FREEZE,
                   "patches": old_patches, "sources": sources}
    old_sources_path = root / "logs/materialized-sources-v1.json"
    write_new(old_sources_path, old_sources)
    old_lock = {"patches": old_patches}
    old_lock_path = archive / "source-lock-v1.json"
    write_new(old_lock_path, old_lock)
    old_build_path = root / "logs/build-receipt-v1.json"
    old_build = {"status": "BUILT_LINKED_BEHAVIOR_NOT_RUN", "freezeReference": FREEZE,
                 "library": str(library), "librarySha256": digest(old_library),
                 "sourcesReceipt": str(old_sources_path)}
    write_new(old_build_path, old_build)
    new_sources = json.loads(json.dumps(old_sources))
    new_sources["parentSourcesReceiptSha256"] = digest(old_sources_path)
    new_sources["changedPaths"] = ["mpv/player/command.c"]
    new_sources["patches"] = new_patches
    new_sources["sources"]["mpv"]["patches"] = new_patches
    row = new_sources["sources"]["mpv"]["entries"][0]
    row["bytes"] = command.stat().st_size
    row["sha256"] = digest(command)
    new_sources_path = root / "logs/materialized-sources-negative-zero-v1.json"
    write_new(new_sources_path, new_sources)
    lock = {"freezeReference": FREEZE, "patches": new_patches,
            "mpv": {"commit": sources["mpv"]["commit"]}}
    lock_sha = "5" * 64
    new_build = {"status": "BUILT_LINKED_BEHAVIOR_NOT_RUN", "freezeReference": FREEZE,
                 "library": str(library), "librarySha256": digest(library),
                 "sourceLockSha256": lock_sha, "patchSha256": "2" * 64,
                 "sourcesReceipt": str(new_sources_path), "sourcesReceiptSha256": digest(new_sources_path),
                 "parentBuildReceiptSha256": digest(old_build_path),
                 "parentLibrarySha256": digest(old_library), "parentLibraryArchive": str(old_library),
                 "parentSourceLockSha256": digest(old_lock_path)}
    build_path = root / "logs/build-receipt-negative-zero-v1.json"
    write_new(build_path, new_build)
    go = {"buildReceipt": "logs/build-receipt-negative-zero-v1.json",
          "buildReceiptSha256": digest(build_path), "librarySha256": digest(library),
          "sourceLockSha256": lock_sha, "parentSourcesReceiptSha256": digest(old_sources_path)}
    constants = {"OLD_BUILD_RECEIPT_SHA256": digest(old_build_path),
                 "OLD_SOURCES_RECEIPT_SHA256": digest(old_sources_path),
                 "OLD_SOURCE_LOCK_SHA256": digest(old_lock_path),
                 "OLD_LIBRARY_SHA256": digest(old_library), "OLD_COMMAND_SHA256": old_command}
    return lock, go, lock_sha, constants


def replace_json(path, change):
    # 只改本脚本 CreateNew 的隔离夹具，不接触 owned06 或历史记录。
    value = json.loads(path.read_text(encoding="utf-8"))
    change(value)
    path.write_text(json.dumps(value, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


def file_state(root):
    rows = []
    for path in sorted(root.rglob("*")):
        if path.is_symlink():
            rows.append((str(path.relative_to(root)), "link", str(path.readlink())))
        elif path.is_file():
            rows.append((str(path.relative_to(root)), "file", digest(path)))
    return rows


def runner_controls(runner):
    production_constants = {
        "OLD_BUILD_RECEIPT_SHA256": "0fe5a4190b7fc075208d4cff735d55b6f126a52fee69ae8c1f11d4cd578b9164",
        "OLD_SOURCES_RECEIPT_SHA256": "54da22346c0bc44f48567a667779e7d8109544a7431b0b6043409a8a22c18e49",
        "OLD_SOURCE_LOCK_SHA256": "152839b4541cc844a0dfd696fae8f539964dbaad8ae65861196f0c39dc7f3690",
        "OLD_LIBRARY_SHA256": "4f2c3fcafaa752244836b811b81143fe67e8b6e1b46b64b81981aff002044546",
        "OLD_COMMAND_SHA256": "884754a76b69ef06ff066292e7e423bdf0418a957eb4c084088bae3f7096b18e"}
    assert all(getattr(runner, key) == value for key, value in production_constants.items())
    cases = ("legal-new-chain", "old-receipt-with-new-so", "arbitrary-receipt-path",
             "wrong-build-receipt-hash", "wrong-parent-receipt", "wrong-source-receipt-hash",
             "extra-mpv-delta", "changed-six-dependency", "archive-library-link")
    records = []
    for name in cases:
        root = OUTPUT / ("runner-" + name)
        lock, go, lock_sha, constants = fixture(root)
        build_path = root / "logs/build-receipt-negative-zero-v1.json"
        sources_path = root / "logs/materialized-sources-negative-zero-v1.json"
        if name == "old-receipt-with-new-so":
            go["buildReceipt"] = "logs/build-receipt-v1.json"
            go["buildReceiptSha256"] = constants["OLD_BUILD_RECEIPT_SHA256"]
        elif name == "arbitrary-receipt-path":
            go["buildReceipt"] = "logs/another-receipt.json"
        elif name == "wrong-build-receipt-hash":
            go["buildReceiptSha256"] = "0" * 64
        elif name == "wrong-parent-receipt":
            replace_json(build_path, lambda value: value.update(parentBuildReceiptSha256="0" * 64))
            go["buildReceiptSha256"] = digest(build_path)
        elif name == "wrong-source-receipt-hash":
            replace_json(build_path, lambda value: value.update(sourcesReceiptSha256="0" * 64))
            go["buildReceiptSha256"] = digest(build_path)
        elif name in ("extra-mpv-delta", "changed-six-dependency"):
            def change(value):
                if name == "extra-mpv-delta":
                    value["sources"]["mpv"]["entries"][1]["sha256"] = "0" * 64
                else:
                    value["sources"]["ffmpeg"]["entries"][0]["sha256"] = "0" * 64
            replace_json(sources_path, change)
            replace_json(build_path, lambda value: value.update(sourcesReceiptSha256=digest(sources_path)))
            go["buildReceiptSha256"] = digest(build_path)
        elif name == "archive-library-link":
            old = root / "logs/negative-zero-before-repair-01/libmpv.so.2.5.0"
            old.rename(old.with_suffix(".saved"))
            old.symlink_to(old.with_suffix(".saved").name)
        before = file_state(root)
        rejected = None
        # 只把固定父身份替为本隔离文件的实际摘要；不替换路径/读写/校验函数。
        with patch.multiple(runner, **constants):
            try:
                receipt, library = runner.validated_build_receipt(root, lock, go, lock_sha)
            except RuntimeError as error:
                rejected = str(error)
            if name == "legal-new-chain":
                assert rejected is None and digest(library) == receipt["librarySha256"]
            else:
                assert rejected is not None, name
        assert file_state(root) == before, "验证器发生写入：" + name
        records.append({"case": name, "status": "PASS_GUARD_FILE_CONTROL", "rejection": rejected,
                        "scope": "isolated files and real runner function; no real ELF or business acceptance"})
    return records



def materializer_fixture(helper, workspace):
    """按真实文件布局生成小夹具，不复制、改写或编译真实 owned06。"""
    workspace.mkdir()
    project, root = workspace / "project", workspace / "owned"
    project.mkdir()
    root.mkdir()
    names = ("player/core.h", "player/command.h", "player/command.c", "player/playloop.c",
             "player/misc.c", "player/loadfile.c", "demux/demux.h", "demux/demux.c",
             "player/client.c", "player/client.h", "video/out/vo.c", "video/out/vo.h")
    for name in names:
        bytes_file(root / "src/mpv" / name,
                   b"old command bytes\n" if name == "player/command.c" else (name + " unchanged\n").encode())
    dependency_names = ("ffmpeg", "libplacebo", "libass", "freetype", "fribidi", "harfbuzz")
    for name in dependency_names:
        bytes_file(root / "src" / name / "source.txt", (name + " immutable\n").encode())
        bytes_file(root / "prefix/lib" / (name + ".so"), (name + " installed\n").encode())
    library = root / "prefix/lib/libmpv.so.2.5.0"
    bytes_file(library, b"old-library-fixture-not-an-executable\n")
    bytes_file(project / "protected/source.txt", b"protected original fixture\n")
    protected = project / "protected/source.txt"
    patch_row = {"path": "build_assets/mpv_seek_completion/seek-completion-v1.patch",
                 "bytes": 1, "sha256": "1" * 64}
    common = {"freezeReference": FREEZE, "mpv": {"commit": "e5486b96d7d06dd148337899bfdc46bf25101663"},
              "dependencies": [], "configureOptions": {}, "buildProfile": {}, "toolchain": {},
              "sourceDirectories": {}, "snapshotPatchAllowlist": list(names), "gitBlobSource12": [],
              "patches": [patch_row], "ownedRoots": {"wsl": str(root)},
              "wslExistingAnchor": str(workspace),
              "windowsWorktreeBinding": [{"path": "protected/source.txt", "bytes": protected.stat().st_size,
                                           "sha256": digest(protected)}]}
    parent_lock = project / helper.NEGATIVE_ZERO_PARENT_LOCK
    parent_lock.parent.mkdir(parents=True)
    write_new(parent_lock, common)
    source_rows = {name: {"entries": helper.export_manifest(root / "src" / name)}
                   for name in (*dependency_names, "mpv")}
    source_rows["mpv"].update(commit=common["mpv"]["commit"], patches=[patch_row])
    parent_sources = {"status": "MATERIALIZED_PATCHED_NOT_BUILT", "freezeReference": FREEZE,
                      "patches": [patch_row], "sources": source_rows}
    (root / "logs").mkdir()
    parent_sources_path = root / "logs/materialized-sources-v1.json"
    write_new(parent_sources_path, parent_sources)
    parent_build = {"status": "BUILT_LINKED_BEHAVIOR_NOT_RUN", "freezeReference": FREEZE,
                    "library": str(library), "librarySha256": digest(library),
                    "sourcesReceipt": str(parent_sources_path)}
    parent_build_path = root / "logs/build-receipt-v1.json"
    write_new(parent_build_path, parent_build)
    write_new(root / "logs/mpv-export-receipt-v1.json", {
        "status": "PREPARATION_BASE_EXPORT_ONLY_PATCH_NOT_APPLIED", "freezeReference": FREEZE,
        "commit": common["mpv"]["commit"]})
    delta = project / (helper.NEGATIVE_ZERO_BASE + "negative-zero-command-delta-v1.patch")
    bytes_file(delta, b"diff --git a/player/command.c b/player/command.c\n"
               b"--- a/player/command.c\n+++ b/player/command.c\n@@ -1 +1 @@\n"
               b"-old command bytes\n+new command bytes\n")
    lock = json.loads(json.dumps(common))
    lock["negativeZeroRepair"] = {"supplementReference": helper.NEGATIVE_ZERO_SUPPLEMENT,
                                  "inputs": [{"path": str(delta.relative_to(project)),
                                              "bytes": delta.stat().st_size, "sha256": digest(delta)}]}
    lock_path = project / "build_assets/mpv_seek_completion/source-lock-v1.json"
    lock_path.parent.mkdir(parents=True)
    write_new(lock_path, lock)
    constants = {"PROJECT": project, "LOCK_PATH": lock_path, "NEGATIVE_ZERO_ROOT": root,
                 "NEGATIVE_ZERO_PARENT_LOCK_SHA256": digest(parent_lock),
                 "NEGATIVE_ZERO_PARENT_BUILD_SHA256": digest(parent_build_path),
                 "NEGATIVE_ZERO_PARENT_SOURCES_SHA256": digest(parent_sources_path),
                 "NEGATIVE_ZERO_PARENT_LIBRARY_SHA256": digest(library),
                 "NEGATIVE_ZERO_OLD_COMMAND_SHA256": digest(root / "src/mpv/player/command.c"),
                 "NEGATIVE_ZERO_NEW_COMMAND_SHA256": hashlib.sha256(b"new command bytes\n").hexdigest(),
                 "NEGATIVE_ZERO_DELTA_SHA256": digest(delta)}
    go = {"status": "GO_CORE_S1_HEAVY", "allowedActions": ["repair-negative-zero"],
          "ownedRoot": str(root), "freezeReference": FREEZE,
          "supplementReference": helper.NEGATIVE_ZERO_SUPPLEMENT,
          "expiresUtc": (datetime.now(timezone.utc) + timedelta(minutes=10)).isoformat(),
          "sourceLockSha256": digest(lock_path), "deltaSha256": digest(delta),
          "parentSourceLockSha256": constants["NEGATIVE_ZERO_PARENT_LOCK_SHA256"],
          "parentSourcesReceiptSha256": constants["NEGATIVE_ZERO_PARENT_SOURCES_SHA256"],
          "parentBuildReceiptSha256": constants["NEGATIVE_ZERO_PARENT_BUILD_SHA256"],
          "parentLibrarySha256": constants["NEGATIVE_ZERO_PARENT_LIBRARY_SHA256"],
          "oldCommandSha256": constants["NEGATIVE_ZERO_OLD_COMMAND_SHA256"],
          "newCommandSha256": constants["NEGATIVE_ZERO_NEW_COMMAND_SHA256"]}
    go_path = project / "control-go.json"
    write_new(go_path, go)
    (root / "build/mpv").mkdir(parents=True)
    return root, lock, go, go_path, constants


def materializer_controls(helper):
    records = []
    cases = ("legal-preflight", "wrong-old-manifest", "wrong-command-sha", "extra-delta-path",
             "occupied-output", "linked-output", "changed-six-source", "compile-error", "compile-timeout")
    for name in cases:
        workspace = OUTPUT / ("materializer-" + name)
        root, lock, go, go_path, constants = materializer_fixture(helper, workspace)
        delta = constants["PROJECT"] / (helper.NEGATIVE_ZERO_BASE + "negative-zero-command-delta-v1.patch")
        if name == "wrong-old-manifest":
            old_path = root / "logs/materialized-sources-v1.json"
            replace_json(old_path, lambda value: value["sources"]["mpv"]["entries"][0].update(sha256="0" * 64))
            constants["NEGATIVE_ZERO_PARENT_SOURCES_SHA256"] = digest(old_path)
            go["parentSourcesReceiptSha256"] = digest(old_path)
        elif name == "wrong-command-sha":
            go["oldCommandSha256"] = "0" * 64
        elif name == "extra-delta-path":
            with delta.open("ab") as stream:
                stream.write(b"diff --git a/player/core.h b/player/core.h\n"
                             b"--- a/player/core.h\n+++ b/player/core.h\n@@ -1 +1 @@\n-x\n+y\n")
            constants["NEGATIVE_ZERO_DELTA_SHA256"] = digest(delta)
            go["deltaSha256"] = digest(delta)
            row = lock["negativeZeroRepair"]["inputs"][0]
            row.update(bytes=delta.stat().st_size, sha256=digest(delta))
            constants["LOCK_PATH"].write_text(json.dumps(lock) + "\n", encoding="utf-8")
            go["sourceLockSha256"] = digest(constants["LOCK_PATH"])
        elif name == "occupied-output":
            (root / "logs/repair-negative-zero-v1").mkdir()
        elif name == "linked-output":
            destination = workspace / "link-target"
            destination.mkdir()
            (root / "logs/repair-negative-zero-v1").symlink_to(destination, target_is_directory=True)
        elif name == "changed-six-source":
            (root / "src/ffmpeg/source.txt").write_bytes(b"unexpected dependency source change\n")
        go_path.write_text(json.dumps(go) + "\n", encoding="utf-8")
        before = file_state(root)
        rejected, calls = None, []
        with patch.multiple(helper, **constants):
            if name in ("compile-error", "compile-timeout"):
                original_run = helper.run_step
                def controlled_step(argv, cwd, environment, logs, operation, timeout):
                    calls.append(operation)
                    if operation == "mpv-compile":
                        # 仍走原 run_step/真实子进程；只在这个定向点用轻量失败子进程代编译器。
                        if name == "compile-error":
                            return original_run(["/usr/bin/python3", "-c", "raise SystemExit(7)"],
                                                cwd, environment, logs, operation, timeout)
                        return original_run(["/usr/bin/python3", "-c", "import time; time.sleep(2)"],
                                            cwd, environment, logs, operation, .05)
                    return original_run(argv, cwd, environment, logs, operation, timeout)
                with patch.object(helper, "run_step", controlled_step):
                    try:
                        helper.repair_negative_zero(lock, go_path)
                    except RuntimeError as error:
                        rejected = str(error)
                assert rejected and "mpv-compile" in calls and "mpv-install" not in calls
                logs = root / "logs/repair-negative-zero-v1"
                assert (logs / "first-error.json").is_file()
                compile_result = json.loads((logs / "mpv-compile-result.json").read_text(encoding="utf-8"))
                assert (compile_result["timedOut"] is True if name == "compile-timeout" else
                        compile_result["exitCode"] == 7 and not compile_result["timedOut"])
                assert not (root / "logs/build-receipt-negative-zero-v1.json").exists()
                assert not (logs / "mpv-install-command.json").exists()
                assert digest(root / "prefix/lib/libmpv.so.2.5.0") == constants["NEGATIVE_ZERO_PARENT_LIBRARY_SHA256"]
            else:
                try:
                    facts = helper.negative_zero_inputs(lock, go_path)
                except RuntimeError as error:
                    rejected = str(error)
                if name == "legal-preflight":
                    assert rejected is None and facts["root"] == root
                else:
                    assert rejected is not None, name
                assert file_state(root) == before, "拒绝前发生写入：" + name
        records.append({"case": name, "status": "PASS_ACTUAL_BRANCH_FILE_CONTROL", "rejection": rejected,
                        "calls": calls, "scope": "isolated source files; original guards and patch; no real mpv compiler or install"})
    # 这两个纯来源转换函数也由实际文件清单驱动，不复写其判定算法。
    root, lock, go, go_path, constants = materializer_fixture(helper, OUTPUT / "materializer-transition")
    parent = json.loads((root / "logs/materialized-sources-v1.json").read_text(encoding="utf-8"))
    (root / "src/mpv/player/command.c").write_bytes(b"new command bytes\n")
    rows = {key: helper.export_manifest(root / "src" / key) for key in parent["sources"]}
    with patch.multiple(helper, **constants):
        changed = helper.negative_zero_source_transition(parent, rows, constants["NEGATIVE_ZERO_NEW_COMMAND_SHA256"])
        assert changed["changedPaths"] == ["mpv/player/command.c"]
        bad = json.loads(json.dumps(rows))
        bad["mpv"][0]["sha256"] = "0" * 64
        try:
            helper.negative_zero_source_transition(parent, bad, constants["NEGATIVE_ZERO_NEW_COMMAND_SHA256"])
        except RuntimeError:
            pass
        else:
            raise AssertionError("额外source差分未拒绝")
        prefix_before = helper.export_manifest(root / "prefix")
        (root / "prefix/lib/libmpv.so.2.5.0").write_bytes(b"new library fixture\n")
        prefix_after = helper.export_manifest(root / "prefix")
        helper.negative_zero_prefix_transition(prefix_before, prefix_after)
        (root / "prefix/lib/ffmpeg.so").write_bytes(b"changed installed dependency\n")
        try:
            helper.negative_zero_prefix_transition(prefix_before, helper.export_manifest(root / "prefix"))
        except RuntimeError:
            pass
        else:
            raise AssertionError("六依赖安装工件变化未拒绝")
    records.extend([{"case": name, "status": "PASS_ACTUAL_MANIFEST_FUNCTION_CONTROL"} for name in
                    ("legal-command-only-source-transition", "extra-source-transition-rejected",
                     "legal-libmpv-only-prefix-transition", "six-installed-artifact-change-rejected")])
    return records


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--go", type=Path, required=True)
    args = parser.parse_args()
    assert sys.platform == "linux", "定向控制仅在 Root 绑定 Linux 上执行"
    assert args.go.resolve().parent == HERE and not args.go.is_symlink()
    go = json.loads(args.go.read_text(encoding="utf-8-sig"))
    assert go["status"] == "GO_CORE_S1_NEGATIVE_ZERO_REPAIR_CONTROLS"
    assert go["controlsSha256"] == digest(Path(__file__))
    assert go["runnerSha256"] == digest(RUNNER)
    assert go["materializerSha256"] == digest(MATERIALIZER)
    assert go["sourceLockSha256"] == digest(LOCK)
    expiry = datetime.fromisoformat(go["expiresUtc"].replace("Z", "+00:00"))
    assert expiry.tzinfo and datetime.now(timezone.utc) < expiry
    assert not OUTPUT.exists() and all(not item.is_symlink() for item in (OUTPUT, *OUTPUT.parents))
    OUTPUT.mkdir()
    sys.dont_write_bytecode = True
    runner = module("negative_zero_actual_runner", RUNNER)
    records = runner_controls(runner)
    helper = module("negative_zero_actual_materializer", MATERIALIZER)
    records.extend(materializer_controls(helper))
    write_new(OUTPUT / "result.json", {"status": "PASS_TARGETED_GUARD_CONTROLS_PREPARATION_ONLY",
              "cases": records, "actualRepair": "NOT_RUN", "actualLibrary": "NOT_BUILT_OR_LOADED",
              "business": "NOT_RUN", "fullMatrix": "NOT_READY"})


if __name__ == "__main__":
    main()
