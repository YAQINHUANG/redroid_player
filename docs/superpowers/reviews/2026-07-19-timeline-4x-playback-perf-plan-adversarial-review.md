# 计划对抗审核：R0-TIMELINE-PERF-4X

**修订历史:**

- V1 (2026-07-19): 对照 `docs/superpowers/plans/2026-07-19-timeline-4x-playback-perf.md` 与 `TimelineController`/`TimelineStripView`/`IdleCurrentFrameFillScheduler` 现状。

## 结论：通过（可进入 TDD 实施）

| # | 纬度 | 结果 | 说明 |
| --- | --- | --- | --- |
| 1 | 选型 | Pass | 事实源 V29 下一项为 4× 性能债；commit/R0-7/全窗 seek/Scrub 已正确排除 |
| 2 | 根因可证伪 | Pass | H-4X-A/B/C 均有代码锚点：`visibleOnly = densityGestureActive`、`applyIdleGrabResult→refreshSlotsFromCacheOnly`、播放中 750ms Idle |
| 3 | 红线 | Pass | 不碰 MainGrab/Scrub 预览/缩放 seek；不降游标帧率 |
| 4 | 回归面 | Pass | 暂停 Idle + SEEK-A 仍走完整 refreshSlots；speed≥2 仅挡播放中 Idle |
| 5 | 测试性 | Pass | 纯函数契约 + slotRefreshCount/idleFillGeneration/外推可测 |
| 6 | 范围膨胀 | Pass | 未纳入标尺缓存/全窗填满等后续债 |
| 7 | 真机门禁 | Pass | 要求 5556 自测；5555 只读 |

**残留风险（不阻断实施）：**

- R1：4× 卡顿若主要来自 mpv/解码本体而非 UI，本切片只能部分改善——须在实现审核与真机证据中诚实标注。
- R2：`upsertSlotBitmap` 每槽复制 HashMap；频率受 speed≥2 门禁限制，可接受。

**门禁：** 无未修严重/高项 → 允许 Task 1 起 RED→GREEN。
