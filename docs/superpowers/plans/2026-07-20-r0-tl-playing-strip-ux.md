# 播放中胶片空槽 UX Implementation Plan

**修订历史:**

- V3 (2026-07-20): **分支 A 完成**（用户结论=可接受；Task 1/3 文档关）。零业务 diff；PLAY-ZERO 保持；**禁止**整项 R0-THUMB-FILL / 时间线完整交付 Closed。用户授权 commit、不 push。实现对抗审查 N/A：`docs/superpowers/reviews/2026-07-20-r0-tl-playing-strip-ux-adversarial-review.md`。
- V2 (2026-07-20): 关闭计划对抗审查 Required **R1–R5**（审查：`docs/superpowers/reviews/2026-07-20-r0-tl-playing-strip-ux-plan-adversarial-review.md`）。硬化 `TimelineController` 本切片绝对禁改；编码门禁分层（先 Task 1 用户目视，通过前禁止分支 B 编码）；分支 A 仅关「播放中空槽观感」子债；详情条强制目视；`用户结论` 必填且禁止代理「倾向可接受」顶替 A1。附对抗审查闭环映射表与用户目视检查清单。吸收 Suggestion S1–S4。**仍禁止业务编码 / commit / push**；待计划对抗复审通过后仅允许进入 Task 1。
- V1 (2026-07-20): 切片 `R0-TL-PLAYING-STRIP-UX` 内环 ①②。基线 HEAD=`3d55f53`；5556 回归 PLAY-ZERO + 空槽代理评估；主工作流 `feature-addition`；**禁止编码 / commit / push**；待计划对抗审核。

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking. **未过内环③计划对抗复审前禁止编码；复审通过后亦不得跳过 Task 1 直接改业务码。**

**Goal:** 在选项 A（PLAY-ZERO）已生效前提下，确认 5556 上 1× 4K SMB 播放无 Controller 主动停播/邻槽 seek/grab；评估播放中迷你/详情胶片空槽观感是否可接受——可接受则仅文档关闭「播放中空槽观感」子债，不可接受则做**最小纯视觉占位增强**（禁止复活 PLAY-A owned-pause SEEK）。

**Architecture:** **本切片 UX 路径绝对禁止改 `TimelineController`**（含新增 playing 调度/门禁）。播放路径调度保持现状（`maybeSchedulePlayingLookaheadFill` 永久 no-op；IdlePlaying 禁 grab/seek）。观感分支仅允许改 `TimelineStripView` 空槽绘制（`slotEmptyPaint` / 可选轻量 pattern）与 Robolectric 绘制回归；暂停/Scrub/缩放/SEEK-B 契约不变。停播 hotfix 须另开 `code-review-bugfix` 计划，**不得**并入本切片分支 B。

**Tech Stack:** Kotlin + JUnit4 + Robolectric；`TimelineStripView` / `FilmstripSlotGeometry`；真机 `192.168.192.159:5556`；`TimelinePerf` + 既有 PLAY-ZERO 单测

## Global Constraints

- **选项 A（PLAY-ZERO）不可违背：** 播放中禁止 Controller `setPaused`、邻槽/可见窗 seek、`grabThumbnail`、PLAY-A lookahead
- 禁止复活 `MainGrabThumbnailProvider`；Scrub 仍主 Surface + `DisabledPreviewProvider`
- 双指缩放：零 seek/grab/解码/SMB；松手服从 §3.0（`docs/superpowers/plans/2026-07-20-timeline-complete-performance-recovery.md`）
- 胶片槽固定 **1:1**（V37）；空槽增强不得 stretch 或改条高公式
- `5555` 只读；安装/破坏性操作仅 `5556`
- 不碰 `github/libsmb2` / R0-7
- 主工作流：`feature-addition` + `writing-plans`；观感叠加 `frontend-ui-engineering`；性能门禁叠加 `performance-optimization`（仅验证零 I/O）
- RED→GREEN 先失败回归；默认不 commit；未过内环⑥不得宣称切片 Closed
- **本切片绝对禁止改 `TimelineController`**（见 §1.3 / R1）；仅分支 B 可改 `TimelineStripView`（及绘制单测）
- **代理「倾向可接受」≠ 用户验收**；禁止用 §3 代理评估满足 A1（见 R5）

