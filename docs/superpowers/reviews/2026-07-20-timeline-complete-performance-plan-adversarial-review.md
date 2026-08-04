# 计划对抗审查：时间线完整功能与性能修复

**修订历史:**

- V1 (2026-07-20): 独立对抗审查 Agent（`cursor-grok-4.5-high-fast`）对 `docs/superpowers/plans/2026-07-20-timeline-complete-performance-recovery.md` V1 做完整计划审查；基线 `2be5cc9`；主工作流 `code-review-bugfix` + `performance-optimization` / `verification-before-completion` 覆盖。本轮只审计划，未改业务源码、未 commit、未 push。
- V2 (2026-07-20): 独立对抗**复审** Agent（`cursor-grok-4.5-high-fast`，与计划修订开发 Agent 分离）核对计划 V2 对初审 C1/R1–R6 的关闭是否在正文成立；抽查源码/codegraph 与 `PROJECT-PROGRESS` V40。本轮只更新本审查文档，未改业务源码、未 commit、未 push。

---

## 复审 V2（计划修订后）

## 复审结论

**通过（可进入开发；附非阻塞 Suggestion）。**

- 原 Critical C1：**已关闭**
- 原 Required R1–R6：**均已关闭**
- 新发现 Critical：**0**
- 新发现 Required：**0**
- 新 Suggestion：**3**（不阻塞）

因此允许进入内环④编码（仍须遵守计划 §7.0 门禁勾选——V40 已满足其事实要求——并按 A→E 串行、RED→GREEN、5556 真机门禁）。

## 复审范围与方法

| 项 | 事实 |
| --- | --- |
| 被审计划 | `docs/superpowers/plans/2026-07-20-timeline-complete-performance-recovery.md` **V2**（文首修订历史已确认） |
| 初审 | 本文 V1：有条件通过（Critical 1 + Required 6）；禁止编码 |
| 基线 | `git rev-parse HEAD` = `2be5cc9` |
| 进度 | `docs/PROJECT-PROGRESS.md` **V40**：HEAD=`2be5cc9`；计划待复审 / 禁止编码；未谎称开发开工或真机 Closed |
| 技能 | `code-review-and-quality`、`performance-optimization`、`verification-before-completion`、`codex-engineering-workflows`（`code-review-bugfix`） |
| 源码抽查 | codegraph：`beginDensityGesture`（`dispatchRestore=true`）、`beginScrub`（`false`）、`endDensityGesture`（restore 后无条件 `maybeScheduleIdleFill`/`maybeSchedulePausedAdjacentFill`）、`IdleCurrentFrameFillScheduler.decide`（`!paused` 仍可 grab）、`zoomByDeltaSpan` / `onScale`、`TimelineSeekCoordinator.end/cancel` |

**方法：** 逐条对照初审 C1/R1–R6，要求关闭证据落在计划**正文**（非仅 §9 映射表）；并检查是否引入新的 Critical/Required。不因映射表自评「已关闭」自动通过。

## 原 C1 / R1–R6 关闭状态表

| ID | 初审问题摘要 | 复审判定 | 正文关闭证据（非仅映射表） | 说明 |
| --- | --- | --- | --- | --- |
| **C1** | 松手补图时序/混合条件自相矛盾 | **已关闭** | §3.0 唯一权威时序（先 restore → cache-only refresh×1 → 仅仍暂停才 Fill）；明确禁止「先 SafeIdleFill 再 restore」；§2.2 / §3.2 相位图 / §4.4 / §5.3 / Task C·D 均回指 §3.0；`refreshSlots ≠ SEEK-B` | 与现码 `endDensityGesture` 缺陷方向一致；实施路径可执行 |
| **R1** | 缩放起手 `dispatchRestore=true` 可发 restore seek | **已关闭** | §2.1 H-ZOOM-BEGIN-SEEK；§3.2 `PinchZooming` 起手 abandon + `dispatchRestore=false`；Task C Step 2–3 RED（begin→end `zoomSeekCount==0`） | 基线 L348 仍为 `true`，计划把修复钉在 Task C，口径正确 |
| **R2** | 编码前须外环 2 同步进度 | **已关闭** | 计划 §2.4 + **§7.0** 门禁与文案草案；工作区 `PROJECT-PROGRESS` **V40** 已写入 HEAD=`2be5cc9`、PLAY-A 将被取代、R0-2 手感重开、待复审/禁止编码 | V40 为最小同步，未写成「已完成/已开工」；进入 Task A 前勾选 §7.0 即可 |
| **R3** | Task B 可能虚构 RED | **已关闭** | Task B「RED 策略」表：锁定回归 / 可证伪才 Expected RED / 无单测可红则 5556 门禁；禁止为过 RED 削弱断言 | 与 verification-before-completion 一致 |
| **R4** | R0-2 deltaSpan 与速度模型冲突 | **已关闭** | Global Constraints 契约优先级；§3.1 P3 重开手感；§6.1 废止清单；Task C 退役热路径 `zoomByDeltaSpan`；进度 V40/R0-2 表已标重开 | 旧 Closed 退出条件不再阻挡 Task C |
| **R5** | 零副作用计数口径不清 | **已关闭** | §5.1 计入/排除表；§4.1 / §5.3 / Task A 引用该口径；手势合法 pause 与 SEEK-B 明确排除 | A/E 真机「0」可证伪且不会被合法 pause 误杀 |
| **R6** | Task A/D 门禁边界不清 | **已关闭** | Task A「边界」禁止完整 `canFillThumbnails()`；Task D「独占」统一门禁并将 A 的 `!paused` 短路收束；顺序 A→D 串行 | 降低双改 `TimelineController` 与平行门禁风险 |

