# SEEK-B 计划对抗审核：暂停全可见窗 Seek 填满

**修订历史:**

- V1 (2026-07-19): 对 `2026-07-19-timeline-paused-visible-window-seek-fill.md` 做编码前对抗审核。

## 审核结论

**通过（可按计划编码）**，附 2 条须在实现中显式守住的保留项。

## 选型核对

| # | 项 | 结果 | 事实 |
| --- | --- | --- | --- |
| 1 | 对齐事实源下一切片 | Pass | PERF-4X 已入库；全窗 seek 为下一实质债；本切片降级为暂停-only |
| 2 | 跳过 R0-7 / 暂缓 Scrub / 播放中填槽 | Pass | 计划 Global Constraints 与非目标表钉死 |
| 3 | 不回退 Idle/SEEK-A 游标冻结/9:16/PERF-4X | Pass | 明确复用会话机与 `frozenPlayheadT`，只改 maxSlots |
| 4 | 红线：无 MainGrab / 缩放零 IO | Pass | 无新 Provider；cancel 点沿用 SEEK-A |

## 风险与保留项

| 级别 | 问题 | 处置 |
| --- | --- | --- |
| 中 | 可见槽增多后串行 seek 拉长暂停填槽时长（最坏数十秒级） | 接受：用户缩放/Scrub/恢复播放可 cancel+restore；HARD_CAP=48 防失控；**实现审核须确认 cancel 路径未削弱** |
| 中 | 单测「fillSeeks > 3」依赖 viewport/密度算出的可见槽数 | 计划改为以 `emptyVisibleCount` 精确断言；避免脆弱 `>3` 硬阈值（实现时优先精确计数） |
| 低 | 常量改名可能漏改注释/进度文案 | 文档同步列入 Task 3 |

## 未发现

- 无要求改播放中 seek（高风险项已正确排除）
- 无要求 pad 屏外预填
- 无计划引入第二播放器或 screenshot-raw

## 门禁

计划对抗审核通过后允许进入 TDD 实现；实现完成后须再写实现对抗审核，且 Part B 不自动 commit。
