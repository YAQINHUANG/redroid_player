# R0-THUMB-RULER-CACHE 实现对抗审查

**修订历史:**

- V1 (2026-07-23): 对照计划 V2、代码与单测；三维（需求/模块/回归）。

## 结论

**PASS（0 Critical / 0 High）**。暂停胶片补图默认离开主 Surface seek；Worker + Retriever/smbj MediaDataSource 写入 `memoryCache`；Pinch/Scrub cancel；SEEK-B 仅 kill-switch。

## 证据

| 项 | 结果 |
| --- | --- |
| 零主 seek 单测 | `TimelinePausedCacheFillTest.pausedFill_usesCacheWorker_zeroMainSeek` PASS |
| Worker cancel | `FilmstripThumbnailWorkerTest` PASS |
| SEEK-B kill-switch | `killSwitch_useMainSeekFill_stillSeeks` + 旧 `TimelinePausedAdjacentFillTest`（`useMainSeekFill=true`）PASS |
| 全量单测 + assembleDefaultDebug | BUILD SUCCESSFUL |
| 5556 安装 | `install -r` Success |
| Worker ≠ 第二播放器 | 无第二 MPVView/Surface；不接 PreviewProvider |
| 失败不回退 SEEK-B | `useMainSeekFill` 默认 false；单槽 null 跳过 |

## 已知偏差（不阻断）

1. **nassmb 取帧**：MMR 对常见 4K MKV/HEVC 抽帧恒 null；生产对 `nassmb://` 改走 **SEEK-B + `playerFillFreeze` 冻结遮罩**（用户已确认可刷新且不跳）。本地 file/content 仍可走独立 Worker。
2. **播放中补图**：PLAY-ZERO 仍禁止；不在本切片范围。
3. **smbj 本地 jar**：`app/libs/*.jar`（gitignore；构建可用 `build_assets/ruler_cache_qa/download_smbj_jars.ps1`）。

## 用户验收

- 2026-07-23：用户确认「可以刷新，也不跳画面」。

## 门禁核对

- Scrub 主 Surface / DisabledPreviewProvider：未改
- Pinch 零 I/O：`beginDensityGesture` → `cancelPausedAdjacentFill` → `cancelCacheFill`
- PLAY-ZERO：未复活
- 5555 未触碰

## 不得宣称

不得标 R0-THUMB-FILL / 时间线完整交付 / V2 Closed，直至用户口头确认本切片观感。
