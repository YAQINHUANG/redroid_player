#!/bin/bash
cd ~/build/mpv-android/buildscripts/prefix/x86_64/usr/local/lib

echo "=== Does ffmpeg libavcodec have vaapi hwcontext? ==="
strings libavcodec.so 2>/dev/null | grep "hwdevice_vaapi\|vaapi_init\|AV_HWDEVICE_TYPE_VAAPI\|vaapi_device\|vaapi_hw" | head -10

echo ""
echo "=== Does libavutil have vaapi hwcontext? ==="
strings ../lib/libavutil.so 2>/dev/null | grep "vaapi\|VAAPI\|VADisplay" | head -10

echo ""
echo "=== vaapi_init symbol ==="
nm -D ../lib/libavcodec.so 2>/dev/null | grep -i "vaapi\|vaapi_hwaccel" | head -10

echo ""
echo "=== av_hwdevice_vaapi symbols in libavutil ==="
nm -D ../lib/libavutil.so 2>/dev/null | grep -i "vaapi\|hwdevice_vaapi" | head -10

echo ""
echo "=== list avcodec hw config for hevc ==="
strings libavcodec.so 2>/dev/null | grep -i "hevc\|h265\|x265" | grep -i "vaapi\|hwdevice" | head -10