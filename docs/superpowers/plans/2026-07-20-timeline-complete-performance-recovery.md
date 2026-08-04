# 时间线完整功能与性能修复 Implementation Plan

**修订历史:**

- V1 (2026-07-20): 外环 1 审计定稿。基线 `2be5cc9`；主工作流 `code-review-bugfix`；叠加 `performance-optimization` / `systematic-debugging` / `writing-plans` / TDD。本轮仅计划，禁止改业务源码。
- V2 (2026-07-20): 回应 `docs/superpowers/reviews/2026-07-20-timeline-complete-performance-plan-adversarial-review.md` V1。关闭 Critical C1（松手补图单一权威时序）与 Required R1–R6（缩放起手 abandon、编码前外环 2 门禁、Task B 锁定/RED 区分、R0-2 契约重开、零副作用计数口径、A/D `canFillThumbnails` 边界）；吸收 Suggestion S1–S4（相位骨架、4K SMB 媒体约束、PLAY-A 默认删除、基线对比口径）。**复审前仍禁止编码。**
- V3 (2026-07-20): Task A 开发进度：Step 0–5 工作区已落地（未 commit）；全量单测+Debug APK 绿；Step 6 真机证据与内环⑥对抗审查未完成——不得标 A 验收通过。
- V4 (2026-07-20): Task B 开发进度：Step 1a/1b/2 工作区已落地（未 commit）；全量单测+Debug APK 绿并装 5556；Step 3 仅安装基线（缺 4K SMB 拖动 15s）——不得标 B 验收通过。A 对抗审查已通过。
- V5 (2026-07-20): Task C 开发进度：Step 1–3 工作区已落地（C1+C2a+C2b+C3）；全量单测+Debug APK 绿并装 5556；Step 4 仅安装基线（缺 4K SMB 真实双指）——不得标 C 验收通过。A/B 对抗审查已通过。
- V6 (2026-07-20): Task D 开发进度：Step 1–3 工作区已落地（`canFillThumbnails` + RED 门禁 + 全量单测绿）；未过内环⑥——不得标 D 验收通过。A/B/C 对抗审查已通过。未开 Task E。
- V7 (2026-07-20): Task E 开发进度：Step 1 全量 test+assemble 绿、5556 install Success；Step 2 **部分**——`timeline_4k_smb_100s.mp4` + MPVActivity 播放 A 弱旁证、D pause 弱旁证；**B 拖动 15s / C 真实双指未采**——不得标 E/A–D 真机 Closed / 整体交付 Closed。自检 `2026-07-20-r0-tl-device-gate-dev-selfcheck.md`。
- V9 (2026-07-20): **用户确认 5556 拖动时间线可用**（Task B Step 3 目视关；`B_scrub/logcat` 仍可选）。B+C 主要硬门禁已齐；A/D 弱旁证；不得标整体交付 Closed / E 全契约 Closed。用户授权 commit、不 push。
- V8 (2026-07-20): **用户确认 5556 双指缩放可用**（Task C Step 4 手感关；`C_zoom/logcat` 仍可选）；**B 拖动 15s 仍缺**；用户授权 commit、不 push。不得标整体交付 Closed。

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking. **未过内环③计划对抗复审前禁止编码。**

**Goal:** 在基线 `2be5cc9` 上，把时间线恢复为「正常播放零打断 + 拖动主 Surface 实时预览 + 双指速度线性缩放 + 仅安全空闲补图」，并建立可证伪的前后性能证据；不 rewrite Git 历史。

**Architecture:** 以显式 `TimelineInteractionPhase` 状态机门禁所有 `setPaused` / `seek` / `grabThumbnail` / 重绑；正常播放只走游标外推与缓存绘制；拖动复用 `TimelineSeekCoordinator`（500ms + 主 Surface）；缩放改为速度输入的线性密度模型；缩略图补图仅在**恢复 snapshot 之后仍为用户暂停**时允许。从 `2be5cc9` 前向提交迁移，禁用并删除 PLAY-A 播放中 lookahead（默认路径无灰度开关）。

**Tech Stack:** Kotlin；JUnit4 + Robolectric；`TimelineController` / `TimelineStripView` / `TimelineCoordinateModel` / `TimelineSeekCoordinator`；真机 `192.168.192.159:5556`；日志 tag `TimelinePerf`。

## Global Constraints

- 基线提交：`2be5cc9`（迷你条补图 + 播放中单槽 lookahead 已入库）
- 安装/破坏性操作仅 `192.168.192.159:5556`；`5555` 只读
- 拖动预览：主播放器真实 Surface；禁止 `screenshot-raw`、`grabThumbnail` 作预览、全屏 Bitmap 遮罩、第二播放器
- 双指缩放期间：暂停；零 seek / 零抓图 / 零解码 / 零 SMB；每帧只重绘当前详情条；松手一次完整刷新并恢复原播放状态
- 正常播放路径：**严禁** TimelineController 主动 `setPaused(true)`、`absolute+exact` seek、`grabThumbnail`、全量槽位刷新、重绑隐藏条带
- 迷你时间线始终显示稀疏刻度尺；不得用降刻度/降帧伪装性能
- RED→GREEN 先失败回归；真机双指不得用 ADB 单指替代；真机证据媒体须为 **1× 4K SMB** 真实媒体
- 迁移：仅追加 commit；禁止 `reset` / `rebase` / 删除历史；默认不 push；本计划阶段不 commit
- 不碰 `github/libsmb2` / R0-7 凭证；不复活 `MainGrabThumbnailProvider`
- **契约优先级：** 本计划完整功能验收契约 + AGENTS 时间线硬门禁 > 旧 PLAY-A 计划 > 进度文档中已 Closed 但与本契约冲突的退出条件（见 §3.1、§6.1）

---

## 1. 范围 / 非目标 / 模块边界

### 1.1 范围（做）

