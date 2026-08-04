# Task B `R0-TL-SCRUB-SURFACE` 对抗审查

**修订历史:**

- V1 (2026-07-20): 独立对抗审查 Agent（`cursor-grok-4.5-high-fast`，与实施切片 B 的开发 Agent 分离）审查未提交工作区改动（含已通过的 A 叠层）；主工作流 `code-review-bugfix` + `performance-optimization` / `verification-before-completion` 覆盖。本轮只新增本审查文档，未改业务源码、未 commit、未 push；未启动切片 C。

---

## 审核结论

**通过（可进入切片 C；附非阻塞 Suggestion）。**

| 分级 | 数量 |
| --- | --- |
| Critical | **0** |
| Required | **0** |
| Suggestion | **5** |

- 代码层面：主 Surface + `absolute+exact` + `PREVIEW_INTERVAL_MS=500` 契约保持；Scrub 期零 grab；`failExactSeek` 恢复 `wasPlaying`；confirm/fail 仅仍暂停才 Idle fill（§3.0）；起手 abandon 保留；未引入 `canFillThumbnails`；A 播放零副作用未被破坏。
- **Step 3（5556 1× 4K SMB 拖动 15s）未做**：不阻塞开启 C，但**阻塞**将 Task B 标为「验收通过 / Closed」；完整功能交付仍须后续真机链（含 E）。
- 单测绿 ≠ 拖动流畅/无黑屏；本审查通过仅放行「开发路径可串行进入 C」。

---

## 审查范围与方法

| 项 | 事实 |
| --- | --- |
| 切片 | Task B `R0-TL-SCRUB-SURFACE`（计划 `2026-07-20-timeline-complete-performance-recovery` **V4**） |
| 基线 HEAD | `2be5cc9`；工作区叠 A（PLAY-ZERO）+ B（SCRUB-SURFACE），均未 commit |
| 进度 | `PROJECT-PROGRESS` **V42**：诚实写明缺 4K SMB 拖动 15s、B 未过⑥、不得标 Closed |
| 开发自检 | `docs/superpowers/reviews/2026-07-20-r0-tl-scrub-surface-dev-selfcheck.md` V1 |
| A 对抗审查 | `2026-07-20-r0-tl-play-zero-adversarial-review.md` V1 **通过**（可开 B） |
| 技能 | `code-review-and-quality`、`performance-optimization`、`verification-before-completion`、`codex-engineering-workflows`（`code-review-bugfix`） |
| codegraph | `codegraph_status` OK（366 files / 4215 nodes）；explore `failExactSeek` / `confirmExactSeek` / `beginScrub` / `moveScrub` / `handlePreviewAction` / `buildSeekCommand` / `maybeScheduleIdleFill` |
| 复跑单测 | `--rerun-tasks`：`TimelineControllerScrubTest`、`TimelinePlayingPathZeroSideEffectTest`、`TimelinePlayingLookaheadFillTest`、`TimelineSeekCoordinatorTest`、`IdleCurrentFrameFillSchedulerTest` → **BUILD SUCCESSFUL** |

**方法：** 对照计划 Task B 边界、§3.0 / §4.2 拖动契约、A 不变量与 A/D `canFillThumbnails` 归属；git show 基线 `failExactSeek` 证伪 RED；codegraph + 源码抽查生产可达路径；核对文档是否把未做真机写成 Closed。

---

## 九项覆盖表

