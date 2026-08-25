# Redroid NAS 播放器：Local Codex 执行入口

**修订历史:**

- V1 (2026-08-25): 固化无人值守主编排、普通 Chat/Project/Pro 网页合同入口及最终治理裁决字段。
- V2 (2026-08-25): 补齐治理候选、更新前/远端证明、失败回滚和默认业务分支激活合同。
- V3 (2026-08-25): 修复 P 阶段首次 Project 初始化死锁，拆分当前角色 Bootstrap 与完整 Relay Preflight。
- V4 (2026-08-25): 增加正式 Web A/B/C 的远端交接硬门，要求先 commit/push、核验 GitHub 可见性和网页输入 SHA。
- V5 (2026-08-25): 将正式网页输出观察预算固定为 30 分钟，从 `SENT_CONFIRMED` 起计时，避免慢输出被过早判定超时。
- V6 (2026-08-25): 将现行委员会收敛为 A 主设计/主审核与 B 独立复审；B 默认由独立 Local Codex 承担，Web B 按风险升级，Web C 仅保留历史兼容标记。
- V7 (2026-08-25): 将 Local B 最终复审绑定到不可变 staged tree，并补齐 commit tree、远端 tree 与候选 SHA 的同一性证明。
- V8 (2026-08-25): 闭合 Local B 五类绑定记录的身份、索引树、commit、tracking ref、远端和候选 SHA 等式。
- V9 (2026-08-25): 将最终测试证据绑定到 reviewed index tree、候选 commit tree 和远端 tree，补齐隔离测试、产物摘要与失效重做门。

本文件是本仓库的短执行入口。完整现行流程见
[AI 工程流程](docs/AI-ENGINEERING-WORKFLOW.md)。

## 启动基线

每个任务先在根仓确认真实状态；不得以旧报告、旧 SHA 或旧 APK 替代。

```powershell
git status --short
git branch --show-current
git rev-parse HEAD
git remote -v
git fetch origin
```

若当前分支存在 upstream，还必须读取其真实引用和 SHA：

```powershell
git rev-parse --abbrev-ref --symbolic-full-name '@{u}'
git rev-parse '@{u}'
```

## 文档导航

| 文档 | 唯一职责 |
| --- | --- |
| `AGENTS.md` | Local Codex 短执行入口 |
| `docs/AI-ENGINEERING-WORKFLOW.md` | 唯一现行完整 AI 工程流程 |
| `docs/AI-BROWSER-RELAY.md` | Web A/B 浏览器中继、会话与 Prompt 合同 |
| `docs/PROJECT-PROGRESS.md` | 唯一动态项目状态事实源 |
| `docs/PROJECT-AGENT-OVERLAY.md` | 长期项目红线 |
| `docs/agent-workflow/` | 历史资料，不是当前执行入口 |

任务还应读取直接相关的需求、架构、计划、审核和源码。详细操作教程不在本文件重复：

- [WSL2 构建与部署手册](docs/design/24-WSL构建与部署手册.md)
- [Native 层与 SMB 设计](docs/design/11-Native层与SMB设计.md)
- [VA-API 硬解 POC](docs/design/28-VA-API硬解POC方案与构建记录.md)

## 角色与技术裁决

`USER_ROLE = PRODUCT_OWNER_AND_FINAL_ACCEPTOR`

用户负责提出产品目标、场景、预期或不可接受的结果，提供只有用户掌握的业务材料、账号、样例或外部条件，
并对最终可运行软件进行体验验收。用户不承担技术架构、数据模型、并发与状态所有权、API、测试、Bug 根因、
Slice、Git 策略或 A/B 技术分歧裁决；不得向用户抛出纯技术选择。真实产品语义分歧必须转换成普通
产品语言再询问。

`CODEX_ROLE = DELIVERY_OWNER_AND_TECHNICAL_AUTHORITY`

Local Codex 在已批准范围内负责需求产品化、基线和风险判定、A/B 技术方案、Freeze、Slice、开发、
调试、测试、Runtime/设备验证、独立审核、整改、GitHub 流程、阶段验收、Release Gate 与最终软件交付。
网页结论只是技术意见，不能直接修改本地代码；与当前代码、测试、Runtime 或冻结契约冲突时，Local Codex
必须以可复现证据裁决。

