# Stage 0C libmpv 便携来源证据包

**修订历史:**

- V1 (2026-08-25): 固定 clean source、patch、patched tree、225 个 object、实际 link operand、锁定工具链身份、D06 replay、当前 JNI 输入和 release-check unsigned APK entry 的便携证据边界。

## 1. 用途

本目录是 Stage 0B/0C 的只读审计工件，不是产品代码、Candidate APK、Final Release 或架构 Freeze。它把实际 `libmpv.so` 的来源链按 SHA-256 连接起来：

```text
libmpv clean source commit e5486b9
  + mpv-vaapi-android.patch
  -> patched tree 0fc89
  -> 225 个 clean object + 受控 recovery link command
  -> replay-libmpv-d06.so
  -> current-jni-libmpv.so
  -> defaultRelease unsigned APK 的 lib/x86_64/libmpv.so entry
```

总索引是 [portable-artifact-manifest.json](portable-artifact-manifest.json)。索引列出每个文件的字节数、SHA-256、角色和 operand archive member 映射；审核应以索引和本目录的实际字节为准，不以旧聊天、旧 APK 或文件名推断身份。

## 2. 目录

| 路径 | 内容 |
| --- | --- |
| `source/` | clean source archive、patched tree archive、以 gzip 保留原字节的 Android/VA-API patch。 |
| `objects/` | 225 个 `libmpv.so.p/*.o` 的归档。 |
| `operands/` | 历史 recovery link command 使用的 FFmpeg、字体/文本依赖和 NDK sysroot 实际输入。 |
| `artifacts/` | D06 replay、当前 JNI `libmpv`/`libplayer`/`libva`、普通 current-prefix 非同字节输出和当前 release-check unsigned APK。 |
| `metadata/run-20260825T132610Z/` | Stage 0C 的 operand map、object digest、source materialization、toolchain lock、APK 绑定和命令文本；原始 `.log` 由同级 `run-logs.tar.gz` 保留。 |

## 3. 当前可复核结论

```text
CLEAN_SOURCE_PATCH_TOOLCHAIN_TO_REPLAY_D06: PROVEN_AT_SHA256_IDENTITY
REPLAY_D06_TO_CURRENT_JNI_INPUT: BYTE_IDENTITY_PROVEN
CURRENT_JNI_INPUT_TO_RELEASE_CHECK_UNSIGNED_APK_ENTRY: BYTE_IDENTITY_PROVEN
HISTORICAL_REPLAY_TO_RELEASE_CHECK_UNSIGNED_TRANSITIVE_CHAIN: PROVEN_AT_SHA256_IDENTITY
NORMAL_CURRENT_PREFIX_REBUILD: NON_IDENTICAL
SAME_GRADLE_INVOCATION_SOURCE_TO_LIBMPV: NOT_APPLICABLE
PORTABLE_REPLAY_FROM_EXTRACTED_BUNDLE: NOT_RUN
```

`defaultRelease` 使用的是预置 `app/src/main/jniLibs/x86_64/libmpv.so`；Gradle 负责包装该输入，不在同一次进程中从 clean libmpv source 编译它。因此这里证明的是受控历史 replay 到当前 release-check APK entry 的传递字节身份，不把它写成普通 clean rebuild 或同一 Gradle invocation 的 source-to-binary。

当前 `libplayer.so` 直接构建输出与既有 JNI 输入不同，保留在 `artifacts/` 和 `metadata/run-logs.tar.gz#./native-source-libplayer-build.log` 中作为反证；不得把 `libplayer` 的来源误并入已闭合的 `libmpv` 链。

## 4. 工具链边界

工具链为 NDK `29.0.14206865`、Clang 21、API 23、x86_64；完整约 783 MB NDK 压缩包不复制进仓库。包身份、官方 SHA-1、`source.properties` 和逐工具 SHA-256 锁定在 `metadata/run-20260825T132610Z/toolchain-lock.json` 与清单中。官方版本与下载页见 [Android NDK Downloads](https://developer.android.com/ndk/downloads/)，访问日期为 2026-08-25。

因此 `PORTABLE_REPLAY_FROM_EXTRACTED_BUNDLE` 保持 `NOT_RUN`：证据包提供原始 link operand 和锁定摘要，供独立审核做字节复核和后续受控重放；它不宣称仅凭 Git checkout、无外部 NDK/构建前缀即可一键重建。

## 5. 不在本包范围内

本包不证明以下事项：

- 设备、Redroid、真实 SMB/NAS、人工 Pinch 或 Final Release；
- `libmpv` 对未冻结第一方 `mpvKt` 生命周期、时间线 seam 或 Native/SMB settled seam 的运行时适用性；
- 当前 Candidate APK 或正式签名 Release；
- 唯一 Frame Owner、Pinch/Play resume quiescence、Bitmap lease、Canvas A、Benchmark 或 Stage 1 授权。

上述项目继续按 `NOT_RUN`、`INCONCLUSIVE` 或 `NOT_ESTABLISHED` 处理，不因本包提交而升级治理门禁。