| # | 覆盖项 | 结果 | 事实摘要 |
| --- | --- | --- | --- |
| 1 | 主 Surface 预览契约 | **Pass** | 生产 `MPVActivity` 接线 `DisabledPreviewProvider`；`TimelineController` 的 `preview` 参数 `@Suppress("UNUSED_PARAMETER")` 未再驱动截图预览；Fast/Exact 均 `absolute+exact`；`MainGrabThumbnailProvider` 仍由 classpath 回归禁止；无第二播放器 / 全屏 Bitmap 遮罩 / `screenshot-raw` 预览路径复活 |
| 2 | 预览 seek 节流 ≤500ms | **Pass** | `PREVIEW_INTERVAL_MS=500`、`PREVIEW_SEEK_TIMEOUT_MS=1500`；Controller 构造 `TimelineSeekCoordinator(previewIntervalMs = PREVIEW_INTERVAL_MS)`；LOCK 用例钉死常量+协调器间隔；未改协调器算法、未见 ~8s keyframe 跳帧路径 |
| 3 | 起手 pause / 松手 exact / wasPlaying | **Pass** | `beginScrub`：`wasPlaying → setPaused(true)`；`endScrub`→Exact；`confirmExactSeek` / **`failExactSeek`** 均 `shouldResume = snap?.wasPlaying && densityWasPlaying==null` 后 `setPaused(false)` |
| 4 | §3.0 松手补图门禁 | **Pass** | confirm/fail 均在 restore 后 `if (host.isPaused()) maybeScheduleIdleFill()`；原播放恢复后不再调度 Idle fill；`scrubEnd_whilePlaying_restoresPlaybackWithoutFillGrab` 锁零 grab |
| 5 | A 播放零副作用未被破坏 | **Pass** | PLAY-A 仍永久 no-op；Idle `!paused` 早退；复跑 `TimelinePlayingPathZeroSideEffectTest` / Lookahead / IdleScheduler **绿** |
| 6 | RED 策略非虚构 | **Pass** | 基线 `failExactSeek`（`git show HEAD`）丢弃 `snapshot` 且不 resume、仍 `maybeScheduleIdleFill()` → `scrubExactFail_restoresWasPlaying` 可证伪；LOCK 用例（零 grab / 500ms / 松手零 fill / abandon）与计划 R3 表一致，未削弱 |
| 7 | seek 竞态 / 黑屏 / 游标乱跳 | **Pass（附 Suggestion）** | 单测覆盖 fail 超时 resume、confirm resume、Scrub 禁 grab；黑屏/乱跳属真机体验项——缺 Step 3，不升格 Required（与 A Step 6 先例一致） |
| 8 | 文档是否超前宣称 | **Pass** | V42 / 计划 V4 Step 3 未勾 / 自检「禁止 Closed」一致；未写「B 验收通过」「真机 Closed」 |
| 9 | A/D 边界（canFillThumbnails） | **Pass** | 生产无 `canFillThumbnails()` 实现；相位仅骨架注释指向 Task D；B 仅在 confirm/fail 入口加 `isPaused` 门，未另造平行统一门禁 |

---

## 源码抽查（相对 `2be5cc9` + A 叠层）

| 计划/自检断言 | 核对 | 判定 |
| --- | --- | --- |
| Scrub 零 grab 预览 | `scrubMove_doesNotCallGrabThumbnail`；相位 `Scrubbing` 禁 `GrabThumbnail`；Idle scheduler `scrubbing/operating` 拒绝 | **成立** |
| Surface + absolute+exact + 500ms | `buildSeekCommand` Fast/Exact 均为 `absolute+exact`；`DisabledPreviewProvider`；常量 500/1500 | **成立** |
| 起手 abandon fill | `beginScrub`：`cancelPausedAdjacentFill(dispatchRestore=false)`；`scrub_abandonsPausedFillWithoutExtraRestoreSeek`（PausedAdjacent 测试）仍在 | **成立** |
| failExactSeek 恢复 wasPlaying | 现码保留 snap→resume；基线丢 snap 不 resume → RED 可证伪 | **成立** |
| confirm/fail 仅暂停 fill | 两处均 `if (host.isPaused()) maybeScheduleIdleFill()` | **成立** |
| 未改 C 缩放热路径 | `beginDensityGesture` 仍 `dispatchRestore=true`（C 债）；未见速度模型/退役 `zoomByDeltaSpan` | **成立（边界正确）** |
| 未引入 canFillThumbnails | 全仓仅注释提及，无函数体 | **成立** |
| A 不变量 | PLAY-A no-op + Idle playing 禁 grab + ZeroSideEffect 复跑绿 | **成立** |

---

## 分级问题

### Critical

无。

