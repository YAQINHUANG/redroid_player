# 2026-10-11 交付整改计划（C5 Freeze）

**修订历史:**

- V1–V11 (2026-10-11 至 2026-10-17): 按 A/B 裁决、独立计划审核与 Local C4/C5 逐步细化五项整改、精确路径、测试入口、设备/临时路径合同和 JNI 前置门；保持原 Freeze 与风险边界，按当时证据记录未实现或未运行状态。
- V12–V15 (2026-10-21): 追加本地完成顺序补充 Freeze；记录 S3/F-02 最终定向与 QA JVM、作者外审核及历史/字段勘误、Root C6 Issue #23；记录 Root directory identity 有限 JVM/Debug 闭环和 Stage A tests-only 计划，原失败和设备/交付门保持不变。
- V16 (2026-10-22): 记录独立 7z 分卷逻辑流范围的 Native/Host、相关 JVM 与 Android QA/x86_64 Debug 限定本地结果及 0C/0R/0O 独立复审；保留失败、Universal 未接纳和 mirror 单库变化的原始归属；明确文档审查与 Root 总本地接纳未完成、设备及全局交付门仍 BLOCKED。
- V17 (2026-10-22): 追加 S4/F03 本地闭环与独立终审事实，纠正并发续跑时旧报告“Gradle 未运行”的时点表述；明确 S5→S6→UI 独立 Freeze 的当前交付顺序及各自门禁，保留设备、候选、RC/Final 和 Git 阻断。
- V18 (2026-10-22): 记录 S4 Root 后续接纳、S5/T01 真实 RED 与原运行 UNKNOWN、只读资源恢复及 byte-exact 证据检查点；更新 S6/UI/02B/02C/Stage 3 的当前计划与审核门，不将计划审核或资源恢复写成实现/测试 PASS。
- V19 (2026-10-23): 记录 10-22 S5/T01 三轮 JVM 与 Debug 的有限本地结果、10-23 独立复核和归档；原运行 UNKNOWN、Root 接纳待办及整体交付 BLOCKED 保持不变。
- V20 (2026-10-23): 记录 S5 Root 有限本地接纳及 S6/T02 真实 RED、恢复授权和当前未完成门；候选、设备及整体交付仍阻断。
- V21 (2026-10-23): 记录 S6/T02 有限本地代码、JVM、Debug、独立复核及 Root 有限本地接纳；候选、设备及整体交付仍阻断。
- V22 (2026-10-23): 记录播放器控制区 UI 的冻结范围、本地 JVM/Debug、最终独立复核和 Root 文档门前状态；候选、设备、Release 与整体交付门仍未关闭。
- V23 (2026-10-23): 记录 UI Root 有限本地软件接纳与 APK 身份校正归档，更新 G1/ZIP/RAR 后续门状态；候选、设备、Release 与整体交付门仍未关闭。

```text
DOCUMENT_STATUS: C5_FROZEN_IMPLEMENTATION_PLAN
TASK_INTENT: PRODUCT_DELIVERY
P_ID: P-DELIVERY-20261011-V1
HISTORICAL_LOCAL_MODEL_OVERRIDE: GPT-6_LUNA_MAX_FOR_THIS_TASK_ONLY
CURRENT_MODEL_ROUTING: code=GPT-6.1-SOL-high; tests=GPT-6.1-SOL-medium; plan_review=GPT-6.1-SOL-xhigh; documents=GPT-6-LUNA-max
LOCAL_SEQUENCE_SUPPLEMENT_FREEZE: C5-DELIVERY-LOCAL-COMPLETION-20261021-32db9a04-V2
BASELINE_BRANCH: codex/tl-perf-01-stage1-20260903
BASELINE_SHA: 32db9a0440f7a5ba237477dafdacb7399239a961
BASELINE_TREE: a817177cceb134744b3e3f517f6ec20c8099526d
UPSTREAM_SHA: 32db9a0440f7a5ba237477dafdacb7399239a961
FREEZE_REFERENCE: C5-DELIVERY-REMEDIATION-20261011-32db9a04-V1
IMPLEMENTATION_SCOPE_X: X-DELIVERY-REMEDIATION-20261011-32db9a04-V1
TARGET_SHA: NOT_CREATED
GATED_CANDIDATE_SHA: NOT_CREATED
C2_WEB_A: APPROVED_OPINION_RETAINED
C3_WEB_B: CHANGES_REQUIRED_RETAINED_LOCAL_TWO_REQUIRED_DESIGN_CLOSED
C4_LOCAL_FEASIBILITY: IMPLEMENTABLE
C5_FREEZE: FROZEN
IMPLEMENTATION_AUTHORIZED: YES_WITHIN_SCOPE_X
LOCAL_TECHNICAL_DECISION: IMPLEMENTABLE_DESIGN_ONLY_TESTS_NOT_RUN
C9_WEB_MODEL_AFTER_PUSH: LATEST_PRO_AT_REVIEW_TIME
TESTS_AND_BUILDS_AT_C5_FREEZE: NOT_RUN
```

本计划冻结在基线 `32db9a0440f7a5ba237477dafdacb7399239a961` 上，只授权 `X-DELIVERY-REMEDIATION-20261011-32db9a04-V1` 中的 S1–S8、精确 allowlist、必要文档和正常阶段 Git/复查。Web B 原裁决保留 `CHANGES_REQUIRED`；Local 对两项 Required 作 `DESIGN_CLOSED`，Astra 与 Local C4 判定 `IMPLEMENTABLE`。C5 Freeze 时所有业务行为、构建、设备和 Release 验证均未运行，不能追认为 PASS；后续执行状态按时间另行记录。Web 原始意见、Chat URL 与 hash 见 [设计审核记录](../reviews/2026-10-11-delivery-remediation-design-review.md) 及 [不可变证据副本](../../provenance/delivery-20261011/)。原 `LOCAL_MODEL_OVERRIDE` 仅属历史任务记录；当前角色分工以 `CURRENT_MODEL_ROUTING` 为准，不改变网页 Pro 复查合同或治理默认。

## 1. 输入证据与当前裁决状态

- C0 核实的基线为分支 `codex/tl-perf-01-stage1-20260903`，HEAD/upstream 同为 `32db9a0440f7a5ba237477dafdacb7399239a961`；远端真实默认分支为 `codex/playlist-delete-hotfix-20260810`，当时已知 SHA 为 `def94cbe363c06415ce07a0daa7307db8ea257d3`，集成前必须重读。初始清单有 528 项：527 个文件约 31 MB，另有一个未遍历的未知 worktree 目录；PRD V13 是既存跟踪修改。其余未归属内容原位保护，相关 WIP 按第 9 节逐项审核，不把初始清单或旧 SHA 当作当前验证结果。
- Web A 原文 `APPROVED`、Web B 原文 `CHANGES_REQUIRED`；不可变响应副本、原始哈希和 Chat URL 见 [设计审核记录](../reviews/2026-10-11-delivery-remediation-design-review.md)。Web B 仅留下 F-01 预检身份包/执行复核、T-02 同 URI 媒体代次两项 Required。Local 按 Astra 独立计划审核逐项闭合设计，未更写 Web 原裁决。
- Astra 由本任务独立子代理 `plan_safety_review`（GPT-6 Astra/high）完成本地静态计划审查；主编排据其结论签发 C4 `IMPLEMENTABLE`。本地审查依据与裁决见 [设计审核记录](../reviews/2026-10-11-delivery-remediation-design-review.md)；该内部审查没有网页 Chat URL 或逐字原文，不虚构此类引用。
- Astra 对 S3 的 F-02 计划补项作最终只读预审，结论为 `IMPLEMENTABLE`：现有 Gate、Manager 和 Options 测试不能证明真实 Fragment 在身份查询 Deferred 后不会重读密码。Local 接纳在同一冻结 F-02 行为门增加真实压缩 Fragment 调用方测试；不改变 C5 Freeze reference、产品范围、风险等级或 Service/Gradle 范围。此为计划审核与 Local 接纳，不是 S3 实现、RED 或测试 PASS。
- 本地 Sol 与 Astra 的静态分析不是动态测试。五项发现的行为测试仍为 `NOT_RUN`；历史失败记录不得补造成当前 RED。
- 新文件安全 L3 已纳入 C5 范围：F-01 覆盖授权/目标身份、F-03 ABSENT 创建授权/恢复日志一致性，F-02 秘密所有权为安全约束。精确源码和行为门映射见第 4、5、7 节；范围外发现须停止并回到审核，不得静默扩项或以普通 P1/P2 代替 L3。

## 2. 产品结果与硬边界

目标是在已冻结范围 X 内完成五项软件阻断修复、必要的文件安全 L3、受影响验证、独立代码审核、文档同步及精确 Git 交付。不得改动第三方仓，不得将旧 Timeline Freeze 当作新文件安全修复的授权。

- 不扩大用户媒体/真实数据操作；不清除既有 SMB 配置。参考设备 `192.168.192.159:5555` 永远只读；设备/NAS 写操作需现行明确授权。Host fixture 可在冻结的隔离夹具内验证。
- 不执行 force push、history rewrite、自动 merge、绕过保护或默认分支集成。远端默认分支在集成前重新核实；发生基线漂移时停止并复审。
- 80–100 GB 4K Remux 长窗口与 HWC/Composer 逐帧验证继续 Deferred/Not Run。它们限制最终外部验收，不阻止门内的软件整改，也不能被记为 PASS。
- 本轮窄修先保持 `versionCode=46`、`versionName=2026-04-25-release`；正式候选仍按届时 Release 合同核定，不能把当前版本值视为永久豁免。Debug、unsigned Release、QA-Candidate、Gated Candidate、RC、Final 分别绑定各自 SHA 和证据，互不冒名。

## 3. 共用设计不变量

1. 用户确认时冻结所有异步操作所需的参数、路径、对象身份和一次性授权；迟到回调不得重读 UI、当前目录或当前媒体。
2. 取消、skip、未决或失效请求在执行层零提交。最终写入点重新核对目标身份、类型、父存储身份和 no-replace 条件；缺失、错位、非法状态或变化均 fail-closed。
3. 所有权转移有明确接收确认。转移前由原 owner 取消并清理；转移后由执行 owner 处理终态和秘密清零，普通 UI dismiss/销毁不得反向清除已转移任务。
4. 回滚只针对账本确认的本操作副作用。不得删除未知路径，也不承诺超出当前事务能力的整任务回滚。
5. 只增加解决本计划问题所需的最小类型或测试 seam；不引入横跨归档、文本保存和 Timeline 的统一任务框架。

## 4. 整改项与验收合同

### 4.1 F-01：解压冲突及覆盖对象安全

- 冲突决策必须显式且任务内一次性；规划未完、未决或取消时零提交。`applyToAll` 只能作用于同一 operation 中已枚举、兼容冲突类，不能跨任务泄漏。
- `SKIP` 对应条目零写；`RENAME` 保留 `nativeIndex`，改 `outputPath` 后执行 CREATE/no-replace；不能继承 OVERWRITE 授权。探测错误不能当成 NOT_FOUND。
- OVERWRITE 授权必须以 `(nativeIndex, outputPath)` 对齐，携带确认时目标身份、普通文件类型、size、mtime/ctime 和可用性信息，并贯穿 Repo、SmbNative、MPVLib、JNI、request、Target 至现有事务的 `expected_destination`。缺失、错位、非法 mode、目标消失、身份/可观察版本/类型变化一律拒绝；不隐式刷新授权。目标完整内容若被远端隐藏变更，不宣称可识别。
- 预检身份包冻结主归档及 UI `volumeSet.volumePaths` 列出的全部分卷：file identity、storage identity、size、可用的 mtime/ctime，以及按原 `nativeIndex` 排序的完整 entry 元数据记录。entry 记录逐字段比较，至少包括原始 path/type/size。完整分卷列表必须由 UI 经 Repo、JNI 传入 `ArchiveInspectRequest`；当前 UI 尚未把完整 `volumePaths` 传给 inspect，执行修订须补齐此链路。Native inspect 预开全部已枚举分卷并以同一 handle 读取 stat；`Archive7zipInputStream` 复用 `RemoteInputStream.handle` 提供同 handle stat，`GetSize` 和 `SeekEND` 也使用该 handle。必须先只读枚举完所有 entries，再生成最终身份快照，不能沿用旧代码过早复制的列表，也不能用 7zip 实际请求过的 `volume_paths` 冒充全量分卷清单。
- Native 在第一个 `mkdir` 或临时文件创建前，统一复核主归档、所有分卷、目标 root、全部既有父级 index/storage guard 和完整 entry 元数据。源、任一分卷、根、父级或条目发生变化、缺失或身份不可确认时，整批未提交计划零写并要求重新预检；不刷新旧授权。extract 阶段预开并持有全部冻结分卷供 OpenCallback 复用；拒绝任何未冻结新增卷，惰性请求未冻结卷时 fail-closed。不对归档全文件内容做哈希。
- `ArchiveExecutionPayload` 冻结目标 root、directory、index 与 storage identity；导航或销毁使未提交预检失效。目标 root 及每个已存在父路径前缀均冻结 storage 与对象/index 身份，防止同一 storage 上目录被替换。root 和 parent guard 由 Bridge 持有并比较 front/root 与 back/parent guard handles，保证真实 ZIP→Bridge→Transaction Host 夹具可覆盖，而非仅在 JNI 保持身份。首个 `mkdir` 前复核全部既有前缀的 index/storage guard；新建目录成功后记录创建对象身份并持有 guard。`ABSENT` 必须来自真实 `NOT_FOUND`；若创建时目标已出现，不能认作本操作创建物，必须拒绝并重新预检。真实 Bridge 持 guard 至抽取及清理结束；嵌套前缀沿用已验证 handle，临时目标 stat 也核对 storage identity。Host fake handle 必须绑定对象身份，不可只绑定可变路径。
- 归档事务在 commit 搬备份前还须核对 destination 路径仍匹配 expected；真正保护仍依赖同一已验证 handle、SMB 禁止 `SHARE_WRITE/DELETE` 和 `no-replace`。单次 pathstat 不能消除 TOCTOU，也不保证能防御绕过 SMB 的服务器本地改动；不夸大该检查的保护能力。
- 目录清理不得先释放 guard 再执行无身份 `rmdir`；不能在保留身份校验的情况下安全清理时，返回精确残留目录/路径事实。
- 事务边界按现有逐文件原子语义：失败中止未提交条目并恢复当前失败替换；前序已提交条目保留，报告部分完成数量及残留。不得实现或声称“整个归档失败即回滚所有此前条目”。
- 验收：Robolectric 通过真实 Fragment 提取入口和对话框按钮运行，捕获实际提交 payload；现存目标普通确认而未明确选择 OVERWRITE 时提交数必须为 0。覆盖 cancel/back/destroy 后迟到回调零提交、skip 后目标消失仍不提交该条、rename 保留 `nativeIndex` 且只走 CREATE、overwrite 使用当次目标指纹、同任务 `applyToAll` 与跨任务重新决策。真实 ZIP→Bridge→Transaction Host 集成测试覆盖完整分卷列表、entry 元数据逐字段快照、`GetSize`/`SeekEND` 同 handle、root 与 parent handles、既有前缀 index/storage 变化、嵌套跨 storage、CREATE/RENAME 最终抢占、陌生目录不得删除和逐文件原子恢复。fixture fake 必须按对象身份绑定；不增设 guard 专项测试或扩展 `archive_smb_io_test`。两条目部分完成测试须证明第一条保留、第二条原字节不变并返回部分完成。使用字节/哈希验证，不能只查存在。

