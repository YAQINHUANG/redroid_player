# 项目进度事实源

<!-- 事实源保留哈希、表格和历史证据长行，按文档约定豁免 MD013。 -->
<!-- markdownlint-disable MD013 -->

**修订历史:**

- V1–V317 (截至 2026-10-21): 合并压缩早期变更摘要，含 Activity 只读入口前置失败、Host 复审及 marker-rebind 第305行勘误；各阶段、测试、设备和交付结论仍按正文历史检查点的原时点解释。
- V318–V321 (2026-10-21): 汇总本地完成顺序 Freeze、S3/F-02 amendment 及复审、作者外文档复核后的历史与字段勘误、Root directory identity 有限本地接纳和 Stage A tests-only 计划；历史失败与设备、候选及交付门仍按正文原时点保留。
- V322 (2026-10-22): 记录 7z 分卷逻辑流独立范围的 Native/Host、相关 JVM、Android QA/Debug 有限本地结果及最终 Android 独审；保留原始失败与未接纳分类、五卷样本边界和源输入身份；区分文档/Root 总本地接纳待完成与仍阻断的设备、候选和全局交付门。
- V323 (2026-10-22): 追加 S4/F03 本地闭环和独立终审；更正旧报告“Gradle 未运行”的并发时点表述，保留资源门、Samba fixture 失败与清理观测警告的原归属；同步 S4→S5→S6→UI 顺序及设备、候选和最终交付阻断。
- V324 (2026-10-22): 更新 S4 Root 接纳后的当前归属与 S5/T01 真实 RED、原运行 UNKNOWN 和资源恢复事实；新增范围限定的 byte-exact 检查点归档；更新 S6、UI、02B/02C、Stage 3 门禁，保留最终交付阻断。
- V325 (2026-10-23): 归档 10-22 S5/T01 三轮 JVM 与 Debug 原始运行证据，并记录 10-23 有限独立复核；保留旧运行 UNKNOWN、候选未创建及整体交付 BLOCKED。
- V326 (2026-10-23): 记录 S5 Root 本地接纳及 S6/T02 恢复后的真实 RED、实施授权与未完成门；保留候选、设备和整体交付阻断。
- V327 (2026-10-23): 归档 S6/T02 的真实 RED、修正与定向/完整 JVM、Debug 及独立复核，并记录 Root 有限本地接纳；候选、设备和整体交付仍阻断。
- V328 (2026-10-23): 记录播放器控制区 UI 的 C5/Issue #25、本地 JVM/Debug 结果、最终独立复核和正式文档门前状态；整体软件交付、候选、设备和人工验收仍未完成。
- V329 (2026-10-23): 记录 UI Root 有限本地软件接纳和 APK 身份校正归档；更新 Issue #27 G1、ZIP/RAR 后续门状态，整体软件交付、候选、设备和人工验收仍未完成。
- V330 (2026-10-24): 记录多卷 ZIP kpidName、Auth source-OPEN 相位与 RAR5 handler 匹配三处 Native 修复的真实 Host 全绿（product-host-05 与 06-full）、Core S1 Vulkan 头文件白名单补充后的 owned 全链重建成功、相关 JVM 与 Debug 构建通过；同步用户检查点 65151cc/e2acc3b 之后的实际交付边界。RAR 中文密码样本、QA/Candidate/Release、设备与人工验收仍未完成。

## 检查点（2026-10-22；V325写入时点快照）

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
【V322 写入时点快照；当前 S4 见本轮新节】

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

## 17. S4/F03 本地闭环（2026-10-22）

本节记录 S4/F03 的本地代码、测试、构建和 owned loopback Host 证据，不代表真实 JNI/SMB、设备、NAS、候选或最终交付验收。归档状态为 `ARCHIVED_FOR_INDEPENDENT_DOCUMENT_REVIEW_NOT_GLOBAL_DELIVERY`；[manifest](provenance/delivery-20261021/s4-text-recreate-local-closure/manifest.json) SHA-256 为 `93ED2CAC6492B497D85C88192B150C5DF5C587588A7725E8993676C3399776FB`，[payload index](provenance/delivery-20261021/s4-text-recreate-local-closure/payload-index.json) SHA-256 为 `3BA421B7AD3E443AFF3F5B38D70368BCB222538D0C1FB481598748461BD4E450`。归档含 663 项、57,796,918 bytes；205 个 XML 中 8 个对应相关 JVM、174 个对应全量 JVM。652 项为原字节，10 项对公开 Debug 签名参数作机械脱敏并在 index 保留原哈希，另有 1 项为本地构件 hash 索引；26 个二进制构件只留本地位置与哈希记录，未复制进正式归档。