| 域 | 内容 |
| --- | --- |
| 正常播放 | 游标墙钟外推 + 稀疏刻度 + 已有内存缓存缩略图绘制；零 pause/seek/grab |
| 拖动预览 | 开始暂停；主 Surface + 受控 exact 预览 seek（目标 ≤500ms）；松手一次 exact + 恢复 |
| 双指缩放 | 开始暂停；速度线性密度；热路径仅详情 invalidate；松手一次刷新 |
| 缩略图 | 仅用户明确暂停、或松手恢复后仍暂停时的安全空闲补图；优先内存缓存 |
| 证据 | 单测计数器 + 5556 `TimelinePerf` / mpv seek 日志前后对比 |

### 1.2 非目标（不做）

- UI Token / 主题大改、浏览壳重构
- 第二解码器、磁盘预生成缩略图服务、标尺绘制缓存大重构（可选后续债）
- 全可见窗「播放中」seek 填满（PLAY-A 的扩展版明确否决）
- R0-7 libsmb2 凭证、WSL/native 重建
- Git history rewrite
- PLAY-A `BuildConfig`/pref 灰度开关（V2 选定：默认路径直接删除/短路，不做半删半留）

### 1.3 模块边界

| 模块 | 职责 | 本计划允许改动 |
| --- | --- | --- |
| `TimelineController` | 状态机、调度、seek/grab 门禁 | 主改（串行 A→E） |
| `TimelineStripView` | 绘制、手势、缩放帧协调 | 缩放输入与零重绑 |
| `TimelineCoordinateModel` | 密度/坐标 | 速度线性 API |
| `TimelineZoomFrameCoordinator` | 帧内样本聚合 | 改为速度样本 |
| `TimelineSeekCoordinator` | 拖动预览采样 | 保持 500ms；修超时/卡顿 |
| `IdleCurrentFrameFillScheduler` / fill planners | 补图决策 | 禁止 playing 路径 grab |
| `MPVActivity` Host | `setPaused` 接线 | 仅计数/透传，不扩职责 |
| `MPVLib.grabThumbnail` | JNI | 不删能力；禁入正常播放/缩放/拖动预览 |

---

## 2. 外环 1 审计结论（基线 `2be5cc9`）

### 2.1 已确认根因假设（可证伪）

| ID | 假设 | 证据 | 状态 |
| --- | --- | --- | --- |
| **H-PLAY-A** | 1× 播放 lookahead 主动 `pause → seek → grab → restore → resume`，打断连续播放 | 源码 `TimelineController.maybeSchedulePlayingLookaheadFill`（`setPaused(true)` → `beginPausedFillSeek`）；计划/审核 `2026-07-20-timeline-playing-lookahead-seek-fill*`；审核记载 `play_fill_qa` A 段 `playFill≥1` | **成立**（与新验收契约直接冲突） |
| **H-IDLE-PLAY** | 正常播放 Idle 路径仍调用 `grabThumbnail`（无 seek，但仍抢 Gate/解码帧） | `IdleCurrentFrameFillScheduler.decide` 在 `!paused` 时仍可 `shouldGrab`；`MpvCurrentFrameThumbnailSource.grabCurrentFrame` → `MPVLib.grabThumbnail`；`TimelinePlaybackPerfTest` 仍断言播放中 Idle upsert | **成立** |
| **H-ZOOM-DELTA** | 缩放是 `deltaSpan` 位移累加 × 灵敏度 6，不是以指尖速度为输入的线性模型 | `TimelineStripView.onScale` 记录 `currentSpan-previousSpan`；`zoomByDeltaSpan`；树内无 `velocity`/`spanVelocity` API | **成立** |
| **H-ZOOM-BEGIN-SEEK** | 缩放起手 `cancelPausedAdjacentFill(dispatchRestore=true)` 可发 restore seek | `beginDensityGesture` L348；对比 `beginScrub` 使用 `dispatchRestore=false` | **成立**（Task C 必修） |
| **H-SCRUB-DEBT** | 拖动预览曾暂缓；协调器已有 500ms + 1.5s 超时，但仍缺「流畅 Surface 预览」真机门禁关闭证据 | 设计 V12 + `PREVIEW_INTERVAL_MS=500`；进度 V10「拖动暂缓」；用户本轮重新纳入完整契约 | **部分成立**（代码骨架在；体验债开） |

### 2.2 状态 × 副作用矩阵（当前基线事实 → 目标）

| 状态 | setPaused | seek | grabThumbnail | 重绑双条带/HUD | 缩略图 plan | 绘制 |
| --- | --- | --- | --- | --- | --- | --- |
| 正常 1× 播放（基线） | **会**（PLAY-A owned） | **会**（邻槽） | **会**（Idle + fill） | 播放路径应仅 invalidate（已修 H1/H4） | Idle/lookahead 会 plan | 游标+刻度+缓存/upsert |
| 正常 1× 播放（**目标**） | **禁止** Controller 主动 | **禁止** | **禁止** | 仅 invalidate | **禁止** | 游标+刻度+只读 cache |
| 用户暂停 | 用户触发 | SEEK-B 可见窗 | Idle + SEEK-B | 开闭详情等完整刷新 | 允许 | 允许 |
| 拖动 Scrub | 开始时若原播放则 pause | Fast/Exact exact | 应禁止（预览用 Surface） | MOVE `refreshSlots=false` | 见 §3.0 权威时序 | 游标连续 |
| 双指缩放 | 开始 pause | **目标 0**（含起手 abandon，禁 restore） | **目标 0** | 应仅详情 invalidate | 见 §3.0 | 每帧详情重绘 |
| 松手后（**目标，权威**） | 先恢复 snapshot 的 play/pause | 仅 Scrub 的一次 Exact commit；缩放松手无 seek | **仅当恢复后仍为用户暂停** | 一次 cache-only `refreshSlots`（≠ SEEK-B） | 同左 | 正常 |

### 2.3 真机采集状态

| 项 | 结果 |
| --- | --- |
| 设备 | `5556` 已 connect；包 `versionCode=8046`；进程曾存活 |
| 缓冲证据 | `build_output/timeline_complete_audit_2026-07-20/logcat_baseline_dump.txt`：`idleFill` + 连续 `pausedFill` + `lavf`/`stream level seek` |
| 交互复现 | **未完成**：采集窗口时前台为 `FileBrowserActivity`，非 `MPVActivity`；18s 清缓冲后 `TimelinePerf=0` |
| 双指/拖动 | **未做**真实双指与拖动交互采集（需人工在 5556 打开 4K SMB） |
| 替代证据 | 源码路径证明 + 既有 reviews 引用的 `play_fill_qa`（工作区可能无目录副本） |
| 5555 | 仅 connect 探测，未 install/stop/clear/写入 |

