# 实现对抗审核：迷你条缩略图补图（R0-THUMB-FILL-MINI）

**修订历史:**

- V1 (2026-07-20): 对照计划与 diff / 单测 / 5556 证据审核。

## 结论

**通过（可交付待用户提交）**。迷你路径 Idle 门禁已打开；SEEK-B 由单测钉死；真机暂停 SEEK-B 日志偏弱但 Idle 无详情证据充分。

## 对照计划

| 契约项 | 结果 |
| --- | --- |
| `detailVisible`→`filmstripVisible` | ✓ Scheduler + 全测试参数 |
| `isFilmstripVisible()` | ✓ 详情 \|\| mini 非 GONE（无 View 退化 true） |
| `closeDetail` 重调度 | ✓ Idle + post SEEK-B |
| `onHostPauseChanged` 迷你 | ✓ `isFilmstripVisible()` |
| 1:1 / PERF-4X / MainGrab / 缩放红线 | ✓ 未回退 |
| 非目标（播放中 seek / Scrub / R0-7） | ✓ 未触碰 |

## 对抗点

| # | 风险 | 判定 |
| --- | --- | --- |
| 1 | 底栏 `bottomControls=GONE` 时子 View 仍 `VISIBLE`，门禁仍放行 | **有意接受**：隐藏底栏仍可后台填 cache，再显控件即有图；勿改用 `isShown()` |
| 2 | 真机 B 段 `pausedFill=0`，仅见连续 `idleFill` | **观察**：B 段 playBtn 切换不稳，片源仍在推进；单测 `pausedMini_*` / `onHostPauseChanged_mini_*` 绿；A 段无详情 Idle 已强证据 |
| 3 | `closeDetail` cancel 后立刻 schedule 与 Restoring 竞态 | **可接受**：与 `openDetail` 同 `main.post` 模式；既有 cancel/restore 测试仍绿 |
| 4 | 迷你 SEEK-B cap=48 暂停 seek 成本 | **已知**：与详情同契约 |

## 验证

- 单测：`IdleCurrentFrameFillSchedulerTest` / `TimelineIdleThumbnailFillTest` / `TimelinePausedAdjacentFillTest` + 全量 `:app:testDefaultDebugUnitTest` GREEN
- APK：`:app:assembleDefaultDebug`；装 `5556` only
- 证据：`build_output/mini_fill_qa/summary.txt` — `PASS=True`；A：`idle_play_count≥1` 且 `detail_opened=False`；播放段 `pausedFill=0`

## 文档 / 提交

- 计划与本审核已落盘；`PROJECT-PROGRESS.md` V38
- **未 commit**（用户未说「提交」）
