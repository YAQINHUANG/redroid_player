# Redroid Player AI 浏览器中继合同

**修订历史:**

- V1 (2026-08-24): 建立 Web A/B/C 的普通 Chat、Pro 模型、会话、Prompt、输出、恢复和 GitHub 交接合同。

## 定位与非目标

本文件是 `redroid_player` 通过浏览器向 Web A/B/C 交接技术设计或审核任务的唯一操作合同。现行工程流程、
工作模式、Freeze、Git 和项目红线以 [AI 工程流程](AI-ENGINEERING-WORKFLOW.md) 与
[Local Codex 执行入口](../AGENTS.md) 为准。

本文件不启动浏览器、不发送 Prompt、不创建 Chat、Issue、分支、PR 或提交，也不允许网页直接写入本地代码、
真实数据、设备、SMB/NAS 或 GitHub。浏览器中继是证据化的技术意见通道，不能成为绕过本地独立审核、
测试、Freeze 或项目硬门的后门。

## 固定网页目标

### 普通 Chat 界面

每次新建或恢复网页交接，必须确认：

```text
Interface = ChatGPT 网页版普通 Chat
```

禁止使用 Work 会话、Codex 会话、Deep Research、Temporary Chat、Canvas 代替正式输出、自动模型选择或非指定
模型。无法确认界面时：

```text
【网页交接条件阻断】
```

### 模型合同

每次新建或恢复 Chat 都必须重新确认：

```text
Model Option = Pro
Expected Model = GPT-5.6 Sol Pro
```

同时确认账号正确、无额度提示、无 fallback 或模型切换提示。禁止 Instant、Medium、High、Extra High、自动路由
和 fallback 模型。Pro 不可用、额度耗尽或发生 fallback 时：

```text
【模型条件阻断】
```

不得静默改用 Extra High 或任何替代模型。

### 独立 Project 与角色

| 角色 | Project | 允许职责 |
| --- | --- | --- |
| Web A | `redroid_player-Web-A` | 需求技术化、方案、阶段计划、主审核和阶段验收。 |
| Web B | `redroid_player-Web-B` | 独立对抗设计、计划、代码、修复和测试审核。 |
| Web C | `redroid_player-Web-C` | 严重分歧、三级争议、正式 Release 和最终交付复核。 |

三个 Project 必须相互独立并使用 `Project Memory = Project-only`。Web B 不参加 Web A 第一版设计；Web C 不是
每个 Slice 的必经环节。网页输出只形成技术意见，最终技术裁决和本地写入权始终属于 Local Codex。

## 交接前会话合同

发送任何 Prompt 前必须记录并确认以下字段；任一关键字段缺失时不得发送：

| 字段 | 必填内容 |
| --- | --- |
| `Repository` | `YAQINHUANG/redroid_player` |
| `Branch` | 当前真实分支 |
| `Baseline SHA` | 本轮开始时重新确认的 SHA |
| `Target SHA` | 待审核或待比较的真实 SHA；尚无时明确 `NOT_CREATED` |
| `Approved Scope X` | 已冻结的产品范围、非目标和退出条件 |
| `Stage ID` / `Slice ID` | 当前阶段和切片；不适用时明确原因 |
| `Role` | `WEB_A`、`WEB_B` 或 `WEB_C` |
| `ChatGPT Project` | 与角色匹配的固定 Project |
| `Chat Title` | 按本文件的隔离命名 |
| `Chat URL / Chat ID` | 可复核的当前会话标识 |
| `Interface` | `Chat` |
| `Model Option` / `Expected Model` | `Pro` / `GPT-5.6 Sol Pro` |
| `Project Memory` | `Project-only` |
| `Prompt Type` | 设计、设计审核、代码审核、修复复审、验收或 Release Gate |
| `Prompt SHA256` | 发送前计算的完整 Prompt 哈希 |
| `Started At` / `Retry Count` | 开始时间和当前重试次数 |

`Approved Scope X` 不能由历史计划、未提交代码或网页建议推断；分支、基线 SHA、阶段、Freeze 契约或 Reviewer 角色
变化后，先重新确认本表再交接。

## Chat 隔离、Prompt 与防重复

每个正式任务使用新 Chat。推荐命名：

```text
YYYYMMDD-<branch>-<sha8>-WEB-A-DESIGN
YYYYMMDD-<branch>-<sha8>-WEB-B-DESIGN-REVIEW
YYYYMMDD-<branch>-<sha8>-WEB-B-CODE-REVIEW
YYYYMMDD-<branch>-<sha8>-WEB-A-STAGE-ACCEPTANCE
YYYYMMDD-<branch>-<sha8>-WEB-C-RELEASE-GATE
```

发送 Prompt 前计算 `Prompt SHA256`，并记录 Chat ID、Prompt Hash、最后一条用户消息和发送状态。页面卡顿或恢复后，
必须先核对该 Prompt 是否已经发送；不得重复发送同一 Prompt 形成两个并发技术结论。