### Required（须先修再复审；禁止开 C）

无。

### Suggestion（不阻塞开 C）

| ID | 建议 | 说明 |
| --- | --- | --- |
| **S1** | Step 3 真机旁证尽快补采，但**不要**挡 C | 计划写明「未完成不得标验收通过」。建议：开 C 并行/紧随采集 `build_output/timeline_recovery_qa/B_scrub/`（1× 4K SMB、拖动 15s、无黑屏、log 无 `screenshot-raw`、seek 间隔无 ~8s 空洞、原播放松手无 fill）。**不得**用单测绿替代。工作区未见该证据目录——与自检「仅安装基线」一致，但安装 README 亦未落盘时勿在口头叙述中暗示已有旁证包。 |
| **S2** | `scrubFastSeeks_respectPreviewInterval` 仅钉常量+独立协调器 | 符合计划「常量+协调器」LOCK 口径；未经 `moveScrub`→`dispatchFastSeek` 计数。若后续出现「常量被旁路」回归，再加 Controller 级 Fast 派发计数（非本切片阻塞）。 |
| **S3** | `failExactSeek` 不调用 `onTimelineSeekCommitted` | 与 confirm 不对称；超时失败后 HUD/宿主提交钩子可能不刷新。可接受为失败容错；真机若见松手后时间码滞后，再补一次 cache-only UI 同步（勿在失败路径强行假装 seek 成功）。 |
| **S4** | `endDensityGesture` 仍在 restore 后无条件调用 fill | 属 Task C/D §3.0 债；A 的 `!paused` 早退保护「恢复为播放」路径。B 未恶化；C 须起手 abandon + 松手条件 fill。 |
| **S5** | `resolveInteractionPhase` 仍永不返回 `PostGestureSafeIdleFill` | 与 A 审查 S3 一致；B 用 `host.isPaused()` 局部门禁合格；D 收束 `canFillThumbnails` 时再统一相位。 |

---

## 文档与宣称诚实性

| 检查 | 结果 |
| --- | --- |
| V42 是否谎称真机/⑥通过 | **否** |
| 计划 V4 Step 1a/1b/2 勾选 vs Step 3 未勾 | **一致** |
| 自检是否承认缺口 | **是**（缺拖动 15s、禁止 Closed） |
| 是否宣称时间线完整交付 Closed | **否** |
| 「开发落地」措辞是否可接受 | **是**（明确附未做真机/未过⑥） |

---

## 门禁裁定

| 动作 | 是否允许 |
| --- | --- |
| 开启切片 **C**（共享 `TimelineController` 串行） | **是** |
| 将 Task B 标「验收通过 / Closed」 | **否**（缺 Step 3） |
| 以单测绿宣称 4K SMB 拖动 15s 流畅/无黑屏 | **否** |
| 本审查轮次改生产代码 / commit / push | **否**（未授权；本 Agent 未做） |
| 开始切片 C 编码（须仍遵守计划 RED 策略与串行） | **是**（由协调者派发，非本 Agent） |

### Step 3 / 真机拖动 15s 缺口（给协调者）

1. **不阻塞开 C**：B 的结构性缺口（failExactSeek resume + §3.0 fill 门）已由可证伪 RED→GREEN 与 LOCK 单测锁定；C 不依赖 `B_scrub/` 目录作为编译前提。
2. **阻塞 B Closed**：进度/计划须保持 Step 3 未勾，直至 5556 **1× 4K SMB** 拖动 15s 证据齐备。
3. **建议时机**：C 开发启动后由同一设备窗口补采 B 旁证，或 C ⑤⑥ 前补齐，避免 E 总测时才发现 Scrub 体验回归。
4. **媒体约束**：必须 1× **4K SMB** + 前台 `MPVActivity`；禁止用本地短片 / ADB 单指替代拖动验收叙事。

---

## 审查 Agent 声明

- 未修改业务源码（`github/mpv-android` 等）意图下的继续开发
- 仅新增本审查文档
- 未 commit、未 push
- 未开始切片 C
- 模型：`cursor-grok-4.5-high-fast`
