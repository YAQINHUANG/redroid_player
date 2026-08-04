# Task B `R0-TL-SCRUB-SURFACE` 开发自检要点（供对抗审查）

**修订历史:**

- V2 (2026-07-20): **用户确认 5556 拖动时间线可用**（Step 3 目视关）；`B_scrub/logcat` 可选；不得标 B 全切片 Closed（内环⑥/ logcat 可选）。
- V1 (2026-07-20): 开发 Agent（`cursor-grok-4.5-high-fast`）落地后自检清单；未 commit、未 push；真机 Step 3 拖动 15s 未做。

## 范围对照

| 计划边界 | 落地事实 |
| --- | --- |
| 开始拖动暂停主播放器 | `beginScrub`：`wasPlaying → setPaused(true)`；单测锁定 |
| 主 Surface + 受控 exact 预览 | `DisabledPreviewProvider`；`absolute+exact`；`PREVIEW_INTERVAL_MS=500`；`PREVIEW_SEEK_TIMEOUT_MS=1500` |
| Scrub 期零 grab 预览 | `scrubMove_doesNotCallGrabThumbnail`；相位 `Scrubbing` 禁 `GrabThumbnail` |
| 起手 abandon fill | `cancelPausedAdjacentFill(dispatchRestore=false)`；既有 LOCK 保留 |
| 松手 §3.0 | Exact 确认/失败均恢复 `wasPlaying`；仅仍暂停才 `maybeScheduleIdleFill` |
| **不得**越界 `canFillThumbnails` | 未引入 |
| **不得**破坏 A 播放零副作用 | `TimelinePlayingPathZeroSideEffectTest` 仍绿 |
| 未做 C/D/E 生产大改 | 未改缩放速度模型 / 补图统一门禁 |

## RED 策略诚实性（R3）

| 类型 | 用例 | 基线 | 处置 |
| --- | --- | --- | --- |
| LOCK | `scrubMove_doesNotCallGrabThumbnail` | 已绿 | 保持 |
| LOCK | `scrubFastSeeks_respectPreviewInterval` | 协调器已绿 | 钉死常量=Controller 500ms |
| LOCK | `scrubEnd_whilePlaying_restoresPlaybackWithoutFillGrab` | confirm 路径已可绿 | 保持 + §3.0 fill 门禁 |
| LOCK | `scrub_abandonsPausedFillWithoutExtraRestoreSeek` | 已绿 | 未削弱 |
| Expected RED→GREEN | `scrubExactFail_restoresWasPlaying` | `failExactSeek` 丢 snapshot 不 resume | 先红后修 |

## 生产改动摘要

- `TimelineController.failExactSeek`：保留 snapshot → 恢复 `wasPlaying` → Toast 容错 → 仅暂停补图
- `TimelineController.confirmExactSeek`：仅 `host.isPaused()` 时调度 Idle fill（§3.0 ④）
- 未改 `TimelineSeekCoordinator` 算法（间隔已满足）

## 回归证据（单测 / 构建）

- 命令：`:app:testDefaultDebugUnitTest :app:assembleDefaultDebug --rerun-tasks` → **BUILD SUCCESSFUL**
- 关键：`TimelineControllerScrubTest` 新增 4 用例；A 零副作用 / SEEK-B abandon / SeekCoordinator 间隔仍绿

## 5556

| 项 | 状态 |
| --- | --- |
| install -r 仅 5556 | **Success**（versionCode=8046） |
| HomeActivity 启动 | 是 |
| 1× 4K SMB 拖动 15s | **用户确认可用**（2026-07-20 目视；`B_scrub/logcat` 可选） |
| 宣称 B Closed | **禁止**（内环⑥待做；logcat 可选） |

## 未完成（不得标验收通过）

1. 内环⑥对抗审查
2. Step 3 logcat（可选）：`B_scrub/scrub_15s_logcat.txt` 仍未落盘
3. 内环⑦文档正式 commit（用户确认后）

## 对抗审查建议抽查

1. `failExactSeek` / `confirmExactSeek` 是否仍可能在已恢复播放后调度 fill seek/grab
2. Scrub 期是否仍可达 `grabCurrentFrame` / preview provider
3. 是否越界实现 `canFillThumbnails` 或改动 Task C 缩放热路径
4. A 不变量：`playing1x_neverSetPausedSeekOrGrab` 是否仍成立
5. 文档是否把未做真机写成 Closed
