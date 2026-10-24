# S2 首片 marker tamper 补充计划（C5 Freeze）

**修订历史:**

- V1 (2026-10-19): 基于 V2 草案、作者外 Sol6.1 xhigh 两轮审核及 Local C4，只冻结首个 tamper 阴阳对照、QA 专用后端权限例外与验证入口；旧 X 不变，实施与设备仍受 R0/包/R1/typed JNI 前置门约束，后组不授权。

## 状态与承接

```text
DOCUMENT_STATUS: C5_FROZEN_FIRST_TAMPER_PLAN
PLAN_AUTHOR: Sol6.1 xhigh / review_ext4_sol61_xhigh_1019
FREEZE_REFERENCE: C5-S2-FIRST-TAMPER-20261019-32db9a04-V1
PARENT_FREEZE: C5-DELIVERY-REMEDIATION-20261011-32db9a04-V1
PARENT_X: X-DELIVERY-REMEDIATION-20261011-32db9a04-V1
LOCAL_C4: IMPLEMENTABLE_FIRST_TAMPER_ONLY
IMPLEMENTATION_AUTHORIZED: FIRST_TAMPER_ONLY_AFTER_PREREQUISITES_PASS
IMPLEMENTATION_AND_DEVICE_PREREQUISITES: R0_LOCAL_AND_PACKAGE_AND_R1_AND_TYPED_JNI_PASS
LATER_MATRIX_GROUPS: CANDIDATE_ONLY_PENDING_GROUP_REVIEW_AND_FREEZE
S2_MATRIX: NOT_IMPLEMENTED / NOT_RUN
```

本补充承接原交付 S2，只冻结首个 marker tamper 阴阳对照，不进入 S3，不新增产品能力。Local C4 已接纳 V2 为 IMPLEMENTABLE_FIRST_TAMPER_ONLY；本 C5 reference 仅使下述首片精确清单在前置门全部通过后可实施。原 8/5 合同提供行为来源，10/11 交付 X 提供产品范围；后组 18 个场景仅是候选，必须逐组补审及冻结，不能从本计划推导实施授权。

| 现行依据 | 本次承接 |
| --- | --- |
| `docs/superpowers/specs/2026-08-05-smb-7z-compress-text-editor-design.md` V19，463–507 行“测试故障注入隔离” | QA 宏、短期 capability、无通用写入口、独立三种工件及 Candidate/Release 零 seam |
| `docs/superpowers/plans/2026-08-05-smb-7z-compress-test-plan.md`，812–880 行 | 安装回读、状态比较、19 个固定方法、READY/kill/verifier、deadline、禁止超时后安装 Candidate |
| `docs/superpowers/plans/2026-10-11-delivery-remediation-plan.md` V11，25–39、154–184、204–225、236–244 行 | 原 X/S2、现有 typed JNI 验证、精确脚本清单；V11 明确保留 19 Ignore，尚未授权新 seam；真实 JNI 通过不自动关闭矩阵 |
| `docs/superpowers/plans/2026-10-18-recovery-startup-remediation-plan.md`，50–55、64–66、84–88 行 | R0/R1 后可信空 Registry 与 idle 才返回 S2；真实 Native 0/3、合法空残留与可信清退分开确认 |

当前 `ArchiveFaultInjectionInstrumentedTest.kt` 的 19 项仍 Ignore，两个 verifier 类也有 Ignore；`src/qa/jni/qa_seam.cpp` 只有 sentinel；设备 runner 的四种矩阵 Action 都进入 `Run-BlockedSuite`。`CaptureAndCompareState` 尚未比较状态。上述事实不因 Host/JVM 或 typed JNI 通过而改变。

## 首片：只打通 marker tamper 阴阳对照

先实现一个场景，不写通用注入框架。只解除 `markerTamperIsRejected` 的 Ignore；同一方法内先运行无注入阳性夹具，再运行独立阴性夹具。其余方法继续如实 Ignore/NOT_IMPLEMENTED，整套 S2 不能提前 PASS。

