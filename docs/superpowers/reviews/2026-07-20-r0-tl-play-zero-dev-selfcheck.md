# Task A `R0-TL-PLAY-ZERO` 开发自检要点（供对抗审查）

**修订历史:**

- V1 (2026-07-20): 开发 Agent（`cursor-grok-4.5-high-fast`）落地后自检清单；未 commit、未 push；真机 Step 6 未做。

## 范围对照

| 计划边界 | 落地事实 |
| --- | --- |
| 删除/短路 PLAY-A | `maybeSchedulePlayingLookaheadFill` 永久 no-op；owned pause/cooldown/resume/planner 已删 |
| Idle playing 禁 grab | `IdleCurrentFrameFillScheduler.decide`：`!paused → shouldGrab=false`；Controller playing 早退 |
| 相位骨架 | 新增 `TimelineInteractionPhase` + `allows(op)`；Controller `resolveInteractionPhase` |
| §5.1 计数 | 单测 FakeHost `playingPathSetPausedCount` / seek / grab；生产 Host 注入计数器未做（计划可选） |
| **不得** `canFillThumbnails` | 未引入（留给 Task D） |
| 迷你条稀疏刻度 | 未改刻度绘制路径；仅禁 playing grab |

## 回归证据（单测）

- `TimelinePlayingPathZeroSideEffectTest.playing1x_neverSetPausedSeekOrGrab`
- `IdleCurrentFrameFillSchedulerTest.decide_whenPlaying_neverGrabsEvenIfBucketEmpty`
- `TimelinePlayingLookaheadFillTest.playing_1x_doesNotDispatchLookahead`
- `TimelinePlaybackPerfTest.playingIdleFill_doesNotGrabOrRefreshSlots` / `playing1x_extrapolatedBucketChange_doesNotGrab`
- 命令：`:app:testDefaultDebugUnitTest :app:assembleDefaultDebug --rerun-tasks` → **BUILD SUCCESSFUL**

## 未完成（不得标验收通过）

1. 内环⑥对抗审查
2. Step 6：5556 1× 4K SMB 播放 30s 证据目录 `build_output/timeline_recovery_qa/A_play_zero/`
3. 内环⑦文档正式 commit（用户确认后）

## 对抗审查建议抽查

1. playing 热路径是否仍有 `setPaused(true)` / `beginPausedFillSeek` / `grabCurrentFrame` 可达
2. 用户暂停 Idle / SEEK-B 是否仍可用（勿误伤）
3. `publishPlayingIdleBitmap` 晚到回调路径是否仅 cache upsert、不主动 pause
4. 是否越界实现 `canFillThumbnails` 或 B/C/D 缩放/Scrub 生产改动
