#!/bin/bash
# wsl_download_ffmpeg.sh — download + verify + extract ffmpeg in WSL (detached, reliable)
set -e
URL="https://www.gyan.dev/ffmpeg/builds/ffmpeg-release-essentials.zip"
ZIP="/mnt/e/Qin/ai/redroid_player/build_assets/ffmpeg.zip"
OUT="/mnt/e/Qin/ai/redroid_player/build_assets/ffmpeg"
rm -f "$ZIP"
rm -rf "$OUT"
echo "downloading (curl -L)..."
curl -sL --retry 3 --retry-delay 3 -o "$ZIP" "$URL"
echo "size: $(stat -c%s "$ZIP")"
python3 - <<PY
import zipfile, os
ZIP="$ZIP"; OUT="$OUT"
z=zipfile.ZipFile(ZIP)
bad=z.testzip()
assert bad is None, f"bad entry: {bad}"
print("ZIP OK, entries:", len(z.namelist()))
z.extractall(OUT)
print("extracted to", OUT)
PY
FF=$(find "$OUT" -name ffmpeg.exe | head -1)
echo "ffmpeg.exe -> $FF"
"$FF" -hide_banner -version | head -1
echo "DONE"
