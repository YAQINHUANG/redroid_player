# R0-TIMELINE-RENDER-A：胶片槽位几何对齐 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 让时间线胶片绘制宽度与 `ThumbnailSlotPlanner` 槽宽一致，缩放时槽位像素宽恒定、时长随密度变化，消除 72dp 绘制 vs 80px 规划错位；并落地深色玻璃胶片色板（不改视频 Surface / Scrub / 缩略图解码）。

**Architecture:** 抽出纯 Kotlin `FilmstripSlotGeometry` 计算槽位 left/right；`TimelineStripView` 与 `TimelineController` 共用 `dp(72)` 构造的 `ThumbnailSlotPlanner`；绘制只读 `planner.slotWidthPx`。缩略图生成与 Scrub 预览仍按既有设计冻结，本切片不引入解码服务。

**Tech Stack:** Kotlin + JUnit4 + Android View Canvas

## Global Constraints

- 禁止 seek / grabThumbnail / SMB 预取进入缩放热路径
- 禁止恢复 `MainGrabThumbnailProvider` 或截图遮罩预览
- 视频 Surface 保持深色全黑；仅改时间线条带绘制色与几何
- `192.168.192.159:5555` 只读；安装仅 `5556`
- 主工作流：`ui-refactor`；行为几何用 TDD

---

## 1. 范围

### 包含

- 槽位绘制宽度 = planner `slotWidthPx`（默认 72dp→px）
- Controller / Strip 规划器同宽
- 空槽 / 标尺 / 轨道 / 中线色板对齐原型深色玻璃（`player_tl_*` Token）
- 单元测试：几何、相邻槽贴合、密度变时长不变像素宽

### 不包含

- 缩略图解码 / 磁盘预取 / 第二实例
- Scrub 预览恢复
- 播放器顶底栏 chrome 大改（R0-5-B）
- R0-1/R0-2 真机深挖、R0-7

## 2. 文件

| 文件 | 职责 |
|---|---|
| `timeline/FilmstripSlotGeometry.kt` | 纯函数 left/right |
| `timeline/ThumbnailSlotPlanner.kt` | 暴露 `slotWidthPx`；默认常量 |
| `timeline/TimelineStripView.kt` | dp(72) planner；绘制用几何；Token 色 |
| `timeline/TimelineController.kt` | 同宽 planner |
| `res/values/colors.xml` | `player_tl_*` |
| 单测 `FilmstripSlotGeometryTest.kt` 等 | RED→GREEN |

## 3. 任务

### Task 1：几何纯逻辑 + 失败测试

- [x] 写 `FilmstripSlotGeometry.slotLeft(model, tCenter, slotWidthPx)`
- [x] 测试：相邻桶中心差 = slotDuration；绘制宽 = slotWidthPx；密度×2 时像素宽不变、槽时长减半
- [x] 实现至绿

### Task 2：Strip / Controller 接线

- [x] Strip：`ThumbnailSlotPlanner(dp(72f))`，`drawFilmstrip` 用几何 API + 可选 gap
- [x] Controller：`ThumbnailSlotPlanner(host.context().resources.displayMetrics.density * 72f)`（单测回退默认 px）
- [x] 跑相关单测

### Task 3：深色玻璃 Token

- [x] `player_tl_*` 写入 `colors.xml`（对齐原型 glass/bad）
- [x] Strip paints 使用同值 parseColor（与 Token 对齐；避免 View 单测强依赖 Resources）

### Task 4：验证与文档

- [x] `:app:testDefaultDebugUnitTest` + `assembleDefaultDebug` 通过
- [x] 更新 `PROJECT-PROGRESS` V16
- [ ] 5556 冒烟（可选）与提交待用户确认

## 4. 验收

- 单测证明绘制宽与 planner 一致
- 缩放时胶片格像素宽稳定、时间跨度随密度变
- 无新的 thumbnail / seek 路径
- 5556 可选冒烟：打开详情时间线目视槽格随缩放变密/变疏
