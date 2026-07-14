#!/bin/bash
cd ~/build/mpv-android/buildscripts/prefix/x86_64/usr/local/lib

echo "=== All vaapi-related symbols in libavutil ==="
nm -D libavutil.so 2>/dev/null | grep -i "vaapi\|va_" | head -20

echo ""
echo "=== All vaapi-related symbols in libavcodec ==="
nm -D libavcodec.so 2>/dev/null | grep -i "vaapi\|va_" | head -20

echo ""
echo "=== Find hwcontext_vaapi .o in ffmpeg build ==="
find ~/build/mpv-android/buildscripts/deps/ffmpeg/_build_x86_64 -name "hwcontext_vaapi*" 2>/dev/null | head -5

echo ""
echo "=== Check if hwcontext_vaapi was compiled ==="
strings libavutil.so 2>/dev/null | grep -i "hwcontext_vaapi\|vaapi_device" | head -5

echo ""
echo "=== ffmpeg config.log vaapi ==="
grep -i "vaapi\|libva\|h264_vaapi\|hevc_vaapi" ~/build/mpv-android/buildscripts/deps/ffmpeg/_build_x86_64/ffbuild/config.log 2>/dev/null | tail -20