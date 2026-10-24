# 2026-10-18 S2 设备恢复检查点

<!-- 本文归档设备 owner 最终只读观察，不构成设备健康、S2 或 Release 通过。 -->
<!-- markdownlint-disable MD013 -->

**修订历史:**

- V26 (2026-10-21): 勘误 marker-rebind 调用栈第 305 行：它定位到 `_inactive_activity_records` 的非 Home 引用检查，不是 305 条记录。

- V25 (2026-10-21): 记录两次只读 Activity 入口都在 identity_before 失败或超时，未读取 activity；补充纯 Host 测试、窄复审和本机 ADB inventory，S2 与整体交付仍 BLOCKED。

- V23 (2026-10-21): 记录 normal-reentry 47 项离线测试和作者外 0C/0R、一次 root GO 后的 UNKNOWN 结果及新进程 as-of 身份；恢复终态仍 UNKNOWN，后续同 PID 日志只读补充计划尚待审核和实施。

- V24 (2026-10-21): 记录同 PID 日志范围补充只闭合当次日志批次、未改变原 UNKNOWN；补记 marker 重绑本地门和 APK 证据，以及唯一设备 attempt 在 `pre_business` 的 UNKNOWN。Activity 原因未证，S2/RC/Final 仍未通过。

- V22 (2026-10-21): 合并本批 phaseTwo UNKNOWN、Host-only activity gate RED/GREEN 与 0C/0R、当日只读设备事实，以及 normal-reentry plan V2 评审通过和两文件实现 Freeze；新实现、行为测试、代码复审与设备 GO 仍未完成。
- V19 (2026-10-20): 收窄 phaseTwo 诊断入口未执行与此前正常启动潜在 NAS 操作的事实范围；其余门禁状态不变。

- V18 (2026-10-20): 记录 phaseTwo 固定四条诊断的新 C5 Freeze、V2+C4 时钟计划复审 0C/0R 和范围内接线授权；行为测试、构建、实现复审及设备门未完成，原启动窗与恢复终态仍 UNKNOWN，R1/S2/RC/Final 仍未通过。

- V17 (2026-10-20): 记录一次授权正常启动及 Window02/03 只读观察裁定；原启动窗、恢复终态仍 UNKNOWN，marker 和 NAS idle 未证明，phaseTwo 尚未 Freeze。

- V16 (2026-10-20): 补充本地诊断工具终审和 5556 最新只读预检；PID 无匹配、设备附加 BLOCKED，S2、RC/Final 与交付仍未通过。

- V15 (2026-10-19): 补记实际 R1 安装与单次恢复观察：安装子门有限通过，可信快照仍有 4 条 WRITING 记录，恢复与 S2 未通过。

- V14 (2026-10-19): 更新 R0 Native/Samba Host、QA/无 seam Debug 工件及其作者外 0C/0R 有限复核；记录 5556 只读 R1 前置证据和首片 tamper 计划冻结，实际恢复、typed JNI、RC/Final 与 S2 仍未完成。

- V13 (2026-10-19): 记录同源 Linux ext4 JVM 的 21/187/1155 三轮通过、用例身份多重集一致及源/冻结输入不变；独立复核仅通过 R0 代码与 JVM 窄门，设备恢复、S2 与最终交付仍未通过。

- V8 (2026-10-18): 记录诊断轮 JFR、独立 Java NIO 原子替换阻断、事后 ACL 限定与 xhigh 最终复核；标明 Resume-02 为历史快照，安装、后续切片和 Git 写入受硬门阻止，交付为 BLOCKED。

- V9 (2026-10-18): 记录用户恢复来源诊断授权、Restart Manager 能力与 MoveFileExW 第 122 次拒绝；ETW helper 仅筹备，拒绝来源未定且 full-JVM 门仍为 BLOCKED。

- V10 (2026-10-18): 记录冻结的受限 ETW helper/wrapper、独立离线准备审核与 OS UAC 等待；capture 未运行，full-JVM 与交付门仍为 BLOCKED。

- V11 (2026-10-18): 记录第二次 ETW 启动后的不完整采集、离线工具门修正与 Windows 系统调查止步；Linux 映射 V1 已通过计划级审核，V2 冻结字段及后续准备仍待完成，交付门未关闭。

- V12 (2026-10-18): 冻结 JVM Host 环境映射计划 V2；同源依赖准备与 Linux JVM 测试未运行，Windows 完整验证门与整体交付仍为 BLOCKED。

- V7 (2026-10-18): 记录组件矩阵与 SMB 回归 GREEN、全 JVM 3 项 fixture 失败、独立审核 Required 和设备预检捕获未知；诊断未运行，软件交付仍为 CHANGES_REQUIRED。

- V6 (2026-10-18): 记录三份生产文件最小修复与 RS-01 定向测试 GREEN，明确 RS02–16 验证未完成、后续计划和独立审核改用 Sol6.1 xhigh，整体交付仍为 CHANGES_REQUIRED。

- V5 (2026-10-18): 记录本地 Astra/C4/C5 计划门、RS-01 真实行为 RED 与最小修复授权；GREEN、设备恢复与交付仍未完成，Web B 未取得裁决。

- V4 (2026-10-18): 更新当前 Web A/B、Plan V7/Test V5 与只读签名检查状态；明确 root kernel 错误和八笔恢复终态仍未知，S2、Freeze 与交付门未关闭。

- V3 (2026-10-18): 追加旧安装包 Manifest/classes6/8.dex/Native ELF 静态启动准备缺陷与条件错误路径、末端只读证据、Astra V6/V4 静态预审及工件绑定审计；限定八笔实际运行归因为 UNKNOWN。

- V2 (2026-10-18): 补录 172 根目录只读观察、设备 UI 取证文件写入、旧 APK 拉取阻断及超时，并记录 Astra 的计划入口与证据分类两项窄结论；根因和设备维护门仍未解决。
- V1 (2026-10-18): 归档正常冷启动及其后单次只读观察、P 计划入口审查与网页中继预检阻断；保留恢复根因和设备终态为待确认。

## 当前状态（2026-10-21）

2026-10-20 的 phaseTwo attempt 实际执行 15 条只读读取后，于 `pre_business` 以 `BUSINESS_ACTIVITY_ACTIVE` 首错停止。原 `result.json` SHA-256 为 `CBF23E155E770099B4D4CF60B7A08833C5EC875076FD113C45CBB35D5440C5B6`，状态仍为 `UNKNOWN`；没有启动 App、安装 test APK、attach instrumentation 或读取 marker。原 attempt/admission、一次预算和锁保持不变，不能由后续 Host 测试或只读事实追认。

原 10-20 [phaseTwo local verification manifest](../../provenance/delivery-20261020/r1-phase-two-local-verification/manifest-draft.json) 仍为 `DRAFT_PENDING_FINAL_IMPLEMENTATION_REVIEW_AND_DEVICE_RESULT`，不覆盖或改写；本日正式证据另存于新归档。

10-21 的独立 Host-only activity gate 使用新 Freeze `C5-R1-BUSINESS-ACTIVITY-HOST-GATE-20261021-32db9a04-V1`，只覆盖离线 controller/test。A03 修复前 RED 以预期错误 `BUSINESS_ACTIVITY_ACTIVE`、exit 1 结束；最终 43 项离线测试 exit 0、1.548 秒，旧 31 项断言保留。两份最终源码 SHA-256 为 `616AC6E60DBE8C1845F4D5CF0804E5BEA5C829C765105BAEA2F7326B11194F5B` 与 `2B854391F81130807227770DA4C621E75BC113F28E73ED99251A5626084FDDDA`。独立复审 `PASS_LOCAL_HOST_CODE_REVIEW_ONLY`、0 Critical/0 Required；复审者未重跑测试。11 项源绑定中 9 项未变，App Debug APK ABC6 与 test APK 96DE 未变并沿用原证据；未重建 APK/Native，也未运行 Gradle。CodeGraph 同步结果 exit 0。上述仅关闭 Host activity gate，不构成设备准入。