## 验收契约 / 状态机 / TDD / 回滚 / 零副作用 / 安全迁移（复审抽查）

| 检查项 | 结果 |
| --- | --- |
| 完整契约 4.1–4.4 | **完整**；4.3/4.4 已与 §3.0 对齐 |
| 状态机 | **完整**；§3.0 权威 + §3.2 相位表；`OwnedPlayLookahead` 删除 |
| RED→GREEN | **完整**；A/C/D 有明确 RED；B 禁止虚构 RED |
| 回滚 | **完整**；§6 / §8 前向 commit + `revert`；禁 rewrite |
| 正常播放零 pause/seek/grab | **完整**；Global + §4.1 + §5.1 口径 + Task A |
| 缩放零 seek（含起手） | **完整**；R1 已纳入 Task C |
| 安全迁移自 `2be5cc9` | **完整**；禁 reset/rebase/删历史 |
| 真机缺口诚实性 | **保持**；不得假装本轮已验收；媒体约束 4K SMB 已写入 A/B/C/E |

## 源码抽查：V2 对现状描述仍准确

| 计划断言（V2） | 核对 | 判定 |
| --- | --- | --- |
| H-PLAY-A / H-IDLE-PLAY / H-ZOOM-DELTA | 与 V1 抽查一致；仍成立 | **准确** |
| H-ZOOM-BEGIN-SEEK：`beginDensityGesture` `dispatchRestore=true` | `TimelineController` L348 | **准确** |
| Scrub 起手 `dispatchRestore=false` | `beginScrub` L326 | **准确** |
| `endDensityGesture` 现码在 restore 后无条件调度 Idle/SEEK-B | L359–365 | **准确**（正是 §3.0 要修的） |
| 无生产 velocity API；热路径 `zoomByDeltaSpan` | `TimelineStripView.applyPendingZoomFrame` | **准确** |

## 新发现（复审）

### Critical / Required

无。

### Suggestion（不阻塞编码）

| ID | 建议 |
| --- | --- |
| S5 | §3.2 写 Scrubbing↔PinchZooming「互斥」，但 Task B/C 未点名策略（拒绝第二手势 / `cancelScrub` / 仅 `suspendPreview`）。验收已要求 Pinch 期零 seek，建议在 Task C 补一句默认策略 + 可选 RED，避免叠加手势歧义。 |
| S6 | Exact/`cancel` 的 `restorePlayback` 与 §3.0 步骤②在异步 confirm 上的先后，可在 Task B/D 用一句话钉死「fill 调度不得早于 Exact confirm + snapshot restore」。 |
| S7 | §7.0 勾选可直接对照已存在的进度 **V40** 事实，避免复审通过后再重复改一版进度文案。 |

初审 S1–S4 已在计划 V2 正文吸收，复审确认，不再重开为 Required。

## 进度文档 V40 核对

| 检查 | 结果 |
| --- | --- |
| HEAD=`2be5cc9` | **是** |
| V38/V39 已入库表述 | **是** |
| PLAY-A 将被本计划取代 | **是** |
| 未把未做真机写成 Closed | **是** |
| 状态为待复审 / 禁止编码 | **是** |
| 未谎称业务开发已开工 | **是**（仅文档同步） |

