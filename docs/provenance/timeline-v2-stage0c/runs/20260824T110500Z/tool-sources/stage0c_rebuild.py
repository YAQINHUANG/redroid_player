#!/usr/bin/env python3
"""受控重建实际 libmpv，并生成可独立复算的阶段 0C 来源链工件。"""

from __future__ import annotations

import argparse
import datetime as dt
import hashlib
import json
import os
from pathlib import Path
import re
import shlex
import shutil
import subprocess
import sys
import tempfile
from typing import Any

from stage0c_common import canonical_json_bytes, canonicalizer_record


EXPECTED_SOURCE_COMMIT = "e5486b96d7d06dd148337899bfdc46bf25101663"
EXPECTED_SOURCE_TREE = "0fc89b7685fea3e7cf492824c34fa707a045991c"
EXPECTED_LIBMPV_SHA256 = "D06B50B33123E64C54F4190A97EF34E6B24BE2E029383D4AA11595AACEBAB30D"
EXPECTED_OBJECT_COUNT = 225
EXPECTED_SOURCE_FILE_COUNT = 920
EXPECTED_NDK_REVISION = "29.0.14206865"
EXPECTED_TARGET_CLANG_DRIVER_SHA256 = "8E6BBC63416F9A71EF17934AFDB2FA51DB8CEAC26C0F824AF2B3C53792223233"
SOURCE_DATE_EPOCH = "1784042205"
ANSI_ESCAPE = re.compile(r"\x1b\[[0-?]*[ -/]*[@-~]")
LINKER_NO_INPUT_FLAGS = {
    "--allow-shlib-undefined",
    "--as-needed",
    "--eh-frame-hdr",
    "--end-group",
    "--hash-style=gnu",
    "--icf=safe",
    "--no-rosegment",
    "--start-group",
    "-Bsymbolic",
    "-export-dynamic",
    "-O1",
    "-shared",
}
LINKER_FILE_OPTIONS = {
    "-T",
    "--dynamic-list",
    "--just-symbols",
    "--retain-symbols-file",
    "--script",
    "--version-script",
}
LF_BASE_ALLOWLIST = {
    "TOOLS/docutils-wrapper.py",
    "TOOLS/dylib_unhell.py",
    "TOOLS/file2string.py",
    "TOOLS/gen-fluent-glyphs.py",
    "TOOLS/gen-interface-changes.py",
    "TOOLS/gen-mpv-desktop.py",
    "TOOLS/macos-sdk-version.py",
    "TOOLS/macos-swift-lib-directory.py",
    "TOOLS/matroska.py",
    "TOOLS/osxbundle.py",
    "TOOLS/stats-conv.py",
    "ci/lint-commit-msg.py",
}
LF_PATCHED_ALLOWLIST = {
    "video/out/hwdec/dmabuf_interop_gl.c",
    "video/out/hwdec/hwdec_vaapi.c",
    "video/out/opengl/context_android.c",
}
TOOL_SOURCE_FILENAMES = {
    "apkVerifier": "stage0c_verify_apk.py",
    "common": "stage0c_common.py",
    "finalizer": "stage0c_finalize_evidence.py",
    "rebuildRunner": "stage0c_rebuild.py",
}


class Stage0cError(RuntimeError):
    """表示当前受控运行未能满足证据合同。"""


def sha256_bytes(value: bytes) -> str:
    return hashlib.sha256(value).hexdigest().upper()


