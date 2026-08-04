# Task D `R0-TL-THUMB-SAFE` 对抗审查

**修订历史:**

- V1 (2026-07-20): 独立对抗审查 Agent（`cursor-grok-4.5-high-fast`，与实施切片 D 的开发 Agent 分离）审查未提交工作区改动（含已通过的 A/B/C 叠层）；主工作流 `code-review-bugfix` + `performance-optimization` / `verification-before-completion` 覆盖。本轮只新增本审查文档，未改业务源码、未 commit、未 push；未启动切片 E。

---

## 审核结论

**通过（可进入切片 E；附非阻塞 Suggestion）。**

| 分级 | 数量 |
| --- | --- |
| Critical | **0** |
| Required | **0** |
| Suggestion | **5** |

- 代码层面：`canFillThumbnails()` 已成为 Idle / SEEK-B / 松手路径的统一权威；`treatAsPaused` 无法绕过 Scrub/Pinch/exact/operating；原播放松手（pinch / scrub Exact confirm·fail）恢复播放后零 fill；用户暂停与「松手仍暂停」允许补图；A/B/C 相关单测复跑绿。
- **未 assemble / 未重装 5556 / 未做 4K SMB 暂停补图目视**：不阻塞开启 E（E 自身 Step 1 含 assemble+真机完整门禁），但**阻塞**将 Task D 标为「验收通过 / Closed」。
- 单测绿 ≠ 真机补图时序/零副作用；本审查通过仅放行「开发路径可串行进入 E」。

---

## 审查范围与方法

| 项 | 事实 |
| --- | --- |
| 切片 | Task D `R0-TL-THUMB-SAFE`（计划 `2026-07-20-timeline-complete-performance-recovery` **V6**） |
| 基线 HEAD | `2be5cc9`；工作区叠 A+B+C+D，均未 commit |
| 进度 | `PROJECT-PROGRESS` **V44**：诚实写明未过⑥、未装真机、不得标 D Closed |
| 开发自检 | `docs/superpowers/reviews/2026-07-20-r0-tl-thumb-safe-dev-selfcheck.md` **V1** |
| A/B/C 对抗审查 | Play-Zero / Scrub-Surface / Zoom-Velocity 均为 **通过**（可开下一切片） |
| 技能 | `code-review-and-quality`、`performance-optimization`、`verification-before-completion` |
| codegraph | `codegraph_explore`：`canFillThumbnails` / `maybeScheduleIdleFill` / `maybeSchedulePausedAdjacentFill` / `endDensityGesture` / `confirmExactSeek` / `failExactSeek` / `onHostPauseChanged` |
| 复跑单测 | `--rerun-tasks`：`TimelineThumbSafeFillGateTest`、`TimelineIdleThumbnailFillTest`、`TimelinePausedAdjacentFillTest`、`TimelineControllerScrubTest`、`TimelinePinchZoomZeroSideEffectTest`、`TimelinePlayingPathZeroSideEffectTest`、`IdleCurrentFrameFillSchedulerTest` → **BUILD SUCCESSFUL**（约 30s） |

**方法：** 对照计划 Task D / §3.0 / A/D 边界与硬条件；源码抽查门禁可达路径与绕过面；核对 RED 用例是否可证伪；核对文档是否把未做真机/⑥写成 Closed；复跑 D+A/B/C 相关单测。

---

## 覆盖表（本轮必查项）

