# Redroid Player AI 工程流程

**修订历史:**

- V1 (2026-08-11): 建立唯一现行完整 AI 工程流程，收敛工作模式、风险、独立审核、Issue 生命周期和
  Git 授权边界。
- V2 (2026-08-11): 连续工作模式恢复完整外环 1→5、内环①→⑧、阶段切换门、总验收和强制停止条件；
  明确默认模式在人工审核前停止。
- V3 (2026-08-24): 增加 Codex 主导的流程 C、多端技术委员会、完整交付委托、浏览器中继合同、
  GitHub 与 Release Gate 闭环；不改变项目动态状态或长期项目红线。

## 定位与文档职责

本文件是 `redroid_player` 唯一现行完整 AI 工程流程。它与以下文件共同组成当前治理入口：

| 文件 | 职责 |
| --- | --- |
| `/AGENTS.md` | Local Codex 短执行入口 |
| `/docs/AI-ENGINEERING-WORKFLOW.md` | 现行完整工程流程 |
| `/docs/AI-BROWSER-RELAY.md` | Web A/B/C 浏览器中继、会话、Prompt 与恢复合同 |
| `/docs/PROJECT-PROGRESS.md` | 唯一动态项目状态事实源 |
| `/docs/PROJECT-AGENT-OVERLAY.md` | 长期项目红线 |

`docs/agent-workflow/*` 仅供历史追溯，不得作为新任务入口。旧流程中有效的“外环 1→5 / 内环①→⑧”
工程编排思想已迁移到本文件的连续工作模式；旧文件的自动驾驶、自动跨阶段和固定 Git 行为均已废弃。

项目需求、架构、计划、审核与源码提供任务事实，但不可覆盖本文件、`AGENTS.md`、项目进度事实源或
项目红线。

## 任务启动与事实边界

每个任务先在根仓执行：

```powershell
git status --short
git branch --show-current
git rev-parse HEAD
git remote -v
git fetch origin
```

随后读取本文件、`AGENTS.md`、项目进度事实源、项目覆盖层，以及与任务直接相关的需求、架构、计划、
审核和源码。

- 当前 HEAD 必须每次通过 Git 动态确认。
- 测试和设备证据必须绑定实际代码 SHA、构建产物和 APK。
- 历史证据、历史 APK、旧日志或旧通过记录不得冒充当前 SHA 的验收。
- 未提交改动只能以 WIP 或明确的未提交边界记录；不得在项目进度中写为已交付或已完成。
- 阶段计划写有“下一阶段”不构成用户批准。批准范围必须由用户明确说明。

## 角色与技术裁决边界

`USER_ROLE = PRODUCT_OWNER_AND_FINAL_ACCEPTOR`

用户只负责以非技术语言提出产品目标、场景、期望或不可接受结果，提供只有用户掌握的业务规则、账号、样例
或外部条件，并对最终可运行软件进行产品体验验收。用户不承担技术架构、数据库或 Schema、Migration、
并发模型、状态所有权、API、测试设计、Bug 根因、Slice、Git 策略或 Web A/B/C 分歧裁决。

除产品语义存在真实歧义外，Local Codex 不得把普通技术选择重新交给用户。需要用户决定的语义必须转成
产品语言，例如询问“删除后是否应保留历史以便恢复”，而非询问底层删除实现。

`CODEX_ROLE = DELIVERY_OWNER_AND_TECHNICAL_AUTHORITY`

Local Codex 在已批准范围内承担需求产品化、当前状态审计、阶段规划、A/B/C 技术方案、本地可实施性审核、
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

证据优先级依次为：当前可复现事实、已冻结需求与架构、当前测试与 Runtime、Web B 独立审核、Web A 设计建议、
历史计划。必要时还可输出 `【审核问题无效】`、`【架构冲突】`、`【计划冲突】`、`【外部条件阻断】`、
`【网页交接条件阻断】`、`【模型条件阻断】` 或 `【网页输出不完整】`；每项均须附复现证据。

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