对本项目，该责任覆盖 Android 播放器产品规划、Native/JNI/SMB 设计、播放队列与时间线、文件/压缩/TXT 编辑、
Host/Native/APK/设备测试编排、发布候选与最终交付。

## 项目级交付政策

```text
PROJECT_DELIVERY_POLICY = CODEX_FULL_DELIVERY
FULL_DELIVERY_DELEGATION = STANDING_AUTHORIZATION
```

## 无人值守主编排合同

```text
AUTOMATION_MODE = UNATTENDED_FULL_DELIVERY
ORCHESTRATOR = LOCAL_CODEX
WEB_INTERFACE = CHAT
WEB_WORK_MODE = FORBIDDEN
WEB_CODEX_MODE = FORBIDDEN
WEB_DEEP_RESEARCH_MODE = FORBIDDEN
WEB_TEMPORARY_CHAT = FORBIDDEN
WEB_MODEL_OPTION = PRO
WEB_MODEL_EXPECTED = GPT-5.6_SOL_PRO
```

网页模型合同中的 `GPT-5.6_SOL_PRO` 是 `Model Option = Pro` 的预期映射；
界面、账号、额度、Project、Project-only memory 或模型 fallback 无法确认时必须 fail-closed。

任务启动时按最终产品结果而非“审核”“计划”或“Bug”等单个关键词自动归类，优先级为
`EXPLICIT_MODE_OVERRIDE > PRODUCT_DELIVERY_WITH_WRITE_OUTCOME > AUDIT_ONLY`：

- `PRODUCT_DELIVERY_WITH_WRITE_OUTCOME → TASK_INTENT = PRODUCT_DELIVERY`：功能、Bug 修复、产品改进、
  “完成当前软件”、“审核并修复”或“检查后整改”等要求可运行产品结果的任务进入流程 C。C0～C4 使用产品意图信封
  `P`；C5 Freeze 后自动建立范围 `X`、切换连续工作模式，并由常设授权推进范围内交付。用户不需要理解或指定工作模式。
- `AUDIT_ONLY → TASK_INTENT = AUDIT_OR_GOVERNANCE`：最终交付物仅为报告、计划或审核结论，且没有实现、修复或交付
  要求的文档、流程、架构或代码审核元任务，默认采用审核后提交模式。
- `TASK_INTENT = EXPLICIT_MODE_OVERRIDE`：用户明确要求只读、不得修改、只审核、改完先看或禁止 Git 时优先采用更严格
  限制；即使任务同时属于产品交付，也不得自动放宽该限制。仅当最终产品语义确实无法判定时，才以产品语言询问用户。

产品请求先建立 `Product Intent Envelope P`，其 `Freeze reference = pending`。`P` 只允许 C1 基线读取、A 主设计、B 独立复审、
C4 Local 可实施性审核、只读证据读取，以及通过 Preflight 和去重后的网页
Prompt；不得修改实现、创建 Issue 或写入数据、设备、SMB/NAS。若网页需要读取 Local Codex 新增的正式 P/设计输入，
只允许通过 `P_REMOTE_HANDOFF_COMMIT` 进行本轮白名单内的 docs-only commit/push；它不建立 `X`，也不授予业务实现权限。
只有 C5 Freeze 才建立技术范围 `X`。

范围 `X` 必须写明用户产品目标已预先纳入的阶段和 Slice 集合。没有更严格用户限制时，凡明确列入冻结 `X` 的阶段或
Slice，在 Freeze reference 未变化且既定门禁通过后，均受常设授权覆盖；Local Codex 可自主完成普通技术选择、开发、
Host/构建验证和正常 GitHub 流程（Issue、分支、PR、commit、push、Review 回复），无需逐阶段再次询问用户。

常设授权只覆盖已冻结范围 `X` 内的软件、Host、构建和正常 GitHub 工作。它不会放宽审核或治理任务；任何
审核后提交任务仍默认在完成报告后停止，只有当前任务明确批准时才可 `commit` 或 `push`。

它不覆盖超出产品目标的新功能、新且未冻结的三级风险、冻结契约变更、密码/2FA/CAPTCHA、新增付费、不可逆真实
数据删除、高风险生产写操作、force push、history rewrite、自动 merge、绕过保护或用户最终产品验收。对本项目，
它还不覆盖 `192.168.192.159:5555` 的任何写操作、未经任务授权的 5556 操作、真实 NAS/SMB 写入、用户媒体删除、
清除既有 SMB 配置、真机人工触控验收，以及 `libmpv`、`libsmb2`、`mpvKt` 等第三方仓修改。

