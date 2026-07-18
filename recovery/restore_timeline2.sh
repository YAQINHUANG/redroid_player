#!/bin/bash
WIN_PROJ='/mnt/e/Qin/ai/redroid_player/github/mpv-android'
WSL_BACKUP='/mnt/e/Qin/ai/redroid_player/recovery/wsl_backup'
for f in ThumbnailCacheKey.kt TimelineController.kt TimelineCoordinateModel.kt TimelineSeekCoordinator.kt TimelineStripView.kt; do
  cp "$WSL_BACKUP/app/src/main/java/is/xyz/mpv/timeline/$f" "$WIN_PROJ/app/src/main/java/is/xyz/mpv/timeline/$f"
  echo "Restored $f"
done
