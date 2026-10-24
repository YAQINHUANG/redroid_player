# R1 phaseTwo 固定四条当前进程只读诊断计划

**修订历史:**

- V8 (2026-10-21): 勘误 marker-rebind 调用栈第 305 行：它定位到 `_inactive_activity_records` 的非 Home 引用检查，不是 305 条记录。

- V7 (2026-10-21): 补记两次只读 Activity 入口在身份前置失败/超时、未读 activity 的实际结果及其纯 Host 测试与 0C/0R 方法代码复审；旧 UNKNOWN 不重开，R1/S2/RC/Final 仍 BLOCKED。

- V5 (2026-10-21): 记录 normal-reentry 47 项离线测试和作者外 0C/0R、一次 root GO 后的 UNKNOWN 结果及新进程 as-of 身份；后续同 PID 日志只读补充计划尚待审核和实施。

- V6 (2026-10-21): 记录同 PID 日志补充实际只闭合单批次且不救原 UNKNOWN；记录 marker 重绑离线/AndroidTest APK 门及唯一设备 attempt 在 `pre_business` 的 UNKNOWN。Activity 原因仍未证明，恢复与整体交付未通过。

- V4 (2026-10-21): 合并本批原 phaseTwo UNKNOWN、Host-only activity gate RED/GREEN 与 0C/0R、未重建工件绑定及当日只读设备事实；normal-reentry plan V2 已通过计划评审并建立两文件实现 Freeze，但行为测试、实现复审、设备 GO 与整体交付仍未通过。

- V1 (2026-10-20): 绑定 V2 计划、C4 时钟裁定、作者外 0C/0R 审核和新 C5 Freeze；冻结范围内接线实施获准推进。

## 当前裁定与状态

phaseTwo 已由新 C5 单独冻结为有限的 L2 测试基础设施范围：

- `FREEZE_REFERENCE=C5-R1-EXACT-FOUR-PROCESS-REBIND-20261020-32db9a04-V1`
- `IMPLEMENTATION_SCOPE_X=X-R1-EXACT-FOUR-PROCESS-REBIND-20261020-32db9a04-V1`
- Freeze 基线：分支 `codex/tl-perf-01-stage1-20260903`，HEAD `32db9a0440f7a5ba237477dafdacb7399239a961`。
- V2 计划与 C4 时钟澄清经作者外计划审核为 `PASS_PLAN_ONLY_V2_PLUS_C4_PHASE_DEADLINE_CLARIFICATION_0C_0R`；此结论仅覆盖计划。
- 原 phaseTwo attempt 已实际运行并在 `pre_business` 以 `BUSINESS_ACTIVITY_ACTIVE` 停止，状态 `UNKNOWN`；它没有 launch、安装 test APK、attach instrumentation 或读取 marker，旧 attempt/admission 与一次预算保持永久消耗。
- 10-21 另有独立 Host-only activity gate Freeze `C5-R1-BUSINESS-ACTIVITY-HOST-GATE-20261021-32db9a04-V1`。A03 RED 符合预期，最终 43 项离线行为测试 exit 0、1.548 秒，原 31 项断言保留；作者外代码复审 `PASS_LOCAL_HOST_CODE_REVIEW_ONLY`、0C/0R。该结果不更新本计划的 PID、原 attempt、Freeze 或设备授权。
- 此前 Kotlin marker 43 项、admission 85 项、旧 Python 31 项离线测试及 test APK 96DE 的本地构建均为有限本地 PASS；11 项绑定中 9 项当前未变，ABC6 App Debug 与 test APK 96DE 沿用原产物证据。新 Host gate 未运行 Gradle/Native 构建，未重建 APK；正式 Android instrumentation、设备附加仍未完成。
- 设备动作还需上述本地门通过并由 root 给出单独执行 GO；本 C5 不构成设备准入或诊断通过。

StageOne 的唯一一次正常 Launcher 已在 2026-10-20 07:58:49Z 执行，启动预算永久消耗。原 180 秒窗、
恢复终态仍为 `UNKNOWN`；本计划不开新启动、不重开原窗口、不追认旧事实，也不授权启动或重启生产 App。
旧 PID `9073` 的 Freeze 不能套到本计划的固定新进程身份。

## 输入与来源绑定

六份 JSON 的逐字节副本和哈希见 [phaseTwo 证据清单](../../provenance/delivery-20261020/r1-phase-two-plan/manifest.json)。

