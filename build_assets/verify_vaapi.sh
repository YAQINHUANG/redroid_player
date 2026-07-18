#!/bin/bash
# verify_vaapi.sh — push a 4K HEVC clip and capture mpv's hwdec decision from logcat.
# Prereqs:
#   1) APK already installed on Redroid (192.168.192.159:5555)
#   2) CLIP variable points to a local 4K HEVC mp4
# Usage: CLIP=/path/4k_hevc.mp4 bash verify_vaapi.sh
set -e
ADB="D:/Dev/Android/sdk/platform-tools/adb.exe"
PKG="is.xyz.mpv"
REMOTE="/data/local/tmp/4k_hevc.mp4"
CLIP="${CLIP:-build_assets/4k_hevc.mp4}"

echo "=== 1) push clip ==="
"$ADB" push "$CLIP" "$REMOTE"
"$ADB" shell chmod 666 "$REMOTE"

echo "=== 2) clear logcat ==="
"$ADB" logcat -c

echo "=== 3) launch MPVActivity with clip ==="
"$ADB" shell am start -a android.intent.action.VIEW -d "file://$REMOTE" -t video/mp4 -n "$PKG/.MPVActivity" 2>&1 | tail -3

echo "=== 4) wait for decode to spin up (10s) ==="
sleep 10

echo "=== 5) dump mpv/vaapi related logcat ==="
"$ADB" logcat -d -v time | grep -iE "vaapi|hwdec|hardware decod|using .*decoder|video.*(hevc|h265|h264)|Initialized VAAPI|vaGetDisplay|libva|iHD|mpv" | tail -60

echo "=== 6) also show last 40 lines of full logcat for context ==="
"$ADB" logcat -d -v time | tail -40
