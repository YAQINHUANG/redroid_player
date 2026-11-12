#!/usr/bin/env python3
"""将一次已验证的阶段 0C 重放封装为权威 provenance manifest 与外部 evidence envelope。"""

from __future__ import annotations

import argparse
import datetime as dt
import json
from pathlib import Path
from typing import Any

from stage0c_common import canonicalizer_record, file_record, write_jcs_json
from stage0c_verify_apk import (
    Stage0cApkError,
    verify_clean_meson_implementation,
    verify_replay_command_evidence,
    verify_tool_source_snapshot,
)


EXPECTED_LIBMPV_SHA256 = "D06B50B33123E64C54F4190A97EF34E6B24BE2E029383D4AA11595AACEBAB30D"
EXPECTED_APK_SHA256 = "2FCA6ADFC08FD14993CE596ACD0CDE9743B0DDAC5BAF7360690DB6274E236533"
EXPECTED_SOURCE_COMMIT = "e5486b96d7d06dd148337899bfdc46bf25101663"
EXPECTED_SOURCE_TREE = "0fc89b7685fea3e7cf492824c34fa707a045991c"
EXPECTED_SOURCE_PROVENANCE = "RECOVERED_HISTORICAL_BUILD_REPLAY: PROVEN"


class Stage0cFinalizeError(RuntimeError):
    """表示不能把当前 run 封装为权威来源证据。"""


def read_json(path: Path) -> dict[str, Any]:
    return json.loads(path.read_text(encoding="utf-8"))


def require(condition: bool, message: str) -> None:
    if not condition:
        raise Stage0cFinalizeError(message)


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root-repo", type=Path, required=True)
    parser.add_argument("--run-id", required=True)
    return parser.parse_args()


def require_summary_binding(
    summary: dict[str, Any], artifact_name: str, record: dict[str, object]
) -> None:
    artifacts = summary.get("artifacts")
    require(isinstance(artifacts, dict), "run summary 缺少 artifacts")
    referenced = artifacts.get(artifact_name)
    require(isinstance(referenced, dict), f"run summary 未引用 {artifact_name}")
    require(referenced.get("sha256") == record["sha256"], f"run summary 未绑定 {artifact_name} hash")


