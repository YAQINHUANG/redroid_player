# Stage 0C 历史 APK 与当前 HEAD 身份修订说明

**修订历史:**

- V1 (2026-08-25): 根据项目 Web B 对抗性复审增加历史 Candidate APK、证据审计 HEAD 和当前 HEAD→APK 绑定的独立身份说明；不修改既有 Stage 0C JSON 或其根 hash。

## 1. 身份字段

```text
evidenceAuditGitHead: ac2a299b99b9cd9a655844f47c451003cac1fa1a
apkBuildGitHead: UNKNOWN
apkSourceTreeIdentity: mpv-player/mpv@e5486b96d7d06dd148337899bfdc46bf25101663; tree=0fc89b7685fea3e7cf492824c34fa707a045991c
apkRole: HISTORICAL_V1.9_CANDIDATE_UNIVERSAL_DEBUG
currentHeadApkBindingStatus: INCONCLUSIVE
```

`evidenceAuditGitHead` 是 Stage 0C run 记录 provenance 时的根仓审计 HEAD；它不是 APK 构建 HEAD。
`apkBuildGitHead` 在当前证据中没有可复算的根仓源码/构建 manifest 绑定，因此必须保持 `UNKNOWN`。
APK 内 `lib/x86_64/libmpv.so` 的 binary→APK 绑定为 `PROVEN`，但这只绑定 libmpv D06 与历史
Candidate APK，不证明该 APK 来自当前根仓 HEAD。

## 2. 当前结论

```text
SOURCE_TO_BINARY_BINDING: RECOVERED_HISTORICAL_BUILD_REPLAY: PROVEN
BINARY_TO_APK_BINDING: PROVEN
PACKAGED_LIBMPV_STATIC_CONTRACT_APPLICABILITY: INCONCLUSIVE
CURRENT_HEAD_TO_APK_BINDING: INCONCLUSIVE
FIRST_PARTY_SETTLED_SEAM_IMPLEMENTATION: NOT_IMPLEMENTED
RUNTIME_SETTLED_BEHAVIOR: NOT_RUN
```

该说明是 Stage 0C 的审计附录，不改变既有 run-context、manifest、machine report、envelope 或
APK binding JSON 的 hash。若要把 `currentHeadApkBindingStatus` 提升为 `PROVEN`，必须重新执行
当前根仓 HEAD 的 release-like 构建，并用同一 provenance envelope 绑定 APK、APK entry、libmpv、
source、patch、toolchain、命令和输出 hash。