1. 外部前置门先确认同一授权 5556、用户/包身份、idle、可信空 Registry、配置/rootId 不变；不能先启动测试再检查。R1 八笔旧记录未闭合时不得开始此片。
2. 复用现有 DAO 唯一 displayName=`172` 和 `SmbRepository(Default)`、真实目录身份查询；只在 `/codex-delivery-20261013` 下新建本轮唯一目录。复用已许可 tiny ASCII seed 创建法，不宣称 F-03 通过。
3. 在两个不同 owned 子目录用现有 `Registry.begin`、`SmbNative.Default.smbWriteRecoveryMarker`、`Registry.prepareMarker/authorize` 形成真实 WRITING marker；映射指向本轮尚不存在的 temp/final/backup，绝不伪造摘要或复制 key。Native 与 Kotlin 生成摘要必须相同。
4. 阳性组保持 marker 不变，仿现 Service 由 `SmbMutationCoordinator.global.withDirectory` 持 D 后进入 `SmbRepository.recoverRecord`，由它进入 C → 同一 Default Native，要求返回 0、合法空残留；核对远端实际状态。夹具写入也按现有 D→C，禁止外围再持 C 导致重入。单独显式清理本轮 Registry 记录并可信重读，不能用当前 session 被 Service 跳过冒充恢复成功。
5. 阴性组读取刚授权的本轮记录后，arm 下面的固定故障；经同一 Repository/Native 调用触发一次 marker 尾字节 XOR 1。沿原 `ArchiveRecoveryMarker::recover` 返回 20；不更新 Registry 的授权摘要，不替换错误码。
6. 注入完成后重新取基线；恢复前后 marker 及所有 temp/final/backup 的存在性、身份、大小、SHA 和 owned 目录完整集合不变，Registry 原记录仍可信且保留。唯一允许的注入变化单列，不能把它藏进“零 mutation”。
7. 阴性断言与证据完成后，才允许用既有 Native marker remove + Registry.remove 清理本轮确定归属且没有未知残留的夹具；逐步确认真实成功与可信空状态。这是夹具清理，不计恢复成功。失败/超时/未知残留均保存并停轮，不重建 key/Registry，不越界清理。

### 最小能力接口与 Native 位置

- 新 QA 类 `github/mpv-android/app/src/qa/java/is/xyz/mpv/archive/ArchiveQaControl.kt` 只向 instrumentation 暴露 `arm(token, directoryIdentity, phase, fault)`、`revoke(capability)`；返回不可解析的随机 capability。不提供任意文件读写接口。
- 首片枚举只接受 `BEFORE_RECOVER` 与 `TAMPER_OWN_AUTHORIZED_MARKER`；后续枚举逐片补审，未实现项拒绝，禁止字符串脚本或自由路径。
- arm 要求 `BuildConfig.DEBUG`、本轮 instrumentation 生命周期、可信 Registry 中本轮 token、唯一 owned 目录清单和实际 index/storage 一致；绑定 root/session/generation/phase/授权 marker SHA。capability 至少 128 bit 随机，只驻内存、不记录，不以 token 本身充当 capability。
- 新 `github/mpv-android/app/src/qa/jni/qa_seam.h` 与现 `src/qa/jni/qa_seam.cpp` 保存单轮、单次匹配状态。JNI arm 只能由 QA 类到达；Native hook 再核全部绑定，先原子消费能力，再操作。
- `github/mpv-android/app/src/main/jni/main.cpp` 的 `smbRecoverRecovery` 在真实目录 guard 成功、expected 构造完成后且原 recover 前，加入 `#if NASPLAYER_TEST_SEAMS` hook（当前 1632–1646 行）。未 arm 或不匹配时原调用链不变；不得让 hook 代替目录 guard。
- hook 只借用当前调用的 `ArchiveRemoteFileOps`/guard，使用现有 `ArchiveRecoveryMarker::phase_path_for` 内部派生 marker；用同一 READ/WRITE handle 复核类型、index/storage、大小及原 SHA，固定改最后 1 byte 后 close。禁止 CREATE/TRUNCATE、越界 offset、通用 rename/delete、输出 marker 原文或 key。
- 真实后端 `github/mpv-android/app/src/main/jni/smb_stream.cpp` 的 `archive_open_with_share`（当前 3507–3525 行）在 WRITE 分支原本不申请 READ_DATA；仅拟在 `#if NASPLAYER_TEST_SEAMS` 内、非 DIRECTORY 且 flags 同时含 READ 与 WRITE 时追加 `SMB2_FILE_READ_DATA | SMB2_FILE_READ_EA`。原 desired_access 表达式、仅写/仅读/目录/DELETE、share_access、创建方式与同 handle 身份保护均不改；不采用双 handle 绕过共享限制或内容竞态。
- 复用 `archive_smb_io.h` 的 open/pread/write/stat_handle 和 `archive_sha256.h` 的 handle SHA；不改其接口，不改 marker 编码、HMAC、目录锁、generation、生产 key/Registry 或第三方源码。准备、校验、单字节写、复核任一步失败即场景失败，不静默重试。
- instrumentation finally、任务终态、超时、显式 revoke、下一轮开始或进程死亡均撤销；保留的 ops/guard 只能在当前调用栈内借用，不跨调用存指针。暂停等待时不持 QA 状态互斥锁/Registry 文件锁；不改变 D→C 顺序。
- forged/expired/reused/wrong token、目录、phase、generation 的能力均需负例验证零副作用；Candidate 不存在 QA 类/JNI/hook，不能靠 DEBUG=false 代替排除。

