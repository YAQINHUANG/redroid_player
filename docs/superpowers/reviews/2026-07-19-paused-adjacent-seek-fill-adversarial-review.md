# R0-THUMB-FILL-SEEK-A 实现对抗性审核

**修订历史:**

- V1 (2026-07-19): 对 PausedAdjacentSeekFill 落地 diff 做内环⑥对抗审核；主工作流 `code-review-bugfix` + 热路径 `performance-optimization`。

## 审核结论

**通过（可交付代码；commit 待用户；5556 已装 APK，暂停邻槽缩略图目视待人工）**。

## 检查项

| # | 项 | 结果 | 事实 |
| --- | --- | --- | --- |
| 1 | 未复活 MainGrab | Pass | 无 `MainGrabThumbnailProvider`；classpath 回归测仍绿 |
| 2 | 仅暂停调度 | Pass | `maybeSchedulePausedAdjacentFill` 要求 `host.isPaused()`；播放中 RED 测 seek=0 |
| 3 | 缩放期零 seek | Pass | `densityGestureActive` 门禁 + `beginDensityGesture` cancel+restore；RED 测 |
| 4 | Scrub 不争抢 | Pass | `beginScrub` 先 `abandon`（不二次 restore），snapshot 用锚点；restart 优先 `pausedFillSeekInFlight` |
| 5 | Gate 不死锁 | Pass | seek/grab 仅 `execute`；无 `submit().get()`；与 Idle 同源 dispatcher |
| 6 | 不自挡 grab | Pass | 使用 `pausedAdjacentFillActive`，**不**占用 `operatingTimeline`；BackgroundPlaybackService 双检 |
| 7 | UI 游标不跳 | Pass | 填槽 seek 不改 `model.playheadT` |
| 8 | 有界并发 | Pass | Session 串行；N=3；plan 结果 `.toList()` 拷贝 |
| 9 | 9:16 / Idle 未回退 | Pass | 复用 `scaleToSlot` / keys；无几何改动 |
| 10 | 构建 | Pass | `:app:testDefaultDebugUnitTest :app:assembleDefaultDebug` BUILD SUCCESSFUL；`adb -s …5556 install -r` Success |
| 11 | 范围 | Pass | 无播放中全窗填满、无磁盘预生成、无 Scrub/4×/R0-7 |

## 分级问题

| 级别 | 问题 | 处置 |
| --- | --- | --- |
| 中 | 暂停 seek 时 Surface 会闪邻帧再 restore | 契约接受；真机目视待人工 |
| 中 | N=3 可见窗外侧仍可能灰 | 已知；全窗/播放中填满为后续债 |
| 低 | 同步测试里 Idle grabCount 与相邻 grab 混计 | 测已断言 cache/seek；可接受 |
| 建议 | 5556 人工：暂停详情 → 邻槽出图 → 恢复播放无错位 | 进度记 Partial |

## 计划钉死项落实

| 钉死项 | 结果 |
| --- | --- |
| A plan().toList() | Pass |
| B Scrub 前 cancel（现为 abandon+锚点） | Pass（优于二次 restore） |
| C pause→false 取消 | Pass：`MPVActivity.updatePlaybackStatus` → `onHostPauseChanged` |

## 未发现

- 无缩放热路径逐帧刷槽复活
- 无第三方仓改动
- 无对 5555 的安装命令

## 门禁

实现对抗审核通过。提交须用户明确要求；真机目视通过后可将 `R0-THUMB-FILL` 评估 Closed（仍保留播放中/全窗 seek 债）。
