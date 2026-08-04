# 计划对抗审核：播放中邻槽 Lookahead Seek（R0-THUMB-FILL-PLAY-A）

**修订历史:**

- V1 (2026-07-20): 对照 `docs/superpowers/plans/2026-07-20-timeline-playing-lookahead-seek-fill.md`、SEEK-B 契约与时间线红线审核。

## 结论

**通过（可实施）**，附 3 条必须落地的钉死项。

## 工作流核对

- 主工作流：`feature-addition` ✓（事实源第 2 项「播放中后台 seek」；用户禁 commit / 跳过 R0-7 / Scrub）
- 高风险已降级：全窗 → **单槽 + 冷却 + 自有暂停隔离 SEEK-B** ✓
- 复杂度：计划 → 本审核 → TDD → 实现审核 → 进度 V39 ✓

## 对抗点

| # | 风险 | 判定 | 处置 |
| --- | --- | --- | --- |
| 1 | `setPaused(true)` 触发 `onHostPauseChanged` → SEEK-B 填满可见窗，长暂停 | **真实高危** | 必须 `playLookaheadOwnedPause` 置位后再 pause；owned 时 pause 回调直接 return |
| 2 | `completePausedFillSeek` / grab 要求 `host.isPaused()`，播放中不 pause 会 abandon | **已知** | 会话全程保持 paused；restore 完成后再 `setPaused(false)` |
| 3 | 主 Surface 闪邻帧 / 音频短暂停顿 | **可接受 MVP** | maxSlots=1 + 冷却；全窗播放中填满仍非目标 |
| 4 | ≥2× 仍调度破坏 PERF-4X | **否** | 门禁与 Idle 同阈值 `PLAYING_IDLE_SKIP_SPEED` |
| 5 | 与 Idle inFlight 互斥竞态 | **可接受** | 与 SEEK-B 相同：Idle 优先；成功/cache hit 后 post |
| 6 | 用户在自有暂停期间按播放键 | **需处理** | `onHostPauseChanged(false)` 清除 resume 标志并 cancel/restore |
| 7 | 范围膨胀到第二解码器/磁盘/Scrub | **否** | 计划非目标已排除 |

## 钉死项（实施必须）

1. **Owned pause 隔离**：`onHostPauseChanged(true)` 在 `playLookaheadOwnedPause` 时零 SEEK-B / 零额外 Idle 调度。
2. **单槽硬上限**：play 路径 planner `maxSlots=1`，不得复用 48 cap 的 `adjacentPlanner` 选槽。
3. **Resume 仅自有会话**：仅 `playLookaheadResumePlaying` 为真时在 restore 完成后 `setPaused(false)`；用户真实暂停路径不得误 resume。

## 观察项

- 真机 log 可能仍打印 `pausedFill`（复用会话机）；验收以「1× 播放自动 resume + seek 次数≤2（1 fill+1 restore）」为准，可用 `playFill` 前缀区分。

## 门禁

无未修严重/高。批准进入 Task1 RED。