## 19 项覆盖与顺序

以下类名前缀为 `is.xyz.mpv.archive`；I=`ArchiveFaultInjectionInstrumentedTest`，V=`ArchiveRecoveryVerifierInstrumentedTest`。本表仅第 1 项纳入本次 Freeze；第 2–19 项逐组补审具体 hook/动作并取得相应冻结后方可实施，不得一次开放全部能力。

| 次序/模式 | 固定 injector → verifier | 实际判据/位置 |
| --- | --- | --- |
| 1 INLINE | I#markerTamperIsRejected | 上述阴阳组；真 Native 20、零恢复 mutation、记录保留 |
| 2 INLINE | I#markerCopyIsRejected | 只在两个本轮 owned token 间固定 copy；原授权 token/目录/index 不匹配拒绝，零恢复 mutation |
| 3 INLINE | I#markerReplayIsRejected | 本轮真实连续授权 generation，重放本轮旧 marker；禁止降低 Registry generation 或重签伪造内容 |
| 4 INLINE | I#authorizedMarkerMissingIsRejected | 下述 8/5 与 R0 差异经作者外审核/Local C4 确认后，真 Native 3、零远端 mutation、可信清退单独确认 |
| 5 INLINE | I#registryUnavailableIsRejected | 只在 app-private 本轮独立 Registry IO 夹具制造不可读；用真实 Registry/Service，预期拒绝且 Native 0 调用；不动 App 真实 Registry/key |
| 6 HANDSHAKE | I#directoryRebindBeforeMarkerIsRejected | 首次 marker guard 前 READY；第二客户端只 rename owned 目录到 owned sibling 并原址重建；身份变化必须拒绝 |
| 7 HANDSHAKE | I#guardAtFirstMarkerRejectsCurrentAndAncestorRename | 原首 marker 目录 guard 已持有；当前目录及 owned 直属祖先 rename 均 sharing violation |
| 8 HANDSHAKE | I#guardAtTempCreateRejectsCurrentAndAncestorRename | temp 创建 guard 点；同上，守护身份与失败码都核验 |
| 9 HANDSHAKE | I#guardAtBackupRenameRejectsCurrentAndAncestorRename | transaction old→backup 前；同上 |
| 10 HANDSHAKE | I#guardAtFinalRenameRejectsCurrentAndAncestorRename | transaction temp→final 前；同上 |
| 11 HANDSHAKE | I#guardAtRecoveryRejectsCurrentAndAncestorRename | 原 recovery guard 后、mutation 前；同上 |
| 12 KILL | I#tempBeforeIdentityReady → V#tempBeforeIdentityIsPreserved | 原 temp 创建后、身份授权前；未授权 temp 原样保留，不误删 |
| 13 KILL | I#tempPartialWriteReady → V#tempPartialWriteIsPreserved | 原 split stream 部分真实写入后；不完整对象保留，不当作完整归档 |
| 14 KILL | I#partialBackupReady → V#backupRecoveryIsAtomic | PREPARED 已授权且部分 old→backup 后；完整逐对象 SHA/身份及无越界覆盖 |
| 15 KILL | I#tailVolumesBeforeFirstReady → V#tailPublishRecoveryIsAtomic | 尾卷已发布、.001 前；按原事务恢复，不出现可误认完成的首卷 |
| 16 KILL | I#firstVolumeBeforeCommitReady → V#firstPublishRecoveryIsAtomic | .001 后、COMMITTED marker 前；核精确恢复状态与原内容 |
| 17 KILL | I#committedBeforeCleanupReady → V#committedCleanupIsSafe | COMMITTED 真授权后、backup 清理前；输出内容保留，残留逐项核对 |
| 18 KILL | I#remoteCleanupBeforeRegistryRemovalReady → V#registryCleanupIsIdempotent | 实际远端清理完成后、Registry remove 前；新进程可信幂等收尾，不伪造空残留 |
| 19 CROSS | I#preparedForCandidateReady → V#candidateRecoversPreparedState | 最后一次 QA 真实 PREPARED；只切换一次无 seam Candidate，由真实 Application 恢复，核文件 SHA 与可信 Registry |

