# R0-TIMELINE-PERF 根因热修计划

**修订历史:**

- V1 (2026-07-18): 基于 CodeGraph 调用链与静态热路径审计，列出可证伪假设、验收指标与最小修改方案；未完成真机双指验收前不得关闭阻断项。
- V2 (2026-07-18): 用户确认拖动预览卡顿暂缓；后续优先 H4 播放路径轻量重绘与 H5 缩放绘制，不在本轮继续深挖 scrub seek。
- V3 (2026-07-18): H6 缩放改累积 deltaSpan + 线性灵敏度 6；H7 播放跳过整秒 time-pos，并按显示帧墙钟外推游标。真机双指仍待验收。

## 范围

只修 Android 播放器时间线性能回退。禁止 UI 大改、SMB 重构、无关清理。开发 Agent 不提交；主项目管理 Agent 终审与提交。

基线提交：`c5a6a6c`。

## 调用链（CodeGraph 审计）

```text
time-pos / time-pos/full
  → MPVActivity.eventPropertyUi
  → updatePlaybackPos
  → TimelineController.onPlaybackTime
  → scheduleUiRefresh(refreshSlots=true 默认)
  → rebindViews(mini+detail+HUD)
  → refreshSlotsFromCacheOnly
       → ThumbnailSlotPlanner.plan
       → ThumbnailCacheKey.create + fingerprint(SHA-256) × N
       → setSlotBitmaps(mini+detail)

Scrub MOVE
  → moveScrub → scheduleUiRefresh(同上) + TimelineSeekCoordinator.move
  → dispatchFastSeek(absolute+exact)
  → 仅 MPV_EVENT_PLAYBACK_RESTART 清除 previewSeekInFlight

Zoom
  → TimelineZoomFrameCoordinator 帧内累加 deltaSpan
  → model.zoomByDeltaSpan + detail.invalidate
  → onDraw 内 plan(visibleOnly)（无 seek / 无 rebind）

Playback
  → 仅 time-pos/full（有 full 时忽略整秒 time-pos）
  → onPlaybackTime 锚定 + 显示帧墙钟外推 playheadT
  → schedulePlayheadPaint（只 invalidate，不 refreshSlots）
```

## 可证伪假设

| ID | 假设 | 证伪方式 | 优先 |
| --- | --- | --- | --- |
| H1 | 正常播放/拖动每显示帧执行 `refreshSlotsFromCacheOnly`（含 SHA-256 指纹）导致主线程卡顿 | 计数器回归：`onPlaybackTime`/`moveScrub` 后 `slotRefreshCount` 必须为 0 | P0 |
| H2 | 预览 seek 仅等 `PLAYBACK_RESTART`；4K SMB exact seek 迟到时 `fastInFlight` 长时间卡住，表现为数秒才跳一帧 | 增加超时完成路径的单测；真机 log 看 seek 完成间隔 | P0 |
| H3 | 缩放仍卡是因为缩放参数，而非绘制/槽位分配 | 先修 H1/H2 后再测；若仍卡再对 `onDraw.plan` 做帧缓存 | P1 |
| H4 | `MainGrabThumbnailProvider` 仍在 Scrub 热路径 | 已有 `scrubPath_doesNotCallPreview`；静态调用仅为死代码 | 已部分否证 |

## 验收指标

1. 正常播放：可见条带每显示帧可更新游标/刻度；播放路径 `slotRefreshCount` 不随 `onPlaybackTime` 增长。
2. 拖动：时间线连续跟随；预览 seek 目标间隔约 500ms；单次 in-flight 超过约 1.5s 必须释放并追逐最新目标；控制区不黑屏。
3. 双指缩放：热路径不 rebind 双条带/不 seek；松手一次 `refreshSlots`；速度线性映射保持既有测试。
4. 进入/退出详情后播放区不冻结；松手恢复原播放状态。
5. 不得以降低刻度/缩略图刷新频率伪装性能。

## 最小修改方案