def verify_run(run_dir: Path) -> tuple[dict[str, Any], dict[str, dict[str, object]]]:
    filenames = {
        "summary": "stage0c-run-summary.json",
        "driverPlanOperandMap": "mpv-driver-plan-operand-map.json",
        "objectDigests": "mpv-object-digests.json",
        "operandMap": "mpv-link-operand-map.json",
        "linkReplayLog": "mpv-link-replay-log.json",
        "linkTrace": "mpv-resolved-link-trace.json",
        "sourceMaterialization": "mpv-source-materialization.json",
        "stage0bContract": "stage0b-contract.json",
        "toolchainLock": "toolchain-lock.json",
        "apkBinding": "apk-binding-verification.json",
        "toolSourceSnapshot": "tool-source-snapshot.json",
        "rebuildRunner": "tool-sources/stage0c_rebuild.py",
        "apkVerifier": "tool-sources/stage0c_verify_apk.py",
        "finalizer": "tool-sources/stage0c_finalize_evidence.py",
        "common": "tool-sources/stage0c_common.py",
    }
    records = {name: file_record(run_dir / relative_path) for name, relative_path in filenames.items()}
    summary = read_json(run_dir / filenames["summary"])
    require(summary.get("sourceToBinaryBinding") == EXPECTED_SOURCE_PROVENANCE, "source 到 binary 不是 recovered replay PASS")
    require(summary.get("recoveredHistoricalBuildReplay") == "PROVEN", "历史构建重放未通过")
    require(summary.get("normalCurrentPrefixRebuild") == "NON_IDENTICAL", "normal prefix 路径未显式记录为非一致")
    require(summary.get("nativeApiProvenance") == "INCONCLUSIVE", "Native API 适用性被错误升级")
    require(summary.get("actualPackagedNativeApiApplicability") == "INCONCLUSIVE", "实际 API 适用性被错误升级")
    require(summary.get("firstPartySettledSeamImplementation") == "NOT_IMPLEMENTED", "第一方 settled seam 被错误升级")
    for name in (
        "driverPlanOperandMap",
        "objectDigests",
        "operandMap",
        "linkReplayLog",
        "linkTrace",
        "sourceMaterialization",
        "stage0bContract",
        "toolSourceSnapshot",
        "toolchainLock",
    ):
        require_summary_binding(summary, name, records[name])

    objects = read_json(run_dir / filenames["objectDigests"])
    trace = read_json(run_dir / filenames["linkTrace"])
    driver = read_json(run_dir / filenames["driverPlanOperandMap"])
    replay = read_json(run_dir / filenames["linkReplayLog"])
    source = read_json(run_dir / filenames["sourceMaterialization"])
    contract = read_json(run_dir / filenames["stage0bContract"])
    toolchain = read_json(run_dir / filenames["toolchainLock"])
    apk = read_json(run_dir / filenames["apkBinding"])
    try:
        tool_source_snapshot_record = verify_tool_source_snapshot(run_dir)
    except Stage0cApkError as error:
        raise Stage0cFinalizeError(f"工具源码快照重新核验失败：{error}") from error
    require(tool_source_snapshot_record == records["toolSourceSnapshot"], "工具源码快照记录不一致")
    try:
        verify_replay_command_evidence(replay, run_dir, toolchain)
    except Stage0cApkError as error:
        raise Stage0cFinalizeError(f"命令 evidence 重新核验失败：{error}") from error
    require(summary.get("rootGitHead") == replay.get("rootGitHead"), "summary 与受控 root-git-head 结果不一致")
    require(objects.get("objectCount") == 225 and objects.get("objectMismatchCount") == 0, "对象摘要未闭合")
    require(not trace.get("declaredInputFailures"), "声明链接输入有失败")
    require(not trace.get("declaredInputsMissingFromEvidence"), "声明链接输入缺少 evidence")
    require(not trace.get("unaccountedTraceInputs"), "trace 有未解释输入")
    require(not trace.get("unaccountedDriverInputs"), "driver 有未解释输入")
    require(bool(driver.get("operands")), "driver 没有完整 operand 解析")
    require(bool(driver.get("resolvedInputs")), "driver 没有解析实际输入")
    require(replay.get("replayOutput", {}).get("sha256") == EXPECTED_LIBMPV_SHA256, "replay 输出非 D06")
    require(replay.get("traceOutput", {}).get("sha256") == EXPECTED_LIBMPV_SHA256, "trace 输出非 D06")
    require(source.get("sourceCommit") == EXPECTED_SOURCE_COMMIT, "source commit 不匹配")
    require(source.get("sourceTree") == EXPECTED_SOURCE_TREE, "source tree 不匹配")
    require(source.get("sourceFileCount") == 920, "materialized source 清单不完整")
    require(len(source.get("finalMaterializedSourceFiles", [])) == 920, "final source 文件摘要不完整")
    require(contract.get("status") == "PASS", "Stage 0B 合同未通过")
    require(toolchain.get("status") == "PASS", "工具链锁定未通过")
    try:
        verify_clean_meson_implementation(toolchain, replay, run_dir)
    except Stage0cApkError as error:
        raise Stage0cFinalizeError(f"Meson 实现闭包重新核验失败：{error}") from error
    target_driver = next(
        (record for record in toolchain.get("records", []) if record.get("name") == "targetClangDriver"),
        None,
    )
    require(isinstance(target_driver, dict) and bool(target_driver.get("expectedSha256")), "target Clang driver 未锁定")
    expected_lld = next((record for record in toolchain.get("records", []) if record.get("name") == "ldLld"), None)
    linker_executable = driver.get("linkerExecutable")
    require(isinstance(expected_lld, dict), "工具链锁缺少 ld.lld")
    require(isinstance(linker_executable, dict), "driver plan 缺少 ld.lld")
    for key in ("byteLength", "path", "sha256"):
        require(linker_executable.get(key) == expected_lld.get(key), f"driver plan ld.lld 与工具链锁不一致：{key}")
    require(linker_executable.get("status") == "PASS" and linker_executable.get("index") == 0, "driver plan ld.lld 未通过")
    require(apk.get("binaryToApkBinding") == "PROVEN", "D06 到 APK entry 未通过")
    require(apk.get("rootGitHead") == summary.get("rootGitHead"), "APK 与受控 root-git-head 结果不一致")
    require(apk.get("libmpvSourceBinaryProvenance") == EXPECTED_SOURCE_PROVENANCE, "APK 工件未绑定 source replay 结论")
    require(apk.get("libmpvApiApplicabilityToSettledDesign") == "INCONCLUSIVE", "APK API 适用性被错误升级")
    require(apk.get("firstPartySettledSeamImplementation") == "NOT_IMPLEMENTED", "APK settled seam 被错误升级")
    source_evidence = apk.get("sourceRunEvidence")
    require(isinstance(source_evidence, dict), "APK 工件未内容寻址引用 source run")
    for name in (
        "driverPlanOperandMap",
        "objectDigests",
        "operandMap",
        "linkReplayLog",
        "linkTrace",
        "sourceMaterialization",
        "stage0bContract",
        "toolSourceSnapshot",
        "toolchainLock",
    ):
        referenced = source_evidence.get(name)
        require(isinstance(referenced, dict), f"APK 工件缺少 {name} 引用")
        require(referenced.get("sha256") == records[name]["sha256"], f"APK 工件 {name} hash 不匹配")
    summary_record = source_evidence.get("summary")
    require(isinstance(summary_record, dict), "APK 工件缺少 summary 引用")
    require(summary_record.get("sha256") == records["summary"]["sha256"], "APK 工件 summary hash 不匹配")
    return summary, records