### 4.2 F-02：压缩预检和 Manager 所有权

- 确认时冻结参数、root/dir/source、选项与可清零 `CharArray`；UI 清输入框后不能重读。取消、返回、销毁或导航只使尚未被 Manager 接收的预检失效。
- 解压 Fragment 当前可能先置 `handedOff`，再由页面 Job await `submitArchive`；页面取消时，Manager catch 可能关闭已经入队的密码 payload。F-02 必须先拆开 Manager 的明确接收确认与等待任务终态，再由解压、压缩两个入口接入该边界；`handedOff` 只在真实接收成功后设置。
- 保留 `submitCompression` 当前等待契约，不把其返回当接收证明；UI 改用新的同步接收入口明确确认 Manager 已接收。`FileOperationManager.submit` 当前在无界 `Channel` 入队后等待 `firstPauseSignal`，调用方取消 catch 可能关闭 payload；接收边界必须避免这类竞态。不得为了测试把 Channel 改成有界。
- Manager 成功接收即拥有 payload 和后续清理责任；失败仍由原 owner 清理。预检 Job 不等待任务终态；不得用 `UNDISPATCHED` 或 `onDismiss` 扩大生命周期。Manager 已接收但任务未完成时，即使 UI 销毁，Manager 仍持有快照密码供任务使用；普通 dismiss/销毁不得取消任务或清除 Manager 拥有的秘密。任务终态由 Manager 按冻结合同清零，真正任务取消由执行层明确处理。
- 验收：纯 Kotlin Gate 验快照、预检失效、单次接收；先验证 Manager 接收/等待终态分离，再分别接入解压、压缩两个入口。两条路径都证明接收前取消零提交、接收后 UI 销毁仍继续且密码有效、接收失败由原 owner 清理、终态由 Manager 清零、回调重复不重复提交。真实无界 Channel 中阻塞执行 `compressionHook`，结合延迟身份查询验证 Manager 确实已接收；不得为测试把 Channel 改成有界。
- 新增真实 Fragment 行为测试 `github/mpv-android/app/src/test/java/is/xyz/mpv/browser/FileBrowserCompressionSubmissionTest.kt`：使用真实压缩 dialog 按钮和身份查询 Deferred，验证先冻结快照并清空输入，Gate 只接收一次且秘密不调用 `toString`；cancel、back、导航或 destroy 使未接收预检失效；只有 accept=true 后才 dismiss；Gate 快照与 Manager payload 独立复制并各自持有所有权；正常提交后的重入 dismiss 不关闭已接收 payload。复用 S2 已有 Fragment 窄 seam，不新增依赖、不改 Service 或 Gradle 配置、不扩大产品/风险合同。

### 4.3 F-03：TXT ABSENT 创建授权

- 将 CREATE 与 UPDATE 互斥。用户确认时的 ABSENT 只授权本次 CREATE；不能用旧 PRESENT expected 回退取得覆盖资格。保持现有 typed version/API 能力，不做无必要的大改。
- 仅 `CREATE_IF_ABSENT` 写入和恢复记录写 `hadOriginal=false` 并将原对象字段归零；`UPDATE_EXISTING` 保留已验证的原对象身份、`hadOriginal=true` 和现有精确恢复语义。storage identity 只来自已验证父目录守卫，不伪造 PRESENT 指纹，也不移除父目录保护。
- 目标持续缺失时 no-replace 创建；目标重现（包括原对象）或父 identity 变化时拒绝；发布前竞态不得覆盖。失败恢复只处理本次创建物，保留编辑内容。
- 保存已 commit 后若日志、清理或复读失败，维持 Saved/CommittedWarning 与残留事实，不诱导重复覆盖；保留现有 Editor Session 语义和 marker 格式。
- 验收：Kotlin/JNI/Native 行为测试覆盖持续缺失、目标重现、父目录变化、no-replace 竞争、临时写入/安装失败、恢复失败及 UPDATE_EXISTING 正常控制组。`archive_recovery_marker_test.cpp` 必须调用实际恢复器验证 CREATE 与陌生目标保护；Kotlin Repo 测试用真实 Registry 和 mockNative 捕获字段，生成摘要合法的 marker 并验证恢复授权及 wire，不能用永远成功的 mock 绕过授权。不能以源码字符串测试关门。

### 4.4 T-01：mode drift 与 draw 的 frame 准入

- 复用现有已准入 frame/window 绑定：准入后在该 frame 记录 mode drift；准入失败不独立记录该帧 drift。不为此新增每帧 admission 对象或第二套 lease。
- 采用确定性跨线程屏障验证 stop/reset/start、seal/drain 和 epoch 边界。断言 `localContractComplete`：正常窗口 true，异常窗口 false。
- `formalEvidenceComplete` 在缺少 Surface/provenance/HWC 证据时仍为 false，不能为通过测试而恒 true/放宽安全门。该测试证明测量合同，不证明播放不卡顿。

### 4.5 T-02：同一 Controller 的缩略图媒体代次隔离

- 保留现有 mediaAccessGeneration、worker generation 和局部缓存命名空间；不声称正式 lease 已实现。临时兼容 seam 不计作 Stage 4 完成。
- Controller setter 比较旧 `commandMediaGeneration`、当前 `MpvCommandGate` 命令代次与 URI。既有调用顺序为 accepted `START_FILE` 先使命令代次失效，再调用 setter，因此同 URI 的新 load 也必须失效；同一 URI、同一代次的重复 setter 控制组则保留当前缓存。不得只用 URI 字符串是否变化决定媒体实例。
- GET、PUT、cache hit 计数、迟到回调接收和 View 发布都同时校验全局 `MpvCommandGate` 当前代次，封住 setter 尚未在主线程执行的间隙；Controller destroy 后拒绝旧回调。旧代次结果不得进入当前缓存或更新当前 View；生产代码不得手工 recycle 共享 Bitmap。无需改 `MPVActivity.kt`。
- 验收覆盖同 URI reload、同 URI/同代次重复 setter 控制组、A→B 后 A 迟到、B 再次请求只能命中 B、destroy 后迟到回调拒绝，以及 100 次切换后旧代次引用归零、缓存仍受既有上限约束。

### 4.6 新文件安全 L3

本 L3 就是 F-01 的覆盖授权与目标身份契约（贯通 Kotlin/JNI/Native）以及 F-03 的 `ABSENT` 创建授权和恢复日志一致性；F-02 的秘密所有权也属于安全约束。它们不是额外未定义功能或新阶段。Local 已将这些合同、竞态边界与第 7 节行为验收对齐并纳入 C5 Freeze；业务行为仍须按 RED/GREEN 验证，不得由本节扩出新的产品 API 或任务。

### 4.7 已完成设计审核并冻结：父目录精确合同

```text
PARENT_DIRECTORY_CONTRACT: DESIGN_REVIEW_CLOSED_C4_IMPLEMENTABLE_C5_FROZEN
```

Web B 的 Required-01 明确要求冻结目标 root 与父目录 storage identity。C5 冻结目标 root 及每个已存在路径前缀的 storage 和对象/index 身份，避免同一 storage 内目录替换；root 与 parent guard 均在 Bridge 内持有并比较对应的 guard handles，以便 Host 集成夹具验证，不把保护仅放在 JNI 层。`front` guard 只在 `acquire('/', target)` 对应 share root 时表示 root；非根 `configuration_root` 必须按确切 path 和 handle 位置核对前缀，不能猜测第一个 guard 是 root。当前 guard 只内建最后一级 expected；实现若需 Tracker 成员，只能按第 5 节窄范围补足。首个 mkdir 前复核全部既有前缀 guard，新建目录成功后绑定其对象身份并持有 guard。`ABSENT` 只能来自真实 `NOT_FOUND`，若竞争中目标已出现则拒绝、不得记作本操作创建物并要求重新预检。Astra 最终设计审核与 Local C4 已关闭该合同的可实施性；正式依据见冻结计划及 review。本段不表示实现或业务测试完成。

Entry 快照由完整只读枚举生成：按原 `nativeIndex` 排序后逐字段比较完整 entry 元数据记录，至少包括原始 path/type/size。`GetSize` 与 `SeekEND` 的同 handle 行为由现有 `archive_inspect_test.cpp` 验证；不扩展 `archive_smb_io_test`，不修改 `archive_smb_io`，也不增加归档全文哈希或 `archive_sha256`。

只复用现有 `smb_directory_handle_guard.h/.cpp`，不修改这两个文件。Host runner 需将现有 `smb_directory_handle_guard.cpp` 链入 `archive_inspect_test.cpp`；`Android.mk` 已有该 guard，无需改动。若不能在保留身份校验时安全清理目录，必须报告精确残留，不能先释放 guard 再做无身份 `rmdir`。

## 5. 冻结源码、测试与基础设施白名单

以下是 C5 已冻结的路径级实现清单，写权限仅限 Scope X 和每片门槛。owner、每片计划与结果按正式计划记录；allowlist 外改动须停下归属，不能顺手改。

### F-01

产品源码根：`github/mpv-android/app/src/main/java/is/xyz/mpv/`。

- `github/mpv-android/app/src/main/java/is/xyz/mpv/browser/FileBrowserFragment.kt`
- `github/mpv-android/app/src/main/java/is/xyz/mpv/archive/ArchiveModels.kt`
- `github/mpv-android/app/src/main/java/is/xyz/mpv/archive/ArchiveExtractionPlanner.kt`
- `github/mpv-android/app/src/main/java/is/xyz/mpv/archive/ArchiveExecutionPayload.kt`
- `github/mpv-android/app/src/main/java/is/xyz/mpv/fileoperation/FileOperationManager.kt`
- `github/mpv-android/app/src/main/java/is/xyz/mpv/fileoperation/FileOperationRepo.kt`
- `github/mpv-android/app/src/main/java/is/xyz/mpv/smb/SmbRepository.kt`
- `github/mpv-android/app/src/main/java/is/xyz/mpv/smb/SmbNative.kt`
- `github/mpv-android/app/src/main/java/is/xyz/mpv/MPVLib.kt`
- JNI：`github/mpv-android/app/src/main/jni/main.cpp`、`github/mpv-android/app/src/main/jni/archive_extract.h`、`github/mpv-android/app/src/main/jni/archive_7zip_bridge.cpp`
- F-01 必须纳入 `github/mpv-android/app/src/main/jni/archive_7zip_bridge.h`、`github/mpv-android/app/src/main/java/is/xyz/mpv/archive/ArchiveManifestParser.kt` 与 `github/mpv-android/app/src/test/java/is/xyz/mpv/archive/ArchiveManifestParserTest.kt`，以传递完整 `volumePaths` 并生成/验证不可变 entry 身份摘要；不修改 `archive_smb_io`，也不扩展 `archive_smb_io_test`。
- 文案：`github/mpv-android/app/src/main/res/values/strings.xml`、`github/mpv-android/app/src/main/res/values-zh-rCN/strings.xml`
- Kotlin 测试：`github/mpv-android/app/src/test/java/is/xyz/mpv/archive/ArchiveExtractionPlannerTest.kt`、`github/mpv-android/app/src/test/java/is/xyz/mpv/archive/ArchivePreflightControllerTest.kt`、`github/mpv-android/app/src/test/java/is/xyz/mpv/browser/FileBrowserArchiveConflictTest.kt`、`github/mpv-android/app/src/test/java/is/xyz/mpv/fileoperation/FileOperationManagerArchiveTest.kt`、`github/mpv-android/app/src/test/java/is/xyz/mpv/smb/SmbRepositoryArchiveTest.kt`；C++ 行为测试为 `github/mpv-android/app/src/test/cpp/archive_transaction_test.cpp`、`github/mpv-android/app/src/test/cpp/archive_inspect_test.cpp`。
- 新增 F-01 测试：`github/mpv-android/app/src/test/java/is/xyz/mpv/archive/ArchiveExecutionPayloadTest.kt`。现有 payload 测试 fixture 需显式提供有效 `volumeSnapshots`，使 `a.zip` 的身份路径和大小匹配；`entries` 可为空，无需构造原始归档条目。保留既有密码副本、不得提前清除 secret、不得调用 `toString` 和关闭清理断言；禁止用 `Ignore` 或默认身份绕过必填校验。F-02 接收行为仍由 `FileOperationManagerArchiveTest.kt` 覆盖。
- `FileBrowserArchiveConflictTest.kt` 使用 Fragment 内窄注入 seam 替换 inspection、目标查询和最终提交；不另建 F-01 gate。`ArchivePreflightControllerTest.kt` 只覆盖密码/generation，不能替代真实调用方冲突测试。
- 必纳入 `github/mpv-android/app/src/main/jni/archive_transaction.cpp`；允许 `github/mpv-android/app/src/main/jni/archive_transaction.h` 仅声明 Tracker 所必需的成员。`github/mpv-android/app/src/test/cpp/archive_inspect_test.cpp` 是真实 ZIP→Bridge→Transaction 行为测试，fixture fake 必须按对象身份绑定。
- Kotlin 测试替身：`github/mpv-android/app/src/test/java/is/xyz/mpv/fileoperation/FakeFileOperationRepo.kt`、`github/mpv-android/app/src/test/java/is/xyz/mpv/smb/FakeNative.kt`。