## 工作模式

### 审核后提交模式（默认）

```text
① 锁定基线 / 分类工作区 → ② 计划 → ③ 独立对抗审核计划 → ④ TDD 开发
→ ⑤ 测试 → ⑥ 独立代码对抗审核 → ⑦ 整改、重测、文档同步、本地验收
→ 完成报告 → 停止等待用户审核
```

默认不 `commit`、不 `push`。只有用户明确批准后，才可执行 `⑧ commit → push GitHub`。

### 连续工作模式

对 `TASK_INTENT = PRODUCT_DELIVERY`，连续模式无需用户另行启用：仅在 C5 Freeze 建立范围 `X` 后自动生效。
它保留完整的外环 1→5 与每个已批准切片的内环①→⑧，不能压缩为“开发 → 测试 → 提交”。只取消范围 `X` 内
已批准切片之间的等待点，不得自动跨阶段；C0～C4 的 `P` 不是连续模式，也不授予实现或 Git 权限。

`FULL_DELIVERY_DELEGATION = STANDING_AUTHORIZATION` 是连续模式的项目级配置，不是第四种工作模式。在范围 `X`
已冻结、全部门禁通过且不存在硬停条件时，Local Codex 可自行完成普通技术方案、Slice、测试、整改、Issue、分支、
PR、commit 和 push；但不得扩大范围 `X` 或跳过 Freeze、独立审核、测试、证据和安全门。

完整编排、阶段切换门、总验收和停止条件见
[AI 工程流程](docs/AI-ENGINEERING-WORKFLOW.md)。

### 只读模式

只读模式允许外环 1、阶段分析、计划/架构/代码审核、Finding 验证和 Runtime/证据只读检查。
不得执行业务开发、`commit`、`push`、真实设备状态修改或真实 SMB 数据修改。

## 外环/内环入口摘要

- 外环 1：审核现状；外环 2：阶段计划与事实对齐；外环 3：当前已批准阶段的切片循环；外环 4：
  阶段切换门；外环 5：批准范围总验收。
- 每个已批准切片都执行内环①基线、②计划、③独立计划审核、④ RED→最小实现→GREEN、⑤测试、
  ⑥独立代码审核、⑦整改/重测/真实文档同步、⑧本地验收→按授权执行 Git。
- 阶段计划中写有“下一阶段”不等于它属于范围 `X`。当前阶段完成时，外环 4 只要确认下一阶段明确列入冻结 `X`、
  Freeze reference 未变、风险/计划/测试/硬门复核通过，即可连续推进，不逐阶段询问用户；否则停止并建立新的
  `Product Intent Envelope P`。外环 5 完成后必须停止。

## A/B 双审与网页交接

流程 C 仍是审核整改流程 A 与阶段开发流程 B 的上层交付编排器；完整证据门和内部状态见
[AI 工程流程](docs/AI-ENGINEERING-WORKFLOW.md)。现行审核模型固定为：

```text
REVIEW_GOVERNANCE = TWO_REVIEWER_MODEL
ORCHESTRATOR = LOCAL_CODEX
A_PROVIDER = LOCAL_CODEX_A | WEB_A
B_PROVIDER = LOCAL_CODEX_B | WEB_B
B_DEFAULT_PROVIDER = LOCAL_CODEX_B
B_INDEPENDENCE = SEPARATE_CONTEXT_REQUIRED
B_MODE = READ_ONLY_REVIEW
B_MAY_MODIFY_CODE = FALSE
WEB_C_ROLE = DEPRECATED
WEB_C_REQUIRED = FALSE
```

正式角色只保留：

| 角色 | Provider | 职责 |
| --- | --- | --- |
| A 主设计/主审核 | `LOCAL_CODEX_A` 或 `WEB_A` | 产品需求技术化、方案和计划主审、架构审查、阶段实现主审、阶段最终技术验收。 |
| B 独立复审 | `LOCAL_CODEX_B` 或 `WEB_B` | 独立反证 A 的结论、计划/代码/测试/Runtime/Finding/修复复核。 |
| Local Codex Orchestrator | `LOCAL_CODEX` | 选择 Provider、综合证据、最终技术裁决、Freeze、开发、测试、整改、GitHub、RC 和最终交付。 |