- 本轮 S4 测试输入身份为 1927 项源 manifest，SHA-256 `15CDC4D43B7166BC73586A1BD6C1E112CDBD1605882B5BFD09A34AB71F3E1C23`；包含 5 个生产文件和 6 个测试文件。正式闭窗记录确认源零差异。此归档只绑定本轮 S4 测试输入；后续切片须按更新后的源码重新绑定，不将旧包或旧快照归到当前身份。
- 相关 JVM 为 47 tests、0 failures、0 errors、0 skipped；全量 JVM 为 174 suites、1202 test identities、0 failures、0 errors、0 skipped；结果集核对新增 18 个用例身份、删除 0。Native Host 有 16 个目标，11 个 A 类用例通过，范围仅限 Host。
- QA 的 NDK、Gradle 和后验验证退出码均为 0；QA x86_64 应用包与 AndroidTest 包被接纳，Universal 包未接纳。QA 精确 Gradle 启动前 Windows 样本为 `NOT_OBSERVED`；Native 启动前双系统资源门已通过，约 35 秒后的 Windows 样本不追补为启动前证据。
- Debug 首次 helper 在 Gradle 前因 `WINDOWS_RAM_LT_4GIB_BEFORE_GRADLE` 退出 1；该次新 Native 实际退出 0，原失败保留。同快照续跑通过开跑前资源门，Gradle 39 tasks、2m58s、exit 0，未重跑 Native；接纳的 x86_64 Debug APK SHA-256 为 `8F4AC7CA12DB92EF2B677F675942656C0E80CAC8E45A02EFE36D3BF15433AB86`，45,380,934 bytes，versionCode 4046、versionName `2026-04-25-release`，签名为 Debug 证书。该命名不表示正式 Release，APK 未做设备验收。
- 原 Samba loopback-01 因 fixture 映射路径过长触发 `File name too long`，startup-diagnostic-02 确认为 fixture 根因，原失败与诊断均保留。短路径业务 runner exit 0：1 个 Host 用例通过、172 个 owned loopback socket snapshots、166 个映射输入保持一致，结束时无 owned 进程或 1445 listener。业务通过后清理观察中的 awk 读取 `/proc/<pid>/stat` 失败被独审判定为退出时序竞态；原 warning 保留，不重跑、不扩大为 JNI 或设备 SMB 矩阵结论。该 runner 不编译 `smb_text_file.cpp`、JNI 或 Registry。
- 原 progress 在 2026-10-22 16:10:41.22737 +08 写“Gradle 未运行”，而续跑命令在 16:10:33.368938 +08 已启动约 7.86 秒。因此旧句在发布时已过时，不能记作当时准确；当时只有结果尚未收齐。旧记录原样保留，当前终态以续跑记录为准。
- 独立终审原件 SHA-256 为 `44B4A81C5D6662B900EA8C58B5DC5F9F8CA4411D8BA171F96ACC7C3778072E48`；[归档脱敏副本](provenance/delivery-20261021/s4-text-recreate-local-closure/evidence/independent-final-evidence-review-v1.json) SHA-256 为 `949E492235C01F16CA33760FC103BEBF5F8EA0D3A18A986BA007B3D928A94B47`，payload index 保留原件哈希。结论为 `PASS_LIMITED_S4_LOCAL_CODE_TEST_BUILD_AND_OWNED_SAMBA_EVIDENCE`，0 Critical、0 Required、0 Optional。闭窗记录 SHA-256 `8F95B8DEC94FC75CA71689271074E7E202C2F4FCE784BCEE33E1C8D7F36231AE`。独立本地复核已通过；【V323写入时状态】Root 文档同步后的本地总接纳尚待完成，后续接纳见第 18 节。
- 【V323写入时点快照；当前状态见第 18 节】`GATED_CANDIDATE_SHA=NOT_CREATED`，RC/Final 未完成，设备和真实 NAS 未运行，Git 未写；整体 `UNATTENDED_MULTI_ENDPOINT_DELIVERY=BLOCKED`。当时 S5/S6 仍是计划态；Root 本地接纳后计划依次推进 S5、S6，再为 UI 建立独立 Freeze。UI 属当前交付主线，不借用旧范围 X。随后按审核与 Freeze 推进时间线主线及剩余必需软件门。Stage 1 为 `BLOCKED`；Stage 2/3/4/5/6/9/10 仍未完成，7/8 不在当前范围；19 项 fault 测试未实现。80–100GB/HWC 保持 `DEFERRED`。按最新 override 不自动初始化或同步 CodeGraph，既有 Graph 历史不回改。

## 18. S5/T01 运行未知、资源恢复与后续门（2026-10-22；V324 写入时点快照）

本节是 V324 写入时点快照，记录当时的 S5/T01 状态；2026-10-22 后续实际运行与 2026-10-23 独立复核见第 19 节。它不回写旧阶段归属或改变 C5 Freeze。检查点 [manifest](provenance/delivery-20261021/s5-software-progress-checkpoint/manifest.json) SHA-256 `95A5E0609F4C80C7E27ABB7B38F8A4BAFA07DE217E1D5942AD0011A27B69737F`；[payload index](provenance/delivery-20261021/s5-software-progress-checkpoint/payload-index.json) SHA-256 `556A6D439160B7B3B0EE678A09508EA3A5AD357ED61DCD7FA44689D3AEC6FEE5`。归档含 21 项 byte-exact 证据、488,832 bytes：候选清单中的 20 项共 64,046 bytes，另加原 source-cutoff 424,786 bytes；未复制 APK、SO、source ZIP 或 Gradle 大日志。

