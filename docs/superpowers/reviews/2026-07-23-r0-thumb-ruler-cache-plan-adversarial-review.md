# R0-THUMB-RULER-CACHE 计划对抗审查

**修订历史:**

- V1 (2026-07-23): 对照 `docs/superpowers/plans/2026-07-23-r0-thumb-ruler-cache.md` V1 与 AGENTS 时间线门禁。

## 结论

**PASS-WITH-FIXES（已吸收进实现）**。架构方向正确：暂停填槽离开主 Surface seek。环境无 NDK/PREFIX，计划中的「libplayer 内 FFmpeg 无 VO 抽帧」本轮不可重建；实现钉死为：

- `FilmstripThumbnailWorker` + `FilmstripFrameSource`
- 本地 `file://`/`content://`：`MediaMetadataRetriever`
- `nassmb://`：`MediaDataSource` + **smbj** 随机读（等价「独立于主 mpv 的取帧 IO」，无第二 Surface / 不接 Preview）
- 生产 `useMainSeekFill=false`；失败不回退 SEEK-B

Worker ≠ 第二播放器：无 `MPVView`、无可见 Surface、不接入 `TimelinePreviewProvider`。

## 维度

| # | 检查 | 结果 |
| --- | --- | --- |
| 1 | 消主 Surface 跳闪 | Pass：零主 seek 填槽 |
| 2 | Scrub / Pinch / PLAY-ZERO 门禁 | Pass：计划保留 cancel + canFill |
| 3 | 与「禁第二播放器」冲突 | Pass：无第二播放器；仅胶片 Bitmap |
| 4 | nassmb 可建性 | Fix：smbj MediaDataSource 替代 JNI FFmpeg |
| 5 | 失败回退 SEEK-B | Pass：禁止默认回退 |
| 6 | 磁盘 cache | Pass：本切片不接线 |

## Critical / High

无新增 Critical / High。

## 吸收项

1. FrameSource 生产路径改为 Retriever + smbj MediaDataSource（记入实现与进度）。
2. 旧 SEEK-B 单测改为 kill-switch=`useMainSeekFill=true` 保留；默认路径断言零主 seek。
