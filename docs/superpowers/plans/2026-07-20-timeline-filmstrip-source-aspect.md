# 胶片槽随片源宽高比切换 Implementation Plan

**修订历史:**

- V2 (2026-07-20): **契约变更（用户明确）**：胶片槽改为固定 **1:1**，不再跟片源动态宽高比。删除 `onVideoAspect` / runtime 改条高；`FilmstripSlotGeometry.contentAspect` 恒为 `1.0`；dimen 迷你 68dp / 详情 82dp。下文 V1 目标仅作历史。
- V1 (2026-07-20): 初版：槽随 `video-params` aspect 动态切换。

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal（V2 现行）:** 时间线胶片槽固定 **1:1 正方形**；迷你条与详情条高与槽高同源；缩略图仍 fitCenter（槽内 letterbox/pillarbox）。

**Goal（V1 历史，已取代）:** 时间线胶片槽宽高比跟随当前片源（如 16:9 / 9:16 / 其他常见比），不再写死单一比例；迷你条与详情条几何同源。

**Architecture（V2）:** `FilmstripSlotGeometry.contentAspect ≡ 1.0`；槽高 = 槽宽；条高 = 标尺 + 2×pad + 槽高；XML dimen 与几何 API 同源。不接 `video-params` 改条高。绘制继续 fitCenter；JNI 保比例不裁方。

**Architecture（V1 历史）:** 复用已有 `MPVView.getVideoAspect()`（`video-params/aspect` + `rotate`）。在 `FilmstripSlotGeometry` 持有可更新的 `contentAspect = w/h`（默认 16:9）；槽高 = 槽宽 / aspect；条高 = 标尺 + 2×pad + 槽高。`TimelineController.onVideoAspect` 在打开新媒体 / aspect·rotate 变化时刷新几何并 runtime 改写迷你/详情 `layoutParams.height`。绘制继续 fitCenter；JNI 保比例不裁方。

**Tech Stack:** Kotlin / mpv-android / JUnit / 5556 真机

## Global Constraints

- 缩放 / Scrub / Idle / SEEK-B 红线不变；迷你条**可不补图**，但**几何**必须跟同一 aspect。
- 禁止 MainGrab / screenshot-raw / 第二播放器 / 中心裁方。
- 未知或非法 aspect 回退 **16:9**。
- 极端比例 clamp：`ASPECT_MIN = 9/21 ≈ 0.4286`，`ASPECT_MAX = 21/9 ≈ 2.333`（避免超高竖条撑爆 UI / 超宽扁到不可读）。
- `dimens.xml` / `player.xml` 保留 16:9 默认 inflate 高度；运行时以几何 API 覆盖。
- `TimelineThumbnailKeys.OUT_W×OUT_H`（160×90）仍为缓存逻辑尺寸；绘制靠 fitCenter 进动态槽，本切片不改缓存键。
- 5555 只读；不 commit（除非用户另嘱）。
- TDD：先失败单测再改生产代码。

## 契约（钉死）

| # | 契约 | 说明 |
| --- | --- | --- |
| C1 | `aspect = w/h` | 优先 `video-params/aspect`；`rotate % 180 == 90` 时取倒数（已有 `getVideoAspect`） |
| C2 | 回退 | null / ≤0 / NaN → `16/9` |
| C3 | clamp | `[9/21, 21/9]` |
| C4 | 同源 | `FilmstripSlotGeometry` 槽高、条高、Strip 绘制、Controller 改高 共用同一 `contentAspect` |
| C5 | 刷新时机 | `file-loaded` / `video-params/aspect` / `video-params/rotate`（及 Host 主动推送） |
| C6 | 绘制 | fitCenter / 保源比例；JNI 不中心裁方（保持已修） |
| C7 | 非目标 | 不改 Idle/SEEK 调度；不强制迷你条补图；不改 OUT_W/H 缓存键 |

## 文件映射