今日 scrcpy 首选 `100.66.1.2:5556` 连接失败，备用路由 `100.89.227.112:5556` 连接成功。20 秒无控制录屏的首帧实际显示 Android Launcher；该 scrcpy 观察临时上传 server 90,980 字节，未发送触控或按键、未启动 App。该帧不能证明输入响应、Android 健康、NAS idle 或恢复终态，也不能解释用户此前看到的黑屏。PNG/MKV 保留在 `tmp/data/delivery-20261021/`，未复制到归档；receipt 与原字节 JSON 索引见[本日归档](../../provenance/delivery-20261021/activity-gate/manifest.json)。

normal-reentry Launcher 前，同一路由 `pidof is.xyz.mpv` 返回空、exit 1，旧 PID `55760` 不可套用。包身份采样的 `user0`、boot ID `4c69afd1-16e1-4c18-8509-8c1903427cde`、Android ID SHA-256 `5AFBEA618C64452B9B07FB723F57874342FD4EF615ACC30783B26D4716A9B192` 和 ABC6 Debug APK 与原记录相符，但总命令窗口约 43.5 秒，超过 40 秒限值；状态 `READONLY_FACTS_CAPTURED` 只记录该时点事实，不是新鲜准入。先前 health wrapper 使用 PowerShell 自动变量 `$args`，声明 argv 未能证明实际传入；ADB help 结果不构成设备失败。Python 3.11 uv trampoline 在启动子进程前失败、设备读取为 0；本地离线测试使用已装 Python 3.13.7。

normal-reentry plan V2 `tmp/data/delivery-20261021/r1-normal-reentry-plan/plan-v2.json` 经作者外计划评审 `PASS_PLAN_FOR_IMPLEMENTATION_FREEZE_ONLY`、0 Critical/0 Required，R01 已关闭；实现 Freeze `C5-R1-NORMAL-REENTRY-20261021-32db9a04-V1` 限定两个新 Python 文件和离线测试。最终源码 SHA-256 为 `4CC7F4761192473BF37903FD9F22DC2782CBF98195E92706DE2209A323C8BD53` 与 `F2E064AAF3385C7BB60A9445EFC5EEA0D9AD3A18631343DDC86AAE3946196149`；47 项离线行为测试 exit 0、25.433 秒，独立代码复审 `PASS_LOCAL_NORMAL_REENTRY_HOST_CODE_AND_BINDINGS_ONLY`、0 Critical/0 Required。root GO 后仅执行一次 normal Launcher。外层调用时间为 `2026-10-21T02:33:47.4426103Z`–`02:34:10.5813881Z`，23.134 秒、exit 1；result SHA-256 `9A0EA65707D0C9B80674EA74927C14B7F2285EA3D3B7F83D4806199FD83F0205` 状态 `UNKNOWN`，首错 `RECOVERY_LOG_SCOPE`、阶段 `post0_logs`。本次仅观察到 PID `5361`/startTicks `13219078` 的 as-of 身份，无 `postRegistry`；恢复终态 `UNKNOWN`，NAS idle `NOT_EVALUATED`。不构成恢复或系统健康通过。

随后同 PID 日志补充实际执行三条只读命令，外层 1.682 秒、exit 0，结果 SHA-256 `B1DCDC50794D3683FF49EA7B9AE33432E5203D32CB96444530C0B9E573DEC502`，仅为 `AS_OF_LOG_FACTS/LOGGED_SINGLE_BATCH_CLOSED`。26 个事件中的原四条记录各见 preparation/native_return code 0、response code 20、retained；clear 为空，retained 为 1–4。原窗口及 upper relation 仍 UNKNOWN，未做 Registry/NAS 后验验证，不能救回旧 UNKNOWN。详见[log-scope 归档](../../provenance/delivery-20261021/log-scope/manifest.json)。

独立 marker 重绑计划 SHA-256 `1052A7B18CA6D94DFAAA13959243E919FBF15274E7EBFBB1A6A72550F44CBCAB` 经作者外 0R 计划审核并以 `3E36522A4A9A5CA3A5FDF3E5926CDC0BD4E5514FA7DFAD3E8293749E881A4763` 冻结五个测试/runner 文件，只绑定新 PID `5361`/startTicks `13219078` 与 scope。Kotlin RED 后 GREEN 中 parser 43 与 admission 94 是两组独立测试；Python 45 项通过。TaskGraph 和最终代码复审分别为 0C/0R；AndroidTest APK 标准离线构建 58 秒、58 tasks（4 executed/54 UP-TO-DATE），test APK SHA-256 `A6C3F93546DC84E8DB42E4E066440093CDD2409BFF7E9DC961DF8C7003C8FB28`，生产 ABC6/Native 未变。`packageDefaultQa` 不在 task graph。

唯一 marker-rebind root GO/admission 后执行 12.528 秒、exit 2；result SHA-256 `F1B96A3DD53AA6341D5D50ADFD20B3E6F0633530E2467689EC76FF4A2BF37D36`，为 `UNKNOWN/BUSINESS_ACTIVITY_ACTIVE`、停止在 `pre_business`，15 条前验读取均 exit 0。前 HMAC 核实原四条 Registry；调用栈定位到 `_inactive_activity_records` 第305行的未被同一 ActivityRecord 包围的非Home引用检查；原raw及具体component未知。没有 post Registry 验证；未安装 test APK、未 attach JNI/instrumentation、未读取 marker、未清配置或 Registry。下一步只准备最小 Activity 白名单只读定位，尚未实施或审核；不改 guard、不重跑旧预算。见[marker-rebind 归档](../../provenance/delivery-20261021/marker-rebind/manifest.json)。R1/S2/RC/Final 仍未完成，`GATED_CANDIDATE_SHA=NOT_CREATED`、`UNATTENDED_MULTI_ENDPOINT_DELIVERY=BLOCKED`。

随后尝试两种只读 Activity 证据入口，均未取得 activity 内容。`r1-activity-evidence-01` 的最终源码 SHA-256 为 `5097D45BE18E20CBA3D04E3BE25E5F1DE31FD1653841CE014280210F7DD35415`，4 项纯 Host 测试 exit 0、0.083 秒；作者外方法/代码复审 SHA-256 `E9AC6945C9C0FDE05102492497E7A0F0BFEB0A09C4405BA1D0E149019633C400` 为 0 Critical/0 Required。唯一入口 2.514 秒、exit 1，结果 `DE5E30D40D163EA5C1B5A79DD66907A1C9F463CCC5E57024DFEB90F83D9EFA4F` 为 `UNKNOWN/IDENTITY_SCHEMA_OR_USER_PID`、停于 `identity_before`；12 字节 stdout 经离线 SHA 比对等于 `USER\n0\n\nPID\n`，没有 App PID 值，原因未知。

`r1-system-activity-evidence-01` 不依赖 App PID；源码 SHA-256 为 `B854B9C65BA46C65735D9AE69609A3309A8267E60C65C33601525B20FA862F3D`，4 项纯 Host 测试 exit 0、0.028 秒；作者外方法/代码复审 SHA-256 `B3B2C452FDFCE52E3EF032F31FD6785E193B6F57E4047C515FAF74315808986D` 为 0 Critical/0 Required。唯一入口 8.199 秒、exit 1，结果 `FB4ED34B535FCEC03B2417C2A361AA88A537288EB026EBBDEB4126A197913219` 为 `UNKNOWN/COMMAND_TIMEOUT`、停于 `identity_before`；未读取 activity，也没有 `firstReject` 数据。

