# Task C `R0-TL-ZOOM-VELOCITY` 对抗审查

**修订历史:**

- V1 (2026-07-20): 独立对抗审查 Agent（`cursor-grok-4.5-high-fast`，与实施切片 C 的开发 Agent 分离）审查未提交工作区改动（含已通过的 A/B 叠层）；主工作流 `code-review-bugfix` + `performance-optimization` / `verification-before-completion` 覆盖。本轮只新增本审查文档，未改业务源码、未 commit、未 push；未启动切片 D。

---

## 审核结论

**通过（可进入切片 D；附非阻塞 Suggestion）。**

| 分级 | 数量 |
| --- | --- |
| Critical | **0** |
| Required | **0** |
| Suggestion | **5** |

- 代码层面：生产热路径仅 `zoomBySpanVelocity`；`zoomByDeltaSpan` 已 `@Deprecated` 且仅单测旁路；`beginDensityGesture` 起手 `dispatchRestore=false`；Pinch 期零 seek/grab/重绑；`endDensityGesture` 服从 §3.0（② restore → Listener ③ refresh×1 → ④ 仅仍暂停才 fill）；未越界实现 `canFillThumbnails`；A/B 不变量未被破坏。
- **Step 4（5556 1× 4K SMB 真实双指）未做**：不阻塞开启 D，但**阻塞**将 Task C 标为「验收通过 / Closed」、阻塞 R0-2 手感维度 Closed；完整功能交付仍须后续真机链（含 E）。
- 单测绿 ≠ 双指手感/零 seek 真机；本审查通过仅放行「开发路径可串行进入 D」。

---

## 审查范围与方法

| 项 | 事实 |
| --- | --- |
| 切片 | Task C `R0-TL-ZOOM-VELOCITY`（C1+C2a+C2b+C3；计划 `2026-07-20-timeline-complete-performance-recovery` **V5**） |
| 基线 HEAD | `2be5cc9`；工作区叠 A（PLAY-ZERO）+ B（SCRUB-SURFACE）+ C（ZOOM-VELOCITY），均未 commit |
| 进度 | `PROJECT-PROGRESS` **V43**：诚实写明缺 4K SMB 真实双指、C 未过⑥、不得标 Closed / R0-2 手感 Closed |
| 开发自检 | `docs/superpowers/reviews/2026-07-20-r0-tl-zoom-velocity-dev-selfcheck.md` **V5** |
| A/B 对抗审查 | Play-Zero / Scrub-Surface 审查均为 **通过**（可开 B / 可开 C） |
| 技能 | `code-review-and-quality`、`performance-optimization`、`verification-before-completion`、`codex-engineering-workflows`（`code-review-bugfix`） |
| codegraph | `codegraph_explore`：`beginDensityGesture` / `endDensityGesture` / `zoomBySpanVelocity` / `TimelineZoomFrameCoordinator` / `applyPendingZoomFrame` |
| 复跑单测 | `--rerun-tasks`：`TimelineCoordinateModelTest`、`TimelineZoomFrameCoordinatorTest`、`TimelineStripViewZoomHotPathTest`、`TimelinePinchZoomZeroSideEffectTest`、`TimelinePlayingPathZeroSideEffectTest`、`TimelineControllerScrubTest` → **BUILD SUCCESSFUL** |

**方法：** 对照计划 Task C / §3.0 / §3.1 / §3.2 / §6.1、A/B 不变量与 D 边界；git show 基线证伪 RED；源码 + codegraph 抽查生产热路径；核对文档是否把未做真机写成 Closed。

---

## 覆盖表（本轮必查项）

