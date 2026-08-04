# R0-1/R0-2 计划对抗性审核

**修订历史:**

- V1 (2026-07-19): 审核 `2026-07-19-r0-1-r0-2-timeline-feel-deepdive.md` V1；主工作流 `code-review-bugfix`。

## 结论

**通过（可按计划开工 Task 1）**。Task 2/3 依赖 5556 真机证据；未取证前不得关闭 R0-1/R0-2。

## 审核清单

| # | 项 | 结果 | 说明 |
| --- | --- | --- | --- |
| 1 | 范围是否过大 | Pass | 明确不做 Scrub/缩略图服务/R0-7 |
| 2 | 是否跳过取证直接改手感 | Pass | Task 2 强制真机；Task 1 仅加固已合理的钳制 |
| 3 | 假设是否可证伪 | Pass | P1–P4 均有证伪路径 |
| 4 | 是否用降帧伪装性能 | Pass | 计划明文禁止 |
| 5 | 双指门禁 | Pass | 写明 ADB 单指不能替代 |
| 6 | 与已有修复冲突 | Pass | 要求不回退外推/deltaSpan/槽宽对齐 |
| 7 | 测试债 | 中 | CodeGraph 提示 `extrapolatedPlayhead` 覆盖弱；Task 1 补钳制与回归合理 |

## 分级意见

| 级别 | 意见 | 要求 |
| --- | --- | --- |
| 中 | P2（锚点与帧外推微抖）需日志才能确认 | Task 2 前勿大改调度器 |
| 低 | `ZOOM_SENSITIVITY` 调整须有用户手感或对比录屏 | 禁止无证据调参 |
| 建议 | Task 1 钳制 `durationSec` 可立即做，风险极低 | 批准立即 GREEN |

## 门禁

- **已批准**：Task 1（外推钳制 + 单测）
- **待真机**：Task 2–4；完成后另写结果对抗审核，方可改 R0-1/R0-2 状态

## Task 1 实施后复核（2026-07-19）

| 项 | 结果 |
| --- | --- |
| `extrapolatedPlayhead` 钳制 `[0, durationSec]` | Pass |
| 回归 `playhead_extrapolationClampsToDuration` | Pass |
| 未改缩放/Scrub/主题 | Pass |
| R0-1/R0-2 状态 | 仍 Required（缺 Task 2 真机） |