随后取得的本机 `adb devices -l` inventory（SHA-256 `9E64E14917674D42285DE8CFFD7C7E61D37037CAED03F57961F48EE64C993AA5`）未发 device shell：`100.89.227.112:5556` 显示 `device`、`100.66.1.2:5556` 显示 `offline`，在线不等于 shell 可用，不能据此归因 Windows 内存或 NAS。三项旧 UNKNOWN 与一次预算均未重开；未安装 App/test APK、未 attach JNI、未启动 App、未修改 SMB/NAS。详见[activity-evidence 归档](../../provenance/delivery-20261021/activity-evidence/manifest.json)和[system-activity-evidence 归档](../../provenance/delivery-20261021/system-activity-evidence/manifest.json)。设备门仍受身份前置失败/超时阻断，`GATED_CANDIDATE_SHA=NOT_CREATED`、R1/S2/RC/Final 与整体交付 BLOCKED。

## 2026-10-20 状态快照（V19；历史记录）

R1 受限只读诊断工具独立终审为 PASS_LOCAL_DIAGNOSTIC_TOOL_ONLY_0C_0R，三项 Required 已关闭；Native Host 三组 strict warnings/ASan/UBSan、Kotlin 解析器 43 项通过。标准 :app:assembleDefaultQaAndroidTest 用时 39 秒，独立后验确认目标 QA 的 25 项任务（不含 AndroidTest）均为 UP-TO-DATE；本次 Gradle 共 58 项 actionable tasks，其中 7 项 executed、51 项 UP-TO-DATE；test APK SHA-256 为 5752408AAEBB223F1DF5AE4705175F542423735B160B107F244C3DB13E7201D2，wrapper SHA-256 为 D69FBCEA7C123771FD5A5BC55E03F7E346EB64D9A67BB8332EB65A7C3D389448。这只是本地工具和 APK 构建窄门，不是实际 instrumentation、设备诊断或交付通过。QA 初始 banner 误判已由独立裁定纠正，原记录保留且未重跑；首次真实 Host RED 和前置 NOT_RUN 保留。File.Replace 首次空 path 参数已修正，后续文件占用失败的来源仍 UNKNOWN。

2026-10-20 07:58:49Z，唯一一次授权的正常 Launcher 冷启动已实际发生：`is.xyz.mpv/.home.HomeActivity` 返回 `Status: ok`、`LaunchState: COLD`、exit 0；一次性预算永久消耗。独立裁定只确认 Launcher 调用成功，不确认启动前设备事实足够新鲜，也不确认恢复终态。原观察窗截止为 08:01:49.421172Z；窗内 PID/post 尝试未完成真实采集，正确采集器于 08:01:55.8959879Z 才启动、08:01:58.704387Z 左右结束，超出截止约 6.475/9.283 秒。该迟到快照只确认其采样时点原四条可信记录、583 字节 Registry（SHA-256 `4cc74259c6c4ba93ea3af5f5d91d51214248b62cd7b65dfe54cd3b1139e728f4`）、key 与 SMB 配置稳定；marker 未读，没有批次或 Native 调用终态证据。原 180 秒启动窗保持 `UNKNOWN`，不能由后续只读窗口追认。

Window02（08:15:43Z 起）首末只读身份为同一 PID `55760`、startTicks `6527092`、UID `10100`、cmdline `is.xyz.mpv` 和 boot ID。`SmbRecovery` 日志命令 exit 0、输出 0 字节，但实际参数为纯整数 `-T 1792482821`。AOSP 实现把全数字参数解析为 tail 行数，故所声明 epoch 时间下界未证明；也未证明该参数导致零行。Window03（08:35:59.823121Z 起）在独立窗口内完成 5 条只读命令，均 exit 0、未超时/截断，首末身份一致；实际 argv 已改为 `-T 1792482821.000`，结果仍为 0 行、0 字节。该结果只表示此筛选未取得可用日志；恢复终态仍 `UNKNOWN`，NAS idle 为 `NOT_EVALUATED`，没有授权 Window04。

Local R1 工具和 test APK 构建窄门结论仍只属于本地验证；test APK（SHA-256 `5752408AAEBB223F1DF5AE4705175F542423735B160B107F244C3DB13E7201D2`）尚未安装，当前 ABC6 是 Debug 包。phaseTwo V1 草案及其 0C/2R 评审继续保留为历史；V2 拟稿与 C4 时钟澄清经作者外计划复审为 0C/0R，新 C5 `C5-R1-EXACT-FOUR-PROCESS-REBIND-20261020-32db9a04-V1` 已冻结六条辅助路径的 L2 接线范围。接线实施获准并在推进；行为测试、标准构建、实现复审 0C/0R 和新鲜组合设备准入尚未完成。计划复审不是代码、构建或设备 PASS。静态源码复核仍确认 F02/F03/T01/T02；F02 的 Manager 所有权子结论有反证需收窄，F01 旧默认覆盖问题已有变化但 S2/19 Ignore 未关闭。

因此本轮没有形成正式设备诊断 PASS；原启动窗和恢复终态仍 UNKNOWN，NAS idle 未评估。新 C5 只授权冻结范围内的实施，R1、typed JNI/S2 未通过，S3–S8 未完成，`GATED_CANDIDATE_SHA=NOT_CREATED`，RC/Final 未完成，整体交付仍 BLOCKED。phaseTwo 诊断尚未执行，未由诊断入口发起 marker/temp 或 SMB/NAS 读写；此前正常启动可能按原机制发生 NAS 操作，其实际过程未知。未运行 instrumentation，也未再次启动 App。phaseTwo 当前计划与冻结依据见 [固定四条只读诊断计划](../plans/2026-10-20-r1-exact-four-process-rebind-plan.md) 和 [证据清单](../../provenance/delivery-20261020/r1-phase-two-plan/manifest.json)。启动及 Window02/03 脱敏证据副本与来源哈希见 [R1 启动观察证据清单](../../provenance/delivery-20261020/r1-boot-observation/manifest.json)；本地工具证据见 [R1 诊断证据](../../provenance/delivery-20261020/r1-diagnostic/evidence-report.json) 与 [证据清单](../../provenance/delivery-20261020/r1-diagnostic/manifest.json)。

### 2026-10-19 状态快照

专属 ext4 项目镜像使用 Linux OpenJDK 17.0.19。21 项定向、187 项 SMB 回归和完整 1155 项均 exit 0，failure/error/skipped 均为 0；完整任务实际为 `:app:testDefaultQaUnitTest`，没有 filter、exclude 或 init skip，完整套件为 171 suites。独立复核直接比较 Windows 与 Linux 的原始 XML，(suite, classname, testname) 多重集完全相同；此前 RS08、RS10、RS16 三个失败用例本轮各执行一次并通过。

此前 ext4 离线 `21-01` 因无缓存的 AGP/Kotlin 插件版本而配置失败，`21-02` 因缺 `kotlin-build-tools-impl:2.2.21` 在 `:app:kotlinBuildToolsApiClasspath` 配置失败；两轮均 exit 1、0 tests，原结果分别为 [21-01](../../../tmp/data/delivery-20261018/recovery-startup/jvm-linux-ext4-map-01/linux-matrix-21-1019-01/result.json)（SHA-256 `45F35F0E6343DBDF162615A11C1F516D7D38D111CC461C46B254E7316C2312C1`）和 [21-02](../../../tmp/data/delivery-20261018/recovery-startup/jvm-linux-ext4-map-01/linux-matrix-21-1019-02/result.json)（SHA-256 `E76030210AA74A9578C666BD7926BB2F86888EEA18A31D3B211F450D5A7F5703`）。它们是分开的环境准备失败，不计测试结果，也没有被 21-03 的通过覆盖。

