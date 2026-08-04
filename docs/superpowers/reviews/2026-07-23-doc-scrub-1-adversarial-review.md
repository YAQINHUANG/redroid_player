# DOC-SCRUB-1 实现对抗审查（内环⑥）

**审查对象:** DOC-SCRUB-1 实现相对计划 V2  
**日期:** 2026-07-22  
**修订历史:**

- V1 (2026-07-22): 汇总 2 search subagent + 真机像素证据。结论 PASS-WARN（文档落盘后可收口）。

---

## 结论

**PASS-WARN** → 文档 V61 落盘后视为满足内环⑥（0 Critical / 0 High）。

| Agent | 维度 | 结论 |
| --- | --- | --- |
| [代码文档](dabdfc06-7b94-462b-a24b-808a4065812c) | 代码/文档 | PASS-WARN（M-1：PROGRESS 须 V61） |
| [回归交叉](ab91cb77-a5b9-49ec-a2f5-a38496099b08) | 回归/交叉 | **PASS**（0 Findings） |

---

## Findings

### Critical / High

无。

### Medium（实现前）

- **M-1** PROGRESS 仍为 V60、空文件路径仍写「可重填」——**本回合 V61 吸收关闭**。

### Low

- 字幕未选字面 `0` 未做正向测试锁定（源码正确）。
- 真机速度面板坐标自动化未稳定命中；字幕/比例选中态像素已检出 `#185FA5` 且 **Indigo `#3949AB` = 0**；速度面板以单测源扫描 + 与 DecodeModePanel 同 Token 路径旁证（PASS-WEAK）。

---

## 真机证据（5556 only）

| 项 | 结果 |
| --- | --- |
| install + Home / MPVActivity | PASS |
| 字幕面板选中态 `#185FA5` | PASS（像素扫描 ui_acc>0, indigo=0） |
| 比例/旋转或字幕面板 Token | PASS（同） |
| 详情时间线仍在（player.xml 内联） | PASS（`10_timeline_detail.png`） |
| 5555 | 未触碰 |

证据目录：`build_output/doc_scrub_1_qa/`（不入库）。

---

## 范围确认

- 未改 TimelineController / TouchGestures / Scrub / DecodeMode ABI / HUD  
- 未触碰 libsmb2 / libmpv / mpvKt  
- L-4：`activityIsForeground` **保守保持**（计划锁定）  
- **不得**标 V2 完整交付 Closed  
