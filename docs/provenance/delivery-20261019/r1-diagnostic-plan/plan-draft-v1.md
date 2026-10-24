# R1 四条保留记录只读诊断补充草案

**修订历史:**

- V1 (2026-10-19): 根据真实残留、现有读取链及 Android 13 no-restart 源码提出独立诊断入口；待作者外审、Local C4 和新冻结，未实施、未构建、未操作设备。

```text
DOCUMENT_STATUS: DRAFT_PENDING_INDEPENDENT_REVIEW_AND_LOCAL_C4
PARENT_FREEZE: C5-RECOVERY-STARTUP-20261018-32db9a04-V1
DIAGNOSIS_FREEZE_AND_SCOPE: PENDING_NEW_FREEZE_NOT_OLD_X_AUTHORIZATION
DEVICE_EXECUTION: NOT_RUN
R1_AND_S2: NOT_PASSED
GATED_CANDIDATE_SHA: NOT_CREATED
```

## 1. 事实、范围与裁定

主编排已确认：设备保留安装的是 ABC6 无 seam Debug 包，SHA-256 为
`ABC6AA7C0A0921459D5DF5AF8F721BE764C385A616C2732F192644528463080D`，45,380,405 字节、versionCode 8046；
唯一正常冷启动为 PID 9073。8 次 Native 调用返回层成功不等于业务成功：4 条清退、4 条返回 code=20/residual=1，R1 未过。
本子任务核过 `r1-retained-snapshot-01/result.json`（SHA-256 `15CDDAECE7C59D9971A0CAD1EF5680043DE2CD6DD7E4D2B61168114AAE69B20C`）：
当前 Registry 583 字节、SHA-256 `4cc74259c6c4ba93ea3af5f5d91d51214248b62cd7b65dfe54cd3b1139e728f4`，
HMAC 有效、4 条均 COMPRESSION/WRITING/mappingCount=1；该快照未评估 idle，原八条集合成员关系字段仍 UNKNOWN，不补造证明。

本片只解释这四条当前可信记录的 marker/temp 事实，不再调用恢复。`archive_recovery_marker.cpp:729–764`
至少有三种解释：incomplete/index=0 且 temp 存在时刻意保留；身份/版本/哈希不符；匹配后 unlink 失败。
仅凭 residual=1 不能称它就是 marker，也不能称原恢复对所有记录零修改。当前只读观察不能追认历史 unlink 的确切错误。

## 2. 最小入口与精确白名单

采用纯 `android.app.Instrumentation` 的专用入口，复用当前进程；仅新增两个路径：

- `github/mpv-android/app/src/androidTest/java/is/xyz/mpv/archive/R1RetainedReadOnlyInstrumentation.kt`。
- `github/mpv-android/app/src/androidTest/AndroidManifest.xml`，追加独立 component，targetPackage=`is.xyz.mpv`；保留生成的普通 AndroidJUnitRunner。

专用类只实现参数准入、`onCreate→start→onStart` 的单次采样和 finally `finish`，内部私有函数完成解析；
不是通用 runner 框架，也不要求伪装成 JUnit PASS。禁止重建/安装目标 App、改生产/QA App/Native/Gradle/普通 runner。
参数错误、校验失败和可处理异常都返回固定错误码并安全 finish，不让未捕获异常从生命周期/采样线程逃逸导致生产进程退出。
不选 plain Application 的普通启动方案：它仍需重启目标进程，且原 R1 的一次正常冷启动额度已经使用。
也不选标准 AndroidJUnitRunner：monitor 1.6.1 会创建 dxmaker_cache、默认执行 ActivityFinisher；
no-restart 不走其 newApplication，却在 finish 恢复未保存的默认异常处理器。纯 Instrumentation 可直接避开这些副作用。

Android 13 官方 `Am.java:190` 接受 `--no-restart`；`Instrument.java:523` 传递标志；
AMS:14661 复用已有进程，普通分支才 forceStop，14808 直接发送 instrumentWithoutRestart；
ActivityThread:6854 只初始化 Instrumentation 并调其 onCreate，不调用 Application/newApplication/onCreate；
结束时 ActivityThread:6955 清理 Instrumentation，AMS:14941 的 no-restart 分支不 forceStop。
这些是 AOSP 源码证据，不替代此 Redroid 镜像的运行验证；实际 help 未列 flag 也不能据此否定源码支持。

平台证明仅限读取 `/system/bin/am` 定位实际 am.jar，并 pull 该已知系统 jar 到本项目新 tmp 目录，
查其 DEX 的精确 `--no-restart`、解析分支及标志映射；现成 framework/services DEX 的相应方法名可作辅助。
不改系统、不遍历用户数据；优化 jar 不含 DEX 时如实保留局限，不扩成系统调查，也不退回普通启动。

仅构建新 test APK，先查任务图不会触发 App APK/Native 构建，再核合并及打包 Manifest、签名、测试 dex 和 Native 条目。
独立审查确认后只安装 `is.xyz.mpv.test`，前后核目标 App 路径/大小/SHA、PID/进程启动时间不变。
执行必须精确为 `am instrument --no-restart -w --user 0 -e expectedPid 9073 -e expectedStartTicks <fresh值>`
加本片 nonce/deadline/Registry 摘要，目标为 `is.xyz.mpv.test/is.xyz.mpv.archive.R1RetainedReadOnlyInstrumentation`。
禁止 connectedAndroidTest、普通 runner、缺 flag 重试或自动新起目标 App；PID 消失/变化即停止。

## 3. 只读调用链与解析