Prompt 必须携带会话合同中的基线、目标、范围 `X`、阶段、切片、角色、明确问题、非目标、所需裁决字段、
证据边界与禁止操作。不得粘贴 SMB 凭证、私有 Token、未脱敏日志、真实媒体路径或超出范围的数据。网页不能被
要求直接执行本地命令、修改仓库、设备、数据、NAS 或 GitHub。

## 裁决字段与输出完成检测

### 固定裁决字段

Web 输出必须包含与 Prompt Type 对应的固定字段：

```text
WEB_A_DESIGN: APPROVED | CHANGES_REQUIRED | BLOCKED
WEB_B_DESIGN_REVIEW: PASS | CHANGES_REQUIRED | BLOCKED
WEB_B_CODE_REVIEW: PASS | CHANGES_REQUIRED | BLOCKED
WEB_B_FIX_REVIEW: PASS | CONDITIONAL_PASS | FAIL | BLOCKED
WEB_A_STAGE_ACCEPTANCE: PASS | PASS_WITH_EXTERNAL_BLOCKERS | PASS_WITH_TECH_DEBT | FAIL
WEB_C_RELEASE_GATE: PASS | PASS_WITH_DECLARED_LIMITS | FAIL
```

缺少规定字段、没有基线证据或把外部阻断写成通过时，不得进入下一环。

### 完成检测

不得以固定 sleep 作为唯一判断。至少同时确认：

1. Stop generating 已消失。
2. 输入框已恢复。
3. 回复操作栏或复制按钮已出现。
4. 回复连续三次轮询不再增长。
5. 不存在 Continue generating。
6. 不存在网络错误。
7. 不存在额度错误。
8. 不存在模型切换提示。
9. 固定裁决字段存在。
10. 输出不是错误页或空白页。

输出不完整时，可在同一 Chat 请求一次补全。自动重试最多 2 次，并且每次都更新 `Retry Count`、状态和证据；
仍不完整时输出：

```text
【网页输出不完整】
```

不得无限重试、猜测缺失结论或拿半截回复进入 Freeze、开发、验收、merge 或 Close。

## Local 状态、流程 C 与 GitHub 交接

中继状态只反映网页交接，不改变流程 C 的权威状态：

```text
NOT_STARTED → PREFLIGHT_OK → PROMPT_SENT → OUTPUT_VERIFYING
→ OUTPUT_ACCEPTED | BLOCKED | HANDOFF_READY
```

流程 C 的权威交付状态是 C0 用户需求接入至 C14 用户最终产品验收，完整定义见
[AI 工程流程](AI-ENGINEERING-WORKFLOW.md)。中继只在 C2、C3、C9、C11 或 C12 形成
网页意见；C4 的 Local 技术裁决、C5 Freeze、C7 本地开发闭环、C8 Git、C10 整改与 C13 交付均不能由网页替代。

Local Codex 接收网页输出后，必须结合当前代码、Git diff、测试、Runtime、数据库/设备状态和冻结契约输出
`LOCAL_TECHNICAL_DECISION`。只有 Local 判定可实施、当前工作模式允许且所有既定门禁通过时，才可交接到
`git`、`gh` 或 GitHub Connector/API；浏览器不替代可靠 GitHub 操作。

候选 Finding 必须先经 Web A → Web B → Local 只读验证 → 证据综合 → Finding Freeze，才能创建 Issue。
修复提交 push 后仍须 Web B Fix Review 和 Web A Final Acceptance；正式 Release 还须 Web C Release Gate。不得
预先开启无条件 auto-merge、提前 merge 或关闭 Issue。

## 阻断码与恢复边界

| 状态 | 触发条件 | 允许恢复方式 |
| --- | --- | --- |
| `【网页交接条件阻断】` | 非普通 Chat、角色/Project/会话字段不完整或隔离无法确认 | 新建或重新核验正确 Chat，再重新执行预检。 |
| `【模型条件阻断】` | Pro、预期模型、账号、额度或 fallback 合同不满足 | 恢复同一合同后重新预检；不得降级模型。 |
| `【网页输出不完整】` | 补全一次且自动重试至上限后仍无完整可裁决输出 | 保留证据，停止该网页环节，交由 Local Codex 报告阻断。 |
| `【外部条件阻断】` | 所需账号、数据、设备、NAS、付费或外部环境不可用 | 仅在取得明确外部条件后继续；不得伪装为 PASS。 |

本合同不改变 `192.168.192.159:5555` 只读、5556 必须逐任务授权、用户媒体和 SMB 凭证保护、第三方仓禁止修改、
以及 ADB/Redroid/Debug APK/Host Test 证据边界。完整项目红线仍以
[项目覆盖层](PROJECT-AGENT-OVERLAY.md) 为准。