---

## 对抗审查闭环（V1 → V2）

审查源：`docs/superpowers/reviews/2026-07-20-r0-tl-playing-strip-ux-plan-adversarial-review.md`（0 Critical / 5 Required）。

| ID | 审查要求 | V2 关闭位置 | 关闭状态 |
| --- | --- | --- | --- |
| **R1** | `TimelineController` 本切片绝对禁改（非「默认不改」）；停播 hotfix 另开计划，不得并入分支 B | Architecture、Global、§1.3、Task 2 Interfaces、§7、§9 | **Closed** |
| **R2** | 编码门禁分层：复审后仅 Task 1；用户可接受→仅文档；不可接受才允许分支 B 编码 | §9、Task 0 Step 3、Task 1/2 前置 | **Closed** |
| **R3** | 分支 A 不得整项关闭 R0-THUMB-FILL / 时间线完整交付 | §4.2 A2、Task 3 Step 1 | **Closed** |
| **R4** | 详情条强制用户目视（不可仅迷你条） | §4.2 A1、Task 1、§4.4 目视清单 | **Closed** |
| **R5** | `用户结论` 必填；禁止代理「倾向可接受」顶替 A1；空结论禁 Task 2/3 | Task 1 Step 2–4、§3 澄清、§4.2 A1 | **Closed** |
| S1 | 注明失效截图；验收以真机目视+有效截图为准 | §3、§5.1 | **Absorbed** |
| S2 | 采集输出名与基线 `*_v2` 对齐 | §5.1 | **Absorbed** |
| S3 | hatch 禁每帧 Path 分配；禁额外 invalidate 循环 | Task 2 Step 3 | **Absorbed** |
| S4 | B1 候选封闭三选一，无开放 TBD | §4.3 B1、§8 | **Absorbed** |

---

## 1. 范围 / 非目标 / 模块边界

### 1.1 范围（做）

| 域 | 内容 |
| --- | --- |
| 基线 | HEAD、全量单测、5556 1× 4K SMB 播放 ≥30s PLAY-ZERO 证据 |
| 观感评估 | 播放中**迷你条 + 详情条**空槽是否可接受；**强制用户目视**（两栏均不可省略） |
| 分支 A | 用户结论=可接受 → 更新 `PROJECT-PROGRESS` + 对抗审核记录，**零业务 diff**；仅关「播放中空槽观感」子债 |
| 分支 B | 用户结论=不可接受 → 仅 `TimelineStripView`（及必要 dimen/绘制单测）最小占位视觉；**绝对不改 Controller** |
| 回归 | 保持 `TimelinePlayingPathZeroSideEffectTest` 等 PLAY-ZERO 单测绿 |

### 1.2 非目标（不做）

- 复活 PLAY-A / `maybeSchedulePlayingLookaheadFill` owned-pause SEEK（**明确禁止**）
- 播放中 Idle grab、播放中 SEEK-B、第二解码器、磁盘预生成缩略图
- 标尺帧缓存大重构、Scrub 深度增强、UI Token 大改
- R0-7 libsmb2 凭证
- 本切片内以任何理由修改 `TimelineController`（含「必要修复」）——停播另开 hotfix 计划
- 将整项 `R0-THUMB-FILL`、时间线完整交付、Task E 4.1–4.4 标为 Closed

### 1.3 模块边界

