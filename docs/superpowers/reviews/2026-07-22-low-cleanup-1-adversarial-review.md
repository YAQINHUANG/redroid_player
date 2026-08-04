# LOW-CLEANUP-1 内环⑥对抗审查报告

**修订历史:**

- V1 (2026-07-22): 开发侧自检草稿。
- V2 (2026-07-22): 独立 search subagent 复核通过（PASS-WARN；0C/0 未修复 H）；并入 L-2～L-4。

**切片:** `LOW-CLEANUP-1`  
**基线父:** `394411d`（V56）  
**结论:** **PASS-WARN**（0 Critical / 0 未修复 High；真机 7 场景含 PASS-WEAK）  
**独立审查:** 已覆盖（相对工作区 diff 只读复核）

---

## 1. 交付对照

| 子任务 | 结果 |
| --- | --- |
| A R0-8 内环⑥报告 | PASS — `2026-07-22-r0-8-vaapi-harddec-adversarial-review.md` |
| B zh-rCN 缺失 key | PASS — 脚本补齐 28 key（含空 summary；相对文档「17」已说明） |
| C DecodeModePanel Token | PASS — `player_decode_selected`→`ui_acc`；无 `0xFF3949AB` |
| D DecodeMode 6 项 | PASS — **否决合并为 5 项**；label 软对齐 `VA-API (copy)`；文档偏差说明 |
| E HUD 字段化 | PASS — 5 TextView + `diag_speed`=「读取」；PathRedactor 未改 |
| F 注释/死代码 | PASS — H3→H1；倍速注释；删 `preview` 形参与 `zoomByDeltaSpan` |

---

## 2. 五纬度

| 纬度 | 结论 |
| --- | --- |
| 需求 | A–F 与计划 V3 决策一致；D 显式否决 5 项合并 |
| 模块 | Token / HUD / Timeline 签名清理边界清晰 |
| 交叉 | `effectiveHwdec` 未改；prefs `vaapi` 仍可 resolve；未触 libsmb2 |
| 回归 | 全量单测绿；5556 装机；HUD/硬解 PASS；拖动/双指 PASS-WEAK |
| 文档 | 计划 V3；R0-8 审查补齐；PROGRESS V57；空 V56 报告文件仍为历史债（本切片未重写） |

---

## 3. 问题

| ID | 级别 | 说明 |
| --- | --- | --- |
| M-1 | Medium（已知） | R0-8 GPU 负载/稳定帧仍未采（V56；Task A 门禁不升本切片） |
| M-2 | Medium | 真机拖动/双指 PASS-WEAK（非 15s 目视；无真实双指）；F 无热路径改动，不升 High |
| L-1 | Low | 收藏重启持久化 / 媒体信息三段 UI 矩阵未穷尽（资源已补） |
| L-2 | Low | `TimelinePreviewProvider` / `DisabledPreviewProvider` 现无引用，可后续删除 |
| L-3 | Low | `AspectRotatePanel` / `SpeedPanel` 等仍有 Indigo 硬编码（非本切片） |
| L-4 | Low | 计划 V3 checkbox 未全部勾选（流程债） |

无 Critical / High。

---

## 4. 硬门禁

- 5555 未改动 ✓  
- R0-7 / libsmb2 未触碰 ✓  
- 未标 V2 完整交付 Closed ✓  
- 时间线：未引入 screenshot-raw / grabThumbnail 预览路径 ✓  
