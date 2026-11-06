# 当前 x86_64 Debug 测试候选记录

**修订历史:**

- V1 (2026-11-06): 初始版本，记录当前 x86_64 Debug APK、定向 QA 与阶段门状态。
- V2 (2026-11-06): 补录5556候选安装、基础播放/拖动seek/Home选播实测与运行观察；标明5551仍在传输、性能/NAS/网页复审未完成，整体交付仍阻断。
- V3 (2026-11-06): 更新当前候选为8050，记录两项局部修复、29项定向QA、双端安装与有限设备/NAS实测；保留8048/8049历史结论，标明性能、网页和最终交付门仍未通过。

## 结论

当前候选为 versionCode `8050` 的 x86_64 Debug APK，两台受控设备均已安装并通过包SHA回读。当前闭环覆盖两项局部UI问题、29项定向JVM/Robolectric QA，以及有限的本地样片、SMB目录、7z解压、列表自动刷新和短播放观察。8050专用性能窗口、RAR中文密码多卷样例/许可、TXT与完整故障矩阵、实体双指和正式网页复审仍未完成；此包不是RC、Final或全项目交付通过。

## V3 当前候选与交付结果（8050）

本节为当前写入时点；V1保留8048构建/本地结果，V2保留8048安装与基础播放证据，不将历史结果误作8050重跑。