| 模块 | 本切片允许 |
| --- | --- |
| `TimelineController` | **绝对禁止修改**（含新增/调整 playing 调度、门禁、lookahead、pause/seek/grab 路径）。停播复现 → 另开 `code-review-bugfix` hotfix 计划，**不得**并入本切片分支 B |
| `TimelineStripView` | **仅分支 B 且 Task 1 用户结论=不可接受后**：空槽绘制 / paint / 可选轻量 pattern |
| `FilmstripSlotGeometry` | 只读；分支 B 不得改 1:1 公式 |
| 测试 | 分支 B：新增/扩展空槽绘制 Robolectric；保持 PLAY-ZERO 测试 |
| 文档 | `PROJECT-PROGRESS`（仅「播放中空槽观感」子债口径）、本计划、plan/实现对抗审核 |

---

## 2. 状态机与 PLAY-ZERO 权威（继承 §3.0）

```text
IdlePlaying
  ├─ 允许：游标外推、稀疏刻度、memory cache 只读绘制、空槽占位矩形
  └─ 禁止：setPaused / seek / grab / idleFill / playFill / pausedFill / SEEK-B

IdlePaused / PostGestureSafeIdleFill（§3.0 步骤④为真）
  └─ 允许：Idle grab + SEEK-B（既有契约，本切片不修改）

Scrubbing / PinchZooming
  └─ 禁止补图；缩放零 I/O（既有 C/D 已关）
```

**若 5556 复现「播放中无故停播」**（非用户暂停、非 Scrub/缩放起手）：立即 **停止本切片 UX 工作**，改切 **`code-review-bugfix` hotfix 计划**（仍须 PLAY-ZERO，查非 Timeline 或误入门禁）；**不得**在本切片分支 B 内改 `TimelineController`。本切片 V1 基线 logcat **未复现**停播。

---

## 3. 基线事实（内环 ①，2026-07-20）

| 项 | 事实 |
| --- | --- |
| HEAD | `3d55f53c3781686aa52611b8697e5ecb3a8cc696`（V48 文档；功能 `b5d2b9c`） |
| 工作区 | 干净（仅 `.codegraph/` 未跟踪） |
| 单测+APK | `:app:testDefaultDebugUnitTest :app:assembleDefaultDebug` **BUILD SUCCESSFUL** |
| 5556 | install Success；`timeline_4k_smb_100s.mp4`；MPVActivity 前台 |
| PLAY-ZERO logcat | `build_output/timeline_playing_strip_ux/logcat_play_32s_v2.txt` **0 字节**（32s 窗口无 fill/seek） |
| 空槽代理 | 代码占位 `#662C2C2A`；代理笔记写「倾向可接受」——**仅基线观察，不构成 A1 / 用户验收**（见 `session_notes.md`） |
| 截图注意 | `screenshot_playing.png` 为 **0 字节失效**；不得作验收证据。有效参考：`screenshot_playing_v2.png` / `screenshot_playing_pull.png` / `screenshot_detail_strip.png` 等非空文件；最终验收以用户真机目视 + 有效 `screenshot_*` 为准（S1） |

---

## 4. 验收与分支决策

### 4.1 硬验收（两分支共有）

| # | 验收项 | 方法 |
| --- | --- | --- |
| H1 | 1× 4K SMB 播放 ≥30s 无 Controller 主动 pause/seek/grab | `TimelinePerf` + 单测；logcat 零 `idleFill`/`pausedFill`/`playFill` |
| H2 | 无 PLAY-A 停播 UX 回归 | 目视连续播放 + logcat 无 owned pause 链 |
| H3 | Scrub/缩放/暂停补图不回退 | 既有 B/C/D 单测 + 抽检（本切片不改 Controller） |
| H4 | 1:1 槽几何不变 | `FilmstripSlotGeometryTest` / dimen 一致 |

### 4.2 分支 A — 空槽可接受（仅文档）

| # | 验收项 |
| --- | --- |
| A1 | **用户**确认：播放中**迷你条空槽**与**详情条空槽**（深灰 1:1 方框 + 偶发缓存缩略图）**均可接受**。两栏目视均不可省略。§3 代理「倾向可接受」**不得**满足本项 |
| A2 | `PROJECT-PROGRESS` 标明：**仅**「播放中空槽观感」子债 Closed；**禁止**关闭整项 `R0-THUMB-FILL`；**禁止**标时间线完整交付 / Task E 4.1–4.4 Closed；PLAY-ZERO 与 A/D 弱旁证表述保持 |
| A3 | **零** `TimelineStripView` / `TimelineController` 业务 diff |

