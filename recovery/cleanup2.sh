#!/bin/bash
WIN_PROJ='/mnt/e/Qin/ai/redroid_player/github/mpv-android'
cd "$WIN_PROJ"

echo "Removing sdk/ directory (WSL build artifacts, several GB)..."
rm -rf sdk/

echo "Removing build/ directories..."
rm -rf app/build/ build/

echo "Cleanup done"
du -sh . 2>/dev/null || echo "Size check skipped"
