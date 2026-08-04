# 对抗审核：胶片槽宽 48dp + fitCenter

**修订历史:**

- V1 (2026-07-19): IdleCurrentFrameFill 验收缺陷修复后的内环⑥审核。

## 范围

详情时间线槽位默认宽度与缩略图绘制/缓存缩放比例（RENDER-A V2）。

## 需求符合

| 验收项 | 结论 |
| --- | --- |
| 槽位更窄，可见窗更多帧 | 通过：`DEFAULT_SLOT_WIDTH_DP/PX` 72→48；Strip/Controller/Planner 同源 |
| 保持宽高比、不拉伸 | 通过：`FilmstripBitmapFit.fitCenter` 绘制；`scaleToSlot` 用 `fitInsideSize` |
| 不碰红线（MainGrab / 缩放解码 / Scrub / 4×） | 通过：仅几何与 draw/scale 路径 |
| RED→GREEN 单测 | 通过：`FilmstripSlotGeometryTest` + `FilmstripBitmapFitTest` |
| 构建/安装 | 通过：`:app:testDefaultDebugUnitTest` + `assembleDefaultDebug`；5556 install Success |

## 问题分级

| 级别 | 项 | 说明 |
| --- | --- | --- |
| 低 | 槽高未随 48dp 联动 | 胶片条高度仍由布局决定；窄槽 + 高条时 letterbox 留白可能更明显，属预期 fitCenter 行为 |
| 低 | 缓存键仍用 OUT_W×OUT_H | 实际 bitmap 尺寸可变；键尺寸为逻辑桶标识，不影响命中一致性 |
| 建议 | 真机目视 | 需人工确认 48dp 是否仍偏大/偏小；若需再调只改 `DEFAULT_SLOT_WIDTH_DP` 并同步 Planner |

## 无严重/高问题

未发现 stretch 残留路径；`drawBitmap(bmp, null, slotRect)` 与 `createScaledBitmap(src, OUT_W, OUT_H)` 已移除。

## 结论

内环⑥通过（代码/单测/构建）。真机比例与槽宽手感待用户验收；未宣称切片 Closed。