**结论：** 结构性根因可由源码闭环；流畅度前后量化与完整功能真机验收必须在后续内环⑤⑥于 5556 补齐，**不得假装本轮已完成真机验收**。

基线 dump 可能无 `playFill` 字符串（采集缺口）：前后对比以「无 owned `set property: pause`」「`idleFill=0`」「无邻槽 `pausedFill` 链」为准；采集剧本必须强制前台 `MPVActivity` + 1× 4K SMB（见 §5.1）。

### 2.4 与进度文档漂移（编码前必须外环 2）

`docs/PROJECT-PROGRESS.md` 在计划 V1 时仍写 HEAD `f14b607` + 未入库 V38/V39；实际 `git rev-parse HEAD` = `2be5cc9`。**禁止在进度未同步前进入 Task A 编码**——门禁步骤与文案草案见 §7.0。

---

## 3. 目标状态机与权威松手时序

### 3.0 【权威】松手 / 补图单一时序（关闭 C1）

以下规则为 **唯一权威**；§2.2「松手后」行、§4.4、§5.3、Task D 均必须服从本小节，不得另写矛盾条件。

```text
（缩放或拖动）手势结束
    │
    ├─① 若拖动：先完成 CommittingExact（一次 absolute+exact）
    │
    ├─② 恢复 snapshot 的 play / pause（恢复原播放状态）
    │
    ├─③ 一次 cache-only refreshSlots（refresh ≠ SEEK-B；不 seek、不 grab）
    │
    └─④ 门禁：恢复完成后 host.isPaused()==true（用户暂停 / IdlePaused）？
            ├─ 是 → 允许进入 PostGestureSafeIdleFill（Idle grab / SEEK-B）
            └─ 否（已恢复播放 / IdlePlaying）→ 禁止一切 fill seek/grab；保持 IdlePlaying
```

**硬条件（必须同时满足才可补图）：**

1. 不在 `Scrubbing` / `PinchZooming` / `CommittingExact`；
2. 步骤②已完成（snapshot 已 restore）；
3. 恢复后 `host.isPaused() == true`（用户暂停，或等价 `IdlePaused`）；
4. 非密度手势、非 exact in-flight。

**明确禁止：**

- 原播放中松手后：禁止 Idle grab、禁止 SEEK-B / pausedFill、禁止任何「为补图」的 seek；
- 不得把「松手后一次 refreshSlots」解释为允许 fill；
- 状态图不得写成「先 SafeIdleFill 再 restore」。

### 3.1 契约优先级与 R0-2 重开（关闭 R4）

| 优先级 | 契约 |
| --- | --- |
| P0 | AGENTS 时间线硬门禁 + 本计划 §4 完整功能验收 |
| P1 | 本计划状态机 §3.0 / §3.2 |
| P2 | 旧 PLAY-A / Idle-playing grab 计划与退出条件 → **废止**（由 Task A 删除路径） |
| P3 | 进度 V11/R0-2「保持 deltaSpan 线性」退出条件 → **手感维度重开**：生产热路径改速度模型；`zoomByDeltaSpan` 仅保留作单测对比旁路，不得用于生产 `onScale` |

进度文档外环 2 同步时须写明：R0-2 手感维度因本计划重开为 Required（或等价「重开手感」），直至 Task C 真机真实双指验收关闭。

### 3.2 相位图与硬门禁表

```text
IdlePlaying ──scrub──► Scrubbing ──end/cancel──► CommittingExact
     │                      │                         │
     │                      │                         ▼
     │                      │              ② restore play/pause
     │                      │                         │
     │                      │                         ▼
     │                      │              ③ cache-only refreshSlots×1
     │                      │                         │
     │                      │                         ▼
     │                      │              ④ paused? ──yes──► PostGestureSafeIdleFill
     │                      │                    └──no───► IdlePlaying
     │                      │
     │                      └─pinch──► PinchZooming（互斥；起手 abandon 填槽）
     │
     ├─pinch──► PinchZooming ──end──► ② restore ──► ③ refresh×1 ──► ④ paused? → Fill|IdlePlaying
     │
     └─userPause──► IdlePaused ──（允许 Idle grab / SEEK-B）──► …
```

| Phase | 允许 |
| --- | --- |
| `IdlePlaying` | 游标外推、稀疏刻度、**只读** memory cache 绘制；**禁止** setPaused/seek/grab/全量 refreshSlots/隐藏条带重绑 |
| `Scrubbing` | setPaused(若原播放)、时间线平移、Fast exact≤500ms、主 Surface；禁止 grab 预览、禁止第二播放器；起手 `cancelPausedAdjacentFill(dispatchRestore=false)` |
| `PinchZooming` | setPaused、详情条 invalidate + 速度线性密度；**零 seek/grab/解码/SMB/双条带重绑**（含起手：abandon 填槽、`dispatchRestore=false`，禁止 restore seek） |
| `CommittingExact` | 一次 exact +（随后进入② restore） |
| `IdlePaused` | Idle 当前帧 grab、SEEK-B 可见窗 seek-fill（保持既有冻结游标） |
| `PostGestureSafeIdleFill` | 仅 §3.0 步骤④为真时进入；允许与 `IdlePaused` 相同的补图；完成后回到 `IdlePaused` |
| `OwnedPlayLookahead` | **删除/永不进入**（自 `2be5cc9` 迁出） |

建议实现：Task A 引入 `enum class TimelineInteractionPhase` + `assertAllowed(op)` 骨架（可先覆盖 IdlePlaying / Scrubbing / PinchZooming）；生产计数器见 §5.1。

---

## 4. 完整功能验收契约

### 4.1 正常播放时间线

