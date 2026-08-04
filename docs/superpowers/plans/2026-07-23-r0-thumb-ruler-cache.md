# R0-THUMB-RULER-CACHE 标尺帧缓存 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 暂停胶片补图不再对主 Surface seek，改为独立 `FilmstripThumbnailWorker` 写入现有 `memoryCache`，消除播放区跳闪并加快可见窗填槽。

**Architecture:** Idle 当前帧 grab 保留；可见空槽改走 `FilmstripFrameSource.decode`（本地 Retriever / nassmb JNI 无 VO 抽帧）→ `scaleToSlot` → `memoryCache.put` → `refreshSlotsFromCacheOnly`。生产关闭 SEEK-B 主 seek（kill-switch 默认 off）。Worker ≠ 第二播放器（无 Surface、不接 Preview）。

**Tech Stack:** Kotlin + JUnit4；JNI + libsmb2 + FFmpeg（构建内已有）；现有 `ThumbnailMemoryCache` / `TimelineThumbnailKeys` / `canFillThumbnails`

## Global Constraints

- Scrub 预览仍走主 Surface；禁止 `screenshot-raw` / `grabThumbnail` / 全屏 Bitmap 遮罩 / 第二播放器作 **预览**
- 缩放期间：零 seek、零截图、零解码、零 SMB；Worker 立即 cancel
- PLAY-ZERO：禁止复活播放中 owned-pause SEEK
- 失败不默认回退 SEEK-B（避免再跳动）
- `192.168.192.159:5555` 只读；安装仅 `5556`
- 勿改 `github/libmpv`、`github/libsmb2`、`github/mpvKt`（可用 app 内已链库）
- 主工作流：`feature-addition`；叠加 `performance-optimization` + TDD
- 默认不 commit/push，除非用户授权
- **不得**标 R0-THUMB-FILL / 时间线完整交付 / V2 Closed，除非用户口头确认

---

## 1. 选型说明

`docs/PROJECT-PROGRESS.md`：R0-THUMB-FILL Partial；标尺帧缓存为后续债；用户反馈暂停刷帧播放区跳动且慢。

| 项 | SEEK-B（现状） | 本切片 |
| --- | --- | --- |
| 主 Surface | 串行 seek 邻槽 | **零 seek** |
| 取帧 | 主实例 `grabThumbnail` | Worker + FrameSource |
| 游标 | `frozenPlayheadT` | cache-fill 不改 time-pos，更干净 |
| 失败 | 跳槽 / restore | 单槽跳过；不回退 SEEK-B |

切片 ID：`R0-THUMB-RULER-CACHE`。开工 HEAD=`5f623be`（V63 文档链）。

---

## 2. 契约（钉死）

| 项 | 契约 |
| --- | --- |
| 门禁 | `canFillThumbnails && filmstripVisible`；与 Idle/SEEK-B 同权威 |
| Idle | 暂停当前帧 grab 保留；成功后再 enqueue Worker |
| 选槽 | 复用 `PausedAdjacentFillPlanner.pickEmptyAdjacent`；`visibleOnly`；cap 48 |
| Worker | 单线程串行 decode；generation cancel；主线程 put+refresh |
| FrameSource | `file://`/`content://` → Retriever；`nassmb://` → JNI 无 VO；软解优先 |
| SEEK-B | `useMainSeekFill=false`（默认）；kill-switch 仅测试/紧急 |
| Pinch/Scrub/播放 | `worker.cancel()`；零 decode |
| 日志 | `TimelinePerf` `cacheFill bucket=… ok=…` |

---

## 3. 文件

| 文件 | 职责 |
| --- | --- |
| Create: `FilmstripFrameSource.kt` | 接口 `decode(uri, tSec, dimension): Bitmap?` |
| Create: `RetrieverFilmstripFrameSource.kt` | 本地 URI |
| Create: `NativeFilmstripFrameSource.kt` | JNI 包装；nassmb / 统一入口 |
| Create: `FilmstripThumbnailWorker.kt` | 队列 / cancel / 回调 |
| Create: `PausedCacheFillSession.kt` | 无 Seeking/Restoring 的 cache-fill 会话（可选简化） |
| Create: `RetrieverFilmstripFrameSource.kt`（含 nassmb） | MediaMetadataRetriever + smbj MediaDataSource（V2；无 NDK 时替代 JNI FFmpeg） |
| Create: `build_assets/ruler_cache_qa/download_smbj_jars.ps1` | `app/libs` 被 gitignore，构建前拉 jar |
| Modify: `TimelineController.kt` | enqueue Worker；关闭生产 SEEK-B |
| Modify: `MPVActivity.kt` | 注入 URI；生命周期 release |
| Modify/Create tests | Worker、零主 seek、Pinch/PLAY 回归 |
| Create: 本计划 + 计划/实现对抗审查 | — |
| Modify: `docs/PROJECT-PROGRESS.md` | V64 同步（待授权 commit） |

---

## 4. 任务

### Task 1: Worker + 零主 seek 单测（RED→GREEN）

- [ ] **Step 1: RED** — `FilmstripThumbnailWorkerTest`：enqueue → mock source → onFrame；cancel 丢弃晚到结果
- [ ] **Step 2: RED** — `TimelinePausedCacheFillTest`：暂停填槽路径 `seekCount==0`；cache put 驱动出图
- [ ] **Step 3: GREEN** — 最小 Worker + Controller 接线（mock FrameSource）
- [ ] **Step 4:** 保留/改写旧 `TimelinePausedAdjacentFillTest`：默认零主 seek；kill-switch=true 时旧行为可测（可选）

### Task 2: Retriever + JNI FrameSource

- [ ] 本地 Retriever 实现 + 单测 mock
- [ ] JNI `filmstripExtractFrame(uri, tSecMs, dimension)`；nassmb 经 libsmb2+lavf；失败返回 null
- [ ] 统一 `NativeFilmstripFrameSource` 路由 scheme

### Task 3: Controller / Activity 接线

- [ ] `maybeSchedulePausedAdjacentFill` → Worker；Pinch/Scrub/resume cancel
- [ ] `useMainSeekFill` 默认 false
- [ ] `MPVActivity` 注入当前播放 URI；`onDestroy` release

### Task 4: 构建、真机、文档

- [ ] 全量单测 + Debug APK；装 `5556`
- [ ] 证据 `build_output/ruler_cache_qa/`（不入库）：不跳 + 耗时对比
- [ ] 实现对抗 + `PROJECT-PROGRESS` V64
- [ ] 用户授权后再 commit

---

## 5. 验收

1. 暂停胶片：空槽陆续出图；播放区无邻槽闪跳。
2. 补图路径无主实例 `seek … absolute+exact`。
3. 4K SMB 填满墙钟优于 SEEK-B 基线。
4. Pinch/Scrub/播放：Worker 取消。
5. Idle 当前帧仍可用；MainGrab 不回潮。
6. 单测+assembleDefaultDebug 绿。

## 6. 回滚

`useMainSeekFill=true` 恢复 SEEK-B；或 revert 本切片 commit。

## 修订历史

- V2 (2026-07-23): 计划对抗 PASS-WITH-FIXES：无 NDK/PREFIX 时 nassmb 取帧改为 MediaDataSource+smbj（仍无第二 Surface）；生产零主 seek 不变。
- V1 (2026-07-23): 初版；对齐用户选定方案 C 与 Cursor 执行计划。