入口先校验当前 PID/启动时间、既有 `MpvApp` 类型、`recoveryRegistryOrNull()` 和 recovery context 均对应存活生产进程；
不调用 `MpvApp.onCreate`、Service.start/recoverAll、FileOperationService.getManager 或任何任务构造入口。
直接复用既有 Registry：load 只读 bin/key，但内部会 mkdirs 并以 CREATE|READ|WRITE 打开 lock，
所以外部 fresh 采样必须先证 noBackup 目录、32 字节非零 key、Registry 和 lock 已存在且为普通文件；缺失即停，不补建。
本片不新建 Registry、不调用 prepare/authorize/remove/register，也不写 key、Registry 或配置。

每条按实际 `SmbMutationCoordinator.global.withDirectory(rootId,directory)` 的 D 锁，再取
`SmbConfigRuntimeGate.withExclusive` 的 C 锁；锁内重核可信记录/本地摘要及只读 DAO 的当前唯一“172”根绑定。
原 preparation 全成功且 PID 不变，Native 根已在同一进程内：直接调用 `SmbNative.Default.smbReadText`，
不经过 Repository.ensureNativeRootLocked，不解密、不触及 KeystoreCrypto.ensureKey、不再 addRoot；根不存在即诊断失败。
JNI 参数严格为 record.rootId、精确派生 marker、record.targetIndexHex、record.storageIdentity；已有 parent guard 仍生效。

主编排已裁定采用现有 Native 单对象至多 10 MiB 的真实有界读取，不伪称读前 2 MiB 限制。
`smbReadText→SmbTextFile.read_fingerprint→TextNativeWire.decodeRead` 对同一 handle 前后 stat、SHA 后返回二进制 bytes/fingerprint；
先校验 wire code/类型/身份/实际长度，marker 读后若超过 2 MiB 即拒绝解析并清零。不用会在 logcat 打印路径的 smbStat。
所有读取串行，一次仅持一个对象；temp 超 10 MiB 的 TOO_LARGE 只记错误及内容/身份未知，不宣称完整读取。

只在 marker 原始 SHA 与 Registry 授权摘要相同后，按现行 SMK1/v2/big-endian 有界解析：
12 字节头、payload 长度、末尾 32 字节 HMAC、固定字段、严格 UTF-8 长度≤4095、mappingCount=record.mappingCount=1、无尾随字节。
HMAC 使用已有 key 只读字节并恒定时间比较；root/directory/token/session/generation/kind/phase/storage 必须逐项匹配。
映射仅接受安全相对路径、同一已授权目录、正确 temp/final/backup 角色且互不混淆；不列目录、不猜隐藏文件、不读 final/backup 正文。
随后仅对经验证 mapping.temporaryPath 使用同一只读接口；fingerprint 可比较 regular/index/storage、size/mtime/ctime/SHA。
incomplete/index=0 只解释为无自动清理身份；incomplete/index非零按原恢复实际只要求 index/storage，
不能错把它改成完整版本/SHA 门。complete 的版本/哈希逐项比较。现在匹配只排除部分解释，不能证明历史 unlink 失败。

## 4. 验证、保密与结束门

先 Sol6.1 xhigh 作者外计划审核、主编排 C4 和新诊断 Freeze，明确绑定当前四条摘要、设备/包/进程、两个文件、读取上限及命令。
实施后按解析边界做离线定向验证：坏 HMAC/SHA、截断/溢出/超长/尾随、字段错位、路径越界/角色错配、complete/index0 控制组；
验证无恢复/修改调用可达、生命周期不创建 Application、纯 Instrumentation 不清 Activity、不修改默认异常处理器。
离线夹具及验证入口只放本片 tmp，不借机扩生产或正式测试路径。
打包身份和独立代码审核通过后才有一次诊断准入；资源与其他构建/设备步骤串行。

设备前置必须另有 fresh idle/批次终态/无未结束调用证据，不能使用本片 snapshot 的 idle=false 冒充通过。
会话绑定 PID 9073+启动 ticks、nonce 与绝对截止时间，Native 同步调用前后检查；到期不开始下一次 I/O，
已进入同步调用不承诺即时取消。超时无终态即 UNKNOWN，保留未结束事实，不杀进程、不再附加或重新恢复。
整个窗口观察不得出现新 SmbRecovery 批次/record_begin/native_call，不启动/停止 Activity、Service、MediaSession 或用户任务。

采样前后核 Registry 原始字节/可信四条、key、SMB 配置和 lock 的存在/大小/摘要稳定；每个远端对象最多一次诊断读取，
同 handle 前后 identity/version 已由 Native 校验，记录仍可能远端并发变化，不能宣称全 NAS 零修改或全局事务快照。
仅输出序号、阶段/错误码、布尔匹配和计数，不输出凭据、token、路径、marker 正文、原始 wire/异常消息；
raw/decoded bytes/key/HMAC 缓冲均在 finally 清零，不写原文到文件、不广采 Native 日志。
finish 后外部重新核 PID/启动时间、目标 ABC6 和本地四项稳定；缺后验则诊断 UNKNOWN。

完成只能记 `R1_RETAINED_READONLY_DIAGNOSIS`，R1、typed JNI、S2、候选/RC/Final 继续未过。
本草案未实施、未构建、未运行 Markdownlint、未操作设备/Git；正式文档由主编排在真实结果后串行同步。

## 5. 官方依据

- [Android 13 Am/Instrument 源码](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/android13-release/cmds/am/src/com/android/commands/am/Am.java)。
- [Android 13 AMS](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/android13-release/services/core/java/com/android/server/am/ActivityManagerService.java)、[ActivityThread](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/android13-release/core/java/android/app/ActivityThread.java)。
- [monitor 1.6.1 官方源包](https://dl.google.com/dl/android/maven2/androidx/test/monitor/1.6.1/monitor-1.6.1-sources.jar)，SHA-256 `50517FCF104A71F3D3C5D28802B2E82876F8E5A4B63457979D09B08F22481807`；本轮仅内存读取。