1. 1× 4K SMB 正常播放时，播放器与时间线连续，无明显周期性闪帧/卡顿。
2. 正常播放路径只允许：游标、稀疏刻度、已有内存缓存缩略图绘制。
3. 正常播放时严禁 TimelineController 主动：`setPaused(true)`、`absolute+exact` seek、`grabThumbnail`、全量槽位刷新、重绑隐藏条带。
4. 必须用回归测试 + 运行时证据（`TimelinePerf` / 计数器 / mpv seek 日志）证明上述零调用（计数口径见 §5.1）。
5. 迷你时间线始终显示稀疏刻度尺；不能因性能而消失。

### 4.2 拖动时间线实时预览

1. 开始拖动时暂停主播放器。
2. 时间线移动连续；播放区使用主播放器 Surface 实时预览。
3. 允许受控预览 seek，目标最多约 500ms 一次；不能出现约 8 秒才跳帧。
4. 松手只做一次 exact seek，恢复拖动前播放状态（随后服从 §3.0）。
5. 不得出现控制区黑屏、详情页播放画面冻结或游标乱跳。
6. 禁止第二播放器、全屏 Bitmap 遮罩、`screenshot-raw`、keyframe 缩略图预览。

### 4.3 双指缩放

1. 缩放开始立即暂停原播放状态；起手 abandon 进行中的填槽，**不** dispatch restore seek。
2. 手势期间只重绘当前详情时间线；零 seek、零抓图、零解码、零 SMB、零普通条带/HUD 重绑。
3. 缩放变化必须与双指滑动**速度**线性对应；慢速可精细控制，快速变化更快。
4. 放大、收缩都连续；收缩不得明显更卡。
5. 松手后：按 §3.0 恢复原播放状态 + 一次 cache-only 刷新；仅仍暂停时才可补图。
6. 必须同时用纯模型测试、帧协调测试和 5556 **真实双指**验收（1× 4K SMB）。

### 4.4 缩略图（服从 §3.0）

1. 缩略图补图只允许在：
   - 用户明确暂停（`IdlePaused`）；或
   - 拖动/缩放松手且 **§3.0 步骤②恢复后仍为暂停**（`PostGestureSafeIdleFill`）。
2. 正常播放、拖动中、双指缩放中、以及「原播放中松手已恢复播放」均不得补图。
3. 需要缩略图时优先使用已有内存缓存；不可为补图打断正常播放。
4. 暂停态可继续 SEEK-B 可见窗填槽（保持 `frozenPlayheadT`）；不得在播放态复活 PLAY-A。
5. 禁止为补图引入第二播放器或 `MainGrabThumbnailProvider` 预览路径。
6. cache-only `refreshSlots` ≠ 补图；不得用 refresh 计数冒充 fill 门禁通过。

---

## 5. 性能采集与前后指标

### 5.1 采集方式与计数口径（关闭 R5）

```powershell
# 5556 only；强制前台 MPVActivity + 1× 4K SMB
adb -s 192.168.192.159:5556 logcat -c
# 人工：打开 4K SMB → 确认 MPVActivity → 1× 播放 30s → 拖动 15s → 详情真实双指捏合/张开各 ≥5 次 → 松手
adb -s 192.168.192.159:5556 logcat -d -v time TimelinePerf:D mpv:V *:S |
  Out-File build_output/timeline_recovery_qa/<slice>/logcat.txt
```

**「Controller 主动 / playingPath」零副作用计数（唯一口径）：**

| 计数器 | 计入 | **排除** |
| --- | --- | --- |
| `playingPathSetPausedCount` | `IdlePlaying` 下由 lookahead / Idle / fill 触发的 `setPaused(true)` | 用户按键暂停；Scrub/Pinch 起止合法 pause；Exact commit 后的 restore；SEEK-B 过程中的 pause |
| `playingPathSeekCount` | 同上路径触发的 seek（含 PLAY-A 邻槽、playing Idle 相关） | Scrub Fast/Exact；用户 seek；Pinch 期间应恒为 0（含起手/松手，cache refresh 除外） |
| `playingPathGrabCount` | `IdlePlaying` 下 Idle/lookahead/`grabThumbnail` | 用户暂停后的 Idle/SEEK-B grab |
| `zoomSeekCount` / `zoomGrabCount` | `PinchZooming` 期间任意 seek/grab（含 begin/end） | cache-only refreshSlots（非 seek） |
| `gestureEndRefreshSlotsCount` | 手势松手后的 cache-only `refreshSlots` | SEEK-B / pausedFill / idleFill |

可选 Host 注入计数器（不依赖 logcat）：上表 + `previewSeekIntervalMs` p50/p95。

### 5.2 基线指标（修复前，`2be5cc9`）

| 指标 | 基线期望（审计） | 来源 |
| --- | --- | --- |
| 1× 播放 `playFill` | ≥1 / 会话（当前设计如此；dump 可能缺字符串） | reviews + 源码 |
| 1× 播放 owned pause / `idleFill` + grab | 换桶会发生 | 源码 + Idle scheduler |
| 1× 播放 mpv seek | PLAY-A 邻槽 seek 存在 | 源码 |
| 缩放起手 restore seek | 填槽进行中捏合可触发 | `beginDensityGesture` |
| 缩放模型 | Δspan 位移，非速度 | 源码 |
| 拖动预览间隔 | 契约 500ms；体验债未关闭 | 协调器常量 |

若基线 dump 无 `playFill`：对比以 owned pause + `idleFill` + `pausedFill` 邻槽链为准（S4）。

### 5.3 目标指标（修复后）

| 指标 | 目标 |
| --- | --- |
| 1× 播放 30s：`playingPath*` pause/seek/grab | **0**（口径 §5.1） |
| 1× 播放：`playFill` 日志 / owned pause 链 | **0**（路径删除） |
| 1× 播放：`idleFill` | **0**（playing 禁 grab） |
| 拖动：连续 Fast seek 间隔 | p95 ≤ ~700ms（目标 500ms 采样；含解码抖动） |
| 拖动：单次 in-flight | ≤ 1.5s 超时释放（已有，保持） |
| 缩放期：`zoomSeekCount`/`zoomGrabCount`/双条带 rebind | **0**（含起手 abandon，无 restore seek） |
| 缩放：相同指尖速度 → 相近 \|Δdensity\|/s（单测） | 线性相关 R² 门槛由测试钉死 |
| 松手后 cache-only `refreshSlots` | **恰好 1**（缩放或拖动结束；**不等于** SEEK-B） |
| 原播放中松手后 fill | **0** seek/grab |