后组复用 Native 原相位：`main.cpp` 的 write_and_authorize/PREPARED/COMMITTED/marker remove，`archive_volume_transaction.cpp` 的 backup/final 发布与 cleanup，`archive_7zip_create.cpp` 的 split temp open/write。QA 宏 hook 只观察/暂停实际完成的相位，不提前写 marker 或修改事务结果。

8/5 测试计划 349–350 行把授权 marker 缺失与损坏都写成 20；当前 `archive_recovery_marker.cpp` 908–936 行真实 stat NOT_FOUND 返回 3，摘要损坏返回 20。10/18 冻结第 54–55 行与已执行 RS03 明确允许真 Native 0/3 加合法空残留，再经 Registry remove/load 可信确认才计清退。作者外 R1 审核接受这一承接方向，R2 关闭唯一后端权限 Required，Local C4 已确认后组第 4/18 行应采用较新的明确 R0 合同并保留 tamper 的 20；本次记录语义裁决，不授权这两项实现，也不为旧断言改生产语义。NF 清退不证明压缩业务成功；未观察到的残留不得填成空。

## 本次首片精确范围与阶段门

| 首片冻结路径（均以仓根为准） | 允许用途 |
| --- | --- |
| `github/mpv-android/app/src/qa/java/is/xyz/mpv/archive/ArchiveQaControl.kt`（新）、`github/mpv-android/app/src/qa/jni/qa_seam.h`（新）、`github/mpv-android/app/src/qa/jni/qa_seam.cpp` | 首片固定能力、生命周期、匹配与拒绝；不增加依赖 |
| `github/mpv-android/app/src/main/jni/main.cpp`，仅当前 smbRecoverRecovery 的 1632–1646 行 guard 后/原 recover 前及其必要 QA 条件 include | 首片 QA 宏 hook；不授权后组相位 hook |
| `github/mpv-android/app/src/main/jni/smb_stream.cpp`，仅 `archive_open_with_share` 当前 3507–3525 行 | 首片只在 QA 宏且非目录 READ+WRITE 时追加 READ_DATA/READ_EA；本补充显式修订该文件原未准许修改的限制，且仅授权这一 QA 分支，其他限制保留 |
| `github/mpv-android/app/src/androidTest/java/is/xyz/mpv/archive/ArchiveFaultInjectionInstrumentedTest.kt` | 仅 markerTamperIsRejected 及其必要私有夹具/能力拒绝验证；其余故障方法继续 Ignore |
| `github/mpv-android/app/src/test/cpp/archive_qa_seam_host_test.cpp`（新）、`github/mpv-android/app/src/test/cpp/run_archive_host_tests.sh` | 能力消费、错配、撤销、超时及未 arm 零动作的最小 Host 测试接线 |
| `github/mpv-android/app/src/test/scripts/build_archive_variants.ps1` | 隔离复制 QA 头/实现；新类/JNI/符号字符串扫描；每种工件 fresh Native 与 APK 身份 |
| `github/mpv-android/app/src/test/scripts/run_archive_device_fault_matrix.ps1` | 只实现固定映射/首片 dispatch；真实 compare、安装回读、deadline/撤销及停止逻辑；未完成 action 保持拒绝 |