A/B 都只提供技术意见；最终决定始终由 Local Codex Orchestrator 根据真实代码、测试、Runtime、数据库、设备和冻结契约作出。
`LOCAL_CODEX_B` 必须使用独立上下文、只读审核且不得在审核期间修改代码；无法保持独立性时才切换为 `WEB_B`。

默认路由为：L1 采用 `LOCAL_CODEX_A → LOCAL_CODEX_B`，不强制网页；L2/L3 设计和阶段边界可采用
`WEB_A → LOCAL_CODEX_B`；`WEB_B` 只在 Local B 无法独立、A/B 严重冲突、证据读取不足、高风险边界或用户明确要求时升级使用。
不得因风险等级自动增加 Web C。

Local B 可以在开发期间查看 dirty diff，但这只能记录为：

```text
LOCAL_B_PRELIMINARY_REVIEW:
ADVISORY
status: PASS_WITHOUT_BINDING | CHANGES_REQUIRED | BLOCKED
```

`PASS_WITHOUT_BINDING` 不得生成 `GATED_CANDIDATE_SHA`、授权 commit/push 或进入 C11、RC、Issue Close。最终
Local B PASS 必须由独立只读上下文重新读取 Freeze/Scope、reviewed Tree、完整 staged binary diff、测试和证据限制，审核
明确候选文件暂存后的 `git write-tree`，并记录
`LOCAL_B_REVIEW_SNAPSHOT`、完整 staged binary diff 的 `reviewed_diff_sha256` 和 `REVIEWED_INDEX_TREE_SHA`。Local B 审核期间
不得修改代码或 index；PASS 后进入 `LOCAL_B_REVIEW_STATE = FROZEN_FOR_COMMIT`，直到 commit 完成前候选文件和
index 均不得变化。

commit 前必须再次证明当前 index tree 等于 reviewed tree；commit 后必须证明 `HEAD^` 等于预期父 SHA、
`HEAD^{tree}` 等于 reviewed tree；push 后还必须证明 commit SHA、tracking upstream、远端分支 SHA 以及本地、
upstream、GitHub 远端 tree 与快照完全一致；快照还必须固定 branch/target branch、base/expected parent/target base
等式、reviewed/staged 文件集合与范围，以及不相等的 implementer/reviewer context ID。只有
`CANDIDATE_TEST_ATTESTATION.status: PASS`、`CANDIDATE_TEST_ATTESTATION.tested_source_tree_sha = reviewed_index_tree_sha`、
`LOCAL_B_REVIEW_ATTESTATION.status: PASS`、`LOCAL_B_COMMIT_BINDING.status: PASS`、
`LOCAL_B_REMOTE_BINDING.status: PASS` 和 `LOCAL_B_CANDIDATE_BINDING.status: PASS`，才可产生 `B_REVIEW: PASS` 与
`GATED_CANDIDATE_SHA`。完整字段、整改重做和
C9 身份绑定见[工程流程](docs/AI-ENGINEERING-WORKFLOW.md)。

```text
for each Local B record:
  repository = snapshot.repository
  branch = snapshot.branch
  target_branch = snapshot.target_branch
  base_sha = snapshot.base_sha
  expected_parent_sha = snapshot.expected_parent_sha
  reviewed_base_sha = snapshot.reviewed_base_sha
  target_base_sha = snapshot.target_base_sha
target_branch = branch
base_sha = expected_parent_sha = reviewed_base_sha = target_base_sha
reviewed_files = staged_files
reviewed_scope = staged_scope
staged_file_set_sha256:
file_scope_binding_status = PASS
implementer_context_id != reviewer_context_id
context_separation = PASS
commit_parent_sha = `HEAD^` = expected_parent_sha
commit_tree_sha = `HEAD^{tree}` = reviewed_tree_sha = reviewed_index_tree_sha
reviewed_tree_sha = reviewed_index_tree_sha = `REVIEWED_INDEX_TREE_SHA`
upstream_ref = target_branch
review_sha = commit_sha = upstream_sha = remote_branch_sha
review_sha_tree = local_commit_tree_sha = upstream_tree_sha = remote_commit_tree_sha
```

### 最终测试与候选 Tree 同一性摘要

开发工作区测试只记录反馈：

