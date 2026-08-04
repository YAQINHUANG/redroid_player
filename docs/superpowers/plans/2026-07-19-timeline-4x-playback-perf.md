# 4× 播放时间线性能债 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 降低 **4× 倍速播放**时时间线条带主线程负载，使游标/胶片滚动观感接近 1× 可接受水平，且不得用降帧/降刻度伪装性能。

**Architecture:** 针对已证伪的热路径做最小改动：(1) 条带 `onDraw` 始终 `plan(visibleOnly=true)`，pad 仅留给控制器 cache 刷新；(2) 播放中 Idle 填槽成功禁止走完整 `refreshSlotsFromCacheOnly`，改为单槽 upsert；(3) 倍速 ≥2 时跳过播放中 Idle 调度，避免 4× 下 bucket 快穿带来的周期性尖峰。外推游标继续乘 `playbackSpeed()`。

**Tech Stack:** Kotlin + JUnit4 + Robolectric；现有 `ThumbnailSlotPlanner` / `TimelineStripView` / `TimelineController` / `IdleCurrentFrameFillScheduler`

## Global Constraints

- 禁止复活 `MainGrabThumbnailProvider` / keyframes+grabThumbnail 做 Scrub 预览
- 缩放期：零 seek、零截图、零解码、零 SMB；保持 deltaSpan 线性
- 保持 IdleCurrentFrameFill（暂停）+ SEEK-A + 9:16 fitCenter 已验收行为
- **禁止**以降低游标/刻度显示帧率伪装性能（`ensurePlayheadFrames` 仍按显示帧外推）
- 非目标：Scrub 拖动预览卡顿（用户暂缓）、播放中/全窗 seek 填满、R0-7、R0-5 收口
- `192.168.192.159:5555` 只读；安装仅 `5556`
- 主工作流：`feature-addition`；叠加 `performance-optimization` + TDD
- 勿改 `github/libmpv`、`github/libsmb2`、`github/mpvKt`
- 默认不 commit/push

---

## 1. 选型说明（相对进度事实源）

`docs/PROJECT-PROGRESS.md` V29「当前阶段与下一切片」：

1. V24–V29 commit 收尾 → **本轮用户禁止 commit，跳过**
2. **其后首项：4× 播放时间线性能债** → **本切片**
3. 评估关闭 R0-5；播放中/全窗 seek 填满（高风险）→ 其后
4. R0-7 → 禁止

切片 ID：`R0-TIMELINE-PERF-4X`。

---

## 2. 可证伪假设

| ID | 假设 | 证伪/验收 | 优先 |
| --- | --- | --- | --- |
| H-4X-A | 非缩放播放时 `drawFilmstrip` 仍 `plan(visibleOnly=false)`，每显示帧规划约 3 屏槽再 cull，4× 下主线程更易掉帧 | 改为始终 visibleOnly；单测钉死 draw 契约；真机 4× 对比 | P0 |
| H-4X-B | 播放中 Idle grab 成功仍走 `refreshSlotsFromCacheOnly`（plan+全表 setSlotBitmaps），形成周期性尖峰；4× bucket 变化更快 | 播放中改单槽 upsert；计数器：playing idle 成功后 `slotRefreshCount` 不增 | P0 |
| H-4X-C | 倍速 ≥2 时仍调度播放中 Idle，与游标帧抢主线程 | `playbackSpeed() >= 2` 时 `onPlaybackTime` 不进 Idle 调度；暂停不受影响 | P0 |
| H-4X-D | 外推未乘 speed 会导致 4× 游标「粘」或跳（正确性护栏） | 单测：speed=4、250ms → +1.0s | P1 |

验收指标：

1. 4× 播放（迷你条 + 可选详情）：时间线游标连续，无周期性「顿一下」；胶片随中线滚动不整窗闪灰刷新感。
2. 1× / 暂停 Idle + SEEK-A 行为不回退。
3. 缩放热路径零 seek/解码；播放路径仍无逐帧 `refreshSlots`（既有 H1）。
4. 全量单测 + Debug APK 绿；5556 自测取证。

---