不得以「单测绿」推断流畅；⑤⑥ 必须附 5556 证据目录。

---

## 6. 从 `2be5cc9` 安全迁移（禁止 rewrite）

1. **保留历史：** PLAY-A / Idle-playing / deltaSpan 提交留在 git；新切片用前向 commit 关闭违规路径。
2. **测试翻转：** `TimelinePlayingLookaheadFillTest` 从「应调度 playFill」改为「playing 零 pause/seek/grab」；不得删除文件后无替代回归。
3. **能力保留：** `PausedAdjacentFill*`、SEEK-B、用户暂停 Idle、Scrub Surface 预览、`DisabledPreviewProvider` 保留。
4. **PLAY-A 处理（S3）：** **默认删除/永久短路** `maybeSchedulePlayingLookaheadFill` 及相关 owned 标志；**不做** `BuildConfig` 灰度半留。死代码在对抗审查同意后同切片或紧随清理。
5. **文档：** 每切片更新 `PROJECT-PROGRESS` 修订历史；标明契约优先级高于旧 PLAY-A 计划；R0-2 手感维度按 §3.1 重开直至 Task C 关闭。
6. **禁止：** `git reset --hard`、`rebase -i`、force push、删除 `2be5cc9` 节点。

回滚：任意切片出问题 → `git revert <slice-commit>`（正序），恢复上一可构建点；APK 回退安装上一通用 Debug。

### 6.1 旧契约废止清单

| 旧契约 | 本计划处置 |
| --- | --- |
| PLAY-A「1× 播放邻槽 lookahead」 | 废止；Task A 删除路径 |
| Idle「playing 换桶 grab」 | 废止；`!paused → shouldGrab=false` |
| R0-2 退出「保持 deltaSpan 线性」 | 手感维度重开；生产改速度 API |
| V10「拖动暂缓」 | 本计划重新纳入完整 Scrub 契约（Task B） |

---

## 7. 内环切片（RED→GREEN）

> 每个切片独立可审；共享 `TimelineController.kt` **禁止并行改**。顺序：§7.0 → A → B → C → D → E。

---

### §7.0 编码前外环 2 进度同步门禁（关闭 R2）— **禁止跳过**

在 **任何** Task A 业务源码修改之前，必须完成外环 2 文档同步（可单独小 commit，仅文档；须用户确认后 commit）。

**须写入 `docs/PROJECT-PROGRESS.md` 的事实（文案草案）：**

```markdown
**修订历史新增一条（示例）：**
- Vxx (2026-07-20): 外环 2 同步。HEAD=`2be5cc9`（已含 V38 迷你条 + V39 PLAY-A lookahead）。
  新计划 `docs/superpowers/plans/2026-07-20-timeline-complete-performance-recovery.md`（对抗复审通过后方可编码）
  **取代** PLAY-A 播放中 lookahead 契约；下一切片=该计划 Task A→E。
  R0-2 手感维度重开（速度线性缩放）。真机完整验收未做，不得标 Closed。
  状态：计划待复审 / 禁止编码。

**当前基线表：**
| 根仓提交 | `2be5cc9` |

**当前阶段与下一切片：**
不得再写「一并 commit V38+V39」或「下一步全窗播放中 seek」。
下一动作：本计划对抗复审 → 通过后 Task A（播放零副作用）→ … → E。
R0-THUMB-FILL：PLAY-A 部分被本计划废止；迷你条能力保留，整体 Closed 待完整契约验收后评估。
```

- [x] **Gate:** 进度 HEAD=`2be5cc9`；PLAY-A 标明被本计划取代；下一切片=A→E；未把未做真机写成 Closed；计划状态为待复审/开发中（非「已完成」）。（对照 `PROJECT-PROGRESS` V40；复审 V2 已通过，S7）
- [x] 通过后才可勾选进入 Task A Step 1。

---

### Task A — `R0-TL-PLAY-ZERO`：正常播放零 pause/seek/grab

**边界（关闭 R6）：** 本切片**只**做：(1) 删除/短路 PLAY-A；(2) Idle `!paused → shouldGrab=false`；(3) 翻转相关测试；(4) 引入 `TimelineInteractionPhase` 骨架 + §5.1 计数器挂钩。**不得**引入完整 `canFillThumbnails()`（归 Task D）；不得另造平行补图门禁函数。

**Files:**

- Modify: `github/mpv-android/app/src/main/java/is/xyz/mpv/timeline/TimelineController.kt`
- Modify: `github/mpv-android/app/src/main/java/is/xyz/mpv/timeline/IdleCurrentFrameFillScheduler.kt`
- Modify/Replace: `.../TimelinePlayingLookaheadFillTest.kt`
- Modify: `.../TimelinePlaybackPerfTest.kt`（播放中 Idle 断言翻转）
- Test: 新增 `TimelinePlayingPathZeroSideEffectTest.kt`（若更清晰）
- Optional: `TimelineInteractionPhase.kt`（或同文件 enum）

**Interfaces:**

- Consumes: 现有 Host / memoryCache / filmstripVisible
- Produces: `IdlePlaying` 下 `maybeSchedulePlayingLookaheadFill` 永不产生副作用；`decide(... paused=false)` → `shouldGrab=false`；相位骨架可区分 IdlePlaying

- [x] **Step 0:** 确认 §7.0 门禁已勾选。

- [x] **Step 1: RED — 播放路径零副作用**（口径 §5.1）

```kotlin
@Test
fun playing1x_neverSetPausedSeekOrGrab() {
    // FakeHost 记录 playingPath* 计数（排除用户/手势路径）
    controller.onPlaybackTime(10.0)
    advancePlayheadFrames(/* 使 bucket 变化 */)
    assertEquals(0, host.playingPathSetPausedCount)
    assertEquals(0, host.playingPathSeekCount)
    assertEquals(0, frameSource.playingPathGrabCount)
}
```

Expected RED on `2be5cc9`：lookahead 或 Idle grab 使计数 > 0。  
（落地：`TimelinePlayingPathZeroSideEffectTest`；半成品接力时 GREEN 已齐，基线 RED 由契约/旧路径成立。）

