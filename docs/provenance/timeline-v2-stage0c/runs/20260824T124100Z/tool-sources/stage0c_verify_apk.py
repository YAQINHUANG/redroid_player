#!/usr/bin/env python3
"""核验阶段 0C 已复算 libmpv 与既有 Candidate APK 的字节绑定。"""

from __future__ import annotations

import argparse
import hashlib
import json
from pathlib import Path
import re
import shlex
import subprocess
import zipfile

from stage0c_common import canonical_json_bytes, canonicalizer_record, file_record, write_jcs_json


EXPECTED_LIBMPV_SHA256 = "D06B50B33123E64C54F4190A97EF34E6B24BE2E029383D4AA11595AACEBAB30D"
EXPECTED_APK_SHA256 = "2FCA6ADFC08FD14993CE596ACD0CDE9743B0DDAC5BAF7360690DB6274E236533"
EXPECTED_SOURCE_COMMIT = "e5486b96d7d06dd148337899bfdc46bf25101663"
EXPECTED_SOURCE_TREE = "0fc89b7685fea3e7cf492824c34fa707a045991c"
APK_ENTRY = "lib/x86_64/libmpv.so"
EXPECTED_REPLAY_COMMAND_NAMES = (
    "root-git-head",
    "source-origin",
    "source-tree",
    "source-clone",
    "source-autocrlf",
    "source-checkout",
    "source-tracked-files",
    "patch-source-clone",
    "patch-source-autocrlf",
    "patch-source-checkout",
    "patch-check",
    "patch-apply",
    "patch-source-tracked-files",
    "source-metadata-remove",
    "patch-source-metadata-remove",
    "meson-setup",
    "ninja-build",
    "ninja-commands",
    "link-replay",
    "link-driver-plan",
    "link-trace",
)
EXPECTED_REPLAY_FIELDS = {
    "buildDirectory",
    "builtOutput",
    "capturedEnvironment",
    "commands",
    "expectedLibmpvSha256",
    "replayOutput",
    "rootGitHead",
    "runId",
    "schemaVersion",
    "sourceCommit",
    "sourceTree",
    "temporaryRoot",
    "traceOutput",
}
EXPECTED_TOOLCHAIN_RECORD_NAMES = (
    "clang",
    "targetClangDriver",
    "ldLld",
    "git",
    "meson",
    "ninja",
    "pkgConfig",
    "ndkSourceProperties",
    "crossFile",
)
EXPECTED_CAPTURED_ENVIRONMENT_KEYS = {
    "AR",
    "LC_ALL",
    "LDFLAGS",
    "PATH",
    "PKG_CONFIG_LIBDIR",
    "PKG_CONFIG_SYSROOT_DIR",
    "PYTHONDONTWRITEBYTECODE",
    "PYTHONNOUSERSITE",
    "PYTHONPATH",
    "RANLIB",
    "SOURCE_DATE_EPOCH",
    "STAGE0C_MESON_SITE_PACKAGES",
    "TZ",
}
EXPECTED_LDFLAGS = "-Wl,-O1,--icf=safe -Wl,-z,max-page-size=16384"
EXPECTED_SOURCE_DATE_EPOCH = "1784042205"
EXPECTED_NDK_ROOT = Path("/home/huang/android-sdk/ndk/29.0.14206865")
EXPECTED_MESON_LAUNCHER = Path("/home/huang/mesonvenv/bin/meson")
EXPECTED_GIT_EXECUTABLE = Path("/usr/bin/git")
EXPECTED_NINJA_EXECUTABLE = Path("/usr/bin/ninja")
EXPECTED_PKG_CONFIG_EXECUTABLE = Path("/usr/bin/pkgconf")
EXPECTED_TARGET_CLANG_DRIVER_SHA256 = "8E6BBC63416F9A71EF17934AFDB2FA51DB8CEAC26C0F824AF2B3C53792223233"
EXPECTED_OPERAND_COUNT = 269
EXPECTED_OBJECT_COUNT = 225
EXPECTED_COMMAND_FIELDS = {
    "argv",
    "cwd",
    "environment",
    "exitCode",
    "name",
    "outputArtifact",
}
EXPECTED_OUTPUT_ARTIFACT_FIELDS = {"artifact", "byteLength", "sha256"}
EXPECTED_OPERAND_MAP_FIELDS = {
    "generatedLinkCommandArtifact",
    "historicalLinkCommandArtifact",
    "operands",
    "recoveryLinkCommandArtifact",
    "runId",
    "schemaVersion",
    "unresolvedLibraryOperands",
}
TOOL_SOURCE_FILENAMES = {
    "apkVerifier": "stage0c_verify_apk.py",
    "common": "stage0c_common.py",
    "finalizer": "stage0c_finalize_evidence.py",
    "rebuildRunner": "stage0c_rebuild.py",
}


class Stage0cApkError(RuntimeError):
    """表示 APK 字节绑定没有满足阶段 0C 的证据合同。"""


def sha256_bytes(value: bytes) -> str:
    return hashlib.sha256(value).hexdigest().upper()


