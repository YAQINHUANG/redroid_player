# 计划对抗审核：胶片槽随片源宽高比

**修订历史:**

- V1 (2026-07-20): 对 `2026-07-20-timeline-filmstrip-source-aspect.md` 做编码前对抗审核。

## 审核结论

**通过（可按计划编码）**，附 3 条实现须守住的保留项。

## 选型核对

| # | 项 | 结果 | 事实 |
| --- | --- | --- | --- |
| 1 | 复用 `getVideoAspect` | Pass | 已 observe `video-params/aspect`+`rotate`；旋转倒数已处理 |
| 2 | 回退 16:9 + clamp 9:21…21:9 | Pass | 契约表钉死；避免撑爆 UI |
| 3 | 迷你/详情几何同源 | Pass | 条高 API + runtime layoutParams；XML 仅默认 inflate |
| 4 | 不碰红线 | Pass | 无 MainGrab/seek/JNI 改动；Idle/SEEK 非目标 |
| 5 | OUT_W×OUT_H 不改 | Pass | 明确为已知限制；绘制 fitCenter |
| 6 | TDD + 5556 + 不 commit | Pass | 与项目门禁一致 |

## 风险与保留项

| 级别 | 问题 | 处置 |
| --- | --- | --- |
| 中 | 全局 `FilmstripSlotGeometry.contentAspect` 可变，单测交叉污染 | **实现必须**提供 `resetContentAspect()`，测试 `@After` 调用；Controller 单测同理 |
| 中 | aspect 到达前短暂 16:9→跳变 | 接受；file-loaded 后尽快推送；不为此加动画 |
| 低 | 缩放期 `requestLayout` 可能触发布局 | 计划已写：不触发 seek/完整槽扫描；实现审核确认 `onVideoAspect` 不走 `scheduleUiRefresh(refreshSlots=true)` 热路径滥刷 |
| 低 | 竖屏槽变高后底栏占位 | 5556 目视；clamp 已限最大高度约 `48/(9/21)≈112dp` 槽高 |

## 未发现

- 无要求改 Planner 槽宽或时间桶逻辑（正确：宽固定、高随 aspect）
- 无要求迷你条补图（正确保持非目标）
- 无回退到写死 9:16

## 门禁

计划对抗审核通过 → 允许 TDD 实现；完成后写实现审核短文并更新 `PROJECT-PROGRESS.md`；**不 commit**。
