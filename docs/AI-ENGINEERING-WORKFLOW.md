# Redroid Player AI 工程流程

**修订历史:**

- V1 (2026-08-11): 建立唯一现行完整 AI 工程流程，收敛工作模式、风险、独立审核、Issue 生命周期和
  Git 授权边界。
- V2 (2026-08-11): 连续工作模式恢复完整外环 1→5、内环①→⑧、阶段切换门、总验收和强制停止条件；
  明确默认模式在人工审核前停止。
- V3 (2026-08-24): 增加 Codex 主导的流程 C、多端技术委员会、完整交付委托、浏览器中继合同、
  GitHub 与 Release Gate 闭环；不改变项目动态状态或长期项目红线。
- V4 (2026-08-24): 将完整交付委托收敛为范围内的常设授权；补齐条件式浏览器中继、Review/Fix SHA、
  C12.5 Integration Gate 与 C15 发布关闭门，不改变动态状态或项目硬门。
- V5 (2026-08-24): 增加产品任务自动派发和 `P → Freeze → X` 两阶段授权；修正 Fix Review、阶段验收及
  Pre-/Final-Integration 的时序，不改变项目硬门。
- V6 (2026-08-24): 按最终交付结果派发复合任务，明确范围 `X` 的阶段续行；增加 RC 验收合同、
  限制通过处置与最终集成同一性证明，不改变项目硬门。
- V7 (2026-08-25): 固化无人值守普通 Chat、精确 Project、Project 内新 Chat、Pro、发送监控、
  `GATED_CANDIDATE_SHA`、治理 Markdown 整改 Profile 与项目缺失阻断合同，不改变项目硬门。
- V8 (2026-08-25): 增加最终候选、更新前证明、远端更新证明、失败回滚和默认业务分支激活的事务合同，
  不降低产品验收、设备、SMB/NAS、Native 或人工触控硬门。
- V9 (2026-08-25): 修复 P 阶段首次 Project 初始化死锁，增加 `P_PROJECT_BOOTSTRAP` 及按当前角色拆分的
  `BOOTSTRAP_PREFLIGHT` / `FULL_RELAY_PREFLIGHT`，不改变 X、Freeze 或项目硬门。
- V10 (2026-08-25): 建立正式 Web A/B/C 的远端交接硬门，统一 commit/push、GitHub 可见性、网页输入身份和结论失效规则。
- V11 (2026-08-25): 将正式网页输出观察预算固定为 30 分钟，从 `SENT_CONFIRMED` 起计时，不提前判定慢输出超时。
- V12 (2026-08-25): 将现行委员会收敛为 A/B 双审；B 默认由独立 Local Codex 承担，Web B 按风险升级，Web C 不再是当前必经节点。
- V13 (2026-08-25): 将 Local B 最终复审绑定到不可变 staged tree，增加 review、commit 和 remote tree 等式证明，修复候选身份的 TOCTOU 缺口。
- V14 (2026-08-25): 闭合 Local B 五类绑定记录的身份、索引树、commit、tracking ref、远端和候选 SHA 等式。
- V15 (2026-08-25): 将最终测试证据绑定到 reviewed index tree、候选 commit tree 和远端 tree，补齐隔离测试、产物摘要与失效重做门。

## 定位与文档职责

本文件是 `redroid_player` 唯一现行完整 AI 工程流程。它与以下文件共同组成当前治理入口：

| 文件 | 职责 |
| --- | --- |
| `../AGENTS.md` | Local Codex 短执行入口 |
| `AI-ENGINEERING-WORKFLOW.md` | 现行完整工程流程 |
| `AI-BROWSER-RELAY.md` | Web A/B 浏览器中继、会话、Prompt 与恢复合同 |
| `PROJECT-PROGRESS.md` | 唯一动态项目状态事实源 |
| `PROJECT-AGENT-OVERLAY.md` | 长期项目红线 |

`docs/agent-workflow/*` 仅供历史追溯，不得作为新任务入口。旧流程中有效的“外环 1→5 / 内环①→⑧”
工程编排思想已迁移到本文件的连续工作模式；旧文件的自动驾驶、自动跨阶段和固定 Git 行为均已废弃。

项目需求、架构、计划、审核与源码提供任务事实，但不可覆盖本文件、`AGENTS.md`、项目进度事实源或
项目红线。

## 全局无人值守主编排合同

```text
AUTOMATION_MODE = UNATTENDED_FULL_DELIVERY
ORCHESTRATOR = LOCAL_CODEX
USER_ROLE = PRODUCT_OWNER_AND_FINAL_ACCEPTOR
CODEX_ROLE = DELIVERY_OWNER_AND_TECHNICAL_AUTHORITY
WEB_INTERFACE = CHAT
WEB_WORK_MODE = FORBIDDEN
WEB_CODEX_MODE = FORBIDDEN
WEB_DEEP_RESEARCH_MODE = FORBIDDEN
WEB_TEMPORARY_CHAT = FORBIDDEN
WEB_MODEL_OPTION = PRO
WEB_MODEL_EXPECTED = GPT-5.6_SOL_PRO
REVIEW_GOVERNANCE = TWO_REVIEWER_MODEL
WEB_C_ROLE = DEPRECATED
WEB_C_REQUIRED = FALSE
```

`WEB_MODEL_EXPECTED` 是 `Model Option = Pro` 的预期映射。Local Codex 是唯一主编排者，负责自动进入网页、选择
Project、创建项目内新 Chat、发送 Prompt、监控完整输出并作本地技术裁决；用户不需要复制 Prompt 或持续监控网页。
自动化只在本文件授予的 P/X、Freeze、Preflight、审核、测试和项目硬门全部满足时继续。

### 受限治理 Markdown 整改 Profile

仅当当前用户任务明确声明纯治理 Markdown 整改、连续治理模式和本轮白名单时启用本 Profile。它是当前任务的
受限执行合同，不建立产品 `P` 或实现范围 `X`，不改变流程 C，也不授予业务开发、浏览器真实操作或产品验收权限：

```text
WORK_MODE = CONTINUOUS_GOVERNANCE_REMEDIATION
AUTO_COMMIT = ENABLED
AUTO_PUSH = ENABLED
AUTO_MERGE = FORBIDDEN
FORCE_PUSH = FORBIDDEN
```

本 Profile 的白名单必须由当前任务显式给出；本轮附件给出的白名单是：

```text
AGENTS.md
docs/AI-ENGINEERING-WORKFLOW.md
docs/AI-BROWSER-RELAY.md
.gitignore（仅允许新增或确认 .ai/）
```

本轮非目标包括 `docs/PROJECT-PROGRESS.md`、`docs/PROJECT-AGENT-OVERLAY.md`、其他文档、Kotlin/Java/Native
业务代码与测试、第三方仓、`.ai/` 状态内容、ChatGPT 登录/Project/Prompt、浏览器、Issue、PR、merge、设备、
SMB/NAS 和真机状态。白名单文件若在本轮开始前已有无法分离的跟踪修改，或分支、upstream、默认分支、治理来源
分支/SHA、用户 WIP 无法确认，必须输出 `【基线冲突】`，不得覆盖、整文件暂存或继续提交。

若白名单没有差异，必须输出 `NO_CHANGES`，不执行 stage、commit 或 push。存在差异时只允许使用精确白名单暂存，
核对暂存 diff 后创建中文 commit；普通治理任务只 push 当前分支，验证 local HEAD 与 upstream SHA 完全一致。若当前任务
明确授权事务化默认分支激活，则候选从 `main` 独立 worktree 产生，先按 `PRE_UPDATE_FINAL_ATTESTATION` 和
`REMOTE_UPDATE_ATTESTATION` 更新 `main`，再以重新 fetch 后的 `origin/main` 对默认业务分支执行普通 fast-forward；两次
更新均须分别证明目标 SHA/tree 与候选一致。任何情况下不得使用 `git add -A`、自动 merge、force push、history rewrite
或绕过保护。

## 任务启动与事实边界

每个任务先在根仓执行：

```powershell
git status --short
git branch --show-current
git rev-parse HEAD
git remote -v
git fetch origin
```

若当前分支存在 upstream，还必须读取其真实引用和 SHA；不存在 upstream 时记录 `NOT_CONFIGURED`：

```powershell
git rev-parse --abbrev-ref --symbolic-full-name '@{u}'
git rev-parse '@{u}'
```

随后读取本文件、`AGENTS.md`、项目进度事实源、项目覆盖层，以及与任务直接相关的需求、架构、计划、
审核和源码。

- 当前 HEAD 必须每次通过 Git 动态确认。
- 测试和设备证据必须绑定实际代码 SHA、构建产物和 APK。
- 历史证据、历史 APK、旧日志或旧通过记录不得冒充当前 SHA 的验收。
- 未提交改动只能以 WIP 或明确的未提交边界记录；不得在项目进度中写为已交付或已完成。
- 阶段计划写有“下一阶段”不等于它属于范围 `X`；Local Codex 必须重新核验产品目标、风险和 Freeze，
  超出产品目标时才请求用户以产品语言定义新的范围。

## 任务意图自动派发与两阶段授权

任务启动时，Local Codex 按用户的最终产品结果而不是“审核”“计划”或“Bug”等单个技术关键词自动确定任务意图。
判定优先级固定为：

```text
EXPLICIT_MODE_OVERRIDE
>
PRODUCT_DELIVERY_WITH_WRITE_OUTCOME
>
AUDIT_ONLY
```

| 任务意图 | 自动判定与有效执行约束 |
| --- | --- |
| `PRODUCT_DELIVERY_WITH_WRITE_OUTCOME → TASK_INTENT = PRODUCT_DELIVERY` | 功能、Bug 修复、产品改进、“完成当前软件”、“审核并修复”或“检查后整改”等包含实现、修复、运行或交付结果的任务使用。自动进入流程 C：C0～C4 是发现与技术设计期，C5 Freeze 后在无更严格限制时自动切换连续工作模式。用户无需理解或指定工作模式。 |
| `AUDIT_ONLY → TASK_INTENT = AUDIT_OR_GOVERNANCE` | 最终交付物仅为报告、计划或审核结论，且没有实现、修复或交付要求的文档、流程、架构、计划、代码审核和其他治理元任务使用。默认保持审核后提交模式。 |
| `TASK_INTENT = EXPLICIT_MODE_OVERRIDE` | 用户明确要求只读、不得修改、只审核、改完先看或禁止 Git 时使用。它优先施加更严格限制；即使同时存在产品目标，也不得自动放宽。只有最终产品语义确实无法判定时才询问用户。 |

### Product Intent Envelope P

`TASK_INTENT = PRODUCT_DELIVERY` 在 C0 直接建立 `Product Intent Envelope P`，其
`Freeze reference = pending`。`P` 仅允许：

- C1 的真实基线和只读 GitHub、源码、文档、测试证据读取。
- A 主设计、B 独立复审、C4 的 Local 可实施性审核与技术裁决；B 默认由独立 Local Codex 承担。
- 仅在选定 Provider 为 Web A 或 Web B 且通过 Relay Preflight 和 Prompt 去重后，才允许自动网页 Prompt。

`P` 不允许修改代码、测试、配置、依赖或其他实现，不能创建 Issue 或写入数据、设备、SMB/NAS。若网页需要读取
Local Codex 新增的正式 P/设计输入，只允许通过 `P_REMOTE_HANDOFF_COMMIT` 进行本轮白名单内的 docs-only
commit/push；它不是范围 `X`，不得被网页意见、历史计划或未提交内容升级为实现授权。

### P_PROJECT_BOOTSTRAP

`P_PROJECT_BOOTSTRAP` 只在选定 Provider 为 `WEB_A` 或 `WEB_B` 时，用于 C2/C3 首次建立当前 Web Provider Project；它是网页基础设施动作。它只在以下条件全部成立
时可用：

```text
TASK_INTENT = PRODUCT_DELIVERY
PRODUCT_DELIVERY_WITH_WRITE_OUTCOME = TRUE
Flow C = C2 | C3
P ID / Version = ESTABLISHED
Freeze Reference = PENDING
X = NOT_CREATED
EXPLICIT_MODE_OVERRIDE = NONE
CURRENT_WEB_PROVIDER_EXACT_PROJECT_COUNT = 0
CURRENT_ACCOUNT = CONFIRMED
INTERFACE = CHAT
MODEL_OPTION = PRO
FALLBACK = false
```

精确 Project 与 Web Provider 固定映射如下：

