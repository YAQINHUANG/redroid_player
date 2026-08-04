# SEEK-B 实现对抗审核：暂停全可见窗 Seek 填满

**修订历史:**

- V1 (2026-07-19): 对 `MAX_PAUSED_VISIBLE_FILL_SLOTS=48` 落地与回归/真机证据做编码后对抗审核。

## 审核结论

**通过（可待用户确认后 commit）**，附 1 条中风险保留项。

## 检查项

| # | 项 | 结果 | 事实 |
| --- | --- | --- | --- |
| 1 | 契约：暂停详情全可见窗空槽 | Pass | 生产 `maxSlots=48`；选槽仍 `plan(visibleOnly=true)`；单测钉死 emptyVisible 全 seek + restore |
| 2 | 游标冻结未回退 | Pass | 未改 `frozenPlayheadT` / `onPlaybackTime` 冻结分支；5556 HUD 全程 `0:09` |
| 3 | 播放中/缩放零 seek | Pass | 既有 `playing_doesNotDispatch…` / `densityGesture_doesNotDispatch…` 仍绿 |
| 4 | 无 MainGrab / 无播放中后台填 | Pass | classpath 回归保留；计划非目标未实现 |
| 5 | Idle + PERF-4X 未回退 | Pass | 未改 `shouldSkipPlayingIdleFill` / `FilmstripDrawPlan` |
| 6 | 构建与真机 | Pass | 全量单测+Debug APK 绿；装 5556；证据 `build_output/seek_b_qa/`（pausedFill×7 + restore，游标稳定） |

## 分级问题

| 级别 | 问题 | 处置 |
| --- | --- | --- |
| 中 | 可见空槽多时串行 seek 耗时长（本轮 7 槽约十余秒） | 接受：缩放/Scrub/恢复播放仍 cancel+restore；HARD_CAP=48；后续若抱怨可加预算/超时总上限（非本切片） |
| 低 | 注释仍写「邻槽」措辞 | 可接受；行为已是全可见窗 |

## 未发现

- 无 pad 屏外预填
- 无播放中 seek 填槽
- 无对 5555 的安装/写入

## 门禁

实现对抗审核通过。Part B **不自动 commit**；需用户本轮外再指示提交。
