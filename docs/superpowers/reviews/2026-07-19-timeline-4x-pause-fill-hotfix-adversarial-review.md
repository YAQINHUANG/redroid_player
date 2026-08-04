# 实现对抗审核：4× 暂停后时间线补图 hotfix

**修订历史:**

- V1 (2026-07-19): 对照用户验收缺陷（4× 播放再暂停无补图）与实现 diff / 单测 / 5556 证据。

## 结论：通过（可进入文档同步；commit 待用户）

| # | 纬度 | 结果 | 说明 |
| --- | --- | --- | --- |
| 1 | 需求 | Pass | 暂停后仍调度 Idle / PausedAdjacent；播放中 ≥2× 继续跳过 Idle |
| 2 | 根因 | Pass | pause 事件路径用 `treatAsPaused` 作权威；`shouldSkipPlayingIdleFill` 明确为 `playing && speed≥2`；Idle 失败仍尝试邻槽；Host `isPaused` live 空回退 `psc.pause` |
| 3 | 模块 | Pass | 改动限于 `TimelineController` / `MPVActivity` Host / `TimelinePlaybackPerfTest`；未碰 Scrub/MainGrab/缩放 seek |
| 4 | 回归 | Pass | 新增 3 个单测（含 host paused 滞后）；Idle/SEEK-A/PERF 相关单测绿；全量单测 + Debug APK 绿 |
| 5 | 红线 | Pass | 无 MainGrab；缩放期零 seek；游标冻结（SEEK-A）保持；5555 未写入 |
| 6 | 真机 | Pass | 5556：`idleFill×1 + pausedFill×3 + restore`；截图见 `build_output/perf_4x_pause_fill_qa/` |

**残留（不阻断本 hotfix）：**

- R1：详情入口自动化（菜单/uiautomator）仍偶发掉到 launcher；人工或坐标 tap 可复现。  
- R2：邻槽契约仍为 ≤3，非全可见窗填满（既有债）。

**严重/高：无未修项。**