连续模式只在用户明确授权的阶段和范围内启用。它必须完整保留外环 1→5 与每个已批准切片的内环①→⑧；
不得压缩为“开发 → 测试 → 提交”，也不得降低任何工程门禁。

连续模式仅取消已批准切片之间的等待用户确认停点。完成一个切片后，只能进入下一**已批准**切片，并重新
执行内环①→⑧。

#### 批准范围 X 与完整交付委托

批准范围 `X` 必须明确产品结果、阶段与 Slice 集合、非目标、数据/设备/Git 边界、验收标准和退出条件。
阶段计划写有“下一阶段”不等于范围 `X` 已批准。

用户明确表示“技术和流程全部由 Agent 负责”“只关注最终产品”“无需逐 Slice 确认”“持续完成当前批准范围”，
或同等意图时，Local Codex 可在连续模式启用：

```text
FULL_DELIVERY_DELEGATION = ENABLED
```

它不是第四种工作模式，而是范围 `X` 内的明确技术和 GitHub 授权。启用后，Local Codex 可自行决定普通技术
架构与实施、Slice 顺序、Bug 修复、测试、普通重构、兼容与回滚、Issue 拆分、分支/PR、commit/push，及按
风险决定是否再次调用 Web B 或 Web C。它不得扩大范围 `X`、越过三级 Freeze、独立审核、测试、证据、
项目 Overlay 或本文件的停止规则。

对 `redroid_player`，该委托不授权真实 NAS 写入、用户媒体删除、5555 任何写操作、未在当前任务明确授权的
5556 安装或清数据，也不替代真实设备人工触控验收。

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

当前阶段完成后必须判断：

```text
下一阶段是否已被用户明确批准？
├─ 是
│  → 重新确认阶段目标、风险和计划
│  → 必要时完成三级冻结
│  → 进入下一批准阶段的外环 3
└─ 否
   → 停止
   → 等待用户批准
```

若用户明确授权“连续完成 V1.9 已批准的 A/B/C 阶段”，则 A/B/C 是预批准阶段集合；不得因此自动进入
集合外阶段。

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

### 流程 C：Codex 主导的多端技术设计与完整交付

流程 C 是 A/B 的上层编排器，不是第四种工作模式，也不授予绕过风险、Freeze、测试、证据或安全门的权限。
它决定何时进入 A 或 B，并对批准范围 `X` 的完整软件交付负责：

```text
C0  用户需求接入（产品语言）
→ C1  Codex 建立真实项目基线
→ C2  Web A 需求、架构和阶段方案设计
→ C3  Web B 独立对抗审核
→ C4  Codex 本地可实施性审核与技术裁决
→ C5  Requirements / Architecture / Plan Freeze
→ C6  GitHub Issue / Slice 建立
→ C7  Codex 本地开发、测试、独立审核和整改
→ C8  按工作模式执行 commit / push / PR
→ C9  Web B 对真实提交做代码与修复复审
→ C10 Codex 验证并继续整改
→ C11 Web A 阶段验收
→ C12 Web C Release Gate（仅正式 Release 或规定高风险情形）
→ C13 Codex 最终软件交付
→ C14 用户最终产品验收
```

审核后提交模式在 C7 完成报告后停止，只有用户随后明确批准才进入 C8。连续模式仅可在范围 `X` 内推进 C8；
`FULL_DELIVERY_DELEGATION = ENABLED` 时，C8 的 GitHub 操作仍必须完成所有既定门禁。C5 缺失、C4 为
`REVISE`/冲突/外部阻断，或 C9/C10 未闭环时，不得进入后续验收或关闭。

## 多端技术委员会与网页交接

三个 ChatGPT Project 必须独立并使用 Project-only memory；网页只提供技术意见，不能直接写入仓库、设备、
数据库或 GitHub。