| # | 覆盖项 | 结果 | 事实摘要 |
| --- | --- | --- | --- |
| 1 | 速度线性 vs deltaSpan | **Pass** | `zoomBySpanVelocity`：`Δlog(d) ∝ velocity × Δt`；`onScale`→`spanVelocity`→帧协调→`zoomBySpanVelocity`；生产无 `zoomByDeltaSpan` 调用；后者 `@Deprecated` + 单测 `deltaSpan_bypass_*` 旁路 |
| 2 | 起手零 restore seek | **Pass** | `beginDensityGesture`：`cancelPausedAdjacentFill(dispatchRestore=false)`；基线 HEAD 为 `true` → `pinchBegin_abandonsPausedFillWithoutRestoreSeek` 可证伪 |
| 3 | 手势期零 I/O / 重绑 | **Pass** | Pinch 单测钉 seek/grab/HUD/`uiRebindCount`/slotRefresh 手势期不增；热路径仅 `invalidate()`，不经 Controller 重绑隐藏条带 |
| 4 | 松手一次刷新 + §3.0 | **Pass** | Listener：`endDensityGesture()` 后 `scheduleUiRefresh(refreshSlots=true)`；`endDensityGesture` 内先 restore，再 `if (host.isPaused())` 才 fill；基线无条件 fill → GREEN 有差 |
| 5 | A/B 不变量 | **Pass** | PLAY-A 仍永久 no-op；Scrub `PREVIEW_INTERVAL_MS=500` / failExactSeek resume / confirm·fail 仅暂停 fill 保留；复跑 PlayingPathZeroSideEffect + ControllerScrub **绿** |
| 6 | 虚构 RED | **Pass** | 起手 restore：基线 `dispatchRestore=true`；松手条件 fill：基线无条件 `maybeScheduleIdleFill`/`PausedAdjacent`；速度模型为新 API + 线性比例单测——非空洞恒真 |
| 7 | 文档是否超前宣称 Closed | **Pass** | V43 / 计划 V5 Step 4 未勾 / 自检 V5「不得标 C Closed」一致；`C_zoom/README` 写明 logcat 待采 |
| 8 | 真机缺口 vs 开 D | **Pass（附 Suggestion）** | Step 4 缺 1× 4K SMB 真实双指——**不阻塞开 D**；阻塞 C Closed / R0-2 手感 Closed（与 A→B、B→C 先例一致） |
| 9 | C/D 边界（canFillThumbnails） | **Pass** | 生产无 `canFillThumbnails()` 实现；C 仅局部门禁 `host.isPaused()`；相位骨架注释指向 Task D |

---

## 源码抽查（相对 `2be5cc9` + A/B 叠层）

| 计划/自检断言 | 核对 | 判定 |
| --- | --- | --- |
| 速度 API 热路径 | `TimelineStripView.onScale` 算 `spanVelocityPxPerSec` → `zoomFrames.record` → `applyPendingZoomFrame` → `zoomBySpanVelocity` | **成立** |
| deltaSpan 退役 | 全 `app/src/main` 无生产调用；仅 Model 保留 `@Deprecated` + 单测旁路 | **成立** |
| 帧内最新速度 | `TimelineZoomFrameCoordinator` 同帧只保留 latest；`elapsed` clamp 1…33ms | **成立** |
| 起手 abandon | `beginDensityGesture` L342：`dispatchRestore=false`；对比 HEAD=`true` | **成立** |
| 手势期禁 fill | `maybeSchedulePausedAdjacentFill` 仍 `densityGestureActive` 早退；Pinch 测试主动调用 fill 入口仍零 seek/grab | **成立** |
| 松手 §3.0 ②③④ | restore `setPaused(!wasPlaying)`；Listener refresh×1；仅 `isPaused()` 调度 fill | **成立** |
| 未引入 canFillThumbnails | 仅注释/自检提及，无函数体 | **成立** |
| A 不变量 | `maybeSchedulePlayingLookaheadFill` 仍 no-op；复跑 ZeroSideEffect 绿 | **成立** |
| B 不变量 | Scrub 常量/fail resume/条件 fill 路径仍在；复跑 ScrubTest 绿 | **成立** |

---

## 分级问题

### Critical

无。

### Required（须先修再复审；禁止开 D）

无。

### Suggestion（不阻塞开 D）

