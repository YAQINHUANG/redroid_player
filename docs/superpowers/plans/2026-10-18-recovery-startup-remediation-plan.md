# 2026-10-18 启动恢复补充整改计划（C5 Freeze）

**修订历史:**

- V1 (2026-10-18): 依据用户最新审核流程授权、Plan V7/Test V5 的 Astra 独立预审及 Local C4，冻结启动恢复最小修复、真实回归与 R1 专用维护门；业务验证尚未运行。

```text
DOCUMENT_STATUS: C5_FROZEN_IMPLEMENTATION_PLAN
TASK_INTENT: PRODUCT_DELIVERY
P_ID: P-RECOVERY-STARTUP-20261018-V1
BRANCH: codex/tl-perf-01-stage1-20260903
BASELINE_SHA: 32db9a0440f7a5ba237477dafdacb7399239a961
LOCAL_TECHNICAL_DECISION: IMPLEMENTABLE
INDEPENDENT_PLAN_REVIEW: ASTRA_HIGH_PASS_PLAN_ONLY_0C_0R
FREEZE_REFERENCE: C5-RECOVERY-STARTUP-20261018-32db9a04-V1
IMPLEMENTATION_SCOPE_X: X-RECOVERY-STARTUP-20261018-32db9a04-V1
REVIEW_POLICY: LOCAL_ASTRA_HIGH_FOR_SLICES_WEB_FOR_MAJOR_STAGES
IMPLEMENTATION_AND_NEW_TESTS_AT_FREEZE: NOT_RUN
R1_AND_ORIGINAL_S2_AT_FREEZE: NOT_RUN_AND_BLOCKED
GATED_CANDIDATE_SHA: NOT_CREATED
RC_AND_FINAL_INTEGRATION: NOT_COMPLETED
```

## 授权、审核与 Local C4

用户在本任务中先明确允许一个完整网页审核通过即可，随后进一步明确：“有本地astra审核通过也可以，网页版当作大阶段审核”。该最新指令覆盖本任务原有小切片必须等待正式 A/B 网页审核的前置要求。切片继续保留独立计划审核、真实测试、独立代码审核和数据安全门；网页意见留作大阶段验收、推送后复审与适用的最终交付审核。本次不修改仓库通用流程文件，不将这一覆盖伪装成旧网页结论通过。

唯一有效设计输入为 [Plan V7](2026-10-18-recovery-startup-design-draft.md)，SHA-256 为 `CDDB9A932C198EA897C2CD89B018742A5199A38A3833ECA2BB8BA8CD1FF75A60`；有效测试交接为 Test V5，源文件 `tmp/data/delivery-20261018/resume-02/test-design.txt`，SHA-256 为 `530EBDEADE8615FC242861B092A2CF166F156A2CBA2FB8646E8C181A4444C59D`。这些输入已由独立 Astra high 重新计算摘要并检查当前源码，结论为 PASS_PLAN_ONLY、Critical 0、Required 0；不是实现或运行通过。测试交接须原字节归档，不能把临时文件遗漏出最终必要证据。

正式 Web A 对旧 V6/Test V4 的 CHANGES_REQUIRED 永久保留，原文见 [归档答复](../../provenance/delivery-20261018/browser-repair-01/web-a-design-response.txt)。D1—D4 已在 V7/V5 纳入真实接线、同步取消边界、可信清退和保留数据升级合同。Web B 页面加载错误后回复与补全均截断，未接受为正式裁决；最终短格式重试在输入期间工具超时，未点击发送，草稿保留。不得报告 Web B PASS，亦不得将这些网页错误当作软件失败。用户最新覆盖后停止该轮网页重试。

Local C4 复核确认：真实 DAO、KeystoreCrypto、Repository 构造和 Default 路径均存在；恢复目录 setter 仅设置同一 noBackupFilesDir，不替换既有 key；Registry 同步 API 可在不修改其格式或实现的条件下确认清退。V7/V5 已写明四项 R1 结果独立、同一 Native、无直接旁路、同步调用不承诺即时取消、可信重读不等于断电耐久。残缺网页中可见的相同建议属于实现后检查项，没有给出推翻这些已写合同的新反例；Astra 对可见论点的独立核对亦为 0 Critical/Required。缺失的网页部分不猜测、不关闭为正式 Finding。

本次冻结仅补齐已确认的启动前置准备缺陷。八笔实际旧任务的加载、JNI 逐笔返回与原压缩业务结果仍 UNKNOWN。原 `C5-DELIVERY-REMEDIATION-20261011-32db9a04-V1` 和 `X-DELIVERY-REMEDIATION-20261011-32db9a04-V1` 保持不变；不借用原 S7 或 Timeline 范围授权本修复。

## 精确实现范围

生产仅允许修改：