| 角色 | 固定 Project | 职责 |
| --- | --- | --- |
| Web A | `redroid_player-Web-A` | 需求技术化、现状分析、A/B/C 方案、阶段计划、Slice、主审核、阶段与最终功能验收。 |
| Web B | `redroid_player-Web-B` | 独立架构/计划/代码/Finding/Fix/测试对抗审核，主动尝试推翻 Web A 与 Local Codex 结论；不参加 Web A 的第一版方案设计。 |
| Web C | `redroid_player-Web-C` | 仅处理 A/B 严重分歧、三级架构争议、数据/安全/隐私争议、高风险 Migration、正式 Release 或最终交付复核。 |

Web B 必须重点攻击：用户媒体误删、canonical path/symlink/跨根访问、SMB session/lock/generation、stale
callback、JNI 生命周期、ANR/死锁、播放队列与 mpv 状态竞态、删除当前媒体后的 successor、headless thumbnail
干扰主播放器、双指缩放期间的 seek/解码/SMB I/O、Activity/process recreation，以及 mock 测试掩盖 Native
行为。

所有网页交接均以 [AI 浏览器中继合同](AI-BROWSER-RELAY.md) 为准：只允许 ChatGPT 网页版普通 Chat、
`Model Option = Pro`、`Expected Model = GPT-5.6 Sol Pro`、正确账号、无额度或 fallback 提示；任一项不能
确认时，输出 `【网页交接条件阻断】` 或 `【模型条件阻断】`，不得静默降级。

## 风险等级与 Git 权限

| 级别 | 范围 |
| --- | --- |
| 一级 | 文档、小 Bug、测试、小型局部重构。 |
| 二级 | P1、功能切片、跨模块或重要播放/文件行为变化。 |
| 三级 | 新阶段或新需求、Native/JNI 核心生命周期、SMB 会话/锁/generation 状态所有权、并发模型、数据或持久化格式、播放器队列核心状态机重大变化、时间线核心架构、安全边界、Breaking API 或破坏性文件操作语义。 |

三级风险在实现前必须完成：

```text
A/B/C 方案
→ 独立对抗审核
→ 修订
→ Local 可实施性审核
→ 冻结
```

任何工作模式均不得绕过三级冻结。风险等级只决定设计和审核强度，不直接授予 `commit` 或 `push` 权限；
Git 权限始终由用户明确授权和当前工作模式共同决定。

## 强制停止与用户介入条件

连续模式或流程 C 出现下列任一情况必须停止并报告：