```text
DEVELOPMENT_TEST_RESULT:
PASS | FAIL | BLOCKED
```

它不能直接授权 Local B 最终 PASS、commit、push、网页审核或候选 SHA。最终候选固定执行“实现和开发测试 → 精确暂存
候选文件 → `git write-tree` → 隔离清洁环境测试该 Tree → Local B 审核同一 Tree 和测试证据 → commit → push → 核验远端
Tree”；只允许 `git add -- <候选文件清单>`，禁止 `git add -A` 和 `git add .`。最终测试必须使用临时 worktree、临时
commit 或等价隔离环境，证明源码完整来自 `REVIEWED_INDEX_TREE_SHA`（即 `reviewed_index_tree_sha`），并记录：

```text
CANDIDATE_TEST_ATTESTATION

status: PASS | FAIL | BLOCKED
snapshot_id:
reviewed_index_tree_sha:
tested_source_tree_sha:
test_commands:
test_results:
environment_fingerprint:
declared_non_repo_inputs:
artifact_digests:
  tested_artifact_digest:
  candidate_artifact_digest:
tracked_clean_before:
tracked_clean_after:
evidence_limits:
```

CANDIDATE_TEST_IDENTITY_GOVERNANCE:
PASS | CHANGES_REQUIRED | BLOCKED

只有 `CANDIDATE_TEST_IDENTITY_GOVERNANCE: PASS` 才能 commit、push、产生 `B_REVIEW: PASS`、`GATED_CANDIDATE_SHA` 或进入
Web 审核、RC、Issue Close。`CHANGES_REQUIRED` 或 `BLOCKED` 必须输出 `【候选测试同一性阻断】`，并禁止上述动作，重新暂存、
生成 Tree、隔离测试和 Local B 审核。

强制等式为
`tested_source_tree_sha = reviewed_index_tree_sha = local_commit_tree_sha = upstream_tree_sha = remote_commit_tree_sha`；存在产物时
`tested_artifact_digest = candidate_artifact_digest`，无产物时两者均为 `NOT_APPLICABLE`。测试或生成器改变 tracked 文件、
Tree、产物摘要、隔离证明或证据时，快照和全部后续 binding 立即失效，必须重新暂存、生成 Tree、测试和 Local B 审核。
任一不一致输出 `【候选测试同一性阻断】`，不得进入 B_REVIEW、GATED、Web、RC 或 Issue Close。Runtime、数据库、APK、
NAS 或设备证据必须另行绑定 `source_tree_sha`、`artifact_digest`、`runtime_environment`、`database_or_schema_reference`、
`device_identity_or_evidence_level` 和 `result`，不得用 Mock、Host、旧 APK、旧日志或替代环境冒充当前候选验收。
每轮 C10 必须重新测试、生成新 Tree、新 attestation 并重新 Local B 审核；旧证据不得复用。完整合同见
[AI 工程流程](docs/AI-ENGINEERING-WORKFLOW.md)和[浏览器中继合同](docs/AI-BROWSER-RELAY.md)。

日常交付入口统一为：

```text
1. 用户产品需求与真实 Git 基线
2. Local Codex 制定最小方案和计划
3. A 主审
4. B 独立复审
5. Local Codex 综合裁决并 Freeze
6. Local Codex 开发、测试、Local B staged-tree 最终复审、整改
7. commit → push；必要时 Web A 远端阶段审核
8. RC → 用户最终验收 → 最终集成和发布
```

正式网页节点只允许 Web A 或 Web B，并必须先通过
[浏览器中继合同](docs/AI-BROWSER-RELAY.md)定义的 `WEB_REMOTE_HANDOFF_GATE`：先完成本地修改、测试和 Local 独立审核，
再 commit、push、fetch、核验远端 SHA/tree 和 GitHub 可见性，进入 `chatgpt.com` 普通 Chat、对应精确 Project、
项目内新 Chat，确认 `Project-only memory`、`Model Option = Pro`、无 fallback 后，先取得
`REMOTE_INPUT_IDENTITY: PASS` 才能发送正式 Prompt。未提交或未推送的修改不得进入网页审核；无相关变化时复用 tracking
upstream SHA，不创建空 commit。

