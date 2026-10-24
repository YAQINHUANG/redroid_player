# 项目进度事实源

<!-- 事实源保留哈希、表格和历史证据长行，按文档约定豁免 MD013。 -->
<!-- markdownlint-disable MD013 -->

**修订历史:**

- V322 (2026-10-22): 记录 7z 分卷逻辑流独立范围的 Native/Host、相关 JVM、Android QA/Debug 有限本地结果及最终 Android 独审；保留原始失败与未接纳分类、五卷样本边界和源输入身份；区分文档/Root 总本地接纳待完成与仍阻断的设备、候选和全局交付门。

- V321 (2026-10-21): 记录 Root directory identity 有限本地代码、JVM 与 x86_64 Debug 门的最终接纳和独立复审；区分旧计划快照、保留的失败/校验器错误、未接受的 Universal 包及仍开放的设备、候选和全局交付门；插入解压多卷与中文密码 tests-only Stage A 当前计划状态。

- V320 (2026-10-21): 按作者外文档复审修正 S3 历史时点、root 请求/响应字段表述和范围身份；将 root 归档状态限定为计划、条件 Freeze 与 C6 Issue #23 证据，并记录 Issue OPEN、实现/测试仍未开始。

- V319 (2026-10-21): 记录 S3/F-02 amendment 定向与完整 QA JVM 结果、作者外代码/测试复审及精确证据归档；保留旧 full-01 失败和 root-directory identity 独立 scope 未实现/未运行状态，设备与最终交付门仍未关闭。

- V318 (2026-10-21): 记录本地完成顺序补充 Freeze：S3→S4→S5→S6 串行本地闭环已准入；【该补充 Freeze 签发时快照】S3 正准备首个真实行为 RED，当时尚无本片 RED、测试 PASS 或实现完成结论，后续执行结果见 V319 和当前检查点；保留 R1/S2 设备、19 项未实现测试及最终交付门。

- V317 (2026-10-21): 勘误 marker-rebind 调用栈第 305 行：它定位到 `_inactive_activity_records` 的非 Home 引用检查，不是 305 条记录。

- V316 (2026-10-21): 记录两次只读 Activity 入口均在身份前置失败、未读取 activity；补充各自 Host 测试与 0C/0R 方法/代码复审、仅本机 ADB inventory 的事实。旧 UNKNOWN 与预算不重开，R1/S2/RC/Final 和整体交付仍 BLOCKED。

- V315 (2026-10-21): 记录同 PID 日志补充三命令实测及原四条记录仍 retained；新增 marker 身份重绑的 RED/GREEN、APK 构建与代码复审证据，以及设备 attempt 在 `pre_business` 以 UNKNOWN 停止。活动原因未证，恢复和整体交付仍未通过。

- V314 (2026-10-21): 记录 normal-reentry 47 项离线测试与作者外 0C/0R、一次 root GO 后的 UNKNOWN 设备结果和新进程 as-of 身份；恢复终态仍 UNKNOWN，后续同 PID 日志只读补充计划尚待审核和实施。

- V313 (2026-10-21): 合并本批进展：记录原 phaseTwo 的 UNKNOWN 结果、Host-only activity gate 的 RED/GREEN 与 0C/0R、9/11 源绑定未变及 APK 未重建、当日 5556 只读事实，以及 normal-reentry plan V2 通过计划评审并建立两文件实现 Freeze；行为测试、实现复审和设备 GO 尚未完成，R1/S2/RC/Final 与整体交付仍未通过。

- V310 (2026-10-20): 记录 phaseTwo 固定四条局部只读诊断的新 C5 Freeze，以及 V2 计划绑定 C4 时钟澄清后的作者外 0C/0R；六条辅助路径获准接线实施，行为测试、构建、实现复审与设备门未完成，原启动窗和恢复终态仍 UNKNOWN，整体交付 BLOCKED。

- V309 (2026-10-20): 记录一次授权正常启动、原启动窗 UNKNOWN 及 Window02/03 有限只读事实；marker、恢复终态与 NAS idle 未证明，phaseTwo 仍待修订和审核，整体交付 BLOCKED。

- V308 (2026-10-20): 记录本地受限诊断工具终审 0C/0R、Host/Kotlin 与 AndroidTest APK 本地窄门；5556 无冻结 PID 身份，设备附加仍 BLOCKED，S2/RC/Final 与整体交付未通过。

- V307 (2026-10-19): 记录 R1 备用路由上传、保留数据安装和单次恢复观察；仅安装子门通过，4 条可信记录仍残留，R1 为 CHANGES_REQUIRED，整体交付 BLOCKED；S2、typed JNI、RC/Final 未闭合。

- V306 (2026-10-19): 补记 R0 Native Host、Samba Host 与 QA/无 seam Debug 工件结果及其 0C/0R 有限复核；更新 5556 只读 R1 前置门并冻结 S2 首片 tamper 补充计划。实际 R1 恢复、typed JNI、RC/Final 与交付仍未完成。

- V305 (2026-10-19): 记录同源 Linux ext4 JVM 的 21/187/1155 三轮通过、原始用例身份多重集一致及 1914 个源文件/8 项冻结输入未变；R0 代码与 JVM 窄门通过，Windows 失败、Native/APK、R1/S2 与 RC/Final 状态仍未闭合。

- V300 (2026-10-18): 归档诊断轮 JFR、独立 Java NIO 原子替换复现、事后只读 ACL 与 Git 快照；限定 JFR 证据归属并记录 Windows 稳定性硬门，整体交付为 BLOCKED。

- V301 (2026-10-18): 记录用户恢复 Windows 来源诊断授权、Restart Manager 能力与 MoveFileExW 第 122 次拒绝；受限 ETW helper 仍在筹备，完整 JVM 验证门仍为 BLOCKED。

- V302 (2026-10-18): 记录冻结的受限 ETW helper/wrapper、独立离线准备审核与单次 OS UAC 等待；未运行实时 capture，软件交付门仍 BLOCKED。

- V303 (2026-10-18): 记录第二次 ETW 启动后的不完整采集、离线工具门修正与 Windows 系统调查止步；Linux 映射 V1 已通过计划级审核，V2 冻结字段及后续准备仍待完成，交付门未关闭。

- V304 (2026-10-18): 冻结 JVM Host 环境映射计划 V2；同源依赖准备与 Linux JVM 测试未运行，Windows 完整验证门与整体交付仍为 BLOCKED。

- V299 (2026-10-18): 记录 RS01–16 矩阵与 SMB 回归通过、全 JVM 3 项失败、独立审核 Required 及设备预检捕获未知；诊断仍待执行，交付为 CHANGES_REQUIRED。

- V298 (2026-10-18): 记录三份生产文件最小修复、RS-01 定向测试 GREEN 及 RS02–16 后续验证授权；后续计划和独立审核改用 Sol6.1 xhigh，整体交付仍为 CHANGES_REQUIRED。

- V297 (2026-10-18): 记录 Astra 对 V7/V5 的 PASS_PLAN_ONLY、对冻结计划的 PASS_FROZEN_PLAN_ONLY、Local C4/C5 接纳及 RS-01 真实行为 RED；最小修复已获授权，GREEN 待验证，整体交付为 CHANGES_REQUIRED。

- V296 (2026-10-18): 记录官方 CUA 通道恢复但旧 kernel os error 3 仍存、Web A 为 CHANGES_REQUIRED、Web B 仅完成预检，以及 Plan V7/Test V5 的窄审查结果和签名只读证据；恢复调用终态仍未知，Freeze、候选与交付门未通过。详见设备恢复检查点。

- V295 (2026-10-18): 绑定旧安装包 Manifest、classes6/8.dex 与 x86_64 libplayer.so 后，确认旧 APK 正常恢复入口缺少 Native 根/恢复目录准备；Native 静态条件为根未注册时 open 返回 3、recovery guard 转 20，旧 Service 仅 code 0/3 且 residualPaths 为空才清退。设备八笔实际调用/返回仍 UNKNOWN。旧包 Manifest debuggable=true，versionName 的 release 字样不是正式 Release 证明，source SHA 未知；当前 QA APK/test APK/Native SHA 独立归属，不是旧包或候选。独立工件绑定审计仅 PASS_ARTIFACT_BINDING_ONLY_NOT_SOFTWARE_TEST；末端只读仍为 8 条 Registry、配置未变、无 App PID/任务 ADB 残留；受限 crash buffer 最近 200 条无目标记录，不排除更早异常。V6 草案 + 测试交接 V4 本地静态预审 PASS/0C/0R，不替代 Web/C4/C5/Freeze 或测试。P Freeze pending、X NOT_CREATED、网页预检 BLOCKED；新测试/构建/安装未运行，GATED_CANDIDATE_SHA=NOT_CREATED，RC/Final 未完成，未 commit/push。详见 [恢复检查点](superpowers/reviews/2026-10-18-s2-device-recovery-review.md) 与 [resume-02 精简证据](provenance/delivery-20261018/resume-02/manifest.json)。

- V294 (2026-10-18): 追加设备 owner 的最终只读观察：正常进入 NAS 浏览并点精确 172 后仅见根目录 8 节点、0 可见错误、无播放；不能据此称 SMB 整体健康。相同 Registry 哈希对应此前 HMAC 已验证快照，观察窗口内 8 条 WRITING/COMPRESSION 未清退，恢复调用执行与结果未知，维护门 BLOCKED。UI 取证写入 /sdcard/window.xml，既存性未知且未移除，不能报告设备零写。旧 APK 包装读取在 CreateProcess 前被工具策略拒绝；后续 90 秒只读拉取终止于 12,517,376 字节 partial，SHA 不匹配且未重试。Astra 终审仅 PASS_EVIDENCE_CLASSIFICATION_ONLY / 0 Required。精简证据摘要及原始哈希清单见 docs/provenance/delivery-20261018/。
- V293 (2026-10-18): 归档 5556 旧安装包正常冷启动与约 56.7 秒后只读观察：Registry HMAC 有效但 8 条 WRITING/COMPRESSION 仍在，SMB 两配置哈希与修改时间未变；不判定压缩失败或恢复终态。10/18 用户恢复授权已取得，10/17 待授权为历史。新独立 P 的 Astra 审查仅 PASS_PLAN_ENTRY_ONLY / 0 Required；网页中继双入口初始化均被同一内核资源错误阻断。当前双门为 RECOVERY_PENDING + BROWSER_RELAY_PREFLIGHT_BLOCKED；S2/S3、19 个 Ignore、Candidate、RC/Final 均未关闭。详见 [设备恢复检查点](superpowers/reviews/2026-10-18-s2-device-recovery-review.md)。
- V292 (2026-10-17): testAPK-only rebuild exit 0、48 秒、2,424 输入前后同；新 APK `javap` 与 Astra 对 `classes4.dex` 的独立检查均确认 JUnit 入口为 `void`/0 参数，Astra 最终 `PASS_BUILD_ONLY_ARTIFACT`，关闭入口 Required 和 BUILD_ONLY_ARTIFACT 窄门，但不代表 JNI/设备运行或 S2 PASS。绑定新 test APK SHA=`7761C8E733EA0088DF20DFCDB7D9713D102C2241CC78003B9EEE8184E40B63FC` 与已构建 app/native/cert；旧 manifest 仍绑定旧 A415 测试 APK，不得重绑。variants-04 UTF-8 全字节等价并以 fake NDK exit37→PowerShell exit1 完成 controlled failure，原 03 的限制照实保留。shutdown hook 诊断在新成功构建后再现，保留自然退出证据和原 trace，不是构建失败。checkpoint 见 `tmp/data/delivery-20261017/checkpoint/git-state.json`，同一 branch/HEAD/upstream、远端 SHA 相同、90 个状态项、staged 为空、527/527 WIP 哈希相同。8 条隔离目录外 registry 数据恢复仍待用户授权；准入顺序为授权→正常恢复→fresh maintenance check→安装/测试并验证真实 JNI→S2 终审→S3。S3 仅只读预检可行、尚未准入；若用户未答复，不跨 slice、不执行 Git。
- V291 (2026-10-17): 归档用户对可连通 5551/5555/5556 安装同一份 fresh、已审核软件的明确授权；未安装，应用 APK 仍仅为 BUILD_ONLY/development、未过运行门，维护门未解除。A415 测试入口的末表达式问题已用显式 `Unit` 修正，源 SHA=`97CCEA33F3FB737C65529B0FB5C4B1D6ECAFF151FFC3D1C38FB75326F113DA06`；受影响 test APK 重编及 Astra 复审待完成。该问题影响测试 APK，不是应用 APK 编译结果。registry 中 8 条隔离目录外记录的恢复/清理未获授权，等待用户答复；设备无写入。
- V290 (2026-10-17): 补充 5551/5555 单次显式 `adb connect`：首选地址两端口均被 Windows 10061 拒绝，备用地址均显示 already connected 但 `get-state=device offline`；不据此推断设备身份，也未重试 5556。最新 A415 复核发现一个 Required：`runBlocking` 的末表达式 `Log.i` 返回 `Int`，不能作为 JUnit 测试入口的 `Unit/void`；撤销 V287 对静态 PASS/0 Required 的结论。当前记为 `BUILD_ONLY_KNOWN_TEST_ENTRY_REQUIRED`，显式返回 `Unit`、受影响测试重编与复审未完成；S2/F-01、Candidate、RC/Final 状态不变。连接证据 `multiport-readonly-20261017-02.json` SHA=`5F3808C4AE2BAB1B340FE195B1697481160E500257B4871E270FB2CE90F40AFC`。
- V289 (2026-10-17): 归档首选/备用 5551 与 5555 的一次性显式 connect/get-state 结果，并以最新静态复核更正 A415 状态：发现测试入口 Required，先前 PASS/0 Required 结论撤销；需要显式 `Unit` 后重编、复审。此前结果均保留为历史快照，不据此称测试或设备门通过。
- V288 (2026-10-17): 补充三个授权端口的 fresh 只读状态：100.89.227.112:5551/5555 均 `device not found`，100.66.1.2:5551/5555/5556 均 `offline`，只有首选 5556 为 `device`。5556 安装包仍为 versionCode 8046、SHA=`3bdf3683d0a73f06d9d9dae398eab8401957857a0d802de397ee2dd19a621df0`；无目标 app PID、Activity、Service 或 media session。用已存在 su 将 registry 只读取到内存解析结构，观察到 8 条候选记录，均为 WRITING/COMPRESSION，隔离目录布尔分类均 false；未读密钥、未验证 HMAC、未存原始内容，因此 registry 不可信且恢复状态未确认，`DEVICE_MAINTENANCE_GATE=BLOCKED_PENDING_USER_ACTION` 保持。未安装、启动、instrument、清配置或写 NAS/SMB。证据 `tmp/data/delivery-20261017/device-preflight/multiport-readonly-20261017-01.json` SHA=`B1AE265C5ADB02752E251923383507BC8D4DAD7F923A087AD9374F0E8BFCC481`。
- V287 (2026-10-17): Astra 对当前 V11 `ArchiveFaultInjectionInstrumentedTest.kt` 静态锁 A415…8B5D 最终审核 PASS、0 Required；该窄结论仍不代表编译、运行或设备门通过。variants-ndk-failure-03 只能证明 fake NDK exit37 到 PowerShell exit1 的失败保护；shim 的 Console.InputEncoding 未设 UTF-8，后续 Bash 注释字节乱码，因此不证明完整 Bash 后段控制流等价，修正夹具的 04 尚未运行。此前 qaseam build-01 因 wrapper 只读变量冲突准备失败、NOT_RUN；fresh build-02 已启动，session52036/prefix=`resume-20261017-qaseam-build-02`，结果未出。S2/F-01、Candidate、RC/Final 状态不变。
- V286 (2026-10-17): 补充 variants 受控失败夹具结果与当前 V11 androidTest 静态锁。第 01 次在 shim 编译准备阶段以 CS1504 失败、目标脚本未运行；第 02 次路径隔离未拦截实际 WSL，遇到空 NDK “no modules”失败，Gradle 未运行，不能记为夹具通过；第 03 次以受控 fake NDK exit 37 验证 PowerShell exit 1 传播，源码 Native 前后哈希相同，但 real NDK/Gradle/device 均未运行，只通过受控失败合同。androidTest SHA=`A41502767E8625B5E1398CDEB98386F594C8AEF1F4A0305E4B05ED0157AE8B5D`（2026-10-17 17:32:24 +08 锁定），修正路径别名、errorCode-only 计数及 identity-only 单字段负例；仍未编译/运行，Astra 代码终审进行中。S2/F-01、Candidate、RC/Final 状态不变。证据见 preflight V21 和新 review 归档。
- V285 (2026-10-17): 归档 Astra 对 logger/V11、379 JVM/56 Native、full Host 16 项的分范围终审摘要；10/15 typed 112/0/0/0 与 10/14 UNKNOWN_INTERRUPTED 归属不变。Native 原 metadata 保持 `PENDING_TRACE_REVIEW`，伴随 trace review 为 `PASS_NATIVE_TARGET_ONLY`；64 级目录控制的 peak_dir_handles/peak_all_handles 为 65/67，另记录 empty-active 新 GREEN 与合法 partial-commit/residual 结果。保护清单 527/527 同、未知 worktree 未遍历。V11 androidTest 已有代码但未编译、未运行且独立代码审核未完成；5556 registry 存在 1123 bytes，hash=`196da83e8c8893687b1cfdae8bdd472c58cdb9448b8a799a4f50b9fff2c6fe12`，维护门 `BLOCKED_PENDING_USER_ACTION`。variants fixture 与代码独审继续；S2/F-01、Candidate、RC/Final 未过，未 commit/push。详见新增 review 归档与 `tmp/data/delivery-20261013/resume-02/implementation-preflight.md` V20。
- V284 (2026-10-17): 记录恢复基线 branch/upstream/HEAD=`32db9a0440f7a5ba237477dafdacb7399239a961`、origin fetch exit 0、CodeGraph status/sync exit 0、staged 为空。10/14 JVM 旧 run 仍为 `UNKNOWN_INTERRUPTED`；10/15 typed target 已终态 112/0/0/0、exit 0（Gradle 6m49s），19 项 before/after/current hash 与 4 份 fresh XML 均匹配。10/17 related JVM 为 51 类 379/0/0/0、exit 0、2m29s，19 项输入哈希前后匹配；Native 56 target 已 compile/run/exit 0、56 项 0 failures、无 ASan/UBSan 诊断，输入、vendor 与 lib 哈希保持一致，deep resource control 为 65/67；full Host session 24117 已启动、尚无终态。SMB logger Required 修复后的受控 fake fixture 四种 business/logger exit 组合均符合合同，输入哈希前后相同；Astra 最终复核 PASS/0 Required，覆盖 logger Required 与正式计划 V11 接纳，不代表真实 Samba 或 S2 PASS。计划新增的 JNI androidTest 验证尚未实施或运行。C5/X 不变，F-01/S2、Gated Candidate、RC/Final 未过，UI 需求后延；未 commit/push。详见 `tmp/data/delivery-20261013/resume-02/implementation-preflight.md` 与 `tmp/data/delivery-20261013/s2/` 对应恢复、Native 和 logger 证据。
- V283 (2026-10-15): typed wiring 静态审核覆盖 8 个生产文件和 9 个测试文件，0 Critical/Required；两项 fixture 规范化 Required 已修复并独审关闭。10/14 旧 JVM run 为 UNKNOWN_INTERRUPTED，51 份旧 XML 不计 PASS；10/15 新 run exec55120 已启动且 RUNNING，19 输入哈希及资源门通过。Native related/56 Native/full Host 仍 NOT_RUN，JNI runtime 与 androidTest 路径未完成；C5/X、S2/F-01、Candidate、RC/Final 未过。详见 tmp/data/delivery-20261013/resume-02/implementation-preflight.md。
- V282 (2026-10-14): Native resource Required 的 55 项 RED 经绑定修复后取得 55/0 GREEN，Astra 动态复核 PASS，Local 仅关闭 Native target/resource 窄门；related Host、JNI typed、F-01/S2 仍未关闭。详见 `tmp/data/delivery-20261013/resume-02/implementation-preflight.md`。
- V281 (2026-10-14): Native identity 真实矩阵为 54 项、9 passed/45 failed，Astra 确认是有效 RED 而非软件 PASS；24 个输入哈希与 1,230 个 vendor 文件前后不变。Native 最小修复已获授权但尚无后续 GREEN，F-01/S2 未关闭。详见 `tmp/data/delivery-20261013/resume-02/implementation-preflight.md` 与对应 `s2/resume-20261014-native-identity-red-01-*` 证据。
- V280 (2026-10-14): 记录 Native header-only 计划 Astra 审核 PASS、Local 接纳 IMPLEMENTABLE 及五项实现约束；Native 未运行、Bridge/JNI 行为未改。5555 三份本任务暂存文件及两个空目录清理完成，5556 两路由仅有单次只读延迟比较；F-01/S2 未关闭。详见 `tmp/data/delivery-20261013/resume-02/implementation-preflight.md`。
- V279 (2026-10-14): UI/Manager/payload 定向 80/0/0/0、相关 51 类 376/0/0/0，Astra/Local 关闭窄门；5555 同设备替代路由成功安装旧 Debug 包。F-01/S2、Native/JNI 与候选门仍未关闭。详见 `tmp/data/delivery-20261013/resume-02/implementation-preflight.md`。
- V278 (2026-10-14): `resume-20261014-red-ui-manager-target-scope-01` 编译PASS、39项 32/7/0/0，13输入哈希前后匹配；failure-trace 已绑定，循环首失败后的组合未跑，不补 RED。5555/5556 只读在线；5555 原 E5B4 base 与旧任务目录残留已核，5556 base 为 3BDF…；两者 boot ID 相同但 Android ID/base hash不同，不能据 boot ID认同。3生产+3测试接线无 GREEN，S2未过。UI后续队列 SHA=`8D97BF1D484C5E0382DEC953225EAF690BD5A0460937E6CA08D64668A23F2949`，等待当前任务完成后另设范围/审查。详见 `tmp/data/delivery-20261013/resume-02/implementation-preflight.md`、`tmp/data/delivery-20261013/s2/resume-20261014-red-ui-manager-target-scope-01-metadata.json` 与 `tmp/data/delivery-20261013/resume-02/deferred-ui-request-20261014.json`。
- V277 (2026-10-14): 主 5555 fresh `connect/get-state` 只读核验仍被 Windows 10061 拒绝，状态为 `device not found`；未读取身份或 APK/远端三文件哈希，未推送或安装。上次已知 base SHA 为 `E5B4249F752B7EBB51DD537015648C00EDA86A2E7C65E0F7010024AA37102199`，当前不可复核；5555 安装授权已解除硬停但安装未成，唯一任务目录保留、本机无 owned 5038 server。下一 39 项 RED 资源预检仍为 `NOT_RUN`、13 项哈希锁定。另登记后续播放控制区需求队列，待当前任务完成后另定范围并审查，不并入当前 Freeze/X 或 Native/UIManager 修复。详见 `tmp/data/delivery-20261013/resume-02/implementation-preflight.md` 与 `tmp/data/delivery-20261014/device-5555-resume/`。
- V276 (2026-10-13): 5555 5037 host 连接单次 disconnect 后 reconnect 被 Windows 10061 拒绝，`get-state` 为 not found；备用 100.66.1.2:5555 单次连接失败，身份无法比对。旧 Debug APK 未安装；最后已知 base SHA 为 `E5B4249F752B7EBB51DD537015648C00EDA86A2E7C65E0F7010024AA37102199`，当前无法复核。唯一远端任务目录保留，本机无 owned 5038 server。capture/NUL 窄门 29/0/0/0、相关 51 类 356/0/0/0 经 Astra 终审 PASS；下一 39 项 RED 资源预检 NOT_RUN，13 项保护哈希锁定。外部恢复后先只读核主地址身份与 base SHA。详见 `tmp/data/delivery-20261013/resume-02/implementation-preflight.md` 与 `tmp/data/delivery-20261013/device-5555-readonly/`。
- V275 (2026-10-13): 5555 安装的隔离 ADB 5038、`push -Z` 续传仍失败：第 0 片 exact SHA 已核，第 1 片单次 120 秒超时且设备端确认不存在，停止于 1/44；未重组或安装，未确定单一传输根因。5038 owned server 已核验退出；旧 V8/V9/V273/V274 证据归属保留。设备与 S2 总门仍未通过。详见 `tmp/data/delivery-20261013/resume-02/implementation-preflight.md` 与 `tmp/data/delivery-20261013/device-5555-install/adb5038/`。
- V272 (2026-10-13): capture/NUL 更新仍未取得新 GREEN：旧 capture RED 为 29/19，旧接口 GREEN 为 29/0/0/0；NUL RED 为 29/1，单行修订的两次物理内存预检未达门槛，GREEN 与相关回归未运行。5554 的旧 Universal Debug 安装失败，后续 push EOF、设备离线且重连超时，远端唯一目录内容哈希未知；capture 当前实现但未新 GREEN，typed extract/JNI 非可部署候选，S2 未通过。详见 `tmp/data/delivery-20261013/resume-02/implementation-preflight.md` 与 `tmp/data/delivery-20261013/device-5554/`。
- V273 (2026-10-13): capture/NUL fresh-03 预检通过后，定向 29/0/0/0、相关 51 类 356/0/0/0 均 exit 0；Astra 终审 PASS、Local 仅关闭该窄门。此前两次 `NOT_RUN` 和首 NUL RED 归属保留，不能推出 F-01/S2 总门通过。用户仅为本次 5555 安装解除硬停；普通 push EOF，设备端 SHA 与旧 Debug APK 不符，`pm install` 未运行且临时目录保留。详见 `tmp/data/delivery-20261013/resume-02/implementation-preflight.md` 与 `tmp/data/delivery-20261013/device-5555-install/install-result.json`。
- V274 (2026-10-13): 5555 旧 Universal Debug 手测包的普通 push EOF 后，确认远端残留 APK 仅 1,572,864 bytes；唯一一次 1 MiB 首片 push 超时，设备端确认分片不存在，0/44 片通过，未重试或安装。5554/5556 未操作；S2 总门仍未关闭。详见 `tmp/data/delivery-20261013/resume-02/implementation-preflight.md` 与 `tmp/data/delivery-20261013/device-5555-install/chunk-transfer-1m-progress.json`。

- V271 (2026-10-13): 模型窄门闭合：RED 22/17 failure/0/0、GREEN 28/0/0/0，相关 51 类 337/0/0/0；Astra 终审 PASS/无新阻断，Local 仅关闭模型窄门。六个新增负例只在 GREEN 验证。payload 执行接线、active plans/mode/prefix、capture、Native 首写仍未完成，不代表 F01 Native 安全或 S2 PASS。资源预检经一次有界续接恢复；CodeGraph sync 与 git diff --check 均为 0。capture JSON 规则仅为已接纳预案，未实现/测试。详见 `tmp/data/delivery-20261013/resume-02/implementation-preflight.md`。

- V270 (2026-10-13): extract Gate 窄子块闭合：green-02 为 10/0/0/0，相关回归为 51 类 310/0/0/0；Astra 终审 PASS、Required 全闭，Local 仅关闭该子块，不等于 S2 总门、Native/APK/设备或播放并行 PASS。四个 Gate 输入哈希运行前后及当前复核一致；V4 types/模型、身份目标、capture、Native 首写约束仍待实现，NAS fixture 未创建且授权仅限新目录。CodeGraph sync、git diff --check 均为 0，staged 为空。详见 `tmp/data/delivery-20261013/resume-02/implementation-preflight.md`。

- V269 (2026-10-13): 用户继续，不暂停。本任务分工为 Sol6.1 high 源码、Sol6.1 medium 测试、Luna6max 文档/真机、Astra high 独审；两个 Sol 角色的 capacity 问题各经一次有界重试恢复，工具无 fast 参数。Local 仅关闭 fullvolume inspect 窄门，S2 未 PASS。extract Gate RED 为 9/1 failure，green-01 为 10/1 failure（测试 assertSame 引用断言，非生产 bug 证据）；green-02 仅预检且虚拟内存不足、未启动，Gate 未 PASS。NAS root172 只读列目录恢复，fixture 仍仅获准写入新目录且未创建。性能等待关系未经实测。详见 `tmp/data/delivery-20261013/resume-02/implementation-preflight.md`。

- V268 (2026-10-13): 记录本任务分工（Sol6.1 high 源码修复、Sol6.1 medium 测试代码/执行、Luna6max 文档/真机、Astra high 独审；工具无 fast 参数）与恢复结果：JVM 4 类 31 项、相关 38 类 171 项均无失败/错误/跳过；Local 仅关闭 fullvolume inspect 窄门，S2 总门未关闭。当前 Sol6.1 medium 测试代理因容量错误未写测试/未执行，无新增 RED。5556 root172 只读列目录已恢复；fixture 仅获准写入 `/codex-delivery-20261013` 且尚未创建。详见 `tmp/data/delivery-20261013/resume-02/implementation-preflight.md`、`tmp/data/delivery-20261013/s2/resume-fullvolume-jvm-target-01-xml-verified.json` 和 `tmp/data/delivery-20261013/resume-02/nas-fixture-authorization.json`。

- V267 (2026-10-13): 记录用户恢复后的 `resume-02` 基线与 extract 实现预审；Local 接纳 `IMPLEMENTABLE_IN_EXISTING_FREEZE`，C5 Freeze 与 X 不变。JVM test agent 仍无结果，未记 PASS。详见 `tmp/data/delivery-20261013/resume-02/resume-state.json` 与 `tmp/data/delivery-20261013/resume-02/implementation-preflight.md`。

- V266 (2026-10-13): 记录用户暂停快照：Native fullvolume candidate03 Host compile/run exit 0，产物 SHA-256=`A7BF1B3D2CDFE3BBD6A2021B3DDD2FE09629E37BCD29A4A32E3438378A093B86`；JVM 定向门未运行、extract 预审未闭、S2 与候选门未完成。用户称 5556 已配置，本次只查看 SMB 设置后返回首页，未重新浏览 NAS；不覆盖旧失败记录。详见 `tmp/data/delivery-20261013/pause/README.md`。

- V265 (2026-10-13): 记录 Native inspect 同句柄 SeekEND 路径替换的 RED/GREEN 与 Astra/Local 子块闭合；明确 GetSize 仅有共用 helper 静态证据，fullvolume、JNI、packed fallback、extract guard 与 S2 整体仍未通过。

- V263 (2026-10-13): 记录解压 Fragment 17 项目标与 37 类相关回归通过、UI 子块门闭合及设备脚本离线验证通过；完整身份链、故障矩阵和设备验收仍未完成。

- V264 (2026-10-13): 记录 S2 身份模型 payload fixture 首轮 RED、两轮目标 GREEN 与 38 类相关回归通过；Astra/Local 仅关闭身份模型窄子块。同步设备入口改为已配置 SMB 的 5556、该入口 fresh 离线脚本验证通过及独立复审通过；真实设备 SMB 身份验证仍失败，旧 5554 证据保留原归属，Native 链和 S2 整体未通过。

- V262 (2026-10-13): 记录解压 Fragment 四例目标集 GREEN 及 Astra 仍开放的 3 项 UI Required；明确完整 UI 门、identity 链和 S2 整体验收未通过。

- V261 (2026-10-13): 记录解压 Fragment RED-01/02 两项真实产品失败，并区分首轮 fixture/Handler 时序失败；GREEN 实现仍在进行。

- V260 (2026-10-13): 更正当前首批行为测试归属为“解压 Fragment”，并记录 `red-fragment-01` 正在执行、结果待确认；不预填测试结论。

- V259 (2026-10-13): 追加 S2 transaction 子块与 Planner 目标/相关归档单测的真实本地结果；明确 F-01/S2 整体和真实 Fragment 验收仍未通过。

- V258 (2026-10-13): 记录恢复后 S1 本地门仍有效及 S2 RED 准备状态；S2 测试未运行，恢复状态与暂停快照一致。

- V257 (2026-10-13): 记录 S1 目标与相关单测、本地独立终审摘要及 2026-08-25 Stage0C 文件归属复核；明确 S1 本地门通过但整体交付仍未通过。

- V256 (2026-10-13): 记录用户恢复后 C7/S1 两项 Required 整改状态、初始工作哈希复核和暂停清单归属；不改变 Freeze 与既有测试快照。

- V255 (2026-10-11): 同步 S1 的 GREEN-01 目标测试类结果和暂停状态；明确该局部验证未完成 S1 最终验收。

- V254 (2026-10-11): 更正历史 APK 与 V183–V184、V164–V165 阶段证据归属；将账号与 Project 预检结论限定为 C2/C3 时点；同步 S1 首次 RED 结果，C9 仍须在 push 后按届时最新 Pro 重新核验。

- V253 (2026-10-11): 更新当前交付基线和治理状态，区分历史 Timeline Stage 1R1 与当前 C5 整改；标明旧 APK、环境故障与 SDK 记录的时间及证据归属，并按 PRD V13 修正缓存降级边界。

- V252 (2026-09-03): 按 Web A `REQUIRED-01/02/03` 完成 TL-PERF-01 Stage 1R1：类型化 run context 与 expected/observed 身份绑定、generation 窗口的 writer admission/seal/drain、计数不变量和 Canvas 热路径 resolution 缓存。当前分支以 `40c5113` 提交并已推送；新鲜 `:app:testDefaultQaUnitTest` 为 `1028` tests、`0` failures、`0` errors、`0` skipped，项目声明的 `:app:testDefaultDebugUnitTest` 别名和 `:app:assembleDefaultDebug` 均成功，当前 x86_64 Debug APK SHA-256=`21277156E77AAF72C9DCF5005D7326A03C62A69442DC7DF0AF5425E99D16D9CE`。新 SHA 的 Web A 复审未发送：本地浏览器预检及一次会话重置后仍返回 `failed to write kernel assets: 系统找不到指定的路径。 (os error 3)`，不能确认网页账号/Project/Pro，也不能使用旧 SHA 结论；Web A 节点为 `【网页交接条件阻断】`。HWC/Composer 和有效逐帧采集链路按用户决定保持 `DEFERRED / NOT_RUN`，`ZERO_STUTTER`、目标设备、NAS、候选和最终集成门禁不变。

- V251 (2026-09-03): 修复 Windows 工作树 CRLF 导致的 4 项源契约测试误报：3 个测试读取器统一将 CRLF 归一化为 LF，
  不改变 C++/Native/播放器实现。新鲜 `:app:testDefaultQaUnitTest` 为 `1018` tests、`0` failures、`0` errors、
  `0` skipped；项目声明的 `:app:testDefaultDebugUnitTest` 别名和 `:app:assembleDefaultDebug` 均成功。Debug APK
  SHA-256=`D3E3CF5C115D13C5D6D22B2AD02214C0A79E2F3F042932A1ECCEBCD2E87B5139`。HWC/Composer 逐帧验证仍按用户决定延期，
  C7 `ZERO_STUTTER` 与候选/Git 发布门禁不变。

- V250 (2026-09-03): 使用本机 `Perfetto v58.2-add693d8b` 对现有 `xe-drm-20260902-live-1788343451338` trace 和 `analyze-xe-drm.sql` 做本地契约复核；导入/查询退出码为 `0`，但健康门仍为 `BLOCKED`：`trace_sorter_negative_timestamp_dropped=1842`、`slice_max_depth_exceeded=267`、`frame_timeline_event_parser_errors=2003`、`graphics_frame_event_parser_errors=1864`。`actual_frame_timeline_slice=2003` 中 `1843` 行无 layer，SurfaceView/MPV 仍只有 `TX - ...` 事务，`PresentFenceSignaled=1864` 没有视频帧或 buffer token 绑定；逐帧 HWC 原始返回和 DRM scanout 关联仍缺失。复核证据已归档到 `.ai/handoffs/c7-p0-runs/xe-drm-20260902-live-1788343451338/contract-recheck-20260903.md`，不连接设备、不修改播放器，C7/HWC 和候选/Git 门禁不变。

- V249 (2026-09-03): 将被 `.gitignore` 忽略的 `github/mpv-android/local.properties` 从不存在的 WSL SDK 路径修正为当前已确认存在的 `D:/Dev/Android/sdk`；仅影响本机 Gradle 定位，不改变源码、依赖或 Git 跟踪范围。随后 `:app:assembleDefaultDebug` 成功且不再出现 `sdk.dir` 无效路径警告。

- V248 (2026-09-03): 核验 Gradle SDK 警告来源：`github/mpv-android/local.properties` 固定为不存在的 WSL 路径 `/home/huang/android-sdk`，当前 Windows SDK 实际位于 `D:\Dev\Android\sdk`；使用显式 `JAVA_HOME`、`ANDROID_HOME` 和 `ANDROID_SDK_ROOT` 时测试与 Debug 构建均可执行。该文件属于本机配置，本轮不覆盖用户设置；警告不改变测试结果和 C7 HWC 外部阻断。

- V247 (2026-09-03): 按 TL-PERF-01 计划实跑项目声明的 `:app:testDefaultDebugUnitTest` 入口；Gradle 实际映射并执行 `:app:testDefaultQaUnitTest`，新鲜结果为 `1018` tests、`4` failures，失败集合与 V246 完全一致，未出现新的 Timeline 回归。该入口可复现但全量门禁仍为 `CHANGES_REQUIRED`，不改变外部 HWC/C7 阻断和候选/Git 停止状态。

- V246 (2026-09-03): 独立代码审查发现 `PRODUCT_OFF_GONE` 下 `TimelineController.openDetail/closeDetail` 会被 Host 的可见性切换重新设为 `VISIBLE`；按 TDD 新增回归测试，先确认失败，再让 Controller 在该模式下持续保持两个条带 `GONE`，退出模式时按真实 detail 状态恢复 mini strip。定向 `Timeline*Test` 全部通过；整套 `:app:testDefaultQaUnitTest` 为 `1018` tests、`4` failures，仍仅有既有 SMB/Headless 四项；`:app:assembleDefaultDebug` 通过，Debug APK SHA-256=`0EDB994ADB893E4668D4096509368F30DA0B65D603062E51142030F2DD89061D`。未执行设备/HWC 逐帧验证，C7 和候选/Git 门禁保持阻断。

- V245 (2026-09-03): 重新运行当前 WIP 的本地 JVM 门禁；因 Maven Central TLS 握手失败，使用未写入项目配置的一次性镜像 init 脚本恢复依赖解析，脚本已删除。正确任务 `:app:testDefaultQaUnitTest --tests 'is.xyz.mpv.timeline.Timeline*Test'` 全部通过；整套 `:app:testDefaultQaUnitTest` 共 `1017` tests、`4` failures、`0` errors，失败为 `SmbNativeSafetyWiringTest` 两项、`SmbSafetySourceContractTest` 一项和 `HeadlessNativeSafetyWiringTest` 一项。失败目录与当前 Timeline 变更无差异，属于当前基线可复现的越界 SMB/Headless 阻断，本轮不扩大 TL-PERF-01 allowlist 修复；未继续 assemble 或设备验证，`TL-PERF-01`/C7 外部 HWC 门禁仍保持阻断。

- V244 (2026-09-03): 对当前 Stage 1 计划和 Stage 0C 工具做窄审计；计划现有 allowlist 只覆盖应用侧 Timeline metrics、Canvas 模式和 Host/View 结构，仓库没有可直接提供 HWC `validate/present` 原始返回、SurfaceView buffer/latch 或实际 present 逐帧绑定的查询契约。按 Web A V9 的本地准备建议新增只读契约 `docs/provenance/timeline-v2-stage0c/c7-tl-perf-01-hwc-frame-binding-contract.md`，固定运行身份、Trace Processor 健康门、媒体帧→SurfaceView→latch→HWC→fence→scanout→actual present 字段和 fail-closed 判定；不修改播放器、设备或外部环境。`TL-PERF-01`、`SURFACE_COMPOSITION_EVIDENCE`、`ZERO_STUTTER` 和候选/Git 门禁保持阻断。

- V243 (2026-09-03): 在精确 `redroid_player-Web-A` Project 内新建普通 Chat `6a985162-6e20-83e8-b21c-6714cad1a16a`，预检确认账号 `Quinn Heel`、普通 `Chat`、未选择 Work/Codex/Deep Research/Temporary Chat、`Project-only` memory、`Pro/GPT-5.6 Sol` 且无 fallback。Prompt 已确认发送，SHA-256=`26A129BD64B96E6A1E715FC2C786D020914DA5796ABF4C5A668AC2938FD328A2`，重试 0；网页约 1 分 53 秒后返回完整固定字段，响应 SHA-256=`81C10812B6FA70582B460D2033A5FE95B7F86CA8DE3623851DBA64369665400D`。Web A 裁决为 `WEB_A_C7_10066_HWC_RUNTIME_LOG_AUDIT=BLOCKED`、`HWC_PRESENT_FENCE_RELIABILITY=BLOCKED`、`SURFACEVIEW_FRAME_BINDING=NOT_PROVEN`、`HWC_VALIDATE_PRESENT_RAW_RETURN=NOT_PROVEN`、`SURFACE_COMPOSITION_EVIDENCE=NOT_PROVEN`、`TL_PERF_01_STAGE_ACCEPTANCE=BLOCKED`、`ZERO_STUTTER=NOT_PROVEN`、`NEXT_DEVELOPMENT_SLICE=CHANGES_REQUIRED`、`TARGET_SHA_AUTHORIZED=STOP`、`GATED_CANDIDATE_AUTHORIZED=STOP`、`UNATTENDED_MULTI_ENDPOINT_DELIVERY=STOP`、`FINAL_VERDICT=BLOCKED`。网页要求先恢复或替换外部 HWC 逐帧观测链，取得可响应 Composer、可靠 HW vsync/present-fence 时间基准，以及 SurfaceView frame → latch → HWC validate/present 原始返回 → actual present 的关联；仅有 EOF、心跳或通用 fence 不能证明零卡顿。用户已暂缓设备逐帧验证，本轮不创建候选，不执行 commit/push；详见 `.ai/handoffs/c7-tl-perf-01-10066-target-review-followup-v9-20260903.md` 与对应 `-response` 文件。

- V242 (2026-09-02): Web A 发信预检因本机应用内浏览器运行时版本错配阻断；当前插件目录只有 `26.831.20005`，初始化却引用不存在的 `26.831.21537\scripts\browser-service.mjs`。因此本轮无法确认账号、普通 Chat、未选择 Work/Codex/Deep Research/Temporary Chat、精确 Web A Project、Project-only memory、`Pro` 或无 fallback，未发送 Prompt；不改变 C7/`TL-PERF-01` 的既有阻断，不创建候选，不执行 commit/push。

- V241 (2026-09-02): 用户明确将 C7 `TL-PERF-01` 逐帧合成验证延期；延期不视为 PASS，不改变硬门禁。此前在当前目标 `100.66.1.2:5556`、当前 APK `3bdf3683d0a73f06d9d9dae398eab8401957857a0d802de397ee2dd19a621df0` 与固定媒体 `9834130bbb7c555ad0b7742d71f59a15a356bb0682091a14ede4d90b3b4b5e8b` 条件下完成 70 秒 Perfetto 采样：播放到 EOF 且 success，`actual_frame_timeline_slice` 共 `2003` 条，其中带 layer `160` 条，但非 `TX -` 的视频 actual frame 为 `0`；`PresentFenceSignaled=1864` 仍未绑定 mpv 视频帧；Trace Processor 报告负时间戳 `1842` 和超深 slice `267`。实时 HWC 仍为 `non-responsive`，SurfaceFlinger 仍报告 `PresentFenceIsNotReliable` 与 `No Last HW vsync`。本轮不再进行该验证、不修改代码、不创建候选、不执行 commit/push；`SURFACE_COMPOSITION_EVIDENCE`、`TL-PERF-01`、`ZERO_STUTTER`、`NEXT_DEVELOPMENT_SLICE` 及候选/Git 门禁保持阻断。原始 trace：`.ai/handoffs/c7-p0-runs/xe-drm-20260902-live-1788343451338/live.perfetto-trace`，SHA-256=`FFBC56B078F8F871D3398322D47CC6652135F3FC95B3A34804AF16F2AD0637F`。

- V240 (2026-09-01): 将 HWC Composer 管理面非响应但运行日志仍有 VSYNC 心跳的增量证据交给精确 `redroid_player-Web-A`
  Project 内同一普通 Chat；Web A 完整裁决为 `WEB_A_C7_10066_HWC_RUNTIME_LOG_AUDIT=BLOCKED`，确认
  `HIDL_COMPOSER_REGISTERED=PASS`、`HIDL_COMPOSER_SERVICE_STATUS=NON_RESPONSIVE`、
  `HIDL_COMPOSER_RUNTIME_HEARTBEAT=OBSERVED`、`HWC_SURFACEFLINGER_RUNTIME_ALIVE=PASS`，但仍为
  `HWC_PRESENT_FENCE_RELIABILITY=BLOCKED`、`SURFACEVIEW_FRAME_BINDING=NOT_PROVEN`、
  `HWC_VALIDATE_PRESENT_RAW_RETURN=NOT_PROVEN`、`SURFACE_COMPOSITION_EVIDENCE=BLOCKED`、
  `TL_PERF_01_STAGE_ACCEPTANCE=BLOCKED`、`ZERO_STUTTER=NOT_PROVEN`、`NEXT_DEVELOPMENT_SLICE=STOP`、
  `TARGET_SHA_AUTHORIZED=NO`、`GATED_CANDIDATE_AUTHORIZED=NO`。稀疏 VSYNC 心跳不能证明视频逐帧呈现；外部仍需
  可响应的 Composer/HWC 调用面、connected DRM scanout、原始 validate/present 返回、可靠 present fence 和目标
  SurfaceView 逐帧绑定。不创建候选，不执行 commit/push。详见
  `.ai/handoffs/c7-tl-perf-01-10066-target-review-followup-v8-response-20260901.md`。
- V239 (2026-09-01): 对当前目标 `100.66.1.2:5556` 做只读 HWC 运行日志增量审计；HIDL Composer/allocator 仍被 `lshal` 标为
  `non-responsive`，但 Composer PID `95` 仍处于 `S`/`binder_ioctl`，其 `hwcomposer` 在 `12:29`、`12:30`、`12:31`
  持续输出 VSYNC 心跳和 `hw_composer sent ... syncs`。同时发现播放器 PID `30672` 的 `OpenGLRenderer Davey 733ms`、
  `DisplayPresentTime=0` 及 MESA fallback gralloc/mapper 兼容性提示。该事实排除“进程完全退出”的简化解释，但仍不提供
  媒体帧到实际显示的逐帧绑定、HWC validate/present 原始返回、可靠 present fence 或 connected DRM scanout；V8 Web A
  复核输入已固化，C7、`TL-PERF-01`、`ZERO_STUTTER` 和候选/Git 门禁保持待复核阻断。详见
  `.ai/handoffs/c7-p0-runs/xe-drm-20260901-190654-74fe1eea/hwc-runtime-log-audit-v8-20260901.md`。
- V238 (2026-09-01): 将当前目标 HIDL Composer 注册但不响应的增量证据交给精确 `redroid_player-Web-A` Project 内同一普通 Chat
  `6a96be3d-522c-83e8-97a7-82f90990a2e7`；发送前确认账号 `Quinn Heel`、Project-only memory、普通 Chat、
  `Pro/GPT-5.6 Sol` 且无 fallback。Web A 完整裁决为 `WEB_A_C7_10066_HIDL_COMPOSER_AUDIT=BLOCKED`，并确认
  `HIDL_COMPOSER_REGISTERED=PASS`、`HIDL_COMPOSER_SERVICE_STATUS=NON_RESPONSIVE`、
  `DRM_DEVICE_NODE_VISIBILITY=PASS`、`HWC_SURFACEFLINGER_RUNTIME_ALIVE=PASS`；
  `HWC_PRESENT_FENCE_RELIABILITY=BLOCKED`、`SURFACEVIEW_FRAME_BINDING=NOT_PROVEN`、
  `HWC_VALIDATE_PRESENT_RAW_RETURN=NOT_PROVEN`、`SURFACE_COMPOSITION_EVIDENCE=BLOCKED`、
  `TL_PERF_01_STAGE_ACCEPTANCE=BLOCKED`、`ZERO_STUTTER=NOT_PROVEN`、`NEXT_DEVELOPMENT_SLICE=STOP`、
  `TARGET_SHA_AUTHORIZED=NO`、`GATED_CANDIDATE_AUTHORIZED=NO`。Web A 明确要求宿主机、容器和虚拟显示栈先恢复
  Composer/HWC 响应性、connected DRM scanout、原始 validate/present 返回和可靠 present fence；不创建候选，不执行
  commit/push。详见 `.ai/handoffs/c7-tl-perf-01-10066-target-review-followup-v7-response-20260901.md`。
- V237 (2026-09-01): 继续对当前目标 `100.66.1.2:5556` 做只读 HIDL Composer 响应性审计；`lshal list -A` 找到
  `android.hardware.graphics.composer@2.1::IComposer/default`，对应 `/vendor/bin/hw/android.hardware.graphics.composer@2.1-service`
  PID `95`，但服务状态为 `non-responsive`，root 复核结果相同，`lshal debug` 无输出。该证据将“Composer 不可见”
  修正为“Composer 已注册但不响应”，仍不能取得 HWC validate/present 原始返回或媒体帧到实际显示的逐帧绑定；
  V7 Web A 复核输入已固化，C7、`TL-PERF-01`、`ZERO_STUTTER` 和候选/Git 门禁保持阻断。详见
  `.ai/handoffs/c7-p0-runs/xe-drm-20260901-190654-74fe1eea/hidl-composer-audit-v7-20260901.md`。
- V236 (2026-09-01): 将当前目标 HWC service registry 与 DRM 节点增量证据交给精确 `redroid_player-Web-A` Project 内同一普通 Chat
  `6a96be3d-522c-83e8-97a7-82f90990a2e7`；发送前确认账号 `Quinn Heel`、Project-only memory、普通 Chat、
  `Pro/GPT-5.6 Sol` 且无 fallback。Web A 完整裁决为 `WEB_A_C7_10066_HWC_SERVICE_AUDIT=BLOCKED`，同时确认
  `DRM_DEVICE_NODE_VISIBILITY=PASS`、`ANDROID_COMPOSER_SERVICE_VISIBILITY=NOT_PROVEN`、
  `HWC_SURFACEFLINGER_RUNTIME_ALIVE=PASS`；`HWC_PRESENT_FENCE_RELIABILITY=BLOCKED`、
  `SURFACEVIEW_FRAME_BINDING=NOT_PROVEN`、`HWC_VALIDATE_PRESENT_RAW_RETURN=NOT_PROVEN`、
  `SURFACE_COMPOSITION_EVIDENCE=BLOCKED`、`TL_PERF_01_STAGE_ACCEPTANCE=BLOCKED`、`ZERO_STUTTER=NOT_PROVEN`、
  `NEXT_DEVELOPMENT_SLICE=STOP`、`TARGET_SHA_AUTHORIZED=NO`、`GATED_CANDIDATE_AUTHORIZED=NO`。Web A 明确要求外部
  宿主机/容器/显示栈提供 connected DRM scanout mode、可观测 Composer/HWC validate-present 原始返回和可靠
  present fence；不创建候选，不执行 commit/push。详见
  `.ai/handoffs/c7-tl-perf-01-10066-target-review-followup-v6-response-20260901.md`。
- V235 (2026-09-01): 在当前目标 `100.66.1.2:5556` 做只读 HWC 服务入口增量审计；ADB 仍为 `device`，`/dev/dri/card0` 和
  `renderD128` 存在，但 Android `service list` 过滤仅命中 `SurfaceFlinger`、`SurfaceFlingerAIDL`、`gpu`、`graphicsstats`，
  未命中独立 Composer service。该事实只证明 DRM/GPU 节点可见，不能补齐 HWC validate/present 原始返回、connected
  scanout 或媒体帧到实际显示的逐帧绑定；V6 Web A 复核输入已固化，C7、`TL-PERF-01`、`ZERO_STUTTER` 和候选/Git
  门禁保持阻断。详见 `.ai/handoffs/c7-p0-runs/xe-drm-20260901-190654-74fe1eea/hwc-service-audit-v6-20260901.md`。
- V234 (2026-09-01): 将只读 HWC/DRM 能力审计增量交给精确 `redroid_player-Web-A` Project 内新普通 Chat
  `6a96ba3e-522c-83e8-97a7-82f90990a2e7`；发送前再次确认账号 `Quinn Heel`、Project-only memory、普通 Chat、
  `Pro/GPT-5.6 Sol` 且无 fallback。Web A 完整裁决为 `BLOCKED`，并将 `HWC_PRESENT_FENCE_RELIABILITY` 收紧为
  `BLOCKED`；`DRM_FLIP_VBLANK_ACTIVITY=NOT_PROVEN`、`SURFACEVIEW_FRAME_BINDING=NOT_PROVEN`、
  `HWC_VALIDATE_PRESENT_RAW_RETURN=NOT_PROVEN`、`SURFACE_COMPOSITION_EVIDENCE=BLOCKED`、
  `TL_PERF_01_STAGE_ACCEPTANCE=BLOCKED`、`ZERO_STUTTER=NOT_PROVEN`、`NEXT_DEVELOPMENT_SLICE=STOP`、
  `TARGET_SHA_AUTHORIZED=NO`、`GATED_CANDIDATE_AUTHORIZED=NO`。Web A 认定 root/tracefs 入口存在但虚拟显示
  无已连接 DRM scanout/connector，不能形成媒体帧到实际显示的逐帧闭环；不创建候选，不执行 commit/push。详见
  `.ai/handoffs/c7-tl-perf-01-10066-target-review-followup-v2-response-v5-20260901.md`。
- V233 (2026-09-01): 对当前目标只读 HWC/DRM 能力做增量审计：`su 0 id` 返回 root，`/sys/kernel/tracing`
  已挂载且 `available_events` 有 `2377` 项，包含 DRM vblank、dma-fence、GPU scheduler、i915 和 xe 的
  显示/执行事件；但 HDMI-A-1、DP-1、DP-2 均 `disconnected`，HDMI 为 `disabled`，SurfaceFlinger 使用
  `HWC2On1Adapter`，并报告 `PresentFenceIsNotReliable`、`mPrimaryHWVsyncEnabled=0`、`No Last HW vsync`，
  显示 identification data 为空。该证据排除“事件入口或 ADB 权限不存在”解释，进一步定位为当前虚拟
  显示没有可用 DRM scanout/connector 提交边界；仍不能形成媒体帧到实际显示的逐帧绑定或取得 HWC
  validate/present 原始返回，不能清除 C7 和 `ZERO_STUTTER` 阻断。详见
  `.ai/handoffs/c7-p0-runs/xe-drm-20260901-190654-74fe1eea/analysis.md`。
- V232 (2026-09-01): 将 V4 窄显示证据发送至精确 `redroid_player-Web-A` Project 内新普通 Chat
  `6a96ba97-d44c-83e8-8641-d1bd10ea4b81`；发送前确认账号 `Quinn Heel`、Project-only memory、普通 Chat、
  `Pro/GPT-5.6 Sol` 且无 fallback。Web A 完整裁决为 `BLOCKED`：`FTRACE_BUFFER_HEALTH=PASS`、
  `PLAYBACK_TO_EOF=PASS`，但 `DRM_FLIP_VBLANK_ACTIVITY=NOT_PROVEN`、`SURFACEVIEW_FRAME_BINDING=NOT_PROVEN`、
  `HWC_VALIDATE_PRESENT_RAW_RETURN=NOT_PROVEN`、`FRAME_TIMELINE_DATA_INTEGRITY=PARTIAL`，因此
  `SURFACE_COMPOSITION_EVIDENCE=BLOCKED`、`TL_PERF_01_STAGE_ACCEPTANCE=BLOCKED`、`ZERO_STUTTER=NOT_PROVEN`、
  `NEXT_DEVELOPMENT_SLICE=STOP`、`TARGET_SHA_AUTHORIZED=NO`、`GATED_CANDIDATE_AUTHORIZED=NO`。网页明确指出
  screenrecord/scrcpy 不能补齐媒体帧到实际显示的逐帧闭环；不创建候选，不执行 commit/push。详见
  `.ai/handoffs/c7-tl-perf-01-10066-target-review-followup-v2-response-20260901.md`。
- V231 (2026-09-01): 使用 Android `screenrecord` 对当前目标 `100.66.1.2:5556` 完成设备侧屏幕捕获；
  命令、拉取和临时文件清理均退出 `0`，设备端报告 `75 s` 录得 `864` 帧。按播放器首帧到 EOF
  对齐的约 `60.7 s` 窗口仅有 `821` 帧、`820` 个间隔，中位 `33.5 ms`，`362` 个间隔超过 `50 ms`、
  `243` 个超过 `100 ms`，最大 `1200.1 ms`。该时间轴属于设备显示捕获/编码，不是媒体到 HWC 的
  逐帧证据，不能定责解码器，但与 scrcpy 结果一致，说明当前 Redroid 显示捕获/合成环境不能稳定
  提供名义 `30 FPS` 视觉旁证；C7 和 `ZERO_STUTTER` 继续阻断。详见
  `.ai/handoffs/c7-p0-runs/xe-drm-20260901-190654-74fe1eea/analysis.md`。
- V230 (2026-09-01): 使用 scrcpy `3.3.4` 对当前目标 `100.66.1.2:5556` 完成 `--no-control`、
  `--no-audio`、30 FPS 上限、75 秒镜像录制；进程退出 `0`，录制为 `720x1440` H.264、`71.132 s`、
  `23739099` bytes，SHA-256=`95FDB74457C38EF42D222E8BB6830666D2E087719CE9AA6F0B4AE81242C68154`。
  按播放器首帧到 EOF 对齐的约 `59.2 s` 接收窗口含 `1279` 帧、`1278` 个间隔，中位约 `33 ms`，
  `275` 个间隔超过 `50 ms`、最大 `101 ms`；scrcpy 自身也报告多次低于 `20 fps` 和跳帧。该证据
  只说明编码/ADB/主机接收端视觉链不稳定，不能定责视频解码或 HWC，也不能替代媒体帧到
  `actual-present/fence` 的绑定；C7、`ZERO_STUTTER` 和候选/Git 门禁保持阻断。详见
  `.ai/handoffs/c7-p0-runs/xe-drm-20260901-190654-74fe1eea/analysis.md`。
- V229 (2026-09-01): 补充当前目标 `100.66.1.2:5556` 窄追踪同次采样的 `gfxinfo` 旁证：PID `25731` 报告
  `Total frames rendered=2`、`Janky frames=2 (100%)`、`Number Missed Vsync=2`、`Slow UI thread=2`、
  `Frame deadline missed=2` 和 `Total ViewRootImpl=0`。该输出属于应用 UI/RenderThread 统计，不是视频
  `SurfaceView` 的 producer/acquire/latch/actual-present 逐帧统计，不能据此判定视频卡顿或零卡顿；C7
  逐帧合成证据仍阻断。详见 `.ai/handoffs/c7-p0-runs/xe-drm-20260901-190654-74fe1eea/analysis.md`。
- V228 (2026-09-01): 针对当前目标 `100.66.1.2:5556` 新增显式显示事件窄配置复核：去掉高流量调度事件、
  将全局 buffer 增至 `131072 KB`、ftrace buffer 设为 `8192 KB` 并保留 Frame/FrameTimeline、DRM/fence、
  gpu scheduler、i915/xe display/request 事件。采集、拉取、清理和 APK/媒体身份校验全部退出码为 `0`；
  Trace Processor 的 `ftrace_setup_errors=0`，无 ftrace data loss/overrun/dropped events 或 scheduler TID mismatch，
  但仍有 `1553` 个负时间戳、`1667` 个 FrameTimeline parser error 和 `1568` 个 graphics parser error。
  播放窗口解析到 `dma_fence`/i915 request、`PresentFenceSignaled=1568`、`AcquireFenceSignaled=3337`，仍没有
  DRM vblank/flip、gpu scheduler、xe display 或 i915 display 事件；`actual_frame_timeline_slice` 的 `1667` 行中
  `1553` 行无 layer、`114` 行是事务记录，非事务实际视频帧和 SurfaceView 视频帧均为 `0`。该结果排除了
  ftrace buffer 丢失这一解释，但没有补齐媒体帧到 actual-present、HWC validate/present 原始返回或视频 layer
  FrameTimeline 绑定；C7 Web A 仍待复核，不能放行 `SURFACE_COMPOSITION_EVIDENCE`、`TL-PERF-01` 或
  `ZERO_STUTTER`，不创建候选、不 commit/push。详见 `.ai/handoffs/c7-p0-runs/xe-drm-20260901-190654-74fe1eea/analysis.md`。
- V227 (2026-09-01): 按冻结 `X-TL-REALTIME-RENDER-V2-CANVAS-A-20260827-V1` 的 Stage 1 allowlist
  修复一个本地测量契约缺口：`TimelineStripView` 在 `RENDERNODE_B` 不可用并回退 Canvas 时，原先未记录
  mode drift，可能把 identity 完整的回退运行误判为 `complete`；新增 `TimelineStripViewRenderModeTest`
  先红后绿覆盖该边界，并完成时间线 targeted tests、`TimelineSurfaceIsolationTest` 和
  `assembleDefaultDebug`，均 PASS。全量 `DefaultQa` 为 `1017 tests completed, 4 failed`，四个失败仍是
  未改动且不在本切片 allowlist 内的 SMB/无头契约测试：`SmbNativeSafetyWiringTest` 两项、
  `SmbSafetySourceContractTest` 一项、`HeadlessNativeSafetyWiringTest` 一项；因此本地 Stage 1 总结果记为
  `CHANGES_REQUIRED`，但时间线 targeted/Host/build 子门禁通过。没有修改 SMB、无头、第三方仓或设备数据，
  没有重新安装 APK；C7 Web A 仍为 `CHANGES_REQUIRED`，`SURFACE_COMPOSITION_EVIDENCE`、
  `TL_PERF_01_STAGE_ACCEPTANCE`、`ZERO_STUTTER`、候选授权和 Git 门禁不变，不执行 commit/push。详见
  `github/mpv-android/app/src/main/java/is/xyz/mpv/timeline/TimelineStripView.kt` 和
  `github/mpv-android/app/src/test/java/is/xyz/mpv/timeline/TimelineStripViewRenderModeTest.kt`。
- V226 (2026-09-01): 将 V225 的两类当前目标 trace 和两轮 latency 结果补交精确 `redroid_player-Web-A` Project 内同一普通 Chat；发送前再次确认账号 `Quinn Heel`、Project-only memory、普通 Chat、`Pro/GPT-5.6 Sol` 且无 Work/Codex/Deep Research/Temporary Chat。Web A 完整返回 `CHANGES_REQUIRED`：两轮 latency 均不满足冻结无大间隔口径；播放明确区间内 HWC1 prepare 为 `204/1282` 个间隔超过 `50 ms`、最大 `166.659123 ms`，但该调用只代表 framework 节奏，不能绑定视频显示帧。Web A 保持 `SURFACE_COMPOSITION_EVIDENCE=BLOCKED`、`TL_PERF_01_STAGE_ACCEPTANCE=BLOCKED`、`ZERO_STUTTER=NOT_PROVEN`、`NEXT_DEVELOPMENT_SLICE=STOP`、`TARGET_SHA_AUTHORIZED=NO`、`GATED_CANDIDATE_AUTHORIZED=NO`；剩余缺口为媒体/decoder/producer/acquire-latch/逐层 composition/HWC 原始返回/actual-present-fence 的逐帧关联和测量边界隔离。未修改播放器代码，不创建候选，不执行 commit/push。详见 `.ai/handoffs/c7-tl-perf-01-10066-target-review-followup-20260901.md` 和 `.ai/handoffs/c7-tl-perf-01-10066-target-review-followup-response-20260901.md`。
- V225 (2026-09-01): 在当前目标 `100.66.1.2:5556` 上完成两类新鲜 Perfetto 采样。ftrace-only trace 的 421 次 `HWC1 prepare` 只覆盖播放后段和 EOF/teardown 边界，存在 32 个超过 `50 ms` 的间隔；显式 DRM/fence trace 的采集、拉取、分析和清理全部退出码为 `0`，Trace Processor 无 data loss/overrun/parser error，记录 `1319` 次 `HWC1 prepare`，在明确播放窗口内 `1282` 个间隔中有 `204` 个超过 `50 ms`，最大 `166.659123 ms`，另有跨 EOF 的 `4400515160 ns` 间隔。可见 `dma_fence`/i915 request 事件，但没有 HWC validate/present 原始返回、FrameTimeline 或媒体帧到 actual-present 的逐帧绑定。两份分析均已固化；该证据强化当前目标的运行时/观测阻断，不证明视频卡顿也不证明零卡顿，C7、`ZERO_STUTTER`、候选授权及 Git 门禁不变，不执行 commit/push。详见 `.ai/handoffs/c7-p0-runs/xe-drm-20260901-175404-71e79b0d/analysis.md` 和 `.ai/handoffs/c7-p0-runs/xe-drm-20260901-180342-61e4d54c/analysis.md`。
- V224 (2026-09-01): 将 `100.66.1.2:5556` 的新鲜 C7 证据发送到精确 `redroid_player-Web-A` Project 内的新普通 Chat
  `6a969df3-cf80-83e8-afbc-8b752e18bfda`；发送前确认账号 `Quinn Heel`、Project-only memory、普通 Chat、
  `Pro/GPT-5.6 Sol`，未选择 Work、Codex、Deep Research 或 Temporary Chat。Web A 约 2 分 18 秒返回完整固定字段：
  `WEB_A_C7_10066_TARGET_REVIEW=CHANGES_REQUIRED`、`ROOT_OBSERVABILITY=PASS_LIMITED`、
  `HWC_SURFACEFLINGER_RUNTIME_ALIVE=PASS`、`HWC_MODE_AND_VSYNC=PARTIAL`、`HWC_PRESENT_FENCE_RELIABILITY=NOT_PROVEN`、
  `SURFACEVIEW_FRAME_BINDING=NOT_PROVEN`、`HWC_VALIDATE_PRESENT_RAW_RETURN=NOT_PROVEN`、
  `CURRENT_DUMPSYS_LATENCY_VALIDITY=VALID`、`HOST_SURFACE_LAYOUT_ISOLATION=PASS`、`PLAYBACK_TO_EOF=PASS`、
  `SURFACEVIEW_LATENCY_AFTER_EXPLICIT_CLEAR=CHANGES_REQUIRED`，并复述 `1100/1099/59.537043s/294/162.909270ms`、
  不足以放行。Web A 保持 `SURFACE_COMPOSITION_EVIDENCE=BLOCKED`、`TL_PERF_01_STAGE_ACCEPTANCE=BLOCKED`、
  `ZERO_STUTTER=NOT_PROVEN`、`NEXT_DEVELOPMENT_SLICE=STOP`、`SCOPE_X_IMPACT=NONE`、
  `TARGET_SHA_AUTHORIZED=NO`、`GATED_CANDIDATE_AUTHORIZED=NO`；阻断仍是媒体唯一帧到 actual-present/fence 的逐帧闭环缺失，
  且 294 个大间隔尚未满足冻结验收口径。未修改代码，不创建候选，不执行 commit/push。详见
  `.ai/handoffs/c7-tl-perf-01-10066-target-review-prompt-20260901.md`、
  `.ai/handoffs/c7-tl-perf-01-10066-target-review-response-20260901.md`。
- V223 (2026-09-01): 按用户要求将 C7 目标从 `100.97.138.46:5556` 切换为 `100.66.1.2:5556`，并用独立 ADB server `5038` 完成新鲜身份、播放和 60 秒 latency 采样。新目标 TCP/Ping/ADB `device`、Android 13、`720x1440`/`ON`/约 30 Hz、APK versionCode `8046`/SHA 与媒体字节数及 SHA 均匹配；ADB 两次截图显示彩条测试画面内容变化，日志确认 HEVC 30 fps、`vaapi-copy`，播放到 `60000 ms`/EOF success，未发现当前 PID FATAL/ANR。固定逐层清零后 120 次查询全部退出 `0`，目标层为 `SurfaceView[is.xyz.mpv/is.xyz.mpv.MPVActivity](BLAST)#267`，去重 actual-present `1100` 个、覆盖约 `59.537043 s`，间隔最小/中位/最大 `7.401773/33.336154/162.909270 ms`，其中 `294` 个超过 `1.5` 个 `33.333333 ms` 刷新周期、`294` 个超过 `50 ms`；该结果不能直接定责为 decoder 丢帧，但不满足无大间隔口径，`SURFACEVIEW_LATENCY_AFTER_CLEAR=CHANGES_REQUIRED`，`ZERO_STUTTER=NOT_PROVEN`。另见反复出现的 `history_write status=failed` 独立风险。新鲜证据不替代旧地址历史结论，需交 Web A 复核；不修改代码，不创建候选，不执行 commit/push。详见 `.ai/handoffs/c7-p0-runs/current-latency-clear-20260901-172836-ec812510/analysis.md`。
- V222 (2026-09-01): 继续用 ADB 验证后，发现默认 ADB 的 `screencap -p` 和隔离 ADB server `5038` 的同一命令均会返回 `error: closed`，随后相应 transport 进入 `offline`；独立 TCP/Ping 仍成功。`5038` 可重新连接并通过 `get-state=device`、`shell echo`、`wm size` 文本检查；用 `5038` 启动 scrcpy 时设备发现和 `scrcpy-server` 推送成功，但窗口在读取前消失。最终将 ADB 文本验证记为 `PASS`，ADB 截图稳定性和 scrcpy 稳定实时画面记为 `BLOCKED`，不以黑屏、Launcher 或不稳定截图判断视频播放/零卡顿；不执行 ADB 输入、权限确认、APK/数据/SMB/NAS 写入或访问 `5555`。C7、候选和 Git 状态不变。详见 `.ai/handoffs/c7-p0-runs/adb-scrcpy-display-capability-20260901.md`。
- V221 (2026-09-01): 按用户要求用 ADB 复核 `100.97.138.46:5556`。新鲜文本检查曾返回 `get-state=device`、`wm size=720x1440`、显示 `ON`、前台回到 Launcher；随后默认 ADB 的 `screencap -p` 返回 `error: closed` 并使 transport 变为 `offline`，`adb reconnect offline` 未恢复。独立 TCP/Ping 仍成功；启动隔离 ADB server `5038` 后，`get-state=device`、`shell echo`、`wm size` 全部成功，但隔离通道的 `screencap -p` 仍会触发 `error: closed`/`offline`。结论是 ADB 文本诊断可用、Redroid 图形截图通道不稳定，不能以当前截图确认视频播放或零卡顿；RustDesk 弹窗已不再是当前前台，但没有取得播放器画面。没有执行 ADB 输入、权限确认、APK/数据/SMB/NAS 写入或访问 `5555`；C7 的 `SURFACE_COMPOSITION_EVIDENCE`、`TL-PERF-01`、`ZERO_STUTTER` 和 Git 门禁状态不变。详见 `.ai/handoffs/c7-p0-runs/adb-scrcpy-display-capability-20260901.md`。
- V220 (2026-09-01): 根据用户提供的 `E:\迅雷下载\scrcpy-win64-v3.3.4`，对授权 `100.97.138.46:5556` 做 ADB/scrcpy 可视通道复核。ADB `get-state` 退出码为 `0` 且为 `device`，显示为 `720x1440`、`ON`；scrcpy `3.3.4` 服务端推送成功，设备为 `redroid13_x86_64`，`direct3d` 纹理为 `720x1440`，桌面窗口已创建；ADB `screencap -p` 成功取得 `304621` 字节 PNG。当前画面实际被 `com.carriez.flutter_hbb` 的 RustDesk `MediaProjectionPermissionActivity` 隐私授权弹窗占据，`is.xyz.mpv` 仅在后台，尚未取得播放器画面；该弹窗不能由 Local Codex 自动点击，需用户手动选择“取消”。因此 ADB/scrcpy 可视通道为 `PASS`，视频画面检查为 `BLOCKED_BY_ANDROID_PRIVACY_PROMPT`；没有改变 C7 的逐帧 HWC 合成证据缺口，`SURFACE_COMPOSITION_EVIDENCE`、`TL-PERF-01` 和 `ZERO_STUTTER` 状态不变，不发送重复 Web A 裁决，不创建候选，不执行 commit/push。详见 `.ai/handoffs/c7-p0-runs/adb-scrcpy-display-capability-20260901.md`。
- V219 (2026-09-01): 将当前 `dumpsys SurfaceFlinger` 能力快照交给精确 `redroid_player-Web-A` Project 的新普通 Chat V5（`6a964943-407c-83e8-accc-ef95ee7a14a1`）；发送前重新确认账号、Project-only memory、普通 Chat、`Pro/GPT-5.6 Sol`、无 fallback，网页约 1 分 36 秒返回完整固定字段。Web A 将 `WEB_A_C7_DUMPSYS_CAPABILITY_REVIEW` 记为 `PASS`，但 `ROOT_OBSERVABILITY=PASS_LIMITED`、`HWC_MODE_AND_VSYNC=PARTIAL`、`HWC_PRESENT_FENCE_RELIABILITY=NOT_RELIABLE`、`SURFACEVIEW_FRAME_BINDING=NOT_PROVEN`、`HWC_VALIDATE_PRESENT_RAW_RETURN=NOT_PROVEN`、`CURRENT_DUMPSYS_LATENCY_VALIDITY=EMPTY_OR_SENTINEL`；因此 `SURFACE_COMPOSITION_EVIDENCE=BLOCKED`、`TL_PERF_01_STAGE_ACCEPTANCE=BLOCKED`、`ZERO_STUTTER=NOT_PROVEN`、`NEXT_DEVELOPMENT_SLICE=STOP`、`TARGET_SHA_AUTHORIZED=NO`、`GATED_CANDIDATE_AUTHORIZED=NO`。该次确认新增 dumpsys 不能改变 C7 阻断，不创建候选，不执行 commit/push。详见 `.ai/handoffs/c7-tl-perf-01-dumpsys-capability-review-prompt-20260901-v5.md`、`.ai/handoffs/c7-tl-perf-01-dumpsys-capability-review-response-20260901-v5.md`。
- V218 (2026-09-01): 对已在线的 `100.97.138.46:5556` 补做不改变设备状态的 SurfaceFlinger 只读入口检查。`dumpsys SurfaceFlinger --help`、`--display-id`、`--latency` 和完整 dump 均退出 `0`，但当前服务报告 `mPrimaryHWVsyncEnabled=0`、`No Last HW vsync`、`HWC2On1Adapter`/HWC `1.1`、`PresentFenceIsNotReliable`；`--list` 当前没有 `is.xyz.mpv`、`SurfaceView` 或 `BLAST` 视频层，`--latency` 只有 `127` 行中的 `42` 行全零和 `85` 行 `INT64_MAX` 哨兵、有限非零行 `0`。`cmd SurfaceFlinger --help` 退出 `218`。完整 dump 的 aggregate missed-frame 为 `0`，但没有媒体帧、视频 layer、BufferQueue acquire/latch 或 HWC validate/present 原始返回绑定，不能证明或否定视频卡顿。该补充只强化当前观测能力边界，不归因于播放器代码；C7、`ZERO_STUTTER`、下一切片和候选授权状态不变，不执行 commit/push。详见 `.ai/handoffs/c7-p0-runs/surfaceflinger-dumpsys-capability-20260901.md`。
- V217 (2026-09-01): 将当前图形观测能力探针交给精确 `redroid_player-Web-A` Project 的新普通 Chat V4（`6a964602-7598-83e8-9d4d-456debbc5278`）；发送前重新确认账号 `Quinn Heel`、Project-only memory、普通 Chat、`Pro/GPT-5.6 Sol`、无 fallback，网页约 1 分 15 秒返回完整固定字段。Web A 确认 HWC/SF 进程存活、`ROOT_OBSERVABILITY=PASS_LIMITED`、`PLAYBACK_TO_EOF=PASS`、`HOST_SURFACE_LAYOUT_ISOLATION=PASS`、`SURFACEVIEW_LATENCY_AFTER_EXPLICIT_CLEAR=PASS`，但 `HWC_HIDL_SEMANTIC_DEBUG=EMPTY`、`DRM_KERNEL_EVENT_ACTIVITY=NOT_FRAME_BOUND`、`SURFACEVIEW_FRAME_BINDING=NOT_PROVEN`、`HWC_VALIDATE_PRESENT_RAW_RETURN=NOT_PROVEN`，因此 `SURFACE_COMPOSITION_EVIDENCE=BLOCKED`、`TL_PERF_01_STAGE_ACCEPTANCE=BLOCKED`、`ZERO_STUTTER=NOT_PROVEN`、`NEXT_DEVELOPMENT_SLICE=STOP`、`TARGET_SHA_AUTHORIZED=NO`、`GATED_CANDIDATE_AUTHORIZED=NO`。新增能力探针没有清除 C7 外部观测阻断，不创建候选，不执行 commit/push。详见 `.ai/handoffs/c7-tl-perf-01-observability-capability-review-prompt-20260901-v4.md`、`.ai/handoffs/c7-tl-perf-01-observability-capability-review-response-20260901-v4.md`。
- V216 (2026-09-01): 在已恢复的 `100.97.138.46:5556` 上补做当前图形观测能力探针。`adb get-state` 退出码为 `0`；HWC `composer@2.1-service` PID `95` 与 SurfaceFlinger PID `848` 均存活，UID=`1000`、`TracerPid=0`、`Seccomp=0`、`NoNewPrivs=0`。`lshal list -A -i -p -c -e` 对 composer 返回退出码 `72` 并标记 `non-responsive`，`lshal debug -E ...IComposer/default` 退出码 `0` 但输出 `0` 字节；`/sys/kernel/debug/dri` 不存在，tracefs 可读且未发现命名为 HWC/composer/SurfaceFlinger 的内核事件。该探针没有打开 tracing、修改 buffer、写 tracefs、安装 APK、清数据、写 SMB/NAS 或访问 5555。结果仅将 HWC 语义返回和逐帧绑定缺口固化为当前 Redroid 观测能力阻断，不归因于播放器代码；`SURFACE_COMPOSITION_EVIDENCE`、`TL_PERF_01_STAGE_ACCEPTANCE` 继续 `BLOCKED`，`ZERO_STUTTER=NOT_PROVEN`，`NEXT_DEVELOPMENT_SLICE=STOP`，不创建候选，不执行 commit/push。详见 `.ai/handoffs/c7-p0-runs/observability-capability-20260901.md`。
- V215 (2026-09-01): 将新鲜 70 秒 trace 的 V3 复核请求发送到精确 `redroid_player-Web-A` Project 内新建普通 Chat（`6a964114-6ed0-83e8-8f54-1530c44c0443`）；发送前重新确认账号 `Quinn Heel`、Project-only memory、普通 Chat、`Pro/GPT-5.6 Sol`、无 fallback，网页用时约 2m06s 返回完整固定字段。Web A 复核确认 `ROOT_OBSERVABILITY=PASS`、`DRM_ACTIVITY_EVIDENCE=PASS`、`PLAYBACK_TO_EOF=PASS`，但 `SURFACE_COMPOSITION_EVIDENCE=BLOCKED`、`TL_PERF_01_STAGE_ACCEPTANCE=BLOCKED`、`ZERO_STUTTER=NOT_PROVEN`、`NEXT_DEVELOPMENT_SLICE=STOP`、`SCOPE_X_IMPACT=NONE`、`TARGET_SHA_AUTHORIZED=NO`、`GATED_CANDIDATE_AUTHORIZED=NO`；剩余阻断仍为缺少媒体唯一帧到 HWC validate/present 和 actual-present/fence 的可关联完整链路，且 trace 存在解析错误。该 Prompt 未携带完整 Host/latency 子项数值，Web A 将两项保守记为 `BLOCKED`；Local Codex 保留已有当前工作树 Host 隔离和 latency 清零采样 PASS，不影响核心 C7 阻断。不创建候选，不执行 commit/push。详见 `.ai/handoffs/c7-tl-perf-01-fresh-trace-review-prompt-20260901-v3.md`、`.ai/handoffs/c7-tl-perf-01-fresh-trace-review-response-20260901-v3.md`。
- V214 (2026-09-01): 将新鲜 trace 交给精确 `redroid_player-Web-A` Project 的新普通 Chat V2（页面仍为 Project URL、`Pro`，DOM 用户消息 ID=`4ab50a1e-df3c-4b29-b13f-d4e0d6f6e1c9`）；网页显示用户消息已提交，但助手只返回生成错误，没有固定字段。该次按 `WEB_OUTPUT_INCOMPLETE` 归档，不点击会将请求带到全局 Chat 的错误页重试，也不把它当作新裁决；继续采用上一轮完整 Web A 字段：`SURFACE_COMPOSITION_EVIDENCE=BLOCKED`、`TL_PERF_01_STAGE_ACCEPTANCE=BLOCKED`、`ZERO_STUTTER=NOT_PROVEN`、`NEXT_DEVELOPMENT_SLICE=STOP`、`TARGET_SHA_AUTHORIZED=NO`、`GATED_CANDIDATE_AUTHORIZED=NO`。未向全局 Chat 发送消息，不执行 commit/push。详见 `.ai/handoffs/c7-tl-perf-01-fresh-trace-review-prompt-20260901-v2.md`、`.ai/handoffs/c7-p0-runs/xe-drm-20260901-103309-04774451/analysis.md`。
- V213 (2026-09-01): 5556 恢复后追加一轮去除 `scheduler/power` 噪声的 SurfaceFlinger 帧源 + 图形/fence 70 秒 Perfetto 复核；当前 APK/媒体身份匹配，17 个采集命令退出码全为 `0`，trace 为 `15,993,635` 字节、SHA-256=`BB94AAFBA23D6BC5484B95C1F9D9D8F6DB15089070DD8BFB32B1D621403D713C`。Trace Processor 虽正常退出且 `ftrace_setup_errors=0`、`mismatched_sched_switch_tids=0`，但仍有 `1834` 个负时间戳、`1983/1779` 个 FrameTimeline/graphics 解析错误；i915 request/fence 活动存在，`drm_vblank`、HWC/plane/xe 事件均为 `0`。目标 SurfaceView 在实际帧表中仍无逐帧记录，只有事务项，`PresentFenceSignaled` 无目标 layer/frame/buffer 绑定；本轮只能加强 DRM/fence 活动事实，不能补齐 producer→acquire/latch→HWC validate/present→actual-present/fence 闭环。`SURFACE_COMPOSITION_EVIDENCE`、`TL_PERF_01_STAGE_ACCEPTANCE` 继续 `BLOCKED`，`ZERO_STUTTER=NOT_PROVEN`，`NEXT_DEVELOPMENT_SLICE=STOP`，不创建 `TARGET_SHA`/`GATED_CANDIDATE_SHA`，不执行 commit/push。详见 `.ai/handoffs/c7-p0-runs/xe-drm-20260901-103309-04774451/analysis.md`。
- V212 (2026-09-01): 在目标设备恢复后的新鲜证据复核中，按 Project-only `redroid_player-Web-A` 新普通 Chat（`6a963696-0514-83e8-8a45-bb910e5a2642`、页面 `Pro`/`GPT-5.6 Sol`）发送并收到完整固定字段。Web A 确认 `ROOT_OBSERVABILITY=PASS`、`DRM_ACTIVITY_EVIDENCE=PASS`、`HOST_SURFACE_LAYOUT_ISOLATION=PASS`、`PLAYBACK_TO_EOF=PASS`、`SURFACEVIEW_LATENCY_AFTER_EXPLICIT_CLEAR=PASS`，但 `SURFACE_COMPOSITION_EVIDENCE=BLOCKED`、`TL_PERF_01_STAGE_ACCEPTANCE=BLOCKED`、`ZERO_STUTTER=NOT_PROVEN`、`NEXT_DEVELOPMENT_SLICE=STOP`、`SCOPE_X_IMPACT=NONE`、`TARGET_SHA_AUTHORIZED=NO`、`GATED_CANDIDATE_AUTHORIZED=NO`。Web A 的剩余阻断为缺少媒体唯一帧/缓冲区 ID 贯通 source/decoder/producer/acquire/latch/actual-present/retire/present-fence 的完整逐帧链路，以及 HWC validate/present 原始返回、requested/post-validate composition、fallback 和 present-fence 语义；该结论与本地新鲜 latency/动态层证据一致。不创建 `TARGET_SHA`/`GATED_CANDIDATE_SHA`，不执行 commit/push。提示词和回复分别归档于 `.ai/handoffs/c7-tl-perf-01-fresh-device-review-prompt-20260901.md` 与 `.ai/handoffs/c7-tl-perf-01-fresh-device-review-response-20260901.md`。
- V211 (2026-09-01): 用户确认 `100.97.138.46:5556` 恢复后，重新连接验证 ADB `device`、root、Android 13/Redroid，并以当前 Debug APK SHA `3BDF3683D0A73F06D9D9DAE398EAB8401957857A0D802DE397EE2DD19A621DF0` 和固定媒体完成 60 秒冷启动及启动至 EOF 动态层复核。两次采集全部命令退出码为 `0`；播放均以 VAAPI `vaapi-copy` 到达 `positionMs=60000`/`finished playback, success`，未见 FATAL/ANR。显式清零后的视频 BLAST 层得到 `1,733` 个唯一 actual-present 时间戳、`1,732` 个间隔，覆盖约 `57.714 s`，最小/中位/最大 `13.649760/33.369248/36.002620 ms`，超过 `1.5` 个 `33.333333 ms` 周期的间隔为 `0`；该结果仅是清零后的呈现节奏证据，不是逐源帧零卡顿证明。启动至 EOF 动态快照共 `14` 点，均观察到视频 BLAST、Background for SurfaceView、`HWC2On1Adapter` 和 Last requested HWC1 state；同期 `1,812` 条无效合成转换告警归属于 `Dim Layer for - WindowedMagnification`（`1,807`）和 `DefaultTaskDisplayArea`（`5`），没有按视频 BLAST 层名报告，但 HWC 原始 validate/present 返回、fallback 及视频唯一 frame/buffer 到 actual-present/fence 的闭环仍缺失。`TARGET_DEVICE_CONNECTIVITY=PASS`、`PLAYBACK_TO_EOF=PASS`、`SURFACEVIEW_LATENCY_AFTER_EXPLICIT_CLEAR=PASS_NO_INTERVAL_OVER_1_5_PERIOD`，`SURFACE_COMPOSITION_EVIDENCE`/`TL_PERF_01_STAGE_ACCEPTANCE` 仍 `BLOCKED`，`ZERO_STUTTER=NOT_PROVEN`，不创建 `TARGET_SHA`/`GATED_CANDIDATE_SHA`，不执行 commit/push。详见 `.ai/handoffs/c7-p0-runs/current-latency-clear-20260901-100339-a84a30a5/latency-clear-analysis.md`。
- V210 (2026-08-28): 继续执行目标设备只读观测前，重新核验授权 Redroid `100.97.138.46:5556`；设备由 ADB `offline` 断开后，重新连接返回 Windows `10060`，目标从 `adb devices` 消失，TCP `5556` 和 Ping 均失败。未改用已否定的 `5666`，未安装 APK、清理数据、修改配置、写 SMB/NAS 或访问 `5555`。该外部连接状态暂时阻断新的目标层 latency、SurfaceFlinger、Perfetto 和播放验收；此前合并证据 Web A 子门禁 `ROOT/DRM/HOST=PASS`、Surface composition/正式阶段/zero-stutter 结论保持不变。
- V209 (2026-08-28): 针对上一轮 Web A 因 Prompt 未携带已归档 DRM/Host 证据而产生的两个输入性 `BLOCKED`，在同一 `redroid_player-Web-A` Project-only 普通 Chat（`6a911238-2b88-83e8-9ff2-4da7b16a2516`、`Pro`）自动发送合并证据补充；Web A 用时约 `2m31s` 返回完整固定字段，确认 `ROOT_OBSERVABILITY=PASS`、`DRM_ACTIVITY_EVIDENCE=PASS`、`HOST_SURFACE_LAYOUT_ISOLATION=PASS`。该 PASS 只关闭 root/DRM 活动存在性和当前工作树 Host 布局隔离的狭义子项，不代表目标设备 composition 或逐帧 present。由于目标 SurfaceView 行为 `0`、ftrace 存在 CPU 数据丢失/时间戳丢弃/图形解析错误，且没有媒体唯一 frame/buffer ID 到 producer、acquire/latch、HWC validate/present、fallback、actual-present/retire/present-fence 的完整绑定，`SURFACE_COMPOSITION_EVIDENCE`、`TL_PERF_01_STAGE_ACCEPTANCE` 继续 `BLOCKED`，`USER_PRODUCT_CRITERION=ACCEPTED_LIMITED`，`ZERO_STUTTER=NOT_PROVEN`，`NEXT_DEVELOPMENT_SLICE=STOP`，不授权 `TARGET_SHA`/`GATED_CANDIDATE_SHA`，不执行 commit/push。详见 `.ai/handoffs/c7-tl-perf-01-consolidated-evidence-review-response-20260828.md`。
- V208 (2026-08-28): 在精确 `redroid_player-Web-A` Project-only memory 的新普通 Chat（`6a911238-2b88-83e8-9ff2-4da7b16a2516`、Model Option `Pro`）自动发送 Binder/scheduler 补充复核；Web A 用时约 `3m40s` 返回完整固定字段。该轮确认 `WEB_A_C7_BINDER_SCHEDULER_REVIEW=PASS`、`ROOT_OBSERVABILITY=PASS`，但因本轮摘要未携带先前独立归档的显式 DRM 与 Host 证据，`DRM_ACTIVITY_EVIDENCE` 和 `HOST_SURFACE_LAYOUT_ISOLATION` 在该轮均为 `BLOCKED`；先前 root strace 与 Host 复核的独立结论仍分别保留。`SURFACE_COMPOSITION_EVIDENCE`、`TL_PERF_01_STAGE_ACCEPTANCE` 继续 `BLOCKED`，`USER_PRODUCT_CRITERION=ACCEPTED_LIMITED`，`ZERO_STUTTER=NOT_PROVEN`，`NEXT_DEVELOPMENT_SLICE=STOP`，`TARGET_SHA_AUTHORIZED=NO`、`GATED_CANDIDATE_AUTHORIZED=NO`。剩余缺口仍是完整有效播放窗口内的目标视频逐帧链：媒体帧号或 buffer ID、producer queue、acquire/latch、HWC validate/present 语义返回、requested/post-validate composition、fallback 和 actual-present/retire/present-fence 绑定；不执行 commit/push。详见 `.ai/handoffs/c7-tl-perf-01-binder-scheduler-review-response-20260828.md` 和 `.ai/handoffs/c7-p0-runs/xe-drm-20260828-121535-700f5cd3/binder-scheduler-sf-analysis.md`。
- V207 (2026-08-28): 在授权 `100.97.138.46:5556` 上完成包含 SurfaceFlinger frame、进程元数据、Binder、scheduler、DRM/fence 的 70 秒合并 trace；当前 Debug APK/同一 60 秒媒体身份匹配，trace `67,034,331` 字节且采集命令全部退出 `0`。新增证据将 `385` 个 HWC composer Binder 事务和 `671` 个 SurfaceFlinger Binder 事务归属到对应 host TID，事务 received 链完整、failed buffer release 为 `0`，但 Binder code 未映射到 HIDL 方法且没有 HWC 返回结构。`actual_frame_timeline_slice` 仅 `264` 行，目标 SurfaceView 为 `0`；`PresentFenceSignaled` 仅 `183` 个通用事件。Trace Processor 同时报告 CPU 1/7 ftrace data loss、scheduler TID 不匹配、时间戳下溢和 FrameTimeline parser 错误，ftrace 实际跨度约 `13.225 s`，不能代表完整播放窗口。`SURFACE_COMPOSITION_EVIDENCE`、`TL_PERF_01_STAGE_ACCEPTANCE` 继续 `BLOCKED`，`ZERO_STUTTER=NOT_PROVEN`，用户有限 HUD 口径仍 `ACCEPTED_LIMITED`，下一切片 `STOP`；不创建 `TARGET_SHA`/`GATED_CANDIDATE_SHA`，不执行 commit/push。详见 `.ai/handoffs/c7-p0-runs/xe-drm-20260828-121535-700f5cd3/binder-scheduler-sf-analysis.md` 和 `.ai/handoffs/c7-p0-runs/c7-target-observability-capability-20260828.md`。
- V206 (2026-08-28): 在授权 `100.97.138.46:5556` 上发现并验证 `adb shell su 0` 的 root 只读观测入口；以当前 Debug APK、同一 60 秒媒体和 14 个 SurfaceFlinger layer 采样完成绑定复核，并对 HWC PID 95、SurfaceFlinger PID 818 做完整播放窗口 root `strace`。HWC trace 记录 `6598` 次 ioctl（含 `64` 次 DRM、失败 `0`），SurfaceFlinger trace 记录 `11002` 次 ioctl（含 `2546` 次 `SYNC_IOC_FILE_INFO`、失败 `6`）；新增证据证明 root 观测能力和 DRM 活动，但没有 HWC `validate/present` 原始语义返回、fallback 或媒体帧到 actual-present 的逐帧闭环。Web A 完整复核将 `ROOT_OBSERVABILITY`、`DRM_ACTIVITY_EVIDENCE` 和 `HOST_SURFACE_LAYOUT_ISOLATION` 记为 `PASS`，但 `SURFACE_COMPOSITION_EVIDENCE`、`TL_PERF_01_STAGE_ACCEPTANCE` 仍为 `BLOCKED`，`ZERO_STUTTER=NOT_PROVEN`，`NEXT_DEVELOPMENT_SLICE=STOP`，不授权 `TARGET_SHA`/`GATED_CANDIDATE_SHA`，不执行 commit/push。详见 `.ai/handoffs/c7-p0-runs/hwc-transition-20260828-113431-9b10b512/root-strace-evidence.md` 和 `.ai/handoffs/c7-tl-perf-01-root-strace-review-response-20260828.md`。
- V205 (2026-08-28): 在精确 `redroid_player-Web-A` Project 的同一普通 Chat（`6a90f9ff-99f0-83e8-991b-12a66bc00ece`、`Pro → GPT-5.6 Sol`）发送当前 Host/Robolectric 证据补充复核；Web A 用时约 1m54s 返回完整固定字段，将 `HOST_SURFACE_LAYOUT_ISOLATION` 从本轮待复核状态关闭为 `PASS`。该结论绑定当前工作树、Debug APK 和 `TimelineSurfaceIsolationTest` 原始 XML；`SURFACE_COMPOSITION_EVIDENCE`、`TL_PERF_01_STAGE_ACCEPTANCE` 仍为 `BLOCKED`，`ZERO_STUTTER=NOT_PROVEN`，`NEXT_DEVELOPMENT_SLICE=STOP`，不授权 `TARGET_SHA`/`GATED_CANDIDATE_SHA`，不执行 commit/push。详见 `.ai/handoffs/c7-tl-perf-01-host-evidence-followup-response-20260828.md`。
- V204 (2026-08-28): 在精确 `redroid_player-Web-A` Project 的新普通 Chat（`6a90f9ff-99f0-83e8-991b-12a66bc00ece`、`Pro → GPT-5.6 Sol`）发送产品口径复核 Prompt，Web A 在 2m59s 内返回完整固定字段：`USER_PRODUCT_CRITERION=ACCEPTED_LIMITED`，但 `WEB_A_C7_SURFACE_REVIEW`、`HOST_SURFACE_LAYOUT_ISOLATION`、`SURFACE_COMPOSITION_EVIDENCE` 和 `TL_PERF_01_STAGE_ACCEPTANCE` 均为 `BLOCKED`，`NEXT_DEVELOPMENT_SLICE=STOP`，不授权 `TARGET_SHA`/`GATED_CANDIDATE_SHA` 或 commit/push。随后当前工作树定向测试 `23/23`、`TimelineSurfaceIsolationTest 2/2` 和 Debug assemble 均退出 `0`；Host 证据已单独归档，但仍不能替代 SurfaceFlinger/HWC 逐帧链路，C7 保持 `BLOCKED`。详见 `.ai/handoffs/c7-tl-perf-01-product-criterion-review-response-20260828.md` 和 `.ai/handoffs/c7-p0-runs/current-host-surface-isolation-20260828-030900.md`。
- V203 (2026-08-28): 按用户确认，暂以播放期间 HUD 源/输出均为 `30 FPS` 且解码/输出丢帧为 `0/0` 作为产品层有限验收口径；现有 7 个样本覆盖约 42.5 秒，但采样并非逐帧连续。该口径仅登记为局部通过，不改变 `TL-PERF-01` 正式技术门禁、Web A 阻断、Surface composition/逐帧证据缺口、下一切片 `STOP`，不创建 `TARGET_SHA`/`GATED_CANDIDATE_SHA`，不执行 commit/push。
- V202 (2026-08-28): 为排除调度事件造成的采集丢数，在授权 `100.97.138.46:5556` 上以同一当前 Debug APK、同一 60 秒媒体和不含 `sched/cpu_idle` 的硬件-only 配置完成 70 秒 Perfetto 复核；配置、采集、拉取和清理命令全部退出码为 `0`，Trace Processor 健康项为 `0`，未报告 ftrace data loss。实际导入只有 `3653/3653/3693` 个 i915 request queue/add/retire、`7807` 个 dma_fence signal 和 `209` 对 fence wait，`xe:*`、DRM vblank、gpu_scheduler、i915 flip/vblank/pipe-update/plane 均为 `0` 行。该结果排除了上一轮调度噪声解释，但仍不提供 HWC 原始 validate/present 返回值或视频 SurfaceView producer-to-present 逐帧链路；C7 继续 `BLOCKED`、下一切片 `STOP`，不创建 `TARGET_SHA`/`GATED_CANDIDATE_SHA`，不执行 commit/push。详见 `.ai/handoffs/c7-p0-runs/xe-drm-hardware-only-20260828.md`。
- V201 (2026-08-28): 对授权 `100.97.138.46:5556` 做现有观测能力复核：Perfetto 仅注册 `android.surfaceflinger.frame` 与 `android.surfaceflinger.frametimeline`，`--timestats` 两种形式均为 0 字节，`--frame-timeline` 返回普通 dump，`--planner` 为 disabled；目标 shell 为 `uid=2000`、`ptrace_scope=1`，HWC PID `95` 的原始返回仍不可观测。没有发现可在不改码和不改变目标权限的前提下补齐逐层 validate/present 或 producer-to-present 逐帧证据的现有接口，C7 继续 `BLOCKED`、下一切片 `STOP`。详见 `.ai/handoffs/c7-p0-runs/c7-target-observability-capability-20260828.md`。
- V200 (2026-08-28): 在精确 `redroid_player-Web-A` Project 的新普通 Chat（`6a90e275-e35c-83e8-a4da-ee107cd07719`、Model Option `Pro`）发送当前 ftrace 重分类复审 Prompt；Web A 完整回复确认 EOF 长间隔可有限重分类为 EOF/Surface teardown，但 `SURFACE_COMPOSITION` 与 `ZERO_STUTTER` 仍 `BLOCKED`，`HOST_SURFACE_LAYOUT_ISOLATION=PASS`，`NEXT_DEVELOPMENT_SLICE=STOP`，`TARGET_SHA_AUTHORIZED=NO`、`GATED_CANDIDATE_AUTHORIZED=NO`。保持不改码、不提交、不推送；详见 `.ai/handoffs/c7-tl-perf-01-web-a-response-20260828.md`。
- V198 (2026-08-28): 根据授权目标 tracefs 的实际事件列表，补做显式 DRM/dma_fence/gpu_scheduler/i915 事件的 70 秒精简 Perfetto 复核。Trace Processor/SQL 退出码为 `0`，`ftrace_setup_errors` 从通用配置的 `54` 降至 `35`；记录 `7831` 个 dma_fence signal、`3655` 个 i915 request queue/add、`3695` 个 retire，`225` 个 fence wait 的持续时间为 `104–108520 ns`，超过一帧和 `50 ms` 均为 `0`。HWC 播放窗口大间隔前的 `1836` 个间隔为 `32.258992–35.699805 ms`，唯一 `4.434235621 s` 间隔与同次 EOF 相差约 `43 ms`，重分类为 EOF/teardown 边界。该证据仍不是 HWC 驱动返回值或视频逐帧零丢帧证明，C7 继续 `BLOCKED`，不创建 `TARGET_SHA`/`GATED_CANDIDATE_SHA`，不执行 commit/push。详见 `.ai/handoffs/c7-p0-runs/perfetto-current-analysis-20260828.md`。
- V199 (2026-08-28): 用同一显式 DRM/dma_fence/gpu_scheduler/i915 事件集合做 10 秒配置健康隔离：去掉 `atrace_categories: gfx` 时 `ftrace_setup_errors=0`，加入 `gfx` 时为 `35`，两次 Trace Processor 均退出 `0` 且丢事件、overrun、missing id、ABI 零长度和 tokenizer 错误均为 `0`。该隔离窗口为空闲采集，没有产生 HWC 行，只能定位 setup error 的类别来源，不能替代播放期 HWC 完整覆盖；C7 仍 `BLOCKED`，不创建 `TARGET_SHA`/`GATED_CANDIDATE_SHA`，不执行 commit/push。详见 `.ai/handoffs/c7-p0-runs/perfetto-current-analysis-20260828.md`。
- V197 (2026-08-28): 对 V196 ftrace-only 采集中的单个 `4.433465741 s` HWC 间隔做目标 uptime/wall 时钟和同次 logcat 对齐：ftrace 起点约为 `21:43:39.973 UTC`，首帧为 `21:43:44.151 UTC`，EOF 为 `21:44:43.611 UTC`，大间隔起点约为 `21:44:43.882 UTC`，即 EOF 后约 `271 ms`。因此该间隔重分类为 EOF/Surface teardown，不作为播放中卡顿；其前播放窗口的 `1146` 个间隔为 `32.426575–33.951670 ms`，超过 `50 ms` 的间隔为 `0`。该重分类不补齐 HWC 驱动返回值、完整 tracepoint 覆盖或视频逐帧证据，C7 仍为 `BLOCKED`，不创建 `TARGET_SHA`/`GATED_CANDIDATE_SHA`，不执行 commit/push。详见 `.ai/handoffs/c7-p0-runs/perfetto-current-analysis-20260828.md`。
- V196 (2026-08-28): 为排除 FrameTimeline 下溢对图形证据的影响，在同一当前 Debug APK、同一 60 秒媒体和授权 `100.97.138.46:5556` 上完成仅启用 `gfx/view/video/sched/freq` ftrace 的 70 秒复核。Trace Processor 导入/SQL 退出码为 `0`，未见 severity error；采到 `1148` 次 `HWC1 prepare`/`HWC1 set`/`HwcPresentOrValidateDisplay`/`HwcPresentDisplay`，`1147` 个相邻 prepare 间隔中有 `1` 个 `4.433465741 s` 大间隔，其余 `1146` 个为 `32.426575–33.951670 ms`，ftrace 丢事件、overrun、missing id 和解析错误为 `0`，但 `ftrace_setup_errors=54`。同一运行日志到达首帧、`positionMs=60000`、EOF success，仍不能证明视频逐帧无丢帧或实体显示无卡顿。该结果只隔离了 FrameTimeline 解析问题，不能关闭共享 SurfaceFlinger/HWC 合成来源未定责、视频逐帧遥测缺失和 C7 门禁；不改码、不创建 `TARGET_SHA`/`GATED_CANDIDATE_SHA`，不执行 commit/push。详见 `.ai/handoffs/c7-p0-runs/perfetto-current-analysis-20260828.md`。
- V195 (2026-08-28): 在同一当前 Debug APK、同一 60 秒测试媒体和授权 `100.97.138.46:5556` 上完成 Perfetto 诊断。当前 trace 中可解析到 `1438` 次 `HWC1 prepare`、`HWC1 set`、`HwcPresentDisplay`、`composeSurfaces` 和 `onFrameAvailable`，`1437` 个相邻 `HWC1 prepare` 间隔为 `33.106775–33.552419 ms`，超过 `50 ms` 的间隔为 `0`，ftrace 丢事件/overrun 为 `0`；但该局部调用节奏不是 HWC 驱动返回类型，也不是逐帧解码/实体显示证明。独立 FrameTimeline trace 的 `299/300` 个实际 DisplayFrame `frame_end` 时间戳为 `1844674407370955158x` 无符号下溢值，Trace Processor 报 `trace_sorter_negative_timestamp_dropped=299`、`frame_timeline_event_parser_errors=300`，jank/present 字段不可用。C7 仍为 `BLOCKED`，`ZERO_STUTTER=NOT_PROVEN`，不改 Native/SMB/Headless，不创建 `TARGET_SHA`/`GATED_CANDIDATE_SHA`，不执行 commit/push。详见 `.ai/handoffs/c7-p0-runs/perfetto-current-analysis-20260828.md`。
- V194 (2026-08-28): 对当前工作树重新执行 `:app:testDefaultDebugUnitTest :app:assembleDefaultDebug --no-daemon --console=plain`；Debug 组装任务为 `UP-TO-DATE`，实际 Qa 单测完成 `1016 tests completed, 4 failed`，命令退出码 `1`。4 个失败仍是既有且不在本轮 TL-PERF-01 范围内的 SMB/无头契约测试：`SmbNativeSafetyWiringTest` 两项、`SmbSafetySourceContractTest` 一项、`HeadlessNativeSafetyWiringTest` 一项；当前时间线改动未触及这些模块，不能为关闭 C7 扩大范围修复。构建同时提示 `local.properties` 的 `sdk.dir` 无效，本轮使用已锁定的环境变量完成组装；C7 仍为 `BLOCKED`，不创建 `TARGET_SHA`/`GATED_CANDIDATE_SHA`，不执行 commit/push。详见本轮命令输出及 V193-V191 的动态设备证据。
- V193 (2026-08-28): 在同一当前 Debug APK、同一 60 秒媒体和授权 Redroid `100.97.138.46:5556` 上完成启动至 EOF 的 14 点动态 `SurfaceFlinger --layers` 采样；全部命令退出码为 `0`，14 个快照均包含同一 BLAST/Background 层及 HWC2On1Adapter 的 HWC1 最近请求，当前运行的 3 条无效转换告警均发生在 EOF 与 Surface detach 之后。该请求状态仍不是驱动返回 trace，C7 保持 `BLOCKED`，不改码、不创建 `TARGET_SHA`/`GATED_CANDIDATE_SHA`，不执行 commit/push。详见 `.ai/handoffs/c7-p0-runs/hwc-transition-20260828-050016-22406b97/analysis.md`。
- V192 (2026-08-28): 在授权 Redroid `100.97.138.46:5556` 上绑定 `/vendor/lib64/hw/hwcomposer.redroid.so` 的 SHA-256 为 `50496DBD458BEE8217547030D2FED6F7267CFE56D643C94F3EE74B3554D23B75`，与公开 `device_redroid-prebuilts` 的 `a33ef6f` 版本及当前主分支对应文件一致；目标图形栈为 Android 13、host GPU、Mesa/GBM、`HWC2On1Adapter`/HWC 1.1。shell 对 HWC 服务 PID `95` 的 `strace` attach 被 `Operation not permitted` 拒绝，驱动原始返回类型仍不可观测，C7 保持 `BLOCKED`，不改码、不创建 `TARGET_SHA`/`GATED_CANDIDATE_SHA`，不执行 commit/push。详见 `.ai/handoffs/c7-p0-runs/current-hwc-provenance-20260828/metadata.md`。
- V191 (2026-08-28): 对照官方 AOSP `SurfaceView`、`OutputLayer` 和 `HWC2On1Adapter` 源码，确认目标告警涉及 framework 创建的 `Background for SurfaceView` 颜色层；当前/基线均使用相同的全屏 BLAST 与背景层结构，HWC1.1 适配使平台合成转换成为高可信外部方向，但尚无驱动返回类型的直接 trace。应用侧未采用会改变 Surface 合成路径或遮挡控件的推测性修复，C7 仍为 `BLOCKED`，不改码、不创建 `TARGET_SHA`/`GATED_CANDIDATE_SHA`，不执行 commit/push。详见 `.ai/handoffs/c7-tl-perf-01-target-device-evidence.md`。
- V190 (2026-08-28): 按 Web A P0 要求，在授权 Redroid `100.97.138.46:5556` 上对当前 Debug APK 的视频 BLAST 层执行全层及 per-layer `SurfaceFlinger --latency-clear`，随后连续查询 120 次；全部命令退出码为 `0`，1704 个 actual-present 时间戳的 1703 个间隔全部为 `33333333 ns`，非正和超过 1.5 刷新周期的间隔均为 0。当前进程正常以 `vaapi-copy` 完成同一 60 秒片源；EOF 后仍有 3 条合成告警。清零后结果只证明测量窗口内的呈现节奏稳定，不证明全启动到 EOF 逐帧零卡顿、解码/VO 丢帧为 0 或实体 Android 通过；`SURFACE_COMPOSITION`、`ZERO_STUTTER` 和 C7 继续阻断，不改码、不创建 `TARGET_SHA`/`GATED_CANDIDATE_SHA`，不执行 commit/push。详见 `.ai/handoffs/c7-p0-runs/current-latency-clear-20260828-042255-d5b4afe9/metadata.md`。
- V189 (2026-08-28): 在授权 Redroid `100.97.138.46:5556` 上以同一当前 Debug APK 和同一非用户 4K 片源补做 fresh HUD 视频诊断采样；约 42.5 秒内 7 个观测点均为源/输出 `30.00/30.00 FPS`、HUD 解码/输出丢帧 `0/0`、`vaapi-copy`、缓存 100%，随后自然到达 60 秒 EOF。采样受 `uiautomator dump` 开销影响，不是连续逐帧证据；`vo-drop-frame-count`/`drop-frame-count` 仍不可用，EOF 后 3 条合成告警的来源仍未定责，`ZERO_STUTTER=NOT_PROVEN`、C7 继续 `BLOCKED`。本轮不改码、不创建 `TARGET_SHA`/`GATED_CANDIDATE_SHA`，不执行 commit/push。详见 `.ai/handoffs/c7-p0-runs/current-hud-fps-45s-20260828-040034/metadata.md`。
- V188 (2026-08-28): 在授权 Redroid `100.97.138.46:5556` 上以同一当前 Debug APK、同一非用户 4K 片源完成 fresh 60 秒冷启动复核；所有 ADB 采集命令退出码为 `0`，VAAPI `vaapi-copy` 硬解并自然到达 `positionMs=60000`/EOF success。新鲜时间窗的 4 条 SurfaceView 合成告警仅落在启动前和 EOF 后，主体播放窗口未见同类告警；启动期 `gfxinfo` 的 2 个 UI 帧全为 janky 不能换算为视频掉帧，前后告警快照差值因环形日志轮转无效。共享合成转换来源、视频逐帧遥测和实体 Android 证据仍未解决，`ZERO_STUTTER=NOT_PROVEN`、C7 继续 `BLOCKED`，不改码、不创建 `TARGET_SHA`/`GATED_CANDIDATE_SHA`，不执行 commit/push。详见 `.ai/handoffs/c7-p0-runs/current-60s-fresh-sfmetrics-20260828-033657-a53154dd/metadata.md`。
- V187 (2026-08-28): 在授权 Redroid `100.97.138.46:5556` 上完成当前 Debug APK 与 exact baseline 的
  C7 TL-PERF-01 Surface A/B 复核，并补充当前 APK 约 60.2 秒连续 SurfaceView latency 证据。基线和当前
  均复现相同的 SurfaceFlinger 无效合成类型转换，未复现 current-only 回归；连续采样在初始窗口出现
  `66666666/99999999/66666666 ns` 三个间隔缺口，之后约 60 秒保持 30 Hz，播放正常到达 EOF。6 条合成
  告警集中在启动和 EOF 后的 Background SurfaceView 层，稳定 BLAST 视频层未见同类告警。官方 AOSP
  语义仅能确认 SurfaceFlinger 合成状态诊断，不能确定应用 Surface 或 Redroid HWC 责任；因此
  `ZERO_STUTTER=NOT_PROVEN`、`SURFACE_COMPOSITION=CHANGES_REQUIRED`，C7 继续 `BLOCKED`，不进入
  TL-PERF-02，不创建 `TARGET_SHA`/`GATED_CANDIDATE_SHA`，不执行 commit/push。详见
  `.ai/handoffs/c7-tl-perf-01-target-device-evidence.md` 和
  `.ai/handoffs/c7-p0-runs/current-60s-latency-continuous-20260828-032300/`。
- V186 (2026-08-19): `192.168.192.159:5556` 已通过 ZeroTier 恢复为可用的 Redroid Android 13
  x86_64 目标；在不清数据、不改真实 SMB 配置和不写用户媒体的前提下，以 `adb install -r -t` 安装
  V185 Candidate，设备 APK SHA-256 为
  `A2AF1E94ADE6445B17D4480C0140D98547C4C2D6E58EDE05E2348A10300A08D3`，与 Candidate 精确匹配，
  外部、APK 内嵌及绑定 Native SHA-256 均为
  `963C144B2F71F0247B07DCA3C087E479F8EDA5CCF125C2E5A52312D345B45202`。只读真实 SMB 播放
  `X-Men.First.Class.2011.2160p.BluRay.REMUX.HEVC.DTS-HD.MA.5.1-FGT.mkv` 时，Native 确认大小
  `45123402084`，随后出现 `Opening done`、`file-loaded`、首帧和音视频播放，播放位置从
  `2939000` 增长到 `2979366` ms；大文件播放黑屏和进度不动在当前 Candidate 上未复现。用户随后人工
  完成播放和返回操作，设备历史记录到大小 `7685807875` 的《画江湖之天罡》播放位置 `600880` ms；
  返回后 Launcher 为 `topResumedActivity`，Activity/Window 中无 `MPVActivity` 或播放器确认对话框。
  含字面 `HDR+` 的“黑鹰坠落”目录已由 Native `list_dir` 按原名打开，证明 `+` 未被改为空格；但该片
  本身未形成 `Opening done` 或播放历史，因此不记为该具体文件播放 PASS。当前 Candidate 的 Home 场景为
  `LAUNCH_PASS`、fatal/ANR 为 0，设备 provenance 为 `EXACT_APK_HASH_MATCH`。未操作 5555、未清数据、
  未修改真实 SMB 配置、未写或删除用户媒体、未执行 commit/push。
- V185 (2026-08-19): 在已发布 HEAD `cc050ed3568dfd24bc7d2a37ef0e30e30c438a7a` 的未提交工作树上，
  确定性定位并整改大文件播放黑屏的两条独立启动路径缺陷：异步 SMB 配置完成后注册
  `SurfaceHolder.Callback` 可能错过已创建 Surface，现由可测试生命周期协调器补偿当前有效 Surface、避免
  重复 attach/load，并在重建时恢复当前 VO；Native SMB URI 解码不再把字面 `+` 错误转换为空格，仍仅对
  `%2B/%2b` 解码加号并保持 traversal、反斜杠、冒号、NUL 和输出溢出 fail-closed。播放器返回键保留
  删除忙碌、锁定 UI、时间线详情三个前置分支，其余情况直接退出，不再显示播放列表确认框或设置项。
  三项均完成确定性 RED→GREEN；Native Host 全套通过，无过滤 QA/Debug 兼容入口以 `--rerun-tasks`
  重新执行后为 159 suites、984 tests、0 failure、0 error、0 skipped，Candidate 构建成功且无 QA seam。
  Candidate APK SHA-256 为 `A2AF1E94ADE6445B17D4480C0140D98547C4C2D6E58EDE05E2348A10300A08D3`，
  WSL、外部及 APK 内 Native SHA-256 均为
  `963C144B2F71F0247B07DCA3C087E479F8EDA5CCF125C2E5A52312D345B45202`；provenance 绑定为
  `HEAD_PLUS_WORKTREE_SNAPSHOT`、`releaseEligible=false`。独立代码审核无 Critical/代码 Required；其
  验证 Required 已由上述无过滤全量测试关闭。`10.144.144.1:5556` 在安装前从 ADB 列表消失，主动连接及
  TCP 5556/80 均超时，因此 Candidate 未安装、APK 哈希未设备绑定，含 `+` 的同一大文件、45.1 GB 文件、
  小文件、`time-pos` 增长和直接退出设备验收均为 `【外部条件阻断】`。未操作 5555、未清数据、未修改真实
  SMB 配置、未写用户媒体、未执行 commit/push。
- V184 (2026-08-18): 重新锁定根仓 HEAD `cc050ed3568dfd24bc7d2a37ef0e30e30c438a7a`，远端同分支
  SHA 一致，工作树干净。用户提供的 `10.144.144.1:5556` 确认为 Redroid Android 13 x86_64；当前
  Candidate APK SHA-256 为 `57051155269DA5A60958CDCF37FB0444958267597026228ABEC335A78FE7AAC0`，
  内嵌及外部 Native SHA-256 为 `C1AE2FF7C35773132229311A7EECB8734F9C10C96F3105791D6C5575F1FD8173`，
  通过 `adb install -r -t` 安装后设备 APK 哈希精确匹配，设备 provenance 为 `EXACT_APK_HASH_MATCH`。
  当前 Candidate 的 Home 启动记录为 `LAUNCH_PASS`，PID `6373`，fatal/ANR 为 0；既有 SMB 配置只读打开
  `transfer_test/timeline_4k_smb_100s.mp4`，Native 日志确认文件大小 `253294414`、`Opening done`，
  播放启动记录为 `LAUNCH_PASS`，fatal/ANR 为 0。#6/#7 的人工双指时间窗仍为 `MANUAL_GESTURE_NOT_RUN`；
  本机未找到 scrcpy，`http://10.144.144.1` 仅为 fnOS 页面，不能据此伪造人工触控证据。本轮未操作 5555、
  未修改真实 SMB 配置、未操作用户媒体、未执行 commit/push。
- V183 (2026-08-17): 根据产品需求和用户澄清重新分层验收证据。项目目标环境明确为 Redroid Android 13
  x86_64，操作方式包括 scrcpy、鼠标和触控模拟；因此缺少非 Redroid 实体 Android 不能作为 Issues #1-#8
  本地整改或 Redroid 目标运行时的前置阻断。当前 `10.144.144.1:5556` 已确认是 Redroid，Candidate
  APK 精确绑定，Home 启动和只读 SMB 打开/播放启动均属于有效的 Redroid 目标运行时证据。Issue #6/#7
  仍保留冻结文本要求的人工双指及时间窗审计；ADB 注入不能冒充人工触控，当前没有形成该项可接受的人工记录，
  记为 `REDROID_RUNTIME_PASS / MANUAL_GESTURE_NOT_RUN`，不再记为因缺少实体 Android 导致的
  `EXTERNAL_RUNTIME_BLOCKED`。本次未操作 5555、未修改真实 SMB 配置、未操作用户媒体、未执行 Git 写操作。
- V182 (2026-08-17): 重新审计实体触控入口。当前 ADB 仅有 `10.144.144.1:5556`，其
  `ro.product.model=redroid13_x86_64`、`ro.product.device=redroid_x86_64`、`ro.hardware=redroid`，
  明确是 Redroid；`http://10.144.144.1` 返回 fnOS 页面。本机没有 Android USB/fastboot 设备，ADB
  mDNS 未发现服务。`192.168.192.159:5556` TCP 端口可达，但 `adb connect` 后仍为 `offline`，
  `adb get-state` 失败，不能作为实体 Android 入口。本轮仅做 ADB/网络/设备属性只读诊断，未操作
  5555、未安装或启动旧地址设备、未修改真实 SMB 配置、未操作用户媒体、未执行 Git 写操作；
  Issue #6/#7 的实体人工双指证据继续为 `【外部条件阻断】`。
- V181 (2026-08-17): 在用户明确提供的 `10.144.144.1:5556` 上完成当前 Candidate 的一次 `adb install -r -t`，
  安装成功，设备 APK SHA-256 为 `656F56D8F66EA882819687D0DD9C3E1795B9C710160CD773AFA469E0FA0B2A5B`，
  与当前 Candidate 完全一致；设备 provenance 为 `EXACT_APK_HASH_MATCH`。自动启动 `HomeActivity` 记录为
  `LAUNCH_PASS`，PID `6175`，`resumedActivityObserved=true`，fatal/ANR 为 0。只读进入现有 SMB 根 `172` 的
  `transfer_test`，Native 日志确认 `rootId=1`、`nassmb` 注册成功，打开
  `transfer_test/timeline_4k_smb_100s.mp4`，远端大小 `253294414`，并出现 `Opening done`；独立记录为
  `device-smb-playback-scenario.json`。`10.144.144.1` HTTP 返回 fnOS 页面，ADB 设备型号为
  `redroid_x86_64`、Android 13，不是实体 Android；人工双指/物理触控证据仍为 `NOT_RUN`、
  `【外部条件阻断】`，不能由 ADB 或 Redroid 播放证据替代。旧的 2026-08-12 `device-scenario.json` 已移动为
  可恢复的 legacy 文件，避免旧地址和旧 APK 证据混入当前记录。本次未操作 5555、未修改真实 SMB 配置、
  未执行 SMB 删除/移动/回收站操作、未执行 Git 写操作。
- V180 (2026-08-17): 用户提供新的 5556 可达入口 `10.144.144.1`；HTTP 返回 200，ADB
  `10.144.144.1:5556` 返回 `device`，产品为 `redroid_x86_64`、Android 13。只读设备包检查显示当前
  安装 APK SHA-256 为 `0F418A8E0DAA5D9712FD561BB836312F86DD7108F523E27ACF9C22A71909C6AD`、
  versionCode `8046`，与当前 Candidate `656F56D8F66EA882819687D0DD9C3E1795B9C710160CD773AFA469E0FA0B2A5B`
  及 Release `DDDFA5D54E82B280C53931F338E75390D80157AE2995105F35D1127F7A44ED4C` 均不一致；
  因未获得本轮 5556 安装写操作的单独授权，未覆盖安装，设备 provenance 仍为未绑定。#8 设备脚本已
  将旧地址与用户明确提供的新 5556 地址纳入 allowlist，并保持 5555/未知序列号 fail-closed。
  本次未操作 5555、未修改真实 SMB 配置、未操作用户媒体、未执行 Git 写操作。
- V179 (2026-08-13): 重新诊断 5556 的外部运行阻断。`192.168.192.159:5556` 的 TCP 可达结果
  来自默认路径经本机 Mihomo Meta Tunnel 的 `198.18.0.1` 源地址；绑定 ZeroTier 地址
  `192.168.192.24` 直连时连接保持 `SynSent`，标准 ADB `CNXN` 无响应。ZeroTier 网卡为 Up，
  但目标邻居状态为 `Incomplete`、链路地址全零，当前证据指向 ZeroTier 对端/5556 主机路径未建立，
  不是 APK 或 Native 代码失败。本轮仅清理已核实的临时本地 ADB 进程，未重启 ZeroTier/Mihomo、
  未修改路由或代理配置；设备、实体双指和真实 NAS 证据继续标记为 `【外部条件阻断】`。
- V178 (2026-08-13): 重新生成当前工作树的 Candidate 与 unsigned Release 工件并刷新 provenance。
  Candidate Debug APK SHA-256 为 `656F56D8F66EA882819687D0DD9C3E1795B9C710160CD773AFA469E0FA0B2A5B`，
  内嵌及绑定 Native SHA-256 为 `F8AC85082652853D44624A6D35C70355D6E7B63745D519C0167DE48C57CCAB38`；
  Release APK SHA-256 为 `DDDFA5D54E82B280C53931F338E75390D80157AE2995105F35D1127F7A44ED4C`，
  内嵌及绑定 Native SHA-256 为 `C1AE2FF7C35773132229311A7EECB8734F9C10C96F3105791D6C5575F1FD8173`。
  ReleaseCheck 退出码为 0、`BUILD SUCCESSFUL`、Candidate/Release 均无 Native seam；本次 provenance
  仍须绑定最终脏工作树快照，`releaseEligible=false`，设备状态 `NOT_RUN`。5556 仅确认连接状态，
  未安装或运行工件；若 ADB 仍不可用，设备、实体双指与真实 NAS 证据继续标记为
  `【外部条件阻断】`。本次未操作 5555、未修改真实 SMB 配置、未操作用户媒体、未执行 Git 写操作。
- V177 (2026-08-13): 继续消除本地证据缺口。#2 发现 `RecycleBinManager.recycle()` 成功写入
  registry 后未把 `insert()` 返回的权威 ID 带回 `RecycleResult.item`；新增 RED 断言并以最小改动
  修复，QA GREEN 后成功结果同时携带唯一 trash path 与 registry ID。当前 Android QA 为 970 tests、
  0 failure、0 error、0 skipped，Debug 单测任务成功；Native/Host runner 16/16、真实隔离 Samba
  `HOST_PASS smb_real_samba`、ASan/UBSan/LeakSanitizer 均通过。5556 端口仍 TCP 可达，但两套
  ADB 37.0.0 客户端均 `connect failed`，标准 ADB `CNXN` 发送后无响应，transport 保持 `offline`；
  未安装、未采集设备 APK/Native/场景或实体双指证据，仍为 `【外部条件阻断】`。本次变更未操作
  5555、未修改真实 SMB 配置、未操作用户媒体，未执行 Git 写操作。
- V176 (2026-08-13): 继续追踪 5556 阻断期间的可替代运行证据。#3 先由真实 Samba `smbd`
  夹具确定性复现：目录永久删除在服务端返回成功但目录仍保留时，原实现会错误返回 OK；Native
  现改为删除前枚举、非空稳定返回 `NOT_EMPTY`，删除后再次确认目录已消失，不递归删除子项。
  新增临时目录/临时端口的真实 SMB Host 测试，使用 `github/libsmb2` 源码临时构建 glibc Host
  版库，避免把 Android/bionic `libsmb2.a` 直接链接到 Host 进程；ASan/UBSan/LeakSanitizer
  通过，输出 `HOST_PASS smb_real_samba`。该夹具覆盖文件移动、同名不同事务目标、恢复、文件
  unlink、空目录 rmdir、非空目录拒绝、子项保留和 traversal fail-closed；不接触用户媒体或真实
  SMB。现有 Native/Host runner 16/16 通过。5556 当前端口可达但 ADB 仍为 `offline`，未安装、未
  采集设备 APK/Native/场景或实体双指证据；该部分仍为 `【外部条件阻断】`。本次快照已串行重建
  Candidate Debug APK `032225EFD8A6BE616C5A1C92E791AC85CADB2DB70699603E04E7302D3AAB897F` /
  Native `25D0C2DE06474840C4DD3B3014E0F9E08002610E1D7D1708BEADAE16D11D7A1D`，以及 unsigned
  Release APK `29130F661B471133BA39881EEF1F909316F846D3C77BD2215002110C00A3099C` / Native
  `3137D50666A756FD6FD2E8CEB13884ACC77D4FD84F9ECE3DFE448CD859696D93`；两份 provenance 均为
  `HEAD_PLUS_WORKTREE_SNAPSHOT`、`releaseEligible=false`、设备 `NOT_RUN`。未执行 Git 写操作。
- V175 (2026-08-13): 继续完成 #5/#7 的 Native/Host 行为证据整改。#5 新增 ASan/UBSan Host 测试
  `smb_stream_generation_session`，实际调用 `smb_stream.cpp` 的 root generation/session 逻辑，证明同配置
  不触发失效，改配置会等待在途 session 锁释放后清理旧 context 并记录新 generation；#7 新增
  `thumbnail_headless_native_cancel`，实际调用 `thumbnail_headless.cpp` 的 Native event wait、同步
  `screenshot-raw` helper，以及 `smb_stream.cpp` 的 read/cancel callback，证明在途读取退出后才达到
  Host quiescence。两项测试使用受控 mpv/SMB 外部 seam，不冒充真实网络 SMB、真实 mpv 或实体设备证据。
  Host runner 在 ASan/UBSan 下 16/16 通过；Android QA 为 157 个 XML、970 tests、0 failure、0 error、
  0 skipped，Debug 单测为 28 个 XML、163 tests、0 failure、0 error、0 skipped。当前工作树强制重建的
  Candidate Debug APK SHA-256 为 `AADBE3652BF1B3893848C88D516E752CEC9BF7B4C14B850CC565F47675B0757E`，
  其嵌入及绑定 Native SHA-256 为 `470E9D1393DBC3E6ADD7AA239A3F6182508404546D1C7CAD8CD6FE7E7D7B2CC3`；
  unsigned Release APK SHA-256 为 `8B029163E57E93F438F4D92209F64C9FF9417C6EEBE3A46A448C74C3D489209C`，
  其嵌入及绑定 Native SHA-256 为 `4C4715A8B432614D51F238447D115D5C5565477C302E4B4E9D33209B3B950803`。
  两份 provenance 均绑定当前脏工作树快照 `HEAD_PLUS_WORKTREE_SNAPSHOT`、`releaseEligible=false`，
  Candidate/Release 的 APK、Native、source snapshot 记录已刷新。5556 仅尝试目标设备连接，实际返回
  `device offline`，断开/重连和端口探测仍失败，未安装、未采集设备场景，旧 APK 证据不复用；当前设备
  绑定为 `【外部条件阻断】`。5555 未操作，未清数据、未卸载、未修改真实 SMB 配置、未操作用户媒体，
  未执行 Git 写操作；当前状态为 `LOCAL_REMEDIATION_CODE_GREEN / EXTERNAL_RUNTIME_BLOCKED`。
- V174 (2026-08-12): 最终独立证据复审补充 Native 测试边界：#5 已通过 DAO/Native coordinator、取消闸门和
  最新 DAO 回滚的确定性 Kotlin 证据，但 `smb_stream.cpp` 的 generation/session 行为尚无独立 Host 行为测试；
  #7 已通过 Worker quiescence、编排和 `thumbnail_cancel_state` 的真实 Host 原子状态测试，但尚无
  `thumbnail_headless.cpp` 的真实 `mpv_wait_event`、同步 `screenshot-raw` 或 SMB read 在途 Host/设备组合证据。
  按要求不对无法确定性复现的 #5 进行投机重构，以上均保留为反证和 Runtime 未完成项。已重新生成
  Candidate/Release provenance 并重新绑定 5556 只读记录；当前状态为
  `LOCAL_REMEDIATION_LOCALLY_GREEN / RUNTIME_EVIDENCE_INCOMPLETE`，真实 SMB/NAS 与实体 Android 人工触控仍为
  `【外部条件阻断】`。
- V173 (2026-08-12): 独立复审补齐 #4 播放器单删接线：当前媒体先冻结 `DeletePlan`，播放器、浏览器
  单删和批删统一调用 `RecycleBinManager.execute(plan)`，新增接线 RED→GREEN 回归；最终全量 QA 为
  157 个 XML、970 tests、0 failure、0 error、0 skipped，Debug 单测为 163 tests、0 failure，
  Host runner 在 ASan/UBSan 下 14/14 通过。当前工作树重建 Candidate Debug APK SHA-256 为
  `0F418A8E0DAA5D9712FD561BB836312F86DD7108F523E27ACF9C22A71909C6AD`，unsigned Release APK
  SHA-256 为 `AD5B6FCD308BB664E9A3CBD1B1B513454A3F245C281231FE8980127A9732500E`，嵌入及独立
  Native SHA-256 均为 `630FA872824A9AD5354C60EBE505ECBD4152A3D3CF14F3EA410755CE6CF17403`。
  Candidate/Release provenance 与最终 source snapshot 位于 `app/build/provenance/`，仍明确为
  `HEAD_PLUS_WORKTREE_SNAPSHOT`、`releaseEligible=false`；5556 已用 `install -r` 安装该 Candidate，
  设备 APK 精确匹配，最终 Home 和系统音频 Player 自动化场景为 `LAUNCH_PASS`，rootless URI 场景为
  `EXPECTED_REJECT_PASS`，三份记录均绑定该 Candidate manifest。#1/#2/#3/#4/#6 的本地/Host/Android
  代码门禁已通过；#5 的确定性 coordinator/gate 证据已通过，
  但真实隔离 SMB 在途 session 的 Player-start harness 未运行；#7 的 Worker quiescence、Native
  cancel-state 和编排测试已通过，但真实 `mpv_wait_event`、同步 `screenshot-raw` 与 SMB read 在途
  组合未运行。真实隔离 SMB/NAS 文件/目录/恢复/清理/进程死亡矩阵，以及实体 Android 的“暂停→fill
  已开始→立即真实双指”仍为 `【外部条件阻断】`。5555 未操作，未清数据、未卸载、未修改真实 SMB
  配置、未操作用户媒体，未执行 Git 写操作；当前状态为
  `LOCAL_REMEDIATION_CODE_GREEN / EXTERNAL_RUNTIME_BLOCKED`。
- V172 (2026-08-12): 继续完成 Issues #1-#8 的本地整改与独立复审。#2 补齐恢复/清理操作的
  pending 事务、权威 orig/trash 路径、唯一目标和 `registryId + root/path/type` 精确收敛，新增
  重启恢复及错配 registry 回归；当前 Android QA 为 157 个 XML、969 tests、0 failure、0 error、
  0 skipped。当前工作树重建 Candidate Debug APK SHA-256 为
  `40E81FABD657722F5DC6D98C705BDC9787AE4A36E72D1D3EF91173C20F071FE0`，unsigned Release APK
  SHA-256 为 `1AFF70029F6002967747B709A4A6664ED77BABAA44FB96BAA4F44D2E6E4D9E19`，嵌入及独立
  Native SHA-256 均为 `630FA872824A9AD5354C60EBE505ECBD4152A3D3CF14F3EA410755CE6CF17403`；
  Host runner 在 ASan/UBSan 下 14/14 通过，构建和测试门禁通过。Candidate/Release provenance、
  当前工作树快照、APK→Native→设备绑定均位于 `app/build/provenance/`，仍明确为
  `HEAD_PLUS_WORKTREE_SNAPSHOT`、`releaseEligible=false`。已授权 5556 以 `install -r` 安装当前
  Candidate，设备 APK 精确匹配；Home 和系统音频 Player 为 `LAUNCH_PASS`，rootless URI 为
  `EXPECTED_REJECT_PASS`。#5 已有 coordinator/gate 的确定性反证和本地 GREEN，但未构造真实隔离 SMB
  在途 session 的 Player-start harness；#7 已有 Worker quiescence、Native cancel-state 和编排测试，
  但未证明真实 `mpv_wait_event`、同步 `screenshot-raw` 与 SMB read 在途组合。真实隔离 SMB/NAS
  文件/目录/恢复/清理/进程死亡矩阵，以及实体 Android 的“暂停→fill 已开始→立即真实双指”仍为
  `【外部条件阻断】`。5555 未操作，未清数据、未卸载、未修改真实 SMB 配置、未操作用户媒体，
  未执行 Git 写操作；当前状态为 `LOCAL_REMEDIATION_CODE_GREEN / EXTERNAL_RUNTIME_BLOCKED`。
- V171 (2026-08-12): 独立代码审核继续发现 #6 的 `MPVActivity.executeMpvCommand` 与
  `submitMpvCommand` 仍有“读取 gesture epoch 后再调用 action”的 TOCTOU 路径；先以缺失
  `submitForMediaAndGestureGeneration` 的编译失败形成 RED，再新增带 Future 返回值的执行屏障，
  将 SeekBar/视频横滑和删除准备统一接入同一 gate，GREEN 后 QA 为 157 个 XML、964 tests、
  0 failure、0 error、0 skipped。当前重建 Candidate Debug APK SHA-256 为
  `08D86D594261D590A6CB4A1978DD97225F1A0CA26728B83AADC4332EDA3614C8`，unsigned Release APK
  SHA-256 为 `E4EC812E7BDB8E09C8E065E490C4B5C2002DF6E1962EED99A2A6E5C1BB39C2D2`，嵌入及独立
  Native SHA-256 仍为 `630FA872824A9AD5354C60EBE505ECBD4152A3D3CF14F3EA410755CE6CF17403`。
  Candidate/Release 的机器可验证 provenance manifest、source snapshot 和设备绑定位于
  `app/build/provenance/`；当前工作树明确绑定 `HEAD_PLUS_WORKTREE_SNAPSHOT`、`releaseEligible=false`。
  5556 已用 `install -r` 安装 Candidate，
  Home/Player 均为 `LAUNCH_PASS`，rootless URI 为 `EXPECTED_REJECT_PASS`，设备 APK 精确匹配
  `08D86D594261D590A6CB4A1978DD97225F1A0CA26728B83AADC4332EDA3614C8`；5555 未操作，未清数据、
  未卸载、未修改真实 SMB 配置、未操作用户媒体。实体人工双指、真实 SMB/NAS 故障矩阵仍为
  `【外部条件阻断】`。
- V170 (2026-08-12): 复核 #6 时发现仅用 AtomicLong 比较仍存在“epoch 校验后、媒体命令调用前”
  的 TOCTOU 窗口；新增执行屏障锁，使 Pinch epoch 失效与实际媒体命令调用不可交错，并用确定性并发
  RED→GREEN 测试证明该窗口已关闭。Android QA 为 157 个 XML、963 tests、0 failure、0 error、0 skipped；
  Debug Candidate APK SHA-256 为 `512AD025C8E0FA0EEE6D397D5E2A07348096D32D04AD162B392C401ADCAC9A3E`，
  unsigned Release APK SHA-256 为 `BD3AAFE9CE2730A33D091AAFB46F8C1A682238201817F78F785D63D698AE14E9`，
  嵌入及独立 Native SHA-256 均为 `630FA872824A9AD5354C60EBE505ECBD4152A3D3CF14F3EA410755CE6CF17403`；
  当前 Candidate/Release provenance 仍明确标记为 `HEAD_PLUS_WORKTREE_SNAPSHOT`、`releaseEligible=false`，
  具体 source snapshot、manifest 和设备绑定见 `app/build/provenance/`。5556 仅以 `install -r` 安装 Candidate，
  Home 与系统音频 Player 自动化场景均为 `LAUNCH_PASS`、fatal/ANR 为 0；rootless URI 负向场景按预期拒绝日志
  记录为 `EXPECTED_REJECT_PASS`、fatal/ANR 为 0。5555 未操作，未清数据、未卸载、
  未修改真实 SMB 配置、未操作用户媒体。实体人工双指、真实 SMB/NAS 故障矩阵仍为 `【外部条件阻断】`。
- V169 (2026-08-12): 独立代码审核补强 #3/#4：移除 purge 的隐式文件类型默认值和批量目标的隐式永久删除默认值，
  强制调用方显式传入 `isDirectory`、冻结的 `deleteMode` 与 `trashRelativePath`；完整 Debug 单测为 157 个 XML、
  962 tests、0 failure、0 error、0 skipped。由当前工作树重建的 Candidate Debug APK SHA-256 为
  `C89BC1720C0D7E3E0759B792BFB0759D8B595D55D05A68014BCDB500DBBACFAF`，unsigned Release APK SHA-256 为
  `665CBDD0FB64DA8CD8738F44929062ADFC950457A1AB8C0113824179A0A7A45E`，嵌入及独立 Native SHA-256 均为
  `630FA872824A9AD5354C60EBE505ECBD4152A3D3CF14F3EA410755CE6CF17403`，三者关系见
  `app/build/provenance/Candidate.json` 与 `Release.json`；工作树仍为 `HEAD_PLUS_WORKTREE_SNAPSHOT`，
  `releaseEligible=false`。Candidate 以 `install -r` 覆盖安装至 5556 后，设备 APK 精确匹配，Home 和系统音频
  Player 自动化启动均为 `LAUNCH_PASS`、fatal/ANR 为 0；rootless `nassmb://smb/Movies/file.mp4` 设备日志明确拒绝。
  5555 未操作，未清数据、未卸载、未修改真实 SMB 配置、未操作用户媒体。实体人工双指、真实 SMB/NAS 故障矩阵仍为
  `【外部条件阻断】`。
- V168 (2026-08-12): 在同一当前工作树补充 Release 构建证据：`:app:assembleDefaultRelease` 退出码为 0，
  unsigned universal APK SHA-256 为 `19FCDA3CCC7D06A283A3DB15B026CEAE2AE9778BFA396950710AAF6049A69237`，
  嵌入及独立 Native SHA-256 均为 `630FA872824A9AD5354C60EBE505ECBD4152A3D3CF14F3EA410755CE6CF17403`，
  记录见 `app/build/provenance/Release.json`。由于工作树仍有未提交整改，Release provenance 绑定为
  `HEAD_PLUS_WORKTREE_SNAPSHOT` 且 `releaseEligible=false`，不能作为发布级包。更正当前 QA 计数为
  157 个 XML、962 tests、0 failure、0 error、0 skipped；5556 Candidate Debug 仍以
  `67F4C883B707FDBD5BD0487699D9C7E7EB163D1A0DBA63AFF2460904685A6671` 精确绑定，Home 和系统音频
  Player 自动化启动均为 `LAUNCH_PASS`，人工双指、实体 Android 和真实 SMB/NAS 矩阵仍为
  `【外部条件阻断】`。
- V167 (2026-08-12): 在当前 HEAD `0fb3dd29b8b2a7c7e90155bce337ca655d757f28` 的未提交工作树上继续
  整改 Issues #1-#8。#5 已有确定性 coordinator 取消窗口 RED→GREEN、Native 失败回滚、配置闸门内最新
  DAO 快照和无 UI `runBlocking` 的证据；Android QA 为 157 个 XML、961 tests、0 failure、0 error、
  0 skipped，Host runner 14/14 通过。Candidate APK SHA-256 为
  `67F4C883B707FDBD5BD0487699D9C7E7EB163D1A0DBA63AFF2460904685A6671`，嵌入及独立 Native SHA-256
  为 `630FA872824A9AD5354C60EBE505ECBD4152A3D3CF14F3EA410755CE6CF17403`；5556 已安装并完成当前
  APK 精确哈希绑定，HomeActivity 与系统音频 MPVActivity 自动化启动均为 `LAUNCH_PASS`，无 fatal/ANR。
  设备为 `redroid13_x86_64`，人工双指、实体 Android、真实 SMB/NAS 故障矩阵仍为
  `【外部条件阻断】`，自动化启动不升级为物理设备 PASS。5555 未操作，未清数据、未卸载、未修改真实
  SMB 配置、未操作用户媒体，未执行 Git 写操作。
- V166 (2026-08-11): 收敛 AI 工程治理口径。本文件继续是唯一动态项目状态事实源；当前 HEAD 必须在每个
  任务中由 Git 动态确认，测试和设备证据必须绑定实际代码 SHA、构建产物和 APK，历史证据不得冒充当前
  SHA 的 PASS，未提交代码不得写为已完成。本条仅记录状态口径，不声明本轮治理 Markdown 已提交或业务
  代码已完成。
- V165 (2026-08-10): 在仅允许的 `192.168.192.159:5556` 上完成播放队列与删除热修实机闭环：覆盖安装通用
  Debug APK 成功，SHA-256 为 `32C0BB6831B3A0AEA8CBDFC6B85D7D513E1CD200DDA90B8C4271007C7C17F86C`；
  `transfer_test` 点击中间视频时新鲜日志命中精确文件、目录队列为 3 项且 VAAPI 为 `vaapi-copy`，未复用
  其他目录播放项。隔离目录 `v15_acceptance_1/codex_delete_fixture_20260810` 中，播放器删除首项后
  直接播放原后继项，删除最后一项后回到同一目录且显示“无项目”；多选删除 2 个 241.6 MB 视频时确认框
  显示 2 项，结果为“已删除 2 个，失败 0 个”，目录保持原位置并为空。构造夹具期间仅取消了一个重复目标
  的等待传输任务，未写入源文件、未清数据、未卸载、未改 SMB 配置。5551 全程未安装、未点击、未读日志；
  当前切片状态为 `CODE_COMPLETE_HOST_PASS / DEVICE_PASS_ADB_CLOSED_LOOP`（5556 ADB 实机证据，不替代人工触控验收），
  其他未相关的 V1.9 外部矩阵仍按各自门禁记录。
- V164 (2026-08-10): 完成播放队列与删除热修的代码门禁：新目录请求先清旧 mpv 队列，点击项在列表展开和
  切换属性稳定后精确起播；播放列表弹窗只显示当前 mpv 队列；批量删除冻结完整路径并保证单项失败不阻断后续；
  播放器删除当前视频后只续播原后继项，末项返回目录且不循环。对抗终审追加修复“已发出切换但索引仍短暂为旧值”
  的竞态回归。最终全量 Gradle 为 181 个 XML、1106 tests、0 failure、0 error、0 skipped，通用 Debug APK
  SHA-256 为 `32C0BB6831B3A0AEA8CBDFC6B85D7D513E1CD200DDA90B8C4271007C7C17F86C`，`git diff --check`
  和 CodeGraph 状态通过。5556 ADB 重连仍为 `offline`，因此本轮安装和隔离 SMB 实机闭环保持 `BLOCKED`；
  未操作 5551/5555，未卸载、清数据或修改 SMB 配置，未执行 Git 写操作。当前状态为
  `CODE_COMPLETE_HOST_PASS / DEVICE_BLOCKED`。
- V163 (2026-08-06): 按代码类门禁重新同步并对抗审核 V1.9 压缩/TXT 增量，修复压缩提交后警告被误报失败、
  压缩取消与进度未接入 Native、分卷估算提前拒绝和非法输入静默降级；修复 TXT 保存旋转取消、冲突/远端删除
  无法继续、提交后残留误报失败、CRLF/CR 改写、非法 UTF-8 BOM 降级、WRITING 半写 temp 身份未授权及
  7-Zip BSTR 密码释放前未清零；归档建连继续透传稳定错误码。新鲜 QA 单测为 149 个 XML、923 tests、
  0 failure、0 error、0 skipped，Host runner 10/10；QaSeam、ReleaseCheck 与最终 Candidate 均重新构建，
  Candidate Native 三方 SHA-256 为 `D47FC68B712F696F94A9547FCD5E64913FC8F21DD90807036A2D787098E97382`，
  universal APK SHA-256 为 `2FCA6ADFC08FD14993CE596ACD0CDE9743B0DDAC5BAF7360690DB6274E236533`，
  Candidate/Release 无 seam。代码阻断项已关闭；既有 QA instrumentation 故障注入仍因无授权 capability
  保持 fail-closed，不能冒充设备 PASS。遵用户要求，本轮未执行 ADB、未重复实机测试、未修改 SMB 配置，
  状态为 `CODE_COMPLETE_HOST_PASS / DEVICE_PARTIAL_BLOCKED`。
- V157 (2026-08-06): 复核发现恢复目录初始化返回码被忽略，已改为缺少上下文或 JNI 初始化失败时稳定返回
  `PROTOCOL` 并拒绝注册 SMB 根；重新通过 CodeGraph、全量 Gradle、Host 10/10、QaSeam、Candidate 和
  ReleaseCheck。最终 Candidate universal APK SHA-256 为 `7F0465C6A9EB73B0C2BCD4E0ED0DBA60C295946162B0BEF873D3C96A70FAB414`，
  Native 三方为 `CE6925DAC446D8D4CEDC45911C2BC3E39312DE3D6149CCAB3B342DC66D201467`；该 Candidate 在
  5556 隔离目录再次完成单卷压缩/解压，两条任务均为“已完成/100%”。
- V158 (2026-08-06): 继续绑定最终 Candidate 在 5556 隔离目录复测密码、源归档自覆盖和有效视频覆盖：
  密码提交未进入任务队列且未产生输出，源归档自覆盖未绕过源/输出不相交保护；有效视频覆盖在
  `captureDirectoryIdentity → smbStat` 阶段等待约 20 秒后安全取消，传输列表仍只有两条历史
  `100%/已完成`。本轮密码未进入日志、快照或 UI 证据；新增取消后配置快照
  `app/build/archive-variants/device-state/20260806-080440165Z-overwrite-cancel/20260806-080443052Z-compression-state.json`，
  `SelfTest` 与 `LOCAL_ARTIFACTS_OK` 通过。覆盖、密码、分卷及网络/恢复/第二客户端/NO_SPACE 仍按新鲜证据保持
  `BLOCKED/NOT_RUN`；5555 未触碰，未 uninstall、`pm clear` 或重建 SMB 配置。
- V159 (2026-08-06): 追加最终 Candidate 的只读 SMB/TXT 探针：隔离目录刷新和多次 `list_dir` 均返回
  `OK`，视频属性触发的 `smb_stat` 只留下开始日志、未出现完成或失败终态；根目录 `172` 搜索 `txt`
  返回“无匹配项目”。新增 Text 状态快照
  `app/build/archive-variants/device-state/20260806-081335486Z-stat-txt-probe/20260806-081336184Z-text-state.json`；
  真实 TXT 编辑、压缩密码/覆盖提交和网络/恢复矩阵仍保持 `BLOCKED/NOT_RUN`。5555 未触碰，未修改 SMB 配置。
- V160 (2026-08-06): 继续 5556 只读探针时，点击既有隔离 SMB 视频后应用进程出现新鲜 ANR：
  `08:22:54` 系统记录 `is.xyz.mpv/.home.HomeActivity` 输入分发超时；ANR 栈显示主线程在
  `MPVActivity.onCreate → BaseMPVView.loadSmbConfig → smb_add_root` 等待 Native 全局锁，多个
  `listDir`/`stat` 后台协程也在同一 `smb_add_root` 入口等待，未取得打开完成或稳定错误终态。系统结束该进程后，
  仅用显式 `am start -n is.xyz.mpv/.home.HomeActivity` 恢复，新 PID `57661` 可回到 Home 和 SMB 根，
  既有 `172`/`172b` 配置入口仍可见；未重装、未清数据、未操作 5555、未修改 SMB 配置。该 ANR 将当前
  Candidate 的 SMB 播放/目录并发设备证据保持为失败边界，不升级任何 V1.9 `DEVICE_PASS`。
- V161 (2026-08-06): 针对 V160 ANR 建立 Native 根配置换代回归：`smb_add_root` 先释放
  `g_roots_mutex`，再按 `generation` 失效旧浏览会话，避免会话锁等待反向阻塞根配置锁；旧会话不能被新配置快照复用。
  旧实现回归先 RED 后最小修复 GREEN；最终 Gradle 为 28 个 XML、163 tests、0 failure、0 error、0 skipped，
  Host runner 10/10，独立五轴审核 Critical/Required=0，Candidate/QaSeam/ReleaseCheck 均重新构建且 Candidate/Release 无 seam。最终 Candidate universal APK
  SHA-256 为 `E09A3E999ACEC1ABB49F2B7607B34762B01CF5737314C5A993256EA103B4F0D6`，Native 三方为
  `7AFF3341534B6BB118C0816A0267C99D2D54CB2E89D2FAA4DC77C1362DE1D7D9`。在显式 `192.168.192.159:5556` 安装后，
  `firstInstallTime=2026-07-30 08:37:54` 保持不变，`172`/`172b`、隔离目录及既有视频入口均可见；点击隔离 SMB 视频后
  新鲜 Native 日志打开 `253294414` 字节文件并初始化 `vaapi-copy`，PID `57995` 持续存在，未出现本次新的应用 ANR。
  延时抓取最终回到 `FileBrowserActivity`，因此仅记录为 SMB 视频入口读取成功，不升级为完整播放器或 `DEVICE_PASS`。
  最终压缩/Text 状态快照为 `20260806-090440086Z-compression-state.json` / `20260806-090441086Z-text-state.json`；
  QA 故障注入和跨工件恢复因无安全夹具、第二客户端或 capability 仍为 `BLOCKED`，5555 未触碰，未 uninstall、`pm clear` 或重建配置。
- V162 (2026-08-06): 补正 Candidate 证据绑定：隔离目录无密码单卷压缩/解压“已完成/100%”属于此前
  Candidate `7F0465C6A9EB73B0C2BCD4E0ED0DBA60C295946162B0BEF873D3C96A70FAB414`，不属于本轮修复后的
  `E09A3E999ACEC1ABB49F2B7607B34762B01CF5737314C5A993256EA103B4F0D6`；本轮 Candidate 只记录视频入口读取、
  VAAPI 和无新 ANR，避免旧包结果越过当前 `DEVICE_PASS` 边界。
- V156 (2026-08-06): 绑定最终 Candidate 重新完成 5556 隔离目录单卷无密码压缩与解压：
  `v19_20260806_0131` 中两条传输均为“已完成/100%”，最终 Candidate universal APK SHA-256 为
  `5076C17A5C1FE943054AA13CAFD7B8FA5875D3B2E941B3D1AD967B0C411A8B84`，Native 三方为
  `1F7198F6401002ED3004E71F5F472D02223B08D5958FE620B97A4C7BC1BD5772`；Candidate 无 seam。
  5556 新鲜 logcat 未发现 Fatal、ANR 或归档稳定错误。此前旧 Candidate 上的密码往返仅作为历史设备证据，
  不绑定本次最终 Candidate。100 MiB 分卷尝试在提交前目录身份阶段停留、未进入任务队列，>4 GiB、TXT 真实
  SMB/IME/冲突和故障注入仍为 `BLOCKED/NOT_RUN`；5555 未触碰，未 uninstall、`pm clear` 或重建 SMB 配置。
- V155 (2026-08-06): 重跑最终门禁并更新交付证据：全量 Gradle 退出码 0（28 个 XML、163 tests、0
  failure、0 error、0 skipped），统一 Host runner 10/10 通过，QaSeam/Candidate/ReleaseCheck
  三变体退出码均为 0。新增恢复 wire 畸形残余路径和失败结果不清理 registry 的 fail-closed 回归；
  QaSeam Native 三方 SHA-256 为 `78891690BE4711F60B288B4C1A77D7D7B2019E0374E7EA3CB0FDDA45FDDEF18B`，
  app/test APK SHA-256 为 `B6D13C0898053CBC70BC8EEBCE478673C9BC2F551EE03C9313C37C51EA8DC78A` /
  `96232E6DE67ADA34596DB1A74FF3FB28C9FD98D1B149D0FD79CC20926A73CEF1`；Candidate Native 三方为
  `30C3F616A4EB06DF0968FD94C5DE5D80046D3A5479BC945A514A5DC6AB31952E`，universal APK 为
  `03008E4ECDAEFEF361C5D12B664327412EE2400B1D77CEB3E314F3FD08F63A9B`；ReleaseCheck Native 三方为
  `3D5ED29E1BB74F5FDE591E4BA1F788F24B0E278DBFDB9CBE101FDCC690F15DD8`，universal/x86_64 split APK 为
  `A7EDD216010CF71DDACD8E657B284666816D7E27AEA1308F0B147E6D97D05F99` /
  `3CABACB90507104B200642B8DDF1B944D776F121DA754E5B81E59C88AEB41CF5`。Candidate/Release 无 seam；
  本轮仍未执行 ADB，5555 未触碰，5556 因缺少安全夹具保持 BLOCKED。
- V154 (2026-08-05): 完成 V1.9-SMB-SAFETY-1、V1.9-SMB-COMPRESS-1 和
  V1.9-SMB-TEXT-EDIT-1 的 RED→GREEN→REFACTOR 实施。新鲜 Host runner 10/10 通过；Gradle
  全量结果为 28 个 XML、163 tests、0 failure、0 error、0 skipped；pwsh 生成的 QaSeam、Candidate、
  ReleaseCheck 均通过，WSL/jniLibs/APK Native 三方哈希一致，Candidate/Release 无 seam。独立复核未发现
  新的 Critical/Required。当前状态为 `CODE_COMPLETE_HOST_PASS / DEVICE_BLOCKED`：本轮未执行 ADB，
  5555 未触碰，SMB 配置未清理或重建；缺少安全隔离夹具、第二 SMB 客户端和真实 NO_SPACE/断网注入，
  5556 五次配置快照及真实压缩/TXT 矩阵保持 BLOCKED，未以 Host/Fake 冒充设备通过。
- V153 (2026-08-05): 完成 V1.9 SMB 原地 7z 压缩、分卷、密码及 TXT 查看/编辑的最终设计与测试计划审核。规格收敛至 V19，压缩计划 V15、TXT 计划 V11；终审 Critical 0、Required 0。已冻结 qa Gradle/双 APK、universal 与 Release 全输出、QA Native 快照、5555 负向门禁、本地/设备 APK 哈希、配置五快照、具体 instrumentation/第二客户端动作、真实 kill 两阶段、runner 汇总和双 watchdog 收尾。状态为 `DESIGN_AND_TEST_PLAN_COMPLETE / CODE_NOT_STARTED`，允许按共享安全前置→压缩→TXT 顺序进入 RED；本轮仅修改规格、计划、审核和进度文档，未修改生产/测试源码，未安装 APK、未操作设备或 SMB 配置，未执行 Git 写操作。
- V152 (2026-08-05): V1.9 中间终审稿收敛至 V14 规格、压缩 V11、TXT V9，补齐 qa 双 APK 和基础产物隔离；后续可执行性复核继续发现具体场景、universal/已安装哈希、五快照与 kill/watchdog 缺口，最终结论由 V153 取代。代码仍为 `CODE_NOT_STARTED`。
- V151 (2026-08-05): V1.9 中间终审稿收敛至 V12 规格、压缩 V9、TXT V7，关闭 capability、release seam 零命中和 secure-window 主链；后续复核继续发现 QA androidTest 构建/定向执行及 Native 产物隔离缺口，最终结论由 V152 取代。当前代码仍为 `CODE_NOT_STARTED`。
- V150 (2026-08-05): 深层复核中间稿补齐不可变目录身份、逐级拒删 handle chain、目录 rebind/断线重取、有界恢复解析、secure window、真实大于 4 GiB 闭环、TXT 共享安全和实 SMB NO_SPACE，随后继续执行测试 seam 与既有解压密码回归审核；当前代码仍为 `CODE_NOT_STARTED`。
- V149 (2026-08-05): 深层复核中间稿补齐旧输出身份、registry 独立锁、真实进程并发、严格构建退出/三方哈希和 5556 半写 temp，随后继续执行目录 rebind、解析资源和 secure window 审核；当前代码仍为 `CODE_NOT_STARTED`。
- V148 (2026-08-05): 形成 V1.9 第一轮规格与两份独立测试计划并进入深层事务复核。新鲜定向基线为 11 个 XML / 28 tests / 0 failure / 0 error / 0 skipped，`archive_smb_io_test` 与 `archive_transaction_test` 在 `-Wall -Wextra -Werror -pthread` 下通过；当前代码仍为 `CODE_NOT_STARTED`。
- V147 (2026-08-05): 完成 V1.8 文件浏览导航/播放列表/类型图标切片的真实 5556 ADB 烟测闭环。最终全量 Gradle 为 136 个 XML / 864 tests / 0 failure / 0 error / 0 skipped，Debug APK SHA-256 为 `BF007CE19B722B4DCC6F1D9AC7554521D0C5D7CA357E7BB52234BCA788D40A3A`。在既有 `172/transfer_test` 的 3 个视频上确认点击中间项首播正确，下一项/上一项按目录顺序切换正确，真实 4K SMB 命中 VAAPI；播放器确认退出后回到 `FileBrowserActivity` 的 `transfer_test`，无落到主界面。根目录滚动后进入 `v15_acceptance_1/M97_current_apk` 并连续返回，UI XML 显示根目录仍保持原滚动区间。本轮检查到的既有 SMB 路径未找到 txt/压缩包真实样本，人工图标视觉、网格/完整排序、后台复用、SHUTDOWN、历史/删除和物理触控仍为 `NOT_RUN_MANUAL`/未执行；ADB 证据不升级为 `DEVICE_PASS`。5555 未操作、未清数据、未提交、未 push。
- V145 (2026-08-05): 完成 V1.8 5556 实机闭环尝试：仅对 `192.168.192.159:5556` 使用 `adb install -r`，安装前后 `firstInstallTime=2026-07-30 08:37:54` 不变，既有 `172/172b` 根和 SMB 配置保留；重启后应用 PID `22273`，fatal/ANR 过滤为 0。既有 NAS 目录没有 ZIP、7z、RAR 单卷或分卷夹具；本轮通过应用完成伪归档错误路径、临时目录/文件和 `.nasplayer.tmp` 清理，并观察到预检占用期间删除返回 `STATUS_SHARING_VIOLATION`，重启后可清理，未据此认定代码缺陷。为补充合法 ZIP，临时将本地 APK 推送到 5556，但本地播放器选择器不提供上传到 SMB 的入口，随后已删除临时夹具。真实解压、密码、分卷、取消、断网、超时、覆盖和残留矩阵仍阻塞于缺少 SMB 夹具，状态保持 `CODE_COMPLETE_HOST_PASS / NOT_RUN_EXTERNAL`；5555 未触碰、SMB 配置未清理或重建、未提交、未 push。
- V146 (2026-08-05): 完成文件浏览导航、目录视频播放列表、播放器返回和文件类型图标切片的 Host 收口。新增统一类型分类器、TXT/文档/压缩包/图片/视频/通用图标、逐目录滚动锚点、按当前排序的完整视频列表、点击项起播校正和浏览器任务栈返回策略。全量 Gradle 为 135 个 XML / 861 tests / 0 failure / 0 error / 0 skipped，Debug APK 组装通过，APK SHA-256 为 `D14A8B412BDEA4DFE097A22CB7DFE0197D6CB1B9A65A39310019E3E564671CBD`；CodeGraph sync/status 为 up to date。仅对 5556 执行 `install -r` 并启动到 `FileBrowserActivity`，UI XML 可见 SMB 根列表；真实 SMB 夹具、人工视觉/触控、播放前后切换、逐层滚动和任务栈矩阵尚未执行，状态为 `CODE_COMPLETE_HOST_PASS / NOT_RUN_DEVICE`。5555 未操作，未提交、未 push。
- V144 (2026-08-05): 完成 V1.8 开发收口复核：Gradle 单测/Debug 构建复跑成功，变更文档 Markdownlint 为 0 issues，`git diff --check` 退出码 0，CodeGraph sync 成功；清理本轮生成的空 host 日志。APK 与最新 Native 产物 SHA-256 仍一致，真实 5556/NAS 矩阵继续保持 `NOT_RUN_EXTERNAL`，未操作 5555、未清理或重建 SMB 配置、未提交、未 push。
- V143 (2026-08-05): 执行 V1.8 Native 后端接通收口：固定 7-Zip 26.02 完整解包闭包已静态链接，SMB 随机读/分卷回调、密码、manifest、CRC、实际写入限额、取消/进度、`.tmp/.bak` 原子事务和稳定错误码已接入 JNI。修复重复卷流复用、事务令牌碰撞、缺卷/CRC 错误码、绝对目标路径和供应链契约测试误报。Host 三项 C++ 测试、Native 语法、NDK r29 x86_64、Gradle 124 XML/824 tests 和 Debug APK 均通过；APK 内嵌 `libplayer.so` 与最新 Native 产物 SHA-256 均为 `081523E2258A091F1E438D72F5416549BE38192BA54A86F2EF4280A45BA80835`，APK SHA-256 为 `2E7DBDEAE71033F19D976FA5985F97786C72888366241917864BC48396E485BE`。真实 5556/NAS 矩阵仍为 `NOT_RUN_EXTERNAL`，未操作 5555、未清理或重建 SMB 配置、未提交、未 push。
- V142 (2026-08-05): 执行 V1.8-SMB-EXTRACT-1：完成分卷识别、manifest/路径/大小安全合约、密码短生命周期、队列/UI 接线、SMB 随机读与 `.tmp/.bak` 原子事务、固定 7-Zip 26.02 供应链材料及 Native smoke。全量 Gradle 为 124 个 XML / 824 tests / 0 failure / 0 error / 0 skipped，三项 Native 合约和隔离 NDK r29 x86_64 构建通过，Debug APK 组装通过。对抗审查确认 Native 仍固定返回 `ARCHIVE_EXTRACT_BACKEND_UNAVAILABLE (104)`，完整 7-Zip factory/codec/handler 闭包、真实 SMB 解压和 5556/NAS 矩阵未完成；状态为 `CODE_PARTIAL_HOST_PASS / BACKEND_BLOCKED`，未安装、未操作 5555、未清理或重建 SMB 配置、未提交、未 push。
- V141 (2026-08-05): 删除确认总大小切片按 allowlist 创建中文本地 commit，未 push；代码门禁与自动、Native、5556 安装证据沿用 V140。真实媒体删除、人工长按和删除确认框人工视觉验证仍为 `NOT_RUN_EXTERNAL`/`NOT_RUN_MANUAL`，正式推荐下一阶段仍为 `RELEASE-PACKAGE-COMPLIANCE-1`。
- V140 (2026-08-04): 当前工作区新增删除确认总大小切片（尚未提交）：SMB 文件/文件夹递归统计、批量汇总、异步取消与旧代次保护、非法名称和异常未知回退均已通过 RED→GREEN。最终强制 Gradle 为 113 个 XML / 796 tests / 0 failure / 0 error / 0 skipped；三项 C++ 测试以 `-Wall -Wextra -Werror` 通过；WSL2 NDK r29 `x86_64` 重建成功，Native 与 APK 内嵌 `libplayer.so` SHA-256 均为 `42868CCD7D4AAC18F20910B7FA5652049E5BAE3F8E8C6FC5C4C92D83F274D51A`，APK SHA-256 为 `6897EDE8A514E9E666FB70209967F0CAF64D9D1EE7532C60D0F00320DAEC10ED`。`git diff --check`、177 份文档 Markdownlint 和 CodeGraph sync 通过。5556 仅使用 `install -r`，安装前后 `firstInstallTime=2026-07-30 08:37:54` 不变，UI 仍保留 `172/172b`，最终 PID fatal/ANR 过滤为 0；5555 未操作。删除真实媒体、人工长按和删除确认框人工视觉验证未执行，保持 `NOT_RUN_EXTERNAL`/`NOT_RUN_MANUAL`，不能以自动或 ADB 证据替代。代码与文档当前仍未提交、未 push；正式推荐下一阶段仍为 `RELEASE-PACKAGE-COMPLIANCE-1`。
- V139 (2026-08-04): 收口全量 Markdown 文档规范化并完成语义对抗复核：恢复批处理误改的历史任务编号、原始日志 `<clinit>`、连续步骤编号和精确验收选项，修复错误围栏与表格列数，移除自动修复虚构的结果字段；175 份文档 Markdownlint、UTF-8 无 BOM、围栏和差异检查通过。本轮仅提交文档与项目级 Markdownlint 配置，不执行实机、ADB、SMB 配置操作或 push。RELEASE-DEVICE-QA-1 保持 `PASS-WARN` 且代码门禁已通过；下一阶段推荐 `RELEASE-PACKAGE-COMPLIANCE-1`，先关闭第三方许可证/NOTICE、发布版本、签名边界和可重复构建记录，再扩展播放列表编辑。
- V138 (2026-08-04): 按用户限定仅完成代码类终审，不执行实机、ADB 或 SMB 配置操作。对 `d2500c7..43633db` 增量及当前源码复核后，以 RED→GREEN 修复媒体命令执行时代次、控制器同 URI 代次刷新、SMB 复制建连错误码、播放取消 socket 所有权和 JNI 内嵌 NUL 五项阻断。最终强制 Gradle 为 111 个 XML / 782 tests / 0 failure / 0 error / 0 skipped，Debug APK SHA-256 为 `C09F313456FE1429556825ADE83772043F59BA96EA475BCDA4384A5995585233`；3 个纯 C++ 测试和隔离 WSL2 NDK r29 `x86_64` 构建通过。代码门禁通过，允许进入下一阶段；设备结论沿用历史状态，不把本轮写作新实机 PASS，未 push。
- V137 (2026-08-04): 用户在 5556 人工复验反馈属性 stat、浏览器异步书签、播放页异步收藏和真实长按均正常；PiP/多窗口当前没有可用入口或不纳入本阶段需求，用户明确不作为发布阻断，也不将其写作 PASS。无用户指定可丢弃文件，删除继续为 `NOT_RUN_EXTERNAL`；RELEASE-DEVICE-QA-1 保持 `PASS-WARN`，允许进入下一阶段。未操作 5555，未清数据、未重建 SMB 配置、未 push。
- V136 (2026-08-04): 终审发现强制 WSL2 NDK r29 重建产物与旧 APK 内嵌 `libplayer.so` SHA 不一致，未将其误判为通过；随后仅替换 `.gitignore` 忽略目录中的 Native 构建产物并重跑强制 Gradle。最终 WSL Native 与 APK 内嵌 SHA-256 均为 `FDFBB567A88871D0C22967D6EE8A5AFCA1183777C221A7ADE12A7BCE26690013`，通用 APK SHA-256 为 `09D41367062501C3033342E4BACD2DD014F98C6793DA4D4510F6640FD91EDB3D`，Gradle 为 110 个 XML / 779 tests / 0 failure / 0 error / 0 skipped、退出码 0。该 APK 仅以 `adb install -r` 安装到 5556，安装前后 `firstInstallTime=2026-07-30 08:37:54` 不变；新进程 PID `7661` 实际打开 4K SMB 并命中 VAAPI/`vaapi-copy`，HOME→同进程恢复及再次打开时 `seek ... 35.700000` 的历史续播通过，当前 PID fatal/ANR 过滤为 0。属性 stat、异步收藏、真实长按、人工 PiP/多窗口和外部删除仍未执行，阶段维持 `PASS-WARN`，不允许进入下一阶段；未操作 5555，未清数据、未重建 SMB 配置、未 push。
- V135 (2026-08-04): 5556 恢复上线后完成本轮安装与核心设备复验。安装前后 `versionCode=8046`、`versionName=2026-04-25-release`，`firstInstallTime=2026-07-30 08:37:54` 未变；仅使用通用 APK 和 `adb install -r`，安装退出码为 0。安装前后应用 UI 均显示既有 `172/172b` 根。真实 `172` SMB 的 list、进入 `M4_src`、返回、快速切换、4K 文件打开和 VAAPI 均取得新鲜 ADB 证据；日志命中 `opened SMB file size=253294414`、`Initialized VAAPI: version 1.22` 和 `Using hardware decoding (vaapi-copy)`。HOME→同一 `MPVActivity` 恢复保持应用 PID `5329`；退出后再次打开同一文件命中 `seek ... 76.866667` 的历史续播，当前应用 PID 过滤 fatal/ANR 均为 0。ADB 强制任务窗口曾进入 Android `pinned`，但未产生播放器 `onPiPModeChanged(true)`，不能升级为人工 PiP/多窗口通过；属性 stat、异步收藏、真实长按/人工 PiP/多窗口仍为 `NOT_RUN_MANUAL`，无安全可丢弃媒体时删除为 `NOT_RUN_EXTERNAL`。代码、自动测试、Native 和 APK SHA 门禁无新阻断，阶段从设备离线 `BLOCKED` 收敛为 `PASS-WARN`，仍不允许以 ADB 伪手势进入下一阶段；未操作 5555，未清数据、未重建 SMB 配置、未 push。
- V134 (2026-08-03): 完成当前阻断项独立复核并修复删除 active path 唤醒、跨入口 MPV 媒体代次、异步收藏/目录动作代次、降级 DAO 并发、非阻塞时间线销毁、SMB 动态错误映射及旧 NT 状态残留。失败回归先 RED 后 GREEN；最终 Gradle 为 110 个 XML / 779 tests / 0 failure / 0 error / 0 skipped，3 个纯 C++ 测试以 `-Wall -Wextra -Werror` 通过，WSL2 NDK r29 `x86_64` 重建通过。Native 与 APK 内嵌 `libplayer.so` SHA-256 均为 `8488D6B81F2647BB6FF21B3F258946708A383751241197C27D43BA6FC714EDA3`，通用 APK SHA-256 为 `2C18C326F0531FC5D1806C3486EDC08ED6BE19EC19DA2E53F5CFEA13C350617F`。5556 读取阶段先为 `device`，随后包服务 `Broken pipe` 并转为 `offline`；重连和本机 ADB 服务重启均未恢复，本轮未执行安装。代码门禁关闭，设备/人工/外部 Required 证据为 `BLOCKED` 或 `NOT_RUN`，不允许进入下一阶段；未操作 5555，未清数据、未重建 SMB 配置、未 push。
- V133 (2026-08-03): 完成 RELEASE-DEVICE-QA-1 当前版本独立终审和最终包 5556 增量验收。针对 Activity
  销毁/媒体切换迟到命令、PiP/多窗口恢复、时间线旧媒体任务、删除 active path 顺序、SMB raw
  timeout/锁状态、播放取消 socket、补充平面 Unicode 和动态 JSON 误判先写 RED 回归，再完成最小
  GREEN 修复。最终 Gradle 为 108 个 XML / 767 tests / 0 failure / 0 error / 0 skipped；3 个纯 C++
  测试以 `-Wall -Wextra -Werror` 通过；WSL2 NDK r29 `x86_64` 重建通过。Native 与 APK 内嵌
  `libplayer.so` SHA-256 均为 `6AFF2EAEFA98DEEAA2825238A877BF199C1E22CFD6A142DF42E5054976DC985B`，
  通用 APK SHA-256 为 `7C169B821E723369AE88AAE4B38FA65C39345A4343DA6C0D99547A28EF6061B6`。
  5556 仅使用 `install -r`，`firstInstallTime=2026-07-30 08:37:54` 前后不变，安全字段仍为
  `172/172b`；当前包真实 SMB 列表、进入/返回/快速切换、4K SMB、VAAPI 和前后台同进程恢复通过，
  PID 对应 fatal/ANR 过滤为 0。属性 stat、PiP/多窗口、异步收藏、人工长按和安全删除没有执行，
  因此阶段结论为 `PASS-WARN`，不允许进入下一阶段；未操作 5555，未清数据、未重建配置，未 push。
- V132 (2026-08-03): 技术债 B 收口。独立审查提出的 5 项 High 与 4 项 Medium 已全部修复：播放器销毁后排队命令、删除期间恢复 UI、迟到历史续写、PiP/多窗口长按清理、异步收藏越过生命周期、SMB 英文错误文本分类、根路径写操作、libsmb2 复合请求所有权、固定 512 字节 JSON 与补充平面 Unicode 均有回归。定向 7 个测试结果文件 / 113 tests，新增收藏回归按 RED 失败后 14/14 GREEN；最终全量 107 个测试结果文件 / 755 tests、2 个纯 C++ 测试、WSL2 NDK r29 与通用 APK 构建通过。APK 仅以 `install -r` 覆盖安装到 5556；安装前后 UI 均显示既有 `172/172b` 双根，`172` 列表、只读属性查询、4K SMB 播放、VAAPI 和前后台同进程恢复通过。未清数据、未重建 SMB 配置、未操作 5555，也未重复既有取消/断网/超时/覆盖及 tmp/bak 残留矩阵。代码门禁关闭；网络故障注入与长按物理触控保留 `PASS-WARN` 边界。
- V127-V131 (2026-08-02—2026-08-03): 文件夹视频缩略图、条目元信息和真实 5556 双指门禁完成。SMB 文件夹列表接入可见项串行抽帧、
  `root/path/size/mtime` 缓存键、4 MiB 字节上限 LRU、列表代际失效和行回收取消；目录项
  与非视频仍使用原占位图，不接入首页快速访问、主播放器或时间线 Scrub。初版
  `MediaMetadataRetriever` 在 5556 的真实 SMB 视频上连续返回空帧，已改为复用现有
  headless 源；随后修复浏览器先创建 headless 时缺失 `init_methods_cache` 导致的 ART
  native crash。最终 APK 仅以 `install -r` 安装到 5556，设备包与本地 APK SHA-256 均为
  `82db83aa1bc458c91908b383cb7a412df103ea4bc983770139a36c6e57e731ce`；全量 99 个测试
  结果文件 / 693 tests / 0 failure / 0 error / 0 skipped，JNI 与 APK 构建通过。5556
  `transfer_test` 中 3 个 SMB 视频均实际返回 `160x90`，截图显示真实帧，进入播放页前
   有 `thumbDestroy: ok`，主播放器随后正常使用 `vaapi-copy`；返回文件夹后 headless
   可重新创建并填充。随后以 RED→GREEN 修复目录计数、旧缩略图任务污染缓存、headless 初始化
   状态跨线程不可见和旧目录加载晚到覆盖新页面；全量 105 个测试结果文件 / 715 tests、WSL2 NDK r29
   和通用 APK 构建通过。用户在最终 5556 APK 的真实 SMB 4K 媒体上完成 3 组真实物理双指连续缩放，
   `pinch_begin wasPlaying=true` → `pinch_end restorePlaying=true`，手势窗口内无 seek、截图、
   解码、HEADLESS 或 SMB I/O；80–100 GB 长窗口及颜色/方向、资源专项证据延期。未操作 5555，
   未执行 Git 写操作。
- V115-V126 (2026-07-31—2026-08-01): V1.7-A 历史/续播/删除、浏览器刷新/搜索与 R0-THUMB-FILL 暂停填槽、精确帧、JNI RGBA、真实 4K/VAAPI 和时间线性能经过多轮 RED→GREEN 与 5556 实机复验；修复删除目标漂移、迟到事件、检查点回写、跨媒体恢复、数据锁和搜索布局。删除失败/停止超时低频异常、多设备/云端同步和 80–100 GB 长窗口保持既定边界。

## 当前检查点（2026-10-22）

- 原 phaseTwo 于 2026-10-20 实际执行一次，15 条只读读取后在 `pre_business` 以 `BUSINESS_ACTIVITY_ACTIVE` 停止；结果 SHA-256 为 `CBF23E155E770099B4D4CF60B7A08833C5EC875076FD113C45CBB35D5440C5B6`，状态保持 `UNKNOWN`，未启动 App、未安装测试包、未 attach instrumentation、未读 marker。原 attempt 与 admission 锁保持原样，一次预算永久消耗；不以本日 Host 结果追认或重开。
- 10-21 独立 Host-only activity gate 由 `C5-R1-BUSINESS-ACTIVITY-HOST-GATE-20261021-32db9a04-V1` 冻结。A03 实际 RED 为 1 项错误、exit 1，错误码符合预期；最终 43 项离线 Python 测试 exit 0、1.548 秒，原 31 项断言保留。最终 controller/test SHA-256 分别为 `616AC6E60DBE8C1845F4D5CF0804E5BEA5C829C765105BAEA2F7326B11194F5B` 和 `2B854391F81130807227770DA4C621E75BC113F28E73ED99251A5626084FDDDA`；作者外复审为 `PASS_LOCAL_HOST_CODE_REVIEW_ONLY`、0 Critical/0 Required。此范围只完成 Host 行为门，不等于设备恢复或交付通过。
- 此前 Kotlin marker 43 项、admission 85 项、旧 Python 31 项离线测试和 test APK 本地构建为各自有限本地门通过；[旧 manifest draft](provenance/delivery-20261020/r1-phase-two-local-verification/manifest-draft.json) 仍是草稿，不能作为设备或交付通过。最新 11 项源绑定中 9 项未变；App Debug APK `ABC6AA7C0A0921459D5DF5AF8F721BE764C385A616C2732F192644528463080D` 与 test APK `96DEEA41258BCDB722551C47D76D71300C2B8E65CF4379117F4520964B2E2EA8` 均沿用旧产物和原本地证据，没有重建 APK、Native 或运行 Gradle。CodeGraph 同步结果 exit 0。剩余资源约 1.89 GiB，本轮未启动 Gradle。
- 10-21 通过 `100.89.227.112:5556` 的 scrcpy 无控制模式录屏 20 秒，实际查看到 Android Launcher 画面；`100.66.1.2:5556` 连接失败。该 scrcpy 观察临时上传 server 90,980 字节，未发触控/按键、未启动 App，也未做恢复操作；图像只证明该帧显示，不能证明 Android 健康、NAS idle 或恢复结果。截图和 MKV 原件及哈希见[本日归档](provenance/delivery-20261021/activity-gate/manifest.json)，未复制二进制。
- normal-reentry Launcher 前，同一路由 `pidof is.xyz.mpv` 返回空、exit 1，旧 PID `55760` 不可重用。随后包身份只读记录确认 `user0`、boot ID `4c69afd1-16e1-4c18-8509-8c1903427cde`、Android ID SHA-256 `5AFBEA618C64452B9B07FB723F57874342FD4EF615ACC30783B26D4716A9B192` 和 ABC6 Debug APK 一致；但命令窗口约 43.5 秒，超过 40 秒上限，结论仅为 `READONLY_FACTS_CAPTURED`，不是新鲜准入。旧健康采集 wrapper 对 `$args` 的用法使实际 argv 未证，ADB help 输出不能作为设备失败；Python 3.11 uv trampoline 未启动子进程，设备读取为 0，本地离线测试改用已装 Python 3.13.7。
- normal-reentry plan V2（SHA-256 `9C21AF8B915EAF89DFBEFB2C3CA4D2FC77ECE5EEC678066B156CB93CF256C036`）经作者外计划评审 `PASS_PLAN_FOR_IMPLEMENTATION_FREEZE_ONLY`、0 Critical/0 Required，R01 关闭；Freeze `C5-R1-NORMAL-REENTRY-20261021-32db9a04-V1` SHA-256 `04200700D5DA60C5D2BEC3B7D9FA1DD1092D82826625FB58497657343D92291B` 限定两个新 Python 文件和离线测试。最终 controller/test SHA-256 为 `4CC7F4761192473BF37903FD9F22DC2782CBF98195E92706DE2209A323C8BD53` 与 `F2E064AAF3385C7BB60A9445EFC5EEA0D9AD3A18631343DDC86AAE3946196149`；47 项离线行为测试 exit 0、25.433 秒，结果 SHA-256 `1DEB7168DFD3120FB83812B2099D3EB6180E89553810EA57F8FF8401B5D082B2`。作者外代码复审为 `PASS_LOCAL_NORMAL_REENTRY_HOST_CODE_AND_BINDINGS_ONLY`、0 Critical/0 Required，JSON SHA-256 `29C1720B463941588A1A303C839BABC321B262A3483CDDE018D8FC75A6BB9FE4`；这些是 Host 门结果，不是恢复通过。
- root 对单次执行的 GO SHA-256 为 `CFA00BA419413F4FC41DA230F76B8E5AFFDFE0B382694E021A3B809A99472047`，admission SHA-256 为 `123E385AB0A5EAD029A42411380DCC545DA89413E9C7DEF296FA0F245B038A79`。外层唯一调用于 `2026-10-21T02:33:47.4426103Z` 至 `02:34:10.5813881Z` 完成，23.134 秒、exit 1；result SHA-256 `9A0EA65707D0C9B80674EA74927C14B7F2285EA3D3B7F83D4806199FD83F0205`，状态 `UNKNOWN`，首错为 `RECOVERY_LOG_SCOPE`（`post0_logs`），`launchAttempted=true`。观察到 PID `5361`、startTicks `13219078`，仅是本次 as-of 身份；恢复终态仍 `UNKNOWN`、NAS idle 为 `NOT_EVALUATED`，无 `postRegistry`。未 attach instrumentation、未准入 Native。随后同 PID 日志补充实际执行三条只读命令，外层 1.682 秒、exit 0；结果 SHA-256 `B1DCDC50794D3683FF49EA7B9AE33432E5203D32CB96444530C0B9E573DEC502`，只记 `AS_OF_LOG_FACTS/LOGGED_SINGLE_BATCH_CLOSED`。26 个事件中，原四条记录各见 preparation/native_return code 0、response code 20 并 retained；cleared indexes 为空，retained indexes 为 1–4。原启动结果和 upper relation 仍为 `UNKNOWN`，未做 Registry/NAS 后验验证，不能救回旧 UNKNOWN。详见[log-scope 归档](provenance/delivery-20261021/log-scope/manifest.json)。
- 新 marker exact 身份重绑计划 SHA-256 `1052A7B18CA6D94DFAAA13959243E919FBF15274E7EBFBB1A6A72550F44CBCAB` 经作者外 0R 计划审核（`A2EF55ADDE33633CC9B549BBA94C3861F904561552C0CED974E2541615BC770B`）并以 `3E36522A4A9A5CA3A5FDF3E5926CDC0BD4E5514FA7DFAD3E8293749E881A4763` 冻结五个测试/runner 文件，仅重绑 PID `5361`/startTicks `13219078` 与 scope。Kotlin RED 时 43 项 parser 通过，精确 admission 身份断言按预期失败；GREEN 中 parser 43 与 admission 94 是两组独立测试、分别通过，并非“总计 94”；Python 45 项 exit 0。作者外 TaskGraph 复核 0C/0R（`3ACE7DE3F6685D68CC7350B0DCF458BB0AED3BF8DEEDA869461DFA65F31C3D6D`）；AndroidTest APK 标准离线构建 58 秒，58 tasks 中 4 executed、54 UP-TO-DATE，新 test APK SHA-256 `A6C3F93546DC84E8DB42E4E066440093CDD2409BFF7E9DC961DF8C7003C8FB28`、717159 字节。26 项非 AndroidTest 任务为 UP-TO-DATE；`packageDefaultQa` 不在 task graph，不称其 UP-TO-DATE。生产 ABC6 和 Native 未变；作者外代码复审 0C/0R（`7A30B4948B725DEE69D1B7E9798143A3B32C5CFE22D22C9411E2C902BFBC04E9`），仅覆盖本地代码、Host 与 test APK。
- root GO `D39BAA305DE15C139AF72E7C898077FEC55C1ACBD154AA2C9FA6C40C1C4B0BA9` 与 admission `B13D3FE8E224AEE06F329880ADA538DEDCF3C783032E5DFFE493557CC208C2BB` 后唯一一次 marker-rebind 执行 12.528 秒、exit 2；result SHA-256 `F1B96A3DD53AA6341D5D50ADFD20B3E6F0633530E2467689EC76FF4A2BF37D36` 为 `UNKNOWN/BUSINESS_ACTIVITY_ACTIVE`、停止于 `pre_business`，15 条前验读取均 exit 0，`launchPerformed=false`。前验 HMAC 核实到原四条、583 字节 Registry（SHA-256 `4cc74259c6c4ba93ea3af5f5d91d51214248b62cd7b65dfe54cd3b1139e728f4`）；调用栈定位到 `_inactive_activity_records` 第305行的未被同一 ActivityRecord 包围的非Home引用检查；原raw及具体component未知。未做 post Registry 验证，未安装 test APK、未 attach JNI/instrumentation、未诊断 marker、未清配置或 Registry。下一步仅准备 Activity 白名单只读定位，尚未实施或审核；不改 guard、不重跑旧预算。两组本日归档见[marker-rebind 清单](provenance/delivery-20261021/marker-rebind/manifest.json)。R1/S2/RC/Final 仍未完成，`GATED_CANDIDATE_SHA=NOT_CREATED`、整体交付 `BLOCKED`，未执行 Git。
- 新增两次只读 Activity 证据入口均未读取 activity。`r1-activity-evidence-01` 源码 SHA-256 `5097D45BE18E20CBA3D04E3BE25E5F1DE31FD1653841CE014280210F7DD35415`、测试 SHA-256 `A7D5192AE4FA1FE4069E48E75F51855CE4C6C07A3E2FD28EB2FA28E7A56B2722`；4 项纯 Host 测试 exit 0、0.083 秒，作者外方法/代码复审 `E9AC6945C9C0FDE05102492497E7A0F0BFEB0A09C4405BA1D0E149019633C400` 为 0 Critical/0 Required。唯一入口 2.514 秒、exit 1，结果 SHA-256 `DE5E30D40D163EA5C1B5A79DD66907A1C9F463CCC5E57024DFEB90F83D9EFA4F` 为 `UNKNOWN/IDENTITY_SCHEMA_OR_USER_PID`、停止于 `identity_before`；离线比对确认 stdout 仅有 `USER\n0\n\nPID\n` 的 12 字节前缀，没有 App PID 值，原因未知，不证明 App 崩溃或设备健康。
- `r1-system-activity-evidence-01` 使用不依赖 App PID 的身份路径；源码 SHA-256 `B854B9C65BA46C65735D9AE69609A3309A8267E60C65C33601525B20FA862F3D`、测试 SHA-256 `0571C066459E6B9EDB4D5D6D4CD356729B1C85A3BBF410EE8928BF73610F4DDC`；4 项纯 Host 测试 exit 0、0.028 秒，作者外方法/代码复审 `B3B2C452FDFCE52E3EF032F31FD6785E193B6F57E4047C515FAF74315808986D` 为 0 Critical/0 Required。唯一入口 8.199 秒、exit 1，结果 SHA-256 `FB4ED34B535FCEC03B2417C2A361AA88A537288EB026EBBDEB4126A197913219` 为 `UNKNOWN/COMMAND_TIMEOUT`、停止于 `identity_before`；未读取 activity，没有 `firstReject` 数据。
- `device-transport-local-status-01.json` 仅为本机 `adb devices -l` inventory、exit 0、未执行 device shell：`100.89.227.112:5556` 显示 `device`、`100.66.1.2:5556` 显示 `offline`。在线状态不代表 shell 可用；现有证据不能归因于 Windows 内存或 NAS。三项旧 UNKNOWN/预算不重开，未安装 App/test APK、未 attach JNI、未启动 App、未修改 SMB/NAS。新证据分别见[activity-evidence](provenance/delivery-20261021/activity-evidence/manifest.json)与[system-activity-evidence](provenance/delivery-20261021/system-activity-evidence/manifest.json)。设备门仍为身份前置失败/超时的外部阻断；`GATED_CANDIDATE_SHA=NOT_CREATED`，R1/S2/RC/Final 与整体交付仍 BLOCKED。
- 基线仍为分支 `codex/tl-perf-01-stage1-20260903`、HEAD `32db9a0440f7a5ba237477dafdacb7399239a961`；`origin` fetch exit 0，受保护文件 527/527 未变，PRD SHA-256 为 `90BB0694E92503102C94C405DDF007D22F438589C655B79F3FAD5F8C5AF571B2`。原 10-20 草稿未覆盖；本日原字节证据和两份最终 source-review-only 副本见[activity gate manifest](provenance/delivery-20261021/activity-gate/manifest.json)。
- 本地完成顺序补充 Freeze `C5-DELIVERY-LOCAL-COMPLETION-20261021-32db9a04-V2` 已由作者外计划审核 `PASS_PLAN_ONLY_0C_0R`、Local C4 `IMPLEMENTABLE` 后签发。它只准入 S3→S4→S5→S6 串行本地 TDD、相关完整回归、独立代码审核和整改；旧 R1/S2 恢复、typed JNI、设备及最终交付门不变。【该补充 Freeze 签发时的状态快照】S3 正准备当前源 Manager/解压准入回归及首个真实 Fragment 行为 RED，当时尚无本片 RED、测试 PASS 或实现完成结论；最新 S3 执行结果见下文及 V319。S2 19 个 `@Ignore` 测试仍未实现、未运行；三项 UI 需求须在五项本地整改和测试软件缺口后另立 scope/Freeze，未实现。当前模型分工为代码 Sol 6.1 high、测试 Sol 6.1 medium、计划审核 Sol 6.1 xhigh、文档 Luna 6 max。三份 JSON 及哈希见[本地完成顺序归档](provenance/delivery-20261021/local-completion-sequence/manifest.json)。
- S3/F-02 已完成有限本地代码与 JVM 门。`amendment-target-01` 八类定向测试为 82/0/0/0；同源最终 `amendment-full-01` 执行未过滤 `:app:testDefaultQaUnitTest`，173 suites/1173 tests、0 failures/0 errors/0 skipped、exit 0，任务日志为 `BUILD SUCCESSFUL in 3m16s`。独立 identity validation 确认 173 个原始 XML、1173 个方法的完整多重集与预期一致，无 filter/exclusion/skip 参数，Windows 源码后验为 true，5 个关键源码与 manifest、完整 ZIP 内字节一致，1926 文件镜像向量未变。定向结果、命令、资源、XML、哈希和复审见[S3 证据归档](provenance/delivery-20261021/s3-compression/manifest.json)（manifest SHA-256 `769E7F2D70CD8F0D6E5BC72542B8E01A8588908D8DBF5FA64019B3AE79E2F3E3`）。
- S3 结果分类保持分明：准入回归 40 PASS；`red-01` 是早点击导致的非产品 RED，`red-02` 才是密码预期长度 0、实际 6 的真实产品 RED；同例 `green-first-01` 为 1 PASS。`matrix-01` 为 62 项、7 fail，发现真实协议缺口：请求 `path` 精确为空串或 `"/"` 时，Native 从该请求路径生成响应 `name=""`，数值 `type=2` 来自真实 `stat`；响应 wire 不含 `path` 字段，Repo 通用 `parseEntry` 拒绝该空名 entry。`matrix-02` 在明确 parent/非根目录为 64/0/0/0，不关闭该根目录缺口。旧 `full-01` 仍原样记录 173 suites/1171 tests/1 failure，其唯一失败是 `RefreshWiringTest` 第129行旧源码形状断言与等价 `load→helper→invalidate` 调用链不匹配；未改写为 PASS。新全量测试相较旧轮新增的两项为真实属性查询与书签延迟刷新行为。
- 作者外最终代码/测试复审为 `PASS_LOCAL_CODE_AND_TESTS`、0 Critical/0 Required/1 Optional，原件 SHA-256 `8D9ADCD7D3DDCA2D8FE9EF204AABC5C333332404B10A2FA987FDA2A6DF695CA2`。唯一 Optional 是异常断言路径 `finally` 中 owned bookmark Job 与 prefs 清理次序的低风险潜在竞态；正常测试组均先等待 Job 完成，未观察到失败，因此不阻断当前本地门。最终摘要 SHA-256 `E66A5FFC85C1FBA7185D97C6D6303FEF217A94E22151947A0C58F1334BD562B5`。最终 5 个文件绑定见归档的 `summary/final-amended-test-bindings.json`；生产 Fragment/Gate SHA-256 分别为 `9111465529BF34E4CC91F1890BB177542AF7C490CDD343E96FFA7A43162937A3`、`F80B12D1E73967F84B50DA1D7491E81A1498273A493E99D3318A37A57727A82A`，两项 amendment 测试 SHA-256 分别为 `C38DAEF7EAFCF80663A06040C7617F43F91ECF424355858B3B91C2DC5B42D88B`、`981565EB37B05A34E5C1F54E8D3F951B7BA64196ABB1EF96490A51B3DC10C1C4`。
- root-directory identity 是独立三级风险范围 X-ROOT-DIRECTORY-STAT-IDENTITY-20261021-V1，C5 reference 为 C5-ROOT-DIRECTORY-STAT-IDENTITY-20261021-V1。GitHub Issue #23 仍为 OPEN。旧[计划阶段归档](provenance/delivery-20261021/root-directory-identity/manifest.json) SHA-256 DF3D5857FB3B977768B8BEF8649F3781C752BF385916D1E3E80B5FFA34034819 原字节未改；其中实现 NOT_STARTED、测试 NOT_RUN 是该计划快照时的真实状态，不追认或替换当前执行结果。
- Root 本地代码、测试和构建现由[独立 closure 归档](provenance/delivery-20261021/root-directory-identity-local-closure/manifest.json)记录，manifest SHA-256 4CE26C52501ADE0206ADB60F88C4B13563216F48D0F15A163A9EFE200A435693，payload index SHA-256 037B2C4A5BEE9F8E3B6D648DCFAF613859C8ACBCD8124E40D5C1508CEE3768E8。相关 JVM 10 类/145 测试、完整 JVM 173 suites/1184 tests 均为 0 failures、0 errors、0 skipped；完整 XML identity 校验为 173 个 XML。输入 manifest SHA-256 53407E8345CFB68EB6A9E5016463EF038E29D685ED42A930F63AE871FB76D944；三个已锁定源码 SHA-256 依次为生产 SmbRepository.kt C2729595E65E7FFA96EDFA5A5993BA13215B553EFD4EB5592751BF02A06A48FF、Repo 测试 991190E6B7DB356A1BBCD8EBCB3407C6FB0D00AF884118B161CDC033269FD20B、Fragment 测试 B594AB0B5CA5F3912BBEDAE7FC7B886883B22651B3BCC00422BFCF9BEEF9BC98。1926 项 Windows 源、ZIP、mirror 和 key metadata 前后相同。
- 作者外独立代码/测试复审 SHA-256 D4DEE6539D288118D9F0AB44C266ABD4A4CF574CC02D84D3C8869687B2AD29C9，结论 PASS_LIMITED_ROOT_LOCAL_CODE_TEST_AND_DEBUG_X86_64_ONLY，0 Critical/0 Required/1 Optional；本地接纳记录 SHA-256 76BB803839A186DF135DDC5DDB0B45E33EAFC4810132F9B9DCE020BD59DB31D0。首次 Counter 构造工具错误和 draft E022 均保留；补充验证以 1173 - 34 + 45 = 1184 重建方法身份多重集，missing=0、extra=0，相关与完整结果中的 45 个目标方法各出现一次。
- Debug-01/02 原失败均保留：离线模式下既有 listenablefuture:1.0 无法解析；Debug-02 补入的现有 3149-byte artifact 双 hash 与目标一致且文件存在，但 Gradle 仍报 “No cached version available for offline mode”。缓存内部机制证据不足；metadata/repository binding 仅为可能解释。独立环境补充只批准本地正常解析同一既有 GAV。Debug-03 Gradle exit 0、39 tasks、2m34s，仅新增该既有 artifact、没有新增坐标，3 个 cache metadata 文件变化；Native 未重编。
- Gradle exit 0 后，原 Universal post-runner exit 1，因发现 arm64-v8a、armeabi-v7a、x86 的额外 datastore 库而将 Universal 8046 标为 NOT_ACCEPTED。独立 post-validation-01 exit 0 且没有调用 Gradle，只接受同次构建的 x86_64 Debug split：产物 SHA-256 73393F178890A5F92018586440A5AD8BC6FB125052E95E64C36DF59AF46AB065、45,375,099 bytes、versionCode 4046、debuggable=true、签名证书 SHA-256 09105C54ED0BB5ED979C5AC18BD3BE5CF5506C7C18FE2813527FDC87CFE41347；17 个 Native 库与源码/mirror/APK 精确匹配。APK 仍在 tmp 原路径，没有复制进归档。versionName 中的 release 字样不改变 Debug 身份；升级保留数据、ABI/version 策略与 S8 正式候选仍未验证/完成。
- RED、selector、fixture、related-01 失败和每次操作错误均按原 classification 留存；真实 Fragment RED 有效，普通 JUnit mockable JSON stub 污染的 Repo RED 不升格为产品缺陷，错误 filter 的单项 PASS 不作双项 PASS，related-01 的 145/1 failure 不追认通过。当前仅接纳 related-02 与 full-01 的上述有限本地结果；本 scope 仍 scopeComplete=false，只待本文档作者外复审。
- 解压多卷/中文密码 Stage A 的历史计划与条件 Freeze 见 V321；独立 tests-only scope `X-ARCHIVE-EXTRACTION-COVERAGE-20261021-V3` 的计划 V3 SHA-256 `C04650CF9D40ACED2197DF78FB53440D49A8E2CB8FDE715338F25DFFBE233AB8`、计划复审 V2 SHA-256 `0C5D1A46AFFDDD09B22F836C32CD704799BF254B2D8C1A68C3CC916BE8724851`、C4/C5 Freeze SHA-256 `42DA76EE47EC2CF4B4DB45FCDA3EE65600EE66700E73DE9BC720CE320EBC0352`。其独立代码/测试复审 SHA-256 `68436C294F15F5F6A678927F61A358C66DA60F29C0B62EEE864527EF99F41D9F` 仅确认测试 harness；产品结论明确为 `CONFIRMED_PRODUCT_RED`，run03 为 7 PASS/1 FAIL/3 NOT_RUN，scope 未关闭。该历史分类不由下述独立 Raw 7z scope 改写。
- 当前独立 Raw 7z 分卷逻辑流范围为 `P-7Z-SPLIT-STREAM-20261021-V1`、`X-7Z-SPLIT-STREAM-20261021-V1`，C6 Issue #24 仍 OPEN。原始 `h1-red-01` 以 exit 1 观察到只读首卷 3/6 字节，之后 11 项 A 未运行；真实 RED 分类保留。后续 `h2-green-03` 记录 H1 与 7 个 boundary groups 通过，但整轮因 S02 residual assertion 失败而 FAILED_STOPPED；`h2-green-05` 的后续通过不覆盖前述失败。H2 COM 失败及审查纠正、kind9/03/04 S02 失败与 V2 裁决均按原分类保留。Native full-03 为 16 个目标通过；Legacy56、后续 H1、7 个 raw-stream boundary groups 与 A11 按各自原始分类分别通过，不折算或合并为总用例数；原始 7z 五卷及中文密码五卷样本的 inspect/extract 通过，精确坏卷保护通过。相关 JVM 为 5 suites/89 tests，0 failures/errors/skips。计划 SHA-256 `9259071E5EEC58561C8BDDAAFAFA6A8282F7B89A14E1A9446B824361F0840A6A`，独立计划审核 SHA-256 `FDB7134C32258CC306D2E8456B0B61009A5B9A8B8BD239A87F25834994D0FDC8`，C4/C5 Freeze SHA-256 `C4C23D5B1A4DF0AC9A2F04D4E971C6797453B03CAF80BC1D3DFDEA4610810097`。
- Android QA Native/Gradle 分别 exit 0（74 tasks），原 post-helper exit 1 及 post-validation-01/02 各 exit 1 均保留；post-validation-03 exit 0 仅接纳同次 x86_64 QA app split 与测试包。原始 QA 字段 `acceptance=NOT_VALIDATED` 原样保留，本次 `accepted=true` 仅是 post03 层结果；Universal 未接纳。Debug Native/Gradle/post 分别 exit 0（39 tasks），只限 x86_64 Debug；不称 Release、Universal 或候选。Debug `source1926Preserved=false` 仅指 owned mirror 唯一生成物 `libplayer.so` 变化，Windows 原 1926 项及原 ZIP 保持不变。ZIP、RAR、真实 SMB、设备中文输入和 Timeline 未运行/验证。
- 代码/测试独立复审 SHA-256 `58903736D38655EB78488898C646331E260EE5C146C0727EAF063BCF5441415E` 为 PASS_LIMITED_CURRENT_CODE_AND_TARGET_HOST_ONLY_0C_0R；Native Host/JVM 独立复审 SHA-256 `37C5B51D415A380B723ECE53D346FE4BE01DDA9FE92F49D5AAF99E336AEF36CD` 为 PASS_LIMITED_COMPLETE_NATIVE_HOST_AND_RELATED_JVM_0C_0R。最终 Android 独审 SHA-256 `882F9266BDB6ABA64F67643E8109BB937A366F0DE2FB0199118BB799AA1D0E31` 为 PASS_LIMITED_ANDROID_QA_X86_64_TEST_AND_DEBUG_X86_64_ARTIFACTS，0C/0R/0O。Local code/test/build 接纳 SHA-256 `C5C66FFE51D5D98B6442A2F6DC8A39D4C1625F6DF37EA6B4506BF5F1E275C122` 仅为有限本地接纳，文档独立复审及 Root 总本地接纳仍待完成；最终 closure manifest SHA-256 `CA0D397E1584790DF8A5BFC402E66CBD2319E4734870AC7E007DA543FBD89380`、payload index SHA-256 `ECFCAA36FD8448F5990EC00F062C8951556028758565D75C3E6A8BFBCCAA2FE2`。设备未运行、GATED_CANDIDATE_SHA=NOT_CREATED、RC/Final 未完成、80–100GB/HWC DEFERRED、全局交付仍 BLOCKED；文档 0R 后才由 Root 完成总本地接纳，再进入 S4/F03、S5/T01、S6/T02。
- 当前相邻计划状态：S4/F03 V2 仅设计复审 0R、未实现；S5/T01 plan-v1/review-v2 为 0C/0R/1 Optional，仅设计且未获 Local 准入；S6/T02 当前 plan-v2 SHA-256 `892F0C875150A8712C4FE7D4700DF7CC528AD94FBBBCCD8C0F4FC086361DB84C` 已准备，尚未 Local 准入、未实现。plan-v1 的历史 review-v1 SHA-256 `601309375EF4DC65BEC95DB97DDB794E5CDB1DD3F83FB258085DA9B36F730E48` 为 CHANGES_REQUIRED、0C/1R/0O，曾指出测试白名单遗漏既有安全测试；该历史审查不代表 plan-v2 当前审核结论。19-fault 当前 plan-v3 SHA-256 `0A38783B1393D8B5CFB618B544E2C24FBC7150C0E564840C6FA599F63EECEC88`、独立 review-v3 SHA-256 `1A903B5BA52A3D7BD8E411858743C4FF27126D6E1F4FD34FE4D67D96FEE56D19` 为 PASS_PLAN_ONLY_0C_0R；尚无新 Freeze，19 项仍未实现。UI 仍属后续独立 scope。
- 设备 Agent 01a15cfc-bf49-7ce3-b509-a635b4cd12ba 仍为 standby，未派任务；用户要求的软件整改完成后全量真机/Redroid 测试计划和提示词尚未准备。80–100GB/HWC 继续 DEFERRED，GATED_CANDIDATE_SHA=NOT_CREATED，RC/Final 未完成，未 stage/commit/push/PR/merge，UNATTENDED_MULTI_ENDPOINT_DELIVERY=BLOCKED。当前按 AGENTS 使用终端与 rg/rg --files；不自动初始化或同步 CodeGraph，保留已有数据。

## 历史检查点（2026-10-20；当日记录）

- R1 受限只读诊断工具独立终审为 PASS_LOCAL_DIAGNOSTIC_TOOL_ONLY_0C_0R，3 项 Required 已关闭：合法分段 ELF 映射覆盖、实际 APK runner/组件及唯一 DEX 入口、共享路径准入后的精确路径分隔处理。本轮 Native Host 三组 strict warnings/ASan/UBSan 均通过，Kotlin 解析器 43 项通过；标准 :app:assembleDefaultQaAndroidTest 用时 39 秒，独立后验确认目标 QA 的 25 项任务（不含 AndroidTest）均为 UP-TO-DATE；本次 Gradle 共 58 项 actionable tasks，其中 7 项 executed、51 项 UP-TO-DATE。test APK SHA-256=5752408AAEBB223F1DF5AE4705175F542423735B160B107F244C3DB13E7201D2，wrapper SHA-256=D69FBCEA7C123771FD5A5BC55E03F7E346EB64D9A67BB8332EB65A7C3D389448，受保护输入 2207/2207 未漂移。该结论仅为本地工具、测试与 APK 构建窄门；没有目标 App 打包或生产 Native 重建。
- QA 初始门误把日志起始 banner 当作终态；独立裁定确认最终 25 项任务结果均为 UP-TO-DATE，原门记录保留，未重跑。资源不足导致的前置失败仍为 NOT_RUN，首个真实 Host RED 保留；RED→GREEN 仅修正 8 处映射权限字符串，断言、地址、offset 与 PT_LOAD 未改。首次 File.Replace 空 path 参数已修正；随后文件占用失败的持有人及根因仍 UNKNOWN，最终 finalize 成功不关闭该原因。
- 2026-10-20 07:58:49Z，唯一一次授权的正常 Launcher 冷启动实际发生：`is.xyz.mpv/.home.HomeActivity` 返回 `Status: ok`、`LaunchState: COLD`、exit 0；一次性预算已永久消耗。独立裁定只确认 Launcher 调用成功，不确认启动前设备事实足够新鲜，也不确认恢复终态。启动观察窗截止为 08:01:49.421172Z；原窗内 PID/post 尝试未完成真实采集，正确采集器于 08:01:55.8959879Z 才启动、08:01:58.704387Z 左右结束，分别晚于截止约 6.475 秒和 9.283 秒。迟到快照只确认当时原四条可信记录、Registry（583 字节，SHA-256 `4cc74259c6c4ba93ea3af5f5d91d51214248b62cd7b65dfe54cd3b1139e728f4`）、key 和 SMB 配置稳定；marker 未读，没有恢复批次/Native 调用闭合证据。因此原 180 秒启动窗为 `UNKNOWN`，不能用后续事实追认。设备端点为已授权的 `100.66.1.2:5556`；ABC6 APK（45,380,405 字节，SHA-256 `ABC6AA7C0A0921459D5DF5AF8F721BE764C385A616C2732F192644528463080D`）和 939 字节 SMB 配置仍为原安装身份。
- Window02（08:15:43Z 起）首末只读身份均为 PID `55760`、startTicks `6527092`、UID `10100`、cmdline `is.xyz.mpv` 和相同 boot ID。该窗口的 `SmbRecovery` 查询实际使用纯整数 `-T 1792482821`，exit 0、0 字节；AOSP 实现把全数字 `-T` 解释为行数，不能证明声明的 epoch 下界。没有证据证明此参数导致零行。Window03（08:35:59.823121Z 至 08:36:01.519785Z）在独立 180 秒只读窗口内执行五条命令，均 exit 0、未超时或截断，首末进程身份一致；实际 argv 使用 `-T 1792482821.000`，日志仍为 0 行/0 字节。它只说明修正筛选下没有可用日志，恢复终态仍 `UNKNOWN`、NAS idle 为 `NOT_EVALUATED`，且没有授权 Window04。其执行摘要 SHA-256=`D8D4E41666165A57706E4984FDC5D8C7251B80D9B54AA4A55E3DF1838C39C905`。
- phaseTwo V1 拟稿及其 0C/2R 独立评审保持原样；V2 拟稿（SHA-256 `3D92D40B28A72E4E67E2DAF9DE434CB955C6B7F53B3EA676B83030DA6C6EA90A`）绑定 C4 时钟澄清（SHA-256 `D490B6B5A67A2870CC9B4441B0666F68DD523D35AF8C49549A05109096F34411`）后，经作者外复审为 `PASS_PLAN_ONLY_V2_PLUS_C4_PHASE_DEADLINE_CLARIFICATION_0C_0R`。新 C5 `C5-R1-EXACT-FOUR-PROCESS-REBIND-20261020-32db9a04-V1` 已冻结范围 `X-R1-EXACT-FOUR-PROCESS-REBIND-20261020-32db9a04-V1`，只授权六条测试辅助路径接线；实现正在推进，行为测试、标准构建、实现复审 0C/0R、新鲜组合设备准入均未完成。C5 不构成设备 GO，也不改变原启动窗 UNKNOWN。
- 只读源码复核 `remaining-findings-countercheck.json`（SHA-256 `6B15E376A6CC419BDF82B11E6FC3DFECA98DBF95F9D2A1E7B44F06E1723F930A`）仍确认 F02/F03/T01/T02；F02 的 Manager 接收所有权子结论有反证，需收窄。F01 旧默认覆盖问题已有变化，但 S2/19 Ignore 未关闭。marker/instrumentation 未运行；typed JNI/S2 未通过，S3–S8 未完成，`GATED_CANDIDATE_SHA=NOT_CREATED`，RC/Final 未完成，`UNATTENDED_MULTI_ENDPOINT_DELIVERY=BLOCKED`。没有再次启动 App，也未执行 Git 写操作。
- 启动及两次只读窗口的脱敏小型 JSON 副本与源哈希见 [R1 启动观察证据清单](provenance/delivery-20261020/r1-boot-observation/manifest.json)；本地工具证据见 [R1 诊断证据](provenance/delivery-20261020/r1-diagnostic/evidence-report.json) 和 [证据清单](provenance/delivery-20261020/r1-diagnostic/manifest.json)。phaseTwo 当前计划与六项冻结依据见 [固定四条只读诊断计划](superpowers/plans/2026-10-20-r1-exact-four-process-rebind-plan.md) 及 [phaseTwo 证据清单](provenance/delivery-20261020/r1-phase-two-plan/manifest.json)。

## 历史检查点（2026-10-19；当日记录）

- 同源测试快照在专属 WSL ext4 镜像、Linux OpenJDK 17.0.19 上完成：21 项定向、187 项 SMB 回归及完整 1155 项均 exit 0，failure/error/skipped 均为 0；完整运行含 171 suites。原始 XML 的 `(suite, classname, testname)` 多重集与 Windows 基线完全相同；原先 RS08/RS10/RS16 三个失败用例各执行一次并通过。实际任务为 `:app:testDefaultQaUnitTest`，没有 test filter、exclude 或 init skip。
- 前两次 ext4 离线 21 项运行分别因缺少 AGP/Kotlin 插件缓存解析记录、缺少 `kotlin-build-tools-impl:2.2.21` 在配置期退出 1，均为 0 tests。原始结果分别保存在 `tmp/data/delivery-20261018/recovery-startup/jvm-linux-ext4-map-01/linux-matrix-21-1019-01/result.json`（SHA-256 `45F35F0E6343DBDF162615A11C1F516D7D38D111CC461C46B254E7316C2312C1`）和 `tmp/data/delivery-20261018/recovery-startup/jvm-linux-ext4-map-01/linux-matrix-21-1019-02/result.json`（SHA-256 `E76030210AA74A9578C666BD7926BB2F86888EEA18A31D3B211F450D5A7F5703`）。随后完成精确原版依赖准备与 Kotlin 编译后才执行 21-03；这两次环境失败不计测试结果，原始证据仍保留。
- 当前源快照为 1914 个文件、165607815 字节；8 项冻结输入均未变化。完整运行后源验证结果 SHA-256 为 `81EE95CB2F5FD523F3843795B35C1615D58A9959D47161B03E9FC37F07DAE0E2`。矩阵摘要和独立复核见 [Linux ext4 JVM 证据清单](provenance/delivery-20261019/manifest.json)、[测试摘要](provenance/delivery-20261019/jvm-host-ext4-summary.json) 与 [R0 独立复核](provenance/delivery-20261019/r0-implementation-jvm-final-review.json)。冻结映射计划 V4 保持原字节，SHA-256 为 `73AA6639993FF125121FAFF87DD29F0C1F4ED5BC50E00C4EAF32C12D93AAB2E0`。
- 独立复核结论为 `PASS_R0_IMPLEMENTATION_AND_LINUX_EXT4_JVM_ONLY`、0 Critical/0 Required，仅关闭当前范围内的 R0 代码与 Linux ext4 JVM 门。原 Windows full JVM 的 1155 项/3 个失败保持不变；此前 9p/NTFS 配置期环境失败仍为 0 tests，均不据此声称 Windows 已修复或 Android PASS。
- Native Host exit 0，16 项 PASS；Native identity 矩阵 56/56、0 failure。Samba 短目录隔离 Host fixture exit 0，testparm 生效配置仅绑定 `127.0.0.1`，实际监听为 `127.0.0.1:1445`；167 次运行快照后 owned 进程和监听均清零，166 个输入在运行前后相同。这是本地真实 Samba Host fixture 结果，不代表 NAS 或设备验收。两项历史启动失败均保留：原 E/v9fs `0777` 权限错误 exit 1、0 项业务测试；较长 ext4 项目路径下 Samba Unix socket 超长 exit 1，`-d 3` 诊断为 `messaging_dgm_ref failed: File name too long`。
- QaSeam QA 和无 seam Candidate Debug 通用 APK 构建均 exit 0。无 seam Debug 开发包 SHA-256 `ABC6AA7C0A0921459D5DF5AF8F721BE764C385A616C2732F192644528463080D`、45,380,405 字节，`libplayer.so` 在 Native build、`jniLibs` 与 APK 三处 SHA 相同（`8A2446D96F3F38B7A328034E96D3B0D60063BBE3DD62D3E45B4A5F25265A44B3`）；QA APK SHA-256 `4640FD0971714B9C5E5465837B6425E64762B2910767041D7D35DFD048917DEE`，QA test APK SHA-256 `12A200C14BE5C926D34CD0E87ED9C48390FDE33CAB98978905E9BB01FDDDE069`。签名证书 SHA-256 同为 `09105C54ED0BB5ED979C5AC18BD3BE5CF5506C7C18FE2813527FDC87CFE41347`；QA/Candidate APK `versionCode=8046`。QA 与 Candidate 共 40 个 APK Native 条目均绑定到当前输入；完整播放器 Native 仅核验 x86_64，其他 ABI 身份未验证。链接输入的 prefix `libmpv.so` 与打包的既有 `libmpv.so` 不同，prefix 原始构建来源尚未定位；打包版本沿用 timeline-v2-stage0b 来源记录，不据此声称第三方重建或完整历史来源 PASS。Candidate 是无 seam Debug 开发包，不是 RC 或 `GATED_CANDIDATE`。
- 2026-10-19 08:52:52Z 的 5556 只读采样（03，摘要 SHA-256 D898769AB78FE3F0E98726804A0F020CDC85F454B84A8DAFF079ECFEB9C628AB) 当时核对设备/Android ID、旧 APK、8 条 Registry 的 HMAC 与稳定性、SMB 配置及 idle；未读取当前 Android 用户。它早于实际安装窗口，仅作历史前置快照，不能替代后续上传后、PM 安装前的新鲜门；02 的 UNKNOWN 原样保留。
- 首次主路由 streamed install 于 09:12:06–09:13:14Z exit 1，原始 stdout/stderr 未保全。PackageInstaller 历史项显示进度 0.0577659、未 commit、已 abandoned（finalStatus=-115），且 appPackageName=null；旧 NO_TARGET_SESSION_IN_DUMP 摘要漏掉该项，现补充关联但不推测根因。主路由整包 push 180 秒超时且 owned 文件缺失，后续只读 key 读取超时仍为 UNKNOWN。两个 256 字节探针均通过，不能归因于压缩；受限安装日志窗口无匹配行。
- 经备用 100.66.1.2:5556 确认为同一获授权设备；上传后、PM 安装前 15 条只读门全 exit 0。无 seam Universal Debug APK（SHA-256 ABC6AA7C0A0921459D5DF5AF8F721BE764C385A616C2732F192644528463080D，45,380,405 字节，versionCode 8046）完整上传并回读一致；标准 pm install -r exit 0、Success，安装后 base.apk SHA/大小、8046 匹配，firstInstallTime 保持 2026-07-30 08:37:54。作者外审核仅判安装子门 PASS（0C/0R），不代表恢复成功。
- 唯一一次普通 Launcher 冷启动为 is.xyz.mpv/.home.HomeActivity，09:54:43Z，Status: ok、LaunchState: COLD，PID 9073。PID/时间限定日志中 8 条均完成 preparation/native_call/native_return，native_return 均 code 0；响应为第 1 条 code 0/count 0、第 2–5 条 code 20/count 1、第 6–8 条 code 0/count 0。仅第 1、6–8 条有 cleanup_confirmed（4 条）；第 2–5 条 retained。末尾 batch_complete code=0 count=4 不代表 8 条均清退，原压缩业务成功仍 UNKNOWN。日志 SHA-256 39AE74D1AA72866FB0F2F0D1E512643E18E447AD77BF7F71CE9DAF00702E1531。
- 10:07:40Z 只读可信快照确认新 APK 身份后，Registry 为 583 字节、SHA-256 4cc74259c6c4ba93ea3af5f5d91d51214248b62cd7b65dfe54cd3b1139e728f4，当前 HMAC/schema 有效、raw/key 前后稳定，count=4；配置 939 字节、SHA-256 e484bb3362d021e7fb154c03f170ba71b3f3f209a3bcb530faa5b21d64584998 且稳定。4 条均为 COMPRESSION/WRITING、generation 2–5、mappingCount=1。子集归属 UNKNOWN，root/NAS 绑定及 idle 未评估；非零 marker 摘要不等于恢复授权。摘要和精简证据见 [R1 证据目录](provenance/delivery-20261019/r1/)。
- 安装后只读 post-empty helper 已由 Sol6.1 xhigh 作者外审核为 0 Critical/0 Required；它只验证可信空 Registry 与 APK/配置，不证明业务恢复或 idle。由于本次可信快照实际 count=4，helper 未运行，不能把空表结论写成 PASS。
- 四条残留记录的只读诊断草案 V1 被独立审核为 CHANGES_REQUIRED（0C/1R）：现有 smbReadText 路径只接受 .txt，无法读取非 .txt marker；该方案未实施。当前 Native factory/guard 符号导出只证明导出存在，不证明 test-only wrapper 可构建或能加载到现有进程；V2 备选仍在补审，不能当成可用入口。本轮未运行 instrumentation。审核与导出可行性摘要列于 [R1 证据目录](provenance/delivery-20261019/r1/)。
- 新增 [S2 首片补充计划](superpowers/plans/2026-10-19-s2-fault-matrix-supplement-plan.md)，SHA-256 A4674698FF4EB02718F8BE8531B6B7ED79EB8E260FB22F2468166BF32182A18B，冻结引用 C5-S2-FIRST-TAMPER-20261019-32db9a04-V1，父 Freeze/X 不变。仅冻结首片 marker tamper 阴阳对照；R0 本地/包、R1 与 typed JNI 前置门通过后才可实施，其他 18 个候选场景未授权；现有 S2/F-01 源码 WIP 不代表通过验收，完整故障矩阵仍未验收。
- Sol6.1 xhigh 作者外最终复核为 `PASS_R0_LOCAL_AND_DEBUG_ARTIFACT_LIMITED`、0 Critical/0 Required；直接核验 42 项原始工件、40 个 APK Native 条目和 1313 项当前 Native 记录，未见摘要/大小不符。其范围仅限 R0 本地门与指定 x86_64 无 seam Debug 工件，不是 RC 或最终交付。Native prefix 链接输入 `libmpv.so` SHA-256 `24B8C4F3408469C44F459172A0B814A0BB494A720F6EE06CEA4176817CE42E5C` 与包内既有运行库 `D06B50B33123E64C54F4190A97EF34E6B24BE2E029383D4AA11595AACEBAB30D` 不同；后者与原保全字节一致且沿用 `timeline-v2-stage0b` 记录，前者构建历史未定位。复核未将此作为当前 R1 的新增阻断，但正式来源声明与 RC 仍未闭合；不声称第三方重建或完整来源 PASS。复核 JSON SHA-256 `779B63A9C1E2337EA1BA80C604CEE11D2DCF9BA4494AC28A7F1EA6DBF2C6DA4E`。
- 10/19 R1 保留数据升级与正常冷启动后，真实恢复未完成：安装子门有限 PASS，可信 Registry 仍有 4 条记录，整体 R1=CHANGES_REQUIRED，整体交付仍 BLOCKED；原压缩业务结果 UNKNOWN。typed JNI 未运行；S2 仍受 R1/typed JNI/故障矩阵门阻断、未通过验收；S3–S8 尚未进入实施/验收；T01 提前顺序例外已被硬停条件否定，仍仅为未来草案、未实施；RC/Final 未完成；GATED_CANDIDATE_SHA=NOT_CREATED，UNATTENDED_MULTI_ENDPOINT_DELIVERY=BLOCKED。post-empty helper、instrument、第二次启动或 QA 安装均未运行；授权正常恢复已执行 4 条可信 Registry 清退及对应远端收尾；未手工清理剩余 4 条 Registry/远端残留，未修改 key 或 SMB 配置，未额外执行 S2 夹具业务写入。没有全 record NAS 快照，不能推断所有对应远端对象均未变化或均已清理。R0 原 PASS 与历史 Windows 失败归属不变。

## 历史检查点（2026-10-18；当前状态见上）

- 启动快照的分支为 codex/tl-perf-01-stage1-20260903，HEAD/upstream 同为 32db9a0440f7a5ba237477dafdacb7399239a961。用户已授权仅用正常机制恢复 5556 上特定 8 笔旧压缩任务并保留 SMB；10/17 的待授权状态保留为历史。
- 5556 旧包、8 条 Registry 与 SMB 配置哈希前后相同。旧包启动前准备缺少 Native 根/恢复目录已由静态证据确认，但 8 笔任务是否实际进入 Service/JNI、逐笔返回与终态仍 UNKNOWN；不据此判定压缩失败。5551 在线且为另一独立实例，已有该实例的测试授权；5555 主动拒绝连接。
- 正式 Web A 已在精确 AProject-only 普通 Chat、GPT-6 + Pro 中完成；干净 Chat 为 6ad46a49-911c-83e9-b771-1cfd37fb98f5。13 项输出完整性检查完成，三次全文稳定核验一致；这些核验不代表软件运行通过。设计结论为 CHANGES_REQUIRED，需处理 D1 生产接线、D2 取消、D3 可信清退和 D4 R1 来源升级合同。答复与 metadata 的 SHA、无效旧 Chat 与 TXT 附件边界见 [设备恢复检查点](superpowers/reviews/2026-10-18-s2-device-recovery-review.md)。
- 独立官方 CUA 工作通道已恢复；root 原 kernel 初始化的 os error 3 仍存在，实际缺失目标 UNKNOWN，不能声称某个文件已修复。
- 用户曾授权本地 Astra 审核后进入切片，网页作为大阶段审核。Plan V7/Test V5 的 Astra high 结果为 PASS_PLAN_ONLY / 0C / 0R；Astra 对正式冻结计划 V1 的复审为 PASS_FROZEN_PLAN_ONLY / 0C / 0R（主编排收到摘要，非原始工具转储，两项均仅限计划）。Local C4=IMPLEMENTABLE；正式计划 [V1 Freeze](superpowers/plans/2026-10-18-recovery-startup-remediation-plan.md) SHA-256 为 E174E4D73883E9C4051F81B41D70320A7836F9C5ED2A9C4F246700F3E2849261，已冻结 C5-RECOVERY-STARTUP-20261018-32db9a04-V1 与 X-RECOVERY-STARTUP-20261018-32db9a04-V1，设计草案 V7 未改。后续计划和独立审核统一使用 gpt-6.1-sol xhigh；原 Astra 结论保留原归属。代码使用 Sol6.1 high、测试使用 Sol6.1 medium、文档与设备使用 Luna6 max。
- Web B 最近两次输出均不完整，正式裁决未取得；retry2 输入超时且未点 Send。未知草稿已通过官方通道重新绑定并 markHandoff 保留，网页工作已停止。网页不再阻断当前切片，保留为大阶段及推送后审核；历史 relay v96/fence5/BLOCKED 保留不变，临时 fence6 已释放，后续网页最低使用 fence7。
- helper01 的 15 秒转换超时保留，helper02 仅有一次只读成功；签名证据与限制见设备恢复检查点，不能据此声称旧 APK 签名验证、升级、R1 或 S2 通过。
- RS-01 首轮真实行为 RED 仍作为历史证据保留：1 test、1 failure、0 errors、0 skipped，exit 1；实际仅调用 recover，可信旧记录仍为 1 且 digest 未变，预期 addRoot→recover 并可信清退。其快照 SHA-256 为 7B4766BE10D85C3A00F81DB917E014EBE0D8E41F9C35464EA944DA75DB5C1A27；证据见 tmp/data/delivery-20261018/recovery-startup/r0-red-01/result.json 与对应 JUnit XML。
- 三份生产文件最小修复已完成：App `20B50...5289`、Service `316833...098C`、Repo `7487FB...EBF4`。RS-01 GREEN 为 1 test、0 failures、0 errors、0 skipped，exit 0；7 项输入前后相同。不可变测试快照 SHA-256 为 52508BC0F30E8AA8E2AF21BA9B5287F3950120145DA54AE8EF6F4E8015440887。单次 Kotlin IC 异常在同次调用自动回退完整编译，trace 已保留；未手动重跑或清缓存。结果和报告见 tmp/data/delivery-20261018/recovery-startup/r0-green-01/。
- RS01–16 组件矩阵为 1 suite/21 tests/0 failure/0 error/0 skipped，exit 0；SMB 相关回归为 15 suites/187 tests/0/0/0，exit 0，测试输入 SHA-256 `6A34D96D24A11C1B6D6C57186BF19318C194188CB6B11202D74D8558267B8E06`。这些定向结果不替代全 JVM。
- 全 JVM `r0-jvm-full-01` 终态为 171 suites/1155 tests/3 failures/0 errors/0 skipped，exit 1。三个失败为 RS16、RS08、RS10 的 fixture `appendRecord begin/authorize` 返回 UNKNOWN=99，均在 Service 执行前；生产 `writeUnlocked` 捕获 IOException 后映射为 99，具体失败操作及 Windows 原因未记录，当前 UNKNOWN。不归因于内存、磁盘、Defender 或锁，也不据此认定为生产恢复缺陷。
- `r0-jvm-io-diagnostic-01` 终态为 171 suites/1155 tests/3 failures/0 errors/0 skipped、exit 1；实际 worker 的 JFR 覆盖该诊断轮 3 个匹配写入事件，分别属于 RS01/RS16/RS12。三栈均为 `AccessDeniedException`，调用链到 `WindowsFileCopy.move → Files.move → SmbRecoveryRegistry.writeUnlocked:455`（`ATOMIC_MOVE + REPLACE_EXISTING`）；JFR 构造时 message=null，418 个父目录 fsync 与 44 个 key-existence 探测已排除。JDK 21 源码映射到 `MoveFileEx`/`ERROR_ACCESS_DENIED`，但不能确定阻止者。
- 诊断轮 JFR 不是原 `r0-jvm-full-01` 的 RS16/RS08/RS10 失败直接捕获。full-01 仍为 171 suites/1155 tests/3 failures/0 errors/0 skipped、exit 1；三个 fixture 在 Service 前调用 `appendRecord begin/authorize` 返回 UNKNOWN=99，原始 IOException 未记录，具体操作及 Windows 原因 UNKNOWN。既有 full-01 证据仍绑定在 Recovery Validation 归档。
- `r0-windows-atomic-isolation-01` 的纯 Java NIO 探针只运行一轮，第 64 次 `Files.move(ATOMIC_MOVE, REPLACE_EXISTING)` 抛出 `AccessDeniedException`，此前 63 次成功，exit 2；未使用 App/Registry/Service/HMAC/key，无重试或非原子回退。探针文件内容经字节核对为 target 第 63 轮、temporary 第 64 轮；7 项生产、测试与 Freeze 输入前后哈希一致。
- Defender 两个扩展查询窗口均为 `NO_EVENTS`，不能排除 Defender。后续只读 ACL 元数据可见 owner 匹配当前用户、适用规则仅 Allow；这不证明 ACL 正常或有效访问，token 组标记、有效访问评估和阻止者仍 UNKNOWN。DOS readonly 标志为 false；拒绝来源仍 UNKNOWN，`WINDOWS_ATOMIC_REPLACE_STABILITY_GATE=BLOCKED`，安装、后续切片及 Git 写入仍停止。主编排已停止第三次 UAC 与新的 Windows 系统级试验；这只停止该诊断路线，不是暂停整体交付。
- Sol6.1 xhigh 最终独立审核为 `LOCAL_CODE_TEST_GATE=CHANGES_REQUIRED` / 0 Critical/1 Required/0 Optional；Required 是 full-01 验证门未关闭，不等于已证实生产恢复缺陷。17 项工件哈希与 7 项源码/Freeze 输入已独立核验；`UNATTENDED_MULTI_ENDPOINT_DELIVERY=BLOCKED`，不是软件 PASS 或用户暂停。
- 设备边界不变：旧 8 笔任务终态仍 UNKNOWN；5556/5551 新预检为 `UNKNOWN_CAPTURE_ABORTED`，5555 get-state exit 1 `not_found` 且未安装；R1/S2 均 `NOT_RUN`，SMB 配置未改。
- C6 Issue [#22](https://github.com/YAQINHUANG/redroid_player/issues/22) 已去重创建。最终只读 Git 检查为分支 `codex/tl-perf-01-stage1-20260903`，HEAD/upstream/remote 均 `32db9a0440f7a5ba237477dafdacb7399239a961`；fetch 与 remote query exit 0，98 项状态（40 modified、58 untracked groups）、staged 0、diff-check 0；527 项保护快照无差异，未知目录未遍历。未执行 git add/commit/push。
- Windows 来源诊断上一轮只读快照记录分支 `codex/tl-perf-01-stage1-20260903`、HEAD/upstream `32db9a0440f7a5ba237477dafdacb7399239a961`、fetch exit 0、98 项状态/0 staged；当时 7 项源码与 Freeze 输入哈希均未变。`r0-restart-manager-capability-01` 确认自建 child 的真实 PID 与 Start/Register/GetList 分配、End 释放及正常退出；`r0-restart-manager-observed-01` 的唯一 C# `MoveFileExW(REPLACE_EXISTING)` 观测第 122 次首次返回 false（前 121 次成功），下一语句读到缓存 Win32 错误 5，NTSTATUS 未观测。失败前两次采样、失败后一次 Restart Manager 查询均 code 0/count 0；一次采样跨越失败时刻，采样线程已 join、End 为 0。未定位因果 actor，也未靠重试或回退通过。结果与输入绑定分别见 `tmp/data/delivery-20261018/recovery-startup/r0-restart-manager-capability-01/result.json`、`r0-restart-manager-observed-01/result.json`、`windows-denial-source-01/baseline.json` 与 `source-inputs-start.json`；这批原始证据未复制到正式归档。
- 第一次 UAC child exit 1，未进入 wrapper，原 stderr 未保留；`tmp/data/delivery-20261018/recovery-startup/windows-helper-launch-binding-01/result.json` 记录缺少 `-Mode` 的 negative control 以未知参数 exit 1，显式 `-Mode` positive control 为 17 PASS。经 dry-run 和审核修正入口后，第二次 UAC entry/child 均 exit 0，但 `tmp/data/delivery-20261018/recovery-startup/windows-kernel-file-realtime-helper-01/run-capture-078494e127844ad49a605d7ebe3719fd/result.json` 为 `INCOMPLETE / ACTUAL_BUFFER_OR_FILEMODE_BOUND`：Phase=SETUP、Armed=false、ProbeOperations=0；ETW StartTrace 后 StopResult=0、StopAttempts=1，未做原子 probe、无 Rows。旧 STOP_ON_HYBRID_SHUTDOWN 默认额外位不是文件输出；离线工具已改为显式请求 `0x10400100` 且仍严格等值，没有再次 capture。
- 修正后的 `KernelFileTrace.cs` SHA-256 为 `A9BE258373688D3F4A02F41881C72418EF445551524F2E3A0D9E8127004877A3`。Sol6.1 medium 离线验证 42 项与 17 项 metadata 均 PASS；Sol6.1 xhigh v2 复核为 `PASS_OFFLINE_READINESS_ONLY` / 0C / 0R，报告 SHA-256 `C69859E3278A034FDD807D4A06F4C0CA745A66517FF094AC9EA5E9885D640E40`。工具准备不是实时采集、应用修复或软件 PASS。最终 Windows helper 状态与当前暂停范围见 `tmp/data/delivery-20261018/recovery-startup/windows-kernel-file-realtime-helper-01/mode-guard-fix-01/tool-state-paused-20261018-01.json`。
- Windows 系统级调查已止步于上述结果；项目交付没有暂停。独立 xhigh 裁定项目验证门不限定 Windows-only，也没有 ext4 硬门；Linux JVM-on-9p/NTFS 的同源码、同完整测试可提供该 Host 的证据，但不能证明 Windows 已修复、物理隔离或 Android 验收。WSL 17/25、Linux SDK 35/36 与 Gradle 9.3.1 可用。环境映射计划 V2 `docs/superpowers/plans/2026-10-18-jvm-host-environment-mapping-plan.md`（SHA-256 `064ABD27393ADE988FB7BC5024045D507464F88CB9FD1A682D476DCEE58049DD`）已按 `C5-JVM-HOST-MAP-20261018-32db9a04-V1` 冻结；Sol6.1 xhigh 对 V1 计划级审核为 `PASS_PLAN_ONLY` / 0C / 0R，Local C4 为 `IMPLEMENTABLE_ENVIRONMENT_MAPPING_ONLY`。输入与产品范围不变；Linux 依赖和同源快照准备、Linux JVM 测试仍未运行，不能替代 Windows 修复或 Android 验收。
- 当前 GATED_CANDIDATE_SHA=NOT_CREATED，RC/Final 未完成。新增精简证据、输入哈希绑定、ACL 与 Git 只读摘要见 [Recovery IO Blocker manifest](provenance/delivery-20261018/recovery-io-blocker-01/manifest.json) 和 [摘要](provenance/delivery-20261018/recovery-io-blocker-01/blocker-summary.json)；此前计划审核交接和 full-01 原件分别见 [Recovery Freeze manifest](provenance/delivery-20261018/recovery-freeze-01/manifest.json) 与 [Recovery Validation manifest](provenance/delivery-20261018/recovery-validation-01/manifest.json)。

## 产品目标

在 Redroid x86_64 上提供播放器、SMB 文件管理和剪辑式固定中线时间线；重点是 4K SMB 播放稳定、时间线拖动实时预览和双指缩放流畅。

## 历史交付状态（2026-10-15）

- 最新执行事实（V283）：Astra 对 8 个生产文件与 9 个测试文件的 typed wiring 静态审核为 0 Critical/Required；两项新 fixture 路径规范化 Required 已修复并经独审关闭。SmbRepositoryArchiveTest 当前 SHA-256=D21E26B9A8DE974BC8CF20E1D465F7D7318066462D508773D8E9E67E6382584D，FileOperationManagerArchiveTest 为 25648C2221DB09B1E9ABB54C2933F356620C83844E0438487769E1B2DC4DC5AF；19 个本次输入哈希与 run 锁一致。静态审核不等于测试或 runtime PASS。
- 10/14 旧 typed JVM run 原 metadata 状态为 RUNNING，日志停在 generateDefaultQaRFile；2026-10-15 恢复核验定为 UNKNOWN_INTERRUPTED。检查时无 Java/Gradle 测试进程，51 份现存 XML 均早于该 run 起点；原日志、metadata 与 XML 保留且不补 PASS。恢复证据见 tmp/data/delivery-20261013/s2/resume-20261015-typed-jvm-recovery-01.json。
- 当前重跑 prefix 为 resume-20261015-typed-jvm-target-01，exec=55120；run metadata 的状态为 RUNNING，19 个输入哈希均匹配，启动资源为 physical 6688596 KiB、virtual 11895552 KiB，超过 2500000/4000000 KiB 门槛。Gradle 日志尚无终态，当前没有新测试结论。先前资源不足形成的 NOT_RUN_RESOURCE_GATE 仅为历史状态，当前资源门已恢复。当前 metadata、日志与旧 run 区分保留在 tmp/data/delivery-20261013/s2/resume-20261015-typed-jvm-target-01-*。
- .gitattributes、SMB Host runner 与 build variants 三项已有实现 WIP 尚未验证；Astra 对这部分仍在审核中，不预填 PASS。Native target、related、56 Native 与 full Host 均仍为 NOT_RUN。
- JNI 38 参数真实 runtime 证据仍缺；正式计划待补入精确的 1 个 androidTest 路径，该路径尚未实施或冻结。本轮不修改正式计划。
- Native resource 的 55 项 GREEN 仅关闭 Native target/resource 窄门；related Host、JNI typed runtime、F-01 与 S2 总门仍未关闭。
- 当前工作树不是候选；C5 Freeze、范围 X 与正式计划 V10 不变。GATED_CANDIDATE_SHA 未创建，RC/Final 未完成；旧 5555 Debug 包仅属历史手测证据，播放控制区需求仍 DEFERRED。本轮只更新事实源文档；未改实现、测试或正式计划，未操作设备，未 commit/push。
- 5555 的旧 Universal Debug 包此前按本次授权安装成功，未启动，仍非整改候选。清理前核对 installed base SHA 与包 SHA 相同后，只移除本任务两个目录中的 2 个 probe 和 1 个 APK 暂存副本，两个空目录 `rmdir` 成功；旧 `c1aeaf...` 目录与本地 APK/日志/证据保留。清理证据见 `tmp/data/delivery-20261014/device-5555-cleanup/cleanup-5139ce5473cd485b9d1dd7287042582a/cleanup-evidence.json`。
- 5556 两条只读路由 `100.66.1.2:5556` 和 `100.89.227.112:5556` 的设备身份及 base APK 哈希一致。单次轻量读取合计耗时分别 1,668 ms 与 3,534 ms；样本不能证明稳定传输带宽。完整只读记录见 `tmp/data/delivery-20261014/device-5556-readonly/routes-7c8407f686aa4a4480be53b77b7891b4/readonly-route-comparison.json`，未安装、启动应用、写 NAS 或修改 SMB 配置。
- 当前工作树仍不是候选；Native 最小修复正在推进，Bridge/JNI 完整行为链与后续验证未完成，C5 Freeze、范围 X 与正式计划 V10 不变。F-01/S2 未关闭，Gated Candidate 未创建，RC/Final 未完成；本次文档同步未改源码、测试或计划，也未执行 Git 写操作。

- 历史执行事实（V273）：capture/NUL Host 窄门通过且 Astra 终审已接纳；目标设备仍未验收。5555 本次获准安装但在普通 push 后设备 SHA 不匹配，未执行安装，唯一暂存目录保留；只对本次安装解除硬停，没有扩展其他写权限。S2、Gated Candidate、RC 与 Final 均未通过/完成，证据见 `tmp/data/delivery-20261013/resume-02/implementation-preflight.md` 和 `tmp/data/delivery-20261013/device-5555-install/install-result.json`。
- 历史执行事实（V272）：旧 capture 接口 GREEN 不代表当前 F-01；NUL 修订已有静态 Required 关闭，但 GREEN 与相关回归因物理内存门槛未运行。5554 仍为 `DEVICE_STEP_PENDING_RECOVERY`，安装未改变设备原包，唯一传输目录内容哈希未知且目标当前不可达；5556 未操作。capture 已实现但未有新 GREEN，typed extract/JNI 未形成部署候选。恢复后完整证据见 `tmp/data/delivery-20261013/resume-02/implementation-preflight.md` 和 `tmp/data/delivery-20261013/device-5554/device-recovery-result.json`。
- C5 交付整改 Freeze 基线为 `codex/tl-perf-01-stage1-20260903`，当时 HEAD 与 upstream 同为 `32db9a0440f7a5ba237477dafdacb7399239a961`。V252 的 `40c5113` 是 2026-09-03 的 Timeline Stage 1R1 历史修复提交，不是本次 Freeze 基线。
- 本次整改已冻结 C5 `C5-DELIVERY-REMEDIATION-20261011-32db9a04-V1` 与范围 X `X-DELIVERY-REMEDIATION-20261011-32db9a04-V1`。C2 Web A 为 `APPROVED`、C3 Web B 原裁决为 `CHANGES_REQUIRED`、Local C4 为 `IMPLEMENTABLE`；C2/C3 时点的普通 Chat、Project 与 Pro 预检已通过。C9 复查须在 push 后按届时最新 Pro 重新核验，不能用早期预检代替。当前 C6 五个 Issue 均 OPEN：F-02 [#17](https://github.com/YAQINHUANG/redroid_player/issues/17)、F-01 [#18](https://github.com/YAQINHUANG/redroid_player/issues/18)、F-03 [#19](https://github.com/YAQINHUANG/redroid_player/issues/19)、T-01 [#20](https://github.com/YAQINHUANG/redroid_player/issues/20)、T-02 [#21](https://github.com/YAQINHUANG/redroid_player/issues/21)。正式范围、所有权与门槛见[交付整改计划](superpowers/plans/2026-10-11-delivery-remediation-plan.md)和[设计审核记录](superpowers/reviews/2026-10-11-delivery-remediation-design-review.md)。
- C7/S1 Manager 接收边界的 RED-01 于 2026-10-11 11:15:29（UTC+8）完成：`FileOperationManagerArchiveTest` 共 8 tests、2 failures、0 errors、0 skipped，exit 1。两个“已接收任务的等待者取消后，排队密码仍保留至任务完成”用例分别在 `FileOperationManagerArchiveTest.kt:222` 和 `:276` 失败，显示接收后取消等待会提前清理排队密码；RED 源码快照 SHA-256=`756F2E1BC158D77AC1D457E40DF75230B84296CB844961EFD6F948BFF1A94ECF`。随后 GREEN-01 于 `2026-10-11T03:24:21.6908887Z` 完成：`:app:testDefaultQaUnitTest` 的目标测试类为 12 tests、0 failures、0 errors、0 skipped，exit 0，`BUILD SUCCESSFUL in 3m 35s`。GREEN 源码快照 SHA-256 为 main=`6B0598ACB7C9A71083A07BB878E10BC02F79052B58369A6DD246A97FC5BE3942`、test=`D80CB85A352E8B603EB3DAB051EFCB57AD395DB8342D428B1D172DE0C7DE29B5`。RED/GREEN 证据见 `tmp/data/delivery-20261011/s1/` 对应 metadata、XML 和日志。该 GREEN 只覆盖目标测试类。
- 2026-10-13 S1 本地门已通过：目标类 `FileOperationManagerArchiveTest` 为 13 tests、0 failures、0 errors、0 skipped；四个相关类合计 83 tests、0 failures、0 errors、0 skipped。两轮均 exit 0，绑定 main SHA-256=`EABE942CE20E5F2AC0F339B13E79205E191A5BD4B01EFF8629D13FC1DB2C9DB1`、test SHA-256=`0DD41137C4759BA084FA2ECEFD5B882F0CF132DAB7C5739F50A751C9AD418432`。Astra 增量独立终审摘要确认先前两项 Required 已关闭且无新增 Required：相同 ID/相同 payload 重复提交不重复入队或通知；压缩密码清理断言等待实际完成屏障。此处是主编排转述摘要，不是原始审查报告。恢复后 S1 结果和源码哈希未变。S2 transaction 子块 Host GREEN 已通过；`ArchiveExtractionPlannerTest` 单类 6 tests、0 failures、0 errors、0 skipped，相关归档单测 11 类合计 38 tests、0 failures、0 errors、0 skipped，均 exit 0，绑定 main SHA-256=`155777301BE3A12D903574160260D3DD21BF02336473C8843F1D97D613C3B4AE`、test SHA-256=`122122C74795B79E981C1DBEFED4E0CB8BA257864F2A4F549F487F1A2EACC791`。这只证明 transaction 子块及本次 Planner/相关 Kotlin 测试快照，不代表 F-01 或 S2 整体通过；真实解压 Fragment 四例目标集在 `green-fragment-02` 取得局部 GREEN：exit 0、4 tests/0 failures/0 errors/0 skipped，production SHA-256=`F5AD51BFA9E632FCA4A975808FA881ABD46684C641A8F3543076DE9AEAFFAA6E`、test SHA-256=`040DA201F918C8CD44109469C759CD9A1718C659FCB34B5CE93F36A9E7A7C55C`。前一轮 `green-fragment-01` 为 4/3 failures：冲突标题例通过，其余三例因 fixture 缺失默认 `statResult=null`、`lastError=null`，被 fail-closed 作为 UNKNOWN 拒绝；测试 fixture 显式设为 `statResult={errorCode:3}` 后生产哈希保持不变。此结果仅覆盖四例目标集。Astra 最新增量静态复核转述确认三项 UI Required 和后续两项增量检查均已静态闭合，Local 接纳解压 Fragment UI 子块门闭合。`green-fragment-03`、`green-fragment-04` 和 `green-fragment-05` 均为 17 tests、0 failures、0 errors、0 skipped，exit 0；其中 GREEN-05 绑定 production SHA-256=`77B12AB7A6280BD8FB195C500ED1FBCB852DEA775B8B02BE589CBF58C1F94D93`、test SHA-256=`F8D9A26E9929BC1B7245987207C1E0CA8437379327BE2510A3DE5DF5D7773A8C`。`related-fragment-01` 为 37 classes/160 tests/1 failure，唯一失败来自 `FileBrowserRefreshWiringTest` 的源码形状断言，要求 `loadCurrentDir` 直接调用 invalidate；恢复等价的两行后，`related-fragment-02` 以相同 test SHA 与 GREEN-05 production SHA 完成 37 classes/160 tests/0 failures/0 errors/0 skipped，exit 0。以上关闭的是解压 UI 子块当前行为门，不包含完整身份链；身份链尚未实施，F-01/S2 整体仍未通过。设备 V6 的三个 PowerShell 脚本已完成窄修，但证据内容/hash 竞态 Required 的 RED-01 已复现，Writer 最小修复后的独立 GREEN-01 离线验证已通过，Astra 最终复审确认无剩余 Required，Local 接纳脚本子块门。检查包括三脚本 AST、SelfTest、fake ADB 离线场景和 missing-manifest；metadata 记录真实 ADB 调用 0、fake ADB 调用 12、race-provenance 文件不存在。该子块结果不代表 fault matrix 或设备验收通过；用户已授权的 5554 测试尚无设备 PASS。S3–S8 未开始，五个 Issue #17–#21 截至 10-13 最新核对仍 OPEN、无外部更新。证据见 `tmp/data/delivery-20261013/s1/s1-local-gate-and-review-summary.md`。这不代表全量 QA、Native/Host、设备验收、Candidate、RC、Final 或整体交付通过。
- 2026-10-13 S2 身份模型 payload fixture 窄子块：`red-identity-model-01` exit 1，18 tests、2 failures、0 errors、0 skipped；分别暴露缺少完整分卷身份快照仍被解析接受，以及旧 payload fixture 未保留跳过分卷路径。`green-identity-model-01` exit 0，7 类 50/0/0/0；Astra 对两项测试 Required 补充复审后，`green-identity-model-02` exit 0，7 类 51/0/0/0；`related-identity-model-01` exit 0，38 类 169/0/0/0。每次 GREEN/相关回归的 metadata 对 10 个冻结源码/测试路径均记录执行前后哈希一致。主编排转述 Astra 静态审查已关闭这两项测试 Required，Local 接纳身份模型窄子块门；该结果不表示 Native identity 链已实施或 F-01/S2 整体通过。证据见 `tmp/data/delivery-20261013/s2/{red,green,related}-identity-model-01-*`、`green-identity-model-02-*` 与对应 metadata/XML/log。
- 2026-10-13 S2 Native inspect 同句柄窄子块：`native-inspect-red-01` 编译 exit 0、运行 exit 134；`archive_inspect_test.cpp:369` 的 `test_seek_end_uses_open_object_after_path_replacement` 断言 `position == 2U` 失败，复现路径被替换后 `SeekEND` 未继续使用已打开对象。修复后的 `native-inspect-green-01` 编译与运行均 exit 0，ASAN/UBSAN 无诊断，GREEN 二进制 SHA-256=`24A252FC61A707F0980C9A8C4D1A0A203CCB5D01025F36B0B06C0CFB99AD4100`；4 个输入源码/头文件哈希前后相同。为该定向 `archive_inspect` 构建复用的 7zip 树有 1230 个文件、221 个已编译源，预检校验文件与编译器/归档工具版本通过。Astra 静态复审无 Required、Local 接纳的范围仅为 `SeekEND` 路径替换及随后读取 A 对象字节；`COMGetSize` 共用 helper 只有静态证据，没有换对象行为动态覆盖。fullvolume inspect 当前处 RED 准备阶段，JNI 全量分卷贯通、packed fallback 与 extract guard 未验证，F-01/S2 整体仍未通过。原始 metadata、日志、预检及 sevenzip 复用清单位于 `tmp/data/delivery-20261013/s2/native-inspect-{red,green}-01-*`。
- 用户将本次设备脚本入口由 `100.89.227.112:5554` 改为已配置 SMB 的 `100.89.227.112:5556`。新入口 `device-script-green-5556-01` 的三脚本 AST、SelfTest 和离线 fakeADB 验证均 exit 0；真实 ADB 调用 0、fakeADB 调用 12，4 个受测文件哈希前后相同。Astra 最终复审 PASS、无 Required，Local 接纳当前 5556 脚本子块；旧 V6/5554 验证仅保留原地址归属。`192.168.192.159:5556` 仍在 allowlist；若场景记录绑定的是 `100.89.227.112:5556`，其序列号不匹配会由 provenance 绑定检查拒绝，不是地址名单拒绝。新增拒绝地址只有旧 `100.89.227.112:5554`。此结果是离线脚本验证，不是设备验收。
- 主编排只读确认 `100.89.227.112:5556` 的 ADB connect/get-state 均 exit 0，设备报告 Redroid 13，已安装包 versionCode 为 8046。仅浏览两个既有 SMB 入口，各自打开一次均显示“身份验证失败”；未安装 APK、未清除或更改 SMB 配置、未写 NAS/用户数据、未读取密码。截图留在 `tmp/data/delivery-20261013/device-5556/`。主编排已请用户恢复其中一个配置并授权对可丢弃目录写入；原因尚未确定，不推断为账号或网络问题。当前没有该地址的 SMB 写入或应用场景 PASS。
- S2 初始 RED 准备快照（后续执行结果见 `tmp/data/delivery-20261011/execution-progress.md`）：测试文件 `app/src/test/cpp/archive_transaction_test.cpp` 当时 SHA-256=`8723B0880A946C88147FDD712F8BFF04544D71FCD9BD32534D58C3F38153FF80`，runner `app/src/test/cpp/run_archive_host_tests.sh` 当时 SHA-256=`B46BB8BBE20F9737C612C30A32136BD5E7E4257BB38758E27C6D5E827CCEC3B5`。主编排当时核对 C++ 文件为 480 行 LF、0 CRLF，shell 文件为 178 行 CRLF、0 LF，均无文件内混用；后续脚本行尾处理、S2 RED/GREEN 及 CodeGraph 状态以执行记录为准。恢复时主编排确认分支 `codex/tl-perf-01-stage1-20260903`、HEAD/upstream `32db9a0440f7a5ba237477dafdacb7399239a961`，`git fetch origin` exit 0，实时状态与 `tmp/data/delivery-20261013/pause-state.json` 一致。C5/C6 不变；Gated Candidate、RC、Final 尚未创建/完成。
- 2026-10-13 旧 WIP 归属复核补证：主编排核实 `docs/provenance/timeline-v2-stage0c/runs/20260825T132610Z` 的 31 个归档项已受 Git 跟踪；本地只读 SHA-256 复核确认四个根目录 `stage0c_*.py` 与该 run 的 `tool-sources/` 副本逐一相同。此前关于该 run 引用缺失的怀疑已被反证；本轮未执行历史脚本，未提升或改写其历史结果。详见同一 S1 归档摘要。
- Timeline V2 的 Stage 1 正式出口仍为 `BLOCKED`。V252 中 Stage 1R1 的实现、测试与 Debug 构建结果仅绑定 `40c5113` 历史提交和其时 Debug APK SHA-256 `21277156E77AAF72C9DCF5005D7326A03C62A69442DC7DF0AF5425E99D16D9CE`，不代表当前 HEAD，也不代表整个 Stage 1 已验收。Stage 2、3、4、5、6、9、10 均未完成；Stage 4 明确包含 identity、Repository 与 Lease。80–100 GB 长窗口和 HWC/Composer 逐帧验收继续 `DEFERRED / NOT_RUN`。
- V161 及更早的设备/构建记录属于各自日期的历史证据。V161 Candidate APK `E09A3E999ACEC1ABB49F2B7607B34762B01CF5737314C5A993256EA103B4F0D6` 仅绑定隔离视频入口读取与 `vaapi-copy` 证据；之前的 `7F0465C6A9EB73B0C2BCD4E0ED0DBA60C295946162B0BEF873D3C96A70FAB414` 只绑定无密码单卷压缩/解压。两者都不是当前 Gated Candidate、RC 或 Final；Debug、unsigned Release、历史 Candidate、Gated Candidate、RC 与 Final 不可互相替代。本次 `TARGET_SHA`、`GATED_CANDIDATE_SHA`、RC 和 Final 均 `NOT_CREATED`。
- SDK：V249 已记录 2026-09-03 修正当时的 `sdk.dir` 并完成当次 Debug assemble；旧 R0-6 不再是当前 SDK 阻断。当前预检只证明 Gradle 任务能够启动，不能据此声称测试或构建通过。PRD V13 是本次视频优先规范且属于既存 WIP，本轮不编辑；第 12 号设计按其规则执行。网页复查模型按用户本任务授权：push 后使用届时最新 Pro；GPT-6 Luna max 仅覆盖本任务，不改变全局默认。

## 历史项目基线与工件快照（V161；2026-08-06）

| 项目 | V161 时点事实 |
| --- | --- |
| 根仓业务交付提交 | RELEASE-DEVICE-QA-1 代码终审修复提交 `e539d06`；V1.9 三个本地提交见当时交付记录，均未 push。 |
| Android 源码位置 | `github/mpv-android/`，由根仓管理 |
| 旧时间线基线 | `github/mpv-android/.git.bak.nested` 中的 `76433a1`，其父链含 `b6b80cb` |
| 构建工件 | V161：Host runner 10/10；Gradle 28 个 XML / 163 tests / 0 failure / 0 error / 0 skipped；当时 QaSeam、Candidate、ReleaseCheck 退出码均为 0。下列 SHA 均为 2026-08-06 历史变体产物，不代表当前构建或正式 Release。QaSeam Native 三方 SHA-256 为 `F43FE25B85E77AAE2A681410C9112CCB90D88D36A147BDA6CC9BCD4E5B00A0B1`，app/test APK SHA-256 为 `6312F421D29C1626D88317617F7D3641E557B49A9EA5835A61309FD6E453E34F` / `96232E6DE67ADA34596DB1A74FF3FB28C9FD98D1B149D0FD79CC20926A73CEF1`；当时 Candidate Native 三方 SHA-256 为 `7AFF3341534B6BB118C0816A0267C99D2D54CB2E89D2FAA4DC77C1362DE1D7D9`，Candidate universal APK SHA-256 为 `E09A3E999ACEC1ABB49F2B7607B34762B01CF5737314C5A993256EA103B4F0D6`；ReleaseCheck Native 三方 SHA-256 为 `CD06D197FEA3148B9E3B2C7117287B023790B004060032974BFAB7314450961F`，universal APK SHA-256 为 `3D1E5396B439005BCE6F3C9936B46321ED9448130AFBAFB9F997097171744888`，x86_64 split APK SHA-256 为 `4F76B839DB42FD9AF75B30F0D56B88C9E3AA911DED222A4B7C9D5C972F622E28`。Candidate/ReleaseCheck 无 seam，QaSeam 明确含 seam；这些标签是当时构建变体名，不代表 Gated Candidate、RC 或 Final。 |
| 参考机 | 当时指定的 `192.168.192.159:5555` 只读规则；此表不报告当前设备状态。 |
| 设备与旧 APK 证据 | 以下均是 2026-08-06 快照。V161 Candidate `E09A3E999ACEC1ABB49F2B7607B34762B01CF5737314C5A993256EA103B4F0D6` 的本轮证据仅限隔离视频入口读取与 `vaapi-copy`；最终界面回到 `FileBrowserActivity`，不构成完整播放器通过。隔离目录 `v19_20260806_0131` 的无密码单卷压缩/解压“已完成/100%”证据绑定此前 Candidate `7F0465C6A9EB73B0C2BCD4E0ED0DBA60C295946162B0BEF873D3C96A70FAB414`，不能转移给 E09A。密码、分卷、TXT 夹具未证明通过。该历史状态当时保留在 `app/build/archive-variants/device-state/` 的两个快照中；旧安装记录与配置结论不代表当前设备状态。 |
| UI 参考 | 当时使用 `docs/design/ui-prototype-v3.html`；不作为当前版本门禁。 |

## Issues #1-#8 历史验收分层（V183–V184；2026-08-17—2026-08-18）

| 层级 | V183–V184 时点结论 | 说明 |
| --- | --- | --- |
| 本地整改 | `LOCAL_REMEDIATION_CODE_GREEN`（V183–V184 历史快照） | #1–#8 的 Kotlin、Native、Host 和 Android 定向门禁按当时工作树已通过；#5/#7 的 Host 测试是真实 Native/Host 行为测试，不以 source-string test 代替。 |
| Redroid 目标运行时 | `REDROID_RUNTIME_PASS`（V183–V184 历史快照） | V183 重新分层后，V184 记录的 `10.144.144.1:5556` 为 Redroid Android 13 x86_64；Candidate APK SHA-256 为 `57051155269DA5A60958CDCF37FB0444958267597026228ABEC335A78FE7AAC0`，安装后的设备包哈希精确匹配，Home 启动和只读 SMB 打开/播放启动均有该次证据。此事实不代表当前设备、APK 或交付状态。 |
| #6/#7 人工双指 | `MANUAL_GESTURE_NOT_RUN`（V183–V184 历史快照） | 冻结 Issue 仍要求人工双指并审计 Pinch 时间窗；ADB 注入不能替代。该项是独立的人工运行时证据，不等于要求非 Redroid 实体 Android。 |
| 非 Redroid 实体 Android | `NOT_APPLICABLE`（V183 历史裁决） | 产品目标为 Redroid x86_64；实体 Android 只在声明跨硬件兼容性时另行验收，不是 Issues #1–#8 整改前置条件。 |

## V161 时已确认完成、仍需保持回归的项目（历史快照）

- V161 时 mpv-android 作为播放器底座，SMB 访问和 4K 媒体播放路径已存在于当时源码。
- 时间线核心类、测试、`MPVActivity` 接线和 `player.xml` 均未在仓库迁移中丢失。
- V161 时的时间线 Scrub 使用 `absolute+exact`，并由 `MPV_EVENT_PLAYBACK_RESTART` 处理预览 in-flight 完成。
- V161 时普通播放页面存在稀疏时间刻度，详情时间线为底部面板。

## 历史验收/阻断记录（逐项日期/版本；后续状态见项目时间线）

| 编号 | 级别 | 事实 | 退出条件 |
| --- | --- | --- | --- |
| R0-1 | Closed（本轮 P5 已实机通过） | 5556 真实 4K SMB 的 3×/4×实际推进、硬解、高倍速策略、播放中零 headless 抽帧、暂停补图、Scrub、HUD 与 8 组真实双指均已复测。 | 维持回归；不得以 ADB 单指替代未来手势验收。 |
| R0-TIMELINE-PERF-4X | Closed（80–100 GB 长窗口延期） | V105 的 P1–P4/P6/P7 当前 5556 证据加 V107 的 8 组播放态物理双指：每组 pause→restore，窗口内 seek/截图/解码/headless/SMB I/O 均为 0；手势帧仅详情条重绘、松手单次刷新由回归覆盖。 | 30 分钟、80–100 GB 4K Remux 按用户指示延期，仍是产品长期性能债，不能反向写作已通过。 |
| R0-2 | **手感维度 Closed（用户验收）** | V23 曾验收 deltaSpan；计划改速度线性模型后重开；**2026-07-20 用户确认 5556 双指缩放可用**（含灵敏/死区补丁后）。 | 保持速度模型 + 自管 span 回归；生产热路径不得再依赖 deltaSpan。Task C logcat 证据仍可选补采。 |
| R0-3 | Closed | 生产代码已删除 `MainGrabThumbnailProvider`；`app/src/main` 无命中；classpath 回归测试通过。 | 保持回归：不得再引入 keyframes+grabThumbnail 时间线预览路径。 |
| R0-4 | Closed | 设计/计划已与代码对齐：Scrub 为 `absolute+exact`；拖动预览为 `DisabledPreviewProvider` + 主 Surface；仅暂停后的无头缩略图缓存使用 `absolute+keyframes`，不改变 Scrub 精确定位。 | 后续改 seek/Provider 时须同步修订历史；不得把 keyframe 缓存路径用于主 Surface Scrub。 |
| R0-5 | Closed（评估） | 浏览 A + 播放器壳 B + 设置/诊断 C 已齐；无新增 UI 屏债（V33 评估）。 | 保持 Token/主题回归；新屏另开切片。 |
| R0-THUMB-FILL | Closed（80–100 GB 长窗口延期） | 已完成暂停 cache-only 首帧、精确帧逐槽发布、双指按实际媒体时间近邻显示、160×90 输出合同和 JNI 直写 RGBA Bitmap；最终 APK 已仅以 `install -r` 安装到 5556，设备包哈希与本地一致，SMB 双根配置哈希未变。真实 4K SMB 暂停填槽、Scrub、3×/4×受控播放和播放中零 headless 抽帧均有证据；45 GB 4K SMB 上 3 组真实物理双指日志确认播放中暂停、零副作用、单次释放恢复。 | 维持回归；80–100 GB 长窗口按用户指示延期，颜色/方向和资源专项作为非阻断专项证据保留，不反向写作长窗口已通过。 |
| R0-6 | 当时为 Low；V249 已记录关闭 | V161 之前的 `local.properties` `sdk.dir` 路径问题由 V249 在 2026-09-03 修正并完成当次 Debug assemble；本轮预检进入 Gradle 任务不代表后续构建/测试通过。 | 如未来重新出现 SDK 定位错误，再按新鲜证据处理；不得把该历史项当作当前阻断。 |
| R0-7 | **Closed（用户确认轮换）** | 含密 `test_smb2*.c` 已删且从未入库；安全审查完成；用户确认密码已更换（含再次确认新 SMB 密码已更改）。libsmb2 `.gitignore` 已 commit=`de22679`（**未 push**）。 | 保持禁令：不得再提交含密测试文件；勿 push libsmb2 除非明确要求。 |
| V1.7-A | **PASS-WARN（主要实机门禁通过；低频失败边界已接受）** | 本地历史、100 条上限、5 秒检查点、代次隔离、续播策略、删除状态机和浏览器刷新接线已实现。V119 修复删除目标漂移、删除期间输入/排队 seek 穿透、主线程无界等待、自然 EOF 完成写丢失、媒体/历史提交分离、多 DAO 实例锁和迟到 `END_FILE` 绕过准备门禁等问题；V121 追加关闭晚到冻结帧抓取、恢复后历史抑制、删除后旧检查点回写、A/B 恢复交叉和恢复期间 Shutdown 五项 P1；V123 修复复制/移动终态目录刷新、文件夹手动刷新入口和搜索框宽度，V124 用户实体触控复验无问题，独立复审无 P0/P1。全量 674 tests、Native 与 APK 构建通过，最终包已在 5556 覆盖安装并复核 SMB 双根保留。 | 外部删除/失败或停止超时场景存在用户已知的轻微低频异常，作为非阻断残余风险保留；后续如提升可靠性再单独修复，不宣称该边界完全 PASS。多设备、云端同步和 HEADLESS 性能保持 Deferred。 |
| BROWSER-VIDEO-THUMB | **Closed（V131 已提交）** | 文件夹浏览列表已接入只读 SMB 异步抽帧、160×90 输出、字节限制 LRU、过期回调隔离和 headless 生命周期释放；V131 补充阻止旧代次抽帧污染缓存，并保证跨线程取消可见初始化状态。5556 `transfer_test` 真实缩略图历史证据保持有效。 | 维持目录过滤、滚动、回收和播放入口回归；80–100 GB 长窗口不属于本切片，按用户指示延期。 |
| BROWSER-ENTRY-METADATA | **Closed（V131 已提交）** | 文件夹显示直接子项数量和更新时间，文件显示大小和更新时间；V131 补充阻止旧代次计数污染缓存，并以目录加载代次闸门拒绝刷新、下钻或返回期间晚到的旧列表。5556 连续刷新与切换回归显示正确目录及 `0/1/2/4/6 项` 等实际元信息。 | 维持目录刷新、搜索/仅视频过滤、滚动回收和 SMB 失败占位回归；不递归统计，不把该功能扩展为目录总大小或播放器性能门禁。 |
| TECH-DEBT-B | **代码门禁 Closed；发布阶段 PASS-WARN（允许进入下一阶段）** | SMB browse 错误码改为 rc/errno/NT 状态稳定映射，list/stat 错误码在单次 JNI 调用内返回；复合 stat/rename/mkdir/unlink/rmdir 改为调用栈持有的 raw PDU 状态，根写操作双层拒绝；`ActivityUiGate`、命令销毁 token、媒体代次复核、删除 UI 延迟、异步收藏生命周期、目录动作代次、跨 DAO 锁和旧 NT 状态清理已接入。V134 对 Activity/时间线/删除顺序/SMB 映射、Unicode、动态 JSON 和并发追加失败回归并关闭代码问题；用户人工反馈 stat/异步收藏/真实长按正常。 | 自动门禁、Native、APK SHA、5556 核心 ADB 和用户人工 Required 项通过；PiP/多窗口按用户决策暂不纳入本阶段门禁，状态为 `NOT_RUN` 而非 PASS；删除为 `NOT_RUN_EXTERNAL`，不阻塞进入下一阶段。 |
| V1.8-SMB-EXTRACT-1 | **代码门禁通过；外部验收 Required** | Kotlin 分卷/路径/manifest/大小安全合约、密码清零、队列/UI、完整 7-Zip 26.02 静态闭包、SMB 随机读/分卷回调、密码/CRC、实际写入限额、取消/进度和 `.tmp/.bak` 原子事务已接通；Host/NDK/Gradle 门禁通过。 | 在 `192.168.192.159:5556` 使用既有 SMB 配置和隔离目录完成 ZIP、7z、RAR 单卷/分卷、密码、缺卷、CRC、危险路径、冲突、取消、断网、超时、覆盖、生命周期及残留矩阵；完成前保持 `CODE_COMPLETE_HOST_PASS / NOT_RUN_EXTERNAL`，不得宣称 Closed。 |
| V1.9-SMB-COMPRESS/TEXT | **代码门禁通过；5556 部分验证，Required 仍 BLOCKED** | 三个切片已按顺序实现：可信 registry/HMAC、独立锁、目录 handle chain、同 handle/no-replace 事务、SecureWindowLease、当前目录 7z 单卷/分卷/密码、TXT 严格编码/分块只读/Native 冲突保存和浏览器回传；本轮补上 `smb_add_root` 根配置代次与锁边界修复。Host、Gradle、NDK、QA/Candidate/ReleaseCheck、三方哈希和敏感信息扫描通过；隔离目录无密码单卷压缩/解压 UI 证据绑定此前 Candidate `7F0465…`，本轮 `E09A3…` 仅取得隔离视频入口读取与 VAAPI 日志证据。 | 100 MiB 分卷提交前卡在目录身份阶段未入队；密码最终 Candidate、>4 GiB、取消/断网/覆盖/恢复、TXT 编码/IME/冲突/进程死亡/secure-window、完整播放器并行、第二客户端和 NO_SPACE 仍需安全夹具或保持 `BLOCKED`，不得升级为 `DEVICE_PASS`。 |
| PLAYLIST-DELETE-HOTFIX | **V164（2026-08-10）代码门禁通过；V165（2026-08-10）`DEVICE_PASS_ADB_CLOSED_LOOP`** | V164 记录全量 Gradle 181 个 XML / 1106 tests 全绿并构建 Debug APK；V165 记录在 5556 隔离 SMB 目录完成点击中间项精确播放、删除中间项续播、删除末项返回目录及多选删除闭环。该历史 ADB 验收不替代人工触控，也不代表当前 HEAD。 | V164 时设备仍 `offline`；V165 后已按 ADB 闭环记录完成，不再沿用 V164 的阻断状态。 |

## V161 阶段与下一切片（历史快照；非当前项目状态）

外环 5 `RELEASE-DEVICE-QA-1` 在该历史快照中的状态为 `PASS-WARN`。V1.9 三个切片当时已按顺序完成代码门禁，
共享安全、压缩和 TXT 均达到 `CODE_COMPLETE_HOST_PASS`。隔离目录无密码单卷压缩与解压证据只绑定此前的 Candidate APK
`7F0465…`；V161 Candidate APK `E09A3…` 仅绑定隔离视频入口读取与 VA-API 日志，不包含压缩/解压证据。设备状态仍是部分验证而非 `DEVICE_PASS`。

并行的 V1.8 浏览器导航切片已完成 Host 代码门禁，状态为
`CODE_COMPLETE_HOST_PASS / NOT_RUN_DEVICE`；本轮播放队列与删除热修进一步达到
`CODE_COMPLETE_HOST_PASS / DEVICE_BLOCKED`，待 5556 恢复在线后补齐隔离 SMB 闭环。具体实施、测试和对抗审查见
`docs/superpowers/plans/2026-08-05-browser-navigation-playlist-file-icons.md`、
`docs/superpowers/plans/2026-08-05-browser-navigation-playlist-file-icons-test-plan.md` 和
`docs/superpowers/reviews/2026-08-05-browser-navigation-playlist-file-icons-adversarial-review.md`。

V1.9 原地 7z 压缩与 TXT 查看/编辑已按 V19 规格、压缩 V15 和 TXT V11 完成实现，状态为
`CODE_COMPLETE_HOST_PASS / DEVICE_BLOCKED`。实施顺序已完成：共享安全前置
`V1.9-SMB-SAFETY-1`、压缩 `V1.9-SMB-COMPRESS-1`、文本 `V1.9-SMB-TEXT-EDIT-1`；入口见
`docs/superpowers/specs/2026-08-05-smb-7z-compress-text-editor-design.md`、
`docs/superpowers/plans/2026-08-05-smb-7z-compress-test-plan.md`、
`docs/superpowers/plans/2026-08-05-smb-text-editor-test-plan.md` 和
`docs/superpowers/reviews/2026-08-05-smb-7z-compress-text-editor-design-review.md`。

V161 本轮仅操作 `192.168.192.159:5556`，未触碰 5555，未清理或重建 SMB 配置；当时 V1.9 Candidate APK 仅以
`install -r -t` 安装。V1.7-A、R0-7、V2、
V1.5-ACCEPTANCE-2、R0-TIMELINE-PERF-4X 和既有取消/断网/超时/覆盖回滚/tmp/bak 证据保持原事实，
多设备同步、云端同步和 80–100 GB 4K Remux 长窗口继续 Deferred。

**用户决策（2026-07-23）**：A 类验收不再追加，V2 可标 Closed（用户接受）。

**HEADLESS 性能闭环核心状态为 Closed（80–100 GB 长窗口延期）：R0-THUMB-FILL 的
本地交互、输出尺寸、JNI 分配、逐槽发布、真实 4K SMB 暂停填槽、Scrub、3×/4×播放、
播放中零 headless 抽帧和最终 APK 真实物理双指零副作用均已完成。颜色/方向和资源
专项证据保留为非阻断专项边界；多设备同步和云端同步继续最低优先级 Deferred；
M10/M11 仍为 PASS-WARN。**

V1.6 已于 `333b353` Closed。V1.5-ACCEPTANCE-2 的历史 NAS/4K 矩阵与
R0-TIMELINE-PERF-4X 的 5556 证据保持有效，不以新阶段烟测替代。

下一动作：

1. 仅在具备安全隔离目录、第二 SMB 客户端、可控故障夹具和用户授权后，使用 Candidate 在
   `192.168.192.159:5556` 执行剩余 V1.9 实机矩阵；禁止操作 5555、uninstall、`pm clear` 或重建根配置。
2. 绑定 Candidate APK/Native 哈希验证单卷、分卷、密码、>4 GiB、解压 SHA、覆盖/恢复、TXT 编码、IME、
   冲突、进程死亡和 secure-window；没有安全条件的场景继续标 `BLOCKED`。
3. 实机门禁完成后再把对抗审核和正式进度更新为 `DEVICE_PASS` 或记录精确失败项；当前不得输出设备通过。
4. V1.9 设备门禁关闭后再恢复发布合规阶段；PiP/多窗口、多设备、云同步和 80–100 GB 长窗口保持既定边界。

### 下一切片候选

| 候选 | 范围 | 用户感知 | 主工作流 |
| --- | --- | --- | --- |
| V1.8-SMB-EXTRACT-1 | SMB 当前文件夹内的 ZIP/7z/RAR 单卷和分卷解压、密码、取消、覆盖回滚与残留提示 | **代码门禁通过，等待 5556/NAS 外部验收** | feature-addition + security-and-hardening |
| RELEASE-PACKAGE-COMPLIANCE-1 | 第三方许可证/NOTICE、源码提供清单、版本/ABI/签名边界与可重复构建记录 | **推荐下一阶段（待用户确认）** | feature-addition + source-driven-development |
| V2-PLAYLIST-EDIT-1 | 在现有 `PlaylistDialog` 上增加删除与拖动重排，保持媒体代次和历史提交语义 | 中（用户可见功能） | feature-addition |
| V1.7 播放历史增强 | 播放进度云端同步+多设备续播（PRD §V1.7） | Deferred（按用户要求最低优先级） | feature-addition |
| 80–100 GB 长窗口专项 | 超大 4K Remux 长播与 Seek | Deferred（按用户要求延期） | performance-optimization |

**V161 时的阶段状态**：`V1.9-SMB-COMPRESS/TEXT`，当时为 `CODE_COMPLETE_HOST_PASS / DEVICE_PARTIAL_BLOCKED`。此前
Candidate APK `7F0465…` 绑定并完成隔离目录无密码单卷压缩/解压；V161 Candidate APK `E09A3…` 仅绑定隔离视频入口读取与 VA-API 日志。分卷提交前未入队，密码、>4 GiB、TXT
真实 SMB 和故障注入仍未完成，不能标 `DEVICE_PASS`。当时 Debug APK 不构成正式可分发发布包；
`versionName` 仍为 `2026-04-25-release`，签名和可重复构建记录另有发布阶段门禁。PiP/多窗口、多设备、
云端同步和长窗口保持 Deferred，删除失败低频残余风险不在未授权情况下扩展。

## 证据与审计

- **V142 V1.8 SMB 分卷归档解压执行与对抗审查（2026-08-05）**：完成归档模型、分卷解析、路径/manifest/大小限制、密码清零、队列/UI、SMB 随机读、分块写和 `.tmp/.bak` 事务；固定 7-Zip 26.02 来源、许可证和源码清单随仓库保留。全量 Gradle 为 124 个 XML / 824 tests / 0 failure / 0 error / 0 skipped；`archive_smb_io_test`、`archive_transaction_test`、`archive_inspect_test` 均以 `-std=c++11 -Wall -Wextra -Werror -pthread` 通过；隔离 WSL2 NDK r29 x86_64 与 Debug APK 组装通过，APK 内含 `assets/licenses/7zip-license.txt`。独立审查确认 `main.cpp` 的 inspect/extract 仍固定返回 `ARCHIVE_EXTRACT_BACKEND_UNAVAILABLE (104)`，`Android.sources.mk` 只完成 4 个 handler/register smoke，完整 factory/codec/分卷/密码/输出回调闭包、真实 SMB 解压和 5556/NAS 矩阵均未完成；状态 `CODE_PARTIAL_HOST_PASS / BACKEND_BLOCKED`，未安装、未操作 5555、未清理或重建 SMB 配置、未提交、未 push。详见 `docs/superpowers/reviews/2026-08-05-smb-multipart-archive-extraction-adversarial-review.md`。
- **V143 V1.8 Native 后端接通与代码终审（2026-08-05）**：固定 7-Zip 26.02 完整解包闭包已静态链接；Native 通过 SMB 独立句柄接入随机读/写、分卷卷流、密码、manifest、链接/重解析拒绝、条目/总量/实际写入限额、CRC、取消/进度、单文件 `.tmp/.bak` 原子事务和稳定错误码。修复重复卷流复用、事务令牌碰撞、缺卷/CRC 码、绝对目标路径和供应链契约测试误报。Host `archive_smb_io_test`、`archive_transaction_test`、`archive_inspect_test` 与 Native 语法检查通过；全量 Gradle 为 124 个 XML / 824 tests / 0 failure / 0 error / 0 skipped；隔离 WSL2 NDK r29 x86_64 和 Debug APK 通过。最新 Native 与 APK 内嵌 `libplayer.so` SHA-256 均为 `081523E2258A091F1E438D72F5416549BE38192BA54A86F2EF4280A45BA80835`，APK SHA-256 为 `2E7DBDEAE71033F19D976FA5985F97786C72888366241917864BC48396E485BE`。状态为 `CODE_COMPLETE_HOST_PASS / NOT_RUN_EXTERNAL`；未安装、未操作 5555、未清理或重建 SMB 配置、未提交、未 push。详见 `docs/superpowers/reviews/2026-08-05-smb-multipart-archive-extraction-adversarial-review.md`。
- **V138 发布代码终审阻断修复（2026-08-04）**：复核 `d2500c7..43633db` 增量及当前源码后，先以失败回归确认五项阻断：旧媒体排队命令可越过媒体切换、同 URI 主线程刷新前的时间线窗口、SMB 复制建连错误码被硬编码 NETWORK 覆盖、播放 cancel/close 存在 fd 复用窗口、JNI UTF-16 内嵌 NUL 可被 C API 截断。最小修复后，定向 Kotlin 回归和 3 个纯 C++ `-std=c++11 -Wall -Wextra -Werror` 测试通过；隔离 WSL2 Ubuntu NDK r29 `x86_64` 构建通过，临时 `libplayer.so` SHA-256 为 `FCAF53536860A811D192720A2E58BF5867F55F8B5248649EACB8035D5C7395E9`，未复制回仓库。最终强制 Gradle 退出 0，111 个 XML / 782 tests / 0 failure / 0 error / 0 skipped，通用 Debug APK SHA-256 为 `C09F313456FE1429556825ADE83772043F59BA96EA475BCDA4384A5995585233`。按用户范围未执行实机、ADB 或 SMB 配置操作，设备结论不升级；代码门禁通过。详见 `docs/superpowers/reviews/2026-08-04-release-code-audit-hotfix-adversarial-review.md`。
- **V137 用户人工范围决策与阶段放行（2026-08-04）**：用户在 `192.168.192.159:5556` 人工复验反馈属性 stat、浏览器异步书签、播放页异步收藏和真实长按均正常；本轮没有 PiP/多窗口可用入口，且用户明确多窗口不需要、PiP/多窗口不作为本阶段阻断，统一记录为 `NOT_RUN`/Deferred，不宣称 PASS。无用户指定可丢弃文件，删除保持 `NOT_RUN_EXTERNAL`。在此范围决策下，RELEASE-DEVICE-QA-1 保持 `PASS-WARN` 并允许进入下一阶段；未操作 5555，未清数据、未重建 SMB 配置、未 push。
- **V136 最终工件一致性与 5556 复验（2026-08-04）**：强制 WSL2 NDK r29 `x86_64` 重建初次发现产物 SHA `FDFBB567A88871D0C22967D6EE8A5AFCA1183777C221A7ADE12A7BCE26690013` 与旧 APK 内嵌 SHA `8488D6B81F2647BB6FF21B3F258946708A383751241197C27D43BA6FC714EDA3` 不一致；未将其判为通过。随后仅替换 `.gitignore` 忽略目录中的 Native 产物、重跑强制 Gradle，最终 Native 与 APK 内嵌 SHA 一致为 `FDFBB567A88871D0C22967D6EE8A5AFCA1183777C221A7ADE12A7BCE26690013`，通用 APK SHA 为 `09D41367062501C3033342E4BACD2DD014F98C6793DA4D4510F6640FD91EDB3D`；Gradle 110 个 XML / 779 tests / 0 failure / 0 error / 0 skipped，3 个纯 C++ `-Wall -Wextra -Werror` 测试和 WSL NDK 重建通过。最终 APK 仅以 `install -r` 安装到 5556，安装前后 `firstInstallTime=2026-07-30 08:37:54` 不变；PID `7661` 实际 4K SMB 打开、VAAPI、`vaapi-copy`、前后台同进程恢复和历史 `seek ... 35.700000` 续播通过，PID fatal/ANR 过滤为 0。属性 stat、异步收藏、真实长按、人工 PiP/多窗口和外部删除仍未执行；阶段为 `PASS-WARN`，不允许进入下一阶段。
- **V135 5556 恢复后的设备跟进审查（2026-08-04）**：仅对 `192.168.192.159:5556` 确认为 `device`，以通用 APK 执行 `adb install -r`，安装前后 `firstInstallTime=2026-07-30 08:37:54` 不变；安装前后 UI 均显示 `172/172b`。真实 `172` list、进入 `M4_src`、返回、快速切换和 4K 文件打开均通过 ADB 设备路径；当前真实 SMB 日志记录 `253294414` bytes、`Initialized VAAPI: version 1.22` 与 `Using hardware decoding (vaapi-copy)`。HOME→同一 `MPVActivity` 保持 PID `5329`；退出后再次打开同一媒体命中历史检查点 `76.866667` 的 seek，当前应用 PID fatal/ANR 过滤为 0。ADB 强制 pinned 任务可进入并退出，但未命中 `onPiPModeChanged(true)`；属性 stat、异步收藏、人工长按、人工 PiP/多窗口仍未执行，删除为 `NOT_RUN_EXTERNAL`。代码、自动测试、Native 和 APK SHA 沿用 V134 新鲜证据且本轮未发现回归；阶段为 `PASS-WARN`，不允许以 ADB 证据替代人工 Required 验收。详见 `docs/superpowers/reviews/2026-08-03-release-device-qa-1-hotfix-adversarial-review.md`。
- **V134 RELEASE-DEVICE-QA-1 热修复独立审查与当前门禁（2026-08-03）**：当前源码发现的删除 active path 唤醒、跨入口媒体命令代次、异步收藏/目录动作旧结果、降级 DAO 并发、Activity 主线程无界时间线等待、SMB 复制/SHA 硬编码映射和忽略缺失后的旧 NT 状态均先以失败回归确认，再最小修复转 GREEN。用户指定 Gradle 强制命令最终退出 `0`，110 个 XML / 779 tests / 0 failure / 0 error / 0 skipped；3 个纯 C++ 测试以 `-std=c++11 -Wall -Wextra -Werror` 在 WSL Ubuntu 编译运行通过；WSL2 Ubuntu NDK r29 `x86_64` `ndk-build -B` 成功。Native 与 APK 内嵌 `libplayer.so` SHA-256 均为 `8488D6B81F2647BB6FF21B3F258946708A383751241197C27D43BA6FC714EDA3`，通用 APK SHA-256 为 `2C18C326F0531FC5D1806C3486EDC08ED6BE19EC19DA2E53F5CFEA13C350617F`。5556 初始状态曾为 `device`，读取包信息时出现 `Broken pipe`，随后 offline；重连、本机 ADB 服务重启和 TCP 只读探测均未恢复，本轮未执行 `install -r`，未取得新的 firstInstallTime/172/172b 前后、真实 SMB、VAAPI、PID logcat 或人工触控证据。历史 V133 设备 PASS 保持历史事实，不替代本轮证据；5555 未操作，删除为 `NOT_RUN_EXTERNAL`。详见 `docs/superpowers/reviews/2026-08-03-release-device-qa-1-hotfix-adversarial-review.md`。
- **V133 RELEASE-DEVICE-QA-1 独立终审与最终包 5556 证据（2026-08-03）**：当前源码的 Activity 销毁/媒体切换、
  时间线旧任务、删除 active path 顺序、SMB rc/errno/NT 映射、播放取消 socket、Unicode 和动态 JSON
  均先以失败回归确认，再最小修复转绿。最终 Gradle 强制命令明确成功，108 个 XML / 767 tests / 0 failure /
  0 error / 0 skipped；`smb_text_codec_test`、`smb_error_mapping_test`、`thumbnail_rgba_copy_test` 共
  3 个纯 C++ 测试均以 `-Wall -Wextra -Werror` 通过；WSL2 Ubuntu NDK r29 `x86_64` `ndk-build -B`
  成功。Native 与 APK 内嵌 `libplayer.so` SHA-256 均为
  `6AFF2EAEFA98DEEAA2825238A877BF199C1E22CFD6A142DF42E5054976DC985B`，通用 APK SHA-256 为
  `7C169B821E723369AE88AAE4B38FA65C39345A4343DA6C0D99547A28EF6061B6`。5556 仅使用 `install -r`，
  安装前后 `firstInstallTime=2026-07-30 08:37:54`；只读配置安全字段仍为 `172/172b`、同一 host/share/subpath，
  未输出凭证。当前包真实 SMB `172` 列表、进入目录、返回上级和快速切换均正确；实际打开
  `timeline_4k_smb_100s.mp4`（253294414 bytes）并记录 `Initialized VAAPI: version 1.22` 与
  `Using hardware decoding (vaapi-copy)`。Home→恢复回 `MPVActivity` 保持同一 PID，目标 fatal/ANR 过滤为 0；
  历史续播已有本轮 ADB 重启 checkpoint 证据，最终仅追加 SMB JSON 解析修复，未重复不受影响的历史矩阵。
  属性 stat、PiP/多窗口、异步收藏、人工长按和安全可丢弃文件删除为 `NOT_RUN`，不能升级为 PASS；5555
  本轮连接拒绝且未操作。审查详情见 `docs/superpowers/reviews/2026-08-03-release-device-qa-1-adversarial-review.md`。
- **V132 技术债 B 对抗审查与 5556 增量实机证据（2026-08-03）**：定向 7 个测试结果文件 / 113 tests 通过；终审新增异步收藏生命周期回归，先 RED 为 14 tests / 1 failure，再 GREEN 为 14/14。最终全量 107 个测试结果文件 / 755 tests / 0 failure / 0 error / 0 skipped；2 个纯 C++ 测试、WSL2 NDK r29 强制重建和通用 APK 构建通过。Native 与 APK 内嵌 `libplayer.so` SHA-256 均为 `1cd5944263695a6fd6b085bbf3a603657f5ac8d7fe9662d0cfab9481f3ec6220`；本地 APK 与 5556 `base.apk` SHA-256 均为 `ea601084d23e606c275f001ea7da6bbd00fe225d609e7fb52f33f870245c85fd`。5556 仅执行 `install -r`，`firstInstallTime` 仍为 2026-07-30 08:37:54；安装前后 UI 均显示 `172/172b` 两个既有根。`172` 根列出 8 项，属性入口成功读取 `timeline_4k_smb_100s.mp4` 的 241.6 MB/修改时间/路径；最终包实际打开同一 4K SMB 文件 253294414 bytes，日志确认 `Initialized VAAPI` 与 `Using hardware decoding (vaapi-copy)`。Home→恢复保持同一进程，应用 PID 过滤 0 个崩溃命中。设备拒绝 `run-as` 私有配置读取，故只以应用 UI 和未变的首次安装时间证明配置保留，不声称取得配置文件哈希。未操作 5555，未清数据、未重建 SMB 配置，也未重复既有取消/断网/超时/覆盖及 tmp/bak 残留矩阵。审查详情见 `docs/superpowers/reviews/2026-08-03-technical-debt-b-adversarial-review.md`。
- **V131 当前项目对抗审查与 5556 实机证据（2026-08-03）**：四项并发问题均先由失败回归确认，再以代次校验或跨线程可见性最小修复转绿。全量为 105 个测试结果文件 / 715 tests / 0 failure / 0 error / 0 skipped；纯 C++ RGBA 回归、WSL2 NDK r29 强制重建、通用 APK 均通过。APK 仅以 `install -r` 安装到 `192.168.192.159:5556`，本地与设备 SHA-256 均为 `861fb40e4f61a1a4073c6c90207834da9df935bb2e3ead2bf3949970b95bfd29`；未操作只读参考机 5555，未卸载或清数据。安装前后 SMB 配置文件均为 949 bytes、修改时间均为 2026-07-30 09:09；由于设备 `run-as` 报 `packagelist_parse failed: Permission denied`，本轮未取得配置文件内容哈希，不把元数据比对升级为哈希证明。应用 UI 显示 `172/172b` 双根；在真实 `172` 目录连续 6 次刷新后立即进入 `M4_src`，再连续 6 次刷新后立即返回，最终页面、目录计数、日期和文件大小均正确，目标崩溃过滤无结果。审查详情见 `docs/superpowers/reviews/2026-08-03-current-project-adversarial-review.md`。
- **V129 文件夹视频缩略图 5556 实机证据（2026-08-02）**：仅对
  `192.168.192.159:5556` 执行最终通用 APK 的 `install -r`。进入 SMB 双根中的
  `172b/transfer_test` 后，3 个真实视频均出现 `thumbSeekAndGrab: ok t=1.0 160x90`，
  `BrowserVideoThumb` 日志耗时约 193/233/321 ms；设备截图显示 3 张真实视频帧，文件夹
  仍显示文件夹占位图。点击视频前先记录 `thumbDestroy: ok`，主播放器随后打开同一
  `nassmb://` 文件并记录 `3840x2160 p010`、`Using hardware decoding (vaapi-copy)`；
  返回文件夹后 headless 重新创建，3 张缩略图再次填充。初版 Retriever 在同目录实际
  返回空帧、初版 headless 因 `Bitmap` JNI 缓存未初始化触发 ART crash，均已修复并由
  回归测试和当前设备日志复核。当前 APK SHA-256 为
  `82db83aa1bc458c91908b383cb7a412df103ea4bc983770139a36c6e57e731ce`，Native SHA-256
  为 `41aa8053fd5e02ee255cf5a5b767007f376ed75b4ce471f5519456daf07e36f9`；未操作 5555，
  未执行 Git 写操作。80–100 GB 长窗口未测试，按用户指示延期。
- **V125 R0-THUMB-FILL 本地实现与软件门禁（2026-08-01）**：完成暂停 cache-only
  首帧、精确帧逐槽 upsert、按实际媒体时间的弱引用近邻显示、`160×90` 双尺寸合同、
  HEADLESS `rgba` 直写 Android Bitmap 和 stride/边界纯 C++ 测试。全量 97 个测试结果文件 /
  686 tests / 0 failure / 0 error / 0 skipped；WSL2 NDK r29 `x86_64` 重建、APK 构建、
  CodeGraph 和 `git diff --check` 已通过，APK 内嵌 Native 与本地 Native SHA-256 均为
  `f7968580e1ae750b0d08c807d146ded296cd33bc83817264bed49039a375e43`。最终包尚未安装到
  5556，真实 4K SMB、物理双指、颜色/方向、资源和 SMB 配置保留证据保持 Required；未操作
  5555，未执行 Git 写操作。
- **V126 R0-THUMB-FILL 5556 最终包 ADB 证据（2026-08-01）**：仅对
  `192.168.192.159:5556` 执行 `install -r`，本地 APK 与设备 `base.apk` SHA-256 均为
  `a055f70b358fb6473b756199177a937e9c1c8cce9cb3a4d100f8c0706b22f62c`，安装前后 SMB
  双根配置哈希均为 `44f86c20a3bf650a9e0b619290fa2efaf9cca3bf6cb139d047acc288f3eb4110`。
  真实 SMB 样本 `timeline_4k_smb_100s(1).mp4` 为 253294414 bytes，日志确认
  `3840x2160 p010`、`vaapi-copy`；暂停后 `TimelinePerf idleFill/cacheFill` 和
  `thumbSeekAndGrab ok ... 160x90` 持续出现。Scrub HUD 从 `0:11 / 1:40` 到
  `0:20 / 1:40`，播放器主界面显示 `00:00:20 / 00:01:40`；3×与 4×均有
  `speed=3.000000`/`speed=4.000000`、受控 `pause=no`→`pause=yes` 和后续填槽日志。
  当前前台仍为 `MPVActivity`，未见目标应用崩溃。真实物理双指连续缩放、缩放期间零
  seek/截图/解码/SMB I/O、颜色/方向和资源专项证据仍为 Required；未操作 5555，未执行
  Git 写操作。
- **V127 R0-THUMB-FILL 5556 播放中真实双指证据（2026-08-02）**：用户在
  `192.168.192.159:5556` 最终 APK 的 45123402084-byte 4K SMB 媒体上完成 3 组真实
  物理双指连续缩放。日志分别记录 `wasPlaying=true`/`restorePlaying=true`，手势时间窗
  内无 `seek`、`screenshot`、`Decoder format`、`HeadlessThumb` 或 `smb_stream: opened`；
  释放后恢复 `pause=false`。当前设备包哈希与本地 APK 一致，SMB 双根配置哈希未变，
  `MPVActivity` 仍为前台且目标崩溃过滤无结果。该证据关闭 R0-THUMB-FILL 核心实机
  门禁；80–100 GB 长窗口、颜色/方向和资源专项保留延期边界。未操作 5555，未执行
  Git 写操作。
- **V124 浏览器刷新/搜索实体触控复验（2026-08-01）**：用户在 `192.168.192.159:5556`
  手动复验复制/移动完成后当前文件夹自动更新、文件夹手动刷新和搜索框布局/原有搜索功能，均反馈无问题。该结果关闭本切片实机门禁；未操作 5555，未修改 SMB 配置；本轮按用户授权执行本地提交，不 push。
- **V123 浏览器刷新/搜索修复（2026-08-01）**：按 5556 手动测试反馈新增
  `BrowserTransferRefreshPolicy`，只在复制/移动任务首次进入终态且当前目录匹配受影响源/目标父目录时加载；新增根目录、跨根、无关目录、失败/取消和重复终态回归。浏览器顶栏新增中文“刷新”按钮，保持根列表/选择/粘贴模式显隐规则；搜索输入框与等权占位共同分配剩余宽度，保留实时过滤。首轮策略测试编译 RED、接线测试 9 项中 3 项 RED，最终定向测试 10/10 通过；全量 96 个测试类 / 674 tests / 0 failure / 0 error / 0 skipped。WSL2 Ubuntu NDK r29 重建通过，`libplayer.so` SHA-256 为 `a76a8fdd60f5844576af52aa67d0dd257ff998a39668941e1bc90619f56d182a`；通用 APK 与 5556 `base.apk` SHA-256 均为 `8c595fcbc5f4d0bafc1fe766146999ed4c2a87999b907fc9fb11dd839bdbe868`。安装前后 SMB 双根配置哈希均为 `44f86c20a3bf650a9e0b619290fa2efaf9cca3bf6cb139d047acc288f3eb4110`；只启动 HomeActivity，实体触控复验仍为 Required，未操作 5555，未执行 Git 写操作。
- **V122 用户实体设备验收（2026-08-01）**：用户在 `192.168.192.159:5556` 实体设备对
  `/v15_acceptance_1/` 隔离副本完成删除确认框取消、确认删除并返回当前文件夹、父目录保留，
  以及 A/B 跨媒体续播；反馈 1–4 均无问题。删除失败/停止超时场景有轻微异常，用户确认该
  场景低频且不阻断，接受为残余风险；因此不将该场景写作完全 PASS。未操作 5555，未改 SMB
  配置。
- **V121 审计修复与最终包（2026-08-01）**：两轮审查以失败回归修复暂停填槽冻结帧、
  恢复后历史抑制、历史删除屏障、A/B 恢复隔离和 `RESTORING` Shutdown 栅栏；复审无
  P0/P1。全量为 94 个 XML / 664 tests / 0 failure / 0 error / 0 skipped，WSL2 NDK r29
  临时重建证据在 Native 未改动前提下继续有效，通用 APK 构建通过。最终通用 APK 仅以
  `install -r` 安装到 5556，本地与设备 `base.apk` SHA-256 均为
  `54d3987cb4183d50beb9b48aaef2f063086ef64b6b2d2d069235321cb18f0aed`；安装前后 SMB
  双根配置哈希均为
  `44f86c20a3bf650a9e0b619290fa2efaf9cca3bf6cb139d047acc288f3eb4110`。HomeActivity
  启动且最近 300 条日志无应用 `FATAL EXCEPTION`。未操作 5555、未卸载、清数据或写
  SMB 配置。该轮未替代物理确认/取消、删除失败/停止超时恢复和跨媒体续播 Required。
- **V120 最终包 5556 验收（2026-08-01）**：最终通用 APK 以 `install -r` 安装到
  `192.168.192.159:5556`，设备 `base.apk` SHA-256 与本地 APK 均为
  `14e2226493ab6923ecee1304e0e04131c19e3a2493ad17e0d5fb9b5ba5b96029`；安装前后 SMB
  双根配置哈希均为
  `44f86c20a3bf650a9e0b619290fa2efaf9cca3bf6cb139d047acc288f3eb4110`。冷启动续播日志
  出现 `seek to 64.266000`，检查点日志为 `history_write status=ok`。播放器确认框显示
  文件名、共享内路径和“永久删除且无法恢复”；取消操作保留媒体。对隔离的
  `r2/transfer_test/v2close_90s(1)(1).mp4`（2 MB）确认删除后，返回 `transfer_test`
  且目录列表不再显示目标。以上为 ADB 驱动 UI 证据，不替代物理触控；删除失败/停止
  超时恢复和跨媒体续播仍为 Required。未操作 5555，未卸载、清数据或写 SMB 配置，未
  执行 Git 写操作。
- **V119 软件对抗审查与构建（2026-08-01）**：独立审查先后报告 5 项 High 和 3 项
  Medium；以失败回归覆盖删除目标漂移、删除期间输入/排队 seek、主线程无界等待、自然
  EOF 完成写丢失、媒体删除与历史清理分离、多 DAO 实例锁不共享，以及迟到 `END_FILE`
  绕过准备门禁。末轮复审确认 0 Critical / 0 High。全量 `:app:testDefaultDebugUnitTest` 与
  `:app:assembleDefaultDebug --rerun-tasks` 通过，结果为 94 个 XML / 658 tests / 0
  failure / 0 error / 0 skipped。WSL2 NDK r29 重建成功；源码 Native 与 APK 内嵌
  Native SHA-256 均为
  `a76a8fdd60f5844576af52aa67d0dd257ff998a39668941e1bc90619f56d182a`，通用 APK
  SHA-256 为 `14e2226493ab6923ecee1304e0e04131c19e3a2493ad17e0d5fb9b5ba5b96029`。
  当前新包未安装到 5556，未连接或操作 5555，未执行卸载、清数据、SMB 配置写入或
  Git 写操作；旧包实机证据不升级为当前包验收。
- **V1.7-A 本地实现与 5556 证据（2026-07-31）**：当前工作区完成 Recent URI
  唯一键、100 条上限、同步 `commit()`、5 秒检查点、暂停/切换/退出补写、代次看门狗、
  10 秒/30 秒/95% 续播策略、删除停止释放状态机、回收站模式解析、历史清理与浏览器
  单次刷新接线。定向 A/B/C 测试与全量 `:app:testDefaultDebugUnitTest` 均通过；5556
  使用真实 4K SMB 视频，副本播放到约 00:33 后直接 `kill -9`，冷恢复首页历史显示约
  00:44，再次打开播放器约 00:48，误差不超过 4 秒。删除测试在
  `/v15_acceptance_1/v17_delete/timeline_4k_smb_100s.mp4` 完成：副本与原始媒体 SHA-256
  均为 `e9bcf7cff16c70b70265a49a2769f5c319554f89135e28aee23b47d06176de0a`；确认框明确
  显示永久删除；修复 shutdown 生命周期栅栏后，`END_FILE` 后删除成功，返回原目录且
  列表显示“无项目”，父目录仍保留，首页删除对应历史后只剩原始媒体的“已看完”记录，
  原始媒体仍存在且哈希不变。该段为 ADB 驱动的应用真实 UI 路径，不写作人工/物理触控
  证据。未连接或操作 5555，未执行卸载、清数据、SMB 配置写入或真实媒体删除。
  最终全量结果为 94 个测试 XML / 638 tests / 0 failure / 0 error / 0 skipped；
  WSL2 NDK r29、源码 Native 与 APK 内嵌 Native 哈希均为
  `E65627E426258FC8E89148B4436038C705F2AC58728F97BEE0E933C2A4ED6D20`，通用 APK
  与 5556 `base.apk` 哈希均为
  `D8D1727500D7F627906751F91F82AF1B8D9A095E547DE0FE1F0B9C14D42B8438`；安装前后
  SMB 双根配置哈希均为
  `44f86c20a3bf650a9e0b619290fa2efaf9cca3bf6cb139d047acc288f3eb4110`。
- **V101 最终审查安装复验**：5556 仅使用 `install -r` 覆盖安装，APK/已安装包
  SHA-256 一致为
  `14df97da8dd11ae36f4cceeb898c1ee0464eb0cd7e2a675e8b926e4b5f0ec193`；应用启动后
  SMB 浏览页显示两条既有根。未执行卸载、清数据或配置写入，5555 未触碰。该修订仅
  使超时诊断使用实际剩余预算，不改变 V100 已验收的传输行为。
- **V100 最终 APK 覆盖中断复验**：5556 仅使用 `install -r` 覆盖安装，管理页仍保留两条
  `172.22.0.1:445/1` 根配置；未执行卸载、清数据或配置写入，5555 未触碰。最终
  APK/已安装包 SHA-256 一致为
  `efc429463cbbb3902ecc0025d4fd84c5cc73cc9e71b9486c816b0a12ba22ae55`。在
  `v15_acceptance_1/M97_current_apk/M97_overwrite/` 中，42.0 GB 覆盖传输约
  1.4 GB 后定向断网 12 秒，传输列表终态为“失败 / CANCELED”、无
  `RESIDUAL_CONFLICT`；路由规则已删除。返回目录自动刷新，仅保留原 2.0 MB
  目标，其 SHA-256 为
  `08e5a5dc54fd22623ccf6027cf09f7ff89fd6125325bb4407592034a97aec3d7`，未见
  `.nasplayer.tmp` 或 `.nasplayer.bak.*`。
- **V99 当前 APK SMB 闭环**：5556 仅使用 `install -r` 覆盖安装，管理页始终保留两条
  `172.22.0.1:445/1` 根配置；未执行卸载、清数据或配置写入，5555 未触碰。最终
  APK/已安装包 SHA-256 一致为
  `11a3d68fd2169d971c0b866b428ae1068e2e4e238e6f185c757695fb37e26648`。在
  `v15_acceptance_1/M97_current_apk/` 隔离目录中，42.0 GB 文件在运行态由 UI
  主动取消后显示“已取消”、目录为空且无 tmp/bak；同源对 2.0 MB 同名目标选择“覆盖”，
  在定向 NAS 路由中断并恢复后显示“失败 / CANCELED”，旧目标 SHA-256
  `08e5a5dc54fd22623ccf6027cf09f7ff89fd6125325bb4407592034a97aec3d7` 不变，
  无 tmp/bak；241.6 MB 预检超时显示“失败 / TIMEOUT / 0%”，`timeout3` 目录为空。
  临时路由规则均已删除。全量 Gradle 为 87 XML / 588 tests / 0 failure / 0 error /
  0 skipped，WSL2 NDK r29 成功；未提交或 push。
- **V98 当前 SMB 配置回归**：5556 使用覆盖安装 `install -r`，管理页保留两条
  `172.22.0.1:445/1` 根配置；未执行卸载、清数据或配置写入，5555 未触碰。当前
  APK 在 `v15_acceptance_1/M97_current_apk/timeout2/` 执行定向 NAS 路由中断，
  Native `smb_stat` 约 11 秒后失败，传输列表终态为“失败 / 详情：TIMEOUT / 0%”；
  断网规则已移除，目标目录回查为空，无 `.nasplayer.tmp` 或 `.bak`。该证据只覆盖
  超时分类和预检阶段空目标，不替代传输中取消或覆盖提交回滚；未提交或 push。
- **V97 第三轮复审修复（未提交）**：新增 per-copy token，取消调用在 Repository
  根查询/注入前到达 Native；Native 只在 `TRANSFER` 原子赢得取消时关闭 socket，
  `COMMIT` 保持原子落位。目录任务无参取消保留既有残留；屏㉕将 completed bak
  警告和 failed/canceled tmp 残留展示为可复制详情，刷新签名含状态、错误和路径。
  TDD 目标测试 130/130 通过；全量 Gradle 为 87 XML / 578 tests / 0 failure /
  0 error / 0 skipped，WSL2 NDK r29 `libplayer.so` 与 APK 内嵌哈希均为
  `ec46396a788be80937ee1326adb844702e805eda5bb7f2bae26006e38f0315cf`。
  5556 当前 APK 哈希与构建 APK 一致、Cold HomeActivity 737 ms、主页视觉无重叠、
  当前 logcat 无 FATAL；无凭证未执行真实 SMB 矩阵，故仍为 Required，未提交或 push。
- **V96 关闭后复审**：对当前工作区代码、测试、文档和 5556 UI 进行对抗审核，
  修复播放填槽、主线程 Native、SHA 并发变更、终态轮询、高倍速策略、复制
  取消/看门狗、失效会话临时清理和重复根配置会话失效，并恢复路径安全边界。
  两轮 RED→GREEN、WSL2 NDK r29 与全量 Gradle 均通过；最终为 86 XML /
  562 tests / 0 failure / 0 error / 0 skipped；APK SHA-256=
  `551A4CFD9958C97E85A0555A1582F3F0BBFE31EB523AB9C15D6B1557FA43E393`，
  Native SHA-256=`155A4F7B6AE690860239F46613C948A6B85359B1D39327E0DF07E4A552C0F453`。
  5556 因旧包签名不同而卸载测试包，应用数据已清除；当前 APK 冷启动、
  SMB 配置保存和只读浏览响应正常，同配置重复注入日志为 `changed=0`。
  无凭证连接失败，未执行取消/断网/超时后的真实 NAS 残留矩阵，因此 V96
  实机门禁与 R0-TIMELINE-PERF-4X 均保持 Required；5555 未连接或操作。
- **V90 V1.5-ACCEPTANCE-2 M9 基线边界**：在无播放器活动的 Browser 页面，241.6 MB `timeline_4k_smb_100s.mp4` 从 root 1 复制到 root 2 隔离目录 `M9BaselineFastInvalid`；Native `id=2` 从 `33491346` 到 `33491774`，仅 `0.428 s`，12 秒后截图/XML 无活动任务，故按计划判为无效基线。root 1 的 7.2 GB、01:41:01 4K 候选已在 5556 实际播放并记录连续时间推进；临时后台播放设为“总是（及视频）”后已恢复为“从不”，没有启动该候选的传输。M9 仍缺 3×非播放/3×真实播放同媒体对照、FPS/掉帧和 EOF 窗口，保持 Required；M3 SHA、M5 覆盖中断原子性同样 Required，V1.5 仍为 Required。未执行 Git 提交或 push。
- **V89 V1.5-ACCEPTANCE-2 M7 断网恢复**：5556 使用 42.0 GB root 1 源文件复制到 root 2 的隔离目录 `MDisconnectE`，在 545.0 MB / 114.3 MB/s 活动态后仅断开该设备 `eth0` 15 秒并恢复；脚本日志、截图和 XML 位于 `build_output/v15_acceptance_2_qa/M7/`。Native 记录无进度 10 秒看门狗、`copy failed err=7` 和 `copy end`；终态 12 秒无新 `copy start`，目标显示“无项目”，源仍显示 42.0 GB。全量 82 个测试文件 / 543 tests / 0 failure / 0 error / 0 skipped；APK SHA-256=`5D7750BC35D82E826D40B5055B2E33F5AF8BD7A0E6B779D56212AE91E3E9DA71` 与已安装 5556 一致，Native SHA-256=`CAA7788EBD9202E8D1F04C67A1AA2EB374BC5EAF9F61889EC36DEC58E2988426`。M7 由 Required 更新为 PASS；M3 SHA、M5 覆盖中断原子性和 M9 性能窗口仍 Required。未执行 Git 提交或 push。
- **V86 V1.5-ACCEPTANCE-2 取消/串行/配置补证**：最终 APK 通过 root 2 子路径输入、规范化和 Native 接线，5556 冷启动日志确认 `rootId=2 path='' full='v15_acceptance_1/rootB'`，root 1 仍为空子路径。M6 证据目录新增真实 UI 队列、文件运行取消和目录运行取消：`m6_two_submission_candidate.png`、`m6_cancel_i_running.png`、`m6_directory_cancel_dir_running.png` 及取消后目标 XML；Native `id=8` 和 `id=10` 以 `err=12` 结束，源保留，隔离目标回查为空。M8 使用 `id=6/7/10` 的 start/end 单调 uptime 证据通过。M9 新增 3 个活动路径 4K 传输长样本，仍因缺少非播放基线和 FPS/掉帧窗口保持 Required。M12 新增活动态截图但缺同态 XML 和颜色/裁切/重叠视觉复核；M3 SHA、M4 65 层、M5/M7 仍为 Required。全量 81 个测试文件 / 538 tests / 0 failure / 0 error / 0 skipped；APK SHA-256=`760C319DC93077247ED78A4BB071A225DEE9D5F11398495B8101527A91EA3374`，Native SHA-256=`A087D7AD9EB3E62F9992840CADF53D3CE1C10A4E392858BEE10C8F1E5E72FBEA`。未执行 Git 提交或 push。
- **V85 V1.5-ACCEPTANCE-2 首轮实机证据**：证据目录 `build_output/v15_acceptance_2_qa/`。M3 通过 241.6 MB 跨根 COPY/MOVE 的真实 UI 与 Native `copy OK`，源保留/移动后源消失均已观察，但应用链没有 SHA-256 通道；M4 通过目录递归、空目录和冲突跳过，65 层边界未执行；M6 独立复制任务 `id=4/5/6` 均完成，因同 share 传输约 0.28–1.26 秒未捕获活动态取消；M8 以 `start/end` 时间证明串行；M12 屏⑥/㉚取得最终 APK 的截图/XML，屏㉕只取得终态。M5/M7 因无安全隔离断链手段未执行；M9 因没有每次不少于 10 秒的同源同目标速度窗口未执行。root 2 配置子路径为空，本轮只写入 `/v15_acceptance_1/rootB/` 隔离范围；V1.5 保持 Required。
- **V84 4K 高倍速与暂停时间线复测**：无音轨 2×以上使用 `display-vdrop`，≥2×按速度使用解码丢帧（≥3×使用 `nonkey`），播放路径保持 PLAY-ZERO；无头缩略图缓存使用 384px 快速缩放和 `absolute+keyframes`，主播放器 Scrub 继续使用 `absolute+exact`。5556 当前 4K HEVC 媒体实测 3×、4×推进约为目标倍速，暂停 6 槽约 2.94 秒内全部返回；临时测量探针已移除。全量 80 个测试文件 / 536 tests / 0 failure / 0 error / 0 skipped；Debug APK SHA-256=`0861537F0D8879F260A69B25EEA6F6E5F810E255EFD0519C8E1F009C2F607879`，Native SHA-256=`A087D7AD9EB3E62F9992840CADF53D3CE1C10A4E392858BEE10C8F1E5E72FBEA`，APK 内嵌 Native 哈希一致。视觉流畅度、Scrub 真实拖动及完整 NAS/UI 破坏性矩阵仍需验收。
- **V83 4K 高倍速丢帧补强**：`TimelineController` 播放路径保持 PLAY-ZERO；无音轨 2×以上使用 `display-vdrop`，≥2×启用 `decoder+vo` 丢帧，降速恢复 `vo`；新增 2 个策略单测。全量 80 suites / 529 tests；Debug APK SHA-256=`31A2555EC1607ED0F37057EC65F589E0D6549DA4116CA02F3687C44B8C752CA9`，Native SHA-256=`A06AB5CDCE8D1EBE747DD6B4F6661CFB9FF496D04E39545A01BE250329A7ED51`。最新 APK 已安装至 5556，但高倍速采集期间设备离线，未将 V83 实机行为记为 PASS；此前 V82 4K 4×长窗约 00:10→00:33，真实 4×仍需复验。
- **V82 4K 播放与安全回归修复**：`TimelineController` 播放路径保持 PLAY-ZERO；无音轨 2×以上高倍速在主播放器临时使用 `display-vdrop`，恢复 1×或有音轨时回到用户配置；新增策略单测。SMB Native 日志不再输出用户名、密码或认证元数据。全量 80 suites / 527 tests；Debug APK SHA-256=`D4CB685B3B8DD1D2E7E31C36071DEE914332164A63DD8DCE1882C02632E3283E`，Native SHA-256=`A06AB5CDCE8D1EBE747DD6B4F6661CFB9FF496D04E39545A01BE250329A7ED51`，APK 内嵌 Native 哈希一致。5556 4K SMB 实机：3×约 10 秒由 00:09 推进至 00:34；4×约 2 秒由 01:22 推进至 01:38 并随后正常结束；播放中无 headless 抽帧，暂停后仍可 cache-fill，恢复 1×属性写入成功。root 2 当前可访问测试媒体但配置子路径为空，未据此关闭 V1.5。
- **V81 4K 播放时间线回归修复**：`TimelineController` 播放路径保持 PLAY-ZERO；新增 `TimelinePlayingLookaheadFillTest` 的 1×/4× headless cache-fill 禁止回归。全量 79 suites / 522 tests；Debug APK 构建并安装 5556。4K SMB 实机日志确认 `vaapi-copy`；播放中无 `TimelinePerf cacheFill enqueue`、`HeadlessThumb`、`thumbSeekAndGrab` 和 `p010le -> bgra` 抽帧日志；暂停后 cache-fill 逐步写入缩略图。当前 root 2 可访问测试媒体，但配置子路径为空，未据此关闭 V1.5。
- **V76 ACCEPTANCE-2 代码门禁**：计划 `docs/superpowers/plans/2026-07-28-v1.5-acceptance-2.md` V2；计划审查 `docs/superpowers/reviews/2026-07-28-v1.5-acceptance-2-plan-adversarial-review.md`；全量 79 suites / 513 tests、WSL2 NDK r29 `ndk-build -B`、APK/native 内嵌 `libplayer.so` 哈希核对通过。root 2、M3-M9/M12 实机证据待采集。
- **V74 V1.5-ACCEPTANCE-1 验收矩阵执行**：计划
  `docs/superpowers/plans/2026-07-28-v1.5-acceptance-1.md` V2；对抗审查
  报告 V4 `docs/superpowers/reviews/2026-07-27-v1.5-file-operations-adversarial-review.md`
  §7（12 项矩阵：2 PASS + 2 PASS-WARN + 8 Required）；证据
  `build_output/v15_acceptance_1_qa/`（M10_evidence/M11_evidence
  与 m1_*/m2_*/m10_*/m11_*.xml uiautomator dump 与 logcat，不入库 git）。
  5556 仅装既有 APK（versionCode=8046）；无业务代码改动；5555 未连接 ✓；
  第三方仓未触碰 ✓；密码不入日志 ✓；不 push。
- **V73 项目级对抗审查与 HEADLESS 生命周期热修**：
  `docs/superpowers/reviews/2026-07-28-project-adversarial-review.md`；
  全量 499/499；最终 native/APK SHA-256、20/20 退出压力、URI 安全、
  VAAPI-copy 与无头抽帧证据见报告；截图在
  `build_output/project_audit_final/`（不入库）
- **V71 V1.6 字幕/音轨偏好切片**：计划 V3、设计 V3、四维审查 V2；
  commit=`333b353`；全量 476/476；实机证据 `build_output/v16_qa_final/`
- **V69 V1.5 文件操作审查**：报告 V3 已更正为 Required；代码 High 已关闭，
  但计划硬验收与可复核实机工件不足，不得标 Closed
- **V68 V1.5 实机验证 bug 修复**：commit=`4fd2c84`（父 `7d0756e` V67）；6 项修复（H-3 bytesText + M-2 分区标题 + M-6 临时后缀统一 + JNI 链路打通 + deleteDirRecursive 编译错误 + TransferListActivity 永续刷新 bug）；实机证据 `build_output/v15_qa/`（不入库）
- **V67 V1.5 文件操作计划/实现**：计划 `docs/superpowers/plans/2026-07-24-v1.5-file-operations.md` V2（双路对抗审查吸收 1C/4H/8M/4L 修复）；commit=`7d0756e`（父 `59f7cf2` V66）
- **V66 HEADLESS-MPV-THUMB**：报告 V2；native 已编入，功能与退出竞态热修
  已实机验证；性能对照和真实双指零 I/O 仍待补
- **V64 R0-THUMB-RULER-CACHE**：计划 `docs/superpowers/plans/2026-07-23-r0-thumb-ruler-cache.md` V2；计划对抗 `docs/superpowers/reviews/2026-07-23-r0-thumb-ruler-cache-plan-adversarial-review.md`；实现对抗 `docs/superpowers/reviews/2026-07-23-r0-thumb-ruler-cache-adversarial-review.md`（PASS，0C/0H）；实机证据 `build_output/ruler_cache_qa/`（不入库）
- **V63 V2-PERF-ACCEPT-2**：计划 `docs/superpowers/plans/2026-07-23-v2-perf-accept-2.md` V5；计划对抗 `docs/superpowers/reviews/2026-07-23-v2-perf-accept-2-plan-adversarial-review.md`；实现对抗 `docs/superpowers/reviews/2026-07-23-v2-perf-accept-2-adversarial-review.md`（PASS，0C/0H）；脚本 `build_assets/v2_perf_accept_2_qa/`；实机证据 `build_output/v2_perf_accept_2_qa/`（main1_gpu/main1_fps/main2_15min/main3_ad/main4_smb_disconnect，不入库）
- **V61 DOC-SCRUB-1**：计划 `docs/superpowers/plans/2026-07-23-doc-scrub-1.md` V2；计划对抗 `docs/superpowers/reviews/2026-07-23-doc-scrub-1-plan-adversarial-review.md`；实现对抗 `docs/superpowers/reviews/2026-07-23-doc-scrub-1-adversarial-review.md`（PASS-WARN，0C/0H）；实机证据 `build_output/doc_scrub_1_qa/`（不入库）
- **V60 V57/V58/V59 三切片四维对抗审查**：`docs/superpowers/reviews/2026-07-22-v57-v59-cross-slice-adversarial-review.md`（代码 / 文档 / UI / PRD 四维；0 新增 Critical / 0 新增 High；1 Medium 已 scrub + 4 Low 已由 DOC-SCRUB-1 处置）
- **V59 R0-7 Closed**：用户确认密码已更换；安全审查 `docs/superpowers/reviews/2026-07-22-r0-7-credentials-security-review.md` V2.1
- **V58 R0-7**：计划 `docs/superpowers/plans/2026-07-22-r0-7-libsmb2-credentials.md`；计划对抗 `docs/superpowers/reviews/2026-07-22-r0-7-plan-adversarial-review.md`；安全审查 `docs/superpowers/reviews/2026-07-22-r0-7-credentials-security-review.md`；实现对抗 `docs/superpowers/reviews/2026-07-22-r0-7-adversarial-review.md`（PASS-WARN）
- **V57 LOW-CLEANUP-1**：计划 `docs/superpowers/plans/2026-07-23-low-cleanup-1.md` V3；对抗审查 `docs/superpowers/reviews/2026-07-22-low-cleanup-1-adversarial-review.md`；R0-8 内环⑥补做 `docs/superpowers/reviews/2026-07-22-r0-8-vaapi-harddec-adversarial-review.md`；实机证据 `build_output/low_cleanup_1_qa/`（不入库）
- **V56 V54/V55 双切片四维对抗审查**：原路径 `docs/superpowers/reviews/2026-07-22-v54-v55-cross-slice-adversarial-review.md` **已于 DOC-SCRUB-1 `git rm` 删除**（曾为 0 字节空文件）；实质内容见 V56 修订条目
- **V54 V2-PERF-ACCEPT 切片对抗审查**：`docs/superpowers/reviews/2026-07-22-v2-perf-accept-adversarial-review.md`（5 维度：需求/模块/交叉/回归/文档；PASS-WARN，0C/0 未修复 H/8M/2L；H-1 场景 B 降级 PARTIAL 已修复；8 Medium 全部记入 QA summary 已知偏差说明；V2 不可标 Closed，硬解 FAIL Critical Blocker）
- **V54 V2-PERF-ACCEPT 计划**：`docs/superpowers/plans/2026-07-22-v2-perf-accept.md` V4（42GB 4K REMUX 30min 稳定性 + SMB 断线恢复 6 场景；2 轮对抗审查通过）
- **V54 V2-PERF-ACCEPT QA 证据**：`build_output/v2_perf_accept_qa/`（100gb_30min + smb_disconnect/A~F 共 8 个子目录约 50+ 证据文件，不入库 git；含 `v2_perf_accept_qa_summary.txt` 主报告 + `HARDDEC_FAILURE_FINDING.md` 硬解失败报告）
- **V53 V52 切片四维对抗审查**：`docs/superpowers/reviews/2026-07-21-v52-cross-slice-adversarial-review.md`（代码 / 文档 / UI / PRD 四维；0 新增 Critical / 0 新增 High；6 Low 不阻断；R0-7 仍 Critical 开放）
- **V52 切片 `V2-INTERACT-1` 对抗审查**：`docs/superpowers/reviews/2026-07-21-v2-interact-1-adversarial-review.md`（5 维度：需求/模块/交叉/回归/文档；第二轮 0 Critical / 0 High 通过）；实机证据 `build_output/v2_interact_1_qa/`（6 项场景全部 PASS，双指缩放保持 V46 弱旁证）
- **V50 跨切片四维对抗审查**：`docs/superpowers/reviews/2026-07-20-cross-slice-adversarial-review.md`（代码 / 文档 / UI / PRD 四维；0 新增 Critical / 0 新增 High；R0-7 仍 Critical 开放）
- 当前详细审计：`docs/superpowers/reviews/2026-07-18-project-status-audit.md`
- 4× 播放性能计划/实现审核：`docs/superpowers/reviews/2026-07-19-timeline-4x-playback-perf-plan-adversarial-review.md`、`docs/superpowers/reviews/2026-07-19-timeline-4x-playback-perf-adversarial-review.md`
- 4× 暂停补图 hotfix 审核：`docs/superpowers/reviews/2026-07-19-timeline-4x-pause-fill-hotfix-adversarial-review.md`
- 4× 实机证据（不入库）：`build_output/perf_4x_qa/`；暂停补图：`build_output/perf_4x_pause_fill_qa/`
- 暂停相邻 seek 填满计划审核：`docs/superpowers/reviews/2026-07-19-paused-adjacent-seek-fill-plan-adversarial-review.md`
- 暂停相邻 seek 填满实现审核：`docs/superpowers/reviews/2026-07-19-paused-adjacent-seek-fill-adversarial-review.md`
- SEEK-A 游标冻结 hotfix 审核：`docs/superpowers/reviews/2026-07-19-paused-adjacent-seek-fill-playhead-hotfix-adversarial-review.md`
- SEEK-A 实机证据（不入库）：`build_output/seek_a_qa/`
- SEEK-B 计划/实现审核：`docs/superpowers/reviews/2026-07-19-timeline-paused-visible-window-seek-fill-plan-adversarial-review.md`、`docs/superpowers/reviews/2026-07-19-timeline-paused-visible-window-seek-fill-adversarial-review.md`
- SEEK-B 实机证据（不入库）：`build_output/seek_b_qa/`；代理自测 A/B/C：`build_output/seek_b_selftest/`
- 1× Idle 刷帧 + 裁切修复报告：`docs/superpowers/reviews/2026-07-19-timeline-playing-idle-refresh-and-clip-fix.md`；证据 `build_output/idle_refresh_qa/`
- 胶片随片源比例计划/实现审核（V36，已被 V37 固定 1:1 取代）：`docs/superpowers/reviews/2026-07-20-timeline-filmstrip-source-aspect-plan-adversarial-review.md`、`docs/superpowers/reviews/2026-07-20-timeline-filmstrip-source-aspect-adversarial-review.md`；旧证据 `build_output/filmstrip_aspect_qa/`；1:1 证据见 `build_output/filmstrip_1x1_qa/`
- 迷你条补图计划/实现审核：`docs/superpowers/reviews/2026-07-20-timeline-mini-strip-thumbnail-fill-plan-adversarial-review.md`、`docs/superpowers/reviews/2026-07-20-timeline-mini-strip-thumbnail-fill-adversarial-review.md`；证据 `build_output/mini_fill_qa/`
- 播放中 lookahead 计划/实现审核：`docs/superpowers/reviews/2026-07-20-timeline-playing-lookahead-seek-fill-plan-adversarial-review.md`、`docs/superpowers/reviews/2026-07-20-timeline-playing-lookahead-seek-fill-adversarial-review.md`；证据 `build_output/play_fill_qa/`
- 完整功能恢复计划/A–E 自检与审查：`docs/superpowers/plans/2026-07-20-timeline-complete-performance-recovery.md`；A/B/C/D 对抗审查已通过；B/C 用户确认见 `2026-07-20-r0-tl-device-gate-manual-qa.md` V3、B 自检 `2026-07-20-r0-tl-scrub-surface-dev-selfcheck.md` V2、C 自检 V7；PM 复审 `2026-07-20-timeline-complete-performance-pm-review.md` V3；E 自检 `2026-07-20-r0-tl-device-gate-dev-selfcheck.md`；**V48 基线总对抗审查** `2026-07-20-timeline-baseline-adversarial-review.md`（通过）；实机证据根目录 `build_output/timeline_recovery_qa/`（A 弱旁证、**B 用户目视确认**（logcat 可选）、C 用户确认无 logcat、D 弱旁证、E_full 汇总）
- **播放中空槽 UX（V49 分支 A）**：计划 `docs/superpowers/plans/2026-07-20-r0-tl-playing-strip-ux.md` V3；计划对抗审查 `2026-07-20-r0-tl-playing-strip-ux-plan-adversarial-review.md`；用户结论 `2026-07-20-r0-tl-playing-strip-ux-task1-user-verdict.md` V2；开发自检 `2026-07-20-r0-tl-playing-strip-ux-dev-selfcheck.md`；实现对抗审查 N/A `2026-07-20-r0-tl-playing-strip-ux-adversarial-review.md`；实机证据（不入库）`build_output/timeline_playing_strip_ux/`
- 胶片槽宽/比例 V25 对抗审核：`docs/superpowers/reviews/2026-07-19-filmstrip-slot-fit-adversarial-review.md`
- 胶片 9:16 / 条高 V26 对抗审核：`docs/superpowers/reviews/2026-07-19-filmstrip-9x16-adversarial-review.md`（V35→16:9；V36 动态；**V37 起固定 1:1**）
- 时间线设计：`docs/superpowers/specs/2026-07-17-paused-realtime-timeline-preview-design.md`
- 时间线计划：`docs/superpowers/plans/2026-07-17-paused-realtime-timeline-preview.md`
- 通用工作流：`docs/agent-workflow/PHASE-WORKFLOW.md`

## 真实设备门禁

新机必须完成：应用冷启动、SMB 4K 播放、时间线拖动、详情时间线、连续真实双指放大/缩小、松手恢复播放。无法完成真实双指时必须写“未通过/待人工验证”，不能写“实机通过”。
