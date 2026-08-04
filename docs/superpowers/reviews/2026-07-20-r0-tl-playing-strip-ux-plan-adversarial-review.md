# 计划对抗审查：R0-TL-PLAYING-STRIP-UX（播放中胶片空槽 UX）

**修订历史:**

- V2 (2026-07-20): 独立计划对抗**复审** Agent（`cursor-grok-4.5-high-fast`，与写计划/初审开发 Agent 分离）对照计划 V2 正文独立核实 R1–R5 关闭与有无新 Critical/Required。结论见文末「复审 V2」。本轮只更新本审查文档，**未改业务源码**、**未 commit**、**未 push**。
- V1 (2026-07-20): 独立计划对抗审核 Agent（`cursor-grok-4.5-high-fast`，与写计划开发 Agent 分离）审查 `docs/superpowers/plans/2026-07-20-r0-tl-playing-strip-ux.md` V1。主工作流 `codex-engineering-workflows` → `feature-addition` 计划门禁；叠加 `code-review-and-quality`、`verification-before-completion`。对照 V48 基线对抗审查、recovery §3.0/PLAY-ZERO、`build_output/timeline_playing_strip_ux/` 基线证据。本轮只写审查文档，**未改业务源码**、**未 commit**、**未 push**。

---

## 审核结论（初审 V1，保留）

**有条件通过（0 Critical / 5 Required；附 Suggestion）。**

| 分级 | 数量 |
| --- | --- |
| Critical | **0** |
| Required | **5**（须计划 V2 正文关闭后方可进入后续内环） |
| Suggestion | **4**（不阻塞，建议吸收） |

**不得**因本审查将空槽 UX 标为用户已验收，或将 R0-THUMB-FILL / 时间线完整交付标 Closed。

---

## 审查范围与方法

| 项 | 事实 |
| --- | --- |
| 被审计划 | `docs/superpowers/plans/2026-07-20-r0-tl-playing-strip-ux.md` **V1** |
| 基线 HEAD | `git rev-parse HEAD` = `3d55f53`（与计划 §3 一致；功能父 `b5d2b9c`） |
| 进度 | `PROJECT-PROGRESS` V48：建议切片即本 ID；PLAY-A 已由选项 A 关闭；播放中空槽为开放 UX 债 |
| 权威契约 | recovery 计划 §3.0 / §3.2 / §4.1；AGENTS 时间线硬门禁 |
| 既有裁定 | `2026-07-20-timeline-baseline-adversarial-review.md`：选项 A 生效；M2 空槽观感债；禁止复活 owned-pause SEEK |
| 基线证据 | `build_output/timeline_playing_strip_ux/`：`logcat_play_32s_v2.txt` 0 字节；`session_notes.md` 代理「倾向可接受」+ **须用户目视**；`screenshot_playing.png` 为 0 字节失效截图 |
| 源码抽查 | codegraph：`maybeSchedulePlayingLookaheadFill` 永久 no-op；`drawFilmstrip` 空槽仅 `slotEmptyPaint`；无生产 `MainGrabThumbnailProvider` |
| 技能 | `codex-engineering-workflows`（主：`feature-addition` 计划审）；`code-review-and-quality`；`verification-before-completion` |

**方法：** 按交付清单六项逐条对照计划正文；区分「代理基线观察」与「用户验收」；对分支 A/B 编码许可分别裁定。不因 Self-Review 自检表自动通过。

---

## 1. 覆盖检查表

| # | 审查项 | 结果 | 事实摘要 |
| --- | --- | --- | --- |
| 1 | 坚持选项 A / 禁止复活 PLAY-A | **Pass** | Global、§1.2、§2 IdlePlaying 禁表、分支 B「禁止假缩略图/pause-seek-grab」、回滚误引入 playing seek → hotfix；与 V48/M2 一致 |
| 2 | 分支 A（文档）/ B（最小占位）边界 | **Cond** | 范围表与 Task 1→2/3 分流清晰；但 Controller「默认不改」、Task 0「允许编码」、A2 关闭口径偏宽 → Required R1–R3 |
| 3 | 代理可接受 ≠ 用户验收；目视门禁 | **Cond** | §3 / session_notes / Task 1 均写「待用户目视」；但 Task 1「必要时」详情与 A1 冲突，且缺强制「用户结论」落盘字段 → Required R4–R5 |
| 4 | 红线：MainGrab/Scrub、第二播放器、播放中 seek 填槽、缩放零 I/O | **Pass** | 非目标与 Global 明确禁止；§2 继承 §3.0；分支 B 仅 View 绘制。H3 对缩放为「既有单测+抽检」——本切片不改 Controller 时可接受 |
| 5 | RED→GREEN、回滚、5556、文档漂移 | **Cond** | Task 2 RED→GREEN + PLAY-ZERO 重跑齐全；§7 回滚齐全；5556 剧本可用。文档关闭范围（A2）有过关风险 → R3 |
| 6 | 需求遗漏 / 性能反证 | **Pass+S** | 未遗漏 PLAY-ZERO 回归与用户选型；未开第二实例/预生成缩略图旁路。Suggestion：hatch 分配、截图失效说明、文件名口径 |