原 attempt 绑定 controller/test SHA-256 为 `E32D677B1E2A7BDBFA4A8130540EB7F0B3FF3A31C01ECD6405B2A91E547818B0` 与 `B4EA64D03678FB8364BFDE3A48C01FABA80BD1DFE72D87D87CEE2BA44BF85CA6`；这两项仍按原 10-20 `manifest-draft` 记录为旧输入。10-21 最终 Host gate source-review-only 副本 SHA-256 为 `616AC6E60DBE8C1845F4D5CF0804E5BEA5C829C765105BAEA2F7326B11194F5B` 与 `2B854391F81130807227770DA4C621E75BC113F28E73ED99251A5626084FDDDA`，不回写旧草稿、不替换原 attempt 的绑定，也不作为正式产品候选；复制状态见本日归档。

- phaseTwo 拟稿 V1：`80AC8E3F4B9885C3E2663CB2B3B926D0FB885A6AB5E97EC6AD9C5F726B5DAE65`；其独立评审 V1 为 `0C/2R`，原件保留。
- phaseTwo 拟稿 V2：`3D92D40B28A72E4E67E2DAF9DE434CB955C6B7F53B3EA676B83030DA6C6EA90A`。
- C4 时钟澄清：`D490B6B5A67A2870CC9B4441B0666F68DD523D35AF8C49549A05109096F34411`。
- V2 作者外审核：`4387E32A7F80695112E28BEE2B9A9E8320810E0E9899B812FEB8EA455A90BD1D`，0 Critical、0 Required。
- 新 C5 Freeze：`1CD023EA697DDFE3A0CDB4082F232E7BA2D46F508DF52D9B5E35AADB1E51E332`。
- 10-21 Host-only activity gate 使用独立 Freeze `C5-R1-BUSINESS-ACTIVITY-HOST-GATE-20261021-32db9a04-V1`，SHA-256 `0F2D3E59981B6CDBAF04C7576A6162C5333DF7EA415C7F201017CB5FE9F23CFC`；它只覆盖 Host controller/test，不修改本计划的 Freeze、旧 attempt 或设备准入。

原 V1 草案和 V1 评审保持不变。当前技术合同由 V2、C4 澄清、V2 评审和新 C5 共同绑定，
不得把 V1 的旧 PID 或旧 Freeze 当作新进程准入。

## 固定身份与四条记录

唯一目标为 `100.66.1.2:5556`、Android `user0`、包 `is.xyz.mpv`、UID `10100`、PID `55760`、
startTicks `6527092`、cmdline `is.xyz.mpv`，boot ID `4c69afd1-16e1-4c18-8509-8c1903427cde`。
这些是 Freeze 绑定值；设备入口仍须在同一新鲜组合采样中逐项重验，任何缺失或漂移即停止，不能换 PID 继续。

Registry 必须恰为原四条、583 字节，整体 SHA-256 为
`4cc74259c6c4ba93ea3af5f5d91d51214248b62cd7b65dfe54cd3b1139e728f4`。按原顺序的记录 SHA-256 为：

1. `6b006a96d6bf709482383ab5ec46f080e85d2e94480744ff1ddaae9da02c5612`
2. `99b4ae83cade3f49bcae9ea7159c52de4088d0609a06e6b21d5e0d5a904fd8ca`
3. `c114edb614c4cd25d4d33d84f18a5a5a77789991ec0bb753a1c80a2334a8e81a`
4. `f35869eefbe51a52846140686eea84a0b1e95537c1fae090a7de150b55ce2ad7`

SMB 配置必须为原 939 字节、SHA-256
`e484bb3362d021e7fb154c03f170ba71b3f3f209a3bcb530faa5b21d64584998`。key、配置和 lock 只允许在内存
及必要元数据中做同窗身份与稳定性检查；不得输出 key、复制原文、清理或改写配置。

## 冻结文件范围

本次允许的六条辅助路径为：

1. `github/mpv-android/app/src/androidTest/java/is/xyz/mpv/archive/R1RetainedReadOnlyInstrumentation.kt`
2. `github/mpv-android/app/src/androidTest/java/is/xyz/mpv/archive/R1RetainedMarkerParser.kt`
3. `github/mpv-android/app/src/test/kotlinHost/is/xyz/mpv/archive/R1RetainedMarkerParserHostTest.kt`
4. `github/mpv-android/app/src/test/scripts/build_r1_retained_readonly.ps1`
5. `tmp/data/delivery-20261020/r1-phase-two-01/phase_two_once.py`
6. `tmp/data/delivery-20261020/r1-phase-two-01/test_phase_two_once.py`