def sha256_file(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        for block in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(block)
    return digest.hexdigest().upper()


def clean_directory_record(
    root: Path,
    label: str,
    *,
    reject_bytecode: bool = True,
) -> dict[str, object]:
    resolved = root.resolve(strict=True)
    files = []
    bytecode_paths = []
    for path in sorted(resolved.rglob("*"), key=lambda value: value.as_posix()):
        if not path.is_file():
            continue
        if path.suffix == ".pyc" or "__pycache__" in path.parts:
            bytecode_paths.append(path)
            continue
        files.append(
            {
                "byteLength": path.stat().st_size,
                "relativePath": path.relative_to(resolved).as_posix(),
                "sha256": sha256_file(path),
            }
        )
    if reject_bytecode and bytecode_paths:
        raise Stage0cApkError(f"{label} 含可加载 Python bytecode")
    if not files:
        raise Stage0cApkError(f"{label} 为空")
    return {
        "byteLength": sum(record["byteLength"] for record in files),
        "contentSha256": sha256_bytes(canonical_json_bytes(files)),
        "fileCount": len(files),
        "files": files,
        "path": str(resolved),
    }


def require_record_match(actual: dict[str, object], expected: object, label: str) -> None:
    if not isinstance(expected, dict):
        raise Stage0cApkError(f"{label} 缺少记录")
    for key in ("byteLength", "contentSha256", "fileCount", "files", "path"):
        if actual.get(key) != expected.get(key):
            raise Stage0cApkError(f"{label} 重新计算结果与工具链锁不一致：{key}")


def require_command_contract(
    commands: dict[str, dict[str, object]],
    name: str,
    expected_argv: list[str] | None,
    expected_cwd: str | None,
) -> None:
    record = commands[name]
    if expected_argv is not None and record.get("argv") != expected_argv:
        raise Stage0cApkError(f"重放命令 {name} 的 argv 不符合冻结合同")
    if "cwd" not in record or record["cwd"] != expected_cwd:
        raise Stage0cApkError(f"重放命令 {name} 的 cwd 不符合冻结合同")


def replace_link_output(command: list[str], output_name: str) -> list[str]:
    copied = list(command)
    for index in range(len(copied) - 1):
        if copied[index] == "-o" and copied[index + 1] == "libmpv.so":
            copied[index + 1] = output_name
            return copied
    raise Stage0cApkError("受控 recovery link artifact 缺少 -o libmpv.so")


def load_stage0b_artifacts(run_dir: Path) -> dict[str, Path]:
    """读取并现场复核 Stage 0B 合同所绑定的原始工件。"""
    contract_path = run_dir / "stage0b-contract.json"
    contract = json.loads(contract_path.read_text(encoding="utf-8"))
    artifacts = contract.get("artifacts")
    expected_names = {
        "buildManifest",
        "historicalLinkCommand",
        "linkInputManifest",
        "patch",
        "patchSet",
    }
    if not isinstance(artifacts, dict) or set(artifacts) != expected_names:
        raise Stage0cApkError("Stage 0B 合同 artifacts 字段不符合冻结 schema")
    resolved: dict[str, Path] = {}
    for name in sorted(expected_names):
        record = artifacts[name]
        if not isinstance(record, dict) or set(record) != {"byteLength", "path", "sha256"}:
            raise Stage0cApkError(f"Stage 0B 合同 {name} 缺少内容寻址记录")
        if not isinstance(record.get("path"), str) or type(record.get("byteLength")) is not int:
            raise Stage0cApkError(f"Stage 0B 合同 {name} 的记录类型无效")
        path = Path(record["path"])
        if file_record(path) != record:
            raise Stage0cApkError(f"Stage 0B 合同 {name} 的现场内容与记录不一致")
        resolved[name] = path.resolve(strict=True)
    return resolved


def resolve_stage0b_link_input(entry: object, root_repo: Path) -> Path:
    if not isinstance(entry, dict) or not isinstance(entry.get("logicalPath"), str) or not isinstance(
        entry.get("artifactLocator"), str
    ):
        raise Stage0cApkError("Stage 0B link-input manifest 包含无效输入")
    logical_path = entry["logicalPath"]
    locator = entry["artifactLocator"]
    if logical_path.startswith("ndk/"):
        marker = f"android-ndk://{EXPECTED_NDK_ROOT.name}/"
        if not locator.startswith(marker):
            raise Stage0cApkError("Stage 0B NDK link-input locator 不符合冻结 revision")
        candidate = EXPECTED_NDK_ROOT / locator.removeprefix(marker)
    else:
        candidate = root_repo / locator
    resolved = candidate.resolve(strict=True)
    allowed_roots = (root_repo.resolve(strict=True), EXPECTED_NDK_ROOT.resolve(strict=True))
    if not any(resolved == allowed_root or allowed_root in resolved.parents for allowed_root in allowed_roots):
        raise Stage0cApkError("Stage 0B link-input locator 越出受控根目录")
    return resolved


def last_generated_link_command(ninja_commands_output: str) -> str:
    for line in reversed([line.strip() for line in ninja_commands_output.splitlines() if line.strip()]):
        if " -o libmpv.so " in line and "libmpv.so.p/" in line:
            return line
    raise Stage0cApkError("ninja-commands 输出没有唯一 libmpv.so 链接命令")


def verify_artifact_record(run_dir: Path, expected_name: str, record: object, label: str) -> Path:
    if (
        not isinstance(record, dict)
        or set(record) != EXPECTED_OUTPUT_ARTIFACT_FIELDS
        or record.get("artifact") != expected_name
        or type(record.get("byteLength")) is not int
        or not re.fullmatch(r"[0-9A-F]{64}", str(record.get("sha256")))
    ):
        raise Stage0cApkError(f"{label} 缺少预期工件记录")
    artifact_path = (run_dir / expected_name).resolve(strict=True)
    if artifact_path.parent != run_dir.resolve(strict=True):
        raise Stage0cApkError(f"{label} 工件越出 run 目录")
    actual = file_record(artifact_path)
    if actual.get("byteLength") != record.get("byteLength") or actual.get("sha256") != record.get("sha256"):
        raise Stage0cApkError(f"{label} 工件内容寻址不一致")
    return artifact_path


def require_command_output(
    commands: dict[str, dict[str, object]],
    run_dir: Path,
    name: str,
    expected_output: str | None,
) -> str:
    """将已内容寻址的命令日志正文绑定到其声明的语义结果。"""
    record = commands[name]
    output_artifact = record.get("outputArtifact")
    artifact_path = verify_artifact_record(run_dir, f"{name}.log", output_artifact, f"命令 {name} 输出")
    output = artifact_path.read_text(encoding="utf-8")
    if expected_output is not None and output != expected_output:
        raise Stage0cApkError(f"命令 {name} 的输出不符合冻结合同")
    return output


def verify_operand_map(
    commands: dict[str, dict[str, object]],
    run_dir: Path,
    root_repo: Path,
    build_dir: Path,
    prefix: Path,
    target_driver: str,
) -> list[str]:
    """从 Stage 0B 原始命令和输入清单独立推导并冻结 recovery link。"""
    operand_map_path = (run_dir / "mpv-link-operand-map.json").resolve(strict=True)
    if operand_map_path.parent != run_dir.resolve(strict=True):
        raise Stage0cApkError("重放 operand map 越出 run 目录")
    operand_map = json.loads(operand_map_path.read_text(encoding="utf-8"))
    if set(operand_map) != EXPECTED_OPERAND_MAP_FIELDS:
        raise Stage0cApkError("重放 operand map 字段不符合冻结 schema")
    if operand_map.get("schemaVersion") != "1" or operand_map.get("runId") != run_dir.name:
        raise Stage0cApkError("重放 operand map schema 或 run ID 不符合冻结合同")
    stage0b = load_stage0b_artifacts(run_dir)
    historical_text = stage0b["historicalLinkCommand"].read_text(encoding="utf-8").strip()
    historical_args = shlex.split(historical_text)
    if not historical_args or historical_args[0] != "x86_64-linux-android23-clang":
        raise Stage0cApkError("Stage 0B historical link command 未使用预期 target driver 名称")
    input_manifest = json.loads(stage0b["linkInputManifest"].read_text(encoding="utf-8"))
    inputs = input_manifest.get("inputs") if isinstance(input_manifest, dict) else None
    if not isinstance(inputs, list) or not inputs:
        raise Stage0cApkError("Stage 0B link-input manifest 缺少 inputs")
    replacements: dict[str, str] = {}
    for entry in inputs:
        if not isinstance(entry, dict) or not isinstance(entry.get("logicalPath"), str):
            raise Stage0cApkError("Stage 0B link-input manifest 包含无效输入")
        if entry["logicalPath"].startswith("ndk/"):
            continue
        current_operand = str(prefix / "usr" / "local" / "lib" / Path(entry["logicalPath"]).name)
        if current_operand in replacements or historical_args.count(current_operand) != 1:
            raise Stage0cApkError("Stage 0B historical link input 的映射不唯一")
        replacements[current_operand] = str(resolve_stage0b_link_input(entry, root_repo))
    recovery_args = [replacements.get(operand, operand) for operand in historical_args]
    recovery_args[0] = target_driver
    generated_artifact = verify_artifact_record(
        run_dir,
        "stage0c-link-command.txt",
        operand_map.get("generatedLinkCommandArtifact"),
        "generated link command",
    )
    historical_artifact = verify_artifact_record(
        run_dir,
        "stage0c-historical-link-command.txt",
        operand_map.get("historicalLinkCommandArtifact"),
        "historical link command",
    )
    recovery_artifact = verify_artifact_record(
        run_dir,
        "stage0c-recovery-link-command.txt",
        operand_map.get("recoveryLinkCommandArtifact"),
        "recovery link command",
    )
    if historical_artifact.read_text(encoding="utf-8") != historical_text + "\n":
        raise Stage0cApkError("run 内 historical link command 与 Stage 0B 原始工件不一致")
    generated_text = last_generated_link_command(require_command_output(commands, run_dir, "ninja-commands", None))
    if generated_artifact.read_text(encoding="utf-8") != generated_text + "\n":
        raise Stage0cApkError("run 内 generated link command 与 ninja-commands 输出不一致")
    if recovery_artifact.read_text(encoding="utf-8") != shlex.join(recovery_args) + "\n":
        raise Stage0cApkError("recovery link command 未由 Stage 0B 输入合同独立推导")
    generated_objects = [
        value for value in shlex.split(generated_text) if value.startswith("libmpv.so.p/") and value.endswith(".o")
    ]
    historical_objects = [
        value for value in historical_args if value.startswith("libmpv.so.p/") and value.endswith(".o")
    ]
    recovery_objects = [
        value for value in recovery_args if value.startswith("libmpv.so.p/") and value.endswith(".o")
    ]
    if (
        len(historical_objects) != EXPECTED_OBJECT_COUNT
        or generated_objects != historical_objects
        or recovery_objects != historical_objects
    ):
        raise Stage0cApkError("historical/generated/recovery 的 225 个对象顺序不一致")
    mapped_operands = operand_map.get("operands")
    expected_operands = replace_link_output(recovery_args, "libmpv.replay.so")[1:]
    if (
        not isinstance(mapped_operands, list)
        or len(mapped_operands) != EXPECTED_OPERAND_COUNT
        or len(expected_operands) != EXPECTED_OPERAND_COUNT
    ):
        raise Stage0cApkError("recovery operand 数量不符合冻结合同")
    for index, (record, operand) in enumerate(zip(mapped_operands, expected_operands), start=1):
        if (
            not isinstance(record, dict)
            or type(record.get("index")) is not int
            or record.get("index") != index
            or not isinstance(record.get("operand"), str)
            or record.get("operand") != operand
        ):
            raise Stage0cApkError("recovery operand 的索引或顺序不符合独立推导")
        if operand.endswith(".o"):
            if set(record) != {"index", "kind", "operand", "resolved"} or record.get("kind") != "object" or record.get("resolved") != [file_record(build_dir / operand)]:
                raise Stage0cApkError("recovery object operand 未绑定当前 clean object")
        elif operand.startswith("/"):
            if set(record) != {"index", "kind", "operand", "resolved"} or record.get("kind") != "explicit-file" or record.get("resolved") != [file_record(Path(operand))]:
                raise Stage0cApkError("recovery explicit-file operand 未绑定现场文件")
        elif operand.startswith("-l") and len(operand) > 2:
            if set(record) != {"index", "kind", "operand", "resolved", "status"} or record.get("kind") != "library-search":
                raise Stage0cApkError("recovery library-search operand 字段不符合冻结 schema")
            resolved = record.get("resolved")
            if record.get("status") != "PASS" or not isinstance(resolved, list) or not resolved:
                raise Stage0cApkError("recovery library-search operand 未解析")
            for file_entry in resolved:
                if not isinstance(file_entry, dict) or not isinstance(file_entry.get("path"), str):
                    raise Stage0cApkError("recovery library-search operand 缺少文件记录")
                if file_record(Path(file_entry["path"])) != file_entry:
                    raise Stage0cApkError("recovery library-search operand 的现场文件不一致")
        elif set(record) != {"index", "kind", "operand", "resolved"} or record.get("kind") != "flag" or record.get("resolved") != []:
            raise Stage0cApkError("recovery flag operand 字段不符合冻结 schema")
    if operand_map.get("unresolvedLibraryOperands") != []:
        raise Stage0cApkError("recovery operand map 含未解析 library operand")
    return recovery_args


def load_stage0b_expected_toolchain(run_dir: Path) -> dict[str, dict[str, str]]:
    """从 Stage 0B 已绑定 build manifest 导出九项外生工具链合同。"""
    contract_path = run_dir / "stage0b-contract.json"
    contract = json.loads(contract_path.read_text(encoding="utf-8"))
    artifacts = contract.get("artifacts")
    if not isinstance(artifacts, dict):
        raise Stage0cApkError("Stage 0B 合同缺少 artifacts")
    build_manifest_record = artifacts.get("buildManifest")
    if not isinstance(build_manifest_record, dict) or not isinstance(build_manifest_record.get("path"), str):
        raise Stage0cApkError("Stage 0B 合同缺少 build manifest 记录")
    build_manifest_path = Path(build_manifest_record["path"])
    actual_manifest_record = file_record(build_manifest_path)
    for key in ("byteLength", "path", "sha256"):
        if actual_manifest_record.get(key) != build_manifest_record.get(key):
            raise Stage0cApkError(f"Stage 0B build manifest 的现场 {key} 与合同不一致")
    build_manifest = json.loads(build_manifest_path.read_text(encoding="utf-8"))
    manifest_toolchain = build_manifest.get("toolchain")
    if not isinstance(manifest_toolchain, dict):
        raise Stage0cApkError("Stage 0B build manifest 缺少 toolchain")
    if manifest_toolchain.get("ndk", {}).get("revision") != EXPECTED_NDK_ROOT.name:
        raise Stage0cApkError("Stage 0B NDK revision 与冻结路径不一致")
    toolchain_bin = EXPECTED_NDK_ROOT / "toolchains/llvm/prebuilt/linux-x86_64/bin"
    cross_file = manifest_toolchain.get("crossFile", {})
    expected = {
        "clang": {
            "path": str((toolchain_bin / "clang").resolve(strict=True)),
            "sha256": manifest_toolchain["clang"]["binarySha256"],
        },
        "targetClangDriver": {
            "path": str((toolchain_bin / "x86_64-linux-android23-clang").resolve(strict=True)),
            "sha256": EXPECTED_TARGET_CLANG_DRIVER_SHA256,
        },
        "ldLld": {
            "path": str((toolchain_bin / "ld.lld").resolve(strict=True)),
            "sha256": manifest_toolchain["ldLld"]["binarySha256"],
        },
        "git": {
            "path": str(EXPECTED_GIT_EXECUTABLE.resolve(strict=True)),
            "sha256": manifest_toolchain["git"]["binarySha256"],
        },
        "meson": {
            "path": str(EXPECTED_MESON_LAUNCHER.resolve(strict=True)),
            "sha256": manifest_toolchain["meson"]["launcherSha256"],
        },
        "ninja": {
            "path": str(EXPECTED_NINJA_EXECUTABLE.resolve(strict=True)),
            "sha256": manifest_toolchain["ninja"]["binarySha256"],
        },
        "pkgConfig": {
            "path": str(EXPECTED_PKG_CONFIG_EXECUTABLE.resolve(strict=True)),
            "sha256": manifest_toolchain["pkgConfig"]["binarySha256"],
        },
        "ndkSourceProperties": {
            "path": str((EXPECTED_NDK_ROOT / "source.properties").resolve(strict=True)),
            "sha256": manifest_toolchain["ndk"]["sourcePropertiesSha256"],
        },
        "crossFile": {
            "path": str(Path(cross_file["artifact"]).resolve(strict=True)),
            "sha256": cross_file["sha256"],
        },
    }
    if tuple(expected) != EXPECTED_TOOLCHAIN_RECORD_NAMES or not all(
        isinstance(record["sha256"], str) for record in expected.values()
    ):
        raise Stage0cApkError("Stage 0B build manifest 的工具链合同不完整")
    return expected


def verify_toolchain_records(
    toolchain: dict[str, object], run_dir: Path
) -> dict[str, dict[str, object]]:
    """以 Stage 0B 外生合同和现场文件双重验证锁定工具链。"""
    expected_toolchain = load_stage0b_expected_toolchain(run_dir)
    records = toolchain.get("records")
    if not isinstance(records, list) or len(records) != len(EXPECTED_TOOLCHAIN_RECORD_NAMES):
        raise Stage0cApkError("工具链锁记录数量不符合冻结合同")
    by_name: dict[str, dict[str, object]] = {}
    for record in records:
        if not isinstance(record, dict) or not isinstance(record.get("name"), str):
            raise Stage0cApkError("工具链锁含无效记录")
        name = record["name"]
        if name in by_name:
            raise Stage0cApkError(f"工具链锁包含重复记录：{name}")
        by_name[name] = record
    if tuple(by_name) != EXPECTED_TOOLCHAIN_RECORD_NAMES:
        raise Stage0cApkError("工具链锁记录名称或顺序不符合冻结合同")
    for name, record in by_name.items():
        path_value = record.get("path")
        expected_sha256 = record.get("expectedSha256")
        if not isinstance(path_value, str) or not isinstance(expected_sha256, str):
            raise Stage0cApkError(f"工具链锁 {name} 缺少路径或预期 SHA-256")
        expected = expected_toolchain[name]
        if path_value != expected["path"] or expected_sha256 != expected["sha256"]:
            raise Stage0cApkError(f"工具链锁 {name} 未匹配 Stage 0B 外生合同")
        actual = file_record(Path(path_value))
        for key in ("byteLength", "path", "sha256"):
            if actual.get(key) != record.get(key):
                raise Stage0cApkError(f"工具链锁 {name} 的现场 {key} 与记录不一致")
        if actual["sha256"] != expected_sha256:
            raise Stage0cApkError(f"工具链锁 {name} 的现场 SHA-256 与预期值不一致")
    return by_name


def verify_tool_source_snapshot(run_dir: Path) -> dict[str, object]:
    """验证 run 内四个工具源码快照与当前执行工具没有漂移。"""
    snapshot_manifest_path = (run_dir / "tool-source-snapshot.json").resolve(strict=True)
    if snapshot_manifest_path.parent != run_dir.resolve(strict=True):
        raise Stage0cApkError("工具源码快照清单越出 run 目录")
    snapshot_manifest = json.loads(snapshot_manifest_path.read_text(encoding="utf-8"))
    artifacts = snapshot_manifest.get("artifacts")
    if not isinstance(artifacts, dict):
        raise Stage0cApkError("工具源码快照清单缺少 artifacts")
    tool_source_dir = Path(__file__).resolve(strict=True).parent
    snapshot_dir = (run_dir / "tool-sources").resolve(strict=True)
    if snapshot_dir.parent != run_dir.resolve(strict=True):
        raise Stage0cApkError("工具源码快照目录越出 run 目录")
    for name, filename in TOOL_SOURCE_FILENAMES.items():
        expected = artifacts.get(name)
        if not isinstance(expected, dict) or expected.get("artifact") != f"tool-sources/{filename}":
            raise Stage0cApkError(f"工具源码快照 {name} 的路径合同不成立")
        snapshot_path = (snapshot_dir / filename).resolve(strict=True)
        if snapshot_path.parent != snapshot_dir:
            raise Stage0cApkError(f"工具源码快照 {name} 越出受控目录")
        current_path = (tool_source_dir / filename).resolve(strict=True)
        for path, label in ((snapshot_path, "快照"), (current_path, "当前工具")):
            actual = file_record(path)
            if (
                actual.get("byteLength") != expected.get("byteLength")
                or actual.get("sha256") != expected.get("sha256")
            ):
                raise Stage0cApkError(f"工具源码 {name} 的{label}内容不匹配 run 绑定快照")
    return file_record(snapshot_manifest_path)


def verify_replay_command_contract(
    commands: dict[str, dict[str, object]],
    replay: dict[str, object],
    run_dir: Path,
    toolchain: dict[str, object],
) -> None:
    root_repo = run_dir.parents[4].resolve(strict=True)
    locked_tools = verify_toolchain_records(toolchain, run_dir)
    raw_temporary_root = replay.get("temporaryRoot")
    if not isinstance(raw_temporary_root, str) or not Path(raw_temporary_root).is_absolute():
        raise Stage0cApkError("受控临时根目录不是绝对路径")
    temporary_root = Path(raw_temporary_root).resolve(strict=True)
    if raw_temporary_root != str(temporary_root):
        raise Stage0cApkError("受控临时根目录不是已解析的规范路径")
    if temporary_root.parent != Path("/home/huang") or not temporary_root.name.startswith("stage0c-mpv-"):
        raise Stage0cApkError("受控临时根目录不符合冻结位置或命名合同")
    source_dir = temporary_root / "mpv"
    patch_source_dir = temporary_root / "mpv-patch-lf"
    build_dir = source_dir / "_build_x86_64"
    if replay.get("buildDirectory") != str(build_dir):
        raise Stage0cApkError("重放日志 buildDirectory 不等于受控源码目录")
    source_repo = root_repo / "github" / "libmpv"
    patch_path = root_repo / "docs/provenance/timeline-v2-stage0b/mpv-vaapi-android.patch"
    cross_file = locked_tools["crossFile"]
    meson_implementation = toolchain.get("mesonImplementation")
    if not isinstance(cross_file, dict) or not isinstance(meson_implementation, dict):
        raise Stage0cApkError("命令合同缺少 crossfile 或 Meson implementation")
    locked_git = locked_tools["git"]
    locked_ninja = locked_tools["ninja"]
    locked_target_driver = locked_tools["targetClangDriver"]
    locked_pkg_config = locked_tools["pkgConfig"]
    captured_environment = replay.get("capturedEnvironment")
    if not isinstance(captured_environment, dict) or not isinstance(captured_environment.get("PATH"), str):
        raise Stage0cApkError("命令合同缺少捕获 PATH")
    target_driver_parent = Path(str(locked_target_driver["path"])).parent.resolve(strict=True)
    meson_launcher = locked_tools["meson"]
    expected_path = ":".join((str(target_driver_parent), str(Path(str(meson_launcher["path"])).parent), "/usr/bin", "/bin"))
    if captured_environment["PATH"] != expected_path:
        raise Stage0cApkError("捕获 PATH 不等于冻结的工具解析路径")
    if Path(str(locked_pkg_config["path"])).parent.resolve(strict=True) not in tuple(
        Path(value).resolve(strict=True) for value in captured_environment["PATH"].split(":")
    ):
        raise Stage0cApkError("捕获 PATH 未包含锁定 pkg-config 目录")
    runtime_entrypoint = meson_implementation.get("runtimeEntrypoint")
    interpreter = meson_implementation.get("pythonInterpreter")
    if not isinstance(runtime_entrypoint, dict) or not isinstance(interpreter, dict):
        raise Stage0cApkError("命令合同缺少 Meson runtime entrypoint 或 Python")
    materialization = meson_implementation.get("materialization")
    if not isinstance(materialization, dict):
        raise Stage0cApkError("命令合同缺少 Meson materialization")
    external_origin = verify_external_meson_origin(meson_implementation, materialization, replay, run_dir)
    interpreter = external_origin["interpreter"]
    expected_meson_roots = (
        Path(str(materialization.get("sitePackagesPath", ""))).resolve(strict=True).parent,
        Path(str(runtime_entrypoint.get("expectedSitePackages", ""))).resolve(strict=True).parent,
        Path(str(meson_implementation.get("runtimeModulePath", ""))).resolve(strict=True).parent.parent,
    )
    if any(path != temporary_root for path in expected_meson_roots):
        raise Stage0cApkError("重放临时根目录与 Meson materialization/runtime 根不一致")
    if set(captured_environment) != EXPECTED_CAPTURED_ENVIRONMENT_KEYS or not all(
        isinstance(value, str) for value in captured_environment.values()
    ):
        raise Stage0cApkError("捕获环境键或值类型不符合冻结 allowlist")
    prefix = Path(str(cross_file["path"])).parent
    expected_environment = {
        "AR": "llvm-ar",
        "LC_ALL": "C.UTF-8",
        "LDFLAGS": EXPECTED_LDFLAGS,
        "PATH": expected_path,
        "PKG_CONFIG_LIBDIR": str(prefix / "lib" / "pkgconfig"),
        "PKG_CONFIG_SYSROOT_DIR": str(prefix),
        "PYTHONDONTWRITEBYTECODE": "1",
        "PYTHONNOUSERSITE": "1",
        "PYTHONPATH": str(runtime_entrypoint["expectedSitePackages"]),
        "RANLIB": "llvm-ranlib",
        "SOURCE_DATE_EPOCH": EXPECTED_SOURCE_DATE_EPOCH,
        "STAGE0C_MESON_SITE_PACKAGES": str(runtime_entrypoint["expectedSitePackages"]),
        "TZ": "Asia/Shanghai",
    }
    if captured_environment != expected_environment:
        raise Stage0cApkError("捕获环境与冻结 allowlist 值不一致")
    git = str(locked_git["path"])
    require_command_contract(commands, "root-git-head", [git, "-C", str(root_repo), "rev-parse", "HEAD"], None)
    require_command_contract(
        commands,
        "source-origin",
        [git, "-C", str(source_repo), "remote", "get-url", "origin"],
        None,
    )
    require_command_contract(
        commands,
        "source-tree",
        [git, "-C", str(source_repo), "rev-parse", f"{EXPECTED_SOURCE_COMMIT}^{{tree}}"],
        None,
    )
    require_command_contract(
        commands,
        "source-clone",
        [git, "clone", "--no-checkout", "--shared", str(source_repo), str(source_dir)],
        None,
    )
    require_command_contract(commands, "source-autocrlf", [git, "config", "core.autocrlf", "true"], str(source_dir))
    require_command_contract(commands, "source-checkout", [git, "checkout", "--detach", EXPECTED_SOURCE_COMMIT], str(source_dir))
    require_command_contract(commands, "source-tracked-files", [git, "ls-files", "-z"], str(source_dir))
    require_command_contract(
        commands,
        "patch-source-clone",
        [git, "clone", "--no-checkout", "--shared", str(source_repo), str(patch_source_dir)],
        None,
    )
    require_command_contract(commands, "patch-source-autocrlf", [git, "config", "core.autocrlf", "false"], str(patch_source_dir))
    require_command_contract(commands, "patch-source-checkout", [git, "checkout", "--detach", EXPECTED_SOURCE_COMMIT], str(patch_source_dir))
    require_command_contract(commands, "patch-check", [git, "apply", "--check", str(patch_path)], str(patch_source_dir))
    require_command_contract(commands, "patch-apply", [git, "apply", str(patch_path)], str(patch_source_dir))
    require_command_contract(commands, "patch-source-tracked-files", [git, "ls-files", "-z"], str(patch_source_dir))
    require_command_contract(commands, "source-metadata-remove", ["remove", str(source_dir / ".git")], str(source_dir))
    require_command_contract(commands, "patch-source-metadata-remove", ["remove", str(patch_source_dir / ".git")], str(patch_source_dir))
    require_command_contract(
        commands,
        "meson-setup",
        [
            str(interpreter["path"]),
            str(runtime_entrypoint["path"]),
            "setup",
            str(build_dir),
            "--cross-file",
            str(cross_file["path"]),
            "--default-library",
            "shared",
            "-Diconv=disabled",
            "-Dlua=enabled",
            "-Dvaapi=enabled",
            "-Dvaapi-drm=enabled",
            "-Dlibmpv=true",
            "-Dcplayer=false",
            "-Dmanpage-build=disabled",
        ],
        str(source_dir),
    )
    ninja_build = commands["ninja-build"].get("argv")
    if (
        not isinstance(ninja_build, list)
        or len(ninja_build) != 5
        or ninja_build[:3] != [str(locked_ninja["path"]), "-C", str(build_dir)]
        or not isinstance(ninja_build[3], str)
        or not re.fullmatch(r"-j[1-9][0-9]*", ninja_build[3])
        or ninja_build[4] != "libmpv.so"
    ):
        raise Stage0cApkError("重放命令 ninja-build 的 argv 不符合冻结合同")
    require_command_contract(commands, "ninja-build", None, None)
    require_command_contract(
        commands,
        "ninja-commands",
        [str(locked_ninja["path"]), "-C", str(build_dir), "-t", "commands", "libmpv.so"],
        None,
    )
    recovery_command = verify_operand_map(
        commands,
        run_dir,
        root_repo,
        build_dir,
        prefix,
        str(locked_target_driver["path"]),
    )
    expected_link_commands = {
        "link-replay": replace_link_output(recovery_command, "libmpv.replay.so"),
        "link-driver-plan": replace_link_output(recovery_command, "libmpv.driver-plan.so") + ["-###"],
        "link-trace": replace_link_output(recovery_command, "libmpv.trace.so") + ["-Wl,-t"],
    }
    for name, expected in expected_link_commands.items():
        if not expected or expected[0] != str(locked_target_driver["path"]):
            raise Stage0cApkError(f"重放命令 {name} 未使用锁定 target Clang driver")
        require_command_contract(commands, name, expected, str(build_dir))
    for field, expected_name in (
        ("builtOutput", "libmpv.so"),
        ("replayOutput", "libmpv.replay.so"),
        ("traceOutput", "libmpv.trace.so"),
    ):
        record = replay.get(field)
        expected_path = (build_dir / expected_name).resolve(strict=True)
        if not isinstance(record, dict) or record.get("path") != str(expected_path):
            raise Stage0cApkError(f"重放日志 {field} 未绑定受控 build 目录输出")
        actual = file_record(expected_path)
        if actual != record:
            raise Stage0cApkError(f"重放日志 {field} 输出记录与现场文件不一致")


def verify_replay_command_evidence(
    replay: dict[str, object],
    run_dir: Path,
    toolchain: dict[str, object],
) -> None:
    if set(replay) != EXPECTED_REPLAY_FIELDS:
        raise Stage0cApkError("重放日志顶层字段不符合冻结 schema")
    if replay.get("schemaVersion") != "1" or replay.get("runId") != run_dir.name:
        raise Stage0cApkError("重放日志 schema 或 run ID 不符合冻结合同")
    if replay.get("expectedLibmpvSha256") != EXPECTED_LIBMPV_SHA256:
        raise Stage0cApkError("重放日志 expected libmpv SHA-256 不符合冻结合同")
    if replay.get("sourceCommit") != EXPECTED_SOURCE_COMMIT or replay.get("sourceTree") != EXPECTED_SOURCE_TREE:
        raise Stage0cApkError("重放日志 source commit/tree 不符合冻结合同")
    commands = replay.get("commands")
    if not isinstance(commands, list):
        raise Stage0cApkError("重放日志缺少命令清单")
    names = tuple(record.get("name") for record in commands if isinstance(record, dict))
    if names != EXPECTED_REPLAY_COMMAND_NAMES or len(commands) != len(EXPECTED_REPLAY_COMMAND_NAMES):
        raise Stage0cApkError("重放日志命令名称、顺序或数量不符合冻结合同")
    resolved_run_dir = run_dir.resolve(strict=True)
    command_by_name = {str(record["name"]): record for record in commands if isinstance(record, dict)}
    for record in commands:
        if not isinstance(record, dict) or set(record) != EXPECTED_COMMAND_FIELDS:
            raise Stage0cApkError("重放日志命令记录字段不符合冻结 schema")
        if (
            not isinstance(record["name"], str)
            or not isinstance(record["argv"], list)
            or not all(isinstance(value, str) for value in record["argv"])
            or (record["cwd"] is not None and not isinstance(record["cwd"], str))
            or not isinstance(record["environment"], dict)
        ):
            raise Stage0cApkError("重放日志命令记录字段类型不符合冻结合同")
        exit_code = record.get("exitCode") if isinstance(record, dict) else None
        if type(exit_code) is not int or exit_code != 0:
            raise Stage0cApkError("重放日志存在非零退出码或无效命令记录")
        if record.get("environment") != replay.get("capturedEnvironment"):
            raise Stage0cApkError("重放命令环境与顶层捕获环境不一致")
        name = str(record["name"])
        output_artifact = record.get("outputArtifact")
        if not isinstance(output_artifact, dict) or set(output_artifact) != EXPECTED_OUTPUT_ARTIFACT_FIELDS:
            raise Stage0cApkError(f"重放命令 {name} 缺少输出工件")
        artifact_name = output_artifact.get("artifact")
        if (
            artifact_name != f"{name}.log"
            or not isinstance(artifact_name, str)
            or type(output_artifact.get("byteLength")) is not int
            or not re.fullmatch(r"[0-9A-F]{64}", str(output_artifact.get("sha256")))
        ):
            raise Stage0cApkError(f"重放命令 {name} 的输出工件名称不安全或不匹配")
        artifact_path = (run_dir / artifact_name).resolve(strict=True)
        if artifact_path.parent != resolved_run_dir:
            raise Stage0cApkError(f"重放命令 {name} 的输出工件越出 run 目录")
        actual = file_record(artifact_path)
        if (
            actual.get("byteLength") != output_artifact.get("byteLength")
            or actual.get("sha256") != output_artifact.get("sha256")
        ):
            raise Stage0cApkError(f"重放命令 {name} 的输出工件哈希不一致")
    root_git_head_output = require_command_output(command_by_name, run_dir, "root-git-head", None)
    if not re.fullmatch(r"[0-9a-f]{40}\n", root_git_head_output):
        raise Stage0cApkError("root-git-head 输出不是唯一规范 Git SHA")
    if replay.get("rootGitHead") != root_git_head_output.rstrip("\n"):
        raise Stage0cApkError("重放日志 rootGitHead 未绑定 root-git-head 输出")
    require_command_output(
        command_by_name,
        run_dir,
        "source-origin",
        "https://github.com/mpv-player/mpv.git\n",
    )
    require_command_output(
        command_by_name,
        run_dir,
        "source-tree",
        f"{EXPECTED_SOURCE_TREE}\n",
    )
    verify_replay_command_contract(command_by_name, replay, run_dir, toolchain)


def require_directory_content_equivalence(
    left: dict[str, object],
    right: object,
    label: str,
) -> None:
    if not isinstance(right, dict):
        raise Stage0cApkError(f"{label} 缺少目录记录")
    for key in ("byteLength", "contentSha256", "fileCount", "files"):
        if left.get(key) != right.get(key):
            raise Stage0cApkError(f"{label} 的目录内容不一致：{key}")


def verify_external_meson_origin(
    meson_implementation: dict[str, object],
    materialization: dict[str, object],
    replay: dict[str, object],
    run_dir: Path,
) -> dict[str, object]:
    """从 Stage 0B 锁定 launcher 重建 Python 与原始 Meson 包身份链。"""
    expected_launcher = load_stage0b_expected_toolchain(run_dir)["meson"]
    launcher_path = Path(expected_launcher["path"]).resolve(strict=True)
    launcher_record = file_record(launcher_path)
    if launcher_record.get("sha256") != expected_launcher["sha256"]:
        raise Stage0cApkError("Meson launcher 现场 SHA-256 未匹配 Stage 0B 外生合同")
    launcher_lines = launcher_path.read_text(encoding="utf-8").splitlines()
    if not launcher_lines or not launcher_lines[0].startswith("#!"):
        raise Stage0cApkError("Stage 0B 锁定 Meson launcher 缺少 Python shebang")
    shebang_python_raw = launcher_lines[0].removeprefix("#!")
    shebang_python = Path(shebang_python_raw)
    if not shebang_python.is_absolute():
        raise Stage0cApkError("Stage 0B 锁定 Meson launcher 的 Python shebang 不是绝对路径")
    shebang_python = shebang_python.resolve(strict=True)
    interpreter = meson_implementation.get("pythonInterpreter")
    if not isinstance(interpreter, dict) or set(interpreter) != {
        "byteLength",
        "launcherPath",
        "path",
        "sha256",
    }:
        raise Stage0cApkError("Meson Python interpreter 字段不符合冻结 schema")
    expected_interpreter = file_record(shebang_python)
    if interpreter.get("launcherPath") != shebang_python_raw or interpreter != expected_interpreter | {
        "launcherPath": shebang_python_raw
    }:
        raise Stage0cApkError("Meson launcher shebang 与 Python interpreter 身份链不一致")
    captured_environment = replay.get("capturedEnvironment")
    if not isinstance(captured_environment, dict) or not all(
        isinstance(key, str) and isinstance(value, str) for key, value in captured_environment.items()
    ):
        raise Stage0cApkError("重放日志缺少可用于 Meson 原始包发现的受控环境")
    discovery_environment = {
        key: value
        for key, value in captured_environment.items()
        if key not in {"PYTHONPATH", "STAGE0C_MESON_SITE_PACKAGES"}
    }
    discovery = subprocess.run(
        [
            shebang_python_raw,
            "-c",
            "import mesonbuild, pathlib; print(pathlib.Path(mesonbuild.__file__).resolve())",
        ],
        env=discovery_environment,
        stdout=subprocess.PIPE,
        stderr=subprocess.STDOUT,
        text=True,
        encoding="utf-8",
        errors="replace",
        check=False,
    )
    if discovery.returncode != 0:
        raise Stage0cApkError("锁定 Meson Python 无法在冻结发现环境定位 mesonbuild")
    source_module_init = Path(discovery.stdout.strip()).resolve(strict=True)
    if discovery.stdout != f"{source_module_init}\n" or source_module_init.name != "__init__.py":
        raise Stage0cApkError("锁定 Meson Python 返回的 mesonbuild 路径不规范")
    source_module = source_module_init.parent
    source_distribution = source_module.parent / "meson-1.11.2.dist-info"
    if not source_distribution.is_dir():
        raise Stage0cApkError("锁定 Meson Python 缺少 meson-1.11.2 distribution metadata")
    source_module_record = clean_directory_record(
        source_module,
        "原始 Meson module",
        reject_bytecode=False,
    )
    source_distribution_record = clean_directory_record(
        source_distribution,
        "原始 Meson distribution",
        reject_bytecode=False,
    )
    if materialization.get("pythonPath") != shebang_python_raw:
        raise Stage0cApkError("Meson materialization 未绑定 launcher 的原始 Python shebang")
    require_record_match(source_module_record, materialization.get("sourceModule"), "原始 Meson module")
    require_record_match(
        source_distribution_record,
        materialization.get("sourceDistribution"),
        "原始 Meson distribution",
    )
    return {
        "interpreter": interpreter,
        "sourceDistribution": source_distribution_record,
        "sourceModule": source_module_record,
    }


def verify_clean_meson_implementation(
    toolchain: dict[str, object],
    replay: dict[str, object],
    run_dir: Path,
) -> None:
    meson_implementation = toolchain.get("mesonImplementation")
    if not isinstance(meson_implementation, dict):
        raise Stage0cApkError("工具链锁缺少 Meson 实现闭包")
    materialization = meson_implementation.get("materialization")
    module = meson_implementation.get("module")
    distribution = meson_implementation.get("distribution")
    runtime_module_path = meson_implementation.get("runtimeModulePath")
    if not isinstance(materialization, dict) or not isinstance(module, dict) or not isinstance(distribution, dict):
        raise Stage0cApkError("工具链锁缺少 Meson materialization/module/distribution")
    if not runtime_module_path:
        raise Stage0cApkError("工具链锁缺少 Meson runtime locator")
    external_origin = verify_external_meson_origin(meson_implementation, materialization, replay, run_dir)
    interpreter = external_origin["interpreter"]
    if materialization.get("bytecodeExcluded") is not True:
        raise Stage0cApkError("Meson materialization 未声明 bytecode 排除")
    runtime_entrypoint = meson_implementation.get("runtimeEntrypoint")
    runtime_execution = meson_implementation.get("runtimeExecution")
    if not isinstance(runtime_entrypoint, dict) or not isinstance(runtime_execution, dict):
        raise Stage0cApkError("工具链锁缺少实际 Meson 进程入口或执行记录")
    if runtime_execution.get("entrypoint") != runtime_entrypoint:
        raise Stage0cApkError("实际 Meson 执行入口与唯一 runtime entrypoint 不一致")
    entrypoint_path = runtime_entrypoint.get("path")
    entrypoint_artifact = runtime_entrypoint.get("artifact")
    if not entrypoint_path or not isinstance(entrypoint_artifact, dict):
        raise Stage0cApkError("实际 Meson 进程入口缺少内容寻址记录")
    expected_module_path = Path(str(runtime_entrypoint.get("expectedMesonModule", ""))).resolve(strict=True)
    expected_site_packages = Path(str(runtime_entrypoint.get("expectedSitePackages", ""))).resolve(strict=True)
    runtime_module = Path(str(runtime_module_path)).resolve(strict=True)
    runtime_site_packages = runtime_module.parent
    materialized_module = Path(str(materialization.get("materializedModule", {}).get("path", ""))).resolve(strict=True)
    materialized_site_packages = Path(str(materialization.get("sitePackagesPath", ""))).resolve(strict=True)
    if (
        expected_module_path != runtime_module / "__init__.py"
        or expected_site_packages != runtime_site_packages
        or materialized_module != runtime_module
        or materialized_site_packages != runtime_site_packages
        or Path(str(materialization.get("sitePackages", {}).get("path", ""))).resolve(strict=True)
        != runtime_site_packages
        or Path(str(meson_implementation.get("runtimeSitePackages", {}).get("path", ""))).resolve(strict=True)
        != runtime_site_packages
        or Path(str(meson_implementation.get("runtimePostUseSitePackages", {}).get("path", ""))).resolve(strict=True)
        != runtime_site_packages
    ):
        raise Stage0cApkError("实际 Meson module/site 路径身份链不一致")
    actual_entrypoint = file_record(Path(str(entrypoint_path)))
    if (
        actual_entrypoint.get("byteLength") != entrypoint_artifact.get("byteLength")
        or actual_entrypoint.get("sha256") != entrypoint_artifact.get("sha256")
    ):
        raise Stage0cApkError("实际 Meson 进程入口与内容寻址工件不一致")
    execution_report = runtime_execution.get("report")
    execution_environment = runtime_execution.get("environment")
    if (
        runtime_execution.get("status") != "PASS"
        or not isinstance(execution_report, dict)
        or not isinstance(execution_environment, dict)
    ):
        raise Stage0cApkError("实际 Meson 进程执行记录未通过")
    if execution_report.get("entrypoint") != entrypoint_path:
        raise Stage0cApkError("实际 Meson 进程报告的入口不一致")
    if execution_report.get("mesonModule") != runtime_entrypoint.get("expectedMesonModule"):
        raise Stage0cApkError("实际 Meson 进程报告的 module 不一致")
    if (
        execution_report.get("pythonPath") != runtime_entrypoint.get("expectedSitePackages")
        or execution_report.get("pythonPathExpected") != runtime_entrypoint.get("expectedSitePackages")
        or execution_report.get("pythonDontWriteBytecode") is not True
        or execution_report.get("pythonNoUserSite") is not True
    ):
        raise Stage0cApkError("实际 Meson 进程没有使用受控 Python 隔离环境")
    if (
        execution_environment.get("PYTHONPATH") != execution_report.get("pythonPath")
        or execution_environment.get("STAGE0C_MESON_SITE_PACKAGES")
        != execution_report.get("pythonPathExpected")
        or (execution_environment.get("PYTHONDONTWRITEBYTECODE") == "1")
        != execution_report.get("pythonDontWriteBytecode")
        or (execution_environment.get("PYTHONNOUSERSITE") == "1")
        != execution_report.get("pythonNoUserSite")
    ):
        raise Stage0cApkError("实际 Meson 进程 marker 与捕获环境不一致")
    for key in ("preUseBytecodeCheck",):
        check = materialization.get(key)
        if not isinstance(check, dict) or check.get("status") != "PASS" or check.get("bytecodeFileCount") != 0:
            raise Stage0cApkError(f"Meson materialization {key} 未通过")
    for key in ("runtimePreUseBytecodeCheck", "runtimePostUseBytecodeCheck"):
        check = meson_implementation.get(key)
        if not isinstance(check, dict) or check.get("status") != "PASS" or check.get("bytecodeFileCount") != 0:
            raise Stage0cApkError(f"Meson runtime {key} 未通过")
    runtime_module_record = clean_directory_record(runtime_module, "实际 Meson module")
    require_directory_content_equivalence(
        external_origin["sourceModule"],
        materialization.get("materializedModule"),
        "原始到 materialized Meson module",
    )
    require_record_match(runtime_module_record, module, "实际 Meson module")
    require_record_match(runtime_module_record, materialization.get("materializedModule"), "materialized Meson module")
    require_record_match(runtime_module_record, meson_implementation.get("runtimePostUseModule"), "构建后 Meson module")
    runtime_distribution = clean_directory_record(
        runtime_site_packages / "meson-1.11.2.dist-info",
        "实际 Meson distribution",
    )
    require_directory_content_equivalence(
        external_origin["sourceDistribution"],
        materialization.get("distribution"),
        "原始到 materialized Meson distribution",
    )
    require_record_match(runtime_distribution, distribution, "实际 Meson distribution")
    require_record_match(runtime_distribution, materialization.get("distribution"), "materialized Meson distribution")
    runtime_site_packages = clean_directory_record(
        runtime_site_packages,
        "实际 Meson site-packages",
    )
    require_record_match(runtime_site_packages, materialization.get("sitePackages"), "materialized Meson site-packages")
    require_record_match(runtime_site_packages, meson_implementation.get("runtimeSitePackages"), "运行前 Meson site-packages")
    require_record_match(runtime_site_packages, meson_implementation.get("runtimePostUseSitePackages"), "运行后 Meson site-packages")
    setup_records = [record for record in replay.get("commands", []) if record.get("name") == "meson-setup"]
    if len(setup_records) != 1:
        raise Stage0cApkError("重放日志没有唯一 meson-setup 命令记录")
    setup_record = setup_records[0]
    expected_argv_prefix = [str(interpreter["path"]), str(entrypoint_path), "setup"]
    if setup_record.get("argv", [])[:3] != expected_argv_prefix:
        raise Stage0cApkError("meson-setup 实际 argv 未绑定受控 Python 与入口")
    if setup_record.get("environment") != execution_environment:
        raise Stage0cApkError("meson-setup 实际环境与进程执行记录不一致")
    if replay.get("capturedEnvironment") != execution_environment:
        raise Stage0cApkError("重放日志顶层环境与 Meson 实际环境不一致")
    setup_log_artifact = setup_record.get("outputArtifact")
    if not isinstance(setup_log_artifact, dict) or not setup_log_artifact.get("artifact"):
        raise Stage0cApkError("meson-setup 缺少输出日志工件")
    setup_log_path = run_dir / str(setup_log_artifact["artifact"])
    actual_setup_log = file_record(setup_log_path)
    if (
        actual_setup_log.get("byteLength") != setup_log_artifact.get("byteLength")
        or actual_setup_log.get("sha256") != setup_log_artifact.get("sha256")
    ):
        raise Stage0cApkError("meson-setup 输出日志内容寻址不一致")
    marker = "STAGE0C_MESON_RUNTIME="
    reports = [
        json.loads(line.removeprefix(marker))
        for line in setup_log_path.read_text(encoding="utf-8").splitlines()
        if line.startswith(marker)
    ]
    if reports != [execution_report]:
        raise Stage0cApkError("meson-setup 输出日志与实际进程报告不一致")


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root-repo", type=Path, required=True)
    parser.add_argument("--run-id", required=True)
    return parser.parse_args()


def require_recovered_source_to_binary(run_dir: Path, summary: dict[str, object]) -> dict[str, object]:
    expected_status = "RECOVERED_HISTORICAL_BUILD_REPLAY: PROVEN"
    if summary.get("sourceToBinaryBinding") != expected_status:
        raise Stage0cApkError("受控 run 未证明 recovered historical source 到 binary")
    artifact_names = {
        "driverPlanOperandMap": "mpv-driver-plan-operand-map.json",
        "linkReplayLog": "mpv-link-replay-log.json",
        "linkTrace": "mpv-resolved-link-trace.json",
        "objectDigests": "mpv-object-digests.json",
        "operandMap": "mpv-link-operand-map.json",
        "sourceMaterialization": "mpv-source-materialization.json",
        "stage0bContract": "stage0b-contract.json",
        "toolSourceSnapshot": "tool-source-snapshot.json",
        "toolchainLock": "toolchain-lock.json",
    }
    artifact_records = {name: file_record(run_dir / filename) for name, filename in artifact_names.items()}
    if artifact_records["toolSourceSnapshot"] != verify_tool_source_snapshot(run_dir):
        raise Stage0cApkError("工具源码快照清单记录不一致")
    artifact_records["summary"] = file_record(run_dir / "stage0c-run-summary.json")
    summary_artifacts = summary.get("artifacts")
    if not isinstance(summary_artifacts, dict):
        raise Stage0cApkError("run summary 缺少 artifacts")
    for name, record in artifact_records.items():
        if name == "summary":
            continue
        referenced = summary_artifacts.get(name)
        if not isinstance(referenced, dict) or referenced.get("sha256") != record["sha256"]:
            raise Stage0cApkError(f"run summary 未内容寻址绑定 {name}")
    objects = json.loads((run_dir / artifact_names["objectDigests"]).read_text(encoding="utf-8"))
    trace = json.loads((run_dir / artifact_names["linkTrace"]).read_text(encoding="utf-8"))
    driver = json.loads((run_dir / artifact_names["driverPlanOperandMap"]).read_text(encoding="utf-8"))
    replay = json.loads((run_dir / artifact_names["linkReplayLog"]).read_text(encoding="utf-8"))
    materialization = json.loads(
        (run_dir / artifact_names["sourceMaterialization"]).read_text(encoding="utf-8")
    )
    contract = json.loads((run_dir / artifact_names["stage0bContract"]).read_text(encoding="utf-8"))
    toolchain = json.loads((run_dir / artifact_names["toolchainLock"]).read_text(encoding="utf-8"))
    verify_replay_command_evidence(replay, run_dir, toolchain)
    if summary.get("rootGitHead") != replay.get("rootGitHead"):
        raise Stage0cApkError("run summary 与受控 root-git-head 命令结果不一致")
    if objects.get("objectCount") != 225 or objects.get("objectMismatchCount") != 0:
        raise Stage0cApkError("对象摘要未证明 225 个 clean object 一致")
    if trace.get("declaredInputFailures") or trace.get("declaredInputsMissingFromEvidence"):
        raise Stage0cApkError("链接输入清单存在失败或缺失证据")
    if trace.get("unaccountedTraceInputs") or trace.get("unaccountedDriverInputs"):
        raise Stage0cApkError("链接实际输入没有被声明来源或 clean object 完整解释")
    if not driver.get("operands") or not driver.get("resolvedInputs"):
        raise Stage0cApkError("链接驱动计划没有完整 operand 解析")
    if replay.get("replayOutput", {}).get("sha256") != EXPECTED_LIBMPV_SHA256:
        raise Stage0cApkError("历史链接重放输出不是目标 D06")
    if replay.get("traceOutput", {}).get("sha256") != EXPECTED_LIBMPV_SHA256:
        raise Stage0cApkError("历史链接 trace 输出不是目标 D06")
    if materialization.get("sourceFileCount") != 920:
        raise Stage0cApkError("最终 materialized source 文件清单不完整")
    if contract.get("status") != "PASS" or toolchain.get("status") != "PASS":
        raise Stage0cApkError("Stage 0B 合同或工具链锁定未通过")
    verify_clean_meson_implementation(toolchain, replay, run_dir)
    target_driver = next(
        (record for record in toolchain.get("records", []) if record.get("name") == "targetClangDriver"),
        None,
    )
    if not isinstance(target_driver, dict) or not target_driver.get("expectedSha256"):
        raise Stage0cApkError("工具链锁未固定 target Clang driver hash")
    expected_lld = next(
        (record for record in toolchain.get("records", []) if record.get("name") == "ldLld"),
        None,
    )
    linker_executable = driver.get("linkerExecutable")
    if not isinstance(expected_lld, dict) or not isinstance(linker_executable, dict):
        raise Stage0cApkError("工具链锁或 driver plan 缺少 ld.lld 记录")
    for key in ("byteLength", "path", "sha256"):
        if linker_executable.get(key) != expected_lld.get(key):
            raise Stage0cApkError(f"driver plan ld.lld 与工具链锁不一致：{key}")
    if linker_executable.get("status") != "PASS" or linker_executable.get("index") != 0:
        raise Stage0cApkError("driver plan ld.lld 闭合状态不通过")
    return artifact_records


def main() -> int:
    args = parse_args()
    root_repo = args.root_repo.resolve(strict=True)
    run_dir = root_repo / "docs/provenance/timeline-v2-stage0c/runs" / args.run_id
    summary_path = run_dir / "stage0c-run-summary.json"
    summary = json.loads(summary_path.read_text(encoding="utf-8"))
    source_run_evidence = require_recovered_source_to_binary(run_dir, summary)

    external_libmpv = root_repo / "github/mpv-android/app/src/main/jniLibs/x86_64/libmpv.so"
    candidate_apk = (
        root_repo
        / "github/mpv-android/app/build/delivery"
        / "redroid-player-v1.9-candidate-universal-debug-2FCA6ADF.apk"
    )
    external_record = file_record(external_libmpv)
    apk_record = file_record(candidate_apk)
    with zipfile.ZipFile(candidate_apk) as archive:
        entry_info = archive.getinfo(APK_ENTRY)
        entry_bytes = archive.read(APK_ENTRY)
    entry_sha256 = sha256_bytes(entry_bytes)
    if external_record["sha256"] != EXPECTED_LIBMPV_SHA256:
        raise Stage0cApkError("当前外部 libmpv.so 与目标 D06 不一致")
    if apk_record["sha256"] != EXPECTED_APK_SHA256:
        raise Stage0cApkError("当前 Candidate APK 与目标 APK SHA-256 不一致")
    if entry_sha256 != EXPECTED_LIBMPV_SHA256:
        raise Stage0cApkError("APK 中 libmpv.so 与目标 D06 不一致")
    if entry_bytes != external_libmpv.read_bytes():
        raise Stage0cApkError("APK 中 libmpv.so 与当前外部 libmpv.so 逐字节不一致")

    result = {
        "apk": apk_record,
        "apkEntry": {
            "byteLength": entry_info.file_size,
            "compressedByteLength": entry_info.compress_size,
            "compression": entry_info.compress_type,
            "crc32": f"{entry_info.CRC:08X}",
            "path": APK_ENTRY,
            "sha256": entry_sha256,
        },
        "apkEntryMatchesExternalLibmpv": True,
        "binaryToApkBinding": "PROVEN",
        "canonicalizer": canonicalizer_record(),
        "expectedApkSha256": EXPECTED_APK_SHA256,
        "expectedLibmpvSha256": EXPECTED_LIBMPV_SHA256,
        "externalLibmpv": external_record,
        "firstPartySettledSeamImplementation": "NOT_IMPLEMENTED",
        "libmpvApiApplicabilityToSettledDesign": "INCONCLUSIVE",
        "libmpvSourceBinaryProvenance": summary["sourceToBinaryBinding"],
        "rootGitHead": summary["rootGitHead"],
        "runId": args.run_id,
        "schemaVersion": "1",
        "sourceRunEvidence": source_run_evidence,
    }
    output = run_dir / "apk-binding-verification.json"
    write_jcs_json(output, result)
    print(json.dumps(result, ensure_ascii=False, sort_keys=True))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
