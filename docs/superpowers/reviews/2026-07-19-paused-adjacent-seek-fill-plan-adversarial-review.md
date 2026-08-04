# R0-THUMB-FILL-SEEK-A 计划对抗审核

**修订历史:**

- V1 (2026-07-19): 对 `docs/superpowers/plans/2026-07-19-timeline-paused-adjacent-seek-fill.md` 做内环③计划对抗审核；主工作流 `feature-addition` 计划门禁 + 热路径 `performance-optimization`。

## 审核结论

**通过（可进入 TDD 编码）**，附 3 条实施时必须落实的钉死项（非阻塞计划，但编码缺一即实现审核不通过）。

## 检查项

| # | 项 | 结果 | 事实 |
| --- | --- | --- | --- |
| 1 | 选型符合事实源 | Pass | V27 债为可见空槽 seek；计划显式降级为暂停+相邻 N=3，符合红线「风险过高可更小切片」 |
| 2 | 非目标清晰 | Pass | 播放中 seek、全窗填满、磁盘、第二实例、Scrub/4×/R0-7 均排除 |
| 3 | 禁 MainGrab / Scrub 预览 | Pass | Global Constraints + classpath 回归测 |
| 4 | 缩放期零 seek/grab | Pass | 门禁含 `densityGestureActive`；cancel 点含 `beginDensityGesture` |
| 5 | Gate 不死锁 | Pass | 禁嵌套 get；seek/grab 分步 execute；与 Idle 同源 `frameSource` |
| 6 | 与 Scrub restart 分流 | Pass | 独立 `pausedFillSeekInFlight`；`onMpvPlaybackRestart` 优先本会话 |
| 7 | 不拖垮播放 | Pass | **仅 paused** 硬门禁；播放中零调度有 RED 测 |
| 8 | UI 游标不跳 | Pass | 契约钉死不改 `model.playheadT` 到填槽目标 |
| 9 | Idle / 9:16 不回退 | Pass | 非目标；复用 scaleToSlot / keys |
| 10 | TDD 可执行 | Pass | Planner/Session/Controller 分 Task，含失败测骨架与命令 |
| 11 | 设备/仓边界 | Pass | 5555 只读；不改第三方仓；默认不 commit |

## 实施钉死项（编码必做）

| # | 项 | 原因 |
| --- | --- | --- |
| A | `planner.plan(..., visibleOnly=true)` 结果必须 `.toList()` 拷贝后再选槽 | Planner 复用 `reusableSlots`，异步会话期间会被刷新 |
| B | `beginScrub` 前 **abandon** 填槽（不二次 restore），snapshot 用锚点；填槽互斥用 `pausedAdjacentFillActive` 而非 `operatingTimeline` | 避免 grab 自挡与 Scrub restore 竞态 |
| C | MPVActivity `pause` 变 false 时调用 `onHostPauseChanged(false)` cancel | 仅靠 `onPlaybackTime` 可能在暂停→播放间隙仍 seek |

## 分级问题

| 级别 | 问题 | 处置 |
| --- | --- | --- |
| 中 | 暂停 seek 时 Surface 会闪邻帧 | 接受；契约已说明；真机目视记待人工 |
| 中 | Idle inFlight 与 adjacent 启动时序 | 计划用 Idle 成功后再调 / post 延后；编码时勿并行双 inFlight |
| 低 | N=3 仍可能留灰边 | 已知；全窗填满为后续债 |
| 建议 | `onHostPauseChanged` 接线勿漏 | 钉死项 C |

## 未发现

- 无「播放中后台 seek」范围膨胀
- 无第二播放器 / screenshot-raw / Bitmap 遮罩预览
- 无要求改 libmpv/libsmb2

## 门禁

计划对抗审核**通过**。允许按 Task1→4 编码；未落实钉死项 A/B/C 则实现对抗审核不得标通过。