实现限于精确进程身份、预算换算、现有 manager 的只读观察、共用准入与一次组合入口。保留原四条循环、
四条有序摘要、原进程/Native/只读防护。测试脚本只支持这一固定命令序列，不得扩成通用重试、子集或捕获框架。

生产 Native、App 正常代码、Registry/Gate/锁实现、格式、队列、Gradle、普通 runner、第三方仓均不在本次范围；
不加取消功能，不改生产 Native deadline，不更改四条数量或其 SHA 门。

## 只读模式与业务边界

每条记录严格按现有 `D`（`SmbMutationCoordinator.global`）再 `C`（`SmbConfigRuntimeGate`）顺序串行读取。
等待受同一剩余预算限制；不得改锁、在挂起或 Native 调用期间持 Registry 文件锁，或在诊断外层额外持有 `C`。
每次 Native 调用前重新核对进程、四条记录和目录身份，再使用原目录 guard 与同句柄检查。

首次 Native 调用前、每条持锁后以及 marker 到 temp 元数据调用前，只反射读取当前已有 `managerInstance`：

- manager 为 `null` 时仅表示该进程没有现存 manager；不得调用 `getManager`、构造 manager 或启动业务。
- manager 存在时要求快照中没有 `QUEUED`、`RUNNING`、`AWAITING_CONFLICT`，并且 `activeTaskId` 为空且前后稳定。
- 即使快照全为 `CANCELED`，只要 `activeTaskId` 非空仍拒绝；反射失败、类型或实例漂移、任何活动均首错停止。

此局部 `D→C` 读屏障只约束对应恢复和已知事务，不是全局写屏障，不证明所有记录或 NAS 空闲。
不得读取 temp 内容、final backup 或列目录；成功语义仅为固定四条的当前只读观察。

## 时钟与单次组合入口

主窗口固定 180 秒，从第一次真实设备读取前记录的同一单调时钟起点计时；事实附加时最旧样本不超过 60 秒。
普通查询每条最多 15 秒。以该主窗口实际剩余 `R` 毫秒计算：

- `nativeBudgetMs = min(120000, R - 20000 - 5000)`，必须大于 0。
- 唯一一次 `am instrument -w` 的等待上限为 `nativeBudgetMs + 5000`，且不得超过 `R - 20000`。
- 不新增 `R >= 145000` 这类最小窗口门；参数构造也从同一预算扣除，不重采样、不延长主窗。

BOOTTIME 换算得到的 elapsed 截止只阻止下一 JNI/诊断步骤。原 Native 仍使用 MONOTONIC；设备 suspend 时，
已进入的同步 JNI 内部操作可能继续。晚返、超时、缺终态、身份漂移或预算越界均为 `UNKNOWN`，执行必要资源清理，
不声称已取消在途 JNI，不做后验救回、不补发命令、不另开窗口。

组合入口必须先独占消费该次 attempt，再在同一 180 秒窗口内完成新鲜身份、key/lock/config、Registry/HMAC/schema、
四条摘要、业务活动、Native/映射身份的前验；任一步失败即停止。仅在前验完整且预算足够时，才安装新 test APK，
并按固定组件、参数和 nonce 执行唯一一次 `am instrument -w`。不能安装或重装生产包、启动 Launcher、
强停进程、重启目标或绕过进程身份检查。安装或附加导致目标身份变化时即记 `UNKNOWN` 并停止。

只有诊断及时成功且具有完整 terminal 结果后，才可在原主窗口的预留 20 秒内做固定后验。后验普通查询仍每条不超过 15 秒；
迟到、am 等待超时或后验无法在预算内完成均为 `UNKNOWN`，不能用迟到读取补证。

## 实施前测试、构建与设备门

以下均是进入设备门前的必需证据；计划审核的 `0C/0R` 不替代这些门：

1. 共用身份准入对精确 `55760/6527092/10100/user0/boot/cmdline` 通过；旧 `9073`、PID 复用、身份不符、
   非规范参数或缺参必须在零 JNI 下拒绝。
