# Task D `R0-TL-THUMB-SAFE` 开发自检要点（供对抗审查）

**修订历史:**

- V1 (2026-07-20): 开发 Agent（`cursor-grok-4.5-high-fast`）落地后自检清单；未 commit、未 push；未装 5556；**未过内环⑥**——不得标 Closed。

## 范围对照

| 计划边界 | 落地事实 |
| --- | --- |
| 独占 `canFillThumbnails()` | `TimelineController.canFillThumbnails(treatAsPaused)`：非 density/scrub/exact/operating 且（暂停或 pause 事件权威） |
| Idle / SEEK-B 入口统一门禁 | `maybeScheduleIdleFill` / `maybeSchedulePausedAdjacentFill` 入口走 `canFillThumbnails` |
| 松手 §3.0 | `endDensityGesture` / `confirmExactSeek` / `failExactSeek`：restore → refresh×1 → `if (canFill) schedule`（含 Idle+SEEK-B） |
| 播放/拖动/捏合禁补图 | RED：`fill_blocked_whilePlayingScrubbingOrPinching`；`treatAsPaused` 不得绕过 |
| 原播放松手禁补图 | RED：`fill_blocked_afterGesture_whenRestoredToPlaying` |
| 用户暂停允许补图 | RED：详情+迷你条 `fill_allowed_whenUserPaused_detailOrMiniVisible` |
| Scrub 仍暂停允许补图 | RED：`fill_allowed_afterScrubCommit_whenStillPaused` |
| 优先 memory cache | Idle `decide` 仍 `cacheAlreadyHasBucket` 短路；未为补图打断播放 |
| **保持 A/B/C 不变量** | Playing 零副作用 / Scrub Surface / Zoom velocity 相关单测仍绿 |
| **未开 E** | 未做真机完整验收包 / 对抗总审大改 |

## RED→GREEN

| 用例 | 文件 | 结果 |
| --- | --- | --- |
| `fill_blocked_whilePlayingScrubbingOrPinching` | `TimelineThumbSafeFillGateTest` | GREEN |
| `fill_blocked_afterGesture_whenRestoredToPlaying` | 同上 | GREEN |
| `fill_allowed_whenUserPaused_detailOrMiniVisible` | 同上 | GREEN |
| `fill_allowed_afterScrubCommit_whenStillPaused` | 同上 | GREEN |

## 生产改动摘要

- 新增 `canFillThumbnails()`；`canFillThumbnailsForTest` 供单测
- 删除 `maybeSchedulePausedAdjacentFill` 散落的 density/scrub/exact/paused 重复条件，收束到门禁
- Exact 确认/失败路径在仍可补图时同步调度 SEEK-B（与缩放松手对称）
- `resolveInteractionPhase`：fill in-flight 且可补图时映射 `PostGestureSafeIdleFill`

## 回归证据（单测）

```text
.\gradlew.bat :app:testDefaultDebugUnitTest
→ BUILD SUCCESSFUL
```

相关子集亦绿：`TimelineThumbSafeFillGateTest`、`TimelineIdleThumbnailFillTest`、`TimelinePausedAdjacentFillTest`、`TimelineControllerScrubTest`、`TimelinePinchZoomZeroSideEffectTest`、`TimelinePlayingPathZeroSideEffectTest`、`IdleCurrentFrameFillSchedulerTest`。

本轮**未** `:app:assembleDefaultDebug` / 未重装 5556。

## 5556

| 项 | 状态 |
| --- | --- |
| install -r 仅 5556 | **本轮未做** |
| 1× 4K SMB 暂停补图目视 | **未做**（归 Task E / 既有 SEEK-B 证据可参考） |
| 宣称 D Closed | **禁止** |

## 未完成（不得标验收通过）

1. 内环⑥对抗审查
2. Task E 真机完整门禁与总文档
3. 内环⑦正式 commit（用户确认后）

## 对抗审查建议抽查

1. `canFillThumbnails` 是否为唯一权威；是否仍有平行门禁绕过
2. `treatAsPaused=true` 在 Scrub/Pinch/exact 期间是否仍被拒绝
3. 原播放松手（pinch/scrub）是否可能在 `setPaused(false)` 之后仍 schedule grab/SEEK-B
4. A：`playing1x_neverSetPausedSeekOrGrab`；B：Scrub 零 grab 预览；C：缩放热路径零 seek/grab
5. SEEK-B 游标冻结 / PERF-4X ≥2× 无 playing fill 是否回退