| ID | 建议 | 说明 |
| --- | --- | --- |
| **S1** | Step 4 真机旁证尽快补采，但**不要**挡 D | 计划写明「未完成不得标验收通过」。建议：开 D 并行/紧随采集 `build_output/timeline_recovery_qa/C_zoom/logcat.txt`（1× 4K SMB、真实双指捏合/张开各 ≥5、缩放期零 seek/grab、松手恢复播放）。**不得**用单测绿或 ADB 单指替代。当前目录仅有 `README.md` + `install_baseline.txt`——与自检一致。 |
| **S2** | 热路径单测经 `simulatePinchVelocityForTest` 旁路 | 证明帧协调+速度 API+无 rebind；但未驱动真实 `ScaleGestureDetector.onScale`。若担心回归把 `zoomByDeltaSpan` 塞回 `onScale`，可加源码/静态断言或反射抽查生产路径字符串（非本切片阻塞）。 |
| **S3** | Listener 松手路径未钉死 `slotRefreshCount` +1 | 测试注明 Robolectric/`postOnAnimation` 不可靠；接线在 `attachStripListeners` 可读确认。真机 Step 4 / E 应用 log 核对「恰好 1 次 refreshSlots」。 |
| **S4** | 统一 `canFillThumbnails()` 仍归 D | C 的 `if (host.isPaused())` 合格且未平行造统一门禁；D 应收束 scrub/pinch/post-commit/playing，删除散落条件。 |
| **S5** | R0-2 手感维度保持 Required 直至 Step 4 | V43 / §3.1 / §6.1 已诚实重开；开 D 后勿在进度中把「开发完成」误写成「手感 Closed」。 |

---

## 文档与宣称诚实性

| 检查 | 结果 |
| --- | --- |
| V43 是否谎称真机/⑥通过 | **否** |
| 计划 V5 Step 1–3 勾选 vs Step 4 未勾 | **一致** |
| 自检 V5 是否承认缺口 | **是**（缺双指 logcat、禁止 Closed） |
| `C_zoom/` 是否假装已有双指证据 | **否**（README 明确待采） |
| 是否宣称时间线完整交付 Closed | **否** |
| 「开发完成 / C3 完成（开发侧）」措辞是否可接受 | **是**（明确附未做真机/未过⑥） |

---

## 门禁裁定

| 动作 | 是否允许 |
| --- | --- |
| 开启切片 **D**（共享 `TimelineController` 串行） | **是** |
| 将 Task C 标「验收通过 / Closed」 | **否**（缺 Step 4） |
| 将 R0-2 手感维度标 Closed | **否**（缺真实双指） |
| 以单测绿宣称 4K SMB 双指流畅/零 seek | **否** |
| 本审查轮次改生产代码 / commit / push | **否**（未授权；本 Agent 未做） |
| 开始切片 D 编码（须仍遵守计划 RED 策略与串行） | **是**（由协调者派发，非本 Agent） |

### Step 4 / 真机双指缺口（给协调者）

1. **不阻塞开 D**：C 的结构性缺口（速度热路径、起手 abandon、§3.0 松手边界）已由可证伪 RED→GREEN 与 LOCK 单测锁定；D 不依赖 `C_zoom/logcat.txt` 作为编译前提。
2. **阻塞 C Closed / R0-2 手感 Closed**：进度/计划须保持 Step 4 未勾，直至 5556 **1× 4K SMB** 真实双指证据齐备。
3. **建议时机**：D 开发启动后由同一设备窗口补采 C 旁证，或 D/E 前补齐，避免总测时才发现缩放手感/起手 seek 回归。
4. **媒体与交互约束**：必须 1× **4K SMB** + 前台 `MPVActivity` + **真实双指**；禁止本地短片 / ADB 单指替代验收叙事。

---

## 审查 Agent 声明

- 未修改业务源码（`github/mpv-android` 等）
- 仅新增本审查文档
- 未 commit、未 push
- 未开始切片 D
- 模型：`cursor-grok-4.5-high-fast`
