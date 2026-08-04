# R0-TIMELINE-RENDER-A：胶片槽位几何对齐 Implementation Plan

**修订历史:**

- V3 (2026-07-19): 用户验收：槽/条须按 **9:16（宽:高）**；播放区迷你条仍显「拉伸」。根因：迷你条 44dp 胶片带把槽高拉满成扁长方形。契约：**槽高=槽宽×16/9**；`slotContentRect` 迷你/详情同源；`player.xml` 条高与 `dimens`/`FilmstripSlotGeometry` 同步（约 105dp / 119dp）；绘制仍 fitCenter。
- V2 (2026-07-19): 用户验收 IdleCurrentFrameFill 后反馈槽位过大+拉伸变形。契约修订：**默认槽宽 72dp→48dp**（Strip/Controller/`ThumbnailSlotPlanner.DEFAULT_SLOT_WIDTH_PX` 同步）；绘制与缓存缩放改为 **fitCenter / fitInside**（保持 bitmap 宽高比，letterbox/pillarbox），禁止 `FIT_XY`/stretch 填满槽位。
- V1 (2026-07-19): 初版——槽宽与 planner 对齐为 72dp；深色玻璃色板。

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 让时间线胶片绘制宽度与 `ThumbnailSlotPlanner` 槽宽一致，缩放时槽位像素宽恒定、时长随密度变化，消除绘制与规划错位；并落地深色玻璃胶片色板（不改视频 Surface / Scrub / 缩略图解码）。V2 起默认槽宽 48dp，缩略图按原始比例 fit 进槽。

**Architecture:** 抽出纯 Kotlin `FilmstripSlotGeometry` 计算槽位 left/right；`TimelineStripView` 与 `TimelineController` 共用 `dp(DEFAULT_SLOT_WIDTH_DP)` 构造的 `ThumbnailSlotPlanner`；绘制只读 `planner.slotWidthPx`。V2 增加 `FilmstripBitmapFit`（fitInside 尺寸 + fitCenter 目标矩形）。缩略图生成与 Scrub 预览仍按既有设计冻结，本切片不引入解码服务。

**Tech Stack:** Kotlin + JUnit4 + Android View Canvas

## Global Constraints

- 禁止 seek / grabThumbnail / SMB 预取进入缩放热路径
- 禁止恢复 `MainGrabThumbnailProvider` 或截图遮罩预览
- 视频 Surface 保持深色全黑；仅改时间线条带绘制色与几何
- `192.168.192.159:5555` 只读；安装仅 `5556`
- 主工作流：`ui-refactor`；行为几何用 TDD
- **V2 契约**：`FilmstripSlotGeometry.DEFAULT_SLOT_WIDTH_DP = 48f`；`ThumbnailSlotPlanner.DEFAULT_SLOT_WIDTH_PX = 48f`（@1x 回退）；绘制禁止 stretch

---

## 1. 范围

### 包含

- 槽位绘制宽度 = planner `slotWidthPx`（默认 **48dp→px**，V2）
- Controller / Strip 规划器同宽
- 空槽 / 标尺 / 轨道 / 中线色板对齐原型深色玻璃（`player_tl_*` Token）
- 单元测试：几何、相邻槽贴合、密度变时长不变像素宽
- **V2**：`FilmstripBitmapFit` + 绘制/scaleToSlot 保持宽高比

### 不包含

- 缩略图解码 / 磁盘预取 / 第二实例
- Scrub 预览恢复
- 播放器顶底栏 chrome 大改（R0-5-B）
- R0-1/R0-2 真机深挖、R0-7

## 2. 文件

| 文件 | 职责 |
| --- | --- |
| `timeline/FilmstripSlotGeometry.kt` | 纯函数 left/right；`DEFAULT_SLOT_WIDTH_DP=48` |
| `timeline/FilmstripBitmapFit.kt` | fitInside / fitCenter 纯几何（V2） |
| `timeline/ThumbnailSlotPlanner.kt` | 暴露 `slotWidthPx`；默认常量 48 |
| `timeline/TimelineStripView.kt` | dp(48) planner；绘制用几何 + fitCenter |
| `timeline/TimelineController.kt` | 同宽 planner；scaleToSlot 用 fitInside |
| `res/values/colors.xml` | `player_tl_*` |
| 单测 `FilmstripSlotGeometryTest.kt` / `FilmstripBitmapFitTest.kt` | RED→GREEN |

## 3. 任务

### Task 1–4（V1）

- [x] 几何纯逻辑、Strip/Controller 接线、深色玻璃 Token、单测+APK（见历史 V1）

### Task 5（V2）：窄槽 + 保持宽高比

- [x] `DEFAULT_SLOT_WIDTH_DP/PX = 48`；Strip/Controller 注释同步
- [x] `FilmstripBitmapFit` + 单测（16:9 letterbox、4:3 fitInside 不拉伸）
- [x] `drawFilmstrip` 先画槽底再 fitCenter `drawBitmap`
- [x] `scaleToSlot` 改为 fitInside `OUT_W×OUT_H`，禁止 `createScaledBitmap(src, OUT_W, OUT_H)` 拉伸
- [x] 单测+Debug APK；装 5556；更新 `PROJECT-PROGRESS`

### Task 6（V3）：9:16 槽高 + 条带高度同源

- [x] `FilmstripSlotGeometry`：`ASPECT 9:16`、`slotHeightPx`、`slotContentRect`、`mini/detailStripHeightDp`
- [x] `TimelineStripView.drawFilmstrip` 迷你/详情共用 9:16 内容区 + fitCenter（禁止拉满胶片带）
- [x] `dimens.xml` + `player.xml`：迷你 44→105.33dp，详情 168→119.33dp
- [x] 单测（9:16 几何 + 两路径不拉伸）+ Debug APK + 5556；对抗审核；`PROJECT-PROGRESS` V26

## 4. 验收

- 单测证明绘制宽与 planner 一致；默认槽宽为 48dp
- 单测证明槽高=宽×16/9；条高覆盖标尺+pad+槽
- 单测证明 fit 保持宽高比、不拉伸（含 9:16 目标槽）
- 缩放时胶片格像素宽稳定、时间跨度随密度变
- 无新的 thumbnail / seek 路径
- 5556 可选冒烟：播放区+详情目视竖屏槽、帧不变形
