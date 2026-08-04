# 对抗审核：胶片槽 9:16 + 迷你/详情条高同源

**修订历史:**

- V1 (2026-07-19): 用户验收「时间线按 9:16、播放区仍拉伸」后的内环⑥审核。

## 范围

槽内容区宽高比、条带高度与迷你/详情绘制路径（RENDER-A V3）。

## 需求符合

| 验收项 | 结论 |
| --- | --- |
| 槽内容 9:16（宽:高） | 通过：`ASPECT_WIDTH/HEIGHT` + `slotHeightPx`；默认 48×85.33dp |
| 条高与几何同源 | 通过：`miniStripHeightDp`/`detailStripHeightDp` ↔ `dimens.xml` ↔ `player.xml` |
| 迷你+详情不拉伸 | 通过：共用 `slotContentRect` + `FilmstripBitmapFit.fitCenter`；`scaleToSlot` 仍 fitInside |
| 不碰红线 | 通过：未触 MainGrab / Scrub / 4× / 5555 |
| RED→GREEN 单测 | 通过：`FilmstripSlotGeometryTest` + `FilmstripBitmapFitTest` 扩展 |
| 构建/安装 | 通过：`:app:testDefaultDebugUnitTest` + `assembleDefaultDebug`；5556 install |

## 根因（播放区「拉伸」）

播放区即 `timelineMiniStrip`（与详情同为 `TimelineStripView`）。V2 已 fitCenter，但迷你条高 **44dp**、标尺 16dp → 胶片带约 28dp，槽宽 48dp 被**拉满带高**成扁长方形；16:9 源几乎铺满，视觉上像拉伸。非第二条 stretch API。

## 问题分级

| 级别 | 项 | 说明 |
| --- | --- | --- |
| 低 | 缓存 `OUT_W×OUT_H` 仍 160×90 | 逻辑桶键；绘制进 9:16 槽靠 fitCenter letterbox，不影响比例 |
| 低 | dimen 四舍五入 85.33dp | 与 `48×16/9` 浮点差 <0.01dp，可接受 |
| 建议 | 真机目视 | 确认迷你条增高后底栏是否遮挡；16:9 片源上下留白是否可接受 |

## 无严重/高问题

未发现第二处 `FIT_XY` / `drawBitmap` 拉满槽矩形路径；迷你与详情已同源。

## 结论

内环⑥通过（代码/单测/构建/5556 安装）。真机 9:16 观感待用户验收；未宣称切片 Closed；未 commit。