- Root 的 S4 本地接纳记录时间为 2026-10-22 16:50:53 +08，`s4LocalAcceptanceSha256=FA97D1C9CEA5314977EBAFF503612BC3648443392ABFE520DB65076D87CB0DB2`，关联正式 Gate manifest SHA-256 `9BC907269E708A42E4855A955E23066F971DF521BE55A87BDFDE6303FABFCD71`。第 17 节待接纳句子只代表 V323 写入时点。
- S5/T01 的生产修改仅为 `TimelineStripView` 统计窗口的最小修正。真实 RED 为 1 test、1 failure：`modeDriftAndDraw_followSameAdmittedWindow_acrossStopResetStart` 中 W1 健康帧的 drift 期望 0、实际 1。它证明该测试断言失败，不能称为修复完成或回归通过。
- 作者外代码/测试/helper 检查仅为静态结论：production `PASS_SOURCE_CONTRACT_ONLY_0C_0R`、test design `PASS_SOURCE_DESIGN_ONLY_0C_0R`、helper `PASS_STATIC_CONTRACT_ONLY_0C_0R`，runtime pending，未给 merge/delivery approval。新 S5 全量 JVM 和 Debug 仍 `NOT_RUN`。
- 原 green-target-01 session 1600 的句柄已丢失，Windows 原 PID 5444/9612 未见；Gradle exit 未观察，结果 JSON、first-error、helper exit 与 XML 均不存在，原运行保持 `UNKNOWN_NOT_PASS`。原 log 的 SIGHUP 警告不是 Gradle exit 或测试结果。只读恢复摘要 [resume-readonly](../tmp/data/delivery-20261021/s5-timeline-window/resume-readonly-v1/summary.json) SHA-256 `C326359771BFD8BCC6D352C387A7F955A2389F1FADA185FDD7441CFC2023E497` 显示 WSL 基础读取正常、Windows 可用内存 `11,696,144 KiB`、D 盘剩余 `51,899,973,632 bytes`、WSL `MemAvailable=15,423,900 KiB`、guest 磁盘剩余 `1,005,564,719,104 bytes`；`/proc` 检查 5 项、无重型进程、旧 PID 或读取错误。该恢复观察不补出原运行的退出码或结果。
- source-cutoff [副本](provenance/delivery-20261021/s5-software-progress-checkpoint/evidence/green-target-01/source-cutoff-after-session-missing-v1.json) SHA-256 `AF66FBEE7251CCC7B61D98485C58EB82128D47DC1234694F3086B6F7C71D1394` 只证明 cutoff 时原 manifest 的 1928 项均匹配、0 missing/0 differences/0 read errors；它没有扫描 manifest 外路径，不代表整树无变化或测试通过。文档已改变，新运行必须重新绑定完整当前源码和助手常量并完成独立复核。Root 已确认 S5 Debug helper 所需 Native 可从已闭合 S4 APK 精确 carry，同 SHA `5A68A0184BB9599F48F5EE10AC9C0D74DF31FAD60BCF07C55B2E9355CF7322E2`；这不是新编译、新 Debug 运行或新 APK。
- S6/T-02 plan-v2 SHA-256 `892F0C875150A8712C4FE7D4700DF7CC528AD94FBBBCCD8C0F4FC086361DB84C`、独立 plan review `31AD…64624` 仍为计划阶段，未实施。UI plan `2AF4853…4B541` / review `EDED8ACD…5BA7D7` 也是计划阶段，未 Freeze、未实施；UI 仍属于当前交付主线，须单独 C4/C5 Freeze。02B delta review 为 0 Required，但尚无新 C4 Freeze。
- 02C `timeline-interaction-wiring` plan-v2 SHA-256 `7A2A36D14F32A90C73655CD84314D07941E248E617722C18A841A127077DE00D`、35,879 bytes；R02 仅在计划层关闭，O01 已采纳。新独审 V2 SHA-256 `378A83EFE12013CC32653E0E837F150460F918FFA05F02FC524073EB167B1B1C`、36,899 bytes，结论 `CHANGES_REQUIRED/0C/1R/0O`。R01 关于实际 package/source profile、内部 queued/refresh 与正常成功可达的证据仍为 Required；02C 未准入实现。P01 须经 B2 回修、新独审、C4 与 Freeze。Stage 3 V2 `171C0F…59E9E4` / review `1663E1…6EDE68` 仍为计划层 delta 0R、未实施；未发现新的 Stage 3 兼容问题。
- 候选仍 `NOT_CREATED`，RC、最终集成未完成；设备、真实 NAS 和 Git 本轮未运行，整体 `UNATTENDED_MULTI_ENDPOINT_DELIVERY=BLOCKED`。测试和 Debug 可在本次文档固定后，按新输入重绑及既定门禁继续。

## 19. S5/T01 已运行证据与有限独立复核（2026-10-23）

