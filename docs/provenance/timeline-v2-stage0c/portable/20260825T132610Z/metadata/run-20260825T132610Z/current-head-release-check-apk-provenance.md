# 当前 HEAD ReleaseCheck unsigned APK Provenance

**修订历史:**

- V1 (2026-08-25): 记录当前根仓 HEAD 的 release-like unsigned APK、预置 libmpv 输入和 APK entry；明确不升级为 Candidate、Final Release、设备或 source→binary 同构建证明。
- V2 (2026-08-25): 根据 V45 独立 Web B 复核，补充历史 replay D06→当前 JNI→ReleaseCheck entry 的角色限定 SHA-256 传递链；将“同一次 Gradle 编译 source→binary”明确为 `NOT_APPLICABLE`，不改变 Candidate/Final Release 和静态适用性边界。

## 1. 结论

```text
CURRENT_HEAD_TO_RELEASE_CHECK_UNSIGNED_APK: LOCALLY_PROVEN
APK_ROLE: RELEASE_CHECK_UNSIGNED
APK_VARIANT: defaultRelease
APK_SIGNING: UNSIGNED
PREPACKAGED_LIBMPV_INPUT: D06
CURRENT_HEAD_TO_CANDIDATE_APK: INCONCLUSIVE
CURRENT_HEAD_TO_FINAL_RELEASE: NOT_ESTABLISHED
HISTORICAL_REPLAY_TO_RELEASE_CHECK_UNSIGNED_TRANSITIVE_CHAIN: CLOSED / PROVEN_AT_SHA256_IDENTITY
SAME_GRADLE_INVOCATION_SOURCE_TO_LIBMPV: NOT_APPLICABLE
TARGET_DEVICE: NOT_RUN
```

该记录补齐的是当前 HEAD 到一个 release-like unsigned 构建产物的身份链。它不是 C13 Release Candidate、正式签名
Release、设备 APK，也不能把预置的 `libmpv.so` 反向解释为同一次 Gradle 构建从 clean libmpv source 产生。

## 2. 构建身份

| 字段 | 值 |
| --- | --- |
| repository | `YAQINHUANG/redroid_player` |
| root Git HEAD / tree | `13f7c556739becbfb3a6d7e44aaee33a47473520` / `55c1fb987b2abe83f5a438836e565ba2a907b688` |
| `github/mpv-android` tracked tree | `eab90ca5c3f017a992ab92dc83f348e7521da913` |
| `github/libmpv` commit / tree | `e5486b96d7d06dd148337899bfdc46bf25101663` / `0fc89b7685fea3e7cf492824c34fa707a045991c` |
| `github/libmpv` worktree | clean；只读检查，未修改第三方仓 |
| Java | `D:\Dev\Tools\MicrosoftOpenJDK21\jdk-21.0.11+10` |
| Android SDK | `D:\Dev\Android\sdk` |
| Gradle command | `github/mpv-android/gradlew.bat :app:assembleDefaultRelease --rerun-tasks --no-daemon --console=plain` |
| Gradle result | exit code `0`；`BUILD SUCCESSFUL`；51 actionable tasks |
| build output time | `2026-08-25T13:53:13+08:00` |
| variant | `defaultRelease` |
| signing | unsigned |
| application/version | `is.xyz.mpv` / versionCode `8046` / `2026-04-25-release` |

## 3. APK 与 Native entry

| 字段 | 值 |
| --- | --- |
| APK path | `github/mpv-android/app/build/outputs/apk/default/release/app-default-universal-release-unsigned.apk` |
| APK bytes | `39778268` |
| APK SHA-256 | `3D9D49566E0E3D70183364D801929726DC9E1CA0E1BA965AB5411D333C99993C` |
| embedded entry | `lib/x86_64/libmpv.so` |
| embedded bytes | `8224912` |
| embedded SHA-256 | `D06B50B33123E64C54F4190A97EF34E6B24BE2E029383D4AA11595AACEBAB30D` |
| entry relation | APK entry 与预置 `app/src/main/jniLibs/x86_64/libmpv.so` 及 D06 逐字节一致 |

## 4. 证据边界

当前 HEAD → `defaultRelease` unsigned APK 已由同一次 Gradle 构建记录和 APK SHA/entry SHA 在 Local 证据等级下闭合。
但该构建使用 `app/src/main/jniLibs/x86_64/libmpv.so` 作为预置 Native 输入；因此以下结论继续保持：

```text
CLEAN_SOURCE_PATCH_TOOLCHAIN_TO_D06: PROVEN_AS_HISTORICAL_REPLAY
CURRENT_HEAD_TO_RELEASE_CHECK_UNSIGNED_APK: LOCALLY_PROVEN
CURRENT_HEAD_TO_CANDIDATE_APK: INCONCLUSIVE
CURRENT_HEAD_TO_FINAL_RELEASE: NOT_ESTABLISHED
HISTORICAL_REPLAY_TO_RELEASE_CHECK_UNSIGNED_TRANSITIVE_CHAIN: CLOSED / PROVEN_AT_SHA256_IDENTITY
SAME_GRADLE_INVOCATION_SOURCE_TO_LIBMPV: NOT_APPLICABLE
PACKAGED_LIBMPV_STATIC_CONTRACT_APPLICABILITY: INCONCLUSIVE
```

未执行 ADB、安装、设备启动、真实 SMB/NAS、用户媒体操作、人工 Pinch 或 Final Release 验收。该文件不改变 Stage 0
只读范围，不构成 Architecture Freeze、TL-PERF-01 Issue Freeze 或实施授权。

这里的传递链严格限定为：历史受控 replay 输出 D06 == 当前 `jniLibs` 预置输入 D06 == 当前
`RELEASE_CHECK_UNSIGNED` APK entry D06。Gradle 只包装预置输入，不在该进程编译 libmpv；因此
`SAME_GRADLE_INVOCATION_SOURCE_TO_LIBMPV` 使用 `NOT_APPLICABLE`，不能理解为 Candidate、Final Release 或完整
packaged static API applicability 已通过。
