# 当前 x86_64 Debug 测试候选记录

**修订历史:**

- V1 (2026-11-06): 初始版本，记录当前 x86_64 Debug APK、定向 QA 与阶段门状态。

## 结论

本阶段已产出并核验一个软件测试候选，完成定向 JVM/Robolectric 测试和当前产品差分的作者外静态审核。设备验收与阶段网页复审没有完成；此包不是 RC、Final 或全项目交付通过。

## 构建与包身份

候选产出时的根仓基线为分支 `codex/tl-perf-01-stage1-20260903`、HEAD `f61c4c85ff136da74c97b311d46d36390cf4d0b9`。从 Android 项目目录使用既有 WSL 入口和 JDK 17、现成缓存执行：

```sh
cd github/mpv-android
./gradlew :app:assembleDefaultDebug \
  --offline \
  --no-daemon \
  --max-workers=1 \
  --no-configuration-cache \
  -Pandroid.builder.sdkDownload=false
```

构建共 39 个 Gradle task，用时 2 分 39 秒，exit 0。Windows 原入口停在依赖下载阶段后正常停止，不是业务编译失败；实际构建复用了既有 WSL 入口，无需新增隔离构建体系作为前置。

APK 为 [redroid-player-2026-11-06-test-x86_64.apk](../../../build_output/redroid-player-2026-11-06-test-x86_64.apk)，路径 `build_output/redroid-player-2026-11-06-test-x86_64.apk`。包身份与校验结果：

- `is.xyz.mpv`，`defaultDebug`，ABI `x86_64`，versionCode `8048`，versionName `2026-11-06`。
- minSdk `23`，targetSdk `35`；文件大小 `45,390,685` 字节。
- APK SHA-256：`bb56da6aad143b35b44cfc3f1acf064dc4106754debf695a2358e19da01783ca`。
- Debug 签名证书 SHA-256：`09105c54ed0bb5ed979c5ac18bd3be5cf5506c7c18fe2813527fdc87cfe41347`，与本地预期证书匹配。

验证记录：[APK 元数据与 Native 封装](../../../tmp/data/delivery-20261106/current-apk-build-01/apk-verification.json)、[aapt badging](../../../tmp/data/delivery-20261106/current-apk-build-01/apk-badging.txt)、[签名校验](../../../tmp/data/delivery-20261106/current-apk-build-01/apk-signature.txt)。

## 当前 Native 与测试结果

本轮完整 JNI 构建成功；当前 `libplayer.so` 为 `2,327,024` 字节，SHA-256 `ce8ecbb7bb435aa4b56c23089243ec7ac725fc632d43b9d8ee7defe3d2fc6d80`。它与当前 `github/mpv-android/app/src/main/jniLibs/x86_64/libplayer.so` 及 APK 条目 `lib/x86_64/libplayer.so` 逐字节相同；19 项 mpv 导入均已解析。旧 Native 副本仅保存在 `tmp/data/delivery-20261106/native-current-01/previous-libplayer.so`。这证明重编与封装，不代表 Native Host 行为或设备运行验收。

定向 QA 命令：

```sh
cd github/mpv-android
./gradlew :app:testDefaultQaUnitTest \
  --offline \
  --no-daemon \
  --max-workers=1 \
  --no-configuration-cache \
  -Pandroid.builder.sdkDownload=false \
  --tests is.xyz.mpv.archive.ArchiveExtractionPlannerTest \
  --tests is.xyz.mpv.archive.ArchivePathPolicyTest \
  --tests is.xyz.mpv.fileoperation.FileOperationManagerArchiveTest \
  --tests is.xyz.mpv.home.HomeLocalLaunchBehaviorTest \
  --tests is.xyz.mpv.player.MPVActivityHomeLaunchBehaviorTest \
  --tests is.xyz.mpv.player.MPVActivityLocalDeleteBehaviorTest \
  --tests is.xyz.mpv.player.PlayerControlTouchRoutingTest \
  --tests is.xyz.mpv.player.PlaylistNavigationControllerTest \
  --tests is.xyz.mpv.player.SeekControllerTest \
  --tests is.xyz.mpv.text.TextCodecTest \
  --tests is.xyz.mpv.text.TextSaveCoordinatorTest
```

实际结果为 11 类、92 项，0 失败、0 错误、0 跳过；32 个 Gradle task，用时 2 分 29 秒，exit 0。覆盖归档、Home 选播、本地删除、触摸路由、播放列表/seek 控制和 TXT 编解码等定向 JVM/Robolectric 检查；设备运行未执行。记录见[test 结果 JSON](../../../tmp/data/delivery-20261106/current-apk-tests-01/result.json)。

当前五项产品差分的作者外静态审核为 PASS，0 Critical、0 Required，范围限于启动/播放控制/数据损失相关的当前产品差分。此静审不等于 Native 执行、APK 安装或设备验收，见[独立审核记录](../../../tmp/data/delivery-20261106/current-apk-review-01/review.json)。

候选包含已有的 Home 显式选播、本地 URI 删除、归档取消和 `SOURCE_READ` 错误优先级修复；不包含新的 Host seek-completion Core 协议 Android 集成。

## 未完成门

- 对授权目标 `100.66.1.2:5556` 只执行了一次只读前置 `adb connect`，原始输出为 `failed to connect to 100.66.1.2:5556`。依失败即停规则，未执行 `get-state`、身份属性或 `dumpsys package`；未安装/启动 APK，也未进行播放、SMB 故障矩阵、性能或真实触控验收。原始记录见[设备只读预检](../../../tmp/data/delivery-20261106/current-apk-device-01/adb-readonly-precheck.json)。
- 阶段网页复审受 `【网页交接条件阻断】`：`getBrowser(chatgpt.com)` 报 `failed to write kernel assets: 系统找不到指定的路径。(os error 3)`；reset 后恢复尝试与 Node `@oai/sky` 入口重试同错。未进入网页、未发送 Prompt、未核验 Project-only memory 或当前可用的最新 Pro，故没有网页审核结论。
- `GATED_CANDIDATE_SHA=NOT_CREATED`；RC/Final 未完成；`UNATTENDED_MULTI_ENDPOINT_DELIVERY=BLOCKED`。软件测试候选和定向 QA 已产出，但设备外部验收及网页复审尚未完成。

此外，仅清理了旧失败 Source04 seed 中 12 个任务自有重复缓存目录，逻辑回收 `4,759,241,006` 字节；源码快照及失败、子进程和 daemon 日志保留，当前缓存、SDK/NDK、WIP、媒体未动，未压缩 VHDX。详情见[清理结果](../../../tmp/data/delivery-20261106/cleanup-owned-cache-01/result.json)。