本节记录 2026-10-22 实际运行和 2026-10-23 独立复核；只关闭 S5 有限本地证据门，不代表 Root 正式接纳或整体交付通过。新归档 [manifest](provenance/delivery-20261021/s5-timeline-window-local-closure/manifest.json) SHA-256 `E8EA7A266A42BACEF4B36177C58F09DDD6CC7E41FF45FCF04AD1A4474F33DA79`，包含 [payload index](provenance/delivery-20261021/s5-timeline-window-local-closure/payload-index.json) SHA-256 `899964117E7175F18273EA27F892BA10094F7309783988AA23AFB6C92A56DD7D` 和[独立复核原件副本](provenance/delivery-20261021/s5-timeline-window-local-closure/evidence/session/independent-final-evidence-review-v1.json)。

- `green-target-02` 为 2 suites/28 tests，timeline 为 45/252，全量 JVM 为 174 suites/1208 tests；三轮均 0 failures、0 errors、0 skipped，Gradle/helper exit 均为 0，Windows 源码后验均通过。全量结果相对 S4 仅增加指定的 2 个 Metrics 与 4 个 View 用例，无删除。每轮缓存输入集 1608 项均存在、无缺失，immutable dependency 变化为 0；仅 `modules-2.lock` 有 17-byte 差异。
- Debug APK 为 45,380,906 bytes，SHA-256 `939533EAC19AC6F7E583F5B63E81070E34740BDF495B0965326C25A803C1D2ED`，versionCode 4046、versionName `2026-04-25-release`；证书 SHA-256 `09105C54ED0BB5ED979C5AC18BD3BE5CF5506C7C18FE2813527FDC87CFE41347`。x86_64、17 个 SO；`libplayer.so` 是从 S4 已闭合 APK 精确 carry（SHA-256 `5A68A0184BB9599F48F5EE10AC9C0D74DF31FAD60BCF07C55B2E9355CF7322E2`），不是本轮新 NDK 产物。该结果不构成设备验收。
- 独立复核为 `PASS_LIMITED_S5_T01_LOCAL_SOFTWARE_SOURCE_AND_ORIGINAL_RUNTIME_EVIDENCE_0C_0R_0O`，0C/0R/0O，复核 SHA-256 `E3AA0FF76A62CBA44E003F7020FF8388EA39147BD6A26205C6C337B01C2642C8`；复核未重跑测试或构建。T01 只修正测量窗口，不能证明实际播放曾卡顿或已修复。原 `green-target-01` 仍为 `UNKNOWN_NOT_PASS`。
- 【第19节写入时点快照】当时 Root 正式接纳待办、S6 尚未启动、19 项 fault 测试未实现；当前接纳与 S6 状态见第20节。候选 `NOT_CREATED`，RC/Final 未完成，设备/NAS 未运行，整体 `UNATTENDED_MULTI_ENDPOINT_DELIVERY=BLOCKED`。80–100GB/HWC 仍 `DEFERRED`，7/8 不在当前范围。旧 CodeGraph 禁自动初始化/同步条款只是历史时点；现有 `.codegraph/` 索引经 Root 检查正常并保留，同步时点由 Root 决定。

## 20. S5 Root 接纳与 S6/T02 恢复状态（2026-10-23）

本节记录本日更新后的状态。S5 的 28、252、1208 项 JVM 及 x86_64 Debug 实际运行发生于 2026-10-22；原源码/运行证据和新增文档事实复核均为 0C/0R/0O，Root 于 2026-10-23 按原运行完成有限本地接纳。接纳记录见[Root S5 本地接纳 JSON](../tmp/data/delivery-20261021/s5-timeline-window/local-acceptance-final-v1.json)，SHA-256 `14DEB81186AA009E3D177B256E6EC4BF2C18CF12008A6493E5CF27151D8AA4BE`。该接纳不重跑 10-22 的 JVM/Debug，也不改变 `green-target-01` 的 `UNKNOWN_NOT_PASS`，不代表设备或整体交付通过。