- **基线与源码范围。** 本轮产品源码修改前，分支为 `codex/tl-perf-01-stage1-20260903`，HEAD/upstream均为 `16b0acad2b7fd09063e36d6e704ebd931ced3db2`。在该基线上共有六个源/测试文件差分，构成8049 OSD补图修复与8050解压刷新修复的构建/测试输入；输入哈希与构建副本相符。此V3写入时这些差分尚未提交，Root后续精确提交六个源/测试文件及两份文档，不带入11项既有WIP。
- **两项修复与独立审查。** 8048主测设备复现OSD隐藏时暂停、普通OSD重显mini缩略图空白，同一暂停视频进入详情页会立即出现多帧；8049在Activity可见性变化时通知控制层刷新缓存并调用既有填图，真实设备唤醒OSD后缩略图可见。8050修复另一问题：EXTRACT的 `dstPath` 是目标目录，旧 `BrowserTransferRefreshPolicy` 只比较父目录，Native解压后同页列表未更新；新策略在保留同root约束、原父路径匹配、终态过滤和MOVE行为的前提下，也匹配EXTRACT目标目录本身。OSD与解压刷新分别经作者外静态审查，均为0 Critical、0 Required；记录见[OSD独立审核](../../../tmp/data/delivery-20261106/timeline-osd-fill-01/independent-code-review-v1.json)和[解压刷新独立审核](../../../tmp/data/delivery-20261106/browser-extract-refresh-01/independent-review-v1.json)。
- **QA与构建。** 8050定向QA覆盖 `BrowserTransferRefreshPolicyTest` 10项和 `PlayerControlTouchRoutingTest` 19项，共29项，0失败、0错误、0跳过；本轮6个新增方法均在当前JUnit报告中。此前一次QA因选错 `GRADLE_USER_HOME` 而缺离线模块，该次不记为产品失败或通过；切回原有缓存后正式执行成功，无新增下载或依赖版本变化。QA用时42.905秒、Debug构建30.555秒、外层77.115秒、exit 0。8048的92项及8049的19项不与本轮29项相加冒充独立总用例数。结果见[8050定向JUnit汇总](../../../tmp/data/delivery-20261106/browser-extract-refresh-01/execution-v1/targeted-junit-result.json)和[构建结果](../../../tmp/data/delivery-20261106/browser-extract-refresh-01/execution-v1/assemble-exit.json)。
- **APK身份。** 产物为 [redroid-player-2026-11-06-v8050-test-x86_64.apk](../../../build_output/redroid-player-2026-11-06-v8050-test-x86_64.apk)：`is.xyz.mpv`、`defaultDebug`、x86_64、versionCode `8050`、versionName `2026-11-06`、minSdk `23`、targetSdk `35`，45,391,110字节，SHA-256 `fad54fd79459c6d61f54bf3a491f385acd9a535429d2ae6633f8c7abced0a544`。签名证书SHA-256为 `09105c54ed0bb5ed979c5ac18bd3be5cf5506c7c18fe2813527fdc87cfe41347`。Native库未重编，APK内 `libplayer.so` SHA-256保持 `ce8ecbb7bb435aa4b56c23089243ec7ac725fc632d43b9d8ee7defe3d2fc6d80`。包核验见[候选构建结果](../../../tmp/data/delivery-20261106/browser-extract-refresh-01/execution-v1/candidate-result.json)和[签名结果](../../../tmp/data/delivery-20261106/browser-extract-refresh-01/execution-v1/apk-signature-result.json)。
- **设备安装与包传输。** 经已审核的ZIP字节复用流程，8050用12段拼接；字面量645,037字节，最终大小和SHA-256与本地APK逐字节匹配，无重新打包或重签。5556主测端为Android 13/API 33/x86_64、UID `10100`；5551为独立Android 12/API 31设备，UID `10094`、Android ID SHA-256 `5FD18DDE534B4492A0AF4C899CE054C173308326C075D907B851E81C9E4B1E4E`。两端8050版本及已安装 `base.apk` SHA均与候选相符，现均已回到Home。见[ZIP重组复核](../../../tmp/data/delivery-20261106/browser-extract-refresh-01/device-deploy/root-adaptation-review-go-v1.json)、[5556包SHA回读](../../../tmp/data/delivery-20261106/current-apk-device-02-5556/postinstall-v8050-hash-check-v2.json)和[5551安装回读](../../../tmp/data/delivery-20261106/current-apk-device-02-5551/postinstall-v8050-v1.json)。8050本轮未取得升级前后配置哈希比对证据；已有根可浏览、SMB实测可用，5551配置元数据/入口保留。5556一次 `run-as` 采集被拒，5551预安装哈希因权限不足未取得。不能声称8050升级前后配置哈希不变。
- **5556解压自动刷新与SMB短播。** Home内从SMB `172` 打开 `codex-delivery-20261013`，见到归档后，在 `codex-delivery-20261013/delivery-20261106-02/extract-v8050` 新建空目录，复制并原地解压7z一次。Native返回code 0、committedItems `1`、committedBytes `2,122,580`、residual `0`。未手动刷新、离开或重进；同一FileBrowser页首次轮询即显示解出的MP4，与归档同屏，Root已复核截图。随后从该页选中解出的NAS视频，约4.166秒暂停；MediaSession state `2`、标题 `v2close_90s.mp4`、PID `11577`，唤醒普通OSD后时间线多帧可见，之后返回Home。该证据只覆盖目录刷新、单个测试归档解压和短时SMB读播/补图，不代表完整90秒播放、性能或真实双指验收。详见[解压自动刷新结果](../../../tmp/data/delivery-20261106/current-apk-device-02/nas-v8050/extract-refresh-v8050-v1.json)、[同屏截图](../../../tmp/data/delivery-20261106/current-apk-device-02/nas-v8050/extract-v8050-auto-refresh-v8050.png)、[短播与OSD](../../../tmp/data/delivery-20261106/current-apk-device-02/nas-v8050/smb-playback-v8050-v1.json)和[返回Home](../../../tmp/data/delivery-20261106/current-apk-device-02/nas-v8050/return-home-after-smb-v8050-v2.json)。
- **5551短时兼容观察。** 8050只播放合成30秒视频约2.208秒后即暂停，MediaSession state `2`、position约 `2208 ms`，PID `25573`，筛查无critical，随后返回Home。不能写成该30秒视频已完整播放通过，见[播放与暂停结果](../../../tmp/data/delivery-20261106/current-apk-device-02-5551/playback-30s-v8050-v1.json)和[返回Home](../../../tmp/data/delivery-20261106/current-apk-device-02-5551/return-home-v8050-v1.json)。
- **性能与交付边界。** 8050专用性能窗口未运行。8048曾有一次20秒有限观测：183帧、22帧janky（12.02%）、30Hz、P50 22 ms、P90–99 32 ms、PSS `190620 KB`；只属8048，不可外推为8050性能PASS，见[8048窗口记录](../../../tmp/data/delivery-20261106/current-apk-device-02/b45-performance-window-v2.json)。正式网页预检因 kernel assets 路径错误（os error 3）阻断，未进入网页、未发Prompt、未核验Project-only memory或最新Pro模型，见[网页预检](../../../tmp/data/delivery-20261106/browser-extract-refresh-01/web-stage-preflight-v1.json)。用户RAR中文密码多卷样例与许可材料仍缺；TXT、完整压缩/SMB故障与性能矩阵、真实设备双指人工验收未完成；80–100 GB与HWC按原计划延期；Host seek-completion Core协议未集成此APK。
- **阶段门。** `GATED_CANDIDATE_SHA=NOT_CREATED`；RC/最终集成未完成；`UNATTENDED_MULTI_ENDPOINT_DELIVERY=BLOCKED`。8050两端安装和局部修复已验证，完整软件交付仍受上述门禁限制。