- [x] **Step 2: RED — Idle scheduler 播放禁 grab**

```kotlin
@Test
fun decide_whenPlaying_neverGrabsEvenIfBucketEmpty() {
    val d = scheduler.decide(
        filmstripVisible = true,
        densityGestureActive = false,
        scrubbing = false,
        exactInFlight = false,
        operatingTimeline = false,
        paused = false,
        playheadT = 12.0,
        bucketForPlayhead = 12L,
        cacheAlreadyHasBucket = false,
        nowMs = 1000L
    )
    assertFalse(d.shouldGrab)
}
```

- [x] **Step 3: GREEN — 最小实现**
  - 删除或永久短路 `maybeSchedulePlayingLookaheadFill`（及 owned pause / cooldown / resume 标志）——**无 BuildConfig 灰度**
  - `IdleCurrentFrameFillScheduler.decide`：`if (!paused) return IdleFillDecision(false)`
  - 移除 playing 路径对 lookahead 的 `main.post` 调用
  - 引入 `TimelineInteractionPhase` 骨架；IdlePlaying 断言禁止 pause/seek/grab
  - 保留：`schedulePlayheadPaint`、稀疏刻度、`upsert`/`setSlotBitmaps` 仅来自**已有 cache** 的刷新点（开详情/松手 refresh/暂停补图——暂停补图调度细节留给 D）

- [x] **Step 4: 翻转旧测试**
  - `playing_1x_dispatchesOneNeighborSeekThenResumes` → `playing_1x_doesNotDispatchLookahead`
  - `playingIdleFill_*` 播放中 grab 断言改为零 grab；缓存命中仍可绘制

- [x] **Step 5: 验证**

```powershell
Set-Location E:\Qin\ai\redroid_player\github\mpv-android
$env:JAVA_HOME='D:\Dev\Tools\MicrosoftOpenJDK21\jdk-21.0.11+10'
$env:ANDROID_HOME='D:\Dev\Android\sdk'
$env:ANDROID_SDK_ROOT='D:\Dev\Android\sdk'
.\gradlew.bat :app:testDefaultDebugUnitTest --tests "is.xyz.mpv.timeline.*"
```

Expected: 相关测试 PASS。  
（2026-07-20：全量 `:app:testDefaultDebugUnitTest :app:assembleDefaultDebug --rerun-tasks` BUILD SUCCESSFUL。）

- [ ] **Step 6: 5556 证据（本切片最低）**  
  **媒体：1× 4K SMB**；前台 `MPVActivity`；播放 30s：`playingPath*=0`、`idleFill=0`、无 owned pause、无邻槽 `pausedFill`；刻度仍可见。证据目录 `build_output/timeline_recovery_qa/A_play_zero/`。**未完成不得标验收通过。**

---

### Task B — `R0-TL-SCRUB-SURFACE`：拖动实时预览恢复

**RED 策略（关闭 R3）：** 禁止虚构「基线已绿却标 Expected RED」。本切片分两类测试：

| 类型 | 用例意图 | 基线期望 | 处置 |
| --- | --- | --- | --- |
| **锁定回归** | Scrub 期零 `grabThumbnail`；`PREVIEW_INTERVAL_MS=500` 间隔约束 | 多半已绿 | 保持绿；失败才修；**禁止为「过 RED」削弱断言** |
| **预期失败（若可证伪）** | 须点名基线失败行为：例如 fill 与 scrub 互斥缺口、超时未释放、松手后违反 §3.0 等 | 源码/单测证明会红 | 才写 Expected RED |
| **无单测可红时** | — | — | B 定义为「互斥加固（若审计仍有缺口）+ **5556 证伪门禁**」；不以虚构 RED 驱动空改 |

**Files:**

- Modify: `TimelineController.kt`（begin/move/endScrub；禁止 fill 抢占；松手服从 §3.0）
- Modify: `TimelineSeekCoordinator.kt`（仅当锁定回归或预期失败用例暴露缺口）
- Test: `TimelineControllerScrubTest.kt` / 新增间隔断言（标注锁定 vs RED）

**Interfaces:**

- Consumes: `PREVIEW_INTERVAL_MS=500`、`PREVIEW_SEEK_TIMEOUT_MS=1500`、`DisabledPreviewProvider`
- Produces: Scrub 期零 grab；Fast seek 间隔受 500ms 约束；松手后 fill 服从 §3.0

- [x] **Step 1a: 锁定回归（基线已绿则保持）**  
  `scrubMove_doesNotCallGrabThumbnail` / `scrubFastSeeks_respectPreviewInterval`（常量+协调器 500ms）/ `scrubEnd_whilePlaying_restoresPlaybackWithoutFillGrab`；既有 `scrub_abandonsPausedFillWithoutExtraRestoreSeek` 保持 LOCK。

```kotlin
@Test
fun scrubMove_doesNotCallGrabThumbnail() { /* grabCount stays 0 — LOCK */ }

@Test
fun scrubFastSeeks_respectPreviewInterval() {
    // 连续 move 覆盖 2s；Fast 派发次数与间隔符合 ≈500ms — LOCK（若基线已满足）
}
```

- [x] **Step 1b: 仅当可证伪时写 RED**  
  `scrubExactFail_restoresWasPlaying`：基线 `failExactSeek` 丢弃 snapshot 不 resume → 先红后绿。abandon 路径基线已正确，保持 LOCK 不编造。

- [x] **Step 2: GREEN（仅修真实缺口）**  
  `failExactSeek` 恢复 `wasPlaying`；`confirmExactSeek`/`failExactSeek` 仅 `host.isPaused()` 时 Idle fill；Scrub 起手 abandon/`dispatchRestore=false` 与 Surface+500ms 路径保持。未改 `canFillThumbnails`、未改 C/D/E。