V40 中「计划关闭 C1/R1–R6」属开发侧自检表述；**以本复审结论为准**（现确认关闭成立）。

## 门禁裁定（复审后）

| 动作 | 是否允许 |
| --- | --- |
| 进入内环④编码（Task A→E） | **是** |
| 跳过 §7.0 勾选 | **否**（对照 V40 勾选即可） |
| 跳过 RED→GREEN / 5556 真机 | **否** |
| 本审查轮次 commit / push | **否**（未授权） |

## 复审 Agent 声明

- 未修改业务源码（`github/mpv-android` 等）
- 未 commit、未 push
- 仅更新本审查文档（追加 V2 复审）
- 模型：`cursor-grok-4.5-high-fast`

---

## 初审 V1（历史保留）

> 以下为 2026-07-20 初审原文结论与分级问题，供对照。复审结论见上文「复审 V2」。

## 审核结论（V1）

**有条件通过（修订计划 Mandatory 项后可进入开发；修订复审前禁止编码）。**

- Critical：1
- Required：6
- Suggestion：4

存在 Critical / Required，故不得标为「通过」。计划方向正确、硬门禁与真机缺口表述大体诚实，但状态机/补图时序自相矛盾、缩放起手 seek、进度事实源冲突、Task B RED 可伪证等必须先改计划。

## 审查范围与方法（V1）

| 项 | 事实 |
| --- | --- |
| 被审计划 | `docs/superpowers/plans/2026-07-20-timeline-complete-performance-recovery.md` V1 |
| 基线 | `git rev-parse HEAD` = `2be5cc9`（迷你条补图 + 播放中单槽 lookahead） |
| 技能 | `code-review-and-quality`、`performance-optimization`、`verification-before-completion`、`codex-engineering-workflows`（`code-review-bugfix`） |
| 源码核对 | codegraph status/sync + explore/node：`maybeSchedulePlayingLookaheadFill`、`IdleCurrentFrameFillScheduler.decide`、`zoomByDeltaSpan` / `TimelineStripView.onScale`、`beginScrub` / `beginDensityGesture` / `endDensityGesture`、`TimelineSeekCoordinator`、`MpvCurrentFrameThumbnailSource` |
| 审计证据 | `build_output/timeline_complete_audit_2026-07-20/`（README + `logcat_baseline_dump.txt` 非空；`logcat_play_window_18s.txt` 0 字节） |
| 格式参考 | `docs/superpowers/reviews/2026-07-19-r0-5b-adversarial-review.md` |

## 十维覆盖表（V1）

| # | 纬度 | 结果 | 事实摘要 |
| --- | --- | --- | --- |
| 1 | 需求遗漏 | **Fail→Required** | 完整契约 4.1–4.4 覆盖面够；但松手补图条件与状态图矛盾，缩放起手 cancel-restore seek 未纳入门禁；R0-2「保持 deltaSpan」未显式废止 |
| 2 | 性能反证 | **Pass（附 Required）** | 明确禁止「单测绿=流畅」；目标指标可证伪；计数器定义须排除手势/用户 pause，否则 A 片真机门禁可被误测 |
| 3 | 主播放器状态机 | **Fail→Critical** | 提出 `TimelineInteractionPhase` 方向正确；§3 图与 §2.2 / §4.4 / Task D 对 SafeIdleFill 时序与条件不一致 |
| 4 | seek 竞态 | **Fail→Required** | Scrub `abandon` 填槽正确；缩放 `beginDensityGesture` 仍 `cancelPausedAdjacentFill(dispatchRestore=true)`，起手可发 restore seek |
| 5 | 缩略图 I/O | **Pass（附 Required）** | 正常播放禁 grab/PLAY-A 删除与源码根因一致；A/D 边界须钉死 `canFillThumbnails` 归属 |
| 6 | 缩放事件与显示帧 | **Pass** | 基线确认为 `deltaSpan` 累加 + 每显示帧消费一次；Task C 改速度模型与帧协调合理 |
| 7 | SMB 4K 回归 | **Pass（附 Suggestion）** | 契约与 E 门禁含 4K SMB；A/B 切片证据步骤宜显式写媒体约束 |
| 8 | UI 连续性 | **Pass** | 禁 Bitmap 遮罩/第二播放器/screenshot-raw；稀疏刻度不得消失；黑屏/游标乱跳有验收句 |
| 9 | 文档漂移 | **Fail→Required** | 计划 §2.4 诚实记录漂移，但编码前未强制外环 2：`PROJECT-PROGRESS` 仍写 HEAD `f14b607` +「下一步 commit V38+V39」 |
| 10 | 回滚 | **Pass** | 前向 commit / `git revert` / 禁 rewrite；与 AGENTS 一致 |

