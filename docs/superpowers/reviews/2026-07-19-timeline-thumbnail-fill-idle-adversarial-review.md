# 时间线缩略图 IdleCurrentFrameFill — 实现对抗性审核

**修订历史:**

- V2 (2026-07-19): 吸收 code-reviewer WARNING：Gate 内 gen 校验、`densityGestureActive` volatile、节流不推进观察桶、`closeDetail` cancel、缩放位图 recycle。
- V1 (2026-07-19): 对 IdleCurrentFrameFill 落地 diff 做内环⑥对抗审核；主工作流 `code-review-bugfix` + 热路径 `performance-optimization`。

## 审核结论

**通过（可交付代码；commit 待用户；5556 已装 APK，缩略图目视待人工）**。

## 检查项

| # | 项 | 结果 | 事实 |
| --- | --- | --- | --- |
| 1 | 未复活 MainGrab | Pass | 无 `MainGrabThumbnailProvider`；`MainGrabThumbnailProviderRemovedTest` + 新测仍断言 classpath 缺失 |
| 2 | 填槽无 seek | Pass | Idle 路径仅 `frameSource.grabCurrentFrame` / `MPVLib.grabThumbnail`；无 `seek` 命令 |
| 3 | 缩放期零调度 | Pass | `beginDensityGesture`→`cancelIdleFill`；`decide` 拒 `densityGestureActive`；单测 grabCount=0 |
| 4 | Scrub/operating 零调度 | Pass | `beginScrub` cancel；decide 拒 scrubbing/operating；晚到 gen 作废 |
| 5 | Gate 不死锁 | Pass | `MpvCurrentFrameThumbnailSource` 不嵌套 `submit().get()`；Controller 经 `IdleGrabDispatcher`→Gate 一次 |
| 6 | 未破坏 H1（播放不逐帧刷槽） | Pass | 播放仅 bucket 变化调 `maybeScheduleIdleFill`；既有 `onPlaybackTime_doesNotRefreshThumbnailSlots`（详情不可见 Host）仍绿 |
| 7 | 构建 | Pass | `:app:testDefaultDebugUnitTest :app:assembleDefaultDebug` BUILD SUCCESSFUL |
| 8 | 范围 | Pass | 无磁盘预生成、无可见窗 seek 填满、无 Scrub/4×/UI Token 改动 |

## 分级问题

| 级别 | 问题 | 处置 |
| --- | --- | --- |
| 中 | 仅填播放头 bucket，可见窗两侧仍可能灰 | 已知限制；后续债 |
| 中 | 当前帧≠桶中心时刻 | 无 seek 代价；接受 |
| 低 | `operatingTimeline` 为进程级静态，单测须 `@Before` 复位 | 已在新测复位；既有 Scrub 测仍可能污染顺序——建议后续全局 `@After`，不阻塞本切片 |
| 建议 | 5556 人工未验 | 进度记 Partial；不得写 Closed |

## 未发现

- 无缩放热路径 `refreshSlotsFromCacheOnly` 复活
- 无第三方仓改动

## 门禁

实现对抗审核通过。提交须用户明确要求；真机缩略图目视通过后可将 `R0-THUMB-FILL` 升为 Closed（仍保留 seek 填满债）。