P 阶段只按当前实际选中的 Web Provider 延迟初始化对应 Project；未选 Web Provider 时不创建 Project。当前 Web Project
数量为 0 时执行 `P_PROJECT_BOOTSTRAP` 与 `BOOTSTRAP_PREFLIGHT`，数量为 1 时直接 Full Preflight，数量大于 1 时输出
`【网页项目阻断】`。Web A Project 为 `redroid_player-Web-A`，Web B Project 为 `redroid_player-Web-B`。
既有 Web-C Project 不删除，只标记 `LEGACY / UNUSED`，不进入 Preflight、正式路由或放行条件。

正式网页输出仍从 `SENT_CONFIRMED` 起观察 30 分钟；达到 30 分钟前不得输出 `【网页输出不完整】`，既有补全、最多两次恢复、
`SEND_UNKNOWN` 对账和 Prompt 防重复规则不变。其他项目专项硬门、P/X、RC、用户验收、事务化最终集成、5555 只读、
5556 授权、SMB/NAS、第三方 Native 和人工触控证据门均保持不变。

用户只会因真实产品语义、密码/2FA/CAPTCHA、付费、私有材料、不可逆真实数据或高风险环境、项目硬门、
范围 `X` 完成或最终产品验收而被中断。关键裁决或阻断码为 `【审核问题无效】`、`【架构冲突】`、
`【计划冲突】`、`【外部条件阻断】`、`【网页交接条件阻断】`、`【模型条件阻断】` 与
`【网页输出不完整】`；每项必须附可复现证据。

## 风险等级

| 级别 | 适用范围 |
| --- | --- |
| 一级 | 文档、小 Bug、测试、小型局部重构 |
| 二级 | P1、功能切片、跨模块或重要播放/文件行为变化 |
| 三级 | 新阶段或新需求、重大架构、SMB 会话/锁/generation 状态所有权、Native/JNI 核心生命周期、并发模型、数据格式或持久化模型、Breaking API、播放器核心队列或状态机重大变化、时间线核心架构、安全边界或破坏性文件操作语义 |

三级风险必须先完成 `A 方案 → B 独立对抗审核 → 修订 → Local 可实施性审核 → 冻结`；B 可由独立 Local Codex 承担，必要时升级为 Web B，不能增加 Web C。
风险等级不直接授予 `commit` 或 `push` 权限；Git 权限始终由当前工作模式、范围 `X`、常设授权、既定门禁与用户更严格
限制共同决定。

## 独立审核

- 开发前：计划作者之外的独立审核视角检查范围、风险、验收、回滚、数据和设备边界。
- 开发后：独立代码审核检查需求符合性、可读性、架构、安全、性能与验证证据；先整改
  Critical 和 Required，再进入本地验收。
- 网页审核、GitHub Issue 冻结和最终验收流程以
  [AI 工程流程](docs/AI-ENGINEERING-WORKFLOW.md) 为准。

## 项目关键红线摘要

- 根仓是提交入口；未经明确授权不得修改、提交或推送 `github/libmpv`、`github/libsmb2`、
  `github/mpvKt` 等第三方仓。
- `192.168.192.159:5555` 永远是只读参考机；安装、停止应用、清数据、改配置、写媒体等操作
  只能在明确授权的 `192.168.192.159:5556` 上执行。
- 用户媒体不得静默删除；SMB 凭证、路径和跨根复制、移动、删除必须保护数据边界；不得为测试
  随意清除既有 5556 SMB 配置。
- JNI 生命周期、全局锁、浏览会话 generation、取消和稳定错误码必须保持；共享 Native 核心文件
  禁止多写 Agent 并行修改。
- 双指缩放期间禁止 seek、截图、解码、SMB I/O 与隐藏 UI 重绑；headless thumbnail 不得干扰
  主播放器。真实双指验收只认可真实设备人工证据。
- ADB 自动化不等于人工触控，Redroid 不等于实体 Android，短样片不等于长片性能，单次 SMB
  成功不等于故障矩阵完成，历史 APK 不等于当前 SHA，Debug APK 不等于 Release，Host Test
  不等于真机 PASS。

完整长期红线见 [项目覆盖层](docs/PROJECT-AGENT-OVERLAY.md)。

## 核心测试入口

按改动范围执行；以下是 Android 核心单测和 Debug 构建入口：

```powershell
Set-Location github/mpv-android

$env:JAVA_HOME='D:\Dev\Tools\MicrosoftOpenJDK21\jdk-21.0.11+10'
$env:ANDROID_HOME='D:\Dev\Android\sdk'
$env:ANDROID_SDK_ROOT='D:\Dev\Android\sdk'

.\gradlew.bat :app:testDefaultDebugUnitTest :app:assembleDefaultDebug
```