def sha256_file(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        for block in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(block)
    return digest.hexdigest().upper()


def file_record(path: Path) -> dict[str, Any]:
    resolved = path.resolve(strict=True)
    return {
        "byteLength": resolved.stat().st_size,
        "path": str(resolved),
        "sha256": sha256_file(resolved),
    }


def write_json(path: Path, value: Any) -> dict[str, Any]:
    encoded = canonical_json_bytes(value)
    path.write_bytes(encoded)
    return {
        "artifact": path.name,
        "byteLength": len(encoded),
        "sha256": sha256_bytes(encoded),
    }


def write_text(path: Path, value: str) -> dict[str, Any]:
    encoded = value.encode("utf-8")
    path.write_bytes(encoded)
    return {
        "artifact": path.name,
        "byteLength": len(encoded),
        "sha256": sha256_bytes(encoded),
    }


def snapshot_tool_sources(stage0c: Path, run_dir: Path) -> dict[str, Any]:
    """将本次运行实际使用的四个证据工具内容寻址并封存在 run 内。"""
    snapshot_dir = run_dir / "tool-sources"
    snapshot_dir.mkdir()
    artifacts: dict[str, dict[str, Any]] = {}
    for name, filename in TOOL_SOURCE_FILENAMES.items():
        source_path = (stage0c / filename).resolve(strict=True)
        if source_path.parent != stage0c.resolve(strict=True):
            raise Stage0cError(f"工具源码不在受控目录内：{filename}")
        destination = snapshot_dir / filename
        shutil.copyfile(source_path, destination)
        record = file_record(destination)
        artifacts[name] = {
            "artifact": destination.relative_to(run_dir).as_posix(),
            "byteLength": record["byteLength"],
            "sha256": record["sha256"],
        }
    return write_json(
        run_dir / "tool-source-snapshot.json",
        {
            "artifacts": artifacts,
            "canonicalizer": canonicalizer_record(),
            "schemaVersion": "1",
        },
    )


def require_tool_sources_unchanged(stage0c: Path, run_dir: Path) -> None:
    """拒绝运行期间源码漂移导致的“快照与实际执行不同”。"""
    snapshot = json.loads((run_dir / "tool-source-snapshot.json").read_text(encoding="utf-8"))
    artifacts = snapshot.get("artifacts")
    if not isinstance(artifacts, dict):
        raise Stage0cError("工具源码快照缺少 artifacts")
    for name, filename in TOOL_SOURCE_FILENAMES.items():
        expected = artifacts.get(name)
        if not isinstance(expected, dict):
            raise Stage0cError(f"工具源码快照缺少 {name}")
        source_record = file_record(stage0c / filename)
        snapshot_record = file_record(run_dir / "tool-sources" / filename)
        for key in ("byteLength", "sha256"):
            if source_record[key] != expected.get(key) or snapshot_record[key] != expected.get(key):
                raise Stage0cError(f"运行期间工具源码发生漂移：{name}")


def run_command(
    argv: list[str],
    *,
    cwd: Path | None = None,
    env: dict[str, str] | None = None,
) -> dict[str, Any]:
    result = subprocess.run(
        argv,
        cwd=str(cwd) if cwd else None,
        env=env,
        stdout=subprocess.PIPE,
        stderr=subprocess.STDOUT,
        text=True,
        encoding="utf-8",
        errors="replace",
        check=False,
    )
    return {
        "argv": argv,
        "cwd": str(cwd) if cwd else None,
        "exitCode": result.returncode,
        "output": result.stdout,
    }


def require_success(result: dict[str, Any], label: str) -> None:
    if result["exitCode"] != 0:
        raise Stage0cError(f"{label} 退出码为 {result['exitCode']}")


def last_link_command(ninja_output: str) -> str:
    lines = [line.strip() for line in ninja_output.splitlines() if line.strip()]
    for line in reversed(lines):
        if " -o libmpv.so " in line and "libmpv.so.p/" in line:
            return line
    raise Stage0cError("ninja -t commands 未返回 libmpv.so 链接命令")


def replace_output_argument(command: list[str], output_name: str) -> list[str]:
    copied = list(command)
    for index in range(len(copied) - 1):
        if copied[index] == "-o" and copied[index + 1] == "libmpv.so":
            copied[index + 1] = output_name
            return copied
    raise Stage0cError("链接命令缺少 -o libmpv.so")


def bind_target_driver(command: list[str], target_driver: str) -> list[str]:
    if not command or command[0] != "x86_64-linux-android23-clang":
        raise Stage0cError("历史链接命令未使用预期 target Clang driver 名称")
    bound = list(command)
    bound[0] = target_driver
    return bound


def parse_trace_paths(trace_output: str, build_dir: Path) -> list[Path]:
    paths: set[Path] = set()
    for raw_line in trace_output.splitlines():
        line = ANSI_ESCAPE.sub("", raw_line).strip()
        candidates = [line]
        if ": " in line:
            candidates.append(line.rsplit(": ", 1)[-1])
        for candidate in candidates:
            archive_index = candidate.find("(")
            if archive_index > 0:
                candidate = candidate[:archive_index]
            path = Path(candidate)
            if not path.is_absolute():
                path = build_dir / path
            if path.is_file():
                paths.add(path.resolve())
                break
    return sorted(paths, key=lambda value: str(value))


def parse_driver_plan_inputs(
    driver_output: str,
    build_dir: Path,
    expected_linker: dict[str, Any],
) -> tuple[dict[str, Any], list[dict[str, Any]], list[dict[str, Any]]]:
    linker_lines = [line.strip() for line in driver_output.splitlines() if "ld.lld" in line]
    if len(linker_lines) != 1:
        raise Stage0cError("链接驱动计划未返回唯一的 ld.lld argv")
    argv = shlex.split(linker_lines[0])
    if not argv or not argv[0].endswith("/ld.lld"):
        raise Stage0cError("链接驱动计划 ld.lld argv 格式不受支持")
    linker_path = Path(argv[0]).resolve(strict=True)
    linker_record = file_record(linker_path)
    expected_path = Path(str(expected_linker["path"])).resolve(strict=True)
    if linker_path != expected_path:
        raise Stage0cError("链接驱动计划实际 ld.lld 不等于锁定 NDK linker")
    if linker_record["sha256"] != expected_linker["sha256"]:
        raise Stage0cError("链接驱动计划 ld.lld SHA-256 不等于工具链锁")
    linker_record.update({"index": 0, "status": "PASS"})
    search_directories = []
    operands = []
    resolved_inputs = []
    argument_options = {"-m", "-o", "-rpath", "-soname", "-z"}
    index = 1
    while index < len(argv):
        operand = argv[index]
        if operand == "-L":
            if index + 1 >= len(argv):
                raise Stage0cError("链接驱动计划 -L 缺少目录")
            directory = Path(argv[index + 1]).resolve(strict=True)
            if not directory.is_dir():
                raise Stage0cError("链接驱动计划 -L 目录不存在")
            search_directories.append(directory)
            operands.append({"index": index, "kind": "search-directory", "operand": operand, "value": str(directory)})
            index += 2
            continue
        if operand.startswith("-L"):
            directory = Path(operand.removeprefix("-L")).resolve(strict=True)
            if not directory.is_dir():
                raise Stage0cError("链接驱动计划 -L 目录不存在")
            search_directories.append(directory)
            operands.append({"index": index, "kind": "search-directory", "operand": operand, "value": str(directory)})
            index += 1
            continue
        if operand in argument_options:
            if index + 1 >= len(argv):
                raise Stage0cError(f"链接驱动计划 {operand} 缺少值")
            operands.append(
                {"index": index, "kind": "option-with-value", "operand": operand, "value": argv[index + 1]}
            )
            index += 2
            continue
        file_option = None
        file_value = None
        if operand in LINKER_FILE_OPTIONS:
            if index + 1 >= len(argv):
                raise Stage0cError(f"链接驱动计划 {operand} 缺少文件输入")
            file_option = operand
            file_value = argv[index + 1]
        elif operand.startswith("-T") and operand != "-T":
            file_option = "-T"
            file_value = operand.removeprefix("-T")
        else:
            for option in sorted((value for value in LINKER_FILE_OPTIONS if value.startswith("--")), key=len, reverse=True):
                prefix = f"{option}="
                if operand.startswith(prefix):
                    file_option = option
                    file_value = operand.removeprefix(prefix)
                    break
        if file_option is not None:
            if not file_value:
                raise Stage0cError(f"链接驱动计划 {file_option} 的文件输入为空")
            file_path = Path(file_value)
            if not file_path.is_absolute():
                file_path = build_dir / file_path
            if not file_path.is_file():
                raise Stage0cError(f"链接驱动计划 {file_option} 的文件输入不可解析：{file_value}")
            record = file_record(file_path)
            operands.append(
                {
                    "index": index,
                    "kind": "file-option",
                    "operand": operand,
                    "option": file_option,
                    "resolved": [record],
                }
            )
            resolved_inputs.append(record)
            index += 2 if operand == file_option else 1
            continue
        if operand.startswith("@"):
            response_path = Path(operand.removeprefix("@"))
            if not response_path.is_absolute():
                response_path = build_dir / response_path
            if not response_path.is_file():
                raise Stage0cError(f"链接驱动计划 response file 不可解析：{operand}")
            raise Stage0cError("链接驱动计划出现 response file，当前证据合同未实现递归输入解析")
        if operand.startswith("-l") and operand != "-l":
            name = operand.removeprefix("-l")
            candidate_names = [name] if name.startswith(":") else [f"lib{name}.so", f"lib{name}.a"]
            if name.startswith(":"):
                candidate_names = [name.removeprefix(":")]
            resolved = None
            for directory in search_directories:
                for candidate_name in candidate_names:
                    candidate = directory / candidate_name
                    if candidate.is_file():
                        resolved = candidate
                        break
                if resolved is not None:
                    break
            if resolved is None:
                raise Stage0cError(f"链接驱动计划库 operand 无法解析：{operand}")
            record = file_record(resolved)
            operands.append(
                {
                    "index": index,
                    "kind": "library-search",
                    "operand": operand,
                    "resolved": [record],
                    "searchDirectories": [str(directory) for directory in search_directories],
                }
            )
            resolved_inputs.append(record)
            index += 1
            continue
        if operand in LINKER_NO_INPUT_FLAGS:
            operands.append({"index": index, "kind": "flag", "operand": operand})
            index += 1
            continue
        if operand.startswith("-"):
            raise Stage0cError(f"链接驱动计划出现未声明的 flag operand：{operand}")
        candidate = Path(operand)
        if not candidate.is_absolute():
            candidate = build_dir / candidate
        if not candidate.is_file():
            raise Stage0cError(f"链接驱动计划存在未解析的非 flag operand：{operand}")
        record = file_record(candidate)
        operands.append({"index": index, "kind": "direct-file", "operand": operand, "resolved": [record]})
        resolved_inputs.append(record)
        index += 1
    if not resolved_inputs:
        raise Stage0cError("链接驱动计划未解析到任何实际输入")
    return linker_record, operands, resolved_inputs


def resolve_manifest_input(entry: dict[str, Any], root_repo: Path, ndk: Path) -> Path:
    logical_path = str(entry["logicalPath"])
    if logical_path.startswith("ndk/"):
        locator = str(entry["artifactLocator"])
        marker = f"android-ndk://{EXPECTED_NDK_REVISION}/"
        if not locator.startswith(marker):
            raise Stage0cError(f"NDK locator 格式不受支持：{locator}")
        return ndk / locator.removeprefix(marker)
    return root_repo / str(entry["artifactLocator"])


def verify_declared_link_inputs(
    manifest_path: Path,
    root_repo: Path,
    ndk: Path,
) -> list[dict[str, Any]]:
    manifest = json.loads(manifest_path.read_text(encoding="utf-8"))
    records: list[dict[str, Any]] = []
    for entry in manifest["inputs"]:
        resolved = resolve_manifest_input(entry, root_repo, ndk)
        record: dict[str, Any] = {
            "expectedByteLength": entry["byteLength"],
            "expectedSha256": entry["sha256"],
            "logicalPath": entry["logicalPath"],
            "resolvedPath": str(resolved),
        }
        if not resolved.is_file():
            record["status"] = "MISSING"
        else:
            actual = file_record(resolved)
            record.update(
                {
                    "actualByteLength": actual["byteLength"],
                    "actualSha256": actual["sha256"],
                    "status": "PASS"
                    if actual["byteLength"] == entry["byteLength"]
                    and actual["sha256"] == entry["sha256"]
                    else "MISMATCH",
                }
            )
        records.append(record)
    return records


def operand_record(
    index: int,
    operand: str,
    build_dir: Path,
    traced: list[dict[str, Any]],
    forced_resolution: dict[str, Path],
) -> dict[str, Any]:
    record: dict[str, Any] = {"index": index, "operand": operand}
    if operand.endswith(".o"):
        resolved = (build_dir / operand).resolve()
        record["kind"] = "object"
        record["resolved"] = [file_record(resolved)]
        return record
    if operand.startswith("/") and Path(operand).is_file():
        record["kind"] = "explicit-file"
        record["resolved"] = [file_record(Path(operand))]
        return record
    if operand.startswith("-l") and len(operand) > 2:
        if operand in forced_resolution:
            record["kind"] = "library-search"
            record["resolved"] = [file_record(forced_resolution[operand])]
            record["status"] = "PASS"
            return record
        library_name = f"lib{operand[2:]}.so"
        archive_name = f"lib{operand[2:]}.a"
        resolved = [
            value
            for value in traced
            if Path(value["path"]).name in {library_name, archive_name}
        ]
        record["kind"] = "library-search"
        record["resolved"] = resolved
        record["status"] = "PASS" if resolved else "TRACE_NOT_FOUND"
        return record
    record["kind"] = "flag"
    record["resolved"] = []
    return record


def replacement_link_command(
    command: list[str],
    manifest_path: Path,
    root_repo: Path,
    prefix: Path,
    ndk: Path,
) -> tuple[list[str], dict[str, Path]]:
    manifest = json.loads(manifest_path.read_text(encoding="utf-8"))
    replacements: dict[str, str] = {}
    for entry in manifest["inputs"]:
        logical_path = str(entry["logicalPath"])
        if logical_path.startswith("ndk/"):
            continue
        current_operand = str(prefix / "usr" / "local" / "lib" / Path(logical_path).name)
        if current_operand in replacements:
            raise Stage0cError(f"历史链接输入 basename 冲突：{current_operand}")
        if command.count(current_operand) != 1:
            raise Stage0cError(f"历史链接输入未唯一出现：{current_operand}")
        replacements[current_operand] = str(resolve_manifest_input(entry, root_repo, ndk))
    rewritten = [replacements.get(operand, operand) for operand in command]
    atomic_path = (
        ndk
        / "toolchains/llvm/prebuilt/linux-x86_64/lib/clang/21/lib/linux/x86_64/libatomic.a"
    )
    forced_resolution = {"-latomic": atomic_path}
    return rewritten, forced_resolution


def normalize_ndk_alias(value: str, ndk: Path) -> str:
    alias = "/home/huang/build/mpv-android/buildscripts/sdk/android-ndk-r29"
    return value.replace(str(ndk), alias)


def selected_environment(prefix: Path, ndk: Path) -> dict[str, str]:
    toolchain_bin = ndk / "toolchains" / "llvm" / "prebuilt" / "linux-x86_64" / "bin"
    meson_bin = "/home/huang/mesonvenv/bin"
    environment = os.environ.copy()
    for key in (
        "CC",
        "CXX",
        "CPATH",
        "LIBRARY_PATH",
        "C_INCLUDE_PATH",
        "CPLUS_INCLUDE_PATH",
        "PKG_CONFIG_PATH",
        "PYTHONHOME",
        "PYTHONPATH",
        "PYTHONUSERBASE",
    ):
        environment.pop(key, None)
    environment.update(
        {
            "AR": "llvm-ar",
            "LDFLAGS": "-Wl,-O1,--icf=safe -Wl,-z,max-page-size=16384",
            "PATH": f"{toolchain_bin}:{meson_bin}:/usr/bin:/bin",
            "PYTHONDONTWRITEBYTECODE": "1",
            "PYTHONNOUSERSITE": "1",
            "PKG_CONFIG_LIBDIR": str(prefix / "lib" / "pkgconfig"),
            "PKG_CONFIG_SYSROOT_DIR": str(prefix),
            "RANLIB": "llvm-ranlib",
            "SOURCE_DATE_EPOCH": SOURCE_DATE_EPOCH,
            "TZ": "Asia/Shanghai",
        }
    )
    return environment


def captured_environment(environment: dict[str, str]) -> dict[str, str]:
    keys = (
        "AR",
        "LDFLAGS",
        "PATH",
        "PKG_CONFIG_LIBDIR",
        "PKG_CONFIG_SYSROOT_DIR",
        "PYTHONDONTWRITEBYTECODE",
        "PYTHONNOUSERSITE",
        "PYTHONPATH",
        "STAGE0C_MESON_SITE_PACKAGES",
        "RANLIB",
        "SOURCE_DATE_EPOCH",
        "TZ",
    )
    return {key: environment[key] for key in keys}


def materialize_meson_runtime_entrypoint(
    run_dir: Path,
    meson_materialization: dict[str, Any],
) -> dict[str, Any]:
    entrypoint = run_dir / "meson-runtime-entry.py"
    source = """import json\nimport os\nimport pathlib\nimport site\nimport sys\nimport mesonbuild\nfrom mesonbuild.mesonmain import main\nprint(\"STAGE0C_MESON_RUNTIME=\" + json.dumps({\"entrypoint\": str(pathlib.Path(__file__).resolve()), \"mesonModule\": str(pathlib.Path(mesonbuild.__file__).resolve()), \"pythonDontWriteBytecode\": sys.dont_write_bytecode, \"pythonNoUserSite\": not site.ENABLE_USER_SITE, \"pythonPath\": os.environ.get(\"PYTHONPATH\"), \"pythonPathExpected\": os.environ.get(\"STAGE0C_MESON_SITE_PACKAGES\")}, sort_keys=True))\nsys.exit(main())\n"""
    artifact = write_text(entrypoint, source)
    expected_site = str(Path(str(meson_materialization["sitePackagesPath"])).resolve(strict=True))
    return {
        "artifact": artifact,
        "expectedMesonModule": str(
            Path(str(meson_materialization["materializedModule"]["path"])) / "__init__.py"
        ),
        "expectedSitePackages": expected_site,
        "path": str(entrypoint.resolve(strict=True)),
    }


def verify_meson_runtime_execution(
    setup_result: dict[str, Any],
    runtime_entrypoint: dict[str, Any],
    environment: dict[str, str],
) -> dict[str, Any]:
    marker = "STAGE0C_MESON_RUNTIME="
    reports = [
        json.loads(line.removeprefix(marker))
        for line in setup_result["output"].splitlines()
        if line.startswith(marker)
    ]
    if len(reports) != 1:
        raise Stage0cError("meson setup 未返回唯一 runtime module 报告")
    report = reports[0]
    expected_entrypoint = runtime_entrypoint["path"]
    expected_module = str(Path(str(runtime_entrypoint["expectedMesonModule"])).resolve(strict=True))
    expected_site = runtime_entrypoint["expectedSitePackages"]
    if report.get("entrypoint") != expected_entrypoint:
        raise Stage0cError("meson setup runtime entrypoint 与内容寻址工件不一致")
    if report.get("mesonModule") != expected_module:
        raise Stage0cError("meson setup 实际 mesonbuild 模块不是 clean materialized package")
    if report.get("pythonPath") != expected_site or report.get("pythonPathExpected") != expected_site:
        raise Stage0cError("meson setup 的 PYTHONPATH 不等于受控 clean site-packages")
    if report.get("pythonDontWriteBytecode") is not True or report.get("pythonNoUserSite") is not True:
        raise Stage0cError("meson setup 未启用 Python bytecode/user-site 隔离")
    expected_environment = captured_environment(environment)
    if (
        expected_environment["PYTHONPATH"] != expected_site
        or expected_environment["STAGE0C_MESON_SITE_PACKAGES"] != expected_site
        or expected_environment["PYTHONDONTWRITEBYTECODE"] != "1"
        or expected_environment["PYTHONNOUSERSITE"] != "1"
    ):
        raise Stage0cError("受控环境中的 Python 隔离字段与 runtime entrypoint 不一致")
    if (
        report["pythonPath"] != expected_environment["PYTHONPATH"]
        or report["pythonPathExpected"] != expected_environment["STAGE0C_MESON_SITE_PACKAGES"]
        or report["pythonDontWriteBytecode"]
        != (expected_environment["PYTHONDONTWRITEBYTECODE"] == "1")
        or report["pythonNoUserSite"]
        != (expected_environment["PYTHONNOUSERSITE"] == "1")
    ):
        raise Stage0cError("meson setup runtime marker 与捕获环境不一致")
    return {
        "entrypoint": runtime_entrypoint,
        "environment": expected_environment,
        "report": report,
        "status": "PASS",
    }


def relative_file_records(root: Path, relative_paths: list[str]) -> list[dict[str, Any]]:
    records = []
    for relative_path in relative_paths:
        path = root / relative_path
        if not path.is_file():
            raise Stage0cError(f"source tracked 文件缺失：{relative_path}")
        records.append(
            {
                "byteLength": path.stat().st_size,
                "relativePath": relative_path,
                "sha256": sha256_file(path),
            }
        )
    return records


def require_hash(record: dict[str, Any], expected: str, label: str) -> None:
    if record["sha256"] != expected:
        raise Stage0cError(f"{label} SHA-256 不匹配")


def validate_stage0b_contract(
    stage0b: Path,
    patch_path: Path,
    link_manifest_path: Path,
    historical_link_path: Path,
) -> dict[str, Any]:
    build_manifest_path = stage0b / "mpv-build-manifest.json"
    patch_set_path = stage0b / "mpv-patch-set.json"
    build_manifest = json.loads(build_manifest_path.read_text(encoding="utf-8"))
    patch_set = json.loads(patch_set_path.read_text(encoding="utf-8"))
    records = {
        "buildManifest": file_record(build_manifest_path),
        "historicalLinkCommand": file_record(historical_link_path),
        "linkInputManifest": file_record(link_manifest_path),
        "patch": file_record(patch_path),
        "patchSet": file_record(patch_set_path),
    }
    require_hash(records["patchSet"], build_manifest["source"]["patchSetSha256"], "patch set")
    require_hash(records["linkInputManifest"], build_manifest["dependencies"]["linkInputManifestSha256"], "链接输入清单")
    require_hash(
        records["historicalLinkCommand"],
        build_manifest["buildGraph"]["historicalLinkCommandArtifactSha256"],
        "历史链接命令工件",
    )
    if sha256_bytes(historical_link_path.read_bytes().rstrip(b"\n")) != build_manifest["buildGraph"]["historicalLinkCommandSha256"]:
        raise Stage0cError("历史链接命令原始 SHA-256 不匹配")
    if build_manifest["source"]["commit"] != EXPECTED_SOURCE_COMMIT:
        raise Stage0cError("阶段 0B build manifest source commit 不匹配")
    if build_manifest["source"]["commitTree"] != EXPECTED_SOURCE_TREE:
        raise Stage0cError("阶段 0B build manifest source tree 不匹配")
    if build_manifest["outputs"]["externalLibmpvSha256"] != EXPECTED_LIBMPV_SHA256:
        raise Stage0cError("阶段 0B build manifest 输出 hash 不匹配")
    if len(patch_set["patches"]) != 1:
        raise Stage0cError("阶段 0B patch set 数量不受支持")
    patch_entry = patch_set["patches"][0]
    if patch_entry["sha256"] != records["patch"]["sha256"]:
        raise Stage0cError("patch set 未绑定当前 raw patch")
    return {
        "artifacts": records,
        "expectedLibmpvSha256": EXPECTED_LIBMPV_SHA256,
        "sourceCommit": EXPECTED_SOURCE_COMMIT,
        "sourceTree": EXPECTED_SOURCE_TREE,
        "status": "PASS",
    }


def directory_content_record(root: Path) -> dict[str, Any]:
    resolved = root.resolve(strict=True)
    files = []
    for path in sorted(resolved.rglob("*"), key=lambda value: value.as_posix()):
        if not path.is_file() or "__pycache__" in path.parts or path.suffix == ".pyc":
            continue
        relative_path = path.relative_to(resolved).as_posix()
        files.append(
            {
                "byteLength": path.stat().st_size,
                "relativePath": relative_path,
                "sha256": sha256_file(path),
            }
        )
    if not files:
        raise Stage0cError(f"工具实现目录为空：{resolved}")
    return {
        "byteLength": sum(record["byteLength"] for record in files),
        "contentSha256": sha256_bytes(canonical_json_bytes(files)),
        "fileCount": len(files),
        "files": files,
        "path": str(resolved),
    }


def assert_no_loadable_bytecode(root: Path, label: str) -> dict[str, Any]:
    resolved = root.resolve(strict=True)
    bytecode_paths = sorted(
        (
            path
            for path in resolved.rglob("*")
            if path.suffix == ".pyc" or "__pycache__" in path.parts
        ),
        key=lambda value: value.as_posix(),
    )
    if bytecode_paths:
        examples = ", ".join(str(path) for path in bytecode_paths[:3])
        raise Stage0cError(f"{label} 含可加载 Python bytecode：{examples}")
    return {
        "bytecodeFileCount": 0,
        "path": str(resolved),
        "status": "PASS",
    }


def materialize_clean_meson_implementation(
    temporary_root: Path, environment: dict[str, str]
) -> dict[str, Any]:
    meson_launcher = Path(shutil.which("meson", path=environment["PATH"]) or "")
    if not meson_launcher.is_file():
        raise Stage0cError("无法定位锁定 Meson launcher")
    shebang = meson_launcher.read_text(encoding="utf-8").splitlines()[0]
    if not shebang.startswith("#!"):
        raise Stage0cError("Meson launcher 缺少 Python shebang")
    meson_python = Path(shebang.removeprefix("#!"))
    if not meson_python.is_file():
        raise Stage0cError("Meson launcher 指向的 Python 不存在")
    discovery_environment = dict(environment)
    discovery_environment.pop("PYTHONPATH", None)
    source_module = run_command(
        [str(meson_python), "-c", "import mesonbuild, pathlib; print(pathlib.Path(mesonbuild.__file__).resolve())"],
        env=discovery_environment,
    )
    require_success(source_module, "Meson source package 路径读取")
    source_init = Path(source_module["output"].strip()).resolve(strict=True)
    source_package = source_init.parent
    source_distribution = source_package.parent / "meson-1.11.2.dist-info"
    if not source_distribution.is_dir():
        raise Stage0cError("缺少 Meson source distribution metadata")
    destination_site = temporary_root / "meson-site-packages"

    def ignore_bytecode(directory: str, names: list[str]) -> set[str]:
        ignored = {name for name in names if name == "__pycache__" or name.endswith(".pyc")}
        return ignored

    shutil.copytree(source_package, destination_site / "mesonbuild", ignore=ignore_bytecode)
    shutil.copytree(source_distribution, destination_site / source_distribution.name, ignore=ignore_bytecode)
    pre_use_bytecode_check = assert_no_loadable_bytecode(destination_site, "clean Meson copy")
    source_record = directory_content_record(source_package)
    materialized_record = directory_content_record(destination_site / "mesonbuild")
    if source_record["contentSha256"] != materialized_record["contentSha256"]:
        raise Stage0cError("clean Meson copy 与 source package 内容不一致")
    return {
        "bytecodeExcluded": True,
        "distribution": directory_content_record(destination_site / source_distribution.name),
        "materializedModule": materialized_record,
        "preUseBytecodeCheck": pre_use_bytecode_check,
        "pythonPath": str(meson_python),
        "sitePackages": directory_content_record(destination_site),
        "sourceModule": source_record,
        "sitePackagesPath": str(destination_site),
    }


def toolchain_lock(
    build_manifest: dict[str, Any],
    prefix: Path,
    ndk: Path,
    environment: dict[str, str],
    meson_materialization: dict[str, Any],
) -> dict[str, Any]:
    toolchain = build_manifest["toolchain"]
    toolchain_bin = ndk / "toolchains/llvm/prebuilt/linux-x86_64/bin"
    searched = {
        "git": shutil.which("git", path=environment["PATH"]),
        "meson": shutil.which("meson", path=environment["PATH"]),
        "ninja": shutil.which("ninja", path=environment["PATH"]),
        "pkgConfig": shutil.which("pkg-config", path=environment["PATH"]),
    }
    expected = {
        "clang": (toolchain_bin / "clang", toolchain["clang"]["binarySha256"]),
        "targetClangDriver": (
            toolchain_bin / "x86_64-linux-android23-clang",
            EXPECTED_TARGET_CLANG_DRIVER_SHA256,
        ),
        "ldLld": (toolchain_bin / "ld.lld", toolchain["ldLld"]["binarySha256"]),
        "git": (Path(searched["git"] or ""), toolchain["git"]["binarySha256"]),
        "meson": (Path(searched["meson"] or ""), toolchain["meson"]["launcherSha256"]),
        "ninja": (Path(searched["ninja"] or ""), toolchain["ninja"]["binarySha256"]),
        "pkgConfig": (Path(searched["pkgConfig"] or ""), toolchain["pkgConfig"]["binarySha256"]),
        "ndkSourceProperties": (
            ndk / "source.properties",
            toolchain["ndk"]["sourcePropertiesSha256"],
        ),
        "crossFile": (prefix / "crossfile.txt", toolchain["crossFile"]["sha256"]),
    }
    records = []
    for name, (path, expected_hash) in expected.items():
        if not path.is_file():
            raise Stage0cError(f"锁定工具不存在：{name}")
        record = file_record(path)
        record.update({"expectedSha256": expected_hash, "name": name})
        if expected_hash is not None and record["sha256"] != expected_hash:
            raise Stage0cError(f"锁定工具 SHA-256 不匹配：{name}")
        if name in {"clang", "targetClangDriver", "ldLld", "git", "meson", "ninja", "pkgConfig"}:
            version = run_command([str(path), "--version"], env=environment)
            require_success(version, f"工具版本读取：{name}")
            record["versionOutput"] = version["output"]
        records.append(record)
    meson_launcher = Path(searched["meson"] or "").resolve(strict=True)
    shebang = meson_launcher.read_text(encoding="utf-8").splitlines()[0]
    if not shebang.startswith("#!"):
        raise Stage0cError("Meson launcher 缺少 Python shebang")
    meson_python = Path(shebang.removeprefix("#!"))
    if not meson_python.is_file():
        raise Stage0cError("Meson launcher 指向的 Python 不存在")
    meson_python_version = run_command([str(meson_python), "--version"], env=environment)
    require_success(meson_python_version, "Meson Python 版本读取")
    meson_module = run_command(
        [str(meson_python), "-c", "import mesonbuild, pathlib; print(pathlib.Path(mesonbuild.__file__).resolve())"],
        env=environment,
    )
    require_success(meson_module, "Meson 实现路径读取")
    meson_module_init = Path(meson_module["output"].strip()).resolve(strict=True)
    expected_materialized_module = Path(str(meson_materialization["materializedModule"]["path"]))
    if meson_module_init.parent != expected_materialized_module:
        raise Stage0cError("Meson launcher 没有从 clean materialized package 加载实现")
    pre_use_bytecode_check = assert_no_loadable_bytecode(meson_module_init.parent.parent, "实际 Meson site-packages")
    meson_package = directory_content_record(meson_module_init.parent)
    distribution = meson_module_init.parent.parent / "meson-1.11.2.dist-info"
    if not distribution.is_dir():
        raise Stage0cError("缺少锁定 Meson 1.11.2 distribution metadata")
    return {
        "canonicalizer": canonicalizer_record(),
        "mesonImplementation": {
            "distribution": directory_content_record(distribution),
            "materialization": meson_materialization,
            "module": meson_package,
            "runtimeModulePath": str(meson_module_init.parent),
            "runtimePreUseBytecodeCheck": pre_use_bytecode_check,
            "runtimeSitePackages": directory_content_record(meson_module_init.parent.parent),
            "pythonInterpreter": {
                **file_record(meson_python),
                "launcherPath": str(meson_python),
                "versionOutput": meson_python_version["output"],
            },
        },
        "records": records,
        "status": "PASS",
    }


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root-repo", type=Path, required=True)
    parser.add_argument("--run-id", required=True)
    parser.add_argument("--jobs", type=int, default=8)
    return parser.parse_args()


def main() -> int:
    args = parse_args()
    root_repo = args.root_repo.resolve(strict=True)
    stage0b = root_repo / "docs" / "provenance" / "timeline-v2-stage0b"
    stage0c = root_repo / "docs" / "provenance" / "timeline-v2-stage0c"
    run_dir = stage0c / "runs" / args.run_id
    if run_dir.exists():
        raise Stage0cError(f"运行目录已存在：{run_dir}")
    run_dir.mkdir(parents=True)
    tool_source_snapshot_artifact = snapshot_tool_sources(stage0c, run_dir)

    source_repo = root_repo / "github" / "libmpv"
    patch_path = stage0b / "mpv-vaapi-android.patch"
    link_manifest_path = stage0b / "mpv-link-inputs.json"
    historical_link_path = stage0b / "libmpv-historical-link-command.txt"
    buildscripts = Path("/home/huang/build/mpv-android/buildscripts")
    prefix = buildscripts / "prefix" / "x86_64"
    ndk = Path("/home/huang/android-sdk/ndk") / EXPECTED_NDK_REVISION
    temporary_root = Path(tempfile.mkdtemp(prefix="stage0c-mpv-", dir="/home/huang"))
    source_dir = temporary_root / "mpv"
    patch_source_dir = temporary_root / "mpv-patch-lf"
    build_dir = source_dir / "_build_x86_64"
    environment = selected_environment(prefix, ndk)
    audit_time = dt.datetime.now(dt.timezone.utc).astimezone().isoformat(timespec="milliseconds")
    command_records: list[dict[str, Any]] = []

    def record_command(name: str, result: dict[str, Any]) -> dict[str, Any]:
        output_artifact = write_text(run_dir / f"{name}.log", result["output"])
        record = {
            "argv": result["argv"],
            "cwd": result["cwd"],
            "exitCode": result["exitCode"],
            "name": name,
            "outputArtifact": output_artifact,
        }
        record["environment"] = captured_environment(environment)
        command_records.append(record)
        return output_artifact

    def remove_temporary_git_metadata(directory: Path, name: str) -> None:
        git_directory = (directory / ".git").resolve(strict=True)
        temporary_resolved = temporary_root.resolve(strict=True)
        if temporary_resolved not in git_directory.parents:
            raise Stage0cError("拒绝删除临时目录之外的 source Git metadata")
        shutil.rmtree(git_directory)
        record_command(
            name,
            {
                "argv": ["remove", str(git_directory)],
                "cwd": str(directory),
                "exitCode": 0,
                "output": "removed only the temporary source .git directory\n",
            },
        )

    try:
        if not source_repo.is_dir() or not patch_path.is_file() or not link_manifest_path.is_file():
            raise Stage0cError("缺少本次受控重建所需的 source、patch 或输入清单")
        if not prefix.is_dir() or not ndk.is_dir():
            raise Stage0cError("锁定 prefix 或 NDK 不存在")

        stage0b_contract = validate_stage0b_contract(
            stage0b, patch_path, link_manifest_path, historical_link_path
        )
        stage0b_contract_artifact = write_json(run_dir / "stage0b-contract.json", stage0b_contract)
        build_manifest = json.loads((stage0b / "mpv-build-manifest.json").read_text(encoding="utf-8"))
        meson_materialization = materialize_clean_meson_implementation(temporary_root, environment)
        environment["PYTHONPATH"] = meson_materialization["sitePackagesPath"]
        environment["STAGE0C_MESON_SITE_PACKAGES"] = meson_materialization["sitePackagesPath"]
        meson_runtime_entrypoint = materialize_meson_runtime_entrypoint(
            run_dir,
            meson_materialization,
        )
        locked_toolchain = toolchain_lock(
            build_manifest,
            prefix,
            ndk,
            environment,
            meson_materialization,
        )
        locked_tools = {record["name"]: str(record["path"]) for record in locked_toolchain["records"]}
        git_executable = locked_tools["git"]
        ninja_executable = locked_tools["ninja"]
        target_driver_executable = locked_tools["targetClangDriver"]

        root_head = run_command([git_executable, "-C", str(root_repo), "rev-parse", "HEAD"], env=environment)
        record_command("root-git-head", root_head)
        require_success(root_head, "root HEAD 读取")
        source_origin = run_command([git_executable, "-C", str(source_repo), "remote", "get-url", "origin"], env=environment)
        record_command("source-origin", source_origin)
        require_success(source_origin, "source origin 读取")
        if source_origin["output"].strip() != "https://github.com/mpv-player/mpv.git":
            raise Stage0cError("libmpv origin 不是锁定的官方仓库")
        source_tree = run_command(
            [git_executable, "-C", str(source_repo), "rev-parse", f"{EXPECTED_SOURCE_COMMIT}^{{tree}}"],
            env=environment,
        )
        record_command("source-tree", source_tree)
        require_success(source_tree, "source tree 读取")
        if source_tree["output"].strip() != EXPECTED_SOURCE_TREE:
            raise Stage0cError("libmpv source tree 与锁定值不一致")

        source_clone = run_command(
            [git_executable, "clone", "--no-checkout", "--shared", str(source_repo), str(source_dir)],
            env=environment,
        )
        record_command("source-clone", source_clone)
        require_success(source_clone, "source clone")
        autocrlf = run_command([git_executable, "config", "core.autocrlf", "true"], cwd=source_dir, env=environment)
        record_command("source-autocrlf", autocrlf)
        require_success(autocrlf, "source autocrlf 配置")
        source_checkout = run_command(
            [git_executable, "checkout", "--detach", EXPECTED_SOURCE_COMMIT], cwd=source_dir, env=environment
        )
        record_command("source-checkout", source_checkout)
        require_success(source_checkout, "source checkout")
        source_tracked = run_command([git_executable, "ls-files", "-z"], cwd=source_dir, env=environment)
        record_command("source-tracked-files", source_tracked)
        require_success(source_tracked, "source tracked 文件读取")
        source_all_relative_paths = [path for path in source_tracked["output"].split("\0") if path]
        excluded_non_build_metadata = set(
            build_manifest["source"]["sourceMaterialization"]["missingNonBuildMetadata"]
        )
        observed_non_build_metadata = set(source_all_relative_paths) & excluded_non_build_metadata
        if observed_non_build_metadata != excluded_non_build_metadata:
            raise Stage0cError("Stage 0B non-build metadata 排除清单与 clean source 不一致")
        source_relative_paths = [
            path for path in source_all_relative_paths if path not in excluded_non_build_metadata
        ]
        if len(source_relative_paths) != EXPECTED_SOURCE_FILE_COUNT:
            raise Stage0cError(f"source tracked 文件数量为 {len(source_relative_paths)}，预期 {EXPECTED_SOURCE_FILE_COUNT}")
        source_initial_records = relative_file_records(source_dir, source_relative_paths)
        patch_source_clone = run_command(
            [git_executable, "clone", "--no-checkout", "--shared", str(source_repo), str(patch_source_dir)],
            env=environment,
        )
        record_command("patch-source-clone", patch_source_clone)
        require_success(patch_source_clone, "patch source clone")
        patch_source_autocrlf = run_command(
            [git_executable, "config", "core.autocrlf", "false"], cwd=patch_source_dir, env=environment
        )
        record_command("patch-source-autocrlf", patch_source_autocrlf)
        require_success(patch_source_autocrlf, "patch source autocrlf 配置")
        patch_source_checkout = run_command(
            [git_executable, "checkout", "--detach", EXPECTED_SOURCE_COMMIT], cwd=patch_source_dir, env=environment
        )
        record_command("patch-source-checkout", patch_source_checkout)
        require_success(patch_source_checkout, "patch source checkout")
        patch_check = run_command(
            [git_executable, "apply", "--check", str(patch_path)], cwd=patch_source_dir, env=environment
        )
        record_command("patch-check", patch_check)
        require_success(patch_check, "patch check")
        patch_apply = run_command(
            [git_executable, "apply", str(patch_path)], cwd=patch_source_dir, env=environment
        )
        record_command("patch-apply", patch_apply)
        require_success(patch_apply, "patch apply")
        patch_tracked = run_command([git_executable, "ls-files", "-z"], cwd=patch_source_dir, env=environment)
        record_command("patch-source-tracked-files", patch_tracked)
        require_success(patch_tracked, "patch source tracked 文件读取")
        patch_all_relative_paths = [path for path in patch_tracked["output"].split("\0") if path]
        if patch_all_relative_paths != source_all_relative_paths:
            raise Stage0cError("clean source 与 patch source tracked 文件清单不一致")
        patch_source_records = relative_file_records(patch_source_dir, source_relative_paths)
        overlay_operations = []
        for relative_path in sorted(LF_BASE_ALLOWLIST):
            source_file = source_dir / relative_path
            lf_file = patch_source_dir / relative_path
            if not source_file.is_file() or not lf_file.is_file():
                raise Stage0cError(f"LF base allowlist 文件缺失：{relative_path}")
            source_before = sha256_file(source_file)
            patch_source_sha256 = sha256_file(lf_file)
            shutil.copy2(lf_file, source_file)
            source_after = sha256_file(source_file)
            if source_after != patch_source_sha256:
                raise Stage0cError(f"LF base overlay 结果不匹配：{relative_path}")
            overlay_operations.append(
                {
                    "kind": "base-lf-overlay",
                    "relativePath": relative_path,
                    "sourceAfterSha256": source_after,
                    "sourceBeforeSha256": source_before,
                    "sourcePatchSha256": patch_source_sha256,
                }
            )
        for relative_path in ["meson.build", *sorted(LF_PATCHED_ALLOWLIST)]:
            source_file = source_dir / relative_path
            patched_file = patch_source_dir / relative_path
            if not source_file.is_file() or not patched_file.is_file():
                raise Stage0cError(f"patch materialization 文件缺失：{relative_path}")
            source_before = sha256_file(source_file)
            patch_source_sha256 = sha256_file(patched_file)
            if relative_path == "meson.build":
                lf_data = patched_file.read_bytes()
                if b"\r\n" in lf_data:
                    raise Stage0cError("LF patch source 的 meson.build 含意外 CRLF")
                source_file.write_bytes(lf_data.replace(b"\n", b"\r\n"))
            else:
                shutil.copy2(patched_file, source_file)
            source_after = sha256_file(source_file)
            expected_after = (
                sha256_bytes(patched_file.read_bytes().replace(b"\n", b"\r\n"))
                if relative_path == "meson.build"
                else patch_source_sha256
            )
            if source_after != expected_after:
                raise Stage0cError(f"patch overlay 结果不匹配：{relative_path}")
            overlay_operations.append(
                {
                    "kind": "patch-crlf-overlay" if relative_path == "meson.build" else "patch-lf-overlay",
                    "relativePath": relative_path,
                    "sourceAfterSha256": source_after,
                    "sourceBeforeSha256": source_before,
                    "sourcePatchSha256": patch_source_sha256,
                }
            )
        source_final_records = relative_file_records(source_dir, source_relative_paths)
        source_materialization_artifact = write_json(
            run_dir / "mpv-source-materialization.json",
            {
                "baseSourceFiles": source_initial_records,
                "canonicalizer": canonicalizer_record(),
                "excludedNonBuildMetadata": sorted(excluded_non_build_metadata),
                "finalMaterializedSourceFiles": source_final_records,
                "overlayOperations": overlay_operations,
                "patchAppliedSourceFiles": patch_source_records,
                "patchSha256": sha256_file(patch_path),
                "runId": args.run_id,
                "schemaVersion": "1",
                "sourceCommit": EXPECTED_SOURCE_COMMIT,
                "sourceFileCount": len(source_relative_paths),
                "sourceTree": EXPECTED_SOURCE_TREE,
                "totalTrackedSourceFileCount": len(source_all_relative_paths),
            },
        )
        remove_temporary_git_metadata(source_dir, "source-metadata-remove")
        remove_temporary_git_metadata(patch_source_dir, "patch-source-metadata-remove")

        meson_setup = run_command(
            [
                locked_toolchain["mesonImplementation"]["pythonInterpreter"]["path"],
                meson_runtime_entrypoint["path"],
                "setup",
                str(build_dir),
                "--cross-file",
                str(prefix / "crossfile.txt"),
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
            cwd=source_dir,
            env=environment,
        )
        record_command("meson-setup", meson_setup)
        require_success(meson_setup, "meson setup")
        meson_runtime_execution = verify_meson_runtime_execution(
            meson_setup,
            meson_runtime_entrypoint,
            environment,
        )
        locked_toolchain["mesonImplementation"]["runtimeEntrypoint"] = meson_runtime_entrypoint
        locked_toolchain["mesonImplementation"]["runtimeExecution"] = meson_runtime_execution

        ninja_build = run_command(
            [ninja_executable, "-C", str(build_dir), f"-j{args.jobs}", "libmpv.so"], env=environment
        )
        record_command("ninja-build", ninja_build)
        require_success(ninja_build, "ninja build")

        command_listing = run_command(
            [ninja_executable, "-C", str(build_dir), "-t", "commands", "libmpv.so"], env=environment
        )
        record_command("ninja-commands", command_listing)
        require_success(command_listing, "ninja commands")
        link_command_text = last_link_command(command_listing["output"])
        link_command_artifact = write_text(run_dir / "stage0c-link-command.txt", link_command_text + "\n")
        link_command_sha256 = sha256_bytes(link_command_text.encode("utf-8"))
        historical_link_command = historical_link_path.read_text(encoding="utf-8").rstrip("\n")
        historical_link_match = link_command_text == historical_link_command
        historical_link_semantic_match = (
            normalize_ndk_alias(link_command_text, ndk)
            == normalize_ndk_alias(historical_link_command, ndk)
        )

        generated_link_args = shlex.split(link_command_text)
        historical_link_args = shlex.split(historical_link_command)
        generated_object_operands = [
            value for value in generated_link_args if value.startswith("libmpv.so.p/") and value.endswith(".o")
        ]
        object_operands = [
            value for value in historical_link_args if value.startswith("libmpv.so.p/") and value.endswith(".o")
        ]
        if generated_object_operands != object_operands:
            raise Stage0cError("当前构建与历史链接命令的对象顺序不一致")
        if len(object_operands) != EXPECTED_OBJECT_COUNT:
            raise Stage0cError(f"链接命令对象数量为 {len(object_operands)}，预期 {EXPECTED_OBJECT_COUNT}")
        object_records = []
        historical_object_directory = (
            root_repo / "recovery/wsl_backup/buildscripts/deps/mpv/_build_x86_64/libmpv.so.p"
        )
        for index, operand in enumerate(object_operands):
            record = file_record(build_dir / operand)
            historical_object = historical_object_directory / Path(operand).name
            if not historical_object.is_file():
                raise Stage0cError(f"缺少对应的历史对象：{historical_object}")
            record.update(
                {
                    "historicalSha256": sha256_file(historical_object),
                    "index": index,
                    "matchesHistorical": sha256_file(historical_object) == record["sha256"],
                    "operand": operand,
                }
            )
            object_records.append(record)
        if len({record["path"] for record in object_records}) != EXPECTED_OBJECT_COUNT:
            raise Stage0cError("链接对象路径存在重复")
        object_mismatches = [record["operand"] for record in object_records if not record["matchesHistorical"]]

        built_output = file_record(build_dir / "libmpv.so")
        historical_link_artifact = write_text(
            run_dir / "stage0c-historical-link-command.txt", historical_link_command + "\n"
        )
        translated_link_args, forced_resolution = replacement_link_command(
            historical_link_args, link_manifest_path, root_repo, prefix, ndk
        )
        translated_link_args = bind_target_driver(translated_link_args, target_driver_executable)
        translated_link_artifact = write_text(
            run_dir / "stage0c-recovery-link-command.txt", shlex.join(translated_link_args) + "\n"
        )
        replay_args = replace_output_argument(translated_link_args, "libmpv.replay.so")
        replay = run_command(replay_args, cwd=build_dir, env=environment)
        replay_log_artifact = record_command("link-replay", replay)
        require_success(replay, "精确链接重放")
        replay_output = file_record(build_dir / "libmpv.replay.so")

        driver_plan_args = replace_output_argument(translated_link_args, "libmpv.driver-plan.so") + ["-###"]
        driver_plan = run_command(driver_plan_args, cwd=build_dir, env=environment)
        driver_plan_log_artifact = record_command("link-driver-plan", driver_plan)
        require_success(driver_plan, "链接驱动计划")
        locked_lld = next(
            (record for record in locked_toolchain["records"] if record["name"] == "ldLld"),
            None,
        )
        if not isinstance(locked_lld, dict):
            raise Stage0cError("工具链锁缺少 ld.lld record")
        driver_linker, driver_operands, driver_resolved_inputs = parse_driver_plan_inputs(
            driver_plan["output"], build_dir, locked_lld
        )
        driver_operand_artifact = write_json(
            run_dir / "mpv-driver-plan-operand-map.json",
            {
                "argvTokenCount": len(shlex.split(next(
                    line.strip() for line in driver_plan["output"].splitlines() if "ld.lld" in line
                ))),
                "driverPlanArtifact": driver_plan_log_artifact,
                "linkerExecutable": driver_linker,
                "operands": driver_operands,
                "resolvedInputs": driver_resolved_inputs,
                "runId": args.run_id,
                "schemaVersion": "1",
            },
        )

        trace_args = replace_output_argument(translated_link_args, "libmpv.trace.so") + ["-Wl,-t"]
        trace = run_command(trace_args, cwd=build_dir, env=environment)
        trace_log_artifact = record_command("link-trace", trace)
        require_success(trace, "链接 trace")
        trace_output = file_record(build_dir / "libmpv.trace.so")
        trace_paths = parse_trace_paths(trace["output"], build_dir)
        if not trace_paths:
            raise Stage0cError("链接器 -t 输出未解析到任何实际输入文件")
        trace_records = [file_record(path) for path in trace_paths]

        declared_inputs = verify_declared_link_inputs(link_manifest_path, root_repo, ndk)
        input_failures = [record for record in declared_inputs if record["status"] != "PASS"]
        traced_hashes = {record["sha256"] for record in trace_records}
        driver_resolved_hashes = {record["sha256"] for record in driver_resolved_inputs}
        operands = [
            operand_record(index, operand, build_dir, trace_records, forced_resolution)
            for index, operand in enumerate(replay_args[1:], start=1)
        ]
        unresolved_library_operands = [
            record["operand"]
            for record in operands
            if record.get("kind") == "library-search" and record.get("status") != "PASS"
        ]
        operand_hashes = {
            resolved["sha256"]
            for record in operands
            for resolved in record.get("resolved", [])
        }
        declared_hashes = {record["actualSha256"] for record in declared_inputs}
        object_hashes = {record["sha256"] for record in object_records}
        unaccounted_trace_inputs = [
            record
            for record in trace_records
            if record["sha256"] not in declared_hashes | object_hashes | driver_resolved_hashes
        ]
        if unaccounted_trace_inputs:
            raise Stage0cError("链接 trace 存在未声明且未由 clean object 解释的输入")
        unaccounted_driver_inputs = [
            record
            for record in driver_resolved_inputs
            if record["sha256"] not in declared_hashes | object_hashes
        ]
        if unaccounted_driver_inputs:
            raise Stage0cError("链接驱动隐式输入未由输入清单声明")
        missing_from_evidence = [
            record["logicalPath"]
            for record in declared_inputs
            if record.get("actualSha256") not in traced_hashes | operand_hashes | driver_resolved_hashes
        ]
        recovered_historical_build_replay = (
            replay_output["sha256"] == EXPECTED_LIBMPV_SHA256
            and trace_output["sha256"] == EXPECTED_LIBMPV_SHA256
            and not object_mismatches
            and not input_failures
            and not missing_from_evidence
            and not unaccounted_trace_inputs
            and not unaccounted_driver_inputs
            and not unresolved_library_operands
            and driver_linker["status"] == "PASS"
            and stage0b_contract["status"] == "PASS"
            and locked_toolchain["status"] == "PASS"
        )

        runtime_meson_root = Path(
            str(locked_toolchain["mesonImplementation"]["runtimeModulePath"])
        ).parent
        post_use_bytecode_check = assert_no_loadable_bytecode(
            runtime_meson_root,
            "实际 Meson site-packages（构建后）",
        )
        post_use_module = directory_content_record(
            Path(str(locked_toolchain["mesonImplementation"]["runtimeModulePath"]))
        )
        if post_use_module["contentSha256"] != locked_toolchain["mesonImplementation"]["module"]["contentSha256"]:
            raise Stage0cError("实际 Meson package 在构建期间发生内容漂移")
        locked_toolchain["mesonImplementation"]["runtimePostUseBytecodeCheck"] = post_use_bytecode_check
        locked_toolchain["mesonImplementation"]["runtimePostUseModule"] = post_use_module
        locked_toolchain["mesonImplementation"]["runtimePostUseSitePackages"] = directory_content_record(
            runtime_meson_root
        )
        toolchain_lock_artifact = write_json(run_dir / "toolchain-lock.json", locked_toolchain)
        require_tool_sources_unchanged(stage0c, run_dir)

        object_artifact = write_json(
            run_dir / "mpv-object-digests.json",
            {
                "digestAlgorithm": "SHA-256",
                "generatedLinkCommandArtifact": link_command_artifact,
                "linkCommandArtifact": historical_link_artifact,
                "objectCount": len(object_records),
                "objectMismatchCount": len(object_mismatches),
                "objectMismatches": object_mismatches,
                "objects": object_records,
                "runId": args.run_id,
                "schemaVersion": "1",
            },
        )
        operand_artifact = write_json(
            run_dir / "mpv-link-operand-map.json",
            {
                "generatedLinkCommandArtifact": link_command_artifact,
                "historicalLinkCommandArtifact": historical_link_artifact,
                "recoveryLinkCommandArtifact": translated_link_artifact,
                "operands": operands,
                "runId": args.run_id,
                "schemaVersion": "1",
                "unresolvedLibraryOperands": unresolved_library_operands,
            },
        )
        trace_json_artifact = write_json(
            run_dir / "mpv-resolved-link-trace.json",
            {
                "declaredInputs": declared_inputs,
                "declaredInputFailures": [record["logicalPath"] for record in input_failures],
                "declaredInputsMissingFromEvidence": missing_from_evidence,
                "driverPlanArtifact": driver_plan_log_artifact,
                "driverPlanOperandMapArtifact": driver_operand_artifact,
                "driverPlanOperands": driver_operands,
                "driverResolvedInputs": driver_resolved_inputs,
                "linkTraceArtifact": trace_log_artifact,
                "runId": args.run_id,
                "schemaVersion": "1",
                "traceInputs": trace_records,
                "unaccountedDriverInputs": unaccounted_driver_inputs,
                "unaccountedTraceInputs": unaccounted_trace_inputs,
            },
        )
        replay_json_artifact = write_json(
            run_dir / "mpv-link-replay-log.json",
            {
                "auditTime": audit_time,
                "buildDirectory": str(build_dir),
                "builtOutput": built_output,
                "capturedEnvironment": captured_environment(environment),
                "commands": command_records,
                "expectedLibmpvSha256": EXPECTED_LIBMPV_SHA256,
                "generatedLinkCommandArtifact": link_command_artifact,
                "generatedLinkCommandSha256WithoutFinalLf": link_command_sha256,
                "historicalLinkCommandMatch": historical_link_match,
                "historicalLinkCommandSemanticMatch": historical_link_semantic_match,
                "historicalLinkCommandArtifact": historical_link_artifact,
                "recoveryLinkCommandArtifact": translated_link_artifact,
                "driverPlanCommand": driver_plan_args,
                "driverPlanLogArtifact": driver_plan_log_artifact,
                "driverPlanOperandMapArtifact": driver_operand_artifact,
                "replayCommand": replay_args,
                "replayLogArtifact": replay_log_artifact,
                "replayOutput": replay_output,
                "rootGitHead": root_head["output"].strip(),
                "runId": args.run_id,
                "schemaVersion": "1",
                "sourceCommit": EXPECTED_SOURCE_COMMIT,
                "sourceMaterializationArtifact": source_materialization_artifact,
                "sourceTree": EXPECTED_SOURCE_TREE,
                "stage0bContractArtifact": stage0b_contract_artifact,
                "temporaryRoot": str(temporary_root),
                "toolchainLockArtifact": toolchain_lock_artifact,
                "traceCommand": trace_args,
                "traceOutput": trace_output,
            },
        )
        summary = {
            "artifacts": {
                "linkReplayLog": replay_json_artifact,
                "linkTrace": trace_json_artifact,
                "objectDigests": object_artifact,
                "operandMap": operand_artifact,
                "driverPlanOperandMap": driver_operand_artifact,
                "sourceMaterialization": source_materialization_artifact,
                "stage0bContract": stage0b_contract_artifact,
                "toolSourceSnapshot": tool_source_snapshot_artifact,
                "toolchainLock": toolchain_lock_artifact,
            },
            "auditTime": audit_time,
            "actualPackagedNativeApiApplicability": "INCONCLUSIVE",
            "builtOutputMatchesExpected": built_output["sha256"] == EXPECTED_LIBMPV_SHA256,
            "canonicalizer": canonicalizer_record(),
            "firstPartySettledSeamImplementation": "NOT_IMPLEMENTED",
            "historicalLinkCommandMatch": historical_link_match,
            "historicalLinkCommandSemanticMatch": historical_link_semantic_match,
            "historicalReplayContract": "PASS" if recovered_historical_build_replay else "INCONCLUSIVE",
            "inputManifestPreflightPass": not input_failures,
            "linkTraceEvidenceCoveragePass": not missing_from_evidence,
            "libmpvSourceBinaryProvenance": (
                "RECOVERED_HISTORICAL_BUILD_REPLAY: PROVEN"
                if recovered_historical_build_replay
                else "INCONCLUSIVE"
            ),
            "nativeApiProvenance": "INCONCLUSIVE",
            "normalCurrentPrefixRebuild": (
                "BYTE_IDENTICAL" if built_output["sha256"] == EXPECTED_LIBMPV_SHA256 else "NON_IDENTICAL"
            ),
            "recoveredHistoricalBuildReplay": "PROVEN" if recovered_historical_build_replay else "INCONCLUSIVE",
            "replayOutputMatchesExpected": replay_output["sha256"] == EXPECTED_LIBMPV_SHA256,
            "rootGitHead": root_head["output"].strip(),
            "runId": args.run_id,
            "schemaVersion": "1",
            "sourceToBinaryBinding": (
                "RECOVERED_HISTORICAL_BUILD_REPLAY: PROVEN"
                if recovered_historical_build_replay
                else "INCONCLUSIVE"
            ),
            "traceOutputMatchesExpected": trace_output["sha256"] == EXPECTED_LIBMPV_SHA256,
            "unaccountedDriverInputs": unaccounted_driver_inputs,
            "unaccountedTraceInputs": unaccounted_trace_inputs,
            "unresolvedLibraryOperands": unresolved_library_operands,
        }
        write_json(run_dir / "stage0c-run-summary.json", summary)
        print(json.dumps(summary, ensure_ascii=False, sort_keys=True))
        return 0
    except Exception as error:
        write_json(
            run_dir / "stage0c-failure.json",
            {
                "auditTime": audit_time,
                "commands": command_records,
                "error": str(error),
                "runId": args.run_id,
                "schemaVersion": "1",
                "temporaryRoot": str(temporary_root),
            },
        )
        raise


if __name__ == "__main__":
    try:
        raise SystemExit(main())
    except Stage0cError as error:
        print(f"STAGE0C_ERROR: {error}", file=sys.stderr)
        raise SystemExit(1)