### F-01 真实 JNI 补充验证（V11）

Astra 独立审核与 Local 可实施性裁决接纳以下测试补充；这只补足已冻结 F-01 的实际调用证据，
不扩大生产实现范围或改变安全合同。唯一新增到测试白名单的路径为
`github/mpv-android/app/src/androidTest/java/is/xyz/mpv/archive/ArchiveFaultInjectionInstrumentedTest.kt`。
在此文件增加实际执行的用例，原 19 项 `@Ignore` 保留其未完成状态；不新增生产 seam、依赖或 Gradle 配置。

- 测试只读取 targetContext 中唯一 `displayName == "172"` 的 DAO 配置并取得真实 rootId，
  通过现有配置 Gate 使用配置，不打印凭据或完整配置、不修改 DAO。写入限已授权的 5556 实例及共享内
  `/codex-delivery-20261013` 下本次唯一新目录；不得接管、清空既存目录或操作目录外媒体。
- 安装和启动 instrumentation 前，必须确认没有播放、活动用户任务及待恢复 Registry。
  `MpvApp.onCreate()` 会启动恢复服务，测试内部后置检查不能替代此前置门；证据不足时停止设备步骤，
  不停止、清除或代处理用户任务。
- 当前生产 `SmbRepository.textSaveGateway()` 的首次 ABSENT 请求会被 `prepareTextRecovery` 的
  PRESENT 条件拒绝，不能用它构造夹具后宣称 F-03 或 Repo TXT 已通过。仅为本测试夹具，允许调用现有
  `SmbNative.Default.smbSaveText`，使用 `TextNativeWire.encodeVersion(TextVersion(ABSENT, null))`、
  `forceVersion=null`、epoch/generation 为零及空 recovery token，并绑定实际查询的父目录 index/storage。
  现有 Native 首次创建保持 CREATE/no-replace；只在本次新目录生成 tiny ASCII seed。
- 先独立核对 seed 的已知内容 SHA-256、远端大小和 SHA，再用现有压缩入口生成真实 7z，核对归档大小、
  SHA 并读取完整 inspect 身份。夹具准备失败时，后续主矩阵记 `NOT_RUN`；夹具成功不等于 F-03 通过。
- 正常链必须经过生产 `SmbRepository(Default)` 的 inspect、目标查询、scope capture 和 extract，
  覆盖 CREATE、明确 OVERWRITE、RENAME 和全 SKIP。RENAME 使用新路径的 CREATE 授权；
  检查结果码、提交数和真实目标 SHA，覆盖前旧内容与 seed 必须不同。
- 直接 `MPVLib.smbExtractArchive` 的 38 参数调用先通过合法成功控制组，再逐例只破坏一个条件：
  source、volume、directory、target 四组长度，mode、presence、时间可用性字段，重复或错配的 index/path，
  NUL 或非法路径。负例要求精确拒绝、零提交、原字节不变、缺失目标仍缺失及无新增残留。
- 另以语法合法但目标 identity 已变化的请求验证 Native/Bridge 拒绝；不能用 Kotlin 构造器提前抛错
  代替此门。非法请求不授予对既有用户对象的写入权限。
- 必须先完成本次 fresh NDK 构建，并绑定当前 app/test APK、x86_64 Native 与 APK 内 Native 哈希、
  签名和设备身份。旧 Debug 包、Host 或 FakeNative 结果不能替代真实 JNI 结果。
  本补充通过时也只关闭对应 JNI 验证项，不自动关闭原 19 项故障矩阵、S2 或最终交付门。

### F-02

- `github/mpv-android/app/src/main/java/is/xyz/mpv/archive/ArchiveCompression.kt`。
- 必纳入 `github/mpv-android/app/src/main/java/is/xyz/mpv/archive/ArchiveCompressionSubmissionGate.kt` 与 `github/mpv-android/app/src/test/java/is/xyz/mpv/archive/ArchiveCompressionSubmissionGateTest.kt`，以纯 Kotlin 验证快照、预检失效和一次性接收，不替代 Manager 所有权测试。
- `github/mpv-android/app/src/test/java/is/xyz/mpv/fileoperation/FileOperationManagerArchiveTest.kt` 覆盖阻塞 `compressionHook` 的真实 Manager 接收边界，不以函数返回模拟接收。
- 必须新增 `github/mpv-android/app/src/test/java/is/xyz/mpv/browser/FileBrowserCompressionSubmissionTest.kt`，通过真实压缩 dialog 入口覆盖 Deferred 身份查询、输入快照/清空、cancel/back/导航/destroy、accept 后 dismiss 与正常重入 dismiss；复用 S2 Fragment 窄 seam，不新增依赖或修改 Service/Gradle。

### F-03

- 产品源码：`github/mpv-android/app/src/main/java/is/xyz/mpv/smb/SmbRepository.kt`、`github/mpv-android/app/src/main/java/is/xyz/mpv/text/TextSaveCoordinator.kt`；JNI：`github/mpv-android/app/src/main/jni/smb_text_file.cpp`、`github/mpv-android/app/src/main/jni/smb_text_file.h`、`github/mpv-android/app/src/main/jni/main.cpp`。
- 测试：`github/mpv-android/app/src/test/cpp/smb_text_file_test.cpp`、`github/mpv-android/app/src/test/cpp/archive_recovery_marker_test.cpp`；`github/mpv-android/app/src/test/java/is/xyz/mpv/text/TextSaveCoordinatorTest.kt`、`github/mpv-android/app/src/test/java/is/xyz/mpv/text/TextSaveOutcomeMapperTest.kt`、`github/mpv-android/app/src/test/java/is/xyz/mpv/text/TextNativeWireTest.kt`、`github/mpv-android/app/src/test/java/is/xyz/mpv/smb/SmbRepositoryTextRecoveryTest.kt`。新增 Repository 行为测试以真实 Registry 配合 mockNative 捕获字段，生成摘要合法的 marker 并验证日志授权及 wire；不要求修改 Registry 生产代码。
- `TextNativeWire` 当前已支持 ABSENT，不默认修改；EditorActivity/Session committed-warning 现有行为不改。

### T-01 与 T-02

- T-01 源码：`github/mpv-android/app/src/main/java/is/xyz/mpv/timeline/TimelineStripView.kt`；`github/mpv-android/app/src/main/java/is/xyz/mpv/timeline/TimelineMetrics.kt` 仅在必要 seam 时改。测试：`github/mpv-android/app/src/test/java/is/xyz/mpv/timeline/TimelineMetricsTest.kt`、`github/mpv-android/app/src/test/java/is/xyz/mpv/timeline/TimelineStripViewZoomHotPathTest.kt`。
- T-02 源码：`github/mpv-android/app/src/main/java/is/xyz/mpv/timeline/TimelineController.kt`、`github/mpv-android/app/src/main/java/is/xyz/mpv/timeline/TimelineThumbnailKeys.kt`；`github/mpv-android/app/src/main/java/is/xyz/mpv/timeline/ThumbnailMemoryCache.kt` 仅在必要时改。测试：`github/mpv-android/app/src/test/java/is/xyz/mpv/timeline/TimelinePausedCacheFillTest.kt`、`github/mpv-android/app/src/test/java/is/xyz/mpv/timeline/TimelineIdleThumbnailFillTest.kt`、`github/mpv-android/app/src/test/java/is/xyz/mpv/timeline/TimelineThumbnailKeysTest.kt`、`github/mpv-android/app/src/test/java/is/xyz/mpv/timeline/ThumbnailMemoryCacheTest.kt`。同 URI reload、重复 setter、跨 URI 迟到、命中隔离、destroy 和 100-cycle 代次回收放入这些既有 T-02 测试；`MPVActivity.kt` 不在候选白名单。

### 测试基础设施

- 允许候选：`github/mpv-android/app/src/test/cpp/run_archive_host_tests.sh`、`github/mpv-android/app/src/test/cpp/run_smb_real_host_fixture.sh`、`github/mpv-android/app/src/test/scripts/build_archive_variants.ps1`。
- Astra 计划审查后 Local 接纳增加以下精确设备证据脚本路径：`github/mpv-android/app/src/test/scripts/capture_device_provenance.ps1`、`github/mpv-android/app/src/test/scripts/capture_device_scenario.ps1`、`github/mpv-android/app/src/test/scripts/run_archive_device_fault_matrix.ps1`。这只扩充基础设施 allowlist，不改变产品功能或风险等级。设备入口地址切换仅涉及这三项脚本及离线 fixture `tmp/data/delivery-20261013/s2/device-script-offline-check.ps1`。
- 为保持 WSL 直接执行 runner 时的 shell 行尾可重复，另允许根 `.gitattributes` 仅增加以下单行：

  ```gitattributes
  /github/mpv-android/app/src/test/cpp/run_archive_host_tests.sh text eol=lf
  ```

- 依据主编排转述的 Astra 只读审核：用户 `core.autocrlf=true`，该 runner 当前没有 `text/eol` 属性，而 WSL 直接执行不会做工作树换行转换。只对该 runner 固定 LF；不设置全局 `*.sh` 规则、不改用户配置、不对全仓 renormalize。
- 最小验证为 `git check-attr text eol -- github/mpv-android/app/src/test/cpp/run_archive_host_tests.sh` 确认 `text=set`、`eol=lf`，`git ls-files --eol -- github/mpv-android/app/src/test/cpp/run_archive_host_tests.sh` 确认 index/worktree 为 `i/lf w/lf`，并通过 `git diff --check`。该换行规则不要求为此重建。
- V10 经 Astra S7 预审和 Local 接纳，另允许根 `.gitattributes` 仅增加以下单行，为 SMB Host runner 固定 LF；不加全局 `*.sh` 规则，不改 `core.autocrlf`：

  ```gitattributes
  /github/mpv-android/app/src/test/cpp/run_smb_real_host_fixture.sh text eol=lf
  ```

