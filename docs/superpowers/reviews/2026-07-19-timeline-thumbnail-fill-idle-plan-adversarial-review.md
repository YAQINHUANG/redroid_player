# 时间线缩略图 IdleCurrentFrameFill — 计划对抗性审核

**修订历史:**

- V1 (2026-07-19): 审核 `docs/superpowers/plans/2026-07-19-timeline-thumbnail-fill-idle-current-frame.md` V1；主工作流 `code-review-bugfix`（范围/红线）+ `feature-addition` 契约核对。

## 审核结论

**通过（可按计划开工 Task 1→2）**，附 3 条实施时必须遵守的保留约束。

## 审核清单

| # | 项 | 结果 | 说明 |
| --- | --- | --- | --- |
| 1 | 范围是否过大 | Pass | 明确不做 seek+grab 填满可见窗、不做磁盘预生成、不修 Scrub/4× |
| 2 | 是否复活 MainGrab / Scrub grab | Pass | 契约钉死禁 MainGrab；填槽仅 Idle + 当前帧；classpath 回归保留 |
| 3 | 缩放热路径是否零解码 | Pass | `densityGestureActive` 阻断 decide；begin 时 cancel；测试要求 grabCount=0 |
| 4 | 是否引入 seek 填槽 | Pass | 明文禁止；后台 seek 记后续债 |
| 5 | 与 H1 性能修复冲突 | Pass（条件） | 计划要求播放路径仅 bucket 变化时调用 maybeSchedule，禁止逐帧 refreshSlots；实施须守住 |
| 6 | Gate / operatingTimeline | Pass | 复用 Gate；grab 前后复查 operatingTimeline |
| 7 | 可测性 | Pass | Scheduler 纯逻辑 + Fake `CurrentFrameThumbnailSource` |
| 8 | 设备红线 | Pass | 仅 5556；5555 只读 |
| 9 | 文档门禁 | Pass | 含 PROJECT-PROGRESS + 实现对抗审核路径 |

## 分级意见

| 级别 | 意见 | 要求 |
| --- | --- | --- |
| 高（实施约束） | `MpvCurrentFrameThumbnailSource.grabCurrentFrame` 若内部再 `Gate.submit().get()`，而 Controller 已在 `Gate.execute` 中调用，会死锁（同单线程 Executor） | **实施必须二选一**：① Controller 直接在 Gate 块内调 `MPVLib.grabThumbnail`，Source 仅供单测 Fake；或 ② Source 同步裸调且**仅**从已在 Gate 线程的代码调用，禁止嵌套 `submit().get()` |
| 中 | `decide` 在返回 `shouldGrab` 时置 `inFlight`，但若 Controller 忘记在失败/取消路径调 `onGrabFinished`/`cancel`，会永久卡住填槽 | 测试补：cancel 后可再调度；Controller `beginDensityGesture`/`beginScrub` 必须 `cancel()` + 丢弃晚到回调 |
| 中 | 播放中 `onPlaybackTime` 若每回调都跑 `fingerprint()`/`memoryCache.get` 仍偏重 | 实施用 `lastObservedFillBucket` 本地比较，仅变化时进入 decide |
| 低 | 当前帧≠桶中心时刻，胶片会「略偏」 | 接受为无 seek 最小方案代价；文档已知限制已写 |
| 建议 | 5556 验收依赖人工目视 | 报告写清「待人工」不得伪称通过 |

## 未发现

- 无 Scrub 预览恢复企图
- 无双实例 / SMB 预取范围泄漏
- 无要求改第三方仓

## 门禁

- **已批准**：Task 1（Scheduler 单测）与 Task 2（Controller 接线），开工前落实「Gate 不死锁」约束。
- **Task 3**：文档 + 实现对抗审核；真机结论未人工前不得写 Closed 完成。
- 实施完成后须另写 `2026-07-19-timeline-thumbnail-fill-idle-adversarial-review.md`（⑥）方可称切片可交付（commit 仍待用户）。
