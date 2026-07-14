#!/bin/bash
cd ~/build/mpv-android/buildscripts/deps/ffmpeg/_build_x86_64

echo "=== config.mak vaapi/libva ==="
grep -E "^#define AV_CODEC_ID_H265|hevc_decoder|CONFIG_HEVC_VAAPI|CONFIG_VAAPI|HAVE_VAAPI|LIBVA_VERSION|libva" ffbuild/config.mak 2>/dev/null | grep -v "^#" | head -20

echo ""
echo "=== config.h vaapi ==="
grep -i "vaapi\|libva" ffbuild/config.h 2>/dev/null | head -20

echo ""
echo "=== Built objects for vaapi hwaccel ==="
find . -name "hevc_vaapi*" -o -name "*hwcontext_vaapi*" 2>/dev/null | head -10

echo ""
echo "=== libavutil built objects ==="
find . -path "*/libavutil/*hwcontext*" -name "*.o" 2>/dev/null | head -10

echo ""
echo "=== check for libavutil hwcontext .c files ==="
find ~/build/mpv-android/buildscripts/deps/ffmpeg -path "*/libavutil/hwcontext*vaapi*" -name "*.c" 2>/dev/null | head -5