## 源码抽查：计划对 `2be5cc9` 现状描述（V1）

| 计划断言 | 核对 | 判定 |
| --- | --- | --- |
| H-PLAY-A：`maybeSchedulePlayingLookaheadFill` → `setPaused(true)` → seek/grab/restore | `TimelineController.kt:747+` 确有 owned pause + `beginPausedFillSeek` | **准确** |
| H-IDLE-PLAY：`decide(!paused)` 仍可 `shouldGrab` | `IdleCurrentFrameFillScheduler.kt:45–60` 播放换桶可 grab | **准确** |
| H-ZOOM-DELTA：`zoomByDeltaSpan`，无 velocity API | `TimelineCoordinateModel` / `TimelineStripView.onScale` 仅 `currentSpan-previousSpan`；无 `TimelineInteractionPhase` | **准确** |
| 拖动：`PREVIEW_INTERVAL_MS=500` + `DisabledPreviewProvider` | 常量与 Provider 存在；预览非 grab | **准确** |
| 正常播放禁 pause/seek/grab（目标） | Global Constraints §4.1 写清 | **计划目标清晰** |
| 真机交互未完成 | README：前台 `FileBrowserActivity`；18s 窗口空；双指/拖动未采 | **诚实，未假装验收通过** |
| 缓冲 dump 含 idleFill + pausedFill + lavf seek | `logcat_baseline_dump.txt` 可见 `idleFill` / `pausedFill` / `stream level seek` / screenshot 路径 | **支持结构性根因**（本窗口未见 `playFill` 字符串，属采集缺口，非假证据） |

## 分级问题（V1）

### Critical

| ID | 问题 | 影响 | 计划修订要求 |
|---|---|---|---|
| C1 | **松手后补图时序/条件自相矛盾** | 实施者若按 §3：`PinchZooming → SafeIdleFill? → restore`，或按 §4.4「拖动结束后安全空闲」无「仍暂停」限定，可能在缩放松手、拖动松手后于仍暂停窗口启动 Idle/SEEK-B，造成长暂停与 SMB seek，直接违背「正常播放零打断 / 松手恢复原播放」 | 统一为单一权威规则（与现码 `endDensityGesture` 及 Task D Step2 对齐）：**(1) 先恢复 snapshot 的 play/pause；(2) 仅当恢复后仍为用户暂停（或等价 IdlePaused）才允许 grab/SEEK-B；(3) 原播放中松手：只允许一次 cache-only `refreshSlots`，禁止 fill seek/grab**。同步改写 §3 状态图、§2.2「松手后」行、§4.4、§5.3「松手后 refreshSlots」含义（refresh ≠ SEEK-B） |

### Required（修订复审前禁止编码）