## V1候选8048构建与包身份（历史）

V1候选构建时的根仓提交基线为分支 `codex/tl-perf-01-stage1-20260903`、HEAD `f61c4c85ff136da74c97b311d46d36390cf4d0b9`；APK还包含当时已审核的产品工作区差分，这些差分随后已纳入 `16b0acad2b7fd09063e36d6e704ebd931ced3db2`。不能将该APK描述为只含 `f61c4c85` 提交代码。从 Android 项目目录使用既有 WSL 入口和 JDK 17、现成缓存执行：

V2写入时点，当前分支仍为 `codex/tl-perf-01-stage1-20260903`，HEAD/upstream 均为 `16b0acad2b7fd09063e36d6e704ebd931ced3db2`；此前Root已将12个文件正常提交并推送。本轮没有新的产品代码变更，也没有重建候选包；8048仍是V1按“提交基线加当时已审核的产品工作区差分”构建的同一APK，身份见上文。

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

## Native与测试结果（8048历史）

候选构建阶段的完整 JNI 构建成功；`libplayer.so` 为 `2,327,024` 字节，SHA-256 `ce8ecbb7bb435aa4b56c23089243ec7ac725fc632d43b9d8ee7defe3d2fc6d80`。它与构建时的 `github/mpv-android/app/src/main/jniLibs/x86_64/libplayer.so` 及 APK 条目 `lib/x86_64/libplayer.so` 逐字节相同；19 项 mpv 导入均已解析。旧 Native 副本仅保存在 `tmp/data/delivery-20261106/native-current-01/previous-libplayer.so`。这证明重编与封装，不代表 Native Host 行为或设备运行验收。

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

既有结果为 11 类、92 项，0 失败、0 错误、0 跳过；32 个 Gradle task，用时 2 分 29 秒，exit 0。覆盖归档、Home 选播、本地删除、触摸路由、播放列表/seek 控制和 TXT 编解码等定向 JVM/Robolectric 检查；V2和V3均未重跑这92项。记录见[test 结果 JSON](../../../tmp/data/delivery-20261106/current-apk-tests-01/result.json)。

前阶段五项产品差分的作者外静态审核为 PASS，0 Critical、0 Required，范围限于启动/播放控制/数据损失相关的产品差分；V2没有重跑。此静审不覆盖Native执行或设备验收，见[独立审核记录](../../../tmp/data/delivery-20261106/current-apk-review-01/review.json)。

候选包含已有的 Home 显式选播、本地 URI 删除、归档取消和 `SOURCE_READ` 错误优先级修复；不包含新的 Host seek-completion Core 协议 Android 集成。

## 设备实测（V2候选8048历史写入时点）