| Web Provider | 精确 Project |
| --- | --- |
| Web A | `redroid_player-Web-A` |
| Web B | `redroid_player-Web-B` |

Bootstrap 只允许：搜索当前 Web Provider 的精确 Project、确认数量为 0、创建精确名称 Project、设置 Project-only memory、写入最小
项目说明和 `YAQINHUANG/redroid_player` 仓库边界、重新进入 Project 设置、验证名称、Project ID/URL、memory 和设置
传播、更新脱敏 `project-map.json`，然后重新执行完整 `FULL_RELAY_PREFLIGHT`。当前 Web Provider 的精确 Project 数量为 1 时不得重复创建，直接进入
Full Preflight；数量大于 1 时必须 fail-closed 并输出 `【网页项目阻断】`。当前 Provider 首次创建不要求另一个 Web Provider
的 Project 预先存在。已存在的 Web-C Project 不删除，只标记 `LEGACY / UNUSED`，不得进入 Preflight、路由或放行条件。

Bootstrap 禁止业务代码、Issue、任何 Git 操作、SMB/NAS、5555/5556、设备、第三方仓、全局 Chat、Work、Codex、Deep
Research、Temporary Chat、Extra High 或任何非 Pro 模型。Project 创建只属于网页基础设施，不构成 `X`、Freeze、
实现授权或产品验收。`P_REMOTE_HANDOFF_COMMIT` 不属于 Bootstrap 动作，仅是正式网页 Prompt 前远端交接硬门允许的
docs-only 提交例外。

### Implementation Scope X

只有 C4 为 `LOCAL_TECHNICAL_DECISION: IMPLEMENTABLE` 且 C5 完成 Requirements、Architecture 和 Plan Freeze 后，
才能建立 `Implementation Scope X`。`X` 必须记录产品结果、用户产品目标已预先批准的阶段集合和 Slice 集合、非目标、
数据/设备/Git 边界、验收与退出条件，并给出可复核 Freeze reference。每个明确列入 C5 冻结 `X` 的阶段或 Slice 均已
受常设授权覆盖；阶段计划中的“下一阶段”本身不构成列入 `X` 的证据。

不存在 `TASK_INTENT = EXPLICIT_MODE_OVERRIDE` 时，C5 建立 `X` 会自动切换连续工作模式；
`FULL_DELIVERY_DELEGATION = STANDING_AUTHORIZATION` 此时才可对 `X` 内、已通过既定门禁的普通软件、Host、构建和
GitHub 动作生效。`X` 不覆盖任何项目硬门、三级 Freeze 或用户更严格限制。

## 角色与技术裁决边界

`USER_ROLE = PRODUCT_OWNER_AND_FINAL_ACCEPTOR`

用户只负责以非技术语言提出产品目标、场景、期望或不可接受结果，提供只有用户掌握的业务规则、账号、样例
或外部条件，并对最终可运行软件进行产品体验验收。用户不承担技术架构、数据库或 Schema、Migration、
并发模型、状态所有权、API、测试设计、Bug 根因、Slice、Git 策略或 A/B 分歧裁决。

除产品语义存在真实歧义外，Local Codex 不得把普通技术选择重新交给用户。需要用户决定的语义必须转成
产品语言，例如询问“删除后是否应保留历史以便恢复”，而非询问底层删除实现。

`CODEX_ROLE = DELIVERY_OWNER_AND_TECHNICAL_AUTHORITY`

Local Codex 在已批准范围内承担需求产品化、当前状态审计、阶段规划、A/B 技术方案、本地可实施性审核、
技术裁决、Requirements/Architecture/Plan Freeze、Slice、开发、调试、测试、Runtime/设备验证、独立计划和
代码审核、整改、GitHub、阶段验收、Release Gate 与最终软件交付责任。

对 `redroid_player`，上述责任明确覆盖 Android 播放器完整产品规划、Native/JNI/SMB 技术设计、播放队列和
时间线、文件/压缩/TXT 编辑能力、Host/Native/APK/设备测试编排、发布候选和最终交付。

Web 结论是技术意见，不可直接修改本地代码，也不替代当前源码、Git diff、测试、Runtime、数据库、设备或
冻结契约。Local Codex 以可复现证据输出下列之一：

```text
LOCAL_TECHNICAL_DECISION: IMPLEMENTABLE
LOCAL_TECHNICAL_DECISION: REVISE
LOCAL_TECHNICAL_DECISION: ARCHITECTURE_CONFLICT
LOCAL_TECHNICAL_DECISION: PLAN_CONFLICT
LOCAL_TECHNICAL_DECISION: EXTERNAL_BLOCKED
```

证据优先级依次为：当前可复现事实、已冻结需求与架构、当前测试与 Runtime、B 独立审核、A 设计建议、
历史计划。必要时还可输出 `【审核问题无效】`、`【架构冲突】`、`【计划冲突】`、`【外部条件阻断】`、
`【网页交接条件阻断】`、`【模型条件阻断】` 或 `【网页输出不完整】`；每项均须附复现证据。

## A/B Provider 路由与独立性

现行审核模型只有 A 主设计/主审核和 B 独立复审：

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

| Provider | 角色 | 责任 |
| --- | --- | --- |
| `LOCAL_CODEX_A` 或 `WEB_A` | A | 产品需求技术化、方案和计划主审、架构审查、阶段实现主审、阶段最终技术验收。 |
| `LOCAL_CODEX_B` 或 `WEB_B` | B | 独立反证 A 的结论、计划/代码/测试/Runtime/Finding/修复复核。 |
| `LOCAL_CODEX` | Orchestrator | 选择 Provider、综合 A/B 证据、最终技术裁决、Freeze、开发、测试、整改、GitHub、RC 和最终交付。 |

Provider 路由固定为：

- L1：`LOCAL_CODEX_A → LOCAL_CODEX_B`，B 使用独立上下文；`WEB_REVIEW_REQUIRED = FALSE`。
- L2：设计可使用 `WEB_A`，Slice 由 Local Codex 开发和测试，`LOCAL_CODEX_B` 审核每个 Slice；阶段完成时可由 Web A
  读取已 push 的 `GATED_CANDIDATE_SHA` 做一次阶段审核。不要求每个 Slice 调用网页。
- L3：默认 `WEB_A → LOCAL_CODEX_B`。仅当 Local B 无法建立独立上下文、A/B 严重冲突、Local B 缺少必要证据读取能力、
  高风险边界需要第二个外部上下文或用户明确要求时，将 B 升级为 `WEB_B`；不得因为 L3 自动增加 Web C。

当 `B_PROVIDER = LOCAL_CODEX_B` 时，必须满足：

```text
B_INDEPENDENCE = SEPARATE_CONTEXT_REQUIRED
B_MODE = READ_ONLY_REVIEW
B_MAY_MODIFY_CODE = FALSE
```

Local B 必须使用独立 Subagent、独立会话或新的审核上下文，重新读取范围、代码和测试，主动尝试推翻实现者结论，
输出文件、函数、触发条件和证据，并给出 `PASS`、`CHANGES_REQUIRED` 或 `BLOCKED`。审核期间不得同步修改代码，不能把
自测结果当作独立审核；无法满足独立性时切换为 `WEB_B`。

现行结论字段固定为：

```text
A_REVIEW: PASS | CHANGES_REQUIRED | BLOCKED
B_REVIEW: PASS | CHANGES_REQUIRED | BLOCKED
FINAL_TECHNICAL_DECISION: IMPLEMENT | REVISE | BLOCKED
A_STAGE_ACCEPTANCE: PASS | PASS_WITH_EXTERNAL_BLOCKERS | PASS_WITH_TECH_DEBT | FAIL
```

`WEB_A_DESIGN`、`WEB_B_DESIGN_REVIEW`、`WEB_B_CODE_REVIEW` 和 `WEB_B_FIX_REVIEW` 仅在对应 Web Provider 被选中时作为
细分证据字段；它们不能增加审核角色，`WEB_C_RELEASE_GATE` 不再是正式必需字段。历史文档中的 Web C 仅统一标为
`LEGACY_WEB_C_REFERENCE`，不得作为当前放行条件。

## Local B 审核快照与候选绑定

Local B 的开发中 dirty-diff 查看与用于交付放行的最终复审是两个不同状态。初步查看只能记录为：

```text
LOCAL_B_PRELIMINARY_REVIEW:
ADVISORY
status: PASS_WITHOUT_BINDING | CHANGES_REQUIRED | BLOCKED
```

`PASS_WITHOUT_BINDING` 只是建议，不得生成 `GATED_CANDIDATE_SHA`、授权 commit/push、进入 C11、RC 或关闭 Issue。
如果 `B_PROVIDER = LOCAL_CODEX_B`，任何将用于 commit、push、`GATED_CANDIDATE_SHA` 或发布候选的最终 B PASS，
都必须绑定一个不可变的 Git index tree。C3 的设计、计划或 Freeze 文档如果会被该 PASS 用于后续 commit/push，
同样适用本节；未暂存内容可以得到初步建议，但不能得到可提交的最终 PASS。

### 生成 Local B 最终审核快照

在最终 Local B 审核前，Orchestrator 必须按以下顺序完成实现和测试、明确本轮候选文件白名单、隔离用户 WIP，
然后只把候选文件暂存到 index；不得执行 `git add -A` 或 `git add .`，不得先 commit：

```text
1. 完成本轮实现和测试
2. 明确候选文件白名单
3. 使用独立 worktree 或其他安全边界隔离用户 WIP
4. git add -- <本轮候选文件清单>
5. 不执行 commit
6. 生成不可变候选快照
```

暂存后必须执行并保留结果：

```powershell
git diff --cached --check
git diff --cached --name-status
git diff --cached --stat
git diff --cached --binary
git write-tree
```

`git write-tree` 的结果记为 `REVIEWED_INDEX_TREE_SHA`。`reviewed_diff_sha256` 必须对完整
`git diff --cached --binary` 输出计算，不能只对摘要、文件名或工作树 diff 计算。脱敏快照和 patch 允许保存在
`.ai/handoffs/local-b-review/`；`.ai/` 不进入 Git，也不能替代正式项目状态或交付证据。

本节的 `base_sha` 是本次候选的当前 `HEAD`，不是更早的历史比较基线；生成快照时必须证明
`base_sha = expected_parent_sha = reviewed_base_sha = target_base_sha`，且 `target_branch = branch`。这表示候选只有
一次预期的 commit 父提交，不存在未被快照覆盖的 `base_sha → expected_parent_sha` 中间提交；无法证明时必须阻断。
`staged_files` 和 `staged_scope` 必须分别记录完整 `git diff --cached --name-status` 的文件集合和范围，
`staged_file_set_sha256` 必须对完整 `git diff --cached --name-status` 输出按 Git 路径顺序、统一为 UTF-8 LF、保留每条
记录和末尾换行后计算；最终必须证明
`reviewed_files = staged_files`、`reviewed_scope = staged_scope`。

五类记录中的身份字段必须逐项绑定到同一个快照；不能只依赖 `snapshot_id` 间接推断：

```text
for each record in {SNAPSHOT, ATTESTATION, COMMIT, REMOTE, CANDIDATE}:
  repository = snapshot.repository
  branch = snapshot.branch
  target_branch = snapshot.target_branch
  base_sha = snapshot.base_sha
  expected_parent_sha = snapshot.expected_parent_sha
  reviewed_base_sha = snapshot.reviewed_base_sha
  target_base_sha = snapshot.target_base_sha

snapshot.base_sha = snapshot.expected_parent_sha = snapshot.reviewed_base_sha = snapshot.target_base_sha
snapshot.target_branch = snapshot.branch
```

必须生成如下记录：

```text
LOCAL_B_REVIEW_SNAPSHOT

snapshot_id:
repository:
branch:
target_branch:
base_sha:
expected_parent_sha:
reviewed_base_sha:
target_base_sha:
implementer_context_id:
reviewer_context_id:
context_separation: PASS | BLOCKED
staged_files:
staged_scope:
staged_file_set_sha256:
reviewed_index_tree_sha:
reviewed_diff_sha256:
reviewed_files:
reviewed_scope:
required_tests:
test_evidence:
candidate_test_attestation_id:
created_at:
```

### 最终测试与候选 Tree 同一性

开发工作区测试只能反馈开发过程，不能直接授权最终 Local B PASS、commit、push 或生成候选 SHA：

```text
DEVELOPMENT_TEST_RESULT:
PASS | FAIL | BLOCKED
```