输入核验为 1914 个源文件、165607815 字节，8 项冻结输入未变。完整运行后源验证结果 SHA-256 为 `81EE95CB2F5FD523F3843795B35C1615D58A9959D47161B03E9FC37F07DAE0E2`。独立复核结论为 `PASS_R0_IMPLEMENTATION_AND_LINUX_EXT4_JVM_ONLY`、0 Critical/0 Required，范围仅含三份生产文件、RS01–16 测试和这三轮 JVM 证据。证据见 [清单](../../provenance/delivery-20261019/manifest.json)、[测试摘要](../../provenance/delivery-20261019/jvm-host-ext4-summary.json) 与 [R0 独立复核](../../provenance/delivery-20261019/r0-implementation-jvm-final-review.json)。冻结映射计划 V4 未改，SHA-256 为 `73AA6639993FF125121FAFF87DD29F0C1F4ED5BC50E00C4EAF32C12D93AAB2E0`。

这只关闭 R0 代码/JVM 与 Linux ext4 Host 验证门。原 Windows full JVM 1155 项中的 3 个失败保持不变，旧 9p/NTFS 配置期失败仍为 0 tests；没有证据证明 Windows 已修复或 Android 已通过。

R0 Native Host 实际 exit 0、16 项 PASS；Native identity 矩阵 56/56、0 failure。Samba 本地短目录隔离 Host fixture exit 0；testparm 生效配置仅包含 loopback 绑定，实际监听为 `127.0.0.1:1445`，167 次运行快照后 owned 进程与监听均清零，166 个复制输入的前后映射一致。此项是本地 fixture 验证，不是 NAS 或设备验收。之前的 E/v9fs `0777` 权限失败为 exit 1、0 项业务测试；长 ext4 路径下 Unix socket 超长失败也保留，`smbd -d 3` 明确输出 `messaging_dgm_ref failed: File name too long`。不删除旧失败目录或日志以重置历史。

QaSeam QA 与无 seam Candidate Debug 通用 APK 构建均 exit 0。无 seam Debug APK SHA-256 `ABC6AA7C0A0921459D5DF5AF8F721BE764C385A616C2732F192644528463080D`（45,380,405 字节），QA APK SHA-256 `4640FD0971714B9C5E5465837B6425E64762B2910767041D7D35DFD048917DEE`，QA test APK SHA-256 `12A200C14BE5C926D34CD0E87ED9C48390FDE33CAB98978905E9BB01FDDDE069`。候选 `libplayer.so` 在 Native build、`jniLibs`、APK 三处哈希一致；40 个已打包 Native 条目均与当前输入绑定。仅 x86_64 完整播放器 Native 得到核验，其他 ABI 身份未验证。无 seam Debug APK 不是 RC，也没有 `GATED_CANDIDATE_SHA`。

作者外 Sol6.1 xhigh 最终复核为 `PASS_R0_LOCAL_AND_DEBUG_ARTIFACT_LIMITED`、0 Critical/0 Required；42 项原始工件、40 个 APK Native 条目及 1313 项当前 Native 记录均经独立核对，无摘要/大小不符。复核仅覆盖 R0 本地门与指定 x86_64 无 seam Debug 工件，不是 RC、真实恢复或最终交付 PASS。链接输入 prefix `libmpv.so` SHA-256 `24B8C4F3408469C44F459172A0B814A0BB494A720F6EE06CEA4176817CE42E5C`（6,768,304 字节）的构建历史 `NOT_LOCATED`；包内既有运行库 SHA-256 `D06B50B33123E64C54F4190A97EF34E6B24BE2E029383D4AA11595AACEBAB30D`（8,224,912 字节）与构建前保全字节一致，并沿用 `timeline-v2-stage0b` 来源记录。复核未将该差异列为本次 R1 新增阻断；正式来源声明与 RC 来源仍未闭合，不据此声称第三方重建或完整历史来源 PASS。复核证据见 [独立本地工件审核](../../../tmp/data/delivery-20261018/recovery-startup/r0-native-build-1019-01/independent-r0-local-artifact-review-sol61-xhigh.json)（SHA-256 `779B63A9C1E2337EA1BA80C604CEE11D2DCF9BA4494AC28A7F1EA6DBF2C6DA4E`）。

2026-10-19 08:52:52Z 的 5556 只读采样（03，结果 SHA-256 D898769AB78FE3F0E98726804A0F020CDC85F454B84A8DAFF079ECFEB9C628AB) 当时核对设备/Android ID、旧 APK、8 条 Registry 的 HMAC 与稳定性、939 字节 SMB 配置及 idle；未读取当前 Android 用户，且早于实际安装窗口。02 的 UNKNOWN 仍按原归属保留。

实际安装窗口改由备用 100.66.1.2:5556 路由访问同一实例；上传后、PM 安装前 15 条只读门全 exit 0。无 seam Universal Debug APK（SHA-256 ABC6AA7C0A0921459D5DF5AF8F721BE764C385A616C2732F192644528463080D，45,380,405 字节，versionCode 8046）完整上传并回读一致；标准 pm install -r exit 0、Success，安装后 base.apk 摘要/大小相同，firstInstallTime 保持 2026-07-30 08:37:54。安装子门作者外审核为 PASS（0C/0R）。首次主路由 streamed install exit 1 且 stdout/stderr 捕获缺口仍保留；主路由 180 秒整包 push 超时、文件缺失，后续 key 读取 UNKNOWN。两个 256 字节探针都成功，不足以归因压缩。PackageInstaller 历史项未 commit、已 abandoned，进度 0.0577659、appPackageName=null；旧 NO_TARGET_SESSION_IN_DUMP 摘要漏项已补充关联，不推断根因。

唯一一次普通 is.xyz.mpv/.home.HomeActivity Launcher 冷启动于 09:54:43Z，Status: ok、LaunchState: COLD，PID 9073。PID/时间限定日志中 8 条均有 preparation/native_call/native_return，native_return 全 code 0；response 顺序为第 1 条 code 0/count 0、第 2–5 条 code 20/count 1、第 6–8 条 code 0/count 0。仅记录 1、6–8 有 cleanup_confirmed，共 4 条；记录 2–5 retained。batch_complete code=0 count=4 不是 8 条清退证明，原压缩业务成功仍 UNKNOWN。

10:07:40Z 只读采集确认新 APK 身份及可信残留快照：Registry 583 字节、SHA-256 4cc74259c6c4ba93ea3af5f5d91d51214248b62cd7b65dfe54cd3b1139e728f4，HMAC/schema 与前后稳定性有效，count=4；配置 939 字节、SHA-256 e484bb3362d021e7fb154c03f170ba71b3f3f209a3bcb530faa5b21d64584998 且稳定。4 条均为 COMPRESSION/WRITING、generation 2–5、mappingCount=1；subsetMembership=UNKNOWN，root/NAS 绑定与 idle 未评估，非零 marker 摘要不是恢复授权证明。post-empty helper 未运行。采集器作者外审核仅 PASS_LIMITED_RETAINED_COLLECTOR_REVIEW（0C/0R），不是软件验收。结果与审核副本见 [R1 证据目录](../../provenance/delivery-20261019/r1/)。

四条残留的只读诊断草案 V1 独立审核为 CHANGES_REQUIRED（0C/1R）：现有 smbReadText 只允许 .txt，不能读取 marker；方案未实施。Native factory/guard 符号导出不是 wrapper 构建或设备加载证明；V2 test-only wrapper 仍在补审，不当作可用入口。本轮没有 instrumentation。

新的 [S2 首片 marker tamper 补充计划](../plans/2026-10-19-s2-fault-matrix-supplement-plan.md) SHA-256 为 `A4674698FF4EB02718F8BE8531B6B7ED79EB8E260FB22F2468166BF32182A18B`，冻结引用 `C5-S2-FIRST-TAMPER-20261019-32db9a04-V1`，原父 Freeze/X 不变。仅首片在 R0 本地/包、R1 和 typed JNI 前置门全部通过后可实施；其他 18 项仍是候选、未授权。计划冻结不代表实现、设备测试或 S2 PASS。

