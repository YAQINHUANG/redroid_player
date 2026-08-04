# 播放中邻槽 Lookahead Seek 填槽 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 在 **1× 播放**且胶片条可见时，对播放头旁 **最多 1 个**可见空槽做有界静默暂停 → `seek→grab→cache→restore→恢复播放`，让可见邻槽不再长期灰底；同时不破坏 PERF-4X、SEEK-B、缩放/MainGrab 红线。

**Architecture:** 复用 `PausedAdjacentFillSession` / seek·grab·`frozenPlayheadT` 路径；新增独立 `playLookaheadPlanner(maxSlots=1)` 与「自有暂停」门禁，避免 `onHostPauseChanged(true)` 级联整窗 SEEK-B（48）。会话结束冷却，禁止倍速≥2 调度。不引入第二解码实例、不碰 Scrub/R0-7。

**Tech Stack:** Kotlin + JUnit4 + Robolectric；`TimelineController` / `PausedAdjacentFillPlanner` / 既有 fill 测试夹具

## Global Constraints

- 胶片槽固定 **1:1**；`filmstripVisible` 迷你/详情共用
- 禁止复活 `MainGrabThumbnailProvider`；Scrub 仍 `DisabledPreviewProvider` + 主 Surface
- 缩放期间：零 seek、零截图、零解码、零本会话调度
- PERF-4X：`playing && speed≥2` 跳过播放中 Idle **与** 本切片 lookahead
- SEEK-B：用户真实暂停时仍全可见窗；本切片不得在自有暂停时触发 SEEK-B
- 非目标：全可见窗播放中填满、第二解码器、标尺绘制缓存、磁盘预生成、Scrub、R0-7
- `5555` 只读；安装仅 `5556`
- 主工作流：`feature-addition` + TDD；叠加 `performance-optimization`；默认不 commit

---

## 1. 选型说明（相对进度事实源）

`docs/PROJECT-PROGRESS.md` V38「当前阶段与下一切片」：

1. 本堆叠收尾 commit → **用户本轮明确不要 commit**，跳过
2. **其后：播放中后台 seek 填满（高风险）** → **本切片（降风险 MVP）**
3. 标尺缓存 / 暂缓 Scrub / R0-7 → 跳过

切片 ID：`R0-THUMB-FILL-PLAY-A`（PlayingLookaheadSeekFill）。

| 项 | SEEK-B（已落地） | PLAY-A（本切片） |
| --- | --- | --- |
| 触发 | 用户 paused | **playing ∧ speed&lt;2** |
| 暂停 | 已暂停 | Controller **自有** `setPaused(true)` |
| 槽数 | 可见空槽 ≤48 | **最多 1** 邻空槽 |
| 结束后 | 保持暂停 | **恢复播放** + 冷却 |
| 级联 | — | 自有暂停 **禁止** 触发 SEEK-B |

降风险理由：主实例 seek 必闪邻帧；单槽+冷却把观感成本压到可验收；全窗播放中填满仍为后续债。

---

## 2. 契约（钉死）

| 项 | 契约 |
| --- | --- |
| 门禁 | `filmstripVisible && !paused && speed&lt;2 && !density && !scrub && !exact && !operating && !pausedFillActive && !idleInFlight && now≥cooldown` |
| 选槽 | `plan(visibleOnly=true)`；`PausedAdjacentFillPlanner(maxSlots=1)`；跳过 cache hit 与当前已填桶 |
| 自有暂停 | 置 `playLookaheadOwnedPause=true` **后** 再 `host.setPaused(true)`；`onHostPauseChanged(true)` 若 owned 则 **直接 return**（不 Idle/SEEK-B） |
| 会话 | 复用 `pausedFillSession`；`frozenPlayheadT`；日志 `playFill`（restore 完成亦可用） |
| 结束 | restore 完成 → `setPausedAdjacentFillActive(false)` → 若 `playLookaheadResumePlaying` 则 `setPaused(false)` 并进入冷却（默认 2500ms） |
| 取消 | 缩放/Scrub/`onHostPauseChanged(false)`：cancel/abandon；清除 resume 标志，不强制再 pause |
| 失败 | grab/seek 失败不写 cache；仍 restore 并按标志恢复播放 |
| 与 Idle | Idle 优先填当前桶；lookahead 在 Idle 成功或 cache hit 后 `post` 调度 |

---

## 3. 文件

| 文件 | 职责 |
| --- | --- |
| Modify: `TimelineController.kt` | owned pause / resume / cooldown / `maybeSchedulePlayingLookaheadFill`；restore 完成恢复播放；日志 |
| Modify: `TimelinePausedAdjacentFillTest.kt`（或新建 `TimelinePlayingLookaheadFillTest.kt`） | 播放调度 1 槽+resume；≥2× 零 seek；owned pause 不级联 SEEK-B；缩放零 seek |
| Modify: `docs/PROJECT-PROGRESS.md` | V39 记录本切片 |
| Create: 本计划 + plan/实现对抗审核 | — |

---

## 4. 任务

### Task 1: 单测 RED（播放 lookahead）

**Files:** `TimelinePlayingLookaheadFillTest.kt`

- [x] **Step 1: RED** — `playing_1x_dispatchesOneNeighborSeekThenResumes`
- [x] **Step 2: RED** — `playing_speed2_doesNotDispatchPlayLookahead`
- [x] **Step 3: RED** — `ownedPause_doesNotCascadeFullSeekB`

### Task 2: Controller GREEN

**Files:** `TimelineController.kt`

- [x] 实现门禁、owned pause、maxSlots=1、restore 后 resume、冷却
- [x] Idle 成功/cache hit 后 post 调度
- [x] 跑相关单测绿

### Task 3: 回归 + 真机

- [x] 全量 `:app:testDefaultDebugUnitTest` + `assembleDefaultDebug`
- [x] 装 5556；证据 `build_output/play_fill_qa/`（1× 播放段出现有界 `playFill`；≥2× 跳过；用户暂停仍有 idle/补图）

### Task 4: 文档

- [x] 实现对抗审核 + `PROJECT-PROGRESS.md` V39
- [x] **不 commit**

---

## 5. 验收

1. 1× 播放、胶片可见、邻空槽：≤1 次邻槽 seek + restore + 自动恢复播放；UI 游标冻结于锚点。
2. speed≥2：零 play lookahead seek。
3. 用户真实暂停：仍 SEEK-B（可多槽）；owned pause 路径不得一次填 48。
4. 缩放/Scrub：零本会话调度。
5. 1:1 / filmstripVisible / MainGrab 红线保持。