---

## 2. 选项 A / PLAY-ZERO（专项）

| 检查 | 判定 |
| --- | --- |
| 是否默认或暗示复活 PLAY-A / owned-pause SEEK | **否** |
| IdlePlaying 是否仍允许 pause/seek/grab 填槽 | **否**（§2 明确禁止） |
| 分支 B 是否允许「为出图」增加 seek/grab | **否**（B1/禁止段） |
| 停播复现升级路径 | **有**（§2 → 停 UX、开 hotfix；仍须 PLAY-ZERO） |
| 与 recovery §3.0 / Task A 契约冲突 | **无** |

**裁定：** 选项 A 坚持成立；本计划不构成 PLAY-A 复活通道。

---

## 3. 分支 A / B 边界与验收

### 3.1 清晰处

- 分支 A：用户确认可接受 → 仅文档；**零** `TimelineStripView` / `TimelineController` 业务 diff（A3）。
- 分支 B：用户确认不可接受 → 仅空槽绘制 + Robolectric；推荐 1px 边框方案；H1 重跑。
- Task 1 为两分支共同前置选型门禁。

### 3.2 模糊处（Required）

见 §5 R1–R5。核心风险不是「会写 PLAY-A」，而是执行 Agent 可能：

1. 把代理「倾向可接受」写成用户关；
2. 把「播放中空槽 UX」写成整项 `R0-THUMB-FILL` / 时间线交付 Closed；
3. 在 Task 1 完成前进入 Task 2 改码，或误改 `TimelineController`。

---

## 4. 基线证据核对（verification-before-completion）

| 证据 | 状态 | 审查意见 |
| --- | --- | --- |
| HEAD `3d55f53` | **确认** | 与仓库一致；PROGRESS「当前基线」表仍写 `b5d2b9c` 属文档滞后，计划 §3 已说明功能父，可接受 |
| 全量单测+APK | **计划声称 SUCCESS** | 本审查未复跑（只审计划）；进入编码/关文档前须新鲜复跑 |
| `logcat_play_32s_v2.txt` 0 字节 | **确认** | PLAY-ZERO 弱旁证成立（过滤窗无 fill/seek） |
| `logcat_play_35s.txt` | **确认有内容** | 含加载段 mpv 日志；计划称无 fill 字符串——与 session_notes 一致（本审查未全文扫字符串） |
| 空槽代理评估 | **非用户验收** | session_notes 明确「须用户目视」；截图注明迷你条可能被遮挡 |
| `screenshot_playing.png` 0 字节 | **失效** | 计划未点名；不得作验收证据（Suggestion S1） |

---

## 5. 分级问题清单

### Critical

无。

### Required（计划 V2 必须关闭）