- S6/T02 已通过 Local C4/C7 准入，证据见[准入记录](../tmp/data/delivery-20261021/s6-thumbnail-isolation/local-c4-c7-entry-v1.json)。真实业务 RED-03 为 1 test、1 failure、exit 1；此前双真实 View/model、完整 A 请求集合、目标像素及 refresh 已通过。切到 B 后再次执行公开 refresh，实际 refresh 计数增加，测试观察到 A 回流；B 正常补图后的断言未运行，不能记 GREEN。分类见[RED-03 结果](../tmp/data/delivery-20261021/s6-thumbnail-isolation/red-media-switch-03/classified-result-v1.json)及[暂停交接记录](../tmp/data/delivery-20261021/s6-thumbnail-isolation/shutdown-handoff-v1.json)。
- RED-01/02 仅为夹具初态失败，不是业务 RED。根因是同帧 `uiCoalescer` 中后排的 paint 覆盖了 `onDuration` 的完整刷新；该既有 Stage 3 问题仍未修，本片以真实事件帧隔离，不扩大修复范围。保留[夹具根因记录](../tmp/data/delivery-20261021/s6-thumbnail-isolation/fixture-cause-v1.json)。
- 恢复记录显示，Root 在生产修改开始前重新锁定了原分支及冻结基线对应的 HEAD/upstream；fetch exit 0，八个源文件当时均与 RED-03 一致，暂停时 Git 状态与 shutdown 快照相同。High 的三项生产修改及 Medium 的五项测试修改现已完成并停写；截至本次文档同步，GREEN 和构建尚未运行。后续按 Root 授权从原主例 GREEN 继续。恢复授权见[implementation-go](../tmp/data/delivery-20261023/resume-s6-20261023T112720Z/implementation-go-v1.json)，不得把当前工作状态写成 PASS。
- 【第20节写入时点快照；当前 UI 状态见第22节】UI 当时仍需独立 C4/C5，尚未 Freeze。02C 的 R01/P01 未关闭、plan-v3 未创建；暂停分析见[02C 暂停记录](../tmp/data/delivery-20261021/timeline-interaction-wiring/pause-r01-analysis-20261023-v1.json)。Stage 1/2/3/4/5/6/9/10、19 项 fault、ZIP/RAR、候选和设备门按既定边界保留；80–100GB/HWC 继续 `DEFERRED`，Stage 7/8 不纳入当前范围。
- `GATED_CANDIDATE_SHA=NOT_CREATED`，RC/Final 未完成，设备/NAS 未运行，`UNATTENDED_MULTI_ENDPOINT_DELIVERY=BLOCKED`；本轮未执行 Git 写操作。

## 21. S6/T02 本地软件证据与独立复核（2026-10-23）

本节记录 S6/T02 的有限本地代码、JVM、Debug 和独立复核结果。Root 已完成有限本地软件接纳，原记录见[local-acceptance-final-v1.json](provenance/delivery-20261021/s6-thumbnail-isolation-local-closure/evidence/acceptance/local-acceptance-final-v1.json)。归档索引见[S6 薄归档](provenance/delivery-20261021/s6-thumbnail-isolation-local-closure/README.md)和[manifest](provenance/delivery-20261021/s6-thumbnail-isolation-local-closure/manifest.json)；独立终审副本见[归档副本](provenance/delivery-20261021/s6-thumbnail-isolation-local-closure/evidence/review/final-evidence-review-v1.json)，结论为 PASS_S6_LOCAL_CODE_JVM_AND_DEBUG_ONLY，0 Critical、0 Required、0 Optional。接纳范围不含正式 Stage 4 或整体交付。

- 源输入身份为 1928 项、166,342,409 bytes；原源集 manifest SHA-256 为 21991d7427e477af13eed431e486523995b3db8ec4781e5b7532c134e2cf9a39，最终包 SHA-256 为 39a375f47990cfd99928cad1efb7b76280da5fd79c55bf3fe51a71b022d9bbff。归档沿用既有绑定，不重算完整源向量。真实行为 RED 是 red-media-switch-03（1 test、1 failure、0 error、0 skipped，exit 1）；切到 B 后公开 refresh 仍观察到 A 回流，B 补图断言未运行。red-media-switch-01/02 是夹具初态失败，保留原分类；green-target-01 是修 scheduler 前的单例 PASS，不代表最终候选。
- five-target-01 为 37 tests、2 failures、0 error、0 skipped，exit 1，确认跨媒体 Idle scheduler 受旧 lastAttempt 节流。最终 five-target-02 为 37/0/0/0，exit 0；仅 TimelineController 重建该实例自有 scheduler/reset 观察桶，测试五文件未变。timeline-jvm-01 为 267/0/0/0，full-jvm-01 为 1223/0/0/0，均 exit 0；旧 1208 项精确增加 15 项、无删除。
- android-debug-01 的 Gradle 与终端 exit 均为 0。产物为 defaultDebug、x86_64、versionCode 4046，45,384,084 bytes，APK SHA-256 86d6b3cce87a7229e32c6cf563d4a29c26afa74171f200797dfd47a36fc41af9；17 个 SO 与 S4 carry 闭合，libplayer SHA-256 5a68a0184bb9599f48f5ee10ac9c0d74df31fad60bcf07c55b2e9355cf7322e2，S6 未重建 Native。
- 薄归档含 294 个证据载荷文件、1,064,924 bytes，其中 231 个原始测试 XML；大源 ZIP、APK、SO、SDK 与缓存不复制，只保留原路径、大小或既有摘要索引。来源 ZIP、APK/SO、缓存、设备、NAS、人工触控和 Native 新构建均不由本节宣称已完成。
- 19 个 Ignore 占位指 AndroidTest 的 ArchiveFaultInjection 测试，不属于本次 JVM；Text 与 recovery verifier 等也有未实现占位，不能表述为全项目只有 19 个。【V327写入时点快照；当前 UI 状态见第22节】UI 仍属于当前主线，UI plan V2 独审 0 Required；Root 当时已完成 UI C4，26 项源绑定中仅 Strip 的 S5 测量与 Controller 的 S6 隔离有预期漂移，其余 24 项保持一致，见[UI C4 核对](provenance/delivery-20261023/player-control-ui-local-closure/evidence/governance/local-c4-v1.json)及[Harness 说明](provenance/delivery-20261023/player-control-ui-local-closure/evidence/governance/local-c4-harness-clarification-v1.json)。当时 UI 新 C5 尚未创建、功能未实现。02C R01/P01 未关闭且 plan-v3 未创建；Stage 3 仍是计划，Stage 4 RepositoryLease 未由 S6 实现。透明 UI、ZIP/RAR、文件故障、正式 Stage 4、设备和人工验收仍未过。

