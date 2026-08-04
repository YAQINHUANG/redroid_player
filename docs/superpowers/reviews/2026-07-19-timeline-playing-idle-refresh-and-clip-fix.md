# 报告：1× 播放 Idle 刷帧 + 时间线帧遮挡修复

**修订历史:**

- V1 (2026-07-19): 查码回答 A/B/C 三问；修复播放中缩略图不随桶更新与槽内画面裁切；5556 自测；未 commit。

## 工作流

主工作流：`codex-engineering-workflows` → **code-review-bugfix**；行为修复 RED→GREEN。保持 MainGrab/缩放红线；播放中无 SEEK-B；≥2× 仍跳过播放中 Idle。

---

## 问题 1（用例 B）：播放中为何还能/不能刷新新帧？

### 查码结论（契约）

| 路径 | 播放中 1× | 播放中 ≥2× | 暂停 |
| --- | --- | --- | --- |
| **IdleCurrentFrameFill** | 详情可见时随播放头**换桶**抓当前帧（无 seek）；单槽 `upsertSlotBitmap` | `shouldSkipPlayingIdleFill`：`playing && speed≥2` → **跳过** | 允许；pause 事件以 `treatAsPaused` 权威调度 |
| **SEEK-B / pausedFill** | **绝无**：`maybeSchedulePausedAdjacentFill` 要求 `paused && detailVisible` | 同左 | 详情下串行 seek 填可见空槽 |

本轮修复前，日志里 1× 详情下 Idle **会**打点，但用户观感「不刷帧」由下列叠加造成：

1. Idle **只在** `onPlaybackTime`（约整秒）换桶时调度，外推游标已进新桶时播放头下仍空；
2. 播放节流 750ms 在 grab 慢时进一步拉大空槽窗口；
3. `grabThumbnail` JNI **中心裁成正方形**，横屏有效画面被裁；叠 9:16 高槽 → 细条/「被挡住」。

### 本轮修复

- `maybeScheduleIdleForPlayheadBucket`：外推 `schedulePlayheadPaint` / `tick` 换桶也调度 Idle；
- 换桶立即放行（仅同桶失败重试保留 750ms）；成功后立刻再尝试追上外推桶；
- `idleFill` 改为 `Log.d` 便于验收；
- JNI 保比例 fitInside，禁止中心裁切；槽几何改回 **16:9**（与片源/OUT_W×OUT_H 同源）。

---

## 问题 2（用例 A/C）：暂停补图是否必须打开详情？

### 当前契约（代码事实，非产品缺口误写）

| 门禁 | Idle | SEEK-B pausedFill |
| --- | --- | --- |
| `host.isDetailVisible()` | **必须**（`IdleCurrentFrameFillScheduler.decide` / `onPlaybackTime` / `onHostPauseChanged`） | **必须**（`maybeSchedulePausedAdjacentFill`） |
| 迷你条 | 打开详情时 `GONE`；**迷你条路径不 schedule 补图** | 同左 |

因此：**暂停全窗 / 4× 后再暂停补图，必须打开详情时间线。**  
迷你条不补图是**当前契约**（本轮仅文档化；未扩产品范围）。若产品要迷你条也补图，属后续产品缺口。

---

## 缺陷：时间线帧显示不全 / 被挡住

### 根因（已确认）

1. **JNI `grabThumbnail`**：`thumbnail.cpp` 将帧中心裁成正方形再缩放 → 横屏左右有效画面丢失；
2. **槽几何 9:16**：竖槽 + 方图/横图 letterbox → 视觉「细条」；
3. **播放头徽章**：详情模式曾画在 `rulerH+4dp`（压进胶片带），短槽时严重遮挡。

### 修复

- JNI：保源宽高比缩进 `dimension` 盒，**不裁切**；
- `FilmstripSlotGeometry`：**16:9**；dimen 迷你 47dp / 详情 61dp；
- `slotContentRect`：带宽不足时钳在胶片带内，避免画出 View 被系统裁；
- `playheadBadgeLayout`：徽章完全落在标尺带内。

---

## 证据（5556，未入库构建物）

目录：`build_output/idle_refresh_qa/`

| 项 | 结果 |
| --- | --- |
| 1× 详情播放 ~10s | `idle_count=13`，桶号连续递增 `13…25`；`paused_count=0`；`PASS=True` |
| 截图 | `02_detail_playing_t0.png` / `03_detail_playing_t10.png`（播放头附近帧随时间变化） |
| 单测 | `IdleCurrentFrameFillSchedulerTest` / `TimelinePlaybackPerfTest` / `FilmstripSlotGeometryTest` + 全量 `:app:testDefaultDebugUnitTest` 绿 |
| APK | `:app:assembleDefaultDebug`；`libplayer.so` 已 ndk-build 更新并装入 jniLibs |

≥2× 跳过 Idle：契约与既有 `TimelinePlaybackPerfTest.playbackSpeed4x_*` 保持；本轮未改 `PLAYING_IDLE_SKIP_SPEED=2.0`。

---

## 文件清单

- `TimelineController.kt` — 外推换桶 Idle；成功后追桶；`Log.d idleFill`
- `IdleCurrentFrameFillScheduler.kt` — 换桶立即、同桶失败重试节流
- `FilmstripSlotGeometry.kt` / `dimens.xml` / `TimelineStripView.kt` — 16:9 + 徽章进标尺
- `jni/thumbnail.cpp` + `jniLibs/.../libplayer.so` — 保比例 grab
- 单测同上

**未 commit**（按用户要求）。