### 4.3 分支 B — 空槽不可接受（最小视觉）

| # | 验收项 |
| --- | --- |
| B1 | 空槽仍有清晰占位；候选**封闭三选一**（边框 / 极轻 diagonal hatch / 槽内「…」— Task 2 选定一种），**禁止**假缩略图 bitmap seek；无开放 TBD |
| B2 | 播放路径仍零 seek/grab（H1 重跑） |
| B3 | Robolectric 断言空槽 draw 调用使用新 paint/路径；不引入 playing 调度；**零** `TimelineController` diff |
| B4 | 5556 前后截图：`build_output/timeline_playing_strip_ux/after/`（非空有效文件） |

**禁止：** 任何为「出图」而增加的 pause/seek/grab（PLAY-A 及扩展）；任何 `TimelineController` 改动。

### 4.4 用户目视检查清单（迷你 + 详情，强制）

在 `192.168.192.159:5556` 播放 `timeline_4k_smb_100s.mp4`（或同规格 1× 4K SMB），连续播放 ≥30s，按序完成：

| # | 检查项 | 通过标准（用户判断） |
| --- | --- | --- |
| V1 | 迷你条可见且未长期被 HUD 完全遮挡 | 能看清胶片槽列 |
| V2 | 播放中迷你条空槽 | 深灰 1:1 方框（+偶发已缓存缩略图）是否可接受 |
| V3 | **展开详情条**（点击迷你条区域） | 详情条胶片区域清晰可见 |
| V4 | 播放中详情条空槽 | 同上观感是否可接受 |
| V5 | 播放连续性 | ≥30s 无无故停播（非用户暂停） |
| V6 | 落盘 | 在 `session_notes.md` 填写下方「用户结论」模板；空或仍为代理评估 → **禁止** Task 2/3 |

**结论问句（须用户本人回答）：**「播放中迷你条空槽与详情条空槽，是否都可接受？」

---

## 5. 真机采集与前后指标

### 5.1 采集剧本（与 recovery 计划 §5.1 一致）

```powershell
$adb = "D:\Dev\Android\sdk\platform-tools\adb.exe"
$serial = "192.168.192.159:5556"
$out = "E:\Qin\ai\redroid_player\build_output\timeline_playing_strip_ux"

& $adb -s $serial shell setprop log.tag.TimelinePerf DEBUG
& $adb -s $serial shell am force-stop is.xyz.mpv
& $adb -s $serial shell am start -a android.intent.action.VIEW `
  -d "nassmb://smb/r1/timeline_4k_smb_100s.mp4" -t "video/*" -n is.xyz.mpv/.MPVActivity
Start-Sleep -Seconds 10
& $adb -s $serial logcat -c
Start-Sleep -Seconds 32
# 与基线文件名对齐（S2）：优先写 v2，避免 Agent 误判缺证据
& $adb -s $serial logcat -d -v time TimelinePerf:D mpv:V *:S |
  Out-File -Encoding utf8 "$out\logcat_play_32s_v2.txt"