- 用户改用已配置 SMB 的 `100.89.227.112:5556`，仅本次入口由此前 `100.89.227.112:5554` 切换至 `:5556`；`192.168.192.159:5556` 与其他既有 5556 默认/授权入口保持原值。SelfTest 保留对只读 `192.168.192.159:5555`、`100.89.227.112:5555` 和未授权 `100.66.1.2:5554` 的拒绝，并新增对旧 `100.89.227.112:5554` 入口的拒绝；不得通配地址或用 Override 绕过。错误文案必须列明当前授权设备和对应 SelfTest。此前 5554 的验证记录仍绑定原地址，不能替代本次 fresh 验证。
- 用户授权只覆盖本次 APK 与新建可丢弃隔离夹具，不触及或改写既有 SMB 配置及用户媒体。所有 ADB 命令继续要求显式 `-s <serial>`；保持 APK/provenance SHA-256，不执行 `pm clear` 或 `uninstall`。`capture_device_provenance` 与 `capture_device_scenario` 关联同 APK 时，当前 serial 与 `provenanceManifestSha256` 都必须一致，否则拒绝。地址变更只允许本节三项已冻结 PS1 与所列 tmp 离线 fixture。
- 地址切换后的 fresh 验证要求：三脚本 AST 解析均 0 错误；SelfTest 覆盖三个允许入口（两个原有 5556 与新增 `100.89.227.112:5556`）、四个拒绝入口（只读 `192.168.192.159:5555`、`100.89.227.112:5555`、旧 `100.89.227.112:5554`、未授权 `100.66.1.2:5554`）及无 `-s` 拒绝；保留三字段校验与相同 APK bytes SHA-256 校验；前两个脚本对 invalid manifest 必须在任何 ADB 调用前失败；隔离进程 fake ADB 验证 same APK 的不同 serial 或 manifest hash 被拒、serial/hash 同时匹配时接受。离线 fixture 必须新增旧 `100.89.227.112:5554` 拒绝断言。`192.168.192.159:5556` 仍在 allowlist；若场景记录绑定 `100.89.227.112:5556`，其 serial 不匹配由 provenance 绑定检查拒绝，并非地址名单拒绝；新加的拒绝名单地址只有旧 `100.89.227.112:5554`。不得为 `run_archive_device_fault_matrix.ps1` 加占位矩阵或伪造 compare，不自动写真实 NAS；完整 fault matrix 仍为 `BLOCKED / NOT_IMPLEMENTED`，本 allowlist 不授予完整设备矩阵 PASS。
- 2026-10-13 地址切换后 fresh 结果：`device-script-green-5556-01` 对三脚本 AST、SelfTest 与离线 fakeADB 均 exit 0，真实 ADB 调用 0、fakeADB 调用 12，四个受测文件哈希前后相同；metadata 为 `tmp/data/delivery-20261013/s2/device-script-green-5556-01-metadata.json`。Astra 终审 PASS、无 Required，Local 接纳 5556 脚本子块。此结论仅覆盖离线脚本门。主编排只读观察确认 5556 ADB connect/get-state 成功，但两个现有 SMB 根页面均显示“身份验证失败”；未安装 APK、未改配置、未写 NAS/用户数据，也未读取密码。此失败原因未判定，故没有设备验收 PASS。旧 5554 证据仍绑定旧入口；完整 fault matrix 仍 `BLOCKED / NOT_IMPLEMENTED`。
- S7 的五个既有测试路径为两个 Host runner、`build_archive_variants.ps1` 和两个 C++ fixture；不扩展其他源码路径。两个 runner 各自在项目 `tmp/data` 下创建唯一临时根，并将其内部临时子目录导出为 `TMPDIR`，覆盖继承的系统 `/tmp`。C++ fixture 的 `mkdtemp`/`mkstemp` 模板必须从 `TMPDIR` 生成；`TMPDIR` 缺失、为空或无效时须明确报错并非零退出，不得回退到系统临时目录。
- variant runner 从 `github/mpv-android` 向上两级解析项目根并使用项目 `tmp/data`；传给内嵌 Bash 的路径须按参数准确引用。保留 `app/build`，NDK/prefix 只读，保持 Native SHA 与 `QaCandidate` 隔离；不创建新的 `GRADLE_USER_HOME`，不清缓存，不杀用户进程。仅清理本次创建的唯一目录；若有残留，输出其完整路径。日志与 metadata 存放在该目录之外。
- S7 验收需覆盖两个 Bash runner 的 `bash -n`、PowerShell AST 与 LF 属性检查、继承 `/tmp` 时实际目录仍落在项目 `tmp/data`、C++ 对缺失/无效 `TMPDIR` 的明确失败，以及受控 compile/test/NDK 失败不会被 cleanup 掩盖且不会发布旧 native。若使用本地 Samba，只能操作本次创建的 share/process，不得使用 `killall`。
- 上述内容仅为计划准备，脚本及 `.gitattributes` 均未修改，S7 未运行，不构成 PASS。
- 另允许仅把 `github/mpv-android/app/src/test/cpp/archive_recovery_marker_test.cpp`、`github/mpv-android/app/src/test/cpp/archive_volume_transaction_test.cpp` 中硬编码 `/tmp` 的临时路径改到项目 `tmp/data`；不得改变测试语义。前者还必须覆盖实际恢复器对 CREATE marker 与陌生目标的保护，不能只测数组上限。
- 只复用 `github/mpv-android/app/src/main/jni/smb_directory_handle_guard.h` 与 `github/mpv-android/app/src/main/jni/smb_directory_handle_guard.cpp`，不修改；Host runner 把现有 `smb_directory_handle_guard.cpp` 链入 `archive_inspect_test.cpp`。`github/mpv-android/app/src/main/jni/Android.mk` 已包含该 guard，无需改动。
- Host runner、QA/Candidate 中未经 Sol allowlist 覆盖的其它路径变动不能默认为授权；C4 找到后要补审路径和证据再 Freeze。

## 6. 冻结切片顺序与串行约束

以下表格保留原 C5 Freeze 的整体切片顺序和既定门禁。2026-10-21 本地完成顺序补充仅调整 S3–S6 的本地软件准入，不改写 R1/S2 设备与最终交付顺序；当前准入见第 13 节。

| 顺序 | 切片 | 范围和停止条件 |
| --- | --- | --- |
| S0 | C4/Freeze 准备（已完成） | C4/C5 已确认 F01/F02/F03 安全语义、相关 WIP 审核要求、精确 allowlist、测试注入点、资源/回滚和旧 Timeline 阶段关系；未归属 WIP 原位保护。 |
| S1 | Manager 接收边界 | 先分离 FileOperationManager 的同步接收确认与等待任务终态；接收后 Manager 持有 payload/password，接收失败由原 owner 清理。 |
| S2 | F-01 | 再接入解压 Fragment：覆盖授权、目标/父目录身份、真实调用方冲突与 Bridge 事务；`handedOff` 只在真实接收成功后设置。 |
| S3 | F-02 | 接入压缩 Gate 与同步接收入口；保留现 `submitCompression` 等待契约；`handedOff` 只在真实接收成功后设置。 |
| S4 | F-03 | Create/Update 互斥、Kotlin/JNI/Native no-replace 与恢复；共享 Native writer 期间禁止其它 Native writer。 |
| S5 | T-01 | frame admission/mode drift 确定性同步屏障；先修正可信测量，再生成后续性能证据。 |
| S6 | T-02 | media generation 与 cache publication；保持同 Controller A/B 真实缓存测试。 |
| S7 | 回归与 L3 复核 | 执行冻结矩阵、差异归属、性能/数据边界和文档审核；任何开放阻断留在门外。 |
| S8 | 候选准备 | 仅在软件门通过后建立同一 SHA 的构建、ABI、APK/Native provenance 与签名状态证据；不自动授予 RC/Final。 |

S1 必须先完成；随后 S2 与 S3 是两个 Fragment 调用入口，必须串行接入已确认的 Manager 接收边界。S4 修改 Native 文件时维持单一 writer。Host/Native/QA/候选等重任务按 C4 资源计划串行；首错先保留并归因，不盲目重跑。

## 7. 每片固定门与行为测试

原冻结计划为每个切片规定：精确基线和 WIP 归属 → 该片计划 → 作者外独立计划审查 → 实际 RED → 最小修改 → 定向和必要全量 → 独立代码审核 → Required/修订/重测 → 文档同步 → 本地验收。2026-10-21 补充范围内的当前角色模型分工见文首元数据。未真实运行的 RED、测试或门一律 `NOT_RUN`；不能从历史相邻 SHA 借用 PASS。

| 切片 | 必需行为证据 |
| --- | --- |
| S1 Manager 接收边界 | 同步接收成功与等待终态分离；无界 Channel 阻塞 `compressionHook` 时验证接收前 payload 仍由调用方负责、接收后归 Manager、等待协程取消不关闭已接收密码，失败由原 owner 清理，最终终态由 Manager 清零；保留现 `submitCompression` 等待契约。 |
| F-01 | Robolectric 真实 Fragment 提取入口/对话框按钮并捕获 payload；现存目标普通确认、无显式 OVERWRITE 时提交 0；cancel/back/destroy 后迟到回调提交 0；skip 后目标消失仍不提交该条；rename 保留 nativeIndex 并走 CREATE；overwrite 只带当次目标指纹；同任务 apply-all、跨任务重新决策。真实 ZIP→Bridge→Transaction Host 测完整分卷传递和 entry 元数据逐字段快照；源、未冻结/新请求分卷、entry 或任一父路径前缀变化时，在任一写入前 `mkdir`、open-CREATE、rename/unlink 都为 0；另覆盖同 handle `GetSize`/`SeekEND`、root/parent guard、既有 index/storage 改变、嵌套跨 storage、CREATE/RENAME 最终抢占、陌生目录不得删除、对象身份绑定 fake、commit 搬备份前 expected path 不匹配拒绝及逐文件原子部分完成。不能安全清理时报告精确残留；单次 pathstat 不作为无 TOCTOU 证明，不扩展 `archive_smb_io_test`。 |
| F-02 | Gate 纯 Kotlin 测快照、预检失效和一次性同步接收；先完成 S1，再由两个 UI 入口接入；在无界 Channel 阻塞 `compressionHook`，验证接收前取消 0、接收后 UI 销毁时 Manager 仍持有有效快照密码并继续、接收失败原 owner 清理、Manager 终态清零。不得把测试队列改为有界。 |
| F-02 Fragment 调用方 | `FileBrowserCompressionSubmissionTest` 使用真实压缩 dialog 按钮与 identity Deferred，验证不重读已清空输入、cancel/back/导航/destroy 使未接收预检失效、accept 成功后才 dismiss，以及正常重入 dismiss 不关闭已接收 payload。 |
| F-02 相关回归 | Options、ManifestBuilder、Gate、Fragment 与 ManagerArchive；`SecureWindowLease` 相关测试仅在相关代码受本次改动影响时运行。 |
| F-03 | ABSENT 持续时成功创建；目标重现、父 storage identity 变化、最终 no-replace 竞争均拒绝；写入/安装/恢复故障保护陌生文件；真实恢复器验证 CREATE marker 与陌生目标保护；真实 Registry + mockNative captured fields 生成合法 marker 摘要并验证恢复日志授权与 wire；dirty/Saved/CommittedWarning 与更新控制组符合现有语义。 |
| T-01 | CountDownLatch 屏障覆盖正常 admit/draw/close/seal/drain、已准入 mode mismatch、被拒准入不计 drift、stop/reset/start epoch 边界；断言 local/formal 两个 complete 字段各自含义。 |
| T-02 | 同 URI reload 必须切换媒体代次；同 URI、同 gate 代次重复 setter 是保留缓存的控制组；A→B 后 A 迟到不得写缓存或 View，B 再次请求命中 B；destroy 后迟到回调拒绝；100 cycle 后旧代次引用归零且缓存有界。GET/PUT/hit 统计/迟到结果/View 都核全局命令代次；仅断言现有请求持有资源释放一次，不预设不存在的 lease。 |
| 文件安全 L3 | 与 F-01 的覆盖授权/目标身份、F-03 的 ABSENT 创建授权/恢复日志一致性相同，F-02 秘密所有权为附带安全约束；测试即以上 F-01/F-02/F-03 行为项，不另造未知任务或测试结果。 |

### 当前不再重复当作已证实缺陷的静态盘点项

Sol 对并行发现 `#1–#6` 的静态证据已有反证：URI strict/no P0、trash pending/补偿/精确恢复、purge `isDirectory` 贯通、batch 冻结 mode/trash、配置与 I/O 同 Gate、exactSeek 执行时同锁校验 epoch。没有新反例不得仅因 Issue OPEN 重复扩改；当前回归仍需运行，静态材料不能称 PASS。另一个编号 `#7` 有 quiescence ack 实现但缺 Stage 2 全窗口零 I/O 运行证据；`#8` 的三项 provenance sidecar 脚本已跟踪存在但本轮无新包/设备证据。这组问题编号不等同于 Timeline 阶段号。

## 8. 受影响回归、性能与证据边界

- 按影响运行 JVM、Native Host、Debug/QA-Candidate 与本计划矩阵；还包括队列/删除后续播、复制移动/回收、压缩解压、TXT 与 Timeline 回归。每项记录精确 SHA、命令、退出码、首错、产物和证据位置。
- Candidate/Release 命名及角色按精确 SHA 绑定。没有同 SHA 证据不得标为 Gated Candidate；签名密钥不进日志/证据。
- Timeline Stage 1 的既有正式出口仍是 `BLOCKED`；Stage 1/1R1 历史本地事实不能升格为本轮正式 PASS，80–100 GB 与 HWC 均保持 `DEFERRED/NOT_RUN`。本轮五项窄软件整改可在独立 Freeze 内推进，但不解除 Stage 1 阻断，也不得自动越入 Stage 2；后续阶段必须独立复核各自既有 Freeze 和阶段门。Stage 2 仍需 Native/SMB settled 生命周期和 pinch 全窗口零 I/O 运行证据；Stage 3 是 Frame Owner/clock/token；Stage 4 明确包含 identity、Repository、Lease、cache ownership；Stage 5 Canvas SceneModel/SceneWindow；Stage 6 Canvas A 对照；Stage 9 仅 Timeline/headless 的滞回降级；Stage 10 Benchmark 与来源/候选正式验收。7/8 不在范围。
- 五项整改只为旧 Timeline 各阶段后续提供可信前置条件，不等于阶段完成。新 Timeline 工作须确认其 Freeze、范围 X 和阶段门没有被本次软件整改替代；不得复用旧 Timeline X 授权新的文件安全 L3。
- 主缓存保持现有上限；PRD V13 的视频优先规则为准，不降低主播放缓存、decoder、硬解或视频质量，不切软解。现有 thumbnail cache `48 entries/24 MiB` 与重复 A/B 切换回收测试须记录，但不发明全 app 绝对内存预算。
- 300 Mbps、预览命中 100 ms/未命中 500 ms、一帧定位、播放并行等指标须在相应切片记录夹具和测量口径；本轮无新测量。80–100 GB 与 HWC 延期项始终 Deferred/Not Run。

## 9. 文档与初始 WIP 归属

