# SEEK-A 游标冻结 hotfix 对抗性审核

**修订历史:**

- V1 (2026-07-19): 用户验收缺陷（出 4 张图 + 填槽时播放头跳动）修复后的内环⑥审核；主工作流 `code-review-bugfix`。

## 审核结论

**通过（代码+单测+5556 真机证据；未 commit）**。

## 根因与处置

| # | 现象 | 根因 | 处置 |
|---|---|---|---|
| 1 | 填槽时 UI 游标跳动 | `onPlaybackTime` 无条件 `model.playheadT = timePos`，邻槽 `absolute+exact` 临时 seek 带动游标 | `pausedFillSession.frozenPlayheadT` 期间钉死锚点；start/restore 完成时再对齐 |
| 2 | 用户见 4 张图 | 非 off-by-one：`IdleCurrentFrameFill` 填播放头 1 槽 + SEEK-A 邻槽 ≤3 | 文档对齐；单测断言播放头已缓存时 fill seek ≤3 + 1 restore |

## 检查项

| # | 项 | 结果 | 事实 |
| --- | --- | --- | --- |
| 1 | RED→GREEN | Pass | `pausedFill_ignoresTimePos_keepsFrozenPlayheadUntilRestore` 先红后绿 |
| 2 | 邻槽有界 | Pass | `pausedFill_seekTargetsAtMostThreePlusRestore_whenPlayheadCached`；Planner 测 |
| 3 | 未复活 MainGrab | Pass | classpath 回归仍绿 |
| 4 | 缩放/播放中零 seek | Pass | 既有门禁未改坏 |
| 5 | Idle / 9:16 | Pass | 未改几何；Idle 优先仍在 |
| 6 | 构建 | Pass | `:app:testDefaultDebugUnitTest :app:assembleDefaultDebug` SUCCESS |
| 7 | 5556 安装 | Pass | `install -r` Success；未碰 5555 |
| 8 | 真机证据 | Pass | `build_output/seek_a_qa/`：logcat 1 Idle + 3 pausedFill + restore；截图 HUD/红线停在 `0:42` |

## 真机量化

- 媒体：`/sdcard/Download/v2close_90s.mp4`
- logcat：`idleFill bucket=32`；`pausedFill bucket=31/33/30`；`restore done`
- UI：详情 HUD `0:42 / 1:30 · 可见 10s`；截图见 4 槽出图（Idle+3）
- Surface 在 seek 瞬间仍可能闪邻帧（契约接受；本 hotfix 只钉 UI 游标）

## 分级残留

| 级别 | 问题 | 处置 |
| --- | --- | --- |
| 中 | 暂停 seek 时主画面仍闪邻帧 | 契约接受；非本 hotfix 范围 |
| 低 | 5556 唤出控件（keyevent 165）偶发失败 | 首轮完整旅程已取证；记自动化脆弱点 |

## 门禁

实现对抗审核通过。提交须用户明确要求。