& $adb -s $serial shell screencap -p /sdcard/tl_strip.png
& $adb -s $serial pull /sdcard/tl_strip.png "$out\screenshot_playing_pull.png"
# 详情：必须展开详情条后再 screencap → screenshot_detail_strip.png（R4）
# 注意：勿覆盖/依赖 0 字节的 screenshot_playing.png（S1 失效）
```

### 5.2 指标口径

| 指标 | 基线（2026-07-20 ①） | 目标（分支 A/B 后） |
| --- | --- | --- |
| `idleFill` / `pausedFill` / `playFill`（32s 播放窗） | **0** | **0** |
| `playingPathSetPaused/Seek/Grab`（单测 Host） | **0** | **0** |
| mpv `queuing seek`（播放窗，除片头加载） | **0** | **0** |
| 空槽主观 | 深灰块；**代理**倾向可接受（非验收） | **用户结论**落盘后关 **或** B1 视觉增强 |
| 停播 | 未复现 | 仍无 |

---

## 6. 任务分解（内环 ④ 起；③ 前先过对抗审核）

### Task 0: 计划对抗审核（内环 ③）

**Files:** 本计划；`docs/superpowers/reviews/2026-07-20-r0-tl-playing-strip-ux-plan-adversarial-review.md`

- [x] **Step 1:** 协调者派对抗审核 Subagent（doubt-driven / plan review）→ V1 审查已产出（5 Required）
- [x] **Step 2:** 计划 V2 正文关闭 Required R1–R5（见文首「对抗审查闭环」表）
- [x] **Step 3:** 对抗复审确认 R1–R5 关闭后，标记本计划「复审通过 / **仅允许进入 Task 1**」——**不等于**允许分支 B 业务编码

---

### Task 1: 用户目视 + 分支选择（内环 ⑤ 选型门禁；复审通过后第一步）

**前置：** Task 0 复审通过；**仍禁止**任何业务源码修改。

**Files:** `build_output/timeline_playing_strip_ux/session_notes.md`（补用户结论）

- [x] **Step 1:** 5556 打开 1× 4K SMB；展示迷你条 ≥30s；**必须**展开详情条并完成 §4.4 清单 V1–V5（不可「必要时」省略详情）
- [x] **Step 2:** 用户本人回答：「播放中迷你条空槽与详情条空槽，是否都可接受？」
- [x] **Step 3:** 在 `session_notes.md` **必填**落盘（R5）——正式落盘见 `docs/superpowers/reviews/2026-07-20-r0-tl-playing-strip-ux-task1-user-verdict.md` V2：

```text
用户结论: 可接受|不可接受
日期: YYYY-MM-DD
原话摘要: <用户原话或明确勾选记录>
目视范围: 迷你条=已看; 详情条=已看
```

- [x] **Step 4 门禁：** `用户结论` 为空、缺失、或仍为代理「倾向可接受」类表述 → **禁止**执行 Task 2 与 Task 3。§3 代理评估 **不得** 抄进 PROGRESS 当用户确认。
- [x] **Step 5:** `用户结论=可接受` → **Task 3（文档关，禁止业务编码）** ✅；`用户结论=不可接受` → **Task 2（视觉编码）**（未触发）

---

### Task 2: 最小空槽视觉增强（分支 B only；RED→GREEN）

**前置（硬门禁 R2）：** Task 1 `用户结论=不可接受` 已落盘；计划复审已通过。此前禁止改 `TimelineStripView`。

**Files:**

- Modify: `github/mpv-android/app/src/main/java/is/xyz/mpv/timeline/TimelineStripView.kt`（`drawFilmstrip` 空槽分支、`slotEmptyPaint` 或 companion 常量）
- Create: `github/mpv-android/app/src/test/java/is/xyz/mpv/timeline/TimelinePlayingStripEmptySlotDrawTest.kt`
- Test: 既有 `TimelinePlayingPathZeroSideEffectTest`（必须仍绿）
- **Forbidden:** `TimelineController.kt` 及任何 Controller 调度文件（R1）

**Interfaces:**

- Consumes: `FilmstripSlotGeometry.slotContentRect`；`bitmaps[slot.timeBucketSec]` miss → 空槽分支
- Produces: 纯 View 层绘制；**不**新增 Controller API；**零** Controller diff

- [ ] **Step 1: RED** — Robolectric 加载 `TimelineStripView`，bind model，空 `setSlotBitmaps`；shadow 记录 `canvas.drawRect` 空槽 paint color / 可选第二 pass（hatch）

```kotlin
@Test
fun emptySlot_usesPlaceholderStyle_notThumbnailGrab() {
    // 断言 slotEmptyPaint 颜色/alpha 为新常量；bitmap draw 次数为 0
}
```

- [ ] **Step 2:** 跑单测 → 预期 FAIL

- [ ] **Step 3: GREEN** — 实现**封闭三选一**之一（推荐：槽内 1px 内边框 `#33FFFFFF` + 保持 `#662C2C2A` 填充）。**禁止**动画；**禁止**为占位引入额外 `invalidate` 循环。若选 diagonal hatch：**禁止**每帧 `Path()` 分配，须复用成员 `Path`/`Paint`（S3）