Root 已完成 S6/T02 有限本地软件接纳。GATED_CANDIDATE_SHA=NOT_CREATED，RC/最终集成未完成，未执行 Git 写操作；UNATTENDED_MULTI_ENDPOINT_DELIVERY=BLOCKED，整体软件交付仍未通过。

## 22. 播放器控制区 UI 本地闭环与当前项目门（2026-10-23）

本节更新当前 UI 状态；第20、21节中有关 UI 尚待 C4/C5 或尚未实现的内容均保留为当时快照。播放器控制区 UI 属于当前交付主线，Local C4、C5 Freeze `C5-PLAYER-CONTROL-UI-20261023-32db9a04-V1`、Issue #25 读回和实现 GO 均已完成；范围为六项生产文件与三个新增测试文件。Freeze、Issue、GO、C4 与作者外代码复核见[UI 本地证据归档](provenance/delivery-20261023/player-control-ui-local-closure/README.md)和[manifest-v2](provenance/delivery-20261023/player-control-ui-local-closure/manifest-v2.json)。26 项源绑定中仅 Strip 的 S5 测量与 Controller 的 S6 隔离两项有预期漂移，其余 24 项一致。

- 当前播放器控制区规则是透明、置底且紧凑：普通控制区高度上限为 132dp 加实际 seek 高度，按钮触控目标 48dp，Mini/Detail 时间线条高度分别为 68dp/82dp，槽位 48dp。Host View、Controller、Gate 和 JVM 只证明对应本地软件行为，不覆盖真实 Window/主 Surface 合成、系统 PiP 或实体多指触控。
- 早期失败分类保持原样：`red-layout-01` 为 2/2 真实布局失败；`red-draw-routing-01` 的路由为真实 RED、同轮绘制 recorder 的 `getStyle` NPE 为准备失败；`red-draw-02` 和 `red-r01-01` 为真实 RED；`red-video-cancel-01` 为 2/2 真实业务失败；`red-video-coordinate-01` 为 1/1 真实业务失败；`green-target-01` 的 21 项中 2 项是夹具失败、其余 19 项通过。NPE 不计作业务 RED，旧轮不追认成功。
- 最终 `green-target-02` 为 24/0/0/0，`related-jvm-01` 为 550/0/0/0，`full-jvm-01` 为 1244/0/0/0；Gradle、helper 与 launcher 退出码均为 0。method-counter 核对 1223 个既有方法加 21 个新增方法，完整 XML 实际为 1244 项。输入为 1933 个源文件、166,413,567 bytes，source manifest SHA-256 `ca5c482c484722d9071c0e16e6461aee0f86250cff5bff135507ff62ea4fa4e0`，source package SHA-256 `273d7fc06468384d496aee8c80bb28fcb634bf800ab8f0bb33aa70678b0adc99`。
- `android-debug-01` 构建通过：APK 为 `defaultDebug`、`is.xyz.mpv`、x86_64、versionCode 4046、versionName `2026-04-25-release`、debuggable=true，45,389,151 bytes，SHA-256 `f703801d99714c6b39efb71469d85e10a2b9d2f6eb1f37161d022fc89c6de4d1`，Android Debug 证书 SHA-256 `09105c54ed0bb5ed979c5ac18bd3be5cf5506c7c18fe2813527fdc87cfe41347`。17 个 SO 沿用 S4 已闭合 carry；Native 输入 1306 项，未在本轮重建，`libplayer.so` SHA-256 `5a68a0184bb9599f48f5ee10ac9c0d74df31fad60bcf07c55b2e9355cf7322e2`；无 seam/hostprobe，新依赖坐标为 0。该 APK 是 Debug，不是 Release。
- 最终证据独审为 `PASS_UI_LOCAL_CODE_JVM_AND_DEBUG_ONLY`，0 Critical/0 Required/0 Optional；原件见[最终独立证据复核](provenance/delivery-20261023/player-control-ui-local-closure/evidence/governance/independent-final-evidence-review-v1.json)。Root 的九项源绑定、UTF-8/尾空格与精确 diff-check 均通过；Root 预接纳原件保留其门前快照状态 `UI_CODE_JVM_DEBUG_CHECKED_FORMAL_DOCUMENT_GATE_PENDING`，见[Root 预接纳核对](provenance/delivery-20261023/player-control-ui-local-closure/evidence/governance/root-preacceptance-check-v1.json)；其后 Root 已签发 `PASS_LIMITED_PLAYER_CONTROL_UI_LOCAL_SOFTWARE`，正式文档门 PASS、C7 GO 已建立，接纳原件见[Root 有限接纳](provenance/delivery-20261023/player-control-ui-local-closure/evidence/governance/local-acceptance-final-v1.json)。CodeGraph 只读查询命中 Activity、Strip 和三项新测试，见[索引核对](provenance/delivery-20261023/player-control-ui-local-closure/evidence/governance/codegraph-check-v1.json)。该接纳仅限本地软件，不代表 Release 或整体交付通过。
- 其它门保持开放：Issue #27 G1 已 C7 执行，Host 观察到真实 RED-134、相同 2 例 GREEN 0、新 target21 的 G1_CASE PASS；反例补充、完整 Host、runner、JVM、三工件和独立复核仍待，G1 未闭。ZIP 补充计划作者外审 0R，待 Root 新 Freeze；RAR 仅来源参考准入，不代表产品 PASS，中文 RAR 为 `NOT_READY`。Core V3 设计审查 0R，但尚无 C4/Freeze；360 仅完成安装器静态核验，不代表 RAR 编码。ArchiveFaultInjection AndroidTest 中 19 个 `@Ignore` 是占位，Text、recovery verifier 等也有占位，不是全项目只有 19 项未实现。正式 Stage 4、ZIP/RAR、文件故障矩阵、02C R01/P01、Stage 3、候选、设备及人工验收仍未关闭；GATED_CANDIDATE_SHA=NOT_CREATED，RC/Final 未完成，未执行 Git，整体软件交付仍 `BLOCKED`。