def main() -> int:
    args = parse_args()
    root_repo = args.root_repo.resolve(strict=True)
    run_dir = root_repo / "docs/provenance/timeline-v2-stage0c/runs" / args.run_id
    summary, records = verify_run(run_dir)
    stage0b = root_repo / "docs/provenance/timeline-v2-stage0b"
    legacy_manifest = read_json(stage0b / "mpv-provenance-manifest.json")
    apk = read_json(run_dir / "apk-binding-verification.json")
    git_head = summary.get("rootGitHead")
    require(isinstance(git_head, str) and len(git_head) == 40, "缺少受控 root-git-head 结果")
    audit_time = dt.datetime.now(dt.timezone.utc).astimezone().isoformat(timespec="milliseconds")

    recovered_build = {
        "artifacts": {
            name: records[name]
            for name in (
                "driverPlanOperandMap",
                "linkReplayLog",
                "linkTrace",
                "objectDigests",
                "operandMap",
                "sourceMaterialization",
                "stage0bContract",
                "toolSourceSnapshot",
                "toolchainLock",
            )
        },
        "canonicalizer": canonicalizer_record(),
        "expectedLibmpvSha256": EXPECTED_LIBMPV_SHA256,
        "normalCurrentPrefixRebuild": "NON_IDENTICAL",
        "recoveredHistoricalBuildReplay": "PROVEN",
        "rootGitHead": git_head,
        "runId": args.run_id,
        "schemaVersion": "1",
        "sourceCommit": EXPECTED_SOURCE_COMMIT,
        "sourceTree": EXPECTED_SOURCE_TREE,
    }
    recovered_build_record = write_jcs_json(run_dir / "mpv-recovered-build-manifest.json", recovered_build)

    machine_report = {
        "actualPackagedNativeApiApplicability": "INCONCLUSIVE",
        "apkBindingArtifact": records["apkBinding"],
        "auditTime": audit_time,
        "canonicalizer": canonicalizer_record(),
        "evidenceArtifacts": {
            name: records[name]
            for name in (
                "apkBinding",
                "apkVerifier",
                "common",
                "driverPlanOperandMap",
                "finalizer",
                "linkReplayLog",
                "linkTrace",
                "objectDigests",
                "operandMap",
                "rebuildRunner",
                "sourceMaterialization",
                "stage0bContract",
                "summary",
                "toolSourceSnapshot",
                "toolchainLock",
            )
        },
        "firstPartySettledSeamImplementation": "NOT_IMPLEMENTED",
        "libmpvApiApplicabilityToSettledDesign": "INCONCLUSIVE",
        "libmpvSourceBinaryProvenance": EXPECTED_SOURCE_PROVENANCE,
        "normalCurrentPrefixRebuild": "NON_IDENTICAL",
        "recoveredBuildManifest": recovered_build_record,
        "recoveredHistoricalBuildReplay": "PROVEN",
        "rootGitHead": git_head,
        "runId": args.run_id,
        "schemaVersion": "1",
        "verdict": {
            "binaryToApkBinding": "PROVEN",
            "nativeApiProvenance": "INCONCLUSIVE",
            "sourceToBinaryBinding": EXPECTED_SOURCE_PROVENANCE,
        },
    }
    machine_report_record = write_jcs_json(run_dir / "mpv-provenance-machine-verification.json", machine_report)

    provenance_manifest = {
        "abi": "x86_64",
        "apkEntryLibmpvSha256": apk["apkEntry"]["sha256"],
        "apkSha256": apk["apk"]["sha256"],
        "externalLibmpvSha256": apk["externalLibmpv"]["sha256"],
        "hashAlgorithm": "SHA-256",
        "machineVerificationReportArtifact": (
            f"docs/provenance/timeline-v2-stage0c/runs/{args.run_id}/mpv-provenance-machine-verification.json"
        ),
        "machineVerificationReportSha256": machine_report_record["sha256"],
        "mpvClientApiVersion": legacy_manifest["mpvClientApiVersion"],
        "mpvPatchSetArtifact": legacy_manifest["mpvPatchSetArtifact"],
        "mpvPatchSetHash": legacy_manifest["mpvPatchSetHash"],
        "mpvSourceCommit": EXPECTED_SOURCE_COMMIT,
        "mpvSourceRepository": "https://github.com/mpv-player/mpv.git",
        "packagingTransformChain": [
            {
                "apkEntry": apk["apkEntry"]["path"],
                "compressedLength": apk["apkEntry"]["compressedByteLength"],
                "compression": "deflated",
                "crc32": apk["apkEntry"]["crc32"],
                "inputArtifact": "github/mpv-android/app/src/main/jniLibs/x86_64/libmpv.so",
                "inputByteLength": apk["externalLibmpv"]["byteLength"],
                "inputSha256": apk["externalLibmpv"]["sha256"],
                "operation": "APK ZIP compression and byte-preserving extraction",
                "outputByteLength": apk["apkEntry"]["byteLength"],
                "outputSha256": apk["apkEntry"]["sha256"],
                "verificationTool": "Python zipfile",
            }
        ],
        "reproducibleBuildManifestArtifact": (
            f"docs/provenance/timeline-v2-stage0c/runs/{args.run_id}/mpv-recovered-build-manifest.json"
        ),
        "reproducibleBuildManifestHash": recovered_build_record["sha256"],
        "schemaVersion": "1",
    }
    provenance_manifest_record = write_jcs_json(run_dir / "mpv-provenance-manifest.json", provenance_manifest)

    run_context = {
        "apkSha256": apk["apk"]["sha256"],
        "buildVariant": "existing-v1.9-candidate-universal-debug",
        "canonicalizer": canonicalizer_record(),
        "device": "NOT_RUN",
        "requestedMode": "stage0c-provenance-only",
        "rootGitHead": git_head,
        "runId": args.run_id,
        "sample": "NOT_APPLICABLE",
        "schemaVersion": "1",
    }
    run_context_record = write_jcs_json(run_dir / "run-context-identity.json", run_context)
    envelope = {
        "apkSha256": apk["apk"]["sha256"],
        "machineVerificationReportSha256": machine_report_record["sha256"],
        "mpvProvenanceManifestSha256": provenance_manifest_record["sha256"],
        "runContextIdentitySha256": run_context_record["sha256"],
        "schemaVersion": "1",
    }
    envelope_record = write_jcs_json(run_dir / "provenance-evidence-envelope.json", envelope)
    result = {
        "auditTime": audit_time,
        "envelope": envelope_record,
        "machineVerificationReport": machine_report_record,
        "mpvProvenanceManifest": provenance_manifest_record,
        "runContextIdentity": run_context_record,
        "runId": args.run_id,
        "sourceToBinaryBinding": EXPECTED_SOURCE_PROVENANCE,
    }
    print(json.dumps(result, ensure_ascii=False, sort_keys=True))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