最终候选必须按不可变顺序闭环：

```text
实现和开发测试
→ 精确暂存候选文件
→ git write-tree
→ 在隔离清洁环境测试该 Tree
→ Local B 审核同一 Tree 和测试证据
→ commit
→ push
→ 核验远端 Tree
```

候选只能使用明确白名单暂存，禁止 `git add -A` 和 `git add .`：

```powershell
git add -- <候选文件清单>
git diff --cached --check
git diff --cached --name-status
git diff --cached --binary
git write-tree
```

`git write-tree` 的结果必须记录为 `reviewed_index_tree_sha`，并固定为 `REVIEWED_INDEX_TREE_SHA`。最终测试必须运行在临时 worktree、临时
commit 或其他等价的隔离清洁环境中，并证明测试源码完整来自该 `REVIEWED_INDEX_TREE_SHA`；不得从 dirty
工作区、未暂存差异、用户 WIP、旧 commit、旧 APK、旧日志或替代环境取代当前候选源码。测试前后都必须记录
tracked 文件是否干净；测试或生成器只要改变 tracked 文件，当前快照、测试证据和全部后续 binding 立即失效，必须
重新精确暂存、生成新 Tree、重新测试并重新 Local B 审核。

必须记录：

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

`tested_source_tree_sha` 必须由隔离测试环境实际读取，不能由文字声明代替。存在构建产物时，测试环境生成的
`tested_artifact_digest` 必须与候选交付的 `candidate_artifact_digest` 相等；没有构建产物时两者都记录
`NOT_APPLICABLE`。Runtime、数据库、APK、NAS 或设备不能在隔离环境完成时，必须另行记录
`source_tree_sha`、`artifact_digest`、`runtime_environment`、`database_or_schema_reference`、
`device_identity_or_evidence_level` 和 `result`；Mock、Host、旧 APK、旧日志或替代环境不得冒充当前候选的真实验收。

最终 Local B 必须审核同一份 `CANDIDATE_TEST_ATTESTATION`、`REVIEWED_INDEX_TREE_SHA`、完整 staged binary
diff、测试命令、环境、证据限制、Overlay 及适用的 Runtime/数据库/设备/产物证据。强制等式为：

```text
tested_source_tree_sha = reviewed_index_tree_sha = local_commit_tree_sha = upstream_tree_sha = remote_commit_tree_sha
tested_artifact_digest = candidate_artifact_digest
```

第二行仅在存在构建产物时适用；无产物时两字段必须均为 `NOT_APPLICABLE`。任一 Tree、产物摘要、测试结果、
隔离证明或字段缺失/不一致，必须输出：

```text
【候选测试同一性阻断】
```

不得进入 `B_REVIEW: PASS`、`GATED_CANDIDATE_SHA`、Web 审核、RC 或 Issue Close。只有以下条件全部成立，
才可进入 commit：

```text
CANDIDATE_TEST_ATTESTATION.status: PASS
CANDIDATE_TEST_ATTESTATION.tested_source_tree_sha = reviewed_index_tree_sha
LOCAL_B_REVIEW_ATTESTATION.status: PASS
LOCAL_B_COMMIT_BINDING.status: PASS
LOCAL_B_REMOTE_BINDING.status: PASS
LOCAL_B_CANDIDATE_BINDING.status: PASS
CANDIDATE_TEST_IDENTITY_GOVERNANCE: PASS
```

`CANDIDATE_TEST_IDENTITY_GOVERNANCE` 只有在上述最终测试同一性和四类 Local B binding 均为 `PASS` 时才能记录为 `PASS`。
只有 `CANDIDATE_TEST_IDENTITY_GOVERNANCE: PASS` 才能 commit、push、`B_REVIEW: PASS`、`GATED_CANDIDATE_SHA`、Web 审核、
RC 或 Issue Close。记录为 `CHANGES_REQUIRED` 或 `BLOCKED` 时必须输出 `【候选测试同一性阻断】`，并禁止上述动作。

每轮 C10 整改都必须重新测试、重新生成 `REVIEWED_INDEX_TREE_SHA`、重新生成
`CANDIDATE_TEST_ATTESTATION`、重新 Local B 审核并绑定最新 Fix SHA；旧测试、旧 Tree、旧产物摘要和旧
attestation 不得复用。Local B PASS、commit、push、网页审核和 RC 必须引用同一个 reviewed/tested/commit/remote
Tree 及其适用的产物摘要。

### Local B 最终复审与冻结

最终 Local B 必须使用独立上下文并保持以下不变量：

```text
B_PROVIDER = LOCAL_CODEX_B
B_INDEPENDENCE = SEPARATE_CONTEXT_REQUIRED
B_MODE = READ_ONLY_REVIEW
B_MAY_MODIFY_CODE = FALSE
```

Local B 必须重新读取 Freeze/Scope、`base_sha`、暂存文件清单、完整 `git diff --cached --binary`、
`REVIEWED_INDEX_TREE_SHA`、`CANDIDATE_TEST_ATTESTATION`、测试证据、项目 Overlay 以及适用的 Runtime/数据库/设备证据。Local B 不得修改工作区、
代码、index、暂存范围或 patch，不得创建 commit、push，也不得只复述实现者上下文；无法保持独立性时必须升级为
`WEB_B`，并改走 Web 远端交接硬门。

`reviewer_context_id` 必须与 `implementer_context_id` 都存在且不相等；只能在
`context_separation: PASS` 时接受最终 attestation。缺少任一 ID、两者相等或无法证明独立上下文时，Local B 必须
输出 `BLOCKED` 并升级为 `WEB_B` 或停止，不能自报 `SEPARATE_CONTEXT_REQUIRED` 后继续。

最终输出必须包含：

```text
LOCAL_B_REVIEW_ATTESTATION

status: PASS | CHANGES_REQUIRED | BLOCKED

snapshot_id:
repository:
branch:
base_sha:
expected_parent_sha:
reviewed_base_sha:
target_branch:
target_base_sha:
reviewed_index_tree_sha:
reviewed_diff_sha256:
reviewed_files:
reviewed_scope:
staged_files:
staged_scope:
staged_file_set_sha256:
candidate_test_attestation_status: PASS | FAIL | BLOCKED
tested_source_tree_sha:
tested_artifact_digest:
file_scope_binding_status: PASS | BLOCKED
implementer_context_id:
reviewer_context_id:
context_separation: PASS | BLOCKED
review_findings:
required_tests_checked:
evidence_limits:
reviewed_at:
```

只有 `CANDIDATE_TEST_ATTESTATION.status: PASS`、`CANDIDATE_TEST_ATTESTATION.tested_source_tree_sha = reviewed_index_tree_sha`、
`LOCAL_B_REVIEW_ATTESTATION.status: PASS`、`file_scope_binding_status: PASS` 且 `context_separation: PASS` 才能进入
commit。若为 `CHANGES_REQUIRED`，
必须取消当前最终快照，
完成整改和重测，重新精确暂存，生成新的 `snapshot_id`、reviewed tree 和 diff SHA，再由新的独立 Local B 上下文复审；
旧 PASS 不得复用。

从 attestation PASS 到候选绑定完成，唯一允许的状态转移是创建一个 parent 为 `expected_parent_sha`、tree 为 reviewed
tree 的预期单次 commit；该 commit 的创建由 `LOCAL_B_COMMIT_BINDING` 检查，不视为额外变更。除此之外，任何
`repository`、`branch`、`base_sha`、`expected_parent_sha`、Freeze/Scope、
`required_tests`、`test_evidence`、`reviewed_files`、`reviewed_scope`、`reviewed_diff_sha256`、
`REVIEWED_INDEX_TREE_SHA`、`staged_file_set_sha256`、implementer/reviewer context ID、候选工作树、index、staged file set、
commit 或目标分支变化，都会使当前 attestation 和全部
后续 binding 失效；这里的 commit 变化包括 amend、rebase、cherry-pick、merge、额外 commit、父提交变化或非预期
hook/生成器 tree 变化。必须重新生成快照并由独立 Local B 复审，不能只更新记录中的 SHA。

通过后立即记录：

```text
LOCAL_B_REVIEW_STATE = FROZEN_FOR_COMMIT
```

在 commit 完成前，候选工作区文件、index、暂存文件集合都不得变化，不得运行会重写候选文件的格式化器或生成器，
不得 amend 其他提交，也不得把用户 WIP 加入 index。commit 前必须再次执行：

```powershell
git write-tree
git diff --cached --check
git diff --cached --name-status
```

当前 index tree 必须等于 `LOCAL_B_REVIEW_ATTESTATION.reviewed_index_tree_sha`；否则立即记录
`LOCAL_B_REVIEW_ATTESTATION = INVALIDATED`，重新进行 Local B 最终复审。

### commit tree 与远端 tree 绑定

只有 index tree 相等时才允许 commit。commit 后必须执行：

```powershell
git rev-parse HEAD
git rev-parse "HEAD^"
git rev-parse "HEAD^{tree}"
```

并满足：

```text
HEAD^ = LOCAL_B_REVIEW_SNAPSHOT.expected_parent_sha
HEAD^{tree} = LOCAL_B_REVIEW_ATTESTATION.reviewed_index_tree_sha
LOCAL_B_REVIEW_SNAPSHOT.base_sha = LOCAL_B_REVIEW_SNAPSHOT.expected_parent_sha
LOCAL_B_REVIEW_ATTESTATION.reviewed_base_sha = LOCAL_B_REVIEW_SNAPSHOT.expected_parent_sha
LOCAL_B_REVIEW_SNAPSHOT.target_base_sha = LOCAL_B_REVIEW_SNAPSHOT.expected_parent_sha
LOCAL_B_REVIEW_SNAPSHOT.target_branch = LOCAL_B_REVIEW_SNAPSHOT.branch
commit_parent_sha = `HEAD^` = expected_parent_sha
commit_tree_sha = `HEAD^{tree}` = reviewed_tree_sha = reviewed_index_tree_sha
reviewed_tree_sha = reviewed_index_tree_sha = `REVIEWED_INDEX_TREE_SHA`
```

记录：

```text
LOCAL_B_COMMIT_BINDING

status: PASS | MISMATCH | BLOCKED
snapshot_id:
repository:
branch:
base_sha:
expected_parent_sha:
reviewed_base_sha:
target_branch:
target_base_sha:
reviewed_index_tree_sha:
reviewed_tree_sha:
reviewed_diff_sha256:
reviewed_files:
reviewed_scope:
staged_files:
staged_scope:
staged_file_set_sha256:
file_scope_binding_status: PASS | MISMATCH | BLOCKED
implementer_context_id:
reviewer_context_id:
context_separation: PASS | BLOCKED
required_tests:
test_evidence:
commit_sha:
commit_parent_sha:
commit_tree_sha:
bound_at:
```

任一 SHA 不一致时，`LOCAL_B_COMMIT_BINDING.status: MISMATCH`，不得 push 或把该 commit 作为候选。若 hook、格式化器、
生成器或其他工具改变 commit tree，不能由 Orchestrator 解释为等价，必须重新生成快照并重新 Local B 复审。

commit binding PASS 后才允许 push。push 后必须执行：

```powershell
git fetch origin
git rev-parse HEAD
git rev-parse '@{u}'
git rev-parse "HEAD^{tree}"
git rev-parse "@{u}^{tree}"
git ls-remote --heads origin <当前分支>
```

还必须通过 GitHub API 或 `gh` 读取远端 commit/tree。记录：

```text
LOCAL_B_REMOTE_BINDING

status: PASS | MISMATCH | BLOCKED
snapshot_id:
repository:
branch:
base_sha:
expected_parent_sha:
reviewed_base_sha:
target_branch:
target_base_sha:
reviewed_index_tree_sha:
reviewed_tree_sha:
reviewed_diff_sha256:
reviewed_files:
reviewed_scope:
staged_files:
staged_scope:
staged_file_set_sha256:
file_scope_binding_status: PASS | MISMATCH | BLOCKED
implementer_context_id:
reviewer_context_id:
context_separation: PASS | BLOCKED
required_tests:
test_evidence:
commit_sha:
local_commit_tree_sha:
upstream_ref:
upstream_sha:
upstream_tree_sha:
remote_branch_sha:
remote_commit_tree_sha:
verified_at:
```

只有以下等式全部成立才是 `LOCAL_B_REMOTE_BINDING.status: PASS`：

```text
commit_sha = upstream_sha = remote_branch_sha
reviewed_tree_sha = local_commit_tree_sha = upstream_tree_sha = remote_commit_tree_sha
upstream_ref = target_branch
```