2. 共用预算与时钟行为测试覆盖 `R=25000` 拒绝、`R=25001` 实际过期拒绝、`R=140000` 得到
   `115000/120000`、`R=145000` 得到 `120000/125000` 及封顶；验证 15 秒普通查询、唯一 `am` 例外、
   BOOTTIME/MONOTONIC 偏移、suspend、超时晚返和过期后零后续步骤。不测试或宣称在途 Native 被硬取消。
3. manager 不存在时不调用工厂；无活动才通过；三类活动状态、`CANCELED` 但 `activeTaskId` 非空、
   反射失败与实例变化均拒绝；实际共用判定须出现在所有规定检查点。
4. 离线 fake transport 验证组合入口 fail-fast、180 秒总窗、60 秒事实年龄、固定安装/附加顺序、
   四条和摘要重排/漂移拒绝、文件身份变化拒绝、并发或重复 attempt 仅一个赢家且不重发。
5. AST 复用验证确实调用原 parser 纯函数且不执行原模块顶层 main；原 43 项 marker parser 回归真实重跑。
   原 Native 源码、ELF、依赖和 Host 结果只有逐字节未变时才能沿用，任何 Native 变化都回到计划审核。
6. 执行 `:app:assembleDefaultQaAndroidTest --dry-run` 并审核实际任务图，再做标准构建；原 App packaging
   必须实际 `UP-TO-DATE`，原 App/QA/Native 摘要须保持。独立核对新 APK 的 manifest、runner、DEX、签名、
   唯一 wrapper 和 Native 条目来源；若重建生产 App 或 Native 即停止。
7. 作者外代码、行为测试、APK 和固定 argv/工件复审达到 `0C/0R` 后，Local Codex 才能复核全部门并另给
   一次性设备执行 GO。Host、构建和 plan review 均不能代替新鲜组合设备准入。

### 2026-10-21 当前门状态

本轮 Host-only activity gate 已通过其 RED/GREEN 与局部源代码复审，具体来源和哈希见[本日归档](../../provenance/delivery-20261021/activity-gate/manifest.json)。它只覆盖两个离线 Python 文件；没有重跑 AndroidTest、没有重建 APK/Native，也没有执行设备命令。10-20 的 phaseTwo attempt 已消费并保持 `UNKNOWN/BUSINESS_ACTIVITY_ACTIVE`，不因本地门通过而复活。

normal-reentry Launcher 前，10-21 `100.89.227.112:5556` 的一次只读 `pidof is.xyz.mpv` 返回无 PID，不能继续使用 Freeze 中旧 PID `55760`。同日包身份读取匹配原 `user0`、boot ID `4c69afd1-16e1-4c18-8509-8c1903427cde`、Android ID SHA-256 `5AFBEA618C64452B9B07FB723F57874342FD4EF615ACC30783B26D4716A9B192` 与 ABC6 APK，但采样窗口约 43.5 秒、超过 40 秒上限，只能记录为 `READONLY_FACTS_CAPTURED`，不是新鲜准入。scrcpy 只显示 Android Launcher 帧，不能证明恢复或系统健康。

独立 normal-reentry plan V2 `tmp/data/delivery-20261021/r1-normal-reentry-plan/plan-v2.json`（SHA-256 `9C21AF8B915EAF89DFBEFB2C3CA4D2FC77ECE5EEC678066B156CB93CF256C036`）经作者外计划评审 `PASS_PLAN_FOR_IMPLEMENTATION_FREEZE_ONLY`、0 Critical/0 Required，R01 关闭；实现 Freeze `C5-R1-NORMAL-REENTRY-20261021-32db9a04-V1` 限定两个新 Python 文件。源码 SHA-256 为 `4CC7F4761192473BF37903FD9F22DC2782CBF98195E92706DE2209A323C8BD53` 与 `F2E064AAF3385C7BB60A9445EFC5EEA0D9AD3A18631343DDC86AAE3946196149`；47 项离线测试 exit 0、25.433 秒，作者外代码复审 0C/0R。root 对单次 normal Launcher 的 GO SHA-256 为 `CFA00BA419413F4FC41DA230F76B8E5AFFDFE0B382694E021A3B809A99472047`，admission SHA-256 为 `123E385AB0A5EAD029A42411380DCC545DA89413E9C7DEF296FA0F245B038A79`。唯一外层调用于 `2026-10-21T02:33:47.4426103Z`–`02:34:10.5813881Z` 完成，23.134 秒、exit 1；结果 `UNKNOWN/RECOVERY_LOG_SCOPE`，失败阶段 `post0_logs`，仅观察到新 PID `5361`/startTicks `13219078` 的 as-of 身份，无 `postRegistry`，恢复终态仍 UNKNOWN、NAS idle 未评估。该次尝试不是本计划原 phaseTwo attempt 的重开，也不是恢复、S2 或产品 PASS。随后同 PID 日志补充三条只读命令耗时 1.682 秒、exit 0，结果 `AS_OF_LOG_FACTS/LOGGED_SINGLE_BATCH_CLOSED`；原四条日志均为 preparation/native_return 0、response 20 并 retained，clear 为空，原窗口/upper 仍 UNKNOWN，未做 Registry/NAS 后验验证，不能救旧 UNKNOWN。详见[log-scope 归档](../../provenance/delivery-20261021/log-scope/manifest.json)。