正式文档同步候选：`docs/PROJECT-PROGRESS.md`、`docs/design/12-缓存与4K性能设计.md`、`docs/superpowers/plans/2026-09-03-tl-perf-01-stage1r1-measurement-integrity.md`。PRD V13 是既存跟踪 WIP 和当前视频优先规范：不擅改，但须审查原 diff，属于本次交付的改动按门槛精确纳审/提交。初始清单中的[9 月 8 日审核报告](../reviews/2026-09-08-delivery-blockers-audit.md)、[9 月 23 日审核报告](../reviews/2026-09-23-delivery-readiness-audit.md)、必要 Stage0C 脚本和被当前文档直接引用的证据须按原路径审核归属；不得把旧报告 SHA/结论移植为当前证据。初始清单的直接引用、最小候选白名单与未知项见[设计审核记录](../reviews/2026-10-11-delivery-remediation-design-review.md)；该引用用于归属导航，不代表所有候选已纳入本次提交。

- 初始 528 项清单用于保护工作区状态；未归属的既有工作保持原位，不擅自改动、覆盖、搬移、删除、stash 或清理。窄修 Freeze 前不要求逐条证明所有旧 run 的业务内容；但本次交付相关的原有差异（包括 PRD V13、9/8 与 9/23 报告、必要 Stage0C 脚本/证据）必须逐项审核归属，并在最终门槛后精确纳审/提交；不得遗漏相关引用或混入无关项。
- 原 `.pyc` 不提交；未知 `.worktrees/c7-baseline-4d779f3d/` 不遍历、不删、不移动、不提交。35 个未被当前直接引用的 run 保持原位；只有新证据显示与本次交付直接相关时才纳入审核。其它未归属文件留原位，不作一律排除。
- `.ai/handoffs/` 中保留准备期草稿和历史；正式计划与审核记录列于本节及第 12 节。代码/正式文档最终纳审清单可按阶段证据审核扩大；本计划的实现白名单不等于最终提交白名单。
- 文档保持 UTF-8；`.markdownlint-cli2.jsonc` 当前只配置 `docs/**/*.md`，所以本 `.ai/handoffs/` 草稿通过显式单文件 lint 检查。实际工具入口与结果见第 12 节；该项仅为文档格式检查，不算业务测试。主编排本轮已完成 CodeGraph sync（退出 0 / Already up to date）；本子任务没有代码改动。

## 10. 证据、失败与恢复规则

- RED 只能来自当前 exact SHA 实际执行；保存首错和退出码，区分代码失败与环境失败。计划测试和历史 RED 不能伪造或重标。
- 回滚只撤销本切片实际产生、且在 ledger 中确认的副作用。F-01 不回滚此前成功文件；F-02 接收前由原 owner 清零，接收后由 Manager 管理；F-03 CREATE 不恢复不存在原件，UPDATE 仍以精确原对象恢复；T-01 回退使相应测量证据失效；T-02 只清所属 Controller/epoch 缓存。
- 外部设备/NAS/人工触控缺少现行授权时标 `NOT_RUN` 或明确阻断，不使用模拟 PASS。任何 L3 范围扩张、路径变化、Native 并发 writer、真实数据风险、allowlist 外改动、冻结合同变更、回滚不完整或安全门失败都停止对应切片并回到审核。

## 11. 阶段门、Git 节奏与退出字段

