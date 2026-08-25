# 当前 HEAD libmpv 来源链绑定

**修订历史:**

- V1 (2026-08-25): 将 Stage 0C clean source/patch/toolchain 历史重放、当前 JNI 预置输入和当前 release-like APK 的 SHA-256 身份绑定为一条可复核的传递来源链；明确它不是同一次 Gradle 进程内编译，也不是 Candidate 或 Final Release。

## 1. 结论

```text
CLEAN_SOURCE_PATCH_TOOLCHAIN_TO_REPLAY_D06: PROVEN
REPLAY_D06_TO_CURRENT_JNI_INPUT: BYTE_IDENTITY_PROVEN
CURRENT_HEAD_GRADLE_TO_RELEASE_CHECK_UNSIGNED_APK: LOCALLY_PROVEN
HISTORICAL_REPLAY_TO_RELEASE_CHECK_UNSIGNED_TRANSITIVE_CHAIN: PROVEN_AT_SHA256_IDENTITY
SAME_GRADLE_INVOCATION_SOURCE_TO_LIBMPV: NOT_APPLICABLE
CURRENT_HEAD_TO_CANDIDATE_APK: INCONCLUSIVE
CURRENT_HEAD_TO_FINAL_RELEASE: NOT_ESTABLISHED
PACKAGED_LIBMPV_STATIC_CONTRACT_APPLICABILITY: INCONCLUSIVE
```

这里的“来源链闭合”是三个可独立复核的边连接：

1. Stage 0C 受控历史重放把 clean source、patch、toolchain 和锁定 link inputs 绑定到 replay 输出 D06。
2. replay 输出 D06 与当前 Android 项目的 `jniLibs/x86_64/libmpv.so` 具有相同长度和 SHA-256。
3. 当前 HEAD 的 `defaultRelease` unsigned Gradle 构建把该 JNI 输入按字节带入 APK 的 `lib/x86_64/libmpv.so` entry。

Gradle 不编译 `libmpv.so`，只包装 `jniLibs` 中的预置 native 输入。因此不能把这条传递链改写成“同一次 Gradle
进程从 clean libmpv source 编译 native”；该项记录为 `NOT_APPLICABLE`，不是伪造 PASS。

## 2. 根与第三方身份

| 字段 | 值 |
| --- | --- |
| root repository | `YAQINHUANG/redroid_player` |
| root HEAD | `13f7c556739becbfb3a6d7e44aaee33a47473520` |
| root tree | `55c1fb987b2abe83f5a438836e565ba2a907b688` |
| `github/libmpv` commit | `e5486b96d7d06dd148337899bfdc46bf25101663` |
| `github/libmpv` tree | `0fc89b7685fea3e7cf492824c34fa707a045991c` |
| Stage 0C run | `20260825T132610Z` |
| ABI | `x86_64` |
| API level | `23` |

Stage 0C 运行目录下的关键证据工件如下，SHA-256 用于防止只凭文件名或旧聊天结论建立绑定：

| 工件 | SHA-256 |
| --- | --- |
| `mpv-source-materialization.json` | `E90031D14C98E587FB3AE7E039EC21C9EA2368EC772DD0548541A9842E6F7484` |
| `toolchain-lock.json` | `8C5774ACA424232D45452B15378CADB8404520A25DA0EA230F5586ECE25A9782` |
| `stage0b-contract.json` | `4BA63CCF5CF6EF00BF3C9A9CBD9B00A7B70362026444AE3C3C46C200F6C634EF` |
| `mpv-link-replay-log.json` | `8A8A252A4FA537E83477F526C11DC20C1E4C274E30558ED899EE3596E63544F1` |
| `mpv-recovered-build-manifest.json` | `572F1C2F35348FEF29F44401DBF1FD0144637BAF61A0F1BD19DD21F5923021BF` |
| `mpv-patch-set.json` | `660A4B14D413B3090D54876BA5BD0882A67A6BBD2ACD63D7906DC7FA2FE777FF` |

## 3. 三条边的机器事实

### 3.1 Clean source/patch/toolchain → replay D06

Stage 0C verifier/finalizer 对 run `20260825T132610Z` 的结果为：

```text
historicalReplayContract: PASS
recoveredHistoricalBuildReplay: PROVEN
sourceToBinaryBinding: RECOVERED_HISTORICAL_BUILD_REPLAY: PROVEN
replayOutput.byteLength: 8224912
replayOutput.sha256: D06B50B33123E64C54F4190A97EF34E6B24BE2E029383D4AA11595AACEBAB30D
```