- 超出批准范围 `X`、当前批准阶段完成而下一阶段未获批准，或外环 5 已完成全部范围 `X`。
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
→ ⑫ 按工作模式执行 commit / push / PR
→ ⑬ Web B 对真实提交审核
```

L2/L3 任务不得由同一上下文完成设计、实施和唯一审核。可用时使用独立 Agent/Subagent；不可用时必须显式
切换为独立审核上下文，并记录该限制。网页审核不能替代本地独立审核，Host、Mock 或历史 APK 也不能替代
Native、Runtime 或设备事实。

## 正式 Finding 与 GitHub Issue 生命周期

正式问题流转固定为：

```text
Web A 主审核
→ Web B 独立复审
→ Local Codex 只读验证
→ 证据综合
→ Finding Freeze
→ 创建 GitHub Issue
→ Local Codex 整改
→ 本地独立代码审核
→ 测试 / Runtime / 设备验证
→ 按工作模式执行 commit / push
→ Web B Fix Review
→ Web A Final Acceptance
→ Close
```

首次发现疑点时只记录候选问题和证据，不创建 Issue。只有完成证据综合并冻结根因、整改范围、验收条件、
风险与外部阻断后，才可创建 Issue。

Issue 必须按“根因 + 整改边界”拆分：不同根因、不同数据或设备风险、不同验证闭环不得混入同一 Issue。
Issue 在 Web A 最终验收前不得关闭；Fix SHA 已 push、测试通过或 Web B 复审通过均不单独构成关闭条件。

## GitHub 流程与合并门

Local Codex 优先使用 `git`、`gh` 或 GitHub Connector/API；浏览器只用于技术委员会，不替代可靠 GitHub 操作。
在范围 `X` 内且工作模式或完整交付委托已经授权时，Local Codex 可创建 Issue、普通开发分支、commit、push、
PR、Review 回复和 Issue 更新；只有全部技术门禁通过、Web A 最终验收完成且当前策略允许时，才可显式 merge
并关闭 Issue。

始终禁止 force push、history rewrite、绕过 branch protection、跳过 required checks、删除仓库、删除未经授权的
远程分支、提前关闭 Issue、未经审核直接 merge，以及预先开启无条件 auto-merge。流程 C 的 C8 是受门禁约束的
显式动作，不是自动结果。

## 最终软件交付定义

“代码写完”不等于范围 `X` 已交付。范围 `X` 完成至少要求：

- 用户需求已转化为明确验收场景，Requirements 已满足，Architecture Freeze 未被破坏，所有批准 Slice 已完成。
- 所有 Acceptance Criteria、当前 SHA 的 Required Tests、必要 Runtime/DB/设备验证和本地独立代码审核均有证据。
- Web B Code Review/Fix Review 已通过；Web A Stage Acceptance 为通过类结论；正式 Release 时 Web C Release Gate
  已通过。
- 文档与 Git 一致，工作树状态明确，规定提交已 push，安装包或部署产物可用，备份和回滚方式明确。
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
- `FULL_DELIVERY_DELEGATION` 不覆盖真实 NAS 写入、用户媒体删除、未授权的 5556 写操作或人工触控验收。
- ADB 自动化不等于人工触控，Redroid 不等于实体 Android，短样片不等于长片性能，单次 SMB 成功不等于
  故障矩阵完成，Debug APK 不等于 Release，Host Test 不等于真机 PASS。

项目长期仓库、设备、SMB、Native/JNI、播放与时间线红线以
[项目覆盖层](PROJECT-AGENT-OVERLAY.md) 为准。

## Git 停止规则

审核后提交模式下，无用户明确批准，不执行 `git add`、`git commit`、`git push`、PR、merge 或破坏性 Git 操作。
连续模式仅在范围 `X` 已明确批准且 `FULL_DELIVERY_DELEGATION = ENABLED` 时，可自主执行其范围内的普通 GitHub
操作；它不允许 force push、history rewrite、绕过保护、跳过检查、自动 merge 或任何项目专属硬门操作。

需要破坏性数据/设备操作、真实 NAS/媒体写入、5555 操作，或未明确允许的 5556 状态变更时，必须停止并取得
针对目标、范围和恢复方式的明确授权。

准备提交时，先完成独立计划和代码审核、所有必需验证、`git diff --check`、暂存白名单和暂存 diff 核对。
连续工作模式也不得绕过这些门禁。

## 完成报告

完成报告必须包含：

- 任务、分支、基线 SHA、当前 HEAD 和修改文件。
- 用户/Codex 角色、Web A/B/C、流程 A/B/C、三种工作模式、`FULL_DELIVERY_DELEGATION`、范围 `X`、
  外环 1→5、内环①→⑧、阶段切换门、外环 5 总验收、风险、项目进度事实源、Overlay、历史资料、
  GitHub Issue/PR/merge/Close 与项目红线结果。
- 浏览器中继的普通 Chat、Pro/预期模型、Project-only memory、会话/Prompt Hash、完成检测、fallback fail-closed
  与重试上限状态。
- Markdownlint、链接检查、治理合同、CodeGraph、`git diff --check`、业务测试、外部阻断和剩余风险。
- `git status --short`、commit、push、PR、merge 和 Close 是否执行。

默认模式完成报告后停止，等待用户审核。