| # | 覆盖项 | 结果 | 事实摘要 |
| --- | --- | --- | --- |
| 1 | 补图门禁是否可被绕过 | **Pass** | Idle/SEEK-B 入口均先 `canFillThumbnails`；`treatAsPaused=true` 仍被 density/scrub/exact/operating 拒绝；`onHostPauseChanged` 的 pause 权威不绕过手势门禁；SEEK-B 会话内仍有 `!isPaused`/scrub/density 守护 |
| 2 | §3.0 时序（② restore → 禁播放 fill） | **Pass（附 S1）** | pinch：先 `setPaused(!wasPlaying)` 再 `if (canFill)`；scrub Exact confirm/fail：先 restore `wasPlaying` 再 refresh 调度 + `if (canFill)`；硬条件 1–4 满足。pinch 路径 fill 调度早于 Listener `scheduleUiRefresh`（微序，见 S1） |
| 3 | 播放 / scrub / pinch 零 fill | **Pass** | `TimelineThumbSafeFillGateTest.fill_blocked_whilePlayingScrubbingOrPinching` + Pinch/Scrub/PlayingPath 零副作用测试；复跑绿 |
| 4 | 原播放松手零 fill | **Pass** | pinch：`fill_blocked_afterGesture_whenRestoredToPlaying` + `TimelinePinchZoomZeroSideEffectTest`；scrub：`scrubEnd_whilePlaying_restoresPlaybackWithoutFillGrab`（ControllerScrubTest） |
| 5 | 用户暂停 / 松手仍暂停允许补图 | **Pass** | `fill_allowed_whenUserPaused_detailOrMiniVisible`；`fill_allowed_afterScrubCommit_whenStillPaused`；pinch 仍暂停路径既有测试保留 |
| 6 | A 零副作用未破坏 | **Pass** | PLAY-A 仍永久 no-op；复跑 `TimelinePlayingPathZeroSideEffectTest` 绿；playing Idle 仍 `!paused` 早退 |
| 7 | B Scrub Surface 不变量 | **Pass** | Scrub 期零 grab；`PREVIEW_INTERVAL_MS=500`；failExactSeek resume；confirm/fail 条件 fill 收束到 `canFill`；复跑 ScrubTest 绿 |
| 8 | C Zoom velocity 不变量 | **Pass** | 起手 abandon/`dispatchRestore=false` 未回退；松手条件 fill 升级为 `canFill`（严于或等于原 `isPaused`）；复跑 PinchZeroSideEffect 绿 |
| 9 | A/D 边界（独占 canFill） | **Pass** | 生产现仅一处 `canFillThumbnails`；散落 density/scrub/paused 入口条件已收束；`fillScheduler.decide` 保留热路径布尔为纵深防御，非平行权威 |
| 10 | 文档是否超前宣称 Closed | **Pass** | V44 / 计划 V6 / 自检 V1 一致：开发落地、未过⑥、未装真机、禁止标 Closed |
| 11 | 是否阻塞开 E | **Pass（附 Suggestion）** | 无 Critical/Required；真机/assemble 归 Task E Step 1–2——**不阻塞开 E**；阻塞 D Closed |

---

## 源码抽查（相对工作区 A/B/C + D）

| 计划/自检断言 | 核对 | 判定 |
| --- | --- | --- |
| 独占 `canFillThumbnails()` | L597–603：density/scrub/exact/operating + `(treatAsPaused \|\| isPaused)`；ForTest 暴露 | **成立** |
| Idle 入口统一门禁 | `maybeScheduleIdleFill` L623–626：`!canFill → cancelIdleFill`；D 注释明确 treatAsPaused 不得绕过手势 | **成立** |
| SEEK-B 入口统一门禁 | `maybeSchedulePausedAdjacentFill` L756：首行 `!canFill \|\| !filmstripVisible` 早退；删除旧散落 density/scrub/paused 重复门 | **成立** |
| pinch 松手 §3.0 | `endDensityGesture`：restore → `if (canFill) idle+SEEK-B`；Listener 随后 `scheduleUiRefresh(true)` | **成立（微序见 S1）** |
| Exact confirm/fail §3.0 | 清 exact/operating → restore wasPlaying → `scheduleUiRefresh` → `if (canFill) idle+SEEK-B`；fail 与 confirm 对称（含 SEEK-B） | **成立** |
| pause 事件权威 | `onHostPauseChanged(true)`：`treatAsPaused=true`；仍受 `canFill` 手势拒绝 | **成立** |
| PostGestureSafeIdleFill 相位 | `resolveInteractionPhase`：`canFill && (idle inFlight \|\| pausedFill active)` → `PostGestureSafeIdleFill` | **成立（骨架映射，非生产强制）** |
| 优先 memory cache | Idle `decide` 仍 `cacheAlreadyHasBucket` 短路；未为补图打断 playing | **成立** |
| 未开 E 大改 | 无 E 验收目录/总对抗审查改写；自检未标 Closed | **成立** |

---

## 分级问题

### Critical

无。

### Required（须先修再复审；禁止开 E）