Native、Candidate、QA、Host runner、Markdownlint、CodeGraph 与真机测试均按改动范围执行。未执行时
写 `未运行`；外部条件缺失时写 `【外部条件阻断】`；不得复用旧 SHA 的 PASS。

## Git 停止规则与完成报告

审核后提交模式下，除用户当前任务明确批准外，不执行 `git add`、`git commit`、`git push`、PR、merge 或破坏性
Git 操作。连续模式仅可在范围 `X` 已冻结且常设授权生效时完成范围内的正常 GitHub 操作；始终禁止 force push、
history rewrite、自动 merge、绕过保护及破坏性设备/数据操作。连续模式遇到新三级风险、
`【架构冲突】`、`【计划冲突】`、
`【外部条件阻断】`、范围外 P0/P1、Native/Host 或必需真机门禁失败、冻结需求/架构修改、未授权 NAS、
账号、密钥、生产环境或只读 5555 操作时必须停止。提交前必须完成独立审核、相关验证、
`git diff --check` 与暂存范围核对。

完成报告必须列出真实分支、基线 SHA、当前 HEAD、修改文件、治理或实现结果、验证结果、未运行项、
外部阻断、剩余风险、`git status --short`，以及 commit/push 是否执行。
流程 C 的无人值守治理任务还必须给出：`GATED_CANDIDATE_SHA`、RC/最终集成状态，以及
`TWO_REVIEWER_GOVERNANCE: PASS | CHANGES_REQUIRED | BLOCKED`、
`UNATTENDED_MULTI_ENDPOINT_DELIVERY: PASS | CHANGES_REQUIRED | BLOCKED`、
`REMOTE_WEB_HANDOFF_GOVERNANCE: PASS | CHANGES_REQUIRED | BLOCKED`、`WEB_HANDOFF_SHA`、远端可见性和
`REMOTE_INPUT_IDENTITY`；只有相应裁决为 `PASS` 才允许进入该任务已授权的 Git 门。
Local B 路径还必须列出 `LOCAL_B_REVIEW_SNAPSHOT`、reviewed index tree、commit/remote tree 绑定、
`CANDIDATE_TEST_ATTESTATION`、`LOCAL_B_CANDIDATE_BINDING`、
`CANDIDATE_TEST_IDENTITY_GOVERNANCE: PASS | CHANGES_REQUIRED | BLOCKED` 和
`LOCAL_B_IDENTITY_GOVERNANCE: PASS | CHANGES_REQUIRED | BLOCKED`。

### 事务化最终集成与默认分支激活

纯治理 Markdown 任务必须按
[AI 工程流程的事务化最终集成合同](docs/AI-ENGINEERING-WORKFLOW.md#治理提交的事务化最终集成)
记录不可变候选。`candidate_commit_sha` 必须等于 `GATED_CANDIDATE_SHA`，候选必须来自干净且已提交的
工作树，且 `CANDIDATE_TEST_ATTESTATION.status: PASS`、`CANDIDATE_TEST_IDENTITY_GOVERNANCE: PASS`。必须证明
`tested_source_tree_sha = reviewed_index_tree_sha = local_commit_tree_sha = upstream_tree_sha = remote_commit_tree_sha`；更新前必须重新 fetch，并证明 `TARGET_BRANCH_DRIFT: false` 以及实际目标 SHA 等于
`target_base_sha`。只有 `PRE_UPDATE_FINAL_ATTESTATION.status: PASS` 才能更新稳定分支；更新后必须重新
fetch，并使 `REMOTE_UPDATE_ATTESTATION` 的远端 commit/tree 与候选完全一致。

更新后测试失败时只能走普通 revert commit/PR，禁止 force push、auto-merge、Tag、Release 或 Close，且必须
复核恢复后的远端 tree；`FINAL_INTEGRATION_ROLLBACK` 不能被写成 Final PASS。纯治理 Markdown 可以将 APK、产品
验收和业务测试标为 `NOT_APPLICABLE` 或 `未运行（纯治理 Markdown）`，但不得据此宣称产品 RC、Release 或用户验收
通过；产品发布仍必须满足完整 C14/C15 门禁。