replay 输出路径是 `/home/huang/stage0c-mpv-8xsc9ez1/mpv/_build_x86_64/libmpv.replay.so`；在本次复核中由
WSL `test -f` 和 `stat` 确认仍存在，大小为 `8224912` 字节，`sha256sum` 为上述 D06。普通 current-prefix
输出仍为 `CD8619FDE2581BF1A0B1DCC51215294EFD1DE3503080577E2552E1AC8DA0A846`，所以没有把普通 clean rebuild
误标为 D06。

### 3.2 replay D06 → 当前 JNI 预置输入

| 字段 | 值 |
| --- | --- |
| 当前输入 | `github/mpv-android/app/src/main/jniLibs/x86_64/libmpv.so` |
| 当前输入 bytes | `8224912` |
| 当前输入 SHA-256 | `D06B50B33123E64C54F4190A97EF34E6B24BE2E029383D4AA11595AACEBAB30D` |
| replay 输出 bytes | `8224912` |
| replay 输出 SHA-256 | `D06B50B33123E64C54F4190A97EF34E6B24BE2E029383D4AA11595AACEBAB30D` |
| 结论 | `BYTE_IDENTITY_PROVEN` |

这是文件身份绑定，不是对二进制内容的语义猜测；两个文件的长度和 SHA-256 均由本次 Local 命令重新计算。

### 3.3 当前 HEAD Gradle → release-check unsigned APK

构建命令：

```powershell
github/mpv-android/gradlew.bat :app:assembleDefaultRelease --rerun-tasks --no-daemon --console=plain
```

结果为 exit code `0`、`BUILD SUCCESSFUL`、51 个 actionable tasks。构建角色固定为
`RELEASE_CHECK_UNSIGNED`，不是 Candidate 或 Final Release。

| 字段 | 值 |
| --- | --- |
| APK | `github/mpv-android/app/build/outputs/apk/default/release/app-default-universal-release-unsigned.apk` |
| APK bytes | `39778268` |
| APK SHA-256 | `3D9D49566E0E3D70183364D801929726DC9E1CA0E1BA965AB5411D333C99993C` |
| APK entry | `lib/x86_64/libmpv.so` |
| APK entry bytes | `8224912` |
| APK entry SHA-256 | `D06B50B33123E64C54F4190A97EF34E6B24BE2E029383D4AA11595AACEBAB30D` |
| ZIP entry CRC32 | `BD34FB4F` |
| 入口与 JNI 输入关系 | 逐字节一致 |

## 4. 可复核命令

以下命令只读，不访问设备、SMB 或 NAS；命令输出与本文件中的长度和摘要一致：

```powershell
Get-FileHash github/mpv-android/app/src/main/jniLibs/x86_64/libmpv.so -Algorithm SHA256
Get-FileHash github/mpv-android/app/build/outputs/apk/default/release/app-default-universal-release-unsigned.apk -Algorithm SHA256

wsl.exe -d Ubuntu -- bash -lc 'test -f /home/huang/stage0c-mpv-8xsc9ez1/mpv/_build_x86_64/libmpv.replay.so'
wsl.exe -d Ubuntu -- bash -lc 'sha256sum /home/huang/stage0c-mpv-8xsc9ez1/mpv/_build_x86_64/libmpv.replay.so'
```

APK entry 由 `System.IO.Compression.ZipArchive`/Python `zipfile` 读取后计算 SHA-256；未解压、重签名或修改 APK。

## 5. 边界与未闭合项

- `CURRENT_HEAD_TO_CANDIDATE_APK` 仍为 `INCONCLUSIVE`；当前 unsigned 构建没有 Candidate 身份。
- `CURRENT_HEAD_TO_FINAL_RELEASE` 仍为 `NOT_ESTABLISHED`；没有签名、Release 环境、设备或最终验收证据。
- `PACKAGED_LIBMPV_STATIC_CONTRACT_APPLICABILITY` 仍为 `INCONCLUSIVE`；来源链只证明字节身份，不证明
  第一方 `mpvKt` 生命周期、API/ABI 和已冻结时间线 seam 的运行适用性。
- 没有把历史 replay 的临时路径当成长期仓库输入；持久证据是 run 工件、当前输入和 APK 的 SHA-256 记录。
- 没有修改产品源码、Gradle、第三方仓、设备配置、SMB/NAS 或用户媒体。

本文件可以关闭“来源链是否已经连接到当前 release-like APK”这一证据子项，但不能单独推进
`LOCAL FEASIBILITY REVIEW`、Architecture Freeze、TL-PERF-01 Issue Freeze 或实施授权。
