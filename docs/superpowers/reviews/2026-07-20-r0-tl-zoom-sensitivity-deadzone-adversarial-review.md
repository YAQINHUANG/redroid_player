# Task C 手感补丁：双指缩放灵敏度 + 中线死区 对抗审查

**修订历史:**

- V1 (2026-07-20): 独立对抗审查 Agent（`cursor-grok-4.5-high-fast`，与实施/自检 V6 的开发 Agent 分离）审查「不灵敏 + 中线死区」修复；主工作流 `code-review-bugfix` + `code-review-and-quality` / `verification-before-completion`。本轮只新增本审查文档，未改业务源码、未 commit、未 push。
- V2 (2026-07-20): **附录**——用户 **2026-07-20 确认 5556 双指缩放可用**（手感验收关）；仍缺 `C_zoom/logcat`；不得标时间线完整交付 Closed。

---

## 审核结论

**有条件通过（代码可留工作区；手感 Closed 仍阻塞）。**

| 分级 | 数量 |
| --- | --- |
| Critical | **0** |
| Required | **0** |
| Suggestion | **4** |

- 速度模型仍为 `Δlog(density) ∝ velocity × Δt`；增益改为 `SPAN_VELOCITY_LOG_GAIN = ZOOM_SENSITIVITY / 1000f`（=0.006），有常量关系 + 慢速可感知单测锁，**非裸 magick**。
- 热路径自管 span（`TimelinePinchSpanMath` + `recordPinchSpanVelocity`）；`onScale` 仅兼容返回，**不再写速度**；8px 中线小位移 Robolectric 单测钉死绕过 spanSlop。
- 手势期零 seek/grab 既有单测本轮复跑仍绿；未发现本补丁新引入 seek/I/O。
- spanSlop 绕过**未新引入** Controller 级 scrub 取消缺口（基线 `abortScrubForPinch` 仅清本地标志，早已存在）；第二指起手路径与 HEAD 一致。
- **条件：** 不得标手感 / Task C / R0-2 手感 Closed；须 5556 **1× 4K SMB 真实双指**复验（自检 V6 已诚实声明）。

---

## 审查范围与方法

| 项 | 事实 |
| --- | --- |
| 范围 | 仅「灵敏度 + 中线死区」补丁（自检 **V6**）；不重审整切片 C 开 D 裁定 |
| 对照 | 计划 Task C 速度模型；AGENTS 缩放硬门禁；自检 V6；前序 C 对抗审查 V1 |
| 源码 | `TimelineCoordinateModel`、`TimelinePinchSpanMath`、`TimelineStripView`（热路径）、相关单测 |
| codegraph | `codegraph_explore`：`zoomBySpanVelocity` / `SPAN_VELOCITY_LOG_GAIN` / `recordPinchSpanVelocity` / `onScale` / `onTouchEvent` |
| 复跑单测（本 Agent，`--rerun-tasks`） | `TimelineCoordinateModelTest`、`TimelineStripViewZoomHotPathTest`、`TimelineZoomFrameCoordinatorTest`、`TimelinePinchZoomZeroSideEffectTest`、`TimelinePlayingPathZeroSideEffectTest` → **BUILD SUCCESSFUL**（约 1m 14s） |
| 真机手感 | **未由本 Agent 复验**；开发称 5556 已装、未宣称 Closed——接受为开放条件 |

**方法：** 对照计划速度契约与 V6 RED 清单；核对生产热路径是否仍双写；核对增益是否可被单测证伪；评估 slop 绕过对误触/scrub 的增量风险；对照 HEAD 基线区分「新债 vs 旧债」。

---

## 必查覆盖表

| # | 覆盖项 | 结果 | 事实摘要 |
| --- | --- | --- | --- |
| 1 | 是否仍速度线性 | **Pass** | `zoomBySpanVelocity`：`logDensityDelta = v × elapsedMs/1000 × GAIN`；`zoom_spanVelocity_linear_slowVsFast` 钉 800/200 → 4×；对称性单测保留 |
| 2 | spanSlop 绕过与死区 | **Pass** | POINTER_DOWN 建基线；MOVE→`recordPinchSpanVelocity`；`pinchNearCenterline_smallSpanDelta_*`（Δspan=8px）改密度；`spanVelocity_fromSmallDeltaBelowSpanSlop_isNonZero` |
| 3 | 误触 / 与 scrub 冲突 | **Pass（附 S1）** | 第二指起手 `startDensityGesture` 基线已有；V6 增量是小位移也写速度。`abortScrubForPinch` 仍不调 `onScrubCancel`——**旧债**，非本补丁引入；未见单指 scrub 被误判为 pinch |
| 4 | 手势期零 seek | **Pass** | `onScale` 空写速度；热路径仅 `zoomFrames`→`zoomBySpanVelocity`→`invalidate()`；Pinch/PlayingPath 零副作用单测复跑绿 |
| 5 | 增益 magick / 测试锁 | **Pass** | `GAIN = ZOOM_SENSITIVITY/1000f`；`gainMatchesDeltaSpanOrderAtReferenceViewport` + `zoom_slowSpanVelocity_isPerceptible_notDeadZone`（\|Δlog\|≥0.1）+ `moderateSpanVelocity_*` 数值锚点 |
| 6 | AGENTS 硬门禁（缩放期） | **Pass** | 仍暂停；热路径无 seek/截图/SMB；仅详情条带 `invalidate`；未发现恢复双指期间解码路径 |
| 7 | 文档诚实性 | **Pass** | 自检 V6 明确「不得标手感 Closed」；未把安装成功写成双指验收 |