`remote_branch_sha` 必须是 `target_branch` 的 `git ls-remote` 结果，且远端 commit/tree 读取必须明确记录同一
`target_branch`；不得只记录一个未命名的远端 SHA。

否则必须输出 `【Local B 候选同一性阻断】`，不得进入 C11、RC、Web A、Web B 或 Issue Close。

### C9 Local B 候选身份绑定

C9 的 Local B 路径不再对相同内容执行第二次完整审核，而是在最终复审、commit tree 和远端 tree 已绑定后记录；
以下身份、树、diff 和文件字段都必须在候选记录中保持与快照或相应 binding 相等：
`repository`、`branch`、`target_branch`、`base_sha`、`expected_parent_sha`、`reviewed_base_sha`、
`target_base_sha`、`reviewed_index_tree_sha`、`reviewed_diff_sha256`、`reviewed_files`、`staged_files`、
`reviewed_scope`、`staged_scope` 和 `staged_file_set_sha256`。

```text
LOCAL_B_CANDIDATE_BINDING

status: PASS | MISMATCH | BLOCKED
snapshot_id:
repository:
branch:
base_sha:
expected_parent_sha:
reviewed_base_sha:
target_branch:
target_base_sha:
reviewed_index_tree_sha:
review_attestation_status:
reviewed_tree_sha:
reviewed_diff_sha256:
reviewed_files:
staged_files:
reviewed_scope:
staged_scope:
staged_file_set_sha256:
candidate_test_attestation_status: PASS | FAIL | BLOCKED
tested_source_tree_sha:
tested_artifact_digest:
file_scope_binding_status: PASS | MISMATCH | BLOCKED
implementer_context_id:
reviewer_context_id:
context_separation: PASS | BLOCKED
required_tests:
test_evidence:
commit_binding_status:
commit_sha:
commit_parent_sha:
commit_tree_sha:
local_commit_tree_sha:
remote_binding_status:
upstream_ref:
upstream_sha:
upstream_tree_sha:
remote_branch_sha:
remote_commit_tree_sha:
review_sha:
review_sha_tree:
verified_at:
```

候选记录必须直接闭合 commit、tracking ref、远端分支和 Review SHA，而不能只依赖状态字段：

```text
commit_parent_sha = `HEAD^` = expected_parent_sha
commit_tree_sha = `HEAD^{tree}` = review_sha_tree = reviewed_tree_sha = reviewed_index_tree_sha
reviewed_tree_sha = local_commit_tree_sha = upstream_tree_sha = remote_commit_tree_sha
review_sha_tree = local_commit_tree_sha = upstream_tree_sha = remote_commit_tree_sha
review_sha = commit_sha = upstream_sha = remote_branch_sha
upstream_ref = target_branch
```

只有最终测试同一性和以下四类 Local B binding 全部为 `PASS`，才允许产生当前候选：

```text
CANDIDATE_TEST_ATTESTATION.status: PASS
CANDIDATE_TEST_ATTESTATION.tested_source_tree_sha = reviewed_index_tree_sha
LOCAL_B_REVIEW_ATTESTATION.status: PASS
LOCAL_B_COMMIT_BINDING.status: PASS
LOCAL_B_REMOTE_BINDING.status: PASS
LOCAL_B_CANDIDATE_BINDING.status: PASS
```

此时才可输出：

```text
B_REVIEW: PASS
GATED_CANDIDATE_SHA = Review SHA
GATED_REVIEW_TYPE = CODE_REVIEW
Fix SHA = NOT_APPLICABLE
```

该绑定证明最终测试源码、Local B 审核内容等于 commit 内容，等于 push 后 GitHub 可读取的内容；它不是第二次完整内容审核。
每轮整改都必须执行“整改 → 测试 → 精确暂存 → 新 reviewed tree → 隔离测试 → 新
`CANDIDATE_TEST_ATTESTATION` → 新的 Local B 独立复审 → commit/tree 绑定 → push/remote-tree 绑定”。旧
Review SHA、旧测试 Tree 和旧 attestation 不得用于新的 Fix SHA；只有当前 Fix 通过全部绑定后，才更新：

```text
GATED_CANDIDATE_SHA = 最新 Fix SHA
GATED_REVIEW_TYPE = FIX_REVIEW
```

如果 `A_PROVIDER = WEB_A` 或 `B_PROVIDER = WEB_B`，仍必须先 commit/push；网页只读取远端 SHA，Local B 快照不能
替代 `WEB_REMOTE_HANDOFF_GATE`、`WEB_REMOTE_VISIBILITY` 或 `REMOTE_INPUT_IDENTITY`。如果 index 已有用户 staged WIP、
候选与用户 WIP 混合、存在并行 Slice，或无法证明 `reviewed_files` 等于暂存范围，必须使用独立 worktree；不得 reset、
unstage、stash、删除或提交用户 WIP。

## 项目级常设完整交付政策

`redroid_player` 不是 STM32 项目，适用：

```text
PROJECT_DELIVERY_POLICY = CODEX_FULL_DELIVERY
USER_ROLE = PRODUCT_OWNER_AND_FINAL_ACCEPTOR
CODEX_ROLE = DELIVERY_OWNER_AND_TECHNICAL_AUTHORITY
FULL_DELIVERY_DELEGATION = STANDING_AUTHORIZATION
```

产品目标、用户场景、期望或不可接受结果先形成 `TASK_INTENT = PRODUCT_DELIVERY` 与产品意图信封 `P`，再经 A/B
设计和本地裁决，在 C5 Freeze 后建立范围 `X`。这使 Local Codex 可以完成 A/B 设计与审核、Freeze、Slice、
开发、调试、测试、整改、Issue、分支、PR、Review 闭环与最终软件交付，而不要求用户逐项批准普通数据库或 Schema、
并发模型、测试方法、Bug 修复方式、Slice 顺序或正常 GitHub 操作；真实产品语义歧义仍必须使用产品语言询问。

常设授权只在 C5 已建立的连续工作模式、范围 `X`、当前动作属于 `X` 且全部既定门禁通过时，授予普通软件、Host、
构建和正常 GitHub 操作权限。它不适用于 `P`，不会放宽审核或治理任务，也不允许把未冻结计划、网页意见或历史证据
当作范围授权。

常设授权不覆盖超出产品目标的新用户功能、新且未 Freeze 的三级风险、冻结契约变更、密码/2FA/CAPTCHA、新增付费、
不可逆真实数据删除、高风险生产写操作、force push、history rewrite、自动 merge、绕过 branch protection、
跳过 required checks 或用户最终产品验收。对本项目还不覆盖 `192.168.192.159:5555` 的任何写操作、未经任务授权的
5556 操作、真实 NAS/SMB 写入、用户媒体删除、清除既有 SMB 配置、真机人工触控验收及第三方 Native 仓
`libmpv`/`libsmb2`/`mpvKt` 修改。用户提出的更严格限制始终优先。

## 工作模式

### 审核后提交模式（默认）

默认模式使用完整工程内环，但在人工审核前停止：

```text
① 锁定基线 / 清理工作区
② 制定实施计划
③ 独立对抗审核计划
④ TDD 开发
⑤ 测试
⑥ 独立代码对抗审核
⑦ 整改、重测、文档同步、本地验收
→ 完成报告
→ 停止等待用户审核
```

默认不执行 `commit` 或 `push`。只有用户在本任务中明确批准后，才可执行：

```text
⑧ commit → push GitHub
```

### 连续工作模式

对 `TASK_INTENT = PRODUCT_DELIVERY`，连续模式无需用户另行启用，只在 C5 Freeze 建立范围 `X` 后自动生效。
它必须完整保留外环 1→5 与每个属于范围 `X` 的切片的内环①→⑧；不得压缩为“开发 → 测试 → 提交”，也不得降低
任何工程门禁。C0～C4 的 `P` 不是连续工作模式，也不授予实现、Issue 或 Git 权限。

连续模式仅取消范围 `X` 内切片和阶段之间的等待用户确认停点。完成一个切片后，只能进入下一明确列入当前冻结 `X` 的
切片，并重新执行内环①→⑧；不得把范围外内容或新需求伪装成范围内续行。

#### 批准范围 X 与完整交付委托

批准范围 `X` 必须明确产品结果、用户产品目标已预先批准的阶段与 Slice 集合、非目标、数据/设备/Git 边界、验收标准
和退出条件。Local Codex 根据用户产品目标拟定范围 `X`，并在 Scope/Architecture/Plan Freeze 后记录其引用。凡明确
列入该冻结集合的阶段均由常设授权覆盖，不需逐阶段再次征求用户许可；阶段计划中的“下一阶段”本身不证明该阶段仍在
范围 `X` 内。

`FULL_DELIVERY_DELEGATION = STANDING_AUTHORIZATION` 不是第四种工作模式。连续模式与范围 `X` 的 Freeze 同时成立
后，Local Codex 可在范围内自行决定普通技术架构与实施、Slice 顺序、Bug 修复、测试、普通重构、兼容与回滚、
Issue 拆分、分支/PR、commit/push，及按风险决定是否调用 Web A 或升级为 Web B；它不得扩大范围 `X`、越过三级
Freeze、独立审核、测试、证据、项目 Overlay 或本文件的停止规则。

#### 外环 1：审核现状

- 锁定 Git 基线，分类脏工作区。
- 读取项目状态、需求、架构和计划。
- 审核代码与文档漂移，识别 Bug、阻断和当前批准阶段。
- 必要时使用独立只读 Agent，输出当前阶段真实状态。

#### 外环 2：阶段计划与事实对齐

- 对齐正式需求、架构、计划和状态。
- 明确当前**已批准**阶段、切片集合和退出条件。
- 明确真机、Native、SMB、播放和时间线门禁。
- 三级风险时先完成方案冻结。

不得因为文档提到下一阶段就视为已批准。

#### 外环 3：当前批准阶段循环

每一个已批准切片都必须完整执行：

| 步骤 | 要求 |
| --- | --- |
| ① 锁定切片基线 | 分类脏工作树，记录基线、非目标和当前风险。 |
| ② 编写切片计划 | 写明范围、非目标、架构约束、验收标准、必需测试、真机/Runtime 门禁和回滚边界。 |
| ③ 独立对抗审核计划 | 尝试推翻方案；检查复用、过度设计、状态所有权、并发、安全和测试盲区。三级风险未冻结不得继续。 |
| ④ TDD 开发 | `RED → 最小实现 → GREEN`；共享核心文件不得并行修改。 |
| ⑤ 测试 | 先定向测试，再按影响面执行必要全量、Native、Runtime 和设备验证。 |
| ⑥ 独立代码对抗审核 | 发现问题即回到整改和重测；不得以开发者口头结论替代独立审核。 |
| ⑦ 整改、重测、真实文档同步 | 未提交内容不得写成已交付；历史证据不得升级为当前 PASS。 |
| ⑧ 本地验收与 Git | 完成白名单、`git diff --check`、验证和本地验收后，才按逐项授权或范围 `X` 内已启用的完整交付委托执行 `commit → push GitHub`。 |

当前阶段退出条件未满足时，继续外环 3 的下一已批准切片；退出条件满足后进入外环 4。

#### 外环 4：阶段切换门

当前阶段完成后必须按下列门执行：

```text
当前阶段完成
↓
下一阶段是否明确列入当前冻结的 X？
├─ 是
│  → 确认 Freeze reference 未变化
│  → 重新核验风险、计划、必需测试与项目硬门
│  → 若没有硬停条件，进入下一范围内阶段的外环 3；不得逐阶段询问用户
└─ 否
   → 这是范围 X 外的新产品范围
   → 停止
   → 建立新的 Product Intent Envelope P
```

新三级风险、冻结契约变化或其他硬停条件仍按其专属门禁停止；范围 `X` 中预先明确列入的阶段或 Slice 可以连续推进，
不得因此自动进入范围外阶段。

#### 外环 5：批准范围总验收

全部已批准阶段和切片完成后，执行：

- 多维独立审核与全量回归。
- 按影响面执行 Native、Host、必要 APK 构建、5556 真机和 SMB/播放/时间线门禁。
- 核对文档与 Git 一致性，并复核外部阻断。
- 完成最终阶段验收。

外环 5 完成后必须停止；不得自动生成或进入未批准的新阶段。

### 只读模式

允许：