独立 marker 重绑计划 `1052A7B18CA6D94DFAAA13959243E919FBF15274E7EBFBB1A6A72550F44CBCAB` 经作者外审核 0C/0R，Freeze `3E36522A4A9A5CA3A5FDF3E5926CDC0BD4E5514FA7DFAD3E8293749E881A4763` 只覆盖五个测试/runner 文件及 PID `5361`/startTicks `13219078` 重绑。Kotlin parser 43 与 admission 94 为独立 GREEN 组（此前精确身份 RED 按预期）；Python 45 项 exit 0。TaskGraph 0C/0R；标准 AndroidTest APK 离线构建 58 秒，58 tasks 中 4 executed/54 UP-TO-DATE，test APK SHA-256 `A6C3F93546DC84E8DB42E4E066440093CDD2409BFF7E9DC961DF8C7003C8FB28`（717159 字节）。26 项非 AndroidTest 任务 UP-TO-DATE，`packageDefaultQa` 不在 task graph；生产 ABC6/Native 未变。作者外代码复审 0C/0R。

root GO `D39BAA305DE15C139AF72E7C898077FEC55C1ACBD154AA2C9FA6C40C1C4B0BA9` 和 admission `B13D3FE8E224AEE06F329880ADA538DEDCF3C783032E5DFFE493557CC208C2BB` 后唯一执行 12.528 秒、exit 2，result SHA-256 `F1B96A3DD53AA6341D5D50ADFD20B3E6F0633530E2467689EC76FF4A2BF37D36` 为 `UNKNOWN/BUSINESS_ACTIVITY_ACTIVE`、`pre_business` 停止；15 条前验均 exit 0，launch 未发生。前 HMAC 核实原四条 Registry；调用栈定位到 `_inactive_activity_records` 第305行的未被同一 ActivityRecord 包围的非Home引用检查；原raw及具体component未知。没有 post Registry 验证，未安装 test APK、未 attach JNI/instrumentation、未读取 marker、未清配置或 Registry。下一步仅准备最小 Activity 白名单只读定位，尚未实施或审核，不改 guard、不重跑旧预算。见[marker-rebind 归档](../../provenance/delivery-20261021/marker-rebind/manifest.json)。

随后两次只读 Activity 证据入口均在读取 activity 前停止。Activity reader 源码 SHA-256 为
`5097D45BE18E20CBA3D04E3BE25E5F1DE31FD1653841CE014280210F7DD35415`，测试 SHA-256 为
`A7D5192AE4FA1FE4069E48E75F51855CE4C6C07A3E2FD28EB2FA28E7A56B2722`；4 项纯 Host 测试 exit 0、0.083 秒，
作者外方法/代码复审 SHA-256 `E9AC6945C9C0FDE05102492497E7A0F0BFEB0A09C4405BA1D0E149019633C400`，0C/0R。
唯一入口用时 2.514 秒、exit 1，结果 SHA-256
`DE5E30D40D163EA5C1B5A79DD66907A1C9F463CCC5E57024DFEB90F83D9EFA4F` 为
`UNKNOWN/IDENTITY_SCHEMA_OR_USER_PID`，停于 `identity_before`。离线比对确认 stdout 只有
`USER\n0\n\nPID\n` 的 12 字节前缀，没有 App PID 值；原因未知，不据此判断崩溃或设备健康。