---

## 源码抽查

| 断言 | 核对 | 判定 |
| --- | --- | --- |
| 增益对齐旧灵敏度 | `SPAN_VELOCITY_LOG_GAIN = ZOOM_SENSITIVITY / 1000f`（非裸写 0.006） | **成立** |
| 慢速可感知 | 200px/s×100ms → Δlog = 0.12 ≥ 0.1 | **成立**（单测锁） |
| 热路径唯一入口 | `applyPendingZoomFrame` → `zoomBySpanVelocity`；`onScale` 注释明确不写速度 | **成立** |
| 无双写 | Detector 仍 `onTouchEvent` 喂入；`onScale` return-only；速度仅自管 span | **成立** |
| 中线 8px | HotPath Robolectric 真 `MotionEvent`，跨中线 40→48px span | **成立** |
| 起手不吞小样本 | `onScaleBegin` 去掉 `zoomFrames.reset()`，避免 Detector 晚触发清掉自管样本 | **成立** |
| HEAD 第二指起手 | 基线已有 POINTER_DOWN→`startDensityGesture`；V6 增 tracker/record | **成立** |

---

## 分级问题

### Critical

无。

### Required（须先修再复审）

无。

### Suggestion（不阻塞本补丁留存）

| ID | 建议 | 说明 |
| --- | --- | --- |
| **S1** | scrub→pinch 时调用 `onScrubCancel`/`cancelScrub` | `abortScrubForPinch` 只清 StripView 本地 `scrubbing`，Controller `scrubbingActive` 可残留；`endDensityGesture` 因 `isSeeking` 可能不 restore。计划 §3.2 / 前序 S5 已点名互斥策略债。**基线已有**，V6 未恶化起手路径，但不应用本补丁「假装互斥已闭环」。建议另开小 RED：scrub 中第二指 → `isScrubbingForTest==false` 且松手可恢复播放。 |
| **S2** | 可选极小 epsilon（≠ spanSlop） | 零 slop 下触点抖动可使 `velocity != 0f` 微改密度。若真机出现「双指静置微抖缩放」，可加 1–2px 自管阈值，**不得**回到 Detector spanSlop（16–32px）。 |
| **S3** | 补「`onScale` 零写」回归 | 现有 HotPath 测自管路径；若担心回归把速度写回 `onScale`，可加静态/源码断言或双指事件后断言 Detector 路径不二次改密度。 |
| **S4** | 注释/文档措辞 | `simulatePinchVelocityForTest` 仍写「模拟 onScale→」——热路径已改自管 span，建议改注释以免误导。 |

---

## 门禁裁定

| 动作 | 是否允许 |
| --- | --- |
| 本灵敏度/死区修复保留在工作区 | **是** |
| 标手感 Closed / R0-2 手感 Closed / Task C Closed | **是（用户 2026-07-20 确认双指可用）**；Task C logcat / 整体交付仍 **否** |
| 以单测绿宣称中线死区/灵敏度已交付 | **否**（单测钉契约；手感须真人双指） |
| 本审查轮次改生产代码 / commit / push | **否**（未授权；本 Agent 未做） |
| 为 S1 立刻改代码 | **否**（Suggestion；非本补丁阻塞） |

---

## 审查 Agent 声明

- 未修改业务源码（`github/mpv-android` 等）
- 仅新增本审查文档
- 未 commit、未 push
- 模型：`cursor-grok-4.5-high-fast`

---

## V2 附录（用户手感确认，2026-07-20）

用户当场确认 **5556 真实双指缩放可用**（含本补丁后）。V1「手感 Closed 仍阻塞」条件 **已满足**；`C_zoom/logcat.txt` 与 Task E 完整契约（尤其 **B 拖动 15s**）仍 Open。