- `github/mpv-android/app/src/main/java/is/xyz/mpv/MpvApp.kt`
- `github/mpv-android/app/src/main/java/is/xyz/mpv/smb/SmbRecoveryService.kt`
- `github/mpv-android/app/src/main/java/is/xyz/mpv/smb/SmbRepository.kt`

测试仅允许新增 `github/mpv-android/app/src/test/java/is/xyz/mpv/smb/SmbRecoveryServiceTest.kt`。真实 Service、Repository、Registry 配合私有状态化 Native fake；不改共享 FakeNative 默认行为，不新增 Application 注入框架。既有 Registry、Repository、目录锁、配置 Gate 等测试作为相关回归入口运行。

必要进度、审核、测试与来源证据归档可同步更新；正式文档追加修订历史。现有已冻结构建脚本可按其原授权调用，生成产物先保护旧身份并明确归属。本补充不改 Native、Registry、Gate、Gradle、数据格式、key、第三方仓或设备脚本生产实现；发现确需这些变化时返回设计审核，不静默扩大清单。

## 实现合同

1. Application 保留原 Registry/context 初始化顺序，以 ManualSmbRootDao、KeystoreCrypto、SmbNative.Default 和同一 Registry 原位构造 Repository，再交给 Service；恢复留在 IO 协程。最终不存在可达的直接 Native 恢复旁路。
2. Service 顺序处理可信加载的旧 session 记录，保留当前 session 跳过规则，持目录锁 D 后进入配置 Gate C。Repository 在同一个 C 内调用 ensureNativeRootLocked 并立即恢复；禁止 C 重入和 C→D。准备与恢复使用同一 Native。
3. 准备失败、实际 Native 响应、Native 调用失败分域。准备 NOT_FOUND 不得伪装为 marker NOT_FOUND，不合成允许清退的 JSON。保留现有 11 项恢复参数映射与 Native 身份保护。
4. 解密取消在普通异常 fallback 前重抛；普通解密失败仍允许原有有效会话 fallback。取得 C 后、同步 addRoot 返回后且 recover 前、同步 recover 返回后均检查取消。同步调用已进入后不承诺立即中断，不整体 NonCancellable，不用外围超时冒称 Native 已停止。
5. 释放 C 后持 D 解析响应；仅真实 Native OK/NOT_FOUND 且合法空残留时进入原清退路径。清退前显式检查取消；随后 remove 必须 OK，可信 load 必须 OK 且目标 token 不存在，才计已确认清退。任何清退未确认或可信性异常中止整批；普通单条准备、调用或响应失败可保留该条并继续。取消传播。
6. remove/load 各自同步加锁，两次不是原子事务，不跨挂起或 JNI 持 Registry 文件锁。最后取消检查之后、同步清退期间到达的取消不承诺阻止或回滚；已完成清退不重建。可信重读不证明断电耐久，失败不证明文件一定未改变。
7. 诊断仅固定 phase/code/count，涵盖可信加载、session 跳过、准备、Native 调用/返回、响应和残留、清退确认及批次结束/中止。不得输出凭据、token、目录、key、完整 Registry、原始响应或异常消息；日志不能替代可信落盘终态。

## 切片与测试门

范围内按以下顺序连续执行，无需逐片再请求用户批准：

1. R0-RED：先用现有可编译旧构造写 RS-01。未注册根 fake 返回有效非空 JSON code=20、空 residualPaths；期望 addRoot→recover、11 项参数与可信清退，留下真实行为失败。编译失败、null、坏 JSON、全被 session 跳过均不算该 RED。
2. R0-GREEN：只做三生产文件最小修复，测试仅作新依赖必要接线，保留原 fake 状态机和断言；随后补全 Test V5 的 RS-02 至 RS-16。
3. R0-REVIEW：定向、相关完整及完整 JVM，所需 Native Host、Debug/QA/无 seam 构建、来源绑定、独立 Astra high 代码审核、整改重测、Markdownlint 与 CodeGraph。未运行、Ignore、超时、无终态均不得计通过。
4. R1：通过本地门后，仅对已授权同一 5556 的精确八笔可信旧记录执行保留数据升级和一次正常冷启动恢复观察。
5. R2：可信空 Registry 和 idle 重新成立后，回到原 S2 的真实 JNI、故障矩阵与独立验收；通过才继续原冻结 S3—S8。新范围不提前宣告原 S2 或 Timeline 阶段通过。

RS-04/05 配对验证普通解密失败的有效 fallback 和取消必须传播；RS-13 在同步 addRoot 已进入后先取消、再放行 OK，断言零 recover；RS-14 对同步 recover 同样先取消再放行 OK 空残留，断言保留记录。RS-16 以真实自建 Registry 的可信条件损坏验证清退拒绝、零成功计数/日志和批次停止，仅证明实际触发分支，不冒称 IO/断电矩阵。测试清理统一 cancel→释放 latch/自建占锁者→有界 join，再按 D→C 重取；不得 sleep 制造竞态。