- **设备绑定。** `100.66.1.2:5556` 重开后出现 NodeBabyLink `/32` 路由，TCP连接可建，但标准 ADB CNXN 握手以 EOF 结束，设备状态为 `offline`；Root 于 `2026-11-06T10:21:51Z` 新鲜 `get-state` 仍报 `offline`。实际经历史别名 `100.89.227.112:5556` 操作，Android ID SHA-256 `5AFBEA618C64452B9B07FB723F57874342FD4EF615ACC30783B26D4716A9B192` 与原受控主测设备精确一致，设备为Android 13/API 33/x86_64。5551是Android 12/API 31及独立Android ID，不是同一设备。路由握手记录见[CNXN只读探测](../../../tmp/data/delivery-20261106/current-apk-device-02/direct-route-cnxn-v2.json)，身份与安装回读见[安装记录](../../../tmp/data/delivery-20261106/current-apk-device-02/install-readback-v1.json)和[5551设备快照](../../../tmp/data/delivery-20261106/current-apk-device-02/peer-endpoints-readonly-v1.json)。
- **安装与配置保留。** 因慢速 DERP(sfo)及多次掉线，大包 pull/push、管道和base64尝试均遇到截断或超时；失败原件保留。最终使用1 MiB `adb push -Z` 分块并在设备端拼接，完整文件SHA-256核对通过后才安装。5556安装成功，用时11秒；UID `10100` 连续不变，已安装 `base.apk` SHA-256与候选一致。原SMB配置939字节，升级前后哈希相同；本轮没有卸载、清数据、强杀用户进程或修改网络安全设置。详见[最终安装与回读](../../../tmp/data/delivery-20261106/current-apk-device-02/install-readback-v1.json)、[续传记录](../../../tmp/data/delivery-20261106/current-apk-device-02/resume-transfer-v2.json)和[传输诊断](../../../tmp/data/delivery-20261106/current-apk-device-02/transport-diagnostic-v1.json)。
- **播放与Home操作。** Home启动成功，播放器 PID `5747`。已有90秒、720p样片暂停位置约2.3秒；等待5秒后位置未推进。真实拖动seek至约45秒，恢复播放2秒后暂停于约47.4秒。通过标准 `reorder-to-front` 将Home切至前台后，旧MPV为 `STOPPED`、未 finishing，A90媒体会话保留；单独执行 `am start` 未能切回Home，不作为成功。随后从Home BrowseLocal明确选择B45，前台播放器PID保持 `5747`，显示B标题和45秒时长，排除了仍播放旧A或向队列追加B的解释。证据见[Home启动](../../../tmp/data/delivery-20261106/current-apk-device-02/home-start-artifacts-v1.json)、[暂停位置稳定性](../../../tmp/data/delivery-20261106/current-apk-device-02/v2close-pause-stability-v1.json)、[拖动seek与恢复暂停](../../../tmp/data/delivery-20261106/current-apk-device-02/v2close-seek-drag-v1.json)、[Home重排](../../../tmp/data/delivery-20261106/current-apk-device-02/a90-home-reorder-v1.json)、[旧播放器状态](../../../tmp/data/delivery-20261106/current-apk-device-02/a90-home-stopped-check-v1.json)和[B45显式选播](../../../tmp/data/delivery-20261106/current-apk-device-02/b45-home-select-pause-v1.json)。
- **进程与性能。** 当前进程映射确认实际使用本APK对应的 `libmpv`/player，观测日志未命中 FATAL 或 ANR；采集记录/网络错误不记为应用崩溃。B45阶段记录PSS `182340 KB`、RSS `315324 KB`；未重置进程累计gfxinfo为806帧、81帧janky（10.05%），50/90/95/99百分位均为32 ms，不能归因给B45样片播放，也不能作为性能PASS。独立20秒性能窗口在新鲜设备状态检查 `offline` 后执行前拒绝，结果为 `NOT_RUN_NETWORK`，未重置进程或启动播放窗口。详见[运行时映射](../../../tmp/data/delivery-20261106/current-apk-device-02/sequence-recovery-v1.json)、[累计运行指标](../../../tmp/data/delivery-20261106/current-apk-device-02/b45-runtime-metrics-v1.json)、[性能窗口](../../../tmp/data/delivery-20261106/current-apk-device-02/b45-performance-window-v1.json)和[执行前设备状态](../../../tmp/data/delivery-20261106/current-apk-device-02/transport-recover-performance-window-v1.json)。

## 未完成门（V2历史写入时点；当前见V3）

- **5551安装与验收。** 截至V2写入时点，已开始向独立5551设备分块上传同一候选，传输记录状态为 `RUNNING`；尚未完成上传、安装或验收，不记录为5551通过。状态见[5551候选传输记录](../../../tmp/data/delivery-20261106/current-apk-device-02/push-5551-candidate-v1.json)。
- **NAS与文件场景。** 真实NAS浏览、压缩文件和TXT运行验证未完成；用户提供的RAR中文密码多卷样例及授权材料仍缺。80–100 GB与HWC验证按原计划延期。当前APK不含新的Host seek-completion协议Android集成，不能记为集成PASS。
- **网页复审。** 仍受 `【网页交接条件阻断】`：浏览器入口报 kernel assets 路径不存在；未进入网页、未发送Prompt，也未核对Project-only memory或当前可用的最新Pro模型，因此没有网页审核结论。
- **独立性能窗口。** 20秒条件窗口 `NOT_RUN_NETWORK`，原因是执行前的新鲜 `get-state` 为 `offline`；该窗口没有重置进程或开始播放，不能由累计gfxinfo替代。
- **阶段门。** `GATED_CANDIDATE_SHA=NOT_CREATED`；RC/最终集成未完成；`UNATTENDED_MULTI_ENDPOINT_DELIVERY=BLOCKED`。5556上的安装和有限基础操作已获证，但整体多端交付仍未通过。

## V1补充：缓存清理记录（历史）

V1另记录旧失败 Source04 seed 中12个任务自有重复缓存目录的清理，逻辑回收 `4,759,241,006` 字节；源码快照、失败与子进程日志保留，未压缩VHDX。详情见[清理结果](../../../tmp/data/delivery-20261106/cleanup-owned-cache-01/result.json)。