实际 R1 安装子门有限通过，但冷启动后仍有 4 条可信 Registry 记录，整体 R1=CHANGES_REQUIRED，整体交付仍 BLOCKED；原压缩业务结果 UNKNOWN。typed JNI 未运行；S2 仍受 R1/typed JNI/故障矩阵门阻断、未通过验收；S3–S8 尚未进入实施/验收；T01 提前顺序例外已被硬停条件否定，仍仅为未来草案、未实施；RC/Final 未完成。GATED_CANDIDATE_SHA=NOT_CREATED，UNATTENDED_MULTI_ENDPOINT_DELIVERY=BLOCKED。post-empty helper、instrument、第二次启动、QA 安装均未执行；授权正常恢复已执行 4 条可信 Registry 清退及对应远端收尾；未手工清理剩余 4 条 Registry/远端残留，未修改 key 或 SMB 配置，未额外执行 S2 夹具业务写入。没有全 record NAS 快照，不能推断所有对应远端对象均未变化或均已清理；原压缩业务结果仍 UNKNOWN。2026-10-19 当次观察时设备运行 PID 9073；一次只读 am help exit 255 未显示精确 --no-restart 字样，不能据此推断设备不支持该选项。R0 有限 PASS 与历史 Windows 失败保持原结论；R1 源证据 SHA 见 [R1 证据目录](../../provenance/delivery-20261019/r1/)。

### 2026-10-18 状态快照

此前设备只读观察显示 5556 上旧 APK、8 条 Registry 与 SMB 配置哈希保持不变；旧包启动前准备缺少 Native 根/恢复目录已由静态证据确认，但 8 笔记录是否实际进入 Service/JNI、逐笔返回、残留与终态仍 UNKNOWN，不判定压缩失败或恢复成功。S2 可信空 Registry/idle 门仍未关闭；本轮设备预检捕获中断，不能提供部署准入证据。

独立官方 CUA 工作通道已恢复，但 root 原 kernel 初始化的 os error 3 仍存在，实际缺失目标 UNKNOWN；不能声称某个文件已修复。Plan V7/Test V5 的 Astra high 独立预审为 PASS_PLAN_ONLY / 0C / 0R；Astra 对正式冻结计划的复核为 PASS_FROZEN_PLAN_ONLY / 0C / 0R（均仅限计划，root 收到摘要而非原始工具转储）。root 的 C4 为 IMPLEMENTABLE，正式 V1 计划已 C5 FROZEN。后续计划和独立审核统一使用 gpt-6.1-sol xhigh；既有 Astra 结论保留原归属，代码使用 Sol6.1 high、测试使用 Sol6.1 medium、文档与设备使用 Luna6 max。Web A 仍为 CHANGES_REQUIRED；Web B 输出不完整，未取得正式裁决，网页不再阻断当前切片，保留为大阶段及推送后审核。

RS-01 真实行为 RED 后，三份生产文件最小修复已完成，RS-01 定向测试 GREEN。组件矩阵与 SMB 回归通过，但全 JVM 运行仍有 3 个 fixture 失败。后续 JFR 诊断轮定位到 Windows 原子替换的 `AccessDeniedException`，独立纯 Java NIO 探针也在第 64 次替换失败；这没有证明拒绝操作的 actor，也不是原 full-01 三个失败的直接 JFR 捕获。最终 Sol6.1 xhigh 审核为 `LOCAL_CODE_TEST_GATE=CHANGES_REQUIRED`（0 Critical/1 Required/0 Optional）；Windows 原子替换稳定性硬门为 BLOCKED，安装、后续切片和 Git 写入仍停止。第二次实时采集不完整后，主编排已停止第三次 UAC 与新的 Windows 系统级试验；这不是暂停整个交付，验证转向同源 Linux JVM Host 路线准备，整体交付仍为 BLOCKED。

## 2026-10-18 历史治理与设备状态

