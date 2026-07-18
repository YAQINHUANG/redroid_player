#!/bin/bash
# generate_4k_clip.sh — generate a local 4K HEVC test clip with a static ffmpeg.
# Run AFTER ffmpeg essentials zip is downloaded + extracted by the PowerShell task.
set -e
ROOT="E:/Qin/ai/redroid_player/build_assets"
FF=$(find "$ROOT/ffmpeg" -name "ffmpeg.exe" 2>/dev/null | head -1)
if [ -z "$FF" ]; then echo "ffmpeg.exe not found under $ROOT/ffmpeg (download/extract still running?)"; exit 1; fi
echo "FFMPEG=$FF"
"$FF" -hide_banner -version | head -1
OUT="$ROOT/4k_hevc.mp4"
echo "=== generating 3840x2160 HEVC 30s clip -> $OUT ==="
"$FF" -y -hide_banner \
  -f lavfi -i "testsrc=size=3840x2160:rate=30:duration=30" \
  -f lavfi -i "sine=frequency=440:duration=30" \
  -c:v libx265 -preset medium -crf 23 -pix_fmt yuv420p \
  -c:a aac -b:a 128k \
  "$OUT"
echo "=== result ==="
ls -lh "$OUT"
"$FF" -hide_banner -i "$OUT" 2>&1 | grep -E "Duration|Stream"