- 外环 1、阶段分析、计划审核、架构审核和代码审核。
- Finding 验证，以及 Runtime/证据只读检查。

禁止：

- ④业务开发和⑧ `commit`/`push`。
- 改变真实设备状态或修改真实 SMB 数据。

## 流程 A、B、C 的层次

### 流程 A：审核和整改现有问题

流程 A 用于候选 Finding 的独立审核、Local 只读验证、证据综合、Finding Freeze、根因拆分、整改、复审和
最终关闭。它的正式生命周期见“正式审核与 GitHub Issue 生命周期”。候选 Finding 不是 Issue，更不是
已批准开发范围。

### 流程 B：规划和开发已批准阶段

流程 B 使用连续工作模式的外环 1→5 与每个获批 Slice 的内环①→⑧。它只处理已冻结且属于范围 `X` 的阶段；
每个 Slice 仍要完成独立计划审核、开发、测试、独立代码审核、整改和本地验收。

### 流程 C：Codex 主导的 A/B 双审与完整交付

流程 C 是 A/B 的上层编排器，不是第四种工作模式，也不授予绕过风险、Freeze、测试、证据或安全门的权限。
它在 C0～C4 处理产品发现和技术设计，在 C5 后对已冻结范围 `X` 的完整软件交付负责：

```text
C0  用户需求接入（产品语言，建立 Product Intent Envelope P）
→ C1  Codex 建立真实项目基线
→ C2  A 主设计（`LOCAL_CODEX_A` 或需要时 `WEB_A`）
→ C3  B 独立复审（默认 `LOCAL_CODEX_B`，需要时 `WEB_B`）
→ C4  Codex 本地可实施性审核与技术裁决
→ C5  Requirements / Architecture / Plan Freeze，建立范围 X 并自动切换连续模式
→ C6  GitHub Issue / Slice 建立
→ C7  Codex 本地开发、测试、独立审核和整改
→ C8  最终 B 复审（Local B 绑定 staged tree；Web B 准备远端交接）
→ C9  commit → push → 候选绑定（Local B 身份绑定；Web B 审核已 push 的 Review SHA）
   ├─ PASS → C11 A 阶段验收（需要阶段外部验收时调用 Web A）
   ├─ CHANGES_REQUIRED → C10 Codex 验证 Finding、整改、重测、push，产生 Fix SHA
   │                    → B Fix Review（Local B 或 Web B，绑定当前 Fix SHA）
   │                    ├─ PASS → C11 A 阶段验收
   │                    ├─ CONDITIONAL_PASS → 留在 C10，逐条满足条件并重新审核当前 Fix SHA
   │                    ├─ FAIL → 留在 C10
   │                    └─ BLOCKED → 停止
   └─ BLOCKED → 停止
C11 → C12（必要时）A/B Release Readiness 与 Local Codex 最终技术裁决
    → C12.5 Pre-Integration Gate（只检查 merge readiness，不 merge 稳定分支）
    → C13 Release Candidate / 可运行产品交付
    → C14 用户最终产品验收
    → C15 Final Integration Gate → merge / tag / release / Issue Close
```

审核后提交模式在 C7 完成报告后停止，只有用户随后明确批准才进入 C8。`P` 仅可推进 C1～C4；只有选定 Web Provider
且通过 Preflight 时，C2/C3 才自动发送网页 Prompt。C6 及之后的实现、Git 或网页动作必须已有 `X`、常设授权、Freeze
和适用的 Preflight。
连续模式仅可在范围 `X` 内由常设授权推进 C8；C8 的 GitHub 操作仍必须完成所有既定门禁。C5 缺失、C4 为
`REVISE`/冲突/外部阻断，C9 未形成完整 `B_REVIEW`，或 C10 的 Fix Review 未输出当前 Fix SHA 的 `PASS` 时，
不得进入后续验收、Integration、merge 或关闭。

`Review SHA` 是最终 B 复审通过后提交并推送、供需要的 Web B 或阶段验收读取的主仓 SHA。Local B 可以在开发期间审核
dirty diff，但那只能是 `LOCAL_B_PRELIMINARY_REVIEW: ADVISORY`，不产生可提交的 PASS；最终 Local B PASS 必须在
commit 前绑定 staged index tree，commit/push 后再完成候选身份绑定。`Fix SHA` 仅能是针对
`B_REVIEW: CHANGES_REQUIRED` 产生、重测并通过新的快照、commit tree 和远端 tree 绑定后的后继 SHA。Web B 只能审核
`Baseline SHA → Review SHA` 或 `Review SHA → Fix SHA`，首次实现 SHA 不得称为 Fix SHA，旧 SHA 的审核结论不得复用到
新提交。只有绑定完成的 B `PASS` 可进入 C11，`CHANGES_REQUIRED` 时才进入 C10，`BLOCKED` 时停止。

### GATED_CANDIDATE_SHA

`GATED_CANDIDATE_SHA` 是 C11、C12、C12.5、C13、C14 和 C15 共同绑定的唯一候选 SHA。它必须绑定当前 `B_REVIEW: PASS`
以及通过隔离环境验证的 `CANDIDATE_TEST_ATTESTATION`；Local B 只有在最终测试同一性成立且
`LOCAL_B_REVIEW_ATTESTATION`、`LOCAL_B_COMMIT_BINDING`、`LOCAL_B_REMOTE_BINDING` 和
`LOCAL_B_CANDIDATE_BINDING` 全部为 `PASS` 后才能绑定新 SHA；Web B 的通过则绑定已 push 且通过远端交接硬门的
Review/Fix SHA：

```text
C9 B_REVIEW: PASS
  GATED_CANDIDATE_SHA = Review SHA
  GATED_REVIEW_TYPE = CODE_REVIEW
  Fix SHA = NOT_APPLICABLE

C10 B_REVIEW: PASS（Fix Review）
  GATED_CANDIDATE_SHA = 最新 Fix SHA
  GATED_REVIEW_TYPE = FIX_REVIEW
```

`CANDIDATE_TEST_ATTESTATION` 为 FAIL/BLOCKED、Tree 或产物摘要不一致、`CONDITIONAL_PASS`、`FAIL` 或 `BLOCKED`
均不能更新 `GATED_CANDIDATE_SHA`，也不能进入 C11。不得伪造 Fix SHA，
不得让 C11、RC、用户验收或最终集成引用旧 Review/Fix SHA。

`WEB_B_FIX_REVIEW: CONDITIONAL_PASS`（仅在 B Provider 为 Web B 时使用）不等于通过。C10 必须逐条满足全部条件、补齐
相应证据并在当前 `Fix SHA` 上重新复审；只有 B 重新输出 `B_REVIEW: PASS` 才能进入 C11。`FAIL` 同样留在 C10，
`BLOCKED` 必须停止。Local Codex 不得自行把 `CONDITIONAL_PASS` 升级为 `PASS`。

C11 的 `A_STAGE_ACCEPTANCE` 是范围 `X` 的阶段最终技术验收，不是用户产品验收；仅在阶段边界、L2/L3、正式 RC、用户明确
要求或 Local B 要求外部主审时调用 Web A。C11 后任何代码、配置、依赖或构建变化都会使该结论失效，必须先重新执行
适用的 B Review，再重新取得当前有效的 A 阶段验收；不得使用 `LEGACY_WEB_C_REFERENCE` 作为放行条件。

## Web A/B 远端交接硬门

正式 Web A 或 Web B 节点的输入只能来自 GitHub 远端可读取内容和当前 Prompt，不能把 Local Codex 工作树或完成报告
当作网页审核证据。三份治理文档统一采用以下不变量：

```text
WEB_REVIEW_SOURCE = GITHUB_REMOTE_ONLY
NO_REMOTE_HANDOFF_SHA = NO_WEB_CHAT
NO_UNPUSHED_RELEVANT_DIFF = TRUE
WEB_HANDOFF_REQUIRES_REMOTE_VISIBILITY = TRUE
```

### WEB_REMOTE_HANDOFF_GATE

每个正式网页节点进入正式 Project/Chat 前，必须生成脱敏的 `WEB_REMOTE_HANDOFF_GATE` 记录：

```text
WEB_REMOTE_HANDOFF_GATE:
Repository:
Branch:
Upstream Ref:
Baseline SHA:
WEB_HANDOFF_SHA:
WEB_HANDOFF_TREE_SHA:
Compare Base SHA:
HANDOFF_RELEVANT_DIFF: YES | NO
Handoff Scope:
Handoff Files:
Artifact Digests:
Required Tests:
Local Review Result:
Commit Status:
Push Status:
Remote Visibility:
GitHub Readability:
Created At:
WEB_HANDOFF_STATUS: READY | NO_CHANGES_REUSE_REMOTE | COMMIT_REQUIRED | PUSH_REQUIRED | REMOTE_PENDING | BLOCKED
```

`Handoff Scope` 只能包含本次网页需要审核的内容；不得包含用户无关 WIP、未完成 Slice、范围外重构、Secret、缓存、
`.ai/`、临时日志或未批准的状态修改。交接工作树必须满足 `HANDOFF_SCOPE_CLEAN = TRUE`；其他工作树可以保留用户 WIP，
但不得被交接工作树暂存或提交。

`HANDOFF_RELEVANT_DIFF = YES` 时，顺序固定为：

```text
本地实现或文档修改
→ 本地验证
→ Local 独立计划/代码审核
→ 精确暂存
→ commit
→ push
→ fetch
→ 远端 commit/tree/branch 核验
→ GitHub 可见性探测
→ 打开正式网页 Chat
```

验证失败、独立审核未通过、commit 失败或 push 失败时，不得为了调用网页而提交。只允许显式暂存交接文件，例如
`git add -- <本次明确文件列表>`；禁止 `git add -A` 和 `git add .`。commit 必须语义明确、使用中文，不能把多个
独立阶段或根因混入一个 handoff commit。

`HANDOFF_RELEVANT_DIFF = NO` 时，当前相关输入已经存在于 tracking upstream：不创建空 commit、不改写提交历史，
直接使用当前 upstream SHA 作为 `WEB_HANDOFF_SHA`，但仍须核验远端 SHA、tree、branch 和 GitHub 可见性。不得为了
“每次聊天都有新 SHA”、重新询问同一 SHA、补同一 Chat 的缺失字段或重读旧输出而创建空提交。

只有 `WEB_HANDOFF_STATUS = READY` 或 `NO_CHANGES_REUSE_REMOTE` 可以进入正式网页；`COMMIT_REQUIRED`、`PUSH_REQUIRED`、
`REMOTE_PENDING` 和 `BLOCKED` 都必须停在本地。

### Push 后远端同一性与 GitHub 可见性

push 后必须重新执行 `git fetch origin`，读取 local HEAD、tracking upstream、`HEAD^{tree}` 和
`git ls-remote --heads origin <当前分支>`，并证明：

```text
local HEAD = upstream SHA
upstream SHA = WEB_HANDOFF_SHA
remote branch SHA = WEB_HANDOFF_SHA
WEB_HANDOFF_TREE_SHA = WEB_HANDOFF_SHA^{tree}
```

若 `gh` 或 GitHub API 可用，还必须读取 Repository、Branch、`WEB_HANDOFF_SHA`、commit message 和 changed files。
push 失败、远端非快进或任一 SHA/tree 不一致时输出 `【推送阻断】` 或 `【远端同一性阻断】`，不得打开正式网页。

push 成功不等于网页已经能读取提交。正式 Prompt 前必须记录：

```text
WEB_REMOTE_VISIBILITY: PASS | PENDING | BLOCKED
```

`PASS` 要求 GitHub 能解析精确 SHA，普通 Chat 的 GitHub 读取能力可用，当前 Project 对目标仓库有读取权限，网页能
读取目标分支和交接文件且没有引用旧 SHA。`PENDING` 只允许有界等待并重新探测，最多自动重试两次；禁止切换 Work、
Deep Research、旧 SHA、把本地 diff 粘贴成远端审核或无限等待。两次探测仍失败、账号/Project/权限错误、只能读取旧
版本或 Connector 不可用时输出 `【GitHub读取阻断】`。

### REMOTE_INPUT_IDENTITY_CHECK

每个正式网页 Prompt 的第一阶段都必须先要求 Web A 或 Web B 输出：

```text
REMOTE_INPUT_IDENTITY:
PASS | BLOCKED | MISMATCH

Repository:
Branch:
Requested SHA:
Observed SHA:
Tree SHA:
Compare Base:
Files Read:
GitHub Source:
```