## 23. 多卷 ZIP、Auth 相位与 RAR5 三修复及 Core S1 重建（2026-10-24）

本节为接手暂停检查点后的实际交付记录。用户已于同日 21:15–21:16 以 `65151cc`（保存播放器整改和未完成交付检查点）与 `e2acc3b`（补齐检查点独立复核的最终属性核对）提交并推送当时的全部工作区状态（含本会话已完成的 kpidName 修复与测试整改），两提交信息中的"原32项 6 通过/1失败"等状态为交接时点快照，实际后续结果以本节为准。基线核实：分支 `codex/tl-perf-01-stage1-20260903`，接手时 HEAD `32db9a04`，fetch 后 upstream 与 HEAD 一致；接手时 65 已跟踪修改 + 25,411 未跟踪与暂停快照吻合；暂停检查点三件（pause-checkpoint.json、machine-snapshot.json、git-status-short.txt）原样保留。

**修复一：多卷 ZIP kpidName（冻结 C5-ARCHIVE-NATIVE-ZIP-MULTIVOLUME-FIX-20261023-32db9a04-V1，Issue #26）。** 前置 SHA 复核通过（bridge 0da97520、test a29dfde4、runner b3bdbfb0 与冻结一致）后实施：`ArchiveOpenCallback` 保存 `file_name_of(source_path)` 的 `source_name_`，`GetProperty(kpidName)` 经 SDK `Convert_UTF8_Buf_To_Unicode` 转换（失败 E_INVALIDARG）、`SysAllocStringLen` 独立分配（失败 E_OUTOFMEMORY）、仅成功后置 VT_BSTR；其它 propID 保持 VT_EMPTY/S_OK。C7 实施准入 `local-c7-native-zip-multivolume-go-v1.json` 已补建。product-host-03（ext4 同源 snapshot、22 项输入与 02 逐字节一致）真实验证：F-Z02 全八项 PASS（positive 完整三文件 bytes/CRC/SHA/目录/身份/句柄、缺/错密码、缺卷 102、损坏卷、取消、冲突、外来），F-Z01/F-R01/F-R02 保持全 PASS，确认修复闭合且 RAR3 无回归。

**修复二：Auth remote-network-first 相位（裁决 auth-network-priority-test-adjudication-v1.json）。** 测试注入从 source READ（`fail_read_path`）改为精确 source OPEN（新增 `fail_read_open_path`，在 fakeops open 的 read 分支对象存在性检查后返回 NETWORK，不冒 NOT_FOUND）；注入设置于 inspect 成功之后的 extract 重开 source 阶段，属 SOURCE_OPEN 相位；NETWORK 期待、零创建、原字节、身份、句柄归零与 no_mutations 断言全部保留。该例在 product-host-05 实际执行并 PASS；普通 source READ 错误映射缺口 AF-SOURCE-READ-ERROR-MAPPING-01 保持开放，不并入本次修复，本例不声称覆盖 source READ。