- [x] **Step 3: 5556**  
  **媒体：1× 4K SMB**；拖动 15s：时间线连续；画面跟随；无黑屏；log 无 `screenshot-raw`；seek 间隔无 ~8s 空洞；原播放中松手后无 fill。证据 `.../B_scrub/`。  
  - [x] **目视（用户确认，2026-07-20）：** 5556 拖动时间线可用（「拖动没问题」）。  
  - [ ] **logcat 证据（可选）：** `B_scrub/scrub_15s_logcat.txt` 仍未落盘——不得仅凭 logcat 标 Task B 全切片 Closed，但用户目视已验收。

---

### Task C — `R0-TL-ZOOM-VELOCITY`：双指速度线性缩放

**含 R1：** 进入 `PinchZooming` 时必须 `cancelPausedAdjacentFill(dispatchRestore=false)`（abandon，与 Scrub 一致）；`begin→end` 期间 `zoomSeekCount==0` 且 `playingPathSeekCount` 不因 pinch 增加（cache refresh 除外）。

**含 R4：** 生产热路径退役 `zoomByDeltaSpan`；速度 API 为唯一手势入口；deltaSpan 可留作单测对比。

**Files:**

- Modify: `TimelineController.kt` — `beginDensityGesture` abandon；`endDensityGesture` 服从 §3.0（先 restore，再条件 fill——条件调度可先短路到 D 的 `canFillThumbnails`，但**不得**在仍播放时调用 fill）
- Modify: `TimelineCoordinateModel.kt` — 新增 `zoomBySpanVelocity(spanVelocityPxPerSec: Float)`（或等价）
- Modify: `TimelineZoomFrameCoordinator.kt` — 帧内聚合速度样本
- Modify: `TimelineStripView.kt` — `onScale` 用 `detector` 时间增量算速度
- Test: `TimelineCoordinateModelTest.kt`、`TimelineZoomFrameCoordinatorTest.kt`、缩放零 seek 回归（含起手）

**Interfaces:**

- Consumes: `ScaleGestureDetector.currentSpan/previousSpan` + event time
- Produces: `Δdensity ∝ spanVelocity`；慢速精细、快速更大；pinch 期零 seek

- [x] **Step 1: RED — 模型**

```kotlin
@Test
fun zoom_spanVelocity_linear_slowVsFast() {
    val slow = model.copyLike(); val fast = model.copyLike()
    slow.zoomBySpanVelocity(200f)   // px/s
    fast.zoomBySpanVelocity(800f)
    val dSlow = abs(ln(slow.density / d0))
    val dFast = abs(ln(fast.density / d0))
    assertTrue(dFast > dSlow * 3.0f) // 钉死线性比例带
}
```

- [x] **Step 2: RED — 帧协调 + 起手零 seek**

```kotlin
@Test
fun pinchBeginToEnd_seekAndGrabRemainZero() {
    // 若基线有进行中的 pausedFill，beginDensityGesture 后不得出现 restore seek
    assertEquals(0, zoomSeekCount)
    assertEquals(0, zoomGrabCount)
}
```

同一显示帧多事件：只应用一次合并速度；缩放期 `uiRebindCount` 不增。

- [x] **Step 3: GREEN**  
  实现速度模型；`beginDensityGesture` 改为 `dispatchRestore=false`；`endDensityGesture`：先 `setPaused(!wasPlaying)`，再 cache refresh；fill 仅当仍暂停（实现可委托即将到来的 D，但行为须符合 §3.0）；退役热路径 `zoomByDeltaSpan`。

- [ ] **Step 4: 5556 真实双指**  
  **媒体：1× 4K SMB**；捏合/张开各 ≥5 次；收缩不明显更卡；松手恢复播放；log 缩放期零 seek（含起手）。证据 `.../C_zoom/`。**ADB 单指不能替代。**  
  - [x] **手感（用户确认，2026-07-20）：** 5556 真实双指缩放可用（含灵敏/死区补丁后）；R0-2 手感维度可关。  
  - [ ] **logcat 证据（可选）：** `C_zoom/logcat.txt` 仍未落盘——不得仅凭 logcat 标 Task C 全切片 Closed，但用户手感已验收。

---

### Task D — `R0-TL-THUMB-SAFE`：安全空闲补图门禁收紧

**边界（关闭 R6）：** 本切片**独占**统一 `canFillThumbnails()`（覆盖 scrub/pinch/post-commit/playing）。Task A 不得已存在平行门禁；若 A 仅有 `!paused` 短路，D 将其收束进 `canFillThumbnails()` 并删除重复条件散落。共享 `TimelineController.kt` 仍串行，本切片在 C 之后。

**权威条件：** `canFillThumbnails()` ≡ §3.0 硬条件（恢复后仍暂停等）。

**Files:**

- Modify: `TimelineController.kt`（`maybeScheduleIdleFill` / `maybeSchedulePausedAdjacentFill` 入口统一走 `canFillThumbnails()`；`endDensityGesture`/`Exact confirm` 后调度服从 §3.0）
- Test: `TimelineIdleThumbnailFillTest.kt`、`TimelinePausedAdjacentFillTest.kt`、新增 post-gesture 条件测试

**Interfaces:**

- Consumes: `host.isPaused()`、`!scrubbing`、`!densityGestureActive`、相位 ∈ {IdlePaused, PostGestureSafeIdleFill}
- Produces: 仅用户暂停或松手恢复后仍暂停时可 grab/SEEK-B

- [x] **Step 1: RED**（2026-07-20 工作区）

```kotlin
@Test
fun fill_blocked_whilePlayingScrubbingOrPinching() { ... }

@Test
fun fill_blocked_afterGesture_whenRestoredToPlaying() { ... } // §3.0：原播放中松手

@Test
fun fill_allowed_whenUserPaused_detailOrMiniVisible() { ... }

@Test
fun fill_allowed_afterScrubCommit_whenStillPaused() { ... } // 恢复后仍暂停
```

  落地：`TimelineThumbSafeFillGateTest`（含 `canFillThumbnailsForTest` API 断言）。

- [x] **Step 2: GREEN**（2026-07-20 工作区）  
  统一 `canFillThumbnails()`；拖动/缩放取消补图；松手路径：**先 restore → refresh×1 → if (canFill) schedule**；优先 `memoryCache.get`。

- [x] **Step 3: 回归**（2026-07-20 工作区）  
  SEEK-B / 游标冻结 / PERF-4X（≥2× 本就无 playing fill）不回退；全量 `:app:testDefaultDebugUnitTest` BUILD SUCCESSFUL。**未过内环⑥**——不得标 D Closed。