只有 Repository、Branch 完全一致，`Observed SHA = WEB_HANDOFF_SHA`，能够读取本次 `Handoff Files`，且没有依据 Prompt
摘要猜测源码时，才是 `REMOTE_INPUT_IDENTITY: PASS`。`BLOCKED` 或 `MISMATCH` 不得继续审核，也不得用旧 SHA 或本地
完成报告补齐身份。

### 各流程节点的远端绑定

- **C2 Web A**：使用 `P_HANDOFF_SHA = WEB_HANDOFF_SHA`。如果 P、需求或状态只存在于 Prompt 且仓库没有相关修改，
  直接复用 upstream SHA，不创建空 commit；Local Codex 新增正式 P/设计输入时，只能先进行 docs-only 的
  `P_REMOTE_HANDOFF_COMMIT`、push 和远端核验。该提交不建立 `X`、Freeze 或实现授权。
- **C3 B 复审**：默认由 `LOCAL_CODEX_B` 在独立上下文工作。未暂存设计可以得到
  `LOCAL_B_PRELIMINARY_REVIEW: ADVISORY`，但若该结论要用于后续 commit/push，最终 PASS 必须绑定明确暂存范围的
  `LOCAL_B_REVIEW_SNAPSHOT` 和 `REVIEWED_INDEX_TREE_SHA`；若 B Provider 为 `WEB_B`，则设计输入必须先完成 Local
  可实施性初检、commit、push，生成 `DESIGN_REVIEW_HANDOFF_SHA`，Web B 只能审核远端可读取的设计候选。
- **C9 B Code Review**：`LOCAL_CODEX_B` 的最终 PASS 必须先审核绑定 reviewed index tree 的
  `CANDIDATE_TEST_ATTESTATION`，再在 commit 前审核不可变 staged index tree，并在 commit/push 后完成
  `LOCAL_B_COMMIT_BINDING`、`LOCAL_B_REMOTE_BINDING` 和 `LOCAL_B_CANDIDATE_BINDING`；C9 Local B 只做候选身份绑定，
  不重复完整内容审核。`WEB_B` 必须在代码、测试、必要文档和状态证据经 Local 独立审核、commit、push 后，通过
  `WEB_REMOTE_HANDOFF_GATE` 审核 `Baseline SHA → Review SHA`。
- **C10 B Fix Review**：每轮整改必须重新生成 `REVIEWED_INDEX_TREE_SHA`、隔离测试证据和新的
  `CANDIDATE_TEST_ATTESTATION`，重测、明确 Fix 文件、重新暂存并生成新的 Local B 快照和独立复审；Local B 必须
  重新完成 commit/tree/remote binding，Web B 必须 commit、push，在对应 Project 新建 Chat，并只能审核
  `Review SHA → 最新 Fix SHA`，不得复用旧 SHA 结论。
- **C11 A Stage Acceptance**：仅在阶段边界、L2/L3、正式 RC、用户明确要求或 Local B 要求外部主审时调用 Web A。当前
  候选必须已有 `B_REVIEW: PASS`、`CANDIDATE_TEST_ATTESTATION: PASS`，所有相关修改已包含在已 push 的
  `GATED_CANDIDATE_SHA`，且 Web A 只能读取同一 reviewed/tested/commit/remote Tree 及适用产物摘要；交接工作树没有相关
  未提交差异。C9/C10 通过后若任何相关文件变化，B 结论和 `GATED_CANDIDATE_SHA` 同时失效，必须重新审核。
- **C12 A/B Release Readiness**：正式 RC 或发布边界可再次调用 Web A；该意见必须绑定当前已 push 的
  `GATED_CANDIDATE_SHA`、`CANDIDATE_TEST_ATTESTATION`、RC identity、artifact digest 和 release evidence，且测试源码、
  候选 Tree 与远端 Tree 必须相同。不增加第三个 Release Gate；输入发生仓库修改时，必须先 commit、push，并重新执行适用的
  B/A 失效检查。

以下事件会立即使当前网页结论失效：相关文件修改、新 commit、amend、rebase、cherry-pick、merge、目标分支漂移、
artifact digest 变化、测试证据对应 SHA 变化、P/X/Freeze 变化或 Review/Fix SHA 变化。失效后必须重新本地验证、
commit、push、远端核验、GitHub 可见性探测，并在对应 Project 新建 Chat。只有补全同一 SHA 的缺失字段、回复截断、
同一 SHA 的一次澄清且没有仓库修改时，才可继续同一 Chat。

### 网页输出观察时间合同

正式 Prompt 进入 `SENT_CONFIRMED` 后，网页输出必须使用以下观察时限：

```text
WEB_OUTPUT_TIMEOUT = 30_MINUTES
OUTPUT_OBSERVATION_START = SENT_CONFIRMED
OUTPUT_OBSERVATION_BUDGET = 30_MINUTES
OUTPUT_TIMEOUT_BEFORE_30_MINUTES = FORBIDDEN
```

Local Codex 必须持续执行完成检测；如果输出提前满足全部完成条件，可以提前进入裁决。未达到
`SENT_CONFIRMED + 30_MINUTES` 时，不得输出 `【网页输出不完整】`、触发超时恢复或把慢输出当作失败。达到 30 分钟仍未
完成时，才允许按浏览器中继合同请求一次同 Chat 补全，并最多自动恢复两次；恢复仍不完整才输出该阻断码。

该 30 分钟预算只约束网页回复输出，不改变 `WEB_REMOTE_VISIBILITY` 的最多两次探测、`SEND_UNKNOWN` 对账、Prompt
防重复、模型/Project 隔离或最终集成门。

## A/B 双审与网页交接

现行审核模型只有 A 主设计/主审核和 B 独立复审；网页只提供技术意见，不能直接写入仓库、设备、数据库或 GitHub。

| 角色 | Provider / 固定 Project | 职责 |
| --- | --- | --- |
| A | `LOCAL_CODEX_A` 或 `WEB_A` / `redroid_player-Web-A` | 需求技术化、方案和计划主审、架构审查、阶段实现主审和阶段最终技术验收。 |
| B | `LOCAL_CODEX_B` 或 `WEB_B` / `redroid_player-Web-B` | 独立反证 A 的结论，复审计划、代码、测试、Runtime、Finding 和修复。 |
| Orchestrator | `LOCAL_CODEX` | 选择 Provider、综合 A/B 证据并作最终技术裁决；负责 Freeze、开发、测试、整改、GitHub、RC 和最终交付。 |

`LOCAL_CODEX_B` 必须使用独立上下文、只读审核且不得在审核期间修改代码。L1 默认使用 Local A/B，不强制网页；L2/L3
可使用 Web A 主审，Web B 只在独立性、证据或严重分歧条件满足升级规则时使用。已存在的 Web-C Project 不删除，只标记
`LEGACY / UNUSED`；不得自动迁移历史聊天，也不得把它作为 Preflight、正式路由或发布放行条件。

Web B 必须重点攻击：用户媒体误删、canonical path/symlink/跨根访问、SMB session/lock/generation、stale
callback、JNI 生命周期、ANR/死锁、播放队列与 mpv 状态竞态、删除当前媒体后的 successor、headless thumbnail
干扰主播放器、双指缩放期间的 seek/解码/SMB I/O、Activity/process recreation，以及 mock 测试掩盖 Native
行为。

所有网页交接均以 [AI 浏览器中继合同](AI-BROWSER-RELAY.md) 为准：只允许 ChatGPT 网页版普通 Chat、可观察的
`Model Option = Pro`、正确账号、无额度或 fallback 提示。`Pro` 映射到预期 `GPT-5.6 Sol Pro`；如果网页只显示
`Pro` 而未显示底层完整标签，可记录映射后继续，不得因此永久阻断。Pro 不可选、模型选择器不明确或发生 fallback
时，输出 `【网页交接条件阻断】` 或 `【模型条件阻断】`，不得静默降级。
正式节点还必须先通过 `WEB_REMOTE_HANDOFF_GATE` 和 `WEB_REMOTE_VISIBILITY: PASS`，并在网页 Prompt 第一阶段取得
`REMOTE_INPUT_IDENTITY: PASS`；远端 SHA、tree、分支或交接文件无法确认时不得进入对应 Project 的正式 Chat。

## 风险等级与 Git 权限

| 级别 | 范围 |
| --- | --- |
| 一级 | 文档、小 Bug、测试、小型局部重构。 |
| 二级 | P1、功能切片、跨模块或重要播放/文件行为变化。 |
| 三级 | 新阶段或新需求、Native/JNI 核心生命周期、SMB 会话/锁/generation 状态所有权、并发模型、数据或持久化格式、播放器队列核心状态机重大变化、时间线核心架构、安全边界、Breaking API 或破坏性文件操作语义。 |

三级风险在实现前必须完成：

```text
A 方案
→ 独立对抗审核
→ 修订
→ Local 可实施性审核
→ 冻结
```

任何工作模式均不得绕过三级冻结。风险等级只决定设计和审核强度，不直接授予 `commit` 或 `push` 权限；
Git 权限始终由当前工作模式、范围 `X`、常设授权、既定门禁与用户更严格限制共同决定。

## 强制停止与用户介入条件

连续模式或流程 C 出现下列任一情况必须停止并报告：

- 超出已冻结范围 `X`、外环 5 已完成全部范围 `X`，或下一阶段无法证明仍属于范围 `X`。
- 新且未 Freeze 的三级风险、需要改变 Freeze 契约、`【架构冲突】`、`【计划冲突】`，或 Web A/B 严重冲突且
  本地证据不足。
- 范围外新 P0/P1，必需测试失败且无法在范围内修复，Native/Host 门禁失败，或必须真机的门禁失败。
- 需要密码、2FA、CAPTCHA、额外付费、私有账号、真实样例或业务数据。
- 网页 Pro 不可用、发生模型 fallback，或网页输出在规定补全和重试后仍不完整。
- 需要不可逆删除真实数据、高风险生产操作、未授权 NAS/设备/媒体/安全操作，或操作只读参考机
  `192.168.192.159:5555`。
- 需要 force push、重写历史、绕过 branch protection、跳过 required checks、预置无条件 auto-merge 或
  未经审核直接 merge。

普通技术困难不是停止理由；Local Codex 应在批准范围内自行研究、设计、实现、调试和验证。

除上述需外部材料或授权的情形，以及真实产品语义歧义、范围 `X` 完成和最终产品验收外，中间流程不得要求
用户介入。即使需要询问，也必须使用产品语言。

## Local Codex 执行与独立审核

Local Codex 对已授权范围承担完整责任：确定事实基线、判定风险、制定计划、组织独立审核、实施、测试、
复核整改、整理证据和输出报告。

### 独立计划审核

计划审核必须由计划作者之外的独立视角完成，至少检查：范围、需求与架构一致性、风险等级、验收标准、
测试、数据/设备边界、回滚方式、Issue 拆分和冻结点。存在 `【架构冲突】` 或 `【计划冲突】` 时，
不得进入开发。

### 独立代码审核

实现和测试完成后，由独立视角按正确性、可读性、架构、安全、性能和证据完整性审核 diff。Critical 与
Required 问题必须整改并复核；审核不以历史测试或开发者口头结论替代新鲜证据。

### C7 本地开发与审核子闭环

每个批准 Slice 在流程 C 的 C7 必须执行：

```text
① 锁定基线
→ ② 最小实施计划
→ ③ 独立 Local 计划审核
→ ④ RED
→ ⑤ 最小实现
→ ⑥ GREEN
→ ⑦ 定向测试
→ ⑧ 必要全量测试和 Runtime
→ ⑨ 独立 Local 代码审核
→ ⑩ 整改和重测
→ ⑪ 本地验收
→ ⑫ 生成候选文件 staged tree，由独立 Local B 完成最终复审与 attestation
→ ⑬ 通过后 commit → push；C9 执行 Local B 候选身份绑定或 Web B 远端 Review
```

L2/L3 任务不得由同一上下文完成设计、实施和唯一审核。可用时使用独立 Agent/Subagent；不可用时必须显式
切换为独立审核上下文，并记录该限制。网页审核不能替代本地独立审核，Host、Mock 或历史 APK 也不能替代
Native、Runtime 或设备事实。

## 正式 Finding 与 GitHub Issue 生命周期

正式问题流转固定为：