**修复三：RAR5 handler 匹配（冻结 C5-ARCHIVE-NATIVE-RAR5-HANDLER-MATCH-FIX-20261024-32db9a04-V1，发现 AF-RAR5-HANDLER-MATCH-01）。** product-host-03 首次将矩阵推进到 rar5-stored-control 并暴露 inspect 103：SDK 注册名 `Rar5`（Rar5Handler.cpp:3399）与 `handler_name_matches` 的精确等值不匹配，RAR5 输入永远选不中 handler；rar5 样本历史仅有 oracle 准备、从未在产品 Host 运行。最小修复四处：a) 家族匹配仅 `format=="rar"` 额外接受 `"rar5"`；b) Open 纯格式不识别（卷错 OK、无密码请求、非 E_ABORT）时 continue 试下一候选，密码/取消/卷错误分支立即 return 的优先级不变；c) RAR 传指向 0 的 `searchHeaderSizeLimit`、zip/7z 保持 nullptr——`FindSignatureInStream` 对 null limit 会无界读全流到 EOF，真实 SMB 不可接受；d) continue 前 `initial_stream()->Seek(0)` 复位——Rar3/Rar5 的 `CInArchive::Open` 都从进入时当前位置读 marker 且失败不复位，product-host-04 的真实失败证明不复位时第二候选从 offset 7 读取必然失败。product-host-05 全绿：32 FORMAT（含 rar5 六项）+ 12 AUTH + MULTIVOLUME_CJK_BASENAME（同 F-Z02 固定磁盘 bytes 的内存中文同基名"分卷样本.z01/.z02/.zip"副本，验证 UTF-8 转换与 SDK 原生 ReadVols 定位）全 PASS，exit 0；product-host-06-full 完整 Host（无 filter 全部 17 个测试段）exit 0、64 秒。诊断用临时 handler 枚举程序（确认 SDK 仅注册 Rar/Rar5/7z/zip 四个 handler）未纳入产品或测试源。

**Core S1 Vulkan 头文件补充与 owned 重建（补充冻结 C5-CORE-S1-VULKAN-HEADER-SUPPLEMENT-20261024-V1）。** 首次构建失败（build-execution-02：libplacebo stubs.c 缺 vulkan/vulkan.h）现场原样保留。按 vulkan-header-readiness-v1.json 从本地独立 Vulkan-Headers 仓固定 commit `8d6039a455a7ecc7d2a592ff97f62db4e59b70bf`（1.4.356）以 `git archive` 文件级白名单导出最窄 18 文件（15 头 + 3 许可证）并入 owned libplacebo `3rdparty/Vulkan-Headers`；父 gitlink 74d8a6 本地缺失，未冒用其身份；未安装系统 Vulkan loader、未引入 NDK sysroot、未改 libplacebo 源与 configureOptions。assets 修改：`source-lock-v1.json` 新增该 fixedGit 白名单条目并迁移 ownedRoots 至 -05；`materialize_and_build.py` 增加白名单专用导出与提取（允许 libplacebo 父归档 gitlink 占位空目录，逐成员闭包校验）。两次中间失败（-03 assets KeyError、-04 占位目录冲突）的 first-error 现场保留。最终 build-execution-03：prepare-mpv/materialize-deps/build 全 exit 0，53 步骤全过，libmpv.so.2.5.0 生成，pkg-config 私有 prefix、ELF64、RPATH、ldd 全解析与六依赖私有加载由脚本 require 校验通过；receipt 状态 `BUILT_LINKED_BEHAVIOR_NOT_RUN`。**Core 业务行为测试仍未开始**：`mpv_seek_completion_core_test.c` 未创建，因果 RED→实现→GREEN 为后续切片。

**Android JVM 与 Debug 构建。** `:app:testDefaultDebugUnitTest` 28 suites/163 tests、`:app:testDefaultQaUnitTest` 177 suites/1244 tests，均 0 failures/0 errors/0 skipped；`assembleDefaultDebug` exit 0（BUILD SUCCESSFUL 5m12s，71 tasks）。新 Debug APK x86_64 45,384,262 bytes、SHA-256 `688f989d433149c96c3121a3169731f7c0f1ab61531973b569265eef54f2eb29`、时间戳 2026-10-24T22:19；Universal Debug `07f1833d22cc7f486388640afcfd34e1e881a225ba8bd316ef01f8e323ac75e7`。该 APK 为 Debug 身份，不是 QA/Candidate/Release；Native libplayer 未在本轮重建，Android 链接/ABI/typedJNI 门未因 Host 绿而代签。

**治理与边界。** 独立审核平台（作者外 Agent）多次尝试均因模型并发上限失败并如实记录（见 native-rar5-adversarial-self-review-v1.json）；本次以 Root 身份的结构化对抗自审替代（自审发现并闭合了全流搜索与流复位两个真实风险），**真独立审核未完成、不冒称**，最终 Git 前若平台恢复须补做。遗留开放：AF-SOURCE-READ-ERROR-MAPPING-01（需独立真实复现与范围冻结）；F-R03/F-R04 中文密码 RAR 仍 NOT_READY（无 RARLAB 许可确认，不得以英文密码或参考工具通过冒充）；QA/Candidate/Release 三包、loopback、设备故障矩阵（192.168.3.5556 系未实测）、80–100GB/HWC 逐帧验证维持 DEFERRED/NOT_RUN；G2–G5 未准入不代签；GATED_CANDIDATE_SHA=NOT_CREATED、RC/FINAL_INTEGRATION 未完成；UNATTENDED_MULTI_ENDPOINT_DELIVERY=BLOCKED。本轮运行证据：product-host-03/04/05/06-full 与 build-execution-03 的 host.log、command、readback 已归档至 tmp/data 对应目录并纳入版本控制。