| ID | 问题 | 影响 | 关闭要求（写入计划正文） |
| --- | --- | --- | --- |
| **R1** | §1.3 `TimelineController` 写「**默认不改**」 | 执行 Agent 可能以「必要修复」为由改 playing 调度 | 改为：**本切片 UX 路径绝对禁止**改 `TimelineController`（含新增 playing 调度/门禁）。仅 §2 停播 hotfix 可另开 `code-review-bugfix` 计划，**不得**并入本切片分支 B |
| **R2** | Task 0 Step 3 / §9「允许编码」未区分分支 | 复审通过后可能跳过 Task 1 直接改 `TimelineStripView` | 门禁改为：①复审关闭 Required → 仅允许 **Task 1 用户目视**；②用户确认可接受 → **仅文档（分支 A），禁止业务编码**；③用户确认不可接受 → **才允许分支 B 编码** |
| **R3** | A2「R0-THUMB-FILL 播放中 UX 债 Closed」口径过宽 | 可能被写成整项 R0-THUMB-FILL / 时间线交付 Closed，与 V48「不得完整交付 Closed」冲突 | A2/Task 3 钉死：只关闭「**播放中空槽观感**」子债；**禁止**关闭整项 R0-THUMB-FILL、禁止标时间线完整交付 / Task E 4.1–4.4 Closed；PLAY-ZERO 与 A/D 弱旁证表述保持 |
| **R4** | Task 1 Step 1「**必要时**点开详情」与 A1「迷你/**详情**」矛盾 | 可能只看迷你条就关分支 A | Task 1：**必须**在 5556 展开详情条并目视后再问用户；A1 两栏均不可省略 |
| **R5** | 缺少强制落盘的「用户结论」防伪字段 | 代理「倾向可接受」可能被抄进 PROGRESS 当用户确认 | Task 1 / `session_notes.md` 增加必填：用户结论: 可接受\|不可接受 + 日期/原话摘要；**空或仍为代理评估时禁止执行 Task 2/3**；禁止用 §3「倾向可接受」满足 A1 |

### Suggestion（不阻塞）

| ID | 建议 |
| --- | --- |
| **S1** | 在 §3 / §5.1 注明 `screenshot_playing.png` 0 字节失效；验收以用户真机目视 + 有效 `screenshot_*_v2/pull/detail` 为准 |
| **S2** | 采集剧本输出名 `logcat_play_32s.txt` 与基线 `logcat_play_32s_v2.txt` 对齐，避免 Agent 误判缺证据 |
| **S3** | 分支 B 若选 diagonal hatch：禁止每帧 `Path()` 分配；复用成员 Path/Paint；禁止为占位引入额外 `invalidate` 循环（已有动画禁令可扩一句） |
| **S4** | Self-Review「无 TBD」与 B1「Task 2 选定一种」略矛盾；可改为「候选集合封闭（边框/hatch/省略号三选一），无开放 TBD」 |

---

## 6. 性能与反证

| 风险 | 计划态度 | 审查 |
| --- | --- | --- |
| 播放中再引入 pause/seek/grab | 全面禁止 + H1 重跑 | **足够** |
| 空槽视觉导致主线程尖峰 | 禁动画/invalidate 风暴 | **基本足够**；建议吸收 S3 |
| 缩放零 I/O 被本切片破坏 | 不改 Controller；H3 既有单测 | **可接受**（分支 B 仅 draw） |
| 用假缩略图/第二播放器「补观感」 | 非目标明确否决 | **足够** |

未发现计划内建的性能反证漏洞（不会用「空槽更好看」合理化 PLAY-A）。

---

## 7. 门禁裁定：是否允许进入编码

| 路径 | 是否允许 | 条件 |
| --- | --- | --- |
| **现在立即业务编码** | **否** | Required R1–R5 未关；Task 1 用户目视未完成 |
| **计划 V2 关闭 R1–R5 后** | **仅 Task 1** | 允许真机展示与记录用户结论；仍禁止改业务码 |
| **分支 A（文档关闭）** | **允许文档**；**禁止业务编码** | Task 1 用户结论=可接受 + A1–A3；PROGRESS 仅关「播放中空槽观感」子债（R3） |
| **分支 B（最小占位改码）** | **有条件允许** | Task 1 用户结论=不可接受 + 计划 V2 已关 R1–R5；仅 `TimelineStripView`（+绘制单测/必要 dimen）；绝对不改 Controller playing 路径；RED→GREEN + 5556 H1 重跑 |
| **commit / push** | **否**（本审查轮次） | 待后续内环⑥⑦ + 用户授权 |

---

## 8. 对开发 Agent 的下一步（计划 V2 最小补丁清单）

1. 硬化 Controller 禁改（R1）与编码门禁分层（R2）。
2. 收窄 A2/Task 3 文档关闭口径（R3）。
3. Task 1 强制详情条 + `用户结论` 必填（R4/R5）。
4. （建议）吸收 S1–S4。
5. 文首修订历史标记 **V2：计划对抗审查有条件通过项已关闭**；再进入 Task 1。

---

## 9. 审查 Agent 声明（初审 V1）

- 未修改业务源码（`github/mpv-android` 等）
- 未 commit、未 push
- 仅新增本审查文档
- 模型：`cursor-grok-4.5-high-fast`
- 与撰写被审计划的开发 Agent 分离

---

## 复审 V2（2026-07-20）

### 复审结论

**通过（0 Critical / 0 新 Required；初审 R1–R5 均在计划 V2 正文关闭）。**

允许进入 **Task 1（用户目视）**；**仍禁止**业务编码与分支 B 改码，直至 Task 1 `用户结论=不可接受` 合法落盘。分支 A 仅文档；分支 B 仅 `TimelineStripView`（+绘制单测），绝对不改 `TimelineController`。

| 分级 | 数量 |
| --- | --- |
| Critical | **0**（新） |
| Required | **0**（新）；初审 R1–R5 **全部 Closed** |
| Suggestion | **1**（不阻塞，见下） |

### 复审范围与方法

| 项 | 事实 |
| --- | --- |
| 被审计划 | `docs/superpowers/plans/2026-07-20-r0-tl-playing-strip-ux.md` **V2** |
| 初审 | 本文档 V1（有条件通过；R1–R5） |
| 方法 | 不采信文首闭环表自标 Closed；按初审关闭要求逐条回读 Architecture / Global / §1–§9 / Task 0–3 正文；检索残留「默认不改」「必要时」「允许编码」等措辞；对照 `session_notes.md` 确认代理评估仍非验收 |
| 业务码 / git | **未改**业务源码；**未** commit / push |

### R1–R5 关闭核实表

| ID | 初审关闭要求（摘要） | V2 正文证据（非仅映射表） | 复审判定 |
| --- | --- | --- | --- |
| **R1** | Controller 绝对禁改；停播 hotfix 另开计划，不得并入分支 B | Architecture「绝对禁止改 TimelineController」；Global 同；§1.2「以任何理由」禁改；§1.3 表「绝对禁止修改」+ 不得并入分支 B；§2 停播→另开 hotfix；Task 2 Forbidden / Interfaces「零 Controller diff」；§7/§9 | **Closed** |
| **R2** | 复审后仅 Task 1；可接受→仅文档；不可接受→才允许分支 B | Task 0 Step 3「仅允许进入 Task 1≠允许分支 B」；Task 1 前置禁业务改码；Task 2 硬前置「用户结论=不可接受」；§9 分层 1–4 | **Closed** |
| **R3** | 只关「播放中空槽观感」子债；禁整项 R0-THUMB-FILL / 时间线完整交付 / Task E 4.1–4.4 | §1.2 非目标；A2；Task 3 Step 1 钉死禁止整项关闭 | **Closed** |
| **R4** | 详情条强制用户目视；不可「必要时」省略 | A1 两栏均不可省略；Task 1 Step 1「必须展开详情」+ 明示不可「必要时」；§4.4 V3/V4；§5.1 详情 screencap 注释 | **Closed** |
| **R5** | `用户结论` 必填；禁代理「倾向可接受」顶替 A1；空结论禁 Task 2/3 | §3 标明代理非验收；A1 禁代理满足；Task 1 Step 2–4 模板 + 门禁；§4.4 V6 | **Closed** |

残留措辞检索：正文无「默认不改」；「必要时」仅出现在 Task 1「不可『必要时』省略详情」的否定句；无复审后笼统「允许编码」。S1–S4 已吸收（失效截图、logcat `*_v2`、hatch 禁每帧 Path、B1 封闭三选一）。

### 新 Critical / Required

**无。**

### 新 Suggestion（不阻塞）

| ID | 建议 |
|---|---|
| **S5** | §1.1 范围表写分支 B「及必要 dimen」，与 Global / §1.3 / Task 2 Files / §9（仅 `TimelineStripView` + 绘制单测）略不一致。执行前建议统一为：禁止改槽几何相关 dimen；若边框用代码常量则删「必要 dimen」字样，避免 Agent 误改条高/槽宽 |

### 门禁裁定（复审后）

| 路径 | 是否允许 | 条件 |
| --- | --- | --- |
| **现在立即业务编码** | **否** | Task 1 用户目视未完成 |
| **Task 1（用户目视）** | **是** | 5556 迷你+详情强制目视；`session_notes.md` 必填 `用户结论`；仍禁改业务码 |
| **分支 A（文档关闭）** | **有条件** | `用户结论=可接受` + A1–A3；仅关「播放中空槽观感」子债（R3）；**禁止业务编码** |
| **分支 B（最小占位改码）** | **有条件** | `用户结论=不可接受` 已落盘；仅 `TimelineStripView`（+绘制单测）；**绝对不改** `TimelineController`；RED→GREEN + 5556 H1 重跑 |
| **commit / push** | **否**（本复审轮次） | 待后续内环⑥⑦ + 用户授权 |

### 复审 Agent 声明

- 未修改业务源码（`github/mpv-android` 等）
- 未 commit、未 push
- 仅更新本审查文档（追加复审 V2；保留初审全文）
- 模型：`cursor-grok-4.5-high-fast`
- 与撰写计划 V2 的开发 Agent、初审 Agent 分离（独立复审）