```text
A 主审核
→ B 独立复审（默认 Local B，需要时 Web B）
→ Local Codex 只读验证
→ 证据综合
→ Finding Freeze
→ 创建 GitHub Issue
→ Local Codex 整改
→ 本地独立代码审核
→ 测试 / Runtime / 设备验证
→ C8 生成 staged-tree 快照并完成 Local B 最终 attestation
→ C9 commit → push → PR，完成候选绑定或 Web B 远端 Review，产生 Review SHA
→ C10 整改、Fix SHA 与 B Fix Review
→ C11 `A_STAGE_ACCEPTANCE`（需要时 Web A）
→ C12 A/B Release Readiness 与 Local Codex 技术裁决
→ C12.5 Pre-Integration Gate
→ C13 Release Candidate / 可运行产品交付
→ C14 用户最终产品验收
→ C15 Final Integration Gate → merge / tag / release / Issue Close
```

首次发现疑点时只记录候选问题和证据，不创建 Issue。只有完成证据综合并冻结根因、整改范围、验收条件、
风险与外部阻断后，才可创建 Issue。

Issue 必须按“根因 + 整改边界”拆分：不同根因、不同数据或设备风险、不同验证闭环不得混入同一 Issue。
Issue 只能在 C15 关闭；Fix SHA 已 push、测试通过、B Review、`A_STAGE_ACCEPTANCE` 或
Pre-Integration Gate 通过均不单独构成关闭条件。用户验收失败时不得发布 Final 或关闭 Issue，必须保留或回滚 RC
后回到对应 Slice。

## GitHub 流程与合并门

Local Codex 优先使用 `git`、`gh` 或 GitHub Connector/API；浏览器中继仅在其合同的条件全部满足时自动执行网页
交接，不替代可靠 GitHub 操作。在连续模式、范围 `X` 和常设授权均成立时，Local Codex 可创建 Issue、普通开发
分支、commit、push、PR、Review 回复和 Issue 更新；审核后提交模式仍需当前任务明确批准。

始终禁止 force push、history rewrite、绕过 branch protection、跳过 required checks、删除仓库、删除未经授权的
远程分支、提前关闭 Issue、未经审核直接 merge，以及预先开启无条件 auto-merge。C8 和 C12.5 都不是稳定分支的
merge 门；只有 C15 Final Integration Gate 通过、C14 用户产品验收通过、当前 `A_STAGE_ACCEPTANCE` 有效且当前
策略允许时，才可显式 merge。

### C12.5 Pre-Integration Gate

C12.5 只检查 merge readiness，不得 merge 稳定分支、发布 Final、创建 Final Tag 或关闭 Issue。它必须把结论绑定到
以下实际对象和证据：

- 当前 `expected head SHA`、主仓 `Review SHA`、适用时的 `Fix SHA`、Freeze reference、目标分支和 PR 状态。
- required checks、B 对应 SHA 的审核结论、未解决 review thread、当前有效的 `A_STAGE_ACCEPTANCE`（适用时）。
- Migration/rollback 计划、构建产物、实际 APK SHA-256，以及 Host、Native、Debug、Candidate、Device 各自的证据等级。
- 未完成的真机门禁、`192.168.192.159:5555`/`192.168.192.159:5556` 的只读或写操作记录、工作树状态和项目硬门。

只有以上对象均绑定到不可变的 `Review SHA` 或当前 `Fix SHA` 时，才可从该 SHA 构建 C13 Release Candidate。C12.5 通过时
必须创建一个不可变的 `RC_ACCEPTANCE_CONTRACT`；重跑 C12.5 时创建新合同，绝不改写已交给用户的合同：

```text
RC_ACCEPTANCE_CONTRACT

scope_x:
freeze_reference:
repository:
source_branch:
rc_source_sha:
rc_source_tree_sha:
target_branch:
target_base_sha:
pr_number_or_na:
merge_strategy:
build_profile:
artifact_name:
artifact_sha256_or_deployment_revision:
apk_sha256_or_na:
device_evidence_level:
device_evidence_reference:
acceptance_criteria_reference:
runtime_environment:
created_at:
```

`rc_source_sha` 只能是已经通过 B Review，必要时 C10，并具有当前有效 C11 的 `Review SHA` 或 `Fix SHA`；
`rc_source_tree_sha` 必须由该 SHA 的实际 Git tree 读取，`target_base_sha` 必须是 C12.5 时稳定目标分支的实际 Git SHA。
`artifact_sha256_or_deployment_revision` 必须是不可变摘要或部署修订，不能以文件名、`latest` 或人工描述替代。Android RC 的
`apk_sha256_or_na` 必须为实际交付 APK 的 SHA-256，不得标记为 `NA`；`device_evidence_level` 和
`device_evidence_reference` 必须如实绑定实际设备证据。`NOT_RUN`、Host、Native、Debug 或 ADB 自动化均不得冒充
`DEVICE_PASS` 或人工触控通过。

C13 必须将合同中精确命名、精确摘要的 RC 交给用户，不得以同名重建物、`latest`、其他 APK 或其他部署替代。缺少、过期、
未绑定当前 SHA 的任何必需项均为 `BLOCKED`，不得进入 C13。若仓库有专用 staging/RC 分支，C12.5 可按仓库政策
合并到该分支，但必须明确它不是稳定分支、用户拒收时可直接丢弃或回滚，且不得提前发布 Final。

没有 PR 或 merge 的仓库必须将 Pre-Integration Gate 记为 `NOT_APPLICABLE` 并写明具体原因；这不豁免 C15 的最终
证据复核。

### C14 用户产品验收记录

C14 的用户只验收 C13 交付 RC 的产品行为，不承担技术评审。每次验收必须建立以下记录，并通过
`rc_acceptance_contract_reference` 连接到不可变 `RC_ACCEPTANCE_CONTRACT`，逐项绑定相同对象：

```text
USER_PRODUCT_ACCEPTANCE: PASS | FAIL | BLOCKED

acceptance_id:
rc_acceptance_contract_reference:
scope_x:
freeze_reference:
repository:
rc_source_sha:
rc_source_tree_sha:
artifact_sha256_or_deployment_revision:
apk_sha256_or_na:
device_evidence_level:
device_evidence_reference:
acceptance_criteria_reference:
acceptance_environment:
accepted_at:
declared_limits:
```

用户不能确认正在验收哪一个精确 RC 时，不得推断为 `PASS`。`FAIL` 必须回到对应 Slice；`BLOCKED` 可保留该 RC，但不得进入
C15；只有 `PASS` 可进入最终集成。记录不得包含账号、Cookie、凭证、私有媒体完整路径或其他敏感数据。可在本地中继状态中
保留脱敏恢复检查点，但长期验收摘要必须进入 PR、Issue、Release 证据或唯一动态项目状态源，不能只存在于可清理的 `.ai/`。

### 限制通过的发布处置

任何 A 或 B Provider 的带限制通过、保留意见或同类结论，都必须由 Local Codex 对当前 SHA 输出：

```text
RELEASE_DISPOSITION: ELIGIBLE | RC_ONLY | BLOCKED
```

`ELIGIBLE` 仅在以下条件全部满足时成立：技术债不影响 Acceptance Criteria；不存在数据、安全、隐私、兼容、回滚硬门；
每项后续工作均已有 Issue；所有用户可见限制已记录；需要 Web A 或 Web B 时其对应 A/B 结论已通过；并且用户已在 C14 被告知并
接受该限制。否则只能是 `RC_ONLY` 或 `BLOCKED`，默认不得推断为 `ELIGIBLE`。C10 的
`CONDITIONAL_PASS` 仍停留在 C10，不能用本处置绕过当前 Fix SHA 的重新审核。

每个阻断必须标为发布阻断或非发布阻断。涉及 Required Test、真实 Runtime、数据库、设备、安全、权威证据或发布环境的
外部阻断，永远不得 Final、Release 或关闭 Issue。解除阻断后必须以当前 SHA 重新取得 C11；Local Codex 不得自行提升网页
结论。未分类、硬门或尚未证明不影响产品的阻断一律为 `BLOCKED`。

### C15 Final Integration Gate 与 Post-Integration Attestation

C15 首先必须重新 fetch `target_branch` 并读取其实际 SHA。若它不等于合同中的 `target_base_sha`，必须记录
`TARGET_BRANCH_DRIFT` 并 fail closed；不得把已验收 RC 直接集成到已前进的稳定分支。唯一恢复路径是：前瞻性地重新集成、
检查最终源树、重新执行受影响的审核/测试/Pre-Integration Gate、重建 RC，并在必要时重新 C14。优先使用保留已验收提交的
fast-forward；没有冲突不等于源树等价。

只有 Target Drift 检查已得到 `false` 后，C15 才能继续；以下条件必须全部满足：

```text
USER_PRODUCT_ACCEPTANCE: PASS
RELEASE_DISPOSITION: ELIGIBLE
TARGET_BRANCH_DRIFT: false
适用的 A_STAGE_ACCEPTANCE 在 rc_source_sha 上仍有效
B_REVIEW 对当前 SHA 仍有效
C12.5 RC_ACCEPTANCE_CONTRACT 有效
required checks: PASS
```

C15 的预集成复核还必须再次核验 `expected head SHA`、目标分支和 PR 状态、未解决 review thread、实际 APK SHA-256、
Host/Native/Debug/Candidate/Device 的独立证据等级、Migration/rollback 与未完成真机门禁；任何过期、缺失或未绑定当前
对象的证据都必须回到相应审核、测试或 C11。

在目标未漂移且所有 C15 前置门通过时，才可按合同 `merge_strategy` 显式集成。集成后、创建 Tag/Final Release/关闭 Issue 前，
必须建立并通过以下 `FINAL_INTEGRATION_ATTESTATION`：

```text
FINAL_INTEGRATION_ATTESTATION: PASS | BLOCKED

accepted_rc_source_sha:
accepted_rc_tree_sha:
accepted_artifact_digest:
accepted_apk_sha256_or_na:
target_base_sha:
final_commit_sha:
final_tree_sha:
merge_strategy:
tree_diff_rc_to_final:
final_artifact_digest:
final_apk_sha256:
final_device_evidence_level:
final_device_evidence_reference:
post_integration_tests:
attested_at:
```

`final_commit_sha`、`final_tree_sha` 和所有摘要必须实际读取或由对应构建产生；Tag 必须指向 `final_commit_sha`。Final APK 必须从
`final_commit_sha` 构建，且 `final_apk_sha256` 必须与用户验收 APK 的 SHA-256 比较。若两者不同，必须记录可复现性原因，
从 `final_commit_sha` 产生发布级构建，执行 smoke、必要回归和必要验收；只要用户可见行为或 Acceptance Criteria 可能变化，
就必须重新 C14。不得把不同产物或历史 APK 说成已验收产物。

`final_tree_sha` 与 `accepted_rc_tree_sha` 不同即使没有冲突也会立即使旧 C14 失效。除经明确批准、且已证明不影响二进制和
运行行为的纯发布元数据外，任何源码、配置、依赖、资源或构建输入变化都必须回到 C7～C14；纯发布元数据也必须记录差异、
重建最终产物并完成必要的重新验收和新的 C14 记录。任一对象在 C12.5 或 C11 后因代码、配置、依赖、构建或证据变化而失效时，
C15 必须回到相应审核、测试或 C11，不得复用旧通过记录。

只有 `FINAL_INTEGRATION_ATTESTATION: PASS` 后，才可按 GitHub 政策创建 Tag、发布 Final，并关闭当前范围 `X`、当前
Fix/Review SHA 和当前验收合同所对应的 Issue；不得批量关闭范围外 Issue。用户拒收、Target Drift、最终证明失败或任一门禁
失败时，不得创建 Tag、发布 Final 或关闭 Issue，并保留或回滚 RC。

### 治理提交的事务化最终集成

`C15` 的产品最终集成和受限治理 Markdown 的分支激活都必须使用不可变候选与两阶段远端证明。该合同不能替代
C14 用户产品验收、C15 产品发布门或项目硬门；它只规定候选如何被验证、更新和回滚。纯治理 Markdown 本轮不建立
产品 `P`、实现 `X`、RC 或 APK。

候选记录必须在提交后生成，并绑定同一个 `GATED_CANDIDATE_SHA`：

```text
FINAL_INTEGRATION_CANDIDATE:
target_branch:
target_base_sha:
gated_candidate_sha:
candidate_commit_sha:
candidate_tree_sha:
reviewed_index_tree_sha:
tested_source_tree_sha:
local_commit_tree_sha:
upstream_tree_sha:
remote_commit_tree_sha:
candidate_test_attestation_status: PASS | FAIL | BLOCKED
CANDIDATE_TEST_IDENTITY_GOVERNANCE: PASS | CHANGES_REQUIRED | BLOCKED
tested_artifact_digest:
candidate_artifact_digest:
candidate_apk_sha256:
merge_strategy:
candidate_tests:
rollback_target_sha:
rollback_strategy:
```