---

### Task E — `R0-TL-DEVICE-GATE`：5556 完整验收与文档

**Files:**

- Create: `docs/superpowers/reviews/YYYY-MM-DD-timeline-complete-performance-recovery-adversarial-review.md`
- Modify: `docs/PROJECT-PROGRESS.md`（外环 2/⑦）
- Evidence: `build_output/timeline_recovery_qa/E_full/`（不入库）

- [x] **Step 1:** 全量

```powershell
.\gradlew.bat :app:testDefaultDebugUnitTest :app:assembleDefaultDebug
```

（2026-07-20 Task E：BUILD SUCCESSFUL。）

- [ ] **Step 2:** 仅 5556 安装通用 APK；**1× 4K SMB**；走完契约 4.1–4.4 清单；前台必须为 `MPVActivity`。  
  （2026-07-20：install Success；已打开 `nassmb://smb/r1/timeline_4k_smb_100s.mp4`；A 32s 弱旁证 + D pause 弱旁证；**B 拖动 + C 双指用户确认通过**（目视；logcat 可选）；**完整契约 4.1–4.4 未全 Closed**（A/D 弱旁证）——Step 2 部分完成。）
- [ ] **Step 3:** 对抗审查（内环⑥）；无严重/高未修项。
- [x] **Step 4:** 用户确认后再 commit（2026-07-20 用户授权 commit、不 push；B 仍 Required）。

---

## 8. 回滚方案

| 层级 | 动作 |
| --- | --- |
| 单切片 | `git revert <commit>`；重装上一 APK 至 5556 |
| 半成品工作区 | 丢弃未提交 diff；回到 `2be5cc9` 或最后绿提交 |
| 行为 | 默认安全路径（零播放打断）；无灰度 flag 可回退时用 revert |
| 禁止 | `reset --hard` 公共历史、force push、删 tag/commit |

---

## 9. 对抗审查闭环（V2 ↔ 审查 V1）

| 审查 ID | 问题摘要 | 计划修订位置 | 关闭状态 |
| --- | --- | --- | --- |
| **C1** | 松手补图时序/条件自相矛盾 | §3.0 权威时序；同步 §2.2、§3.2、§4.4、§5.3、Task D | **已关闭（待复审确认）** |
| **R1** | 缩放起手可发 restore seek | §2.1 H-ZOOM-BEGIN-SEEK；§3.2 PinchZooming；Task C Step 2–3 | **已关闭（待复审确认）** |
| **R2** | 编码前须外环 2 同步进度 | §2.4；§7.0 门禁 + 文案草案 | **已关闭（待复审确认）** |
| **R3** | Task B 可能虚构 RED | Task B「RED 策略」表：锁定回归 vs 预期失败 vs 无 RED 时 5556 门禁 | **已关闭（待复审确认）** |
| **R4** | R0-2 deltaSpan 与速度模型冲突 | §3.1 契约优先级；§6.1；Task C；Global Constraints | **已关闭（待复审确认）** |
| **R5** | 零副作用计数口径不清 | §5.1 计入/排除表；§4.1/§5.3/Task A 引用 | **已关闭（待复审确认）** |
| **R6** | Task A/D 门禁边界 | Task A「边界」；Task D「独占 canFillThumbnails」；顺序 A→D | **已关闭（待复审确认）** |
| S1 | 相位 enum 落入 Task A | Task A Step 3 / §3.2 | **已吸收** |
| S2 | A/B/C 5556 写明 4K SMB | Task A/B/C Step 真机；Global Constraints | **已吸收** |
| S3 | PLAY-A 灰度二选一 | §1.2 / §6.4：默认删除，无灰度 | **已吸收** |
| S4 | 无 playFill 时的对比口径 | §2.3 / §5.2 | **已吸收** |

**复审最低标准（来自审查门禁裁定）：** Critical=0 且 Required=0（或逐条确认已并入正文）。本表「已关闭」= 开发 Agent 自检已写入计划；**不构成复审通过**。

---

## 10. 对抗审查准备材料（给独立复审 Agent）

1. 本计划 **V2**（本文件）  
2. 审查原文：`docs/superpowers/reviews/2026-07-20-timeline-complete-performance-plan-adversarial-review.md`  
3. 审计证据目录：`build_output/timeline_complete_audit_2026-07-20/`  
4. 关键源码锚点：  
   - `maybeSchedulePlayingLookaheadFill`  
   - `maybeScheduleIdleFill` / `IdleCurrentFrameFillScheduler.decide`  
   - `beginDensityGesture`（`dispatchRestore=true` 基线事实）/ `endDensityGesture`  
   - `beginScrub`（`dispatchRestore=false`）  
   - `MpvCurrentFrameThumbnailSource.grabCurrentFrame`  
   - `zoomByDeltaSpan` / `TimelineStripView.onScale`  
5. 既有设计：`docs/superpowers/specs/2026-07-17-paused-realtime-timeline-preview-design.md`  
6. 冲突说明：PLAY-A 与 R0-2 deltaSpan 退出条件与本契约对立 → 以 §3.0/§3.1 为准  
7. **缺口：** 完整 4K SMB 交互真机曲线待内环补采；审查应聚焦计划可检验性与切片边界，而非假装流畅已验证

---

## 11. 本轮完成定义

- [x] 技能与项目文档已读；主工作流 `code-review-bugfix`
- [x] codegraph 核对关键源码锚点（含 beginDensityGesture restore）
- [x] 根因假设与证据写入本计划
- [x] 正式计划 V1 落盘
- [x] 对抗审查 V1 已收到；计划修订为 V2 关闭 C1 + R1–R6
- [ ] 独立对抗**复审**（等待主项目管理 / 审查 Agent）
- [ ] **禁止**进入内环④编码，直至计划复审通过
- [ ] §7.0 外环 2 进度同步（复审通过后、Task A 编码前）

**外环 1 / 计划修订 Agent 声明：** 未修改业务源码；未 commit；未 push。计划 V2 就绪接受复审；**不自行宣称复审通过**。