```kotlin
// drawFilmstrip else 分支示意（计划级，编码时照抄）
canvas.drawRect(slotRect, slotEmptyPaint)
canvas.drawRect(slotRect, slotEmptyBorderPaint) // STROKE 1px
```

- [ ] **Step 4:** 跑 `:app:testDefaultDebugUnitTest` + PLAY-ZERO 测试 → PASS；确认 `TimelineController` **无 diff**

- [ ] **Step 5:** 5556 采 `after/` 有效截图（迷你+详情）+ 32s logcat → 仍 0 fill

- [ ] **Step 6:** `frontend-ui-engineering` 自检：与深色玻璃色板一致；空槽不抢标尺/游标视觉

---

### Task 3: 文档关闭（分支 A）或同步（分支 B 完成后）

**前置：** Task 1 `用户结论` 已合法落盘（可接受或不可接受）。

**Files:**

- Modify: `docs/PROJECT-PROGRESS.md`（V49+）
- Create: `docs/superpowers/reviews/2026-07-20-r0-tl-playing-strip-ux-adversarial-review.md`

- [x] **Step 1:** 分支 A — 记录「**播放中空槽观感**子债 Closed（用户确认；迷你+详情）」；**禁止**整项关闭 `R0-THUMB-FILL`；**禁止**标时间线完整交付 / Task E 4.1–4.4 Closed；PLAY-ZERO 保持（R3）
- [ ] **Step 2:** 分支 B — 记录视觉方案（三选一哪一种）+ 5556 证据路径；仍强调 PLAY-ZERO；Controller 无 diff（**分支 A 跳过**）
- [x] **Step 3:** 内环 ⑥ 对抗审核（N/A 仅文档）→ 内环 ⑦ 文档同步 → **用户授权后** commit（默认不 push）

---

## 7. 回滚

| 场景 | 动作 |
| --- | --- |
| 分支 B 视觉 patch | revert `TimelineStripView` + 新测试；**不得**曾改 Controller；PLAY-ZERO 保持 |
| 误引入 playing seek/grab 或误改 Controller | **立即** revert；改开 hotfix 计划（勿并入本切片）；全量单测 + 32s logcat 复验 |
| 文档 only（分支 A） | revert PROGRESS / review 条目 |

---

## 8. 自检（writing-plans Self-Review）

| 检查 | 结果 |
| --- | --- |
| Spec 覆盖 PLAY-ZERO / 空槽 / 两分支 | ✅ Task 1–3 |
| 禁止 PLAY-A | ✅ §Global + Task 2 约束 |
| Controller 本切片绝对禁改 | ✅ R1 / §1.3 |
| 编码门禁分层（先目视） | ✅ R2 / §9 |
| 文档关闭口径收窄 | ✅ R3 / A2 |
| 详情强制 + 用户结论必填 | ✅ R4 / R5 / §4.4 |
| 停播 hotfix 路径（另开计划） | ✅ §2 |
| B1 候选封闭（无开放 TBD） | ✅ 三选一（S4） |
| 类型/文件名一致 | ✅ |

---

## 9. 执行门禁

1. **当前状态（V3）：** 分支 A **已完成**；用户结论=可接受；Task 1/3 文档关；零业务 diff；PLAY-ZERO 保持
2. **分支 A 已关闭：** 「播放中空槽观感」子债；**禁止**整项 R0-THUMB-FILL / 时间线完整交付 Closed
3. **分支 B：** 未触发（用户未要求空槽视觉增强）
4. **commit：** 用户授权；**不 push**
