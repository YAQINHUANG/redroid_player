# 当前根仓审计与历史 APK 身份修订

**修订历史:**

- V1 (2026-08-25): 固化当前根仓审计 HEAD、第三方 libmpv source 身份、历史 Candidate APK 角色和当前 Host Debug APK 的边界；不修改已生成 Stage 0C JSON。

## 1. 身份轴

```text
evidenceAuditGitHead: 13f7c556739becbfb3a6d7e44aaee33a47473520
evidenceAuditRootTree: 55c1fb987b2abe83f5a438836e565ba2a907b688
mpvSourceCommit: e5486b96d7d06dd148337899bfdc46bf25101663
mpvSourceTree: 0fc89b7685fea3e7cf492824c34fa707a045991c
stage0cRunId: 20260825T132610Z
apkBuildGitHead: UNKNOWN
apkRole: HISTORICAL_V1.9_CANDIDATE_UNIVERSAL_DEBUG
currentHeadToCandidateApkBindingStatus: INCONCLUSIVE
currentHeadToHostDebugApkBindingStatus: LOCALLY_PROVEN_BY_SEPARATE_BUILD_RECORD
```

`evidenceAuditGitHead` 是本次 Stage 0C 运行读取根仓 `HEAD` 的审计身份；`mpvSourceCommit` 和
`mpvSourceTree` 是第三方 `github/libmpv` 的 clean source 身份。它们是不同仓库的身份轴，不能合并为一个
SHA，也不能把第三方 source commit 写成根仓 APK build HEAD。

## 2. Stage 0C 当前 run

本次 run 在当前根仓 HEAD 下完成：

```text
rootGitHead: 13f7c556739becbfb3a6d7e44aaee33a47473520
normalCurrentPrefixRebuild: NON_IDENTICAL
normalCurrentPrefixOutput: CD8619FDE2581BF1A0B1DCC51215294EFD1DE3503080577E2552E1AC8DA0A846
normalCurrentPrefixBytes: 8229512
recoveredHistoricalBuildReplay: PROVEN
replayOutput: D06B50B33123E64C54F4190A97EF34E6B24BE2E029383D4AA11595AACEBAB30D
replayOutputBytes: 8224912
sourceToBinaryBinding: RECOVERED_HISTORICAL_BUILD_REPLAY: PROVEN
packagedLibmpvStaticContractApplicability: INCONCLUSIVE
firstPartySettledSeamImplementation: NOT_IMPLEMENTED
runtimeSettledBehavior: NOT_RUN
```

该 run 的 clean source、patch、toolchain、225 object、269 operand、driver plan、link trace、历史 link replay
和 D06 输出已由现有 verifier/finalizer 生成并通过；但普通当前 prefix 构建与 D06 不同，不能声称当前 prefix
clean rebuild 已字节复现 D06。

## 3. APK 角色

现有 `stage0c_verify_apk.py` 仍固定核验历史 Candidate：

```text
APK: redroid-player-v1.9-candidate-universal-debug-2FCA6ADF.apk
APK SHA-256: 2FCA6ADFC08FD14993CE596ACD0CDE9743B0DDAC5BAF7360690DB6274E236533
APK role: HISTORICAL_V1.9_CANDIDATE_UNIVERSAL_DEBUG
binaryToApkBinding: PROVEN
```

它与当前根仓审计 HEAD 绑定的是“当前 HEAD 读取并核验了历史 Candidate”的证据，不是“该 Candidate 由当前
根仓 HEAD 构建”的证据；`apkBuildGitHead` 必须保持 `UNKNOWN`，`currentHeadToCandidateApkBindingStatus` 必须保持
`INCONCLUSIVE`。

独立的当前 Host Debug 构建记录仍为：

```text
root HEAD: 13f7c556739becbfb3a6d7e44aaee33a47473520
APK SHA-256: D35C11FFAD4E4508E3C4A1A19F8433FC7820720C20C9B578B7A2CF49803CC26E
embedded libmpv SHA-256: D06B50B33123E64C54F4190A97EF34E6B24BE2E029383D4AA11595AACEBAB30D
APK role: HOST_DEBUG
```

这只证明当前 Host Debug APK 的本地构建产物和嵌入条目身份；它不能把预置的 D06 反向证明为本次 Gradle 构建
从 clean libmpv source 产生，也不能替代 Candidate、Benchmark、Final Release、设备或运行时证据。

## 4. 结论

```text
CURRENT_ROOT_AUDIT_IDENTITY: LOCALLY_PROVEN
CLEAN_SOURCE_PATCH_TOOLCHAIN_TO_BINARY_REPLAY: PROVEN_AS_HISTORICAL_REPLAY
NORMAL_CURRENT_PREFIX_REBUILD_TO_D06: NOT_PROVEN (NON_IDENTICAL)
HISTORICAL_CANDIDATE_BINARY_TO_APK: PROVEN
CURRENT_HEAD_TO_HOST_DEBUG_APK_ARTIFACT: LOCALLY_PROVEN_BY_SEPARATE_BUILD_RECORD
CURRENT_HEAD_TO_CANDIDATE_APK_BUILD_PROVENANCE: INCONCLUSIVE
PACKAGED_LIBMPV_STATIC_CONTRACT_APPLICABILITY: INCONCLUSIVE
```

本附录只澄清身份和证据等级，不把历史 replay、Host Debug 或静态 API 合同升级为 Runtime、Redroid、SMB、Pinch、
Benchmark、Candidate、Final Release、Architecture Freeze 或实施授权 PASS。