## 3. 文件

| 文件 | 职责 |
| --- | --- |
| Modify: `github/mpv-android/app/src/main/java/is/xyz/mpv/timeline/TimelineStripView.kt` | `drawFilmstrip` 始终 `visibleOnly=true`；新增 `upsertSlotBitmap` |
| Modify: `github/mpv-android/app/src/main/java/is/xyz/mpv/timeline/TimelineController.kt` | 播放中 Idle 成功走 upsert；speed≥2 跳过播放中 Idle 调度 |
| Create: `github/mpv-android/app/src/main/java/is/xyz/mpv/timeline/FilmstripDrawPlan.kt` | 纯函数：绘制是否 visibleOnly（便于单测钉死契约） |
| Create: `github/mpv-android/app/src/test/java/is/xyz/mpv/timeline/FilmstripDrawPlanTest.kt` | H-4X-A |
| Modify: `github/mpv-android/app/src/test/java/is/xyz/mpv/timeline/TimelineControllerScrubTest.kt` 或新建 `TimelinePlaybackPerfTest.kt` | H-4X-B/C/D |
| Modify: `docs/PROJECT-PROGRESS.md` | V30 + 下一切片 |
| Create: `docs/superpowers/reviews/2026-07-19-timeline-4x-playback-perf-plan-adversarial-review.md` | 计划对抗审核 |
| Create: `docs/superpowers/reviews/2026-07-19-timeline-4x-playback-perf-adversarial-review.md` | 实现对抗审核 |

---

## 4. 任务

### Task 1: FilmstripDrawPlan（RED→GREEN）

**Files:**

- Create: `FilmstripDrawPlan.kt` / `FilmstripDrawPlanTest.kt`
- Modify: `TimelineStripView.drawFilmstrip`

- [x] **Step 1:** RED — `visibleOnlyForDraw` 在缩放/非缩放均为 `true`
- [x] **Step 2:** 实现 `object FilmstripDrawPlan { fun visibleOnlyForDraw(densityGestureActive: Boolean) = true }`
- [x] **Step 3:** Strip 使用该契约；GREEN

### Task 2: 播放中 Idle 不走完整 refreshSlots（RED→GREEN）

**Files:**

- Modify: `TimelineStripView` + `TimelineController.applyIdleGrabResult`
- Test: `TimelinePlaybackPerfTest.kt`

- [x] **Step 1:** RED — Host 带 strip stub；播放中注入 idle grab 成功后 `slotRefreshCount` 不变，但 strip 收到 upsert
- [x] **Step 2:** `upsertSlotBitmap`；paused 仍 `refreshSlotsFromCacheOnly`（SEEK-A/完整刷新路径不变）
- [x] **Step 3:** GREEN

### Task 3: 倍速 ≥2 跳过播放中 Idle 调度（RED→GREEN）

- [x] **Step 1:** RED — FakeHost speed=4、详情可见、bucket 变化 → `idleFillGeneration` 不增
- [x] **Step 2:** `onPlaybackTime`：`!paused && playbackSpeed() >= 2.0` 时不调用 `maybeScheduleIdleFill`
- [x] **Step 3:** speed=1 且详情可见时既有 Idle 行为保持（既有测试）

### Task 4: 4× 外推护栏（RED→GREEN）

- [x] FakeHost 可设 speed；`playhead_extrapolatesWithPlaybackSpeed`：anchor 10、speed 4、+250ms → 11.0

### Task 5: 构建 / 5556 / 文档

- [x] `:app:testDefaultDebugUnitTest :app:assembleDefaultDebug`
- [x] 安装 5556；4× 播放迷你条取证（截图/log 到 `build_output/perf_4x_qa/`，不入库）
- [x] 实现对抗审核 + `PROJECT-PROGRESS` V30
- [x] **不 commit**

---

## 5. 非目标与回滚

- 不改 Scrub seek、不改缩放灵敏度、不关闭 R0-5、不做全窗 seek 填满。
- 若真机仍不可接受：记录残留（可能是标尺每帧绘制或解码本体），不得用降帧伪装；另开切片。