1. **C3**：Web B 原裁决永久保留为 `CHANGES_REQUIRED`；Local 逐项接纳两项 Required 的 V6 设计修订并标记 `DESIGN_CLOSED`，不伪造 Web PASS。
2. **C4**：Astra 最终设计审核为 `APPROVED/IMPLEMENTABLE`；Local C4 结论为 `IMPLEMENTABLE`，仅设计层。源码 allowlist、L3 语义、测试 fixture、串行资源、文档/WIP、回滚和限制已核对；业务 RED、测试和构建尚未运行。
3. **C5**：本任务 Freeze 已由主编排签发：`C5-DELIVERY-REMEDIATION-20261011-32db9a04-V1`，范围为 `X-DELIVERY-REMEDIATION-20261011-32db9a04-V1`。Freeze 只批准设计范围内实现与验证，不预填测试结论或候选状态。
4. **C6 Issues**：五个根因分立 Issue 均已创建并保持 OPEN：F-02 [#17](https://github.com/YAQINHUANG/redroid_player/issues/17)、F-01 [#18](https://github.com/YAQINHUANG/redroid_player/issues/18)、F-03 [#19](https://github.com/YAQINHUANG/redroid_player/issues/19)、T-01 [#20](https://github.com/YAQINHUANG/redroid_player/issues/20)、T-02 [#21](https://github.com/YAQINHUANG/redroid_player/issues/21)。仅授权 S1 进入 C7 RED 测试执行；Issue 创建不等于测试通过或旧阶段 Issue 关闭。
5. **Freeze 后**：每个普通切片计划由 Astra high 独立审核，再在 X 内开发、测试、独立代码审查和整改。本用户已明确授权阶段门通过后继续，不必逐小切片等待网页复查。
6. **阶段关闭与远程复查**：本阶段全部本地测试、独立代码审核、文档门、差异归属和 `git diff --check` 通过后，C8 可执行正常 commit/push。随后 C9 使用届时最新网页 Pro，在 exact pushed SHA 上做阶段复查。Web A/C3 设计意见不代替 C9。
7. 每次门禁失败都撤销候选资格，保留失败证据，修复后重建 Fix SHA 并重跑受影响门。不得自动 merge。`GATED_CANDIDATE_SHA`、RC、Final Integration 仅在各自条件满足后填写；最终外部验收仍开放。

需要报告的最终状态字段：真实分支、基线与 HEAD、变更文件、测试/构建与未运行项、外部阻断、候选 SHA、RC/Final 状态、剩余风险、WIP 归属、`git status --short`、commit/push 状态及 `UNATTENDED_MULTI_ENDPOINT_DELIVERY`。C5 Freeze 时生产实现尚未启动，Target/Gated Candidate/RC/Final 均为 `NOT_CREATED`，业务验证均为 `NOT_RUN`；后续状态须依据真实执行记录更新。

## 12. 已闭合设计项与实现期硬门

- Web B 对 R1–R10 的完整正式裁决见[原文副本](../../provenance/delivery-20261011/web-b-design-review-response.txt)：其余项目已关闭，原始 C3 裁决 `CHANGES_REQUIRED` 永久保留；Local 对 `WB-B-01` 与 `WB-B-02` 的设计修订标记 `DESIGN_CLOSED`，不等同于 Web PASS。
- Astra 独立复核和主编排 Local C4 已确认方案可实施；正式 review 文档记录审查责任和本地裁决。该结论不表示业务 RED、测试、构建、Review、Fix、GATED Candidate、RC 或 Final 已通过。
- `WB-B-01` 身份包、完整分卷传递、按 nativeIndex 排序的 entry 完整元数据逐字段对比、首副作用前复核和父目录 guard 已在设计层闭合；不得把 7zip 曾请求过的卷当成完整 `volumePaths`，不要求全文哈希。若源、未冻结/未枚举新分卷、entry 或父路径前缀变化，任何首个 `mkdir`、open-CREATE、rename/unlink 前均须零写并要求重新预检。
- 父目录合同冻结 storage + 每个已存在路径前缀的对象/index 身份；Bridge 持 root/parent guards。`front` 只在 `acquire('/', target)` 对应 share root 时是 root；非根 configuration_root 必须按确切 path 与 handle 位置核对。该设计已由独立 Astra 复审并经 Local C4 判为可实施，正式裁决见[设计审核记录](../reviews/2026-10-11-delivery-remediation-design-review.md)；实现和业务测试仍待执行。
- `WB-B-02` 同 URI reload、同 gate 代次重复 setter 控制组、全局 gate 检查点、Controller destroy、100-cycle 回收和既有测试文件落点已设计闭合；`MPVActivity.kt` 不纳入本候选。测试未运行。
- 精确文件级 source/test allowlist 与每个文件唯一 owner、`FileBrowserArchiveConflictTest.kt` 窄注入 seam、S1 Manager 接收边界均由最终 Astra/C4 设计审查确认可执行；具体切片仍须依第 7 节先 RED 再实现。

- 本次交付相关 WIP 的原始 diff 与最终归属；PRD V13、两份审核报告和必要 Stage0C 证据的敏感信息检查、引用闭包。其它未被直接引用的 run 留原位；仅当新证据显示其与本次交付相关时再纳入。
- 本任务按用户指定的 GPT-6 Luna max 完成 V6 文档修订；此局部模型覆盖不修改网页 Pro 规则或全局治理默认。远程 push 后的正式阶段网页复查使用届时最新 Pro。
- 准备期 V6 草稿保留在 `.ai/handoffs/` 作为修订历史；正式 Freeze 与范围 X 由本计划和[设计审核记录](../reviews/2026-10-11-delivery-remediation-design-review.md)定义。Markdownlint 结果仅是格式检查，不是业务测试。CodeGraph sync 已由主编排执行，本子任务未作 sync。
- 各行为测试实际 RED 的可复现前置状态；没有执行前不可写具体 RED 或 PASS。

本正式计划保留 C3/C4/C5 裁决链和实现状态；业务 RED、测试、构建、Review、Fix、Gated Candidate、RC 与 Final 只能由后续实际证据更新。

## 13. 2026-10-21 本地完成顺序补充

本补充的计划审核为 `PASS_PLAN_ONLY_0C_0R`，Local C4 为 `IMPLEMENTABLE`，Local C5 Freeze 为 `FROZEN_LOCAL_SEQUENCE_SUPPLEMENT`；Freeze reference 是 `C5-DELIVERY-LOCAL-COMPLETION-20261021-32db9a04-V2`。计划、独审和 Freeze 的原字节副本及 SHA-256 见[证据归档](../../provenance/delivery-20261021/local-completion-sequence/manifest.json)。它只改变本地软件工作的准入排序，不替换原 C5 产品与安全合同。

原 R1→S2→S3 整体/设备顺序及其恢复、typed JNI、设备验收、最终交付和 Git 门继续有效。补充只允许按 S3→S4→S5→S6 串行完成每片本地计划、真实 RED、最小实现、定向与必要完整回归、独立代码审核、Required 整改重测和本地验收；R1/S2 设备 pending 不再阻止这些独立本地工作，也不授权设备操作或跳过 S2 最终门。【本节 Freeze 签发时快照】当时 S3 正在准备当前源 Manager/解压准入回归及首个真实 Fragment 行为 RED；首个 RED 尚未形成，该轮未运行业务测试或实现，不能记 PASS。

S2 的 19 个 `@Ignore(REASON)=blocked()` 项仍为 `NOT_IMPLEMENTED_AND_NOT_RUN`，须先逐项映射、计划审核并另行 Freeze；完成 S3–S6 不等于全部软件整改完成。其后仍须完成获准的软件缺口、S7 本地综合回归与 L3 复核、S8 本地构建/来源准备及所有必需外部门。`GATED_CANDIDATE_SHA` 保持 `NOT_CREATED`，RC/Final 未完成，最终交付与 Git 门仍阻断。

“透明背景”“时间线置底”“控制区压低高度”三项 UI 需求须在原五项本地整改和测试软件缺口完成后，单独经过需求 scope、设计、独立审核、Local C4/C5 Freeze；不属于本补充或当前 allowlist，尚未实现。当前模型分工为代码 GPT-6.1 Sol high、测试 GPT-6.1 Sol medium、计划审核 GPT-6.1 Sol xhigh、文档 GPT-6 Luna max；文首旧 Luna override 仅为历史记录。

本节记录 Freeze 签发时的计划状态；S3 最终执行结论见第 14 节。

## 14. S3/F-02 本地执行结果（2026-10-21）

本节记录 S3 有限本地代码与 JVM 门，不代表设备、Native、APK 或最终产品验收。证据原件与逐项 SHA-256 见[S3 byte-exact 归档](../../provenance/delivery-20261021/s3-compression/manifest.json)，manifest SHA-256 为 `769E7F2D70CD8F0D6E5BC72542B8E01A8588908D8DBF5FA64019B3AE79E2F3E3`。

- `amendment-target-01` 对 8 类定向测试验证 82/0/0/0；同源最终 `amendment-full-01` 执行未过滤的 `:app:testDefaultQaUnitTest`，173 suites/1173 tests、0 failures/0 errors/0 skipped、exit 0，日志记录 `BUILD SUCCESSFUL in 3m16s`。完整 identity validation 确认 173 个 XML、1173 个方法的完整多重集一致，无 filter/exclusion/skip 参数；Windows 源码后验为 true，1926 源文件镜像向量未变，5 个关键文件与 manifest、完整 ZIP 内字节一致。最终结果、identity validation、命令和原始 XML 均在归档的 `runs/amendment-target-01/`、`runs/amendment-full-01/`。
- 当前五个源码绑定为：生产 `FileBrowserFragment.kt` `9111465529BF34E4CC91F1890BB177542AF7C490CDD343E96FFA7A43162937A3`，生产 `ArchiveCompressionSubmissionGate.kt` `F80B12D1E73967F84B50DA1D7491E81A1498273A493E99D3318A37A57727A82A`，Gate 测试 `B4A516F068793A959C6D8553770A4A9D1CFCC3BC779C5F7BACFCF34D97792488`，Fragment 压缩提交测试 `C38DAEF7EAFCF80663A06040C7617F43F91ECF424355858B3B91C2DC5B42D88B`，refresh wiring 测试 `981565EB37B05A34E5C1F54E8D3F951B7BA64196ABB1EF96490A51B3DC10C1C4`。本次 amendment 只改动最后两项测试文件，生产代码未在 amendment 中变更。
- 保留各轮证据身份：解压/Manager 准入 40 PASS；`red-01` 因早点击是非产品 RED，真实密码 RED 为 `red-02`（预期密码长度 0、实际 6），`green-first-01` 同例 1 PASS。`matrix-01` 的 62 项中 7 项失败，揭示根目录 wire identity 缺口；`matrix-02` 仅覆盖明确 parent/非根目录，64/0/0/0，不能关闭该缺口。旧 `full-01` 的 173 suites/1171 tests/1 failure 原样保留；唯一失败是 `RefreshWiringTest` 第129行源码形状断言与等价 `load→helper→invalidate` 调用链不匹配。`amendment-full-01` 在该失败修订后是新轮结果，不追认旧轮通过。
- 作者外最终代码/测试复审原件为 `final-code-test-review-v1.json`，SHA-256 `8D9ADCD7D3DDCA2D8FE9EF204AABC5C333332404B10A2FA987FDA2A6DF695CA2`，结论 `PASS_LOCAL_CODE_AND_TESTS`、0 Critical/0 Required/1 Optional；最终摘要 `final-test-summary.json` SHA-256 `E66A5FFC85C1FBA7185D97C6D6303FEF217A94E22151947A0C58F1334BD562B5`。唯一 Optional 指异常断言 `finally` 清理 owned bookmark Job 与 prefs 的潜在低风险次序问题；正常组均先等待 Job 完成，未观察到失败，不阻断本地门。审查、原始结果及完整逐项哈希位于上述归档。
- 【V14写入时点历史快照】root-directory identity 独立三级风险范围的计划、计划复审、条件 Freeze 与 C6 凭据见[旧计划阶段归档](../../provenance/delivery-20261021/root-directory-identity/manifest.json)，manifest SHA-256 DF3D5857FB3B977768B8BEF8649F3781C752BF385916D1E3E80B5FFA34034819；GitHub Issue #23 当时已创建并读回 OPEN。该归档记载的 C4/C5 条件前置、实现 NOT_STARTED、测试 NOT_RUN 仅代表当时计划阶段，原字节、历史归属和 classification 保留不变；当前执行结果见第 15 节及独立[本地 closure 归档](../../provenance/delivery-20261021/root-directory-identity-local-closure/manifest.json)。
- S2 的 19 项 `@Ignore` 仍未实现/未运行；R1/S2 设备、Native/APK 新构建、Timeline 后续阶段、UI 独立 scope/Freeze 和最终验收仍未闭合。80–100GB/HWC 维持 DEFERRED，`GATED_CANDIDATE_SHA=NOT_CREATED`，RC/Final 未完成，整体 `UNATTENDED_MULTI_ENDPOINT_DELIVERY=BLOCKED`。设备测试仅登记用户指定的现有 Codex 会话入口 `01a15cfc-bf49-7ce3-b509-a635b4cd12ba`；原始角色授权见[归档](../../provenance/delivery-20261021/device-agent-assignment/manifest.json)，源文件 SHA-256 `D84E90DF2388D64DA3B5C778A405328977A5E1F1CFD98D1C2C2708B9A34A713C`。尚未派发或执行，不代表设备 PASS。C6 Issue #23 已创建并读回 OPEN；未执行 C8 的 stage/commit/push/PR/merge。

## 15. Root directory identity 本地闭环（2026-10-21）

本节记录 Root 有限本地代码、JVM、Debug 与作者外代码/测试复审结果。它不构成设备、NAS、Release、候选或最终交付验收。完整原件与逐 payload SHA-256 见[Root local closure 归档](../../provenance/delivery-20261021/root-directory-identity-local-closure/manifest.json)，manifest SHA-256 为 4CE26C52501ADE0206ADB60F88C4B13563216F48D0F15A163A9EFE200A435693，payload index SHA-256 为 037B2C4A5BEE9F8E3B6D648DCFAF613859C8ACBCD8124E40D5C1508CEE3768E8。旧计划归档及 S3 归档未修改；S3 前置证据仍是原 manifest SHA-256 769E7F2D70CD8F0D6E5BC72542B8E01A8588908D8DBF5FA64019B3AE79E2F3E3 与文档复审 V2 SHA-256 CACA646FABDB91A50238C36597CF0A4738981ED046979F137AD35127D8EC8C4B。

- 范围为 X-ROOT-DIRECTORY-STAT-IDENTITY-20261021-V1，C5 reference 为 C5-ROOT-DIRECTORY-STAT-IDENTITY-20261021-V1。修复与测试只绑定生产 SmbRepository.kt SHA-256 C2729595E65E7FFA96EDFA5A5993BA13215B553EFD4EB5592751BF02A06A48FF、Repo 测试 SHA-256 991190E6B7DB356A1BBCD8EBCB3407C6FB0D00AF884118B161CDC033269FD20B、Fragment 测试 SHA-256 B594AB0B5CA5F3912BBEDAE7FC7B886883B22651B3BCC00422BFCF9BEEF9BC98。完整测试输入清单 SHA-256 53407E8345CFB68EB6A9E5016463EF038E29D685ED42A930F63AE871FB76D944，记录 1926 个源文件；Windows 源、ZIP、mirror、key metadata 均前后不变。

- related-02 为 10 类/145 测试，full-01 为 173 suites/1184 tests，均 0 failures、0 errors、0 skipped；完整 XML 有 173 个文件。identity validation SHA-256 为 23692EEFAC09113826AD4F79AE082A65DDB287BC232F122D7440AA1725A91A18。最终独立代码/测试复审 SHA-256 D4DEE6539D288118D9F0AB44C266ABD4A4CF574CC02D84D3C8869687B2AD29C9，结论 PASS_LIMITED_ROOT_LOCAL_CODE_TEST_AND_DEBUG_X86_64_ONLY，0 Critical/0 Required/1 Optional；Local 接纳记录 SHA-256 76BB803839A186DF135DDC5DDB0B45E33EAFC4810132F9B9DCE020BD59DB31D0。

- 作者外复审首次遇到的 Counter 构造错误和 E022 draft 保留原件，没有以新结果覆盖。first-error supplement SHA-256 A42E5D430A5611C26C4C7F4B3464FBDA4AAF33F8F1240C062F5759DC9671A2AF 说明 Counter(after) 输入构造错误，不是产品或 XML 失败；修订补充 SHA-256 7D7ACCB003C513C5703A52744E75D34047B2CCDEE9AE6F486C8FD37D642FD0E7 以原 XML 与当前/片前源码方法名重验：1173 - 34 + 45 = 1184，missing=0、extra=0，related/full 当前 45 个目标方法各出现一次。Root 同时直接按 Raw XML 与源码 Counter 复核。

- Debug-01/02 均因离线模式无法解析既有 listenablefuture:1.0 而失败；Debug-02 补入的现有 3149-byte artifact 的 SHA-1/SHA-256 与目标一致且文件存在，但 Gradle 仍报 “No cached version available for offline mode”。缓存内部机制证据不足；metadata/repository binding 仅是可能解释。独立环境补充 SHA-256 FF70F72E826D8223BE6B9CB105D74A60D5E249BF497EFD24C5D3745C9BA92FAD 只支持同一已存在 GAV 的正常本地解析。Debug-03 Gradle exit 0、39 tasks、2m34s；只增加该 GAV 的 3149-byte jar，0 个新坐标，3 个缓存 metadata 文件变化。Native 未重编。以上失败轮和 raw logs 均以原 classification 封存。

- Gradle exit 0 后，原 Universal post-runner exit 1 因出现 arm64-v8a、armeabi-v7a、x86 的额外 datastore 库而标记 UNIVERSAL_NOT_ACCEPTED，versionCode 8046。独立 post-validation-01 exit 0 且未调用 Gradle，只接受同次构建的 x86_64 Debug split。其 SHA-256 为 73393F178890A5F92018586440A5AD8BC6FB125052E95E64C36DF59AF46AB065，45,375,099 bytes，package is.xyz.mpv，versionCode 4046，versionName 2026-04-25-release，debuggable=true，签名证书 SHA-256 09105C54ED0BB5ED979C5AC18BD3BE5CF5506C7C18FE2813527FDC87CFE41347。17 个 Native 库的源码/mirror/APK 字节哈希一致；APK 未复制到归档，Native 未重新编译。versionName 中的 release 字样不使 Debug 成为正式 Release；4046 相较旧 Universal 8046 的升级数据保留、ABI/version 策略和 S8 候选仍未验证/完成。

- 早期 RED、selector、fixture、related-01、Counter 与离线构建/Universal 后验错误均保留原件和分类。Fragment 原 RED 有效；Repo RED 受普通 JUnit mockable JSON stub 环境混杂，不改写为产品失败；错误 filter 导致的 Repo 单项 PASS 不算双项通过；related-01 的 145/1 failure 未达到密码终态，不追认为通过。本地代码/测试/Debug 门虽已有限接纳，scopeComplete=false，仅待本节作者外文档复审。

- 【V15写入时点历史快照】Root 旧计划阶段归档中的实现 NOT_STARTED、测试 NOT_RUN 是 V14 当时状态，绝不回填为 PASS；Issue #23 仍 OPEN。下一项新且独立的工作是用户当前重点所要求的解压多卷、中文密码及组合 tests-only Stage A：V3 计划 SHA-256 C04650CF9D40ACED2197DF78FB53440D49A8E2CB8FDE715338F25DFFBE233AB8，独立 review V2 SHA-256 0C5D1A46AFFDDD09B22F836C32CD704799BF254B2D8C1A68C3CC916BE8724851，PASS_PLAN_ONLY_0C_0R。V2 review 的两项 Required 已在计划层关闭，但条件 C4/C5 Freeze 已记录（记录 SHA-256 42DA76EE47EC2CF4B4DB45FCDA3EE65600EE66700E73DE9BC720CE320EBC0352）；执行须等待 Root 作者外文档复审达到 0R，当前未实现、未测试；Freeze 约束生产零写、仅两个测试文件并首错停止；Creator 只制备可信夹具，不扩大一般压缩功能。该新 scope 排在恢复 S4/F03、S5/T01、S6/T02 之前，不借用旧 scope 授权。S4 V2 仍为设计复审 0R、未实现；S5 plan-v1/review-v2 为 0C/0R/1 Optional、仅设计、未实现且未 Local 准入；19 fault plan-v1 待作者外审和新 Freeze、19 项未实现；UI 仍是后续独立 scope。上述状态只反映 V15 写入时点，当前执行结果见第 16 节。

- 设备 Agent 01a15cfc-bf49-7ce3-b509-a635b4cd12ba 仍 standby，未正式派任务。用户要求软件整改完成后的全量真机/Redroid测试计划与提示词尚未准备。80–100GB/HWC 继续 DEFERRED，GATED_CANDIDATE_SHA=NOT_CREATED，RC/Final 未完成，全局 UNATTENDED_MULTI_ENDPOINT_DELIVERY=BLOCKED；本轮未作 Git stage/commit/push/PR/merge、设备或 NAS 操作。按最新 AGENTS 使用终端和 rg/rg --files，不自动初始化或同步 CodeGraph，保留已有数据。

## 16. 7z 分卷逻辑流有限本地验证（2026-10-22）

本节记录独立 7z 分卷逻辑流范围的有限本地结果，不替代真机/Redroid、真实 SMB、Release、候选或最终产品验收。原件和逐 payload 哈希见[最终 closure manifest](../../provenance/delivery-20261021/sevenzip-split-stream-local-closure/manifest.json)，SHA-256 `CA0D397E1584790DF8A5BFC402E66CBD2319E4734870AC7E007DA543FBD89380`；[payload index](../../provenance/delivery-20261021/sevenzip-split-stream-local-closure/payload-index.json)，SHA-256 `ECFCAA36FD8448F5990EC00F062C8951556028758565D75C3E6A8BFBCCAA2FE2`。归档状态为 `READY_FOR_INDEPENDENT_DOCUMENT_REVIEW`，V15/V14 对 Root directory identity 与 Stage A 的记录保留原历史归属。

- 当前 Product Intent 为 `P-7Z-SPLIT-STREAM-20261021-V1`，冻结范围为 `X-7Z-SPLIT-STREAM-20261021-V1`，C6 Issue #24 仍 OPEN。计划 SHA-256 `9259071E5EEC58561C8BDDAAFAFA6A8282F7B89A14E1A9446B824361F0840A6A`、独立计划审核 SHA-256 `FDB7134C32258CC306D2E8456B0B61009A5B9A8B8BD239A87F25834994D0FDC8`、C4/C5 Freeze SHA-256 `C4C23D5B1A4DF0AC9A2F04D4E971C6797453B03CAF80BC1D3DFDEA4610810097`。当前源绑定为 Native `archive_7zip_bridge.cpp` `E6B7AEBFF6BC311B5C3FB23300B0F974691BEA9A9847F42AD428C28C8B3CDCF8`、头文件 `C8516980CD46B3B933AC2F2BC863C0A178030F1A7D8F507A95E3AE8684A911B3`、测试 `1D71C314AD5685C56237E0B73954F345C39AE76189CA2457D18969A5E1FBDB81`、Host runner `93B4C0401E876A2ED1F94BA9A9C2AA4611D70300F0B3AB5F9564AB8B1CD8B331`；1926 项源码清单 SHA-256 `B6BA28B09CD044B6701F44B9881C616A76BD578FEF3DFFB9B8345AA86B8B5235`。原始 `h1-red-01` 曾以 exit 1 观察到只读首卷 3/6 字节，之后 11 项 A 未运行；该真实 RED 分类保留。后续 `h2-green-03` 记录 H1 与 7 个 boundary groups 通过，但整轮因 S02 residual assertion 失败而 FAILED_STOPPED；`h2-green-05` 后续通过不覆盖前述失败。H2 COM 失败及审查纠正、kind9/03/04 S02 失败与 V2 裁决均按原分类保留。Native full-03 的 16 个目标通过；Legacy56、后续 H1、7 个 raw-stream boundary groups 与 A11 分别保留各自状态，不合并或折算为总用例数。原始 7z 五卷样本及中文密码五卷夹具的 inspect/extract 通过，精确坏卷保护通过。相关 JVM 为 5 suites/89 tests，0 failures、0 errors、0 skipped。

- QA Native 与 Gradle 分别 exit 0，Gradle 执行 74 tasks；原 post-helper exit 1、post-validation-01 和 02 各 exit 1 均按原分类保留。post-validation-03 exit 0，只接纳同次 x86_64 QA app split 与测试包。原件中的 `acceptance=NOT_VALIDATED` 未改；本次 `accepted=true`/`reason` 仅属于 post03 接纳层。Universal 未接纳。Debug Native/Gradle/post 分别 exit 0，Gradle 执行 39 tasks，只是 x86_64 Debug 工件，不是 Release 或候选。Debug `source1926Preserved=false` 只表示 owned mirror 中唯一的生成物 `libplayer.so` 有变化；Windows 原 1926 项及原 ZIP 保持不变。

- 代码/测试独立复审 SHA-256 `58903736D38655EB78488898C646331E260EE5C146C0727EAF063BCF5441415E`，结论 `PASS_LIMITED_CURRENT_CODE_AND_TARGET_HOST_ONLY_0C_0R`；Native Host/JVM 独立复审 SHA-256 `37C5B51D415A380B723ECE53D346FE4BE01DDA9FE92F49D5AAF99E336AEF36CD`，结论 `PASS_LIMITED_COMPLETE_NATIVE_HOST_AND_RELATED_JVM_0C_0R`；最终 Android 工件独立复审 SHA-256 `882F9266BDB6ABA64F67643E8109BB937A366F0DE2FB0199118BB799AA1D0E31`，结论 `PASS_LIMITED_ANDROID_QA_X86_64_TEST_AND_DEBUG_X86_64_ARTIFACTS`、0 Critical/0 Required/0 Optional。Root 有限代码/测试/构建接纳记录 SHA-256 `C5C66FFE51D5D98B6442A2F6DC8A39D4C1625F6DF37EA6B4506BF5F1E275C122`；其文件保留 `documents=PENDING_FINAL_SYNC_AND_INDEPENDENT_REVIEW`。当前仍等待本文档独立复审 0R 和 Root 后续总本地接纳，不能写成本范围已经完成总本地验收。

【V16 写入时点快照；当前 S4 与顺序见第 17 节】

- 本轮没有运行真机/Redroid、设备中文密码输入、真实 SMB、ZIP、RAR 或 Timeline；QA/Debug 和 Host 结果不能替代这些验证。`GATED_CANDIDATE_SHA=NOT_CREATED`，RC/Final 未完成，80–100GB/HWC 维持 DEFERRED，设备及整体 `UNATTENDED_MULTI_ENDPOINT_DELIVERY` 仍为 BLOCKED；没有执行 Git 写操作。文档审核与 Root 总本地接纳完成后，才按既定顺序继续 S4/F03、S5/T01、S6/T02。
- 独立 tests-only Stage A `X-ARCHIVE-EXTRACTION-COVERAGE-20261021-V3` 的计划 V3 SHA-256 `C04650CF9D40ACED2197DF78FB53440D49A8E2CB8FDE715338F25DFFBE233AB8`、计划复审 V2 SHA-256 `0C5D1A46AFFDDD09B22F836C32CD704799BF254B2D8C1A68C3CC916BE8724851`、C4/C5 Freeze SHA-256 `42DA76EE47EC2CF4B4DB45FCDA3EE65600EE66700E73DE9BC720CE320EBC0352`。其作者外代码/测试复审 SHA-256 `68436C294F15F5F6A678927F61A358C66DA60F29C0B62EEE864527EF99F41D9F` 仅判定测试 harness 有限通过，并确认产品 RED；run03 为 7 PASS/1 FAIL/3 NOT_RUN，Stage A scope 未关闭。该独立 scope 的原件和结果分类不由本文 Raw scope 追认或覆盖。
【V16 写入时点快照；当前 S4 与顺序见第 17 节】

- 后续计划均保持各自门禁：S4/F03 V2 仅设计复审 0R、未实现；S5/T01 plan-v1/review-v2 为 0C/0R/1 Optional，仅设计、未获 Local 准入；S6/T02 当前 plan-v2 SHA-256 `892F0C875150A8712C4FE7D4700DF7CC528AD94FBBBCCD8C0F4FC086361DB84C` 已准备，尚未 Local 准入、未实现。plan-v1 的历史 review-v1 SHA-256 `601309375EF4DC65BEC95DB97DDB794E5CDB1DD3F83FB258085DA9B36F730E48` 为 CHANGES_REQUIRED、0C/1R/0O，曾指出测试白名单遗漏既有安全测试；该历史审查不代表 plan-v2 当前审核结论。19-fault 当前 plan-v3 SHA-256 `0A38783B1393D8B5CFB618B544E2C24FBC7150C0E564840C6FA599F63EECEC88`、独立 review-v3 SHA-256 `1A903B5BA52A3D7BD8E411858743C4FF27126D6E1F4FD34FE4D67D96FEE56D19` 为 PASS_PLAN_ONLY_0C_0R；尚无新 Freeze，19 项仍未实现。UI 仍是后续独立 scope。

## 17. S4/F03 本地闭环与后续顺序（2026-10-22）

S4/F03 的正式证据归档为 [S4 local closure](../../provenance/delivery-20261021/s4-text-recreate-local-closure/manifest.json)，manifest SHA-256 `93ED2CAC6492B497D85C88192B150C5DF5C587588A7725E8993676C3399776FB`，payload index SHA-256 `3BA421B7AD3E443AFF3F5B38D70368BCB222538D0C1FB481598748461BD4E450`。归档含 663 项、57,796,918 bytes；原 XML 共 205 个，其中 8 个相关 JVM、174 个全量 JVM。payload 中 652 项 byte-exact、10 项仅机械脱敏公开 Debug 签名参数且保留原哈希、1 项为本地构件 hash 索引。26 个 APK/SO/source ZIP 等二进制只记录本地路径和哈希，未复制。本轮 S4 测试输入为 1927 项 manifest，SHA-256 `15CDC4D43B7166BC73586A1BD6C1E112CDBD1605882B5BFD09A34AB71F3E1C23`；后续切片重新绑定新输入，不把旧包归到此源身份。

- 本地证据为相关 JVM 47 tests、0 failures/0 errors/0 skipped；全量 JVM 174 suites/1202 tests、0 failures/0 errors/0 skipped，结果集核对新增 18 个用例身份、删除 0；Native Host 16 targets/11 A 用例通过。QA NDK/Gradle/post-validation exit 0；QA 精确 Gradle 启动前 Windows 样本 `NOT_OBSERVED`，Native 启动前双系统资源门已通过，约 35 秒后的 Windows 样本不追补，Universal QA 包未接纳。
- Debug 首轮 helper 在 Gradle 前因 `WINDOWS_RAM_LT_4GIB_BEFORE_GRADLE` exit 1，原 Native exit 0。保持原失败；同快照续跑 Gradle exit 0、39 tasks、2m58s，Native 未重跑。x86_64 Debug APK SHA-256 `8F4AC7CA12DB92EF2B677F675942656C0E80CAC8E45A02EFE36D3BF15433AB86`、45,380,934 bytes、versionCode 4046，非 Release。旧 progress 在续跑命令开始约 7.86 秒后才写“Gradle 未运行”；保留原文并按终审更正为并发期间尚未收齐终态。
- Samba 保留长 fixture 的 `File name too long` 原失败和 startup-diagnostic-02 根因。短路径 runner exit 0，1 个 owned loopback Host 用例通过；172 socket snapshots、166 输入映射一致，结束无 owned 进程或 listener。业务后 awk 读取已退出 PID 的 warning 是独审确认的清理观察竞态，原件保留；本结果不覆盖 `smb_text_file.cpp`/JNI/Registry，也不等于设备或真实 NAS 矩阵。
- 独立最终证据复核原件 SHA-256 `44B4A81C5D6662B900EA8C58B5DC5F9F8CA4411D8BA171F96ACC7C3778072E48`；[归档脱敏副本](../../provenance/delivery-20261021/s4-text-recreate-local-closure/evidence/independent-final-evidence-review-v1.json) SHA-256 `949E492235C01F16CA33760FC103BEBF5F8EA0D3A18A986BA007B3D928A94B47`，payload index 保留原件哈希。结论为 `PASS_LIMITED_S4_LOCAL_CODE_TEST_BUILD_AND_OWNED_SAMBA_EVIDENCE`、0C/0R/0O；闭窗记录 SHA-256 `8F95B8DEC94FC75CA71689271074E7E202C2F4FCE784BCEE33E1C8D7F36231AE` 确认源 1927 零差异及测试窗关闭。此结论仅覆盖本地 S4；Root 文档同步后的本地总接纳待完成。
- 【V17写入时点快照；当前执行状态见第18节】后续交付顺序为 S4 Root 本地接纳→S5/T01→S6/T02→UI 独立 C4/C5 Freeze，再进入时间线主线及剩余必需软件门。S5/S6 仍为计划态，未准入或实施；UI 纳入当前交付主线但不复用旧范围 X。Stage 1 `BLOCKED`；Stage 2/3/4/5/6/9/10 仍未完成，7/8 不在当前范围；19 项 fault 测试未实现；80–100GB/HWC 为 `DEFERRED`。候选未创建、RC/Final 未完成、设备/NAS/Git 未运行，整体 `UNATTENDED_MULTI_ENDPOINT_DELIVERY=BLOCKED`。按当前 override 不自动初始化或同步 CodeGraph；不改写历史 Graph 事实。

## 18. S5/T01 当前执行状态与后续门（2026-10-22；V18 写入时点快照）

本节是 V18 写入时点快照，记录当时执行事实；2026-10-22 后续实际运行与 2026-10-23 独立复核见第 19 节。它不改变原 C5 Freeze 或把计划结论升格为实现/测试结论。完整精简证据见[项目进度事实源](../../PROJECT-PROGRESS.md)及[检查点 manifest](../../provenance/delivery-20261021/s5-software-progress-checkpoint/manifest.json)（SHA-256 `95A5E0609F4C80C7E27ABB7B38F8A4BAFA07DE217E1D5942AD0011A27B69737F`）和[payload index](../../provenance/delivery-20261021/s5-software-progress-checkpoint/payload-index.json)（SHA-256 `556A6D439160B7B3B0EE678A09508EA3A5AD357ED61DCD7FA44689D3AEC6FEE5`）。

- S4 Root 本地接纳记录时间为 2026-10-22 16:50:53 +08，接纳 SHA-256 `FA97D1C9CEA5314977EBAFF503612BC3648443392ABFE520DB65076D87CB0DB2`，Gate manifest SHA-256 `9BC907269E708A42E4855A955E23066F971DF521BE55A87BDFDE6303FABFCD71`。第 17 节中的待接纳状态是 V17 写入时快照。
- S5/T01 仅修改 `TimelineStripView` 统计窗口。真实 RED 为 1 test、1 failure：W1 健康帧 drift 期望 0、实际 1。production、test design、helper 的作者外结论分别为 `PASS_SOURCE_CONTRACT_ONLY_0C_0R`、`PASS_SOURCE_DESIGN_ONLY_0C_0R`、`PASS_STATIC_CONTRACT_ONLY_0C_0R`；均属静态审核，runtime pending，未给 merge/delivery approval。新全量 JVM 与 Debug 仍 `NOT_RUN`。
- 原 session 1600 句柄丢失，Gradle exit 未观察，结果文件和 XML 均缺失，仍为 `UNKNOWN_NOT_PASS`。只读恢复摘要 `../../../tmp/data/delivery-20261021/s5-timeline-window/resume-readonly-v1/summary.json` SHA-256 `C326359771BFD8BCC6D352C387A7F955A2389F1FADA185FDD7441CFC2023E497` 显示 WSL 基础读取正常、Windows 可用内存 11,696,144 KiB、D 盘剩余 51,899,973,632 bytes、WSL MemAvailable 15,423,900 KiB、guest 磁盘剩余 1,005,564,719,104 bytes；当前 `/proc` 未见重型进程、旧 PID 或读取错误。资源恢复不补出原运行结果。Root 已确认所需 Native 从已闭合 S4 APK 精确 carry，SHA-256 `5A68A0184BB9599F48F5EE10AC9C0D74DF31FAD60BCF07C55B2E9355CF7322E2`；未新编译、未新跑 Debug、没有新 APK。
- source-cutoff SHA-256 `AF66FBEE7251CCC7B61D98485C58EB82128D47DC1234694F3086B6F7C71D1394` 只绑定原 manifest 的 1928 项；该 cutoff 不是全树无变化或测试通过。正式文档修改后，新运行须重新绑定完整当前源和助手常量并完成独立复核。
- S6/T-02 plan-v2 SHA-256 `892F0C875150A8712C4FE7D4700DF7CC528AD94FBBBCCD8C0F4FC086361DB84C` 与独立 plan review `31AD…64624` 仍是计划证据，未实施。UI plan `2AF4853…4B541` / review `EDED8ACD…5BA7D7` 仅计划，未 Freeze、未实施；UI 仍在当前交付主线，须独立 C4/C5 Freeze。02B delta review 为 0 Required，尚无新 C4 Freeze。
- 02C plan-v2 SHA-256 `7A2A36D14F32A90C73655CD84314D07941E248E617722C18A841A127077DE00D`（35,879 bytes）仅在计划层关闭 R02 并采纳 O01。新独审 `timeline-interaction-wiring/independent-plan-review-v2.json` SHA-256 `378A83EFE12013CC32653E0E837F150460F918FFA05F02FC524073EB167B1B1C`（36,899 bytes）为 `CHANGES_REQUIRED/0C/1R/0O`。R01 的实际 package/source profile、内部 queued/refresh 与正常成功可达证据仍 Required；02C 不准入实现。P01 须经 B2 回修、新独审、C4 和 Freeze。Stage 3 V2 `171C0F…59E9E4` / review `1663E1…6EDE68` 为计划层 delta 0R、未实施，暂无新兼容问题。
- 候选 `NOT_CREATED`；RC、最终集成未完成；设备、真实 NAS 与 Git 未运行，整体 `UNATTENDED_MULTI_ENDPOINT_DELIVERY=BLOCKED`。本次资源读数和 plan review 均不解除这些门。

## 19. S5/T01 已运行证据与有限独立复核（2026-10-23）

2026-10-22 三轮 JVM 分别为 2 suites/28 tests、45/252、174 suites/1208 tests，均 0 failures/errors/skipped，Gradle/helper exit 0、Windows 源码后验通过；全量用例相对 S4 增加指定 2 个 Metrics 与 4 个 View 用例，无删除。Debug APK 为 x86_64，45,380,906 bytes、SHA-256 `939533EAC19AC6F7E583F5B63E81070E34740BDF495B0965326C25A803C1D2ED`；`libplayer.so` 精确 carry 自 S4，未新编译 Native。

2026-10-23 独立复核结论 `PASS_LIMITED_S5_T01_LOCAL_SOFTWARE_SOURCE_AND_ORIGINAL_RUNTIME_EVIDENCE_0C_0R_0O`，0C/0R/0O，SHA-256 `E3AA0FF76A62CBA44E003F7020FF8388EA39147BD6A26205C6C337B01C2642C8`；详情和文件身份见[项目进度事实源第 19 节](../../PROJECT-PROGRESS.md#19-s5t01-已运行证据与有限独立复核2026-10-23)及[closure manifest](../../provenance/delivery-20261021/s5-timeline-window-local-closure/manifest.json)（SHA-256 `E8EA7A266A42BACEF4B36177C58F09DDD6CC7E41FF45FCF04AD1A4474F33DA79`）。该复核未重跑测试/构建；T01 修正测量窗口不证明曾有播放卡顿或已修复，`green-target-01` 仍 `UNKNOWN_NOT_PASS`。 【第19节写入时点快照】Root 正式接纳待办、S6 尚未启动；当前 Root 接纳及 S6 状态见第20节。候选 `NOT_CREATED`、RC/Final 未完成、设备/NAS 未运行，整体交付 `BLOCKED`。旧 CodeGraph 禁自动初始化/同步条款仅为历史时点，现有索引经 Root 检查正常并保留，同步时点由 Root 决定。

## 20. S5 Root 接纳与 S6/T02 恢复状态（2026-10-23）

S5 的 10-22 JVM 与 Debug 原始运行经 10-23 源码/运行复核及文档事实复核后，Root 已完成有限本地软件接纳；准确 JSON 路径和记录摘要见[项目进度事实源第 20 节](../../PROJECT-PROGRESS.md#20-s5-root-接纳与-s6t02-恢复状态2026-10-23)。本节不重跑旧 JVM/Debug，也不追认 `green-target-01`。

- S6/T02 Local C4/C7 已准入。真实 RED-03 是 1 test、1 failure、exit 1：双 View/model、完整 A 请求、像素与 refresh 前置通过；切到 B 后再次公开 refresh 观察到 A 回流，B 补图后的断言未运行。证据见[准入记录](../../../tmp/data/delivery-20261021/s6-thumbnail-isolation/local-c4-c7-entry-v1.json)、[RED-03 分类](../../../tmp/data/delivery-20261021/s6-thumbnail-isolation/red-media-switch-03/classified-result-v1.json)与[暂停交接](../../../tmp/data/delivery-20261021/s6-thumbnail-isolation/shutdown-handoff-v1.json)。
- RED-01/02 属夹具初态失败。根因是同帧 paint 覆盖完整 refresh 的已有 Stage 3 调度问题，本片以真实事件帧隔离，未修该缺陷；见[夹具根因记录](../../../tmp/data/delivery-20261021/s6-thumbnail-isolation/fixture-cause-v1.json)。
- 用户恢复完整软件交付后，Root 在生产修改开始前重锁原分支及冻结基线对应的 HEAD/upstream，fetch exit 0、八源当时与 RED-03 一致，暂停时状态无变化。High 的三项生产修改及 Medium 的五项测试修改现已完成并停写；截至本节写入没有新 GREEN 或构建，后续按授权从原主例 GREEN 继续。恢复记录见[implementation-go](../../../tmp/data/delivery-20261023/resume-s6-20261023T112720Z/implementation-go-v1.json)。
- 【V18写入时点快照；当前 UI 状态见第22节】UI 当时仍待独立 C4/C5 Freeze；02C R01/P01 未关闭、plan-v3 未创建，暂停分析见[记录](../../../tmp/data/delivery-20261021/timeline-interaction-wiring/pause-r01-analysis-20261023-v1.json)。Stage 1/2/3/4/5/6/9/10、19 项 fault、ZIP/RAR 及候选和设备门继续按既定状态；80–100GB/HWC 为 `DEFERRED`，Stage 7/8 不在当前范围。`GATED_CANDIDATE_SHA=NOT_CREATED`，RC/Final 未完成，整体交付 `BLOCKED`，未执行 Git 写操作。

## 21. S6/T02 本地软件结果与待办门（2026-10-23）

本节只记录 S6/T02 有限本地代码、JVM、Debug 和独立终审，不等于候选、Release 或整体交付通过。Root 已完成有限本地软件接纳，原记录见[local-acceptance-final-v1.json](../../provenance/delivery-20261021/s6-thumbnail-isolation-local-closure/evidence/acceptance/local-acceptance-final-v1.json)。证据原件与归档清单见[S6 薄归档](../../provenance/delivery-20261021/s6-thumbnail-isolation-local-closure/README.md)及[manifest](../../provenance/delivery-20261021/s6-thumbnail-isolation-local-closure/manifest.json)。独立终审副本见[归档副本](../../provenance/delivery-20261021/s6-thumbnail-isolation-local-closure/evidence/review/final-evidence-review-v1.json)，结论为 PASS_S6_LOCAL_CODE_JVM_AND_DEBUG_ONLY，0 Critical、0 Required、0 Optional；接纳范围不含正式 Stage 4 或整体交付。

- 源输入为 1928 项、166,342,409 bytes，原源集 manifest SHA-256 为 21991d7427e477af13eed431e486523995b3db8ec4781e5b7532c134e2cf9a39，最终包 SHA-256 为 39a375f47990cfd99928cad1efb7b76280da5fd79c55bf3fe51a71b022d9bbff；归档沿用既有绑定，未重算完整源向量。真实 RED 是 red-media-switch-03（1 test/1 failure/0 error/0 skipped，exit 1）；red-media-switch-01/02 是夹具初态失败，green-target-01 是修正前候选单例 PASS，三者均保留原归属。
- five-target-01 为 37/2/0/0、exit 1，Idle scheduler 跨媒体受旧 lastAttempt 节流；five-target-02 为 37/0/0/0、exit 0。最终仅 TimelineController 重建其自有 scheduler 并在真实 mediaChanged 时重置观察桶，五个测试文件未变。timeline-jvm-01 为 267/0/0/0，full-jvm-01 为 1223/0/0/0，均 exit 0；相对旧 1208 项增加 15、无删除。
- android-debug-01 的 Gradle 与终端 exit 均为 0；APK 是 defaultDebug、x86_64、versionCode 4046，45,384,084 bytes，SHA-256 86d6b3cce87a7229e32c6cf563d4a29c26afa74171f200797dfd47a36fc41af9。17 个 SO 沿用 S4 carry，libplayer SHA-256 5a68a0184bb9599f48f5ee10ac9c0d74df31fad60bcf07c55b2e9355cf7322e2；没有 S6 Native 重构建。
- 薄归档包含 294 个载荷文件、1,064,924 bytes 与 231 个原始 XML；大型 ZIP、APK、SO、SDK 和缓存仅按原路径及已有摘要索引。ArchiveFaultInjection 的 19 个 Ignore 是 AndroidTest 占位，不属于本轮 JVM；Text、recovery verifier 等也有占位，不能说全项目只有 19 个。
- 【V21写入时点快照；当前 UI 状态见第22节】UI 仍在当前交付主线；UI plan V2 独审 0 Required。Root 当时已完成 UI C4，26 项源绑定中仅 Strip 的 S5 测量与 Controller 的 S6 隔离两项有预期漂移，其余 24 项一致，见[UI C4 核对](../../provenance/delivery-20261023/player-control-ui-local-closure/evidence/governance/local-c4-v1.json)及[Harness 说明](../../provenance/delivery-20261023/player-control-ui-local-closure/evidence/governance/local-c4-harness-clarification-v1.json)。当时 UI 新 C5 尚未创建、功能未实现。02C R01/P01 未关闭且 plan-v3 未创建；Stage 3 仍为计划，Stage 4 RepositoryLease 未实现。UI 软件侧结果见第22节；真实设备/人工验收仍未完成，80–100GB/HWC 继续 Deferred。

Root 已完成 S6/T02 有限本地软件接纳。GATED_CANDIDATE_SHA=NOT_CREATED，RC/Final 未完成，未执行 Git 写操作，UNATTENDED_MULTI_ENDPOINT_DELIVERY=BLOCKED，整体软件交付未通过。

## 22. 播放器控制区 UI 本地闭环（2026-10-23）

播放器控制区 UI 属于当前交付主线，Local C4、Freeze `C5-PLAYER-CONTROL-UI-20261023-32db9a04-V1`、Issue #25 读回和实现 GO 均已完成，范围为六项生产文件与三个新增测试文件。26 项源绑定仅有 Strip 的 S5 测量与 Controller 的 S6 隔离两项预期漂移，其余 24 项一致。正式证据入口见[UI 本地证据归档](../../provenance/delivery-20261023/player-control-ui-local-closure/README.md)。

- 当前控制区为透明、置底、紧凑布局；普通控制区高度上限为 132dp 加实际 seek 高度，按钮触控目标为 48dp，Mini/Detail 时间线条高度为 68dp/82dp，槽位为 48dp。测试只证明相应 Host View、Controller、Gate 和 JVM 行为，不代替真实 Window/主 Surface 合成、系统 PiP 或实体多指触控。
- 旧失败按原分类保留：布局 2/2、draw-routing 路由真实 RED 且 recorder NPE 为准备失败、draw-02 和 hide 为真实 RED、视频取消 2/2 真实失败、坐标 1/1 真实失败；`green-target-01` 的 2 项是夹具问题，旧轮不追认为最终通过。详见归档 README 的失败分类与原始 XML。
- 最终定向/相关/完整 JVM 分别为 24/0/0/0、550/0/0/0、1244/0/0/0；三轮 Gradle/helper/launcher exit 均为 0，完整 XML 为 1223 个既有方法加 21 个新方法。Debug APK 为 x86_64 `defaultDebug`、versionCode 4046、45,389,151 bytes，SHA-256 `f703801d99714c6b39efb71469d85e10a2b9d2f6eb1f37161d022fc89c6de4d1`；17 个 SO carry 自 S4，Native 1306 项未重建，`libplayer.so` SHA-256 `5a68a0184bb9599f48f5ee10ac9c0d74df31fad60bcf07c55b2e9355cf7322e2`，无 seam/hostprobe，新依赖坐标为 0。
- 最终独立证据复核为 `PASS_UI_LOCAL_CODE_JVM_AND_DEBUG_ONLY`，0C/0R/0O；Root 九项源核对、UTF-8/尾空格和精确 diff-check 通过。Root 预接纳原件保留其门前快照状态，见 UI 归档的 `root-preacceptance-check-v1.json`；其后 Root 已签发 `PASS_LIMITED_PLAYER_CONTROL_UI_LOCAL_SOFTWARE`，正式文档门 PASS、C7 GO 已建立，接纳原件见[Root 有限接纳](../../provenance/delivery-20261023/player-control-ui-local-closure/evidence/governance/local-acceptance-final-v1.json)。APK SHA 校正记录见 UI 归档治理文件；该接纳仅限本地软件。

02C R01/P01、Stage 3、正式 Stage 4、ZIP/RAR、文件故障矩阵、设备/人工验收、RC/Final 与候选门仍未关闭。`GATED_CANDIDATE_SHA=NOT_CREATED`，未执行 Git，整体 `UNATTENDED_MULTI_ENDPOINT_DELIVERY=BLOCKED`。Issue #27 G1 已 C7 执行，Host 观察到真实 RED-134、相同 2 例 GREEN 0、新 target21 的 G1_CASE PASS；反例补充、完整 Host、runner、JVM、三工件和独立复核仍待，G1 未闭。ZIP 补充计划作者外审 0R，待 Root 新 Freeze；RAR 仅来源参考准入，不代表产品 PASS，中文 RAR 为 `NOT_READY`。Core V3 设计复核 0R 但尚未 C4/Freeze；360 仅安装器静态核验，不代表 RAR 编码。ArchiveFaultInjection AndroidTest 的 19 个 `@Ignore` 是占位，Text、recovery verifier 等也有占位，并非全项目仅有 19 项。