`candidate_commit_sha` 必须等于 `GATED_CANDIDATE_SHA`，且 `candidate_test_attestation_status` 和
`CANDIDATE_TEST_IDENTITY_GOVERNANCE` 必须均为 `PASS`；候选必须来自干净、已提交的工作树，不能来自未提交差异。必须同时证明
`tested_source_tree_sha = reviewed_index_tree_sha = local_commit_tree_sha = upstream_tree_sha = remote_commit_tree_sha`。
产品候选的 APK、app/server 和其他产物必须都来自该候选 SHA；若最终候选与 C14 已验收 RC 的 tree 或 APK 不等价，旧
验收立即失效，必须回到相应审核、构建或 C14。纯治理 Markdown 的 `candidate_artifact_digest`、
`candidate_apk_sha256` 可以记录 `NOT_APPLICABLE`，`candidate_tests` 必须记录 `未运行（纯治理 Markdown）`，这不构成
产品构建或产品验收证据。

稳定分支更新前必须在同一候选上完成以下证明：

```text
PRE_UPDATE_FINAL_ATTESTATION:
status: PASS | FAIL | BLOCKED

accepted_rc_source_sha:
accepted_rc_tree_sha:
accepted_apk_sha256:
candidate_commit_sha:
candidate_tree_sha:
reviewed_index_tree_sha:
tested_source_tree_sha:
local_commit_tree_sha:
upstream_tree_sha:
remote_commit_tree_sha:
candidate_test_attestation_status: PASS | FAIL | BLOCKED
CANDIDATE_TEST_IDENTITY_GOVERNANCE: PASS | CHANGES_REQUIRED | BLOCKED
tested_artifact_digest:
candidate_artifact_digest:
candidate_apk_sha256:
target_branch:
target_base_sha:
tree_diff_rc_to_candidate:
required_checks:
candidate_tests:
rollback_path:
attested_at:
```

执行证明前必须 fetch 远端，并统一记录：

```text
TARGET_BRANCH_DRIFT: true | false
```

只有 `CANDIDATE_TEST_ATTESTATION.status: PASS`、`CANDIDATE_TEST_IDENTITY_GOVERNANCE: PASS`、`TARGET_BRANCH_DRIFT: false` 且实际目标 SHA 等于 `target_base_sha` 时，
`PRE_UPDATE_FINAL_ATTESTATION.status: PASS` 才有效。`main` 和默认业务分支是两个独立的更新目标；若两者都更新，必须
分别记录并复核各自的 `target_base_sha`，不得用一次旧的本地 remote-tracking 读取替代第二次 fetch。

每次推送后都必须重新 fetch，并记录远端实际结果：

```text
REMOTE_UPDATE_ATTESTATION:
status: PASS | FAIL | BLOCKED

expected_target_before:
expected_target_after:
actual_remote_target_sha:
actual_remote_tree_sha:
candidate_commit_sha:
candidate_tree_sha:
remote_apk_sha256:
verified_at:
```

`actual_remote_target_sha` 必须等于 `expected_target_after` 和 `candidate_commit_sha`，
`actual_remote_tree_sha` 必须等于 `candidate_tree_sha`。默认业务分支激活只有在 `main` 的远端证明和目标业务分支的
远端证明都通过后才可报告为 `ACTIVE`；不得把本地 HEAD 或未重新 fetch 的旧引用当作远端证明。纯治理 Markdown 的
`remote_apk_sha256` 记录为 `NOT_APPLICABLE`。

更新失败或更新后测试失败时，事务必须保留失败状态并按以下路径处理：

```text
FINAL_INTEGRATION_ROLLBACK:
status: NOT_REQUIRED | REQUIRED | PASS | FAIL | BLOCKED

failed_candidate_sha:
rollback_target_sha:
rollback_commit_sha:
expected_restored_tree_sha:
actual_restored_tree_sha:
rollback_tests:
completed_at:
```

回滚只能使用普通 revert commit/PR，禁止 force push、history rewrite、auto-merge 或绕过 required checks；必须验证远端
恢复 tree。失败后不得 Tag、Release 或 Close，也不得把回滚写成 `FINAL_INTEGRATION_ATTESTATION: PASS`。

只有以下条件全部满足，才允许 Tag/Release/Close：

```text
USER_PRODUCT_ACCEPTANCE: PASS
RELEASE_DISPOSITION: ELIGIBLE
TARGET_BRANCH_DRIFT: false
CANDIDATE_TEST_ATTESTATION.status: PASS
CANDIDATE_TEST_IDENTITY_GOVERNANCE: PASS
tested_source_tree_sha = reviewed_index_tree_sha = local_commit_tree_sha = upstream_tree_sha = remote_commit_tree_sha
PRE_UPDATE_FINAL_ATTESTATION.status: PASS
REMOTE_UPDATE_ATTESTATION.status: PASS
post-update tests: PASS
FINAL_INTEGRATION_ROLLBACK.status: NOT_REQUIRED
FINAL_INTEGRATION_ATTESTATION.status: PASS
required checks: PASS
```

本轮纯治理激活只验证治理提交的候选、分支和远端 tree 传播；其 `USER_PRODUCT_ACCEPTANCE`、APK、设备和业务测试不
得伪造为 `PASS`，也不得进入 Tag/Release/Close。可单独记录
`GOVERNANCE_FINAL_INTEGRATION_ATTESTATION.status: PASS`，但这不等于产品
`FINAL_INTEGRATION_ATTESTATION.status: PASS`。浏览器中继只负责按普通 Chat、精确 Project、Project-only memory、
Project 内新 Chat、Pro、Prompt SHA256、发送状态和输出监控合同传递意见，不能替代上述 Git、产物、用户、设备或回滚证明。

## 最终软件交付定义

“代码写完”不等于范围 `X` 已交付。范围 `X` 完成至少要求：

- 用户需求已转化为明确验收场景，Requirements 已满足，Architecture Freeze 未被破坏，所有批准 Slice 已完成。
- 所有 Acceptance Criteria、当前 SHA 的 Required Tests、必要 Runtime/DB/设备验证和本地独立代码审核均有证据。
- B Review 已通过；适用时当前有效的 `A_STAGE_ACCEPTANCE` 为 `PASS` 或允许的带限制通过类结论；C12.5
  Pre-Integration Gate 已按实际 SHA、APK、实际设备证据等级和
  不可变 `RC_ACCEPTANCE_CONTRACT` 通过或有明确 `NOT_APPLICABLE` 原因。
- 文档与 Git 一致，工作树状态明确，规定提交已 push，安装包或部署产物及其 SHA-256 可用，备份和回滚方式明确。
- C14 用户产品验收已绑定 RC source/tree、产物和 APK SHA-256；`RELEASE_DISPOSITION` 为 `ELIGIBLE`，且 C15 已检测
  Target Drift、证明 final tree/最终 APK 来自 `final_commit_sha` 并通过 `FINAL_INTEGRATION_ATTESTATION`，才可按 GitHub
  政策 Final Release、Tag 和 Close；用户验收失败不得伪装为 Final。
- 未关闭风险已留账，外部阻断没有被伪装成 PASS。

最终面向用户的交付报告优先说明软件实现内容、安装/启动方式、验收步骤、需备份的数据、已知限制、回滚方式、
版本/产物位置和外部阻断；技术附录才包含分支/SHA、测试、Runtime、Web 裁决、构建 SHA-256、Issue/PR 和
剩余技术债。

## 验证、证据与项目红线

验证范围由改动决定。Android 核心入口、Native、Candidate、QA、Host runner、Markdownlint、CodeGraph 和
真机测试必须分别记录，不得相互替代。

- 未执行：写 `未运行`。
- 外部条件缺失：写 `【外部条件阻断】`。
- 真机操作只允许在明确授权的 `192.168.192.159:5556` 上执行；`5555` 永远只读。
- `FULL_DELIVERY_DELEGATION` 不覆盖真实 NAS 写入、用户媒体删除、清除既有 SMB 配置、5555 任何写操作、未经任务授权
  的 5556 操作、第三方仓修改或人工触控验收。
- ADB 自动化不等于人工触控，Redroid 不等于实体 Android，短样片不等于长片性能，单次 SMB 成功不等于
  故障矩阵完成，Debug APK 不等于 Release，Host Test 不等于真机 PASS。

项目长期仓库、设备、SMB、Native/JNI、播放与时间线红线以
[项目覆盖层](PROJECT-AGENT-OVERLAY.md) 为准。

## Git 停止规则

审核后提交模式下，无用户当前任务明确批准，不执行 `git add`、`git commit`、`git push`、PR、merge 或破坏性 Git
操作。连续模式仅在范围 `X` 已冻结且 `FULL_DELIVERY_DELEGATION = STANDING_AUTHORIZATION` 时，可自主执行范围内的
正常 GitHub 操作；它不允许 force push、history rewrite、绕过保护、跳过检查、自动 merge 或任何项目专属硬门操作。

需要破坏性数据/设备操作、真实 NAS/媒体写入、5555 操作，或未明确允许的 5556 状态变更时，必须停止并取得
针对目标、范围和恢复方式的明确授权。

准备提交时，先完成独立计划和代码审核、所有必需验证、`git diff --check`、暂存白名单和暂存 diff 核对。
连续工作模式也不得绕过这些门禁。

## 完成报告

完成报告必须包含：

- 任务、分支、基线 SHA、当前 HEAD 和修改文件。
- upstream 引用与 SHA、默认分支、治理来源分支/SHA、工作树 WIP 及 `NO_CHANGES`（适用时）。
- 用户/Codex 角色、`PROJECT_DELIVERY_POLICY`、A/B Provider、流程 A/B/C、三种工作模式、
  `FULL_DELIVERY_DELEGATION`、范围 `X`、
  外环 1→5、内环①→⑧、阶段切换门、外环 5 总验收、风险、项目进度事实源、Overlay、历史资料、
  Review SHA/Fix SHA、Integration Gate、GitHub Issue/PR/merge/Close 与项目红线结果。
- 浏览器中继的普通 Chat、Pro/预期模型、Project-only memory、会话/Prompt Hash、完成检测、fallback fail-closed
  与重试上限状态；Expected/Observed Project、项目内新 Chat、发送状态和 `GATED_CANDIDATE_SHA`。
- `WEB_REVIEW_SOURCE`、`WEB_REMOTE_HANDOFF_GATE`、`HANDOFF_RELEVANT_DIFF`、`WEB_HANDOFF_SHA`/tree、远端可见性、
  `REMOTE_INPUT_IDENTITY`、无变化复用远端 SHA、空提交禁止、节点失效规则和 `P_REMOTE_HANDOFF_COMMIT`（适用时）。
- `DEVELOPMENT_TEST_RESULT`（仅开发反馈）、`CANDIDATE_TEST_ATTESTATION`、隔离测试 Tree、产物摘要、
  `tested_source_tree_sha = reviewed_index_tree_sha = local_commit_tree_sha = upstream_tree_sha = remote_commit_tree_sha`，
  以及 `CANDIDATE_TEST_IDENTITY_GOVERNANCE: PASS | CHANGES_REQUIRED | BLOCKED`。
- Markdownlint、链接检查、治理合同、CodeGraph、`git check-ignore .ai/test`、`git diff --check`、
  `git diff --cached --check`、业务测试、外部阻断和剩余风险；治理 Markdown Profile 还必须明确业务、Native、
  APK、SMB、NAS、设备测试 `未运行`。
- `git status --short`、commit、push、PR、merge 和 Close 是否执行。
- 双审最终裁决：`TWO_REVIEWER_GOVERNANCE: PASS | CHANGES_REQUIRED | BLOCKED`；无人值守最终裁决：
  `UNATTENDED_MULTI_ENDPOINT_DELIVERY: PASS | CHANGES_REQUIRED | BLOCKED`；远端交接裁决：
  `REMOTE_WEB_HANDOFF_GOVERNANCE: PASS | CHANGES_REQUIRED | BLOCKED`；Local B 候选身份治理：
  `LOCAL_B_IDENTITY_GOVERNANCE: PASS | CHANGES_REQUIRED | BLOCKED`。

默认模式完成报告后停止，等待用户审核。
