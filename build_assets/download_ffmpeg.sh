#!/bin/bash
# download_ffmpeg.sh — clean download + verify + extract (no progress spam)
set -e
URL="https://www.gyan.dev/ffmpeg/builds/ffmpeg-release-essentials.zip"
ZIP="E:/Qin/ai/redroid_player/build_assets/ffmpeg.zip"
OUT="E:/Qin/ai/redroid_player/build_assets/ffmpeg"
rm -f "$ZIP"
rm -rf "$OUT"
echo "=== downloading (curl -s) ==="
curl -sL --retry 3 --retry-delay 2 -o "$ZIP" "$URL"
SZ=$(stat -c%s "$ZIP")
echo "downloaded size: $SZ bytes"
echo "=== verify zip integrity ==="
unzip -tq "$ZIP" >/dev/null && echo "ZIP OK" || { echo "ZIP BAD"; exit 1; }
echo "=== extract ==="
mkdir -p "$OUT"
unzip -o -q "$ZIP" -d "$OUT"
FF=$(find "$OUT" -name ffmpeg.exe | head -1)
echo "ffmpeg.exe -> $FF"
"$FF" -hide_banner -version | head -1
echo "DONE"