每次重型验证前检查内存并串行执行，Gradle workers=1；临时/测试数据、日志、应用数据和受保护产物均放项目 tmp/data。失败立即保留命令、真实退出码、首错和 traceback，查明原因再决定下一步，不盲重试。

## 构建来源与升级门

现有混合工作区的 16 个生产差异均位于原 X 清单，2200 个 app-main/构建输入与此前绑定一致；此事实不覆盖本次尚未实现的修改。存在忽略的 libs/jniLibs/obj 产物及仅含 sdk.dir 的 local.properties，均须归属并保护，不清开发缓存或未知工作。

当前生产 x86_64 libplayer 仍为旧包同源库，现有 QA 生成库带 QaSeam。不能直接以 assembleDefaultDebug 冒称含最新 Native。使用原已审 `build_archive_variants.ps1 -Mode Candidate` 时，它先 IncludeSeam=false fresh 构建 x86_64，再原子发布并 assembleDefaultDebug；部署选择它绑定的唯一 universal APK，避免 ABI split 4046 对旧 universal 8046 形成降级。最终以实际产物为准，不使用降级参数。

脚本名中的 Candidate 只表示无 seam 的 Debug 开发工件，不是正式候选或 RC。外层必须实际核实 fresh Native、发布路径与 APK 内 x86_64 Native 三者摘要相等，核对无 seam、完整包内 Native 清单、Manifest、applicationId、版本、ABI 与有效 APK 签名。其他 ABI 未验证要明确记录，不以 x86_64 测试覆盖它们。新包全部实际源码/资源/配置/依赖/Native 输入须有精确归属与摘要；未知工作不能混入构建或提交，来源不闭合则不部署。

PM 持久化的旧当前 signer 摘要为 `09105C54ED0BB5ED979C5AC18BD3BE5CF5506C7C18FE2813527FDC87CFE41347`；这是只读平台身份，不是完整旧 APK 签名验证或升级通过。新 APK 须单独通过本地签名验证并满足平台接受的签名和版本连续性；无卸载、清数据、重建 key、降级或清 SMB 配置兜底。

## R1 专用维护与终态

用户已明确授权通过正常机制恢复这八笔，保留 SMB 配置；该授权与新夹具仅限 `/codex-delivery-20261013` 的边界分开。R1 允许特定八笔仍在可信 Registry 时部署修复包，解决原空 Registry 前置条件无法先满足的循环；不接受任意非空 Registry，不改变原 S2 门。

同一部署前窗口绑定实际 5556/Android 用户、旧 APK SHA `3BDF3683D0A73F06D9D9DAE398EAB8401957857A0D802DE397EE2DD19A621DF0` 及四个已绑定成员、HMAC 可信的精确八笔集合、1123 字节及快照 SHA `196DA83E8C8893687B1CFDAE8BDD472C58CDB9448B8A799A4F50B9FFF2C6FE12`、原配置和 rootId 匹配，并独立确认无播放和其他活动任务。WRITING 字段或没有 App PID 都不能独自证明 idle；任何新增未知记录、身份或配置变化均不部署。

安装后只作一次受控正常冷启动，不先浏览根或手工注入。分别裁决真实 Application 恢复链、授权记录清退、可信落盘终态、原压缩业务成功；前三项证据不能推导第四项。R1 清退终态要求原八笔均消失、可信重读为空、没有未知新增、配置不变、无未结束调用或未解释中断。超时、进程退出、拒绝、残留或可信性问题停止后续推进，不反复启动刷结果，不手工重建真实 Registry/key/marker。

原 S2 重新通过以及后续相应门满足后，给能连通且核实身份的 5551、5555、5556 安装同一份已绑定 APK；各端口独立核验，不把传输完成当安装完成。本补充不新增用户媒体写入、第三方修改或人工触控验收。

## Git、后续交付与停止条件

必要测试、独立实现审核、文档、来源、设备与相应阶段验收门通过后，按用户既有授权精确暂存、中文 commit、正常 push，并核实远端 SHA；随后以最新网页 Pro 做大阶段/已推送 SHA 的复审。禁止 force push、重写历史、自动 merge、绕过保护、git add -A、清理未知 worktree 或丢弃既存工作。本补充不会因本地计划审核通过就提前允许未过设备门的交付提交。

超出精确实现清单、Native/Registry/格式/锁/数据语义变更、真实未解决 Critical/Required、构建来源或必需验证失败、未授权数据操作均停止对应步骤并整改或回到设计。网页旧故障在用户新审核流程下不再阻止本地切片；正式大阶段与最终交付适用网页门仍需真实完成。

当前五项原阻断、Timeline 阶段、候选验收与最终集成不能由本补充计划代替。RenderNode 7/8 不引入，80–100 GB 和 HWC/Composer 保持既有延期。界面透明度、压缩控制区和时间线底置仍在当前交付后处理。范围完成或真实产品语义/外部授权硬门出现时再交用户验收；普通范围内步骤连续推进。
