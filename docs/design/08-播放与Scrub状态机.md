# 08 · 播放与 Scrub 状态机

**修订历史:**

- V1 (2026-07-13): 建立主播放器、Scrub 请求代次和恢复规则。

## 主播放器状态

```text
IDLE → LOADING → PLAYING
LOADING → ERROR
PLAYING ↔ PAUSED
PLAYING/PAUSED → SEEKING
SEEKING → PLAYING 或 PAUSED
任意状态 → RECONNECTING → LOADING 或 ERROR
```

`SEEKING` 持有 `seekGeneration`、目标时间、拖动前播放状态和静音状态。任何晚于当前代次的完成事件都丢弃；只有当前代次的首个有效视频帧允许切换回主 Surface。

## Scrub 状态

```text
OFF
  ↓ pointer down
ENTERING
  ↓ 主播放器已暂停、音频已静音、预览层可见
SCRUBBING
  ↓ pointer move
REQUESTING_PREVIEW ↔ SCRUBBING
  ↓ pointer up
COMMITTING_SEEK
  ↓ 当前代次首个目标视频帧
RESTORING
  ↓ Surface 已切回且音频顺序正确
OFF
```

预览请求包含 `previewGeneration`、目标时间、近似帧允许误差、输出尺寸和取消句柄。完成后必须在 UI 线程比较 generation；过期请求只能释放资源，不得提交图像。

## 音视频恢复顺序

1. 保持主播放器暂停并静音。
2. 等待精确 Seek 的视频帧确认。
3. 隐藏预览层，确认主 Surface 已显示。
4. 恢复音量/静音状态。
5. 若拖动前是播放，恢复播放；若是暂停，保持暂停。

## 错误状态

预览失败不影响主播放器；主 Seek 失败则保留预览画面并显示重试，不把错误位置写入播放历史。SMB 断线进入 `RECONNECTING`，重连成功后重新打开当前句柄并从目标时间重建缓存。