无。

### Suggestion（不阻塞开 E）

| ID | 建议 | 说明 |
| --- | --- | --- |
| **S1** | pinch 松手微序：fill 调度早于 refresh×1 | 权威 §3.0 / Task D Step 2 写「restore → refresh×1 → if (canFill) schedule」。实现为 `endDensityGesture` 内先条件 fill，Listener 再 `scheduleUiRefresh`。硬条件（先 restore、恢复播放禁 fill）已满足；refresh≠fill。可选：把 fill 挪到 refresh 调度之后或 coalescer 回调末尾，使注释与代码一致。不阻塞 E。 |
| **S2** | `fill_blocked_afterGesture` 仅覆盖 pinch | scrub「原播放松手零 fill」已由 `scrubEnd_whilePlaying_restoresPlaybackWithoutFillGrab` 锁定。建议在 `TimelineThumbSafeFillGateTest` 增对称 scrub 用例，避免审查/回归时漏读跨文件。 |
| **S3** | 晚到 Idle grab 在已恢复播放时仍可能 `publishPlayingIdleBitmap` | 与 A 审查 S5 同源：dispatch 时未再检 `isPaused`/`canFill`。不新增 pause/seek；仅为暂停期已派发 grab 的 cache upsert。E 前可收紧为 `!canFill`/`!paused` 丢弃回调（非 D 阻塞）。 |
| **S4** | `fillScheduler.decide` 仍重复传入 density/scrub/exact/operating | 纵深防御可接受；长期应以 `canFillThumbnails` 为唯一语义源，避免两处条件漂移。 |
| **S5** | D 未 assemble / 未重装 5556 | 与自检一致。开 E 时 Step 1 必须全量 `test + assemble` 并仅装 5556；暂停补图目视与 A/B/C 真机旁证一并在 E 闭环。**不得**用本审查通过宣称 D Closed。 |

---

## 文档与宣称诚实性

| 检查 | 结果 |
| --- | --- |
| V44 是否谎称真机/⑥通过 | **否** |
| 计划 V6 Step 1–3 勾选 vs 未标 D Closed | **一致** |
| 自检 V1 是否承认缺口 | **是**（未 assemble、未装 5556、禁止 Closed） |
| 是否宣称时间线完整交付 Closed | **否** |
| 「开发完成 / 开发落地」措辞是否可接受 | **是**（明确附未过⑥/未真机） |

---

## 门禁裁定

| 动作 | 是否允许 |
| --- | --- |
| 开启切片 **E**（共享 `TimelineController` 串行；真机完整验收） | **是** |
| 将 Task D 标「验收通过 / Closed」 | **否**（缺真机旁证；⑥本轮刚过审查文档，Closed 仍须 E/用户确认链） |
| 以单测绿宣称 4K SMB 暂停补图/松手时序 Closed | **否** |
| 本审查轮次改生产代码 / commit / push | **否**（未授权；本 Agent 未做） |
| 开始切片 E（须仍遵守计划 Step 与设备角色） | **是**（由协调者派发，非本 Agent） |

### 开 E 与真机缺口（给协调者）

1. **不阻塞开 E**：D 的结构性门禁（统一 `canFillThumbnails`、手势期/原播放松手禁 fill、暂停允许补图）已由可证伪 RED→GREEN + A/B/C 回归锁定；E 的 compile/install 不依赖 D 本轮 assemble。
2. **阻塞 D Closed / 完整交付 Closed**：进度/计划须保持「未装真机、未标 Closed」，直至 E 完成 1× 4K SMB 契约 4.1–4.4（含暂停补图与松手后行为）并完成总对抗审查。
3. **建议时机**：E Step 1 全量构建后立即装 5556；补采/复核 A/B/C 旁证目录与 D 暂停补图目视，避免总测时才发现门禁回归。
4. **媒体与设备约束**：仅 `192.168.192.159:5556`；1× **4K SMB** + 前台 `MPVActivity`；禁止把 install 发往 5555。

---

## 审查 Agent 声明

- 未修改业务源码（`github/mpv-android` 等）
- 仅新增本审查文档
- 未 commit、未 push
- 未开始切片 E
- 模型：`cursor-grok-4.5-high-fast`
