#!/bin/bash
set -e
WSL_BACKUP='/mnt/e/Qin/ai/redroid_player/recovery/wsl_backup'
WIN_PROJ='/mnt/e/Qin/ai/redroid_player/github/mpv-android'

echo "Copying WSL timeline/ over current..."
rsync -a --delete "$WSL_BACKUP/app/src/main/java/is/xyz/mpv/timeline/" "$WIN_PROJ/app/src/main/java/is/xyz/mpv/timeline/"

echo "Copying SeekController if exists in WSL..."
if [ -f "$WSL_BACKUP/app/src/main/java/is/xyz/mpv/player/SeekController.kt" ]; then
  cp "$WSL_BACKUP/app/src/main/java/is/xyz/mpv/player/SeekController.kt" "$WIN_PROJ/app/src/main/java/is/xyz/mpv/player/"
  echo "SeekController copied from WSL"
else
  echo "SeekController not in WSL, removing..."
  rm -f "$WIN_PROJ/app/src/main/java/is/xyz/mpv/player/SeekController.kt"
fi

echo "Copying player/TimelinePlaceholderView..."
if [ -f "$WSL_BACKUP/app/src/main/java/is/xyz/mpv/player/TimelinePlaceholderView.kt" ]; then
  cp "$WSL_BACKUP/app/src/main/java/is/xyz/mpv/player/TimelinePlaceholderView.kt" "$WIN_PROJ/app/src/main/java/is/xyz/mpv/player/"
fi

echo "All timeline files synced from WSL"