不依赖 App PID 的 system reader 源码 SHA-256 为
`B854B9C65BA46C65735D9AE69609A3309A8267E60C65C33601525B20FA862F3D`，测试 SHA-256 为
`0571C066459E6B9EDB4D5D6D4CD356729B1C85A3BBF410EE8928BF73610F4DDC`；4 项纯 Host 测试 exit 0、0.028 秒，
作者外方法/代码复审 SHA-256 `B3B2C452FDFCE52E3EF032F31FD6785E193B6F57E4047C515FAF74315808986D`，0C/0R。
唯一入口用时 8.199 秒、exit 1，结果 SHA-256
`FB4ED34B535FCEC03B2417C2A361AA88A537288EB026EBBDEB4126A197913219` 为
`UNKNOWN/COMMAND_TIMEOUT`，停于 `identity_before`；未读取 activity，无 `firstReject` 数据。

本机 `adb devices -l` inventory 仅记录本地状态，未发 device shell：`100.89.227.112:5556` 为 `device`，
`100.66.1.2:5556` 为 `offline`；在线不表示 shell 可用，当前证据不能归因 Windows 内存或 NAS。
两次结果不救回 phaseTwo、normal-reentry 或 marker-rebind 的旧 UNKNOWN/预算；本批未安装 App/test APK、
未 attach JNI、未启动 App、未修改 SMB/NAS。归档见[activity-evidence](../../provenance/delivery-20261021/activity-evidence/manifest.json)
与[system-activity-evidence](../../provenance/delivery-20261021/system-activity-evidence/manifest.json)。
设备身份门仍受外部失败/超时阻断，`GATED_CANDIDATE_SHA=NOT_CREATED`，R1/S2/RC/Final 和整体交付 BLOCKED。

## 失败处理与未完成门

首错即保留本地错误、实际 argv、时间、退出码和摘要并停止；不重采、重试、补发、换目录或降低断言。
不得再次启动正常 Launcher、清除记录、修改 SMB/key/config、强制取消或停止应用、写 NAS 或操作 5555。
新 APK 和设备状态如形成则保留待处置，不覆盖旧证据。

当前状态：原 phaseTwo C5 与一次 attempt 保持不变，原 attempt 在 2026-10-20 以 `BUSINESS_ACTIVITY_ACTIVE` 停止，
恢复终态和 NAS idle 仍分别为 `UNKNOWN` 与 `NOT_EVALUATED`。独立 Host-only activity gate 已完成 A03 RED、43 项离线
测试 GREEN 和 0C/0R 局部代码复审；它没有完成正式 AndroidTest 构建、instrumentation、设备准入或 marker 诊断。
新正常启动计划 V2 已通过作者外计划评审并完成两文件离线测试及 0C/0R 作者外代码复审；一次 root GO 后的实际结果仍为 `UNKNOWN/RECOVERY_LOG_SCOPE`，后续日志范围补充只记录一批 as-of 事实，不救旧 UNKNOWN。新 marker-rebind 尝试也为 `UNKNOWN/BUSINESS_ACTIVITY_ACTIVE`、停止在 `pre_business`；Activity 原因未证，未发生 install/JNI/marker 诊断。随后两次只读定位均在 `identity_before` 前置失败或超时，未读取 activity；设备状态问询仍 pending，尚无新 GO。不改 guard、不重跑旧预算。R1、typed JNI、S2/19 Ignore、F02/F03/T01/T02、RC/Final
与整体多端交付仍未通过，`GATED_CANDIDATE_SHA=NOT_CREATED`，`UNATTENDED_MULTI_ENDPOINT_DELIVERY=BLOCKED`。

## 来源

原始 JSON、大小和 SHA-256 见[不可变归档](../../provenance/delivery-20261020/r1-phase-two-plan/manifest.json)。
10-21 Host-only activity gate 与只读状态的原字节 JSON、最终 source-review-only 副本见[独立归档](../../provenance/delivery-20261021/activity-gate/manifest.json)；独立 normal-reentry 的原字节 GO、admission、result、外层 receipt、47 项测试摘要、复审和源码副本见[normal-reentry 归档](../../provenance/delivery-20261021/normal-reentry/manifest.json)。原 10-20 `phase-two-local-verification/manifest-draft.json` 保持草稿且未覆盖。
Freeze reference 为 `C5-R1-EXACT-FOUR-PROCESS-REBIND-20261020-32db9a04-V1`；V1 拟稿与评审保留为前序记录，
V2 计划、C4 时钟澄清、V2 独立评审与 C5 Freeze 共同构成本计划的现行依据。