| ID | 问题 | 影响 | 计划修订要求 |
| --- | --- | --- | --- |
| R1 | 缩放起手可发 restore seek | `beginDensityGesture` 调用 `cancelPausedAdjacentFill(dispatchRestore=true)`，与 Scrub 的 `dispatchRestore=false` 不一致；若 PLAY-A/SEEK-B 进行中捏合，起手 seek，违反 AGENTS「缩放期间零 seek」 | Task C（或 A 前置清理）写明：进入 `PinchZooming` 时 **abandon** 填槽、不 dispatch restore seek；并加 RED：缩放 begin→end 期间 `seekCommandCount==0`（含起手/松手，cache refresh 除外） |
| R2 | 编码前必须外环 2 同步进度 | `PROJECT-PROGRESS.md` 仍写 HEAD `f14b607`、V38/V39「未 commit」、下一动作「一并 commit lookahead」；与基线 `2be5cc9` 及本契约废止 PLAY-A 冲突，后续 Agent 会走错切片 | 在 Task A 编码前增加门禁步骤：外环 2 更新进度——HEAD=`2be5cc9`；V38/V39 已入库；**PLAY-A 契约被本计划取代**；下一切片=本计划 A→E；不得把未做真机验收写成 Closed |
| R3 | Task B 可能虚构 RED | `PREVIEW_INTERVAL_MS=500` 与「Scrub 零 grab」在基线多半已成立；按计划写「Expected RED」会迫使开发削弱测试或空改代码 | B 必须区分：**锁定回归**（基线已绿则保持绿）vs **预期失败用例**（须点名基线失败行为，例如 fill 与 scrub 互斥缺口、超时未释放等）。若无单测可红，B 定义为「互斥加固（若有）+ 5556 证伪门禁」，禁止为过 RED 而改契约 |
| R4 | R0-2 Closed 与 Task C 速度模型冲突未写清 | 进度 V11/R0-2 退出条件写「保持 deltaSpan 线性」；C 要退役热路径 `zoomByDeltaSpan`。Agent 可能「保回归」拒绝 C 或双轨并存 | 计划增加「契约优先级」：本计划 **重开 R0-2 手感维度**；旧 deltaSpan 退出条件废止；保留 deltaSpan 仅作对比/单测旁路，生产手势走速度 API；真机仍须真实双指 |
| R5 | 「Controller 主动」零副作用计数定义不清 | Scrub/Pinch 合法 `setPaused(true)`；若计入 `playingPathSetPausedCount`，A/E 真机永远无法 0 | 钉死：`IdlePlaying` 下由 lookahead/Idle/fill 触发的 pause/seek/grab 计数；**排除**用户按键、Scrub/Pinch 起止、Exact commit、用户暂停后的 SEEK-B |
| R6 | Task A / D 边界可执行性不足 | A 已要求 `!paused → shouldGrab=false` 并删 PLAY-A；D 再引入 `canFillThumbnails()`，易重复改 `TimelineController` 或 A 留下临时后门 | 明确：**A** 只删除/短路 PLAY-A + Idle 播放禁 grab + 翻转相关测试；**D** 独占统一 `canFillThumbnails()`（含 scrub/pinch/post-commit），A 不得另造平行门禁；共享文件仍串行 A→B→C→D |

### Suggestion（V1）

| ID | 建议 |
| --- | --- |
| S1 | 将 `enum TimelineInteractionPhase` + `assertAllowed` 明确落入 Task A（骨架）或独立小步，避免 A–D 继续堆布尔标志 |
| S2 | Task A/B/C 的 5556 步骤均写明「1× 4K SMB 真实媒体」，与 E 对齐，避免用本地短片代替 |
| S3 | 可选 PLAY-A `BuildConfig` 灰度与「最终删除死代码」二选一写清默认路径；避免半删半留 |
| S4 | 基线 dump 无 `playFill` 行时，前后对比应以 `set property: pause` 无 owned 模式 + `idleFill=0` + 无邻槽 `pausedFill` 链为准，并在采集剧本中强制前台 `MPVActivity` |

## 专项核对（V1）

| 检查项 | 结果 |
| --- | --- |
| 是否明确禁止正常播放路径 pause/seek/grab | **是**（Global Constraints + §4.1）；实施时需按 R5 收紧计数口径 |
| `2be5cc9` 安全迁移（禁 reset/rebase/删历史） | **是**（§6 / §8）；回滚用 `revert` |
| 真机采集缺口是否诚实；有无把替代证据写成验收通过 | **诚实**；明确交互未采、不得假装本轮已验收；替代证据标为源码+旧 reviews |
| 内环 A–E、RED→GREEN、依赖顺序 | **大体可执行**；须先消化 C1/R1–R6 |
| 时间线硬门禁（主 Surface、缩放零 I/O、禁第二播放器/screenshot-raw/Bitmap 遮罩） | **计划正文已覆盖**；R1 补缩放起手 seek |

## 已确认优点（V1，不阻塞）

1. 目标与 PLAY-A 计划对立时，明确以本契约 + AGENTS 硬门禁为准。
2. 性能节写明不得以单测绿推断流畅；⑤⑥ 须附 5556 证据目录。
3. 共享 `TimelineController.kt` 禁止并行；顺序 A→E。
4. 不碰 libsmb2 / 不复活 `MainGrabThumbnailProvider`。
5. 外环 1 完成定义正确保留「审查通过前禁止编码」。

## 门禁裁定（V1）

| 动作 | 是否允许 |
| --- | --- |
| 修订计划（消化 C1 + R1–R6） | **是** |
| 修订后独立复审 | **是（必须）** |
| 进入内环④编码 | **否**（待复审通过） |
| commit / push | **否**（本审查轮次未授权） |

**复审最低标准：** Critical=0 且 Required=0（或逐条写明已并入计划正文的对应段落）；Suggestion 可不阻塞。

## 审查 Agent 声明（V1）

- 未修改业务源码（`github/mpv-android` 等）
- 未 commit、未 push
- 仅新增本审查文档
- 模型：`cursor-grok-4.5-high-fast`