1. `onPlaybackTime` / `moveScrub`：`scheduleUiRefresh(refreshSlots=false)`，且缩放期忽略播放进度。
2. `dispatchFastSeek`：保留 `PLAYBACK_RESTART` 完成信号，增加预览 seek 超时完成，避免 in-flight 永久卡住。
3. 槽位刷新仅保留在：时长/视口变化、attach、开闭详情、缩放结束、exact 确认/失败。
4. 不加无关重构；`MainGrabThumbnailProvider` 删除留给独立切片。

## 内环记录

### H1 — 播放/拖动逐帧 refreshSlots

- **证据（静态）**：`onPlaybackTime`/`moveScrub` 调用 `scheduleUiRefresh()` 默认 `refreshSlots=true` → `refreshSlotsFromCacheOnly` → 每槽 `ThumbnailCacheKey.fingerprint()`（SHA-256）。
- **RED**：`onPlaybackTime_doesNotRefreshThumbnailSlots`、`moveScrub_doesNotRefreshThumbnailSlotsEachMove` 失败（slotRefreshCount 上升）。
- **改动**：播放/拖动改为 `refreshSlots=false`；缩放期 `scheduleUiRefresh` 直接返回；缩放结束/时长变化/exact 确认仍完整刷新槽位。
- **GREEN**：上述两测通过；全量 `:app:testDefaultDebugUnitTest` 通过。
- **结论**：H1 成立并已修复；不得用降刷新伪装。

### H2 — 预览 seek 卡在 PLAYBACK_RESTART

- **证据（静态）**：`dispatchFastSeek` 仅 `onMpvPlaybackRestart` 清除 `previewSeekInFlight`；协调器 `fastInFlight` 同期锁定，匹配“数秒才跳一帧”。
- **RED**：`previewSeek_timeoutReleasesInFlightWithoutRestart` 失败。
- **改动**：保留 RESTART 完成信号；增加 `PREVIEW_SEEK_TIMEOUT_MS=1500` 超时 `completePreviewSeek()`。
- **GREEN**：该测通过；全量单测通过。
- **结论**：H2 成立并已修复；真机双指/4K SMB 仍待人工确认。

### H3 — 缩放参数仍是主因

- **状态**：暂不调整缩放增益；先以 H1/H2 消除主线程槽位/seek 阻塞后再验收。若双指仍卡，再对 `onDraw` 内 `plan()` 做帧缓存。

### 拖动预览（用户暂缓）

- 用户 2026-07-18 明确：拖动仍卡，先放一边。本轮不再改 scrub seek 策略；保留 H1/H2 已合入改动作为基础。

### H4 — 播放进度仍双条带 rebind + HUD

- **假设**：`onPlaybackTime` 虽已 `refreshSlots=false`，仍走 `rebindViews` 绑定 mini+detail 并刷新 HUD，拖累正常播放。
- **RED/GREEN**：`onPlaybackTime_doesNotIncrementUiRebindCount`；改为 `schedulePlayheadPaint`（仅可见条带 invalidate，HUD 整秒节流）。
- **结论**：已修复。

### H5 — 缩放 onDraw 每帧全量 plan

- **假设**：`drawFilmstrip` 每帧 `plan`（含左右各一屏）分配 LinkedHashMap，缩放期加重主线程。
- **RED/GREEN**：`plan_visibleOnly_isNarrowerThanPaddedPlan`、`plan_reusesBufferIdentityAcrossCalls`；缩放期 `visibleOnly` + 缓冲复用；缩放帧不再经控制器二次 invalidate。
- **结论**：已修复；真机双指仍待验收。

## 构建与安装

- `./gradlew.bat :app:testDefaultDebugUnitTest :app:assembleDefaultDebug`：成功（本轮开发 Agent）。
- 已安装通用 Debug APK 至 `192.168.192.159:5556`；未改动 `5555`。
- 开发 Agent **不提交**；交主项目管理 Agent 对抗审查与 commit。
