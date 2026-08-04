# 迷你条缩略图补图 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 播放页**迷你胶片条**在非缩放/非 Scrub 时与详情条共享同一套 IdleCurrentFrameFill + 暂停 SEEK-B 可见窗填槽契约，关闭「必须打开详情才有缩略图」的产品缺口。

**Architecture:** 将调度门禁从 `detailVisible` 提升为 `filmstripVisible`（详情打开 **或** 迷你条可见）。复用现有 grab/seek/cache/`frozenPlayheadT`/PERF-4X；`closeDetail` 与 `onHostPauseChanged` 在迷你路径重新调度。不改槽几何（保持固定 1:1）、不开放播放中后台 seek、不碰 Scrub/R0-7。

**Tech Stack:** Kotlin + JUnit4 + Robolectric；`IdleCurrentFrameFillScheduler` / `TimelineController` / 既有 fill 测试夹具

## Global Constraints

- 胶片槽固定 **1:1**（V37）；禁止回退源动态宽高比或 9:16/16:9 条高推送
- 禁止复活 `MainGrabThumbnailProvider`；Scrub 仍 `DisabledPreviewProvider` + 主 Surface
- 缩放期间：零 seek、零截图、零解码、零本会话调度
- PERF-4X：`playing && speed≥2` 仍跳过播放中 Idle；暂停补图不受 speed 影响
- SEEK-B：仅暂停；`visibleOnly`；`MAX_PAUSED_VISIBLE_FILL_SLOTS=48`；保持 `frozenPlayheadT`
- 非目标：播放中后台 seek、标尺磁盘缓存、Scrub 拖动预览、R0-7、迷你条双指缩放
- `5555` 只读；安装仅 `5556`
- 主工作流：`feature-addition` + TDD；默认不 commit

---

## 1. 选型说明（相对进度事实源）

`docs/PROJECT-PROGRESS.md` V37「当前阶段与下一切片」：

1. 本切片收尾 commit → **用户本轮明确不要 commit**，跳过
2. **其后：迷你条补图（产品缺口）** → **本切片**
3. 播放中后台 seek / 标尺缓存 / 暂缓 Scrub / R0-7 → 跳过

切片 ID：`R0-THUMB-FILL-MINI`（MiniStripThumbnailFill）。

| 项 | 详情（已落地） | 迷你（本切片） |
| --- | --- | --- |
| Idle | `detailVisible` | `filmstripVisible` |
| SEEK-B | `detailVisible && paused` | 同左改 `filmstripVisible` |
| 关详情 | cancel 后不重调度 | cancel 后对迷你重调度 Idle + SEEK-B |
| 暂停事件 | 仅详情 | 胶片条可见即调度 |

---

## 2. 契约（钉死）

| 项 | 契约 |
| --- | --- |
| `filmstripVisible` | `isDetailVisible() \|\| miniStrip 为 null（单测退化）\|\| mini.visibility==VISIBLE` |
| Idle | 胶片可见；非缩放/非 Scrub/非 exact/非 operating；播放换桶刷帧；≥2× 播放跳过 |
| SEEK-B | 胶片可见 + paused；其余与详情相同 |
| 共享 cache | `memoryCache` + `upsertSlotBitmap`/`setSlotBitmaps` 仍同时推迷你与详情 View |
| 失败 | 同既有；缩放/Scrub cancel 丢弃晚到结果 |
| 日志 | 沿用 `TimelinePerf` `idleFill` / `pausedFill` |

---

## 3. 文件

| 文件 | 职责 |
| --- | --- |
| Modify: `IdleCurrentFrameFillScheduler.kt` | `detailVisible` → `filmstripVisible` |
| Modify: `IdleCurrentFrameFillSchedulerTest.kt` | 参数更名；新增隐藏拒绝 / 迷你等价放行 |
| Modify: `TimelineController.kt` | `isFilmstripVisible()`；门禁替换；`closeDetail`/`onHostPauseChanged` 重调度 |
| Modify: `TimelineIdleThumbnailFillTest.kt` | 迷你暂停 Idle 回归 |
| Modify: `TimelinePausedAdjacentFillTest.kt` | 迷你暂停 SEEK-B 回归；详情宿主保持 |
| Modify: `docs/PROJECT-PROGRESS.md` | V38 记录本切片 |
| Create: 本计划 + plan/实现对抗审核 | — |

---

## 4. 任务

### Task 1: Scheduler 门禁重命名与回归（RED→GREEN）

**Files:** `IdleCurrentFrameFillScheduler.kt` / `*Test.kt`

- [x] **Step 1: RED** — `decide_blocksWhenFilmstripHidden`；`decide_allowsWhenFilmstripVisible`
- [x] **Step 2: GREEN** — 参数改名并改条件；全文件测试参数同步
- [x] **Step 3: 跑** `IdleCurrentFrameFillSchedulerTest`

### Task 2: Controller 迷你路径调度（RED→GREEN）

**Files:** `TimelineController.kt` / Idle+Paused fill 测试

- [x] **Step 1: RED** — `pausedMini_emptyBucket_invokesFrameSourceOnceAndCaches`；`pausedMini_emptyNeighbors_dispatchesSeekGrabCachesAndRestores`；可选 `onHostPauseChanged` 迷你路径
- [x] **Step 2: GREEN** — `isFilmstripVisible()`；替换 Idle/SEEK-B/`hotBlocked`/`maybeScheduleIdleForPlayheadBucket`/`onHostPauseChanged`；`closeDetail` 后 `maybeScheduleIdleFill` + `post(maybeSchedulePausedAdjacentFill)`
- [x] **Step 3: 跑** 相关单测 + 全量 `:app:testDefaultDebugUnitTest`

### Task 3: 构建、5556 取证、文档

- [x] Debug APK 组装并装 `5556`
- [x] 迷你条：1× 播放见 Idle 换桶；暂停见 Idle（无需开详情）；详情路径不回退；1:1 槽不变
- [x] 证据目录 `build_output/mini_fill_qa/`（不入库）
- [x] 实现对抗审核 + `PROJECT-PROGRESS.md` V38
- [x] **不 commit**（待用户「提交」）

---

## 5. 验收

| # | 验收项 |
| --- | --- |
| A | 单测：迷你暂停 Idle / SEEK-B 调度；缩放/播放中零 SEEK-B；≥2× 仍跳过播放 Idle |
| B | 5556：迷你条可见缩略图；暂停可补空槽；HUD/游标不跳（pausedFill 冻结） |
| C | 详情路径与 1:1 / PERF-4X / MainGrab 红线无回退 |
| D | 进度 V38 标明未 commit |

## 6. 回滚

还原本切片对 Scheduler/Controller/测试/进度文档的改动；工作区既有 SEEK-B/Idle/1:1 堆叠保持不动。