| 文件 | 职责 |
| --- | --- |
| `FilmstripSlotGeometry.kt` | `contentAspect`、normalize/clamp、`slotHeightPx`、条高 API |
| `TimelineController.kt` | `onVideoAspect`；应用迷你/详情条 `layoutParams.height` |
| `MPVActivity.kt` | aspect/rotate（及 file-loaded）→ `timelineController?.onVideoAspect(...)` |
| `FilmstripSlotGeometryTest.kt` | 比例切换 / clamp / 回退 / 条高同源 |
| （可选）`TimelineController*Test` | aspect 变化触发条高或几何刷新（若易注入） |
| `dimens.xml` | 注释标明「默认 16:9；运行时随片源覆盖」 |
| `docs/PROJECT-PROGRESS.md` | 进度条目 |

---

## Task 1: 几何 API + 单测（RED→GREEN）

**Files:**

- Modify: `FilmstripSlotGeometry.kt`
- Modify: `FilmstripSlotGeometryTest.kt`

- [x] **Step 1: 写失败单测**
  - `normalizeAspect(null/0) → 16/9`
  - `normalizeAspect(9/16) → 9/16`；`slotHeightPx(48) = 48/(9/16)`
  - `normalizeAspect(0.1) → ASPECT_MIN`；`normalizeAspect(10) → ASPECT_MAX`
  - `setContentAspect(9/16)` 后 `miniStripHeightDp`/`detailStripHeightDp` 随槽高变高
  - `@After` / 测试末尾 `resetContentAspect()` 恢复默认，防污染

- [x] **Step 2: 跑测确认 RED**

- [x] **Step 3: 最小实现**
  - 默认 `contentAspect = 16/9`
  - 保留 `ASPECT_WIDTH/HEIGHT` 作为默认常量别名，或改为由 DEFAULT 推导
  - `slotHeightPx = slotWidthPx / contentAspect`
  - `DEFAULT_SLOT_HEIGHT_DP` 表示默认 16:9 槽高（inflate 同源）

- [x] **Step 4: 跑测 GREEN**

## Task 2: Controller + Activity 接线

**Files:**

- Modify: `TimelineController.kt`
- Modify: `MPVActivity.kt`
- Modify/Add: 相关单测（Host fake 可断言 `setContentAspect` 后条高 API，或 Controller 暴露 `contentAspectForTest`）

- [x] **Step 1: 失败单测** — `controller.onVideoAspect(9.0/16.0)` 后几何为竖屏比；非法值回退 16:9

- [x] **Step 2: 实现**
  - `fun onVideoAspect(aspect: Double?)`：normalize → `FilmstripSlotGeometry.setContentAspect` → 更新 mini/detail `layoutParams.height`（dp→px）→ `requestLayout`/`invalidate`；缩放期仅更新 aspect 数值与 requestLayout，**不**触发 seek/完整槽扫描
  - `MPVActivity`：在 `"video-params/aspect", "video-params/rotate"` 与 `updatePlaybackDuration` 推送；**禁止**在 `setupTimeline`/onCreate 读 aspect（libmpv 未 init 会 abort）

- [x] **Step 3: GREEN**

## Task 3: 构建、5556、文档

- [x] `:app:testDefaultDebugUnitTest :app:assembleDefaultDebug`
- [x] 5556 安装；若有横屏+竖屏片各拍一条证据（至少一种）；记录 `build_output/filmstrip_aspect_qa/`
- [x] 更新 `PROJECT-PROGRESS.md`（未 commit）
- [x] 实现对抗审核短文（可选但建议）

## 验收

1. 16:9 片：槽/条接近当前默认紧凑高度。
2. 9:16 片：槽变高、条带变高，缩略图 fitCenter 不拉伸。
3. 未知片源：16:9 回退。
4. Idle/SEEK-B / 缩放红线无回归。

## 已知限制（预告）

- 缓存位图键仍按 160×90；竖屏源进竖槽靠 letterbox/fitCenter，可能上下或左右留边。
- XML dimen 仅冷启动默认；首帧 aspect 到达前可能短暂 16:9 再跳变一次（可接受）。