上表是本补充 Freeze 的首片精确 allowlist，不修改旧 10/11 与 10/18 冻结文件字节；不是后组授权。`smb_stream.cpp` 例外仅限上述 QA 编译分支，不授权修改 Candidate/Release 权限或生产 API；任何非 QA 路径变化须返回设计审核。MPVLib、Android.mk、Gradle、Registry、Repository、key 和第三方保持不变。后组候选路径只有 `github/mpv-android/app/src/main/jni/archive_volume_transaction.cpp`、`github/mpv-android/app/src/main/jni/archive_7zip_create.cpp`、`github/mpv-android/app/src/androidTest/java/is/xyz/mpv/archive/ArchiveRecoveryVerifierInstrumentedTest.kt`、`github/mpv-android/app/src/androidTest/java/is/xyz/mpv/archive/CandidateSeamIsolationInstrumentedTest.kt` 及已列首片文件中的新相位；它们须另补精确范围并审核/冻结后才能改。

1. 前置硬门：R0 本地验证、fresh 包来源与隔离、R1 真实恢复终态及原 productionTypedJniContract 真实 typed JNI 均通过，且仍为同一来源/设备/配置绑定，才允许开始首片实现；设备执行前再 fresh 核 idle 与可信空 Registry。任一未过不得修改能力代码或运行首片设备步骤。
2. RED：Host 用真实新测试证明缺能力/未触发/错误匹配不能通过；设备首场景先保全缺能力或未篡改的真实断言失败，不以 Ignore、编译失败或没有 JNI 调用当 RED。不放宽 Native 20/零 mutation 断言。
3. GREEN：首片最小实现后，Host 能力/撤销与既有 Native 回归、相关 JVM、QA app/test fresh 构建、Candidate 与 ReleaseCheck 零 seam 扫描；源输入和三方 Native SHA、签名/包/版本/ABI 清单全部闭合。必须在真实 QA SMB 后端验证同一 READ+WRITE handle 的读取/原 SHA、固定尾字节偏移写、写后复核及关闭，不能仅靠 Host fake；同时验证仅写路径、未 arm/错配零动作。Candidate/Release 预处理结果不含新增权限分支或 hook，原各 flags 的访问掩码与行为保持原值，并验证 QA 类/JNI/符号不存在。
4. 设备：先完成 R1、本次 fresh 前置门、真实 typed JNI；再仅跑精确一个 tamper 方法，要求真实测试开始/结束、ADB=0、唯一 OK (1 test)、0 fail/error/skip，原阴阳组断言都实际执行。既有门失败不得继续。
5. 独立代码/证据审核关闭首片后，只取得后组计划入口；经各组精确补审与冻结后，再按 INLINE→HANDSHAKE→KILL→CROSS 执行；未实现、超时、缺外部条件逐项记 NOT_RUN/BLOCKED。19 项全通过仍需随后 Candidate 的非注入产品矩阵与原 S2 验收，才可进入原 S3。

## 运行、撤销与外部条件