- 正式 Web A 使用精确 AProject 的 Project-only memory、普通 Chat 与 GPT-6 + Pro；干净 Chat 为 6ad46a49-911c-83e9-b771-1cfd37fb98f5。13 项输出完整性检查完成，三次全文稳定核验一致；不代表软件运行通过。设计结论为 CHANGES_REQUIRED：D1 生产接线、D2 取消、D3 可信清退、D4 R1 来源升级合同仍需处理。答复 .ai/handoffs/c2-recovery-startup-20261018-web-a-response-v1.md 的 SHA-256 为 9D872B6ED62ED53ECC070BDD2018D630ED291301E6A1E9738B42ECC81829560A；metadata .ai/handoffs/c2-recovery-startup-20261018-web-a-response-metadata-v1.json 的 SHA-256 为 DFEE10D93D173ACE71B08AB516EFB5209F75CC672766C7F5C0CC9653D47DBBA8。
- 旧 A Chat `6ad46839-a588-83e9-95af-89c349ae713b` 带有 4 个内容未知的 TXT 附件，状态为 NOT_ACCEPTED，不采用该会话。长 paste 自动生成 TXT 不能证明输入法丢字，短草稿继承现象也没有证据归因给用户。
- 用户曾授权本地 Astra 审核切片、网页审核大阶段。Plan V7/Test V5 经 Astra high 独立预审为 PASS_PLAN_ONLY / 0C / 0R，冻结计划复核为 PASS_FROZEN_PLAN_ONLY / 0C / 0R（root 收到摘要，非原始工具转储；均仅限计划）；Local C4=IMPLEMENTABLE。正式计划 [V1 Freeze](../plans/2026-10-18-recovery-startup-remediation-plan.md) 已冻结 C5-RECOVERY-STARTUP-20261018-32db9a04-V1 与 X-RECOVERY-STARTUP-20261018-32db9a04-V1，草案 V7 未改。后续计划和独立审核统一使用 gpt-6.1-sol xhigh；原 Astra 结论保留原归属。代码使用 Sol6.1 high、测试使用 Sol6.1 medium、文档与设备使用 Luna6 max。
- Web B 最近两次输出不完整，未取得正式裁决；retry2 输入超时且未点 Send。未知草稿已由官方通道重绑并 markHandoff 保留，网页工作已停止。网页不再阻断当前切片，保留为大阶段及推送后审核；历史 relay v96/fence5/BLOCKED 未改，临时 fence6 已释放，后续网页最低 fence7。
- RS-01 初始 RED 证据保留：1 test、1 failure、0 errors、0 skipped，exit 1；编译、有效 JSON code 20/空残留及 11 项参数前置断言通过。实际仅调用 recover，可信旧记录仍为 1 且 digest 未变；预期 addRoot→recover 并可信清退，是真实行为 RED，不是测试通过。RED 快照 SHA-256 为 7B4766BE10D85C3A00F81DB917E014EBE0D8E41F9C35464EA944DA75DB5C1A27；结果见 tmp/data/delivery-20261018/recovery-startup/r0-red-01/result.json 与 tmp/data/delivery-20261018/recovery-startup/r0-red-01/test-results/TEST-is.xyz.mpv.smb.SmbRecoveryServiceTest.xml。
- 三份生产文件最小修复已完成：App `20B50...5289`、Service `316833...098C`、Repo `7487FB...EBF4`。RS-01 GREEN 为 1 test、0 failures、0 errors、0 skipped，exit 0；7 项输入前后相同。不可变测试快照 SHA-256 为 `52508BC0F30E8AA8E2AF21BA9B5287F3950120145DA54AE8EF6F4E8015440887`。单次 Kotlin IC 异常在同次调用自动回退完整编译，trace 已保留；未手动重跑或清缓存。结果和报告见 `tmp/data/delivery-20261018/recovery-startup/r0-green-01/`。
- RS01–16 组件矩阵为 1 suite/21 tests/0 failure/0 error/0 skipped，exit 0；SMB 相关回归为 15 suites/187 tests/0/0/0，exit 0，当前测试源 SHA-256 为 `6A34D96D24A11C1B6D6C57186BF19318C194188CB6B11202D74D8558267B8E06`。这两项定向结果不替代全 JVM；归档副本与来源绑定见 Recovery Validation manifest。
- 全 JVM `r0-jvm-full-01` 终态为 171 suites/1155 tests/3 failures/0 errors/0 skipped，exit 1。RS16、RS08、RS10 的 fixture 在 Service 执行前调用 `appendRecord begin/authorize` 时返回 UNKNOWN=99；生产 `writeUnlocked` 捕获 IOException 后映射为 99。原始 IOException 未记录，具体失败操作与 Windows 原因 UNKNOWN，不归因于内存、磁盘、Defender 或锁，也不能据此判定为生产恢复缺陷。
- `r0-jvm-io-diagnostic-01` 终态为 171 suites/1155 tests/3 failures/0 errors/0 skipped、exit 1；worker 的 JFR 覆盖该诊断轮 3 个匹配写入事件（RS01/RS16/RS12），均为 `AccessDeniedException`，调用链至 `WindowsFileCopy.move → Files.move → SmbRecoveryRegistry.writeUnlocked:455` 的 `ATOMIC_MOVE + REPLACE_EXISTING`。JFR message 为 null；418 个父目录 fsync 与 44 个 key-existence 探测已排除。JDK 21 源码映射到 `MoveFileEx`/`ERROR_ACCESS_DENIED`，但不能确定阻止者；这些事件不是 full-01 三个失败的直接捕获。
- `r0-windows-atomic-isolation-01` 纯 Java NIO 单轮探针在 64 次原子替换时遇到 `AccessDeniedException`，此前 63 次成功，exit 2；没有重试、等待或回退。目标文件保留第 63 轮、临时文件保留第 64 轮；源码、断言及 7 项生产/测试/Freeze 输入不变。Defender 两个查询窗口为 `NO_EVENTS`，不能据此排除 Defender。事后只读 ACL 元数据仅能说明 owner 匹配当前用户且所见适用规则为 Allow；有效访问、token 组标记和阻止者仍 UNKNOWN，不能称 ACL 正常。
- 最终 Sol6.1 xhigh 独立审核为 `LOCAL_CODE_TEST_GATE=CHANGES_REQUIRED`，0 Critical/1 Required/0 Optional；Required 是 full-01 验证门未关闭，不等于已证实生产恢复缺陷。审核核验 17 项工件哈希与 7 项源码/Freeze 输入；其静态行为审查未发现额外 Required。`WINDOWS_ATOMIC_REPLACE_STABILITY_GATE=BLOCKED`，安装、后续切片与 Git 写入停止；整体不是软件 PASS。
- 用户恢复 Windows 来源诊断授权后，`r0-restart-manager-capability-01` 确认自建 child 的真实 PID，Start/Register/GetList 分配与 End 释放正常，child 正常退出。`r0-restart-manager-observed-01` 的唯一 C# `MoveFileExW(REPLACE_EXISTING)` 观测第 122 次首次返回 false，此前 121 次成功；下一语句读到缓存 Win32 错误 5，NTSTATUS 未观测。失败前两次采样、失败后一次 Restart Manager 查询均 code 0/count 0；一项采样跨越失败时刻，采样线程已 join、End 为 0。未定位因果 actor，也没有通过重试或回退规避失败。结果见 `tmp/data/delivery-20261018/recovery-startup/r0-restart-manager-capability-01/result.json`、`tmp/data/delivery-20261018/recovery-startup/r0-restart-manager-observed-01/result.json`；基线与输入绑定见 `tmp/data/delivery-20261018/recovery-startup/windows-denial-source-01/baseline.json`、`tmp/data/delivery-20261018/recovery-startup/windows-denial-source-01/source-inputs-start.json`。
- 缺少 `-Mode` 的安全 preflight negative control exit 1（未知参数），显式 `-Mode` positive control 为 17 PASS。第一次 UAC child exit 1、未进入 wrapper，原始 stderr 未保留；经 dry-run 与审核修正入口后，第二次 UAC entry/child 均 exit 0。实际 `tmp/data/delivery-20261018/recovery-startup/windows-kernel-file-realtime-helper-01/run-capture-078494e127844ad49a605d7ebe3719fd/result.json` 为 `INCOMPLETE / ACTUAL_BUFFER_OR_FILEMODE_BOUND`：Phase=SETUP、Armed=false、ProbeOperations=0；ETW StartTrace 后 StopResult=0、StopAttempts=1，无原子 probe、Rows=0。官方查明 OS 默认 `STOP_ON_HYBRID_SHUTDOWN` 额外位不是文件输出；后续离线工具显式请求 `0x10400100` 并继续严格等值，未再运行 capture。启动绑定见 `tmp/data/delivery-20261018/recovery-startup/windows-helper-launch-binding-01/result.json`。
- 修正后 `KernelFileTrace.cs` SHA-256 为 `A9BE258373688D3F4A02F41881C72418EF445551524F2E3A0D9E8127004877A3`；Sol6.1 medium 离线独立验证 42 项与 17 项 metadata 均 PASS，Sol6.1 xhigh v2 复核为 `PASS_OFFLINE_READINESS_ONLY` / 0C / 0R，报告 SHA-256 `C69859E3278A034FDD807D4A06F4C0CA745A66517FF094AC9EA5E9885D640E40`。这些只证明离线工具准备，不是应用修复、实时采集或软件 PASS；工具状态快照见 `tmp/data/delivery-20261018/recovery-startup/windows-kernel-file-realtime-helper-01/mode-guard-fix-01/tool-state-paused-20261018-01.json`。
- Windows 系统级诊断目前已停止第三次 UAC 与新试验；这只停止该路线，不暂停整个交付。独立 xhigh 认为项目验证门不限定 Windows-only，也没有 ext4 硬门；Linux JVM-on-9p/NTFS 的同源码、同完整测试可作为 Host 证据，但不能证明 Windows 已修复、物理隔离或 Android 验收。WSL 17/25、Linux SDK 35/36 与 Gradle 9.3.1 可用。环境映射计划 V2 `docs/superpowers/plans/2026-10-18-jvm-host-environment-mapping-plan.md`（SHA-256 `064ABD27393ADE988FB7BC5024045D507464F88CB9FD1A682D476DCEE58049DD`）已按 `C5-JVM-HOST-MAP-20261018-32db9a04-V1` 冻结；Sol6.1 xhigh 对 V1 计划级审核为 `PASS_PLAN_ONLY` / 0C / 0R，Local C4 为 `IMPLEMENTABLE_ENVIRONMENT_MAPPING_ONLY`。输入与产品范围不变；Linux 依赖和同源快照准备、Linux JVM 测试仍未运行。full-JVM Windows 结果仍为 171 suites/1155 tests/3 failures/0 errors/0 skipped、exit 1，actor UNKNOWN，`GATED_CANDIDATE_SHA=NOT_CREATED`，RC/Final 未完成。
- 设备预检为 `UNKNOWN_CAPTURE_ABORTED`：5556/5551 因本地 PID 变量冲突和裸 `false` 处理错误导致结果丢失；这不是设备失败或已核实。5555 的一次 connect 命令 exit 0，但原始连接输出未保留；get-state exit 1 `not_found`，未查询身份或包。设备写入为 0，R1/S2 均 `NOT_RUN`，不构成当前部署准入；脱敏摘要与源 SHA 见 Recovery Validation manifest。
- 5551 在线且属于另一独立实例，该实例已有授权；5555 主动拒绝连接。helper01 的转换操作在 15 秒超时，证据保留；helper02 仅完成一次只读检查。PM 持久化的 signer fingerprint 为 `09105c54ed0bb5ed979c5ac18bd3be5cf5506c7c18fe2813527fdc87cfe41347`；目标旧 APK、PM 与 XML 前后稳定，backup 前后均不存在。该结果不构成完整旧 APK 签名验证，也不证明升级、R1 或 S2 通过。
- 签名检查 JSON `tmp/data/delivery-20261018/browser-repair-01/device-preflight/old-apk-signature/packages-xml-signature-02/packages-xml-signature-evidence.json` 的 SHA-256 为 `AC8AEC7E121EF34778DE4EFCD412C3DD17F4527575CFE8906567F94126FEC70C`；关联 TXT 证据 SHA-256 为 `A1639FBCBD5F22F3CB0E4AEF96A0FB693AD8DFDB946235C847F9C6F7C6E0D1F7`。
- C6 Issue [#22](https://github.com/YAQINHUANG/redroid_player/issues/22) 已去重创建。最终只读 Git 检查显示 HEAD/upstream/remote 一致，staged 0，保护快照无差异；未执行 git add/commit/push，未知目录未遍历。诊断、脱敏探针、ACL 元数据与保护快照见 [Recovery IO Blocker manifest](../../provenance/delivery-20261018/recovery-io-blocker-01/manifest.json) 和 [摘要](../../provenance/delivery-20261018/recovery-io-blocker-01/blocker-summary.json)；full-01 原件绑定见 [Recovery Validation manifest](../../provenance/delivery-20261018/recovery-validation-01/manifest.json)。
- 原 S2 的 R1 可信空记录门仍未完成；R1/S2 均 `NOT_RUN`，设备准入未知。当前 `UNATTENDED_MULTI_ENDPOINT_DELIVERY=BLOCKED`，`GATED_CANDIDATE_SHA=NOT_CREATED`，RC/Final 未完成。硬门阻断不是用户暂停，也不表示交付完成。

## 基线与保护

启动快照记录分支 codex/tl-perf-01-stage1-20260903，HEAD 与 upstream 均为 32db9a0440f7a5ba237477dafdacb7399239a961。原有 527 项保护检查为 0 mismatch，PRD SHA-256 为 90BB0694E92503102C94C405DDF007D22F438589C655B79F3FAD5F8C5AF571B2；未知目录未遍历。

用户于 2026-10-18 授权仅通过正常机制恢复 5556 上特定的 8 笔旧压缩任务并保留 SMB 配置。10/17 记录中的等待用户授权状态保留为当日历史，不再作为当前阻断原因。

## 5556 恢复与浏览观察

09:45:16 的 fresh preflight 确认授权序列号 100.89.227.112:5556 与预期设备身份相符，设备在线、无目标进程、Activity、Service 或播放会话。已安装的是旧包 versionCode 8046、versionName 2026-04-25-release、APK SHA-256 为 3bdf3683d0a73f06d9d9dae398eab8401957857a0d802de397ee2dd19a621df0。该旧包不是本轮新测试包。

09:46:45 对正常 Launcher Activity 启动一次，命令退出 0，LaunchState=COLD、TotalTime=397 ms、WaitTime=398 ms；没有安装或替换应用。09:47:41 的 postcheck 距启动约 56.7 秒，Registry 为 1123 bytes，SHA-256 为 196da83e8c8893687b1cfdae8bdd472c58cdb9448b8a799a4f50b9fff2c6fe12，HMAC 校验有效，8 条记录均为 COMPRESSION / WRITING。PID 日志采样为 0 行，没有 recovery、archive 或 error 标记。

09:58:02，设备 owner 正常进入 NAS 浏览并对现有根 172 点选一次。界面显示根目录 8 个节点、0 个可见错误提示，无播放会话。这只证明本次目录界面呈现，不证明 SMB 整体健康、凭据可用或业务文件读写通过。Registry 仍为 1123 bytes、相同 SHA 与 8 条 COMPRESSION / WRITING；当前快照没有重新读取 HMAC key，其哈希匹配前一份 HMAC 已验证快照。观察记录明确表示：本轮有界窗口内记录未清退，恢复调用是否实际执行及其结果未知。

两份 SMB 配置在该 postbrowse 检查中与之前的大小、修改时间及 SHA 均相同：

| 配置文件 | 大小 | 修改时间（epoch） | SHA-256 |
| --- | ---: | ---: | --- |
| smb_roots_manual.xml | 939 bytes | 1791867895 | e484bb3362d021e7fb154c03f170ba71b3f3f209a3bcb530faa5b21d64584998 |
| is.xyz.mpv_preferences.xml | 126 bytes | 1785431629 | 057f287610695824758ceb8de1674acca81f65d8c98c21c552922250d8cee3fb |

UI 层级取证写入设备路径 /sdcard/window.xml；执行前未核对该文件是否已存在，之后也未移除。证据存在设备取证文件写入，不能称设备零写。该取证文件不是 SMB 配置或用户媒体业务写入的证据；不擅自删除其未知既存路径。

## 旧 APK 拉取边界

首次包装读取命令在 CreateProcess 前被工具策略拒绝，没有启动设备命令；这不是 PowerShell 执行策略错误。随后只读 adb pull 等待 90 秒超时，进程终止已确认。取得的仅是 12,517,376 字节 .apk.partial，SHA-256 为 6a74ff8ede7930663245c26747a64574ab52abfe792ae05a47591dfa0a7a57f2，与设备已安装包 SHA-256 3bdf3683d0a73f06d9d9dae398eab8401957857a0d802de397ee2dd19a621df0 不符。此 partial 不可安装，也不能用于旧包分析；没有重试或复制到正式证据目录。

## Resume-02 当时的独立 P 与网页中继预检（历史快照）

独立计划 [旧压缩任务正常恢复：产品意图与设计入口](../plans/2026-10-18-recovery-startup-intent.md) 的 Freeze reference 仍为 pending，TARGET_SHA、IMPLEMENTATION_SCOPE_X 与 GATED_CANDIDATE_SHA 均未创建，未授权实现；原 X 保持不变。后续设计冻结时再核对部署端点，当前 P 不授权部署。

主编排转达的 Astra 计划入口结果为 PASS_PLAN_ENTRY_ONLY / 0 Required，只表示计划入口检查通过，不代表 C4、C5、设备或 S2 通过。窄结论指出现有 S7 不包含恢复启动链实现，不能借现有 allowlist 扩大实现范围。

Astra 最终证据分类结果为 PASS_EVIDENCE_CLASSIFICATION_ONLY / 0 Required。审查范围为四份设备 JSON 与网页预检，并独立重算 partial APK 的大小和哈希；该结论只确认本次证据分类，不表示设备健康、恢复通过或 S2 通过。

正式网页中继预检尝试 CUA 浏览器标签创建，以及备用 @oai/sky 初始化；两者均在初始化时返回相同错误：failed to write kernel assets: 系统找不到指定的路径。 (os error 3)。没有打开网页，没有核验 Project、Project-only memory 或 Pro，没有发送 Prompt，也没有盲目重试。网页中继门保持 BROWSER_RELAY_PREFLIGHT_BLOCKED。

## 工件与测试边界

本轮 fresh 核对 2,424 项输入，偏差 0；绑定摘要 SHA-256 为 6D47EC2A323B6FEBB2D1FF518963C69615E9942C508E21C7939E795A3A3966B7。App QA APK、Android Test APK、Instrumented test source、libplayer.so 与 signing certificate 的 SHA 分别为 B85D87B56AB49CE1DE98CCB0D103C93BA29CB88CE256BAF2E6ADA818526F3640、7761C8E733EA0088DF20DFCDB7D9713D102C2241CC78003B9EEE8184E40B63FC、97CCEA33F3FB737C65529B0FB5C4B1D6ECAFF151FFC3D1C38FB75326F113DA06、534752DA068FF1149D57C0B29194D2406964A55210CF4B6BE8BD7E0B3B605793 与 09105C54ED0BB5ED979C5AC18BD3BE5CF5506C7C18FE2813527FDC87CFE41347。

本轮没有重建、安装新包或运行 instrument。19 个 @Ignore 仍未关闭，S2 设备测试为 NOT_RUN。379 JVM、56 Native 与 16 Host 仍归属 10/17 证据，本轮没有重跑。F-01/S2 与 S3 未通过，GATED_CANDIDATE_SHA=NOT_CREATED，RC/Final 未完成，commit/push 未执行。

## 证据索引

正式交付可携带的精简摘要及其原始证据 SHA-256 清单位于 [delivery-20261018 证据清单](../../provenance/delivery-20261018/manifest.json)。摘要文件为 [启动基线](../../provenance/delivery-20261018/startup-summary.json)、[设备恢复](../../provenance/delivery-20261018/device-recovery-summary.json)、[工件绑定](../../provenance/delivery-20261018/test-artifact-summary.json) 与 [网页预检](../../provenance/delivery-20261018/browser-preflight-summary.json)。完整原始批次仍在本地 tmp/data/delivery-20261018；原始 UI/XML、APK 二进制和完整输入清单没有复制进正式证据目录。

Local Astra 摘要与冻结交接见 [审核摘要](../../provenance/delivery-20261018/recovery-freeze-01/local-review-summary.json)、[证据清单](../../provenance/delivery-20261018/recovery-freeze-01/manifest.json) 和 [Test V5 原字节副本](../../provenance/delivery-20261018/recovery-freeze-01/test-design-v5.txt)。

## Resume-02：旧包启动准备与 Native 条件路径补充（历史快照）

本节绑定旧安装包的静态证据，区分代码缺陷与本次设备运行结果。Freeze 仍为 pending，实施范围 X 未创建。

旧安装包 versionCode 8046、APK SHA-256 为 3bdf3683d0a73f06d9d9dae398eab8401957857a0d802de397ee2dd19a621df0。Manifest versionName 为 2026-04-25-release，但 Application 段的 debuggable=true，因此只归类为旧可调试安装包；该名称不证明它是正式 Release 或 RC，源 SHA 未知。当前 QA app APK SHA B85D87B56AB49CE1DE98CCB0D103C93BA29CB88CE256BAF2E6ADA818526F3640、test APK SHA 7761C8E733EA0088DF20DFCDB7D9713D102C2241CC78003B9EEE8184E40B63FC、当前 Native SHA 534752DA068FF1149D57C0B29194D2406964A55210CF4B6BE8BD7E0B3B605793 是另一组工件，不能与旧包或 GATED_CANDIDATE 混用。

旧 Manifest、classes6.dex、classes8.dex 和 lib/x86_64/libplayer.so 均与设备安装包成员绑定。classes8 与 Manifest 显示 Application 为 MpvApp、Launcher 为 HomeActivity；MpvApp.onCreate 先建 Registry/context，再构造并启动 Default RecoveryService，之前没有读取 DAO、注册 Native 根或设置 recovery 目录。Manifest Provider、Launcher 首屏和 Adapter 静态检查未发现 SMB/Native 自动预热。classes6 的 Service 直接调用 Native 恢复；旧 Service 的清退分支只接受 code 为 0 或 NOT_FOUND=3 且 residualPaths 为空，RECOVERY_UNTRUSTED=20 保留记录。

旧 Native ELF 为 ELF64 little endian x86-64 DYN，SHA-256 为 963c144b2f71f0247b07dca3c087e479f8eda5ccf125c2e5a52312d345b45202，CRC32 为 39502299；设备成员前后 hash 相同、旧 APK 前后 hash 未变。导出 smbRecoverRecovery、smbSetRecoveryDirectory、smbAddRoot 三个 JNI 符号。静态调用/重定位证据显示恢复以 recovery=true 进入目录 guard；目录 open 使用与 addRoot 相同的根表，找不到根时返回 3，recovery guard 将其转为 20。Native 还从 g_recovery_directory 拼接 /recovery-registry.key；旧启动链未先调用 setRecoveryDirectory。Native JSON 使用 code 与 residualPaths，和旧 Service 解析一致。因此旧包缺少启动前的 Native 根与恢复目录准备已是确认的代码缺陷；若恢复时 Native 根未注册，条件路径会返回 20 并令旧 Service 保留记录。

这仍不是本次运行轨迹。8 笔实际是否进入 Service/JNI、Native 每笔返回、residualPaths、Registry.remove 与结束时间均未观测；不能写成八笔实际返回 20、压缩失败或唯一运行根因已确认。完整旧 ELF 未复制进正式文档目录，只保存临时源文件路径和哈希摘要。

独立绑定审计对 classes6、classes8、Manifest、ELF 四个完整成员复核长度、SHA-256、gzip 长度及适用 CRC，一致，状态为 PASS_ARTIFACT_BINDING_ONLY_NOT_SOFTWARE_TEST；Manifest 原始 adb 退出码仍 UNKNOWN。它只证明工件绑定，不代表软件、JNI 或设备恢复测试通过。

设备 owner 的末端只读检查确认 5556 仍在线，旧包、8 条/1123-byte Registry 与 HMAC 已验证快照哈希相同，SMB 根配置 939-byte/hash 与起点相同；无 App PID、本任务 ADB 客户端残留为 0。最近一次受限读取最多 200 条 crash buffer 记录，1.07 秒退出 0、未超时，未见目标 AndroidRuntime/linker 记录；该窗口不能排除更早异常或证明“未崩溃”。resume-02 未安装新包、未清配置或写 SMB；此前 UI 取证写入 /sdcard/window.xml 的历史仍保留，原文件是否预存未知且未删。

在 Resume-02 批次，网页中继仍为 BLOCKED。该批次记录 Codex/Node/Node REPL/@oai/sky 运行文件与配置路径存在，但 kernel 初始化仍报系统找不到指定路径，实际缺失目标 UNKNOWN；当时没有打开网页、核验 Project/Pro 或发送 Prompt。

V6 草案 SHA 79328FB4010780E4D80C4D00A4C2531A9A9D3E4444D144D62485C40ED4E0EC08 与测试交接 V4 SHA 9C5C9D2E2789CA63B6575BFD6190873AF3DAC53F03D0453DFEC31296B81BC862 已绑定 Astra 的 LOCAL_FINAL_SUPPLEMENTAL_DESIGN_PREVIEW=PASS，Critical 0、Required 0；报告 tmp/data/delivery-20261018/resume-02/review-recovery-draft-v2-astra.txt，SHA 39C614FE029002DA317DF1DD20F87E05CCDF9B702CF09ACC7E5356A589059A98。首轮模型容量失败后按一次有界重试完成。该本地静态预审不等于 Web A/B/C、C4、C5 Freeze 或测试通过。测试设计 V4 的 RS-01 规定未注册根时使用有效 JSON code=20/residualPaths=[]；RS-01 至 RS-16 与 R1-START 全为 NOT_RUN。

截至该历史补充时点（当前状态见本文当前治理与设备状态），设备恢复调用和终态仍 UNKNOWN，S2 可信空 Registry/idle 门未关闭；Web A=CHANGES_REQUIRED，Web B=预检完成但发送/答复未确认，FREEZE_REFERENCE=pending，IMPLEMENTATION_SCOPE_X=NOT_CREATED，GATED_CANDIDATE_SHA=NOT_CREATED，RC/Final 未完成，UNATTENDED_MULTI_ENDPOINT_DELIVERY=BLOCKED。本补充没有运行 Gradle、构建、测试或安装，也没有执行 Git commit/push。

本轮精简摘要和成员 SHA 清单见 [resume-02 证据清单](../../provenance/delivery-20261018/resume-02/manifest.json)；诊断摘要见 [恢复诊断摘要](../../provenance/delivery-20261018/resume-02/recovery-diagnosis-summary.json)。完整 ELF 和过程转储只留在本地 tmp/data 批次，不进入正式文档目录。
