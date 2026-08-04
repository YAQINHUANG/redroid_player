# 暂停全可见窗空槽 Seek 填满 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 在详情时间线**已暂停**且非缩放/非 Scrub 时，对**当前可见窗内全部空槽**（仍以播放头为中心左右交替）做有界串行 `seek → grab → cache → restore`，使可见胶片不再只填相邻 ≤3 槽后长期留灰。

**Architecture:** 复用 SEEK-A 的 `PausedAdjacentFillPlanner` / `PausedAdjacentFillSession` / Controller 接线与 `frozenPlayheadT`；仅把生产路径 `maxSlots` 从 3 提升为「可见空槽数」硬上限（安全 cap）。不改状态机、不改 cancel/restore、不开放播放中 seek。

**Tech Stack:** Kotlin + JUnit4 + Robolectric；现有 `TimelineController` / `PausedAdjacentFillPlanner` / `ThumbnailSlotPlanner(visibleOnly=true)`

## Global Constraints

- 禁止复活 `MainGrabThumbnailProvider` 或 keyframes+grabThumbnail 做 **Scrub 预览**
- 缩放期间：零 seek、零截图、零解码、零 SMB、零本会话调度
- IdleCurrentFrameFill / SEEK-A 游标冻结 / 9:16 fitCenter / PERF-4X 已验收，禁止回退
- **本切片仅暂停态全可见窗空槽**；非目标：播放中后台 seek、左右 pad 屏外预填、磁盘预生成、第二解码实例、Scrub 卡顿、R0-7
- Gate 内禁止 `submit().get()` 嵌套；seek 与 grab 分步异步串行
- `192.168.192.159:5555` 只读；安装仅 `5556`
- 主工作流：`feature-addition`；叠加 `performance-optimization` + TDD
- 勿改 `github/libmpv`、`github/libsmb2`、`github/mpvKt`
- 默认不 commit/push（本轮用户 Part B 禁止再 commit）

---

## 1. 选型说明（相对进度事实源）

`docs/PROJECT-PROGRESS.md` V32「当前阶段与下一切片」：

1. PERF-4X + pause-fill hotfix **已 commit**（Part A）
2. R0-THUMB-FILL 游标不跳证据已齐（SEEK-A hotfix）→ 可评估 Closed（待用户口头确认）
3. 评估关闭 R0-5（A+B+C 已落地）
4. **其后实质开发：全可见窗 seek 填满（高风险）** → **本切片降级为暂停-only**
5. R0-7 / 暂缓 Scrub → 跳过

切片 ID：`R0-THUMB-FILL-SEEK-B`（PausedVisibleWindowSeekFill）。

| 项 | SEEK-A（已落地） | SEEK-B（本切片） | 仍非目标 |
| --- | --- | --- | --- |
| 触发 | 详情 + paused | 同左 | 播放中后台 seek |
| 范围 | 相邻最多 **3** 空槽 | **可见窗全部空槽**（硬 cap） | pad 屏外预填 |
| 游标 | `frozenPlayheadT` | 保持 | — |
| 并发 | 串行 1 | 保持 | 多槽并行 |

---

## 2. 契约（钉死）

| 项 | 契约 |
| --- | --- |
| 门禁 | 与 SEEK-A 相同：`detailVisible && paused && !density && !scrub && !exact && !operating && !pausedFillActive && !idleInFlight` |
| 选槽 | `plan(visibleOnly=true)`；以播放头桶为中心左右交替；跳过 cache hit；`maxSlots = min(visible.size, HARD_CAP)`，`HARD_CAP=48` |
| Seek / Grab / Restore / Cancel | 与 SEEK-A 完全相同（含 `frozenPlayheadT`、独立 `pausedFillSeekInFlight`、1.5s 超时跳槽） |
| 与 Idle | Idle 先填播放头；本会话跳过已缓存桶 |
| 失败 | grab/seek 失败不写 cache；本会话不重试同桶 |
| 日志 | 沿用 `TimelinePerf` `pausedFill bucket=…` |

---

## 3. 文件

| 文件 | 职责 |
| --- | --- |
| Modify: `TimelineController.kt` | `MAX_PAUSED_ADJACENT_SLOTS` → `MAX_PAUSED_VISIBLE_FILL_SLOTS=48`；注释同步契约 |
| Modify: `PausedAdjacentFillPlannerTest.kt` | 新增全窗/高 max 选槽回归 |
| Modify: `TimelinePausedAdjacentFillTest.kt` | 将「≤3 邻槽」改为「可见空槽全填 + restore」；保留播放中/缩放零 seek |
| Modify: `docs/PROJECT-PROGRESS.md` | V33：SEEK-B + R0-5/THUMB-FILL 门禁评估 |
| Create: 本计划 | — |
| Create: `docs/superpowers/reviews/2026-07-19-timeline-paused-visible-window-seek-fill-plan-adversarial-review.md` | 计划对抗审核 |
| Create: `docs/superpowers/reviews/2026-07-19-timeline-paused-visible-window-seek-fill-adversarial-review.md` | 实现对抗审核 |

---

## 4. 任务

### Task 1: Planner 全窗选槽回归（RED→GREEN）

**Files:** `PausedAdjacentFillPlannerTest.kt`

- [ ] **Step 1: RED** — 新增测试：`maxSlots=48`、可见 7 槽、仅中心缓存 → 选出其余 6 个（左右交替顺序）
- [ ] **Step 2: GREEN** — 现有 Planner 已支持任意 maxSlots；若失败仅修测试期望顺序，不改算法除非确有 bug
- [ ] **Step 3:** 保留原 `maxSlots=3` 单测作为 API 契约

### Task 2: Controller 生产上限（RED→GREEN）

**Files:** `TimelinePausedAdjacentFillTest.kt`, `TimelineController.kt`

- [ ] **Step 1: RED** — 将 `pausedFill_seekTargetsAtMostThreePlusRestore_whenPlayheadCached` 改为断言：fill seeks == 可见空槽数（playhead 已缓存时不含中心），且仍有 restore；另断言 `fillSeeks.size > 3`（在 viewport 足够大时）或 `== emptyVisibleCount`
- [ ] **Step 2: GREEN** — `MAX_PAUSED_ADJACENT_SLOTS` 重命名为 `MAX_PAUSED_VISIBLE_FILL_SLOTS = 48`
- [ ] **Step 3:** 跑 `:app:testDefaultDebugUnitTest` 相关类 + 全量单测

### Task 3: 构建、真机、文档

- [ ] Debug APK；装 `5556`；暂停+详情取证（logcat 多槽 pausedFill + HUD 游标不跳）
- [ ] 实现对抗审核 + 更新 `PROJECT-PROGRESS.md` V33
- [ ] **不 commit**（Part B）

---

## 5. 验收

1. 暂停详情：可见窗空槽在会话内陆续出图（可多于 4 张合计），最终 restore。
2. 填槽期间 HUD/红线游标钉在锚点。
3. 播放中 / 缩放 / Scrub：零 pausedFill seek。
4. MainGrab classpath 仍不存在。
5. 1×/4× Idle skip 与 visibleOnly 绘制不回退。

## 6. 回滚

恢复 `MAX_PAUSED_* = 3` 与旧测试断言即可回到 SEEK-A 行为。