- 仅显式授权 serial=`100.89.227.112:5556` 本轮实际设备；既有允许地址仍需精确身份绑定。5555 和旧 5554 拒绝，所有 adb 必须 `-s`，不运行 connectedAndroidTest。禁止 uninstall、pm clear、改 SMB 配置或停止用户任务。
- QA app/test 与 Candidate 在每次 install 前重算 SHA/证书/唯一 universal；install-r 后 pm path 唯一 base 回读 bytes SHA。比较 firstInstallTime、SMB 配置和可信 Registry；未知状态不默认相等。ReleaseCheck 本地全 split 扫描不安装。
- READY 只输出 scenario/phase/PID/本轮非秘密相关号，不输出 capability/token/key/原 marker；主机匹配实际当前 PID 后才能执行表内已批准动作。没有 READY 或 PID 漂移不 kill；不扩大到同 UID 其他进程。
- 严格沿 8/5 865–874 行固定 deadline/watchdog/EXPECTED_INSTRUMENTATION_ABORT/一次本轮精确 QA 超时清理合同；超时先 UNKNOWN 留证，确认远端状态后整轮 FAIL/BLOCKED，禁止重试刷绿或安装 Candidate。该例外不授权停止用户任务。
- HANDSHAKE 后组先核现有第二 SMB 客户端、既有凭据与 owned 目录固定 rename 能力；当前仅证据待补，6 项未运行。可在既有授权边界内选择最小普通技术接线，经后组计划审核后实施，不因缺接线就新增用户授权硬门。若现有条件确实不足，再据实际证据记 BLOCKED；不擅增账号/服务或改 NAS 锁、共享配置及系统安全设置。
- KILL/CROSS 必须有本轮 READY/旧 PID 消失/新进程 verifier 完整证据；跨工件后再执行 `CandidateSeamIsolationInstrumentedTest#qaMutationEntrypointIsAbsent`，不得用 Host 或本地扫描替代设备拒绝。
- >4 GiB、NO_SPACE、真实外部冲突、播放并行、secure-window/人工触控及最终 fatal/ANR 等原 Candidate 外部门仍按原合同单独执行；资源/权限/人工条件缺失则明确 BLOCKED，不制造满盘、改配额或借 tiny fixture 宣称通过。
- 每场景保留真实命令/退出码/测试计数、app/test/Native SHA、身份摘要、目录完整集合与逐文件 SHA、可信 Registry 状态和前后差异；敏感值只在进程内验证，不输出正文/key/capability。失败保全 owned 残留，不清真实用户数据。
- 本计划冻结时没有实现、构建、设备或 Git 操作；不改变当前串行推进的 R0 Host/构建/R1。现有 19 Ignore 和 runner BLOCKED 在相应真实实现/执行前如实保留；首片计划 PASS 不代表代码、测试、R1、整 S2 或最终交付 PASS。

## 审核与来源索引

作者外 R1 为 0 Critical / 1 Required，保留其真实 CHANGES_REQUIRED；V2 只修正真实 SMB 后端组合权限，R2 为 0 Critical / 0 Required、PASS_LIMITED_PLAN_REVIEW。Local C4 接纳仅首片，当前 C5 不覆盖后组。审核原文和 V2 草案逐字节归档于 `docs/provenance/delivery-20261019/s2-plan/`，不夹带工件或秘密。

| 来源/归档文件 | SHA-256 |
| --- | --- |
| V1 草案（由 R1 原审核 target 绑定，不重造旧副本） | `99233932AD55833D7D846CBD2C60EE9C840B9793508971428F0C2C7E957FC6CB` |
| `s2-fault-matrix-supplement-draft-v2.md` | `61F8AD83BC4E51F0A017B062F85C5D9575D6034D5ED4D4E41AEF12074217CAF0` |
| `s2-fault-matrix-independent-review-sol61-xhigh-1019-r1.json` | `9A546A7665DED1728B4989F8B4AA92776FBEE90071BB5BC4C94EEF879CA6EF7E` |
| `s2-fault-matrix-independent-review-sol61-xhigh-1019-r2.json` | `A620EEF818AE86DEB83FAB52171289E39DE95C901E0E09533972159F4F5495D7` |
| 旧 10/11 计划 V11（本次保留原字节） | `9C315B8A2C89E1483B2BE87B5699FA6F6FFB53F9160B576B723164AC7FF6A2B0` |
| 旧 10/18 启动恢复计划（本次保留原字节） | `E174E4D73883E9C4051F81B41D70320A7836F9C5ED2A9C4F246700F3E2849261` |
| `main.cpp` 本次待改来源 | `6EBFF954677659381DF3D3D33E9CDF0F60A96879D72D4EA06C939D8581092645` |
| `smb_stream.cpp` 本次待改来源 | `92301D1FAFB34183B5B0191F0247A9643569613D5BBD0C8417B6E94DD7EDCD8B` |

实施前重新绑定首片全部实际源码及输入摘要；来源变化需判定是否影响既有审核，不拿本表历史摘要冒充当前源码。
