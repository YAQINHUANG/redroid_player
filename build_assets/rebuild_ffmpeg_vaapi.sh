#!/bin/bash
set -e
cd ~/build/mpv-android/buildscripts

echo "===== [1/5] clean ffmpeg build dir ====="
rm -rf deps/ffmpeg/_build_x86_64

echo "===== [2/5] rebuild ffmpeg (with hwcontext_vaapi) ====="
bash buildall.sh -n --arch x86_64 ffmpeg

echo "===== [3/5] verify hwcontext_vaapi.o exists ====="
find deps/ffmpeg/_build_x86_64 -name "hwcontext_vaapi*" -type f 2>/dev/null | head -5
nm -D prefix/x86_64/usr/local/lib/libavutil.so 2>/dev/null | grep -i vaapi | head -5
echo "hwcontext_vaapi detection:"
strings prefix/x86_64/usr/local/lib/libavutil.so 2>/dev/null | grep hwcontext_vaapi | head -3

echo "===== [4/5] rebuild mpv (needs new ffmpeg libs) ====="
rm -rf deps/mpv/_build_x86_64
bash buildall.sh -n --arch x86_64 mpv

echo "===== [5/5] rebuild mpv-android APK ====="
bash buildall.sh -n --arch x86_64 mpv-android

echo "===== APK outputs ====="
ls -lh app/build/outputs/apk/default/debug/app-default-x86_64-debug.apk

echo "===== verify vaapi libs inside APK ====="
APK=$(ls app/build/outputs/apk/default/debug/app-default-x86_64-debug.apk 2>/dev/null | head -1)
if [ -n "$APK" ]; then
  unzip -l "$APK" 2>/dev/null | grep -E "libva|libdrm|iHD|libmpv|libavcodec" | head -10
fi
echo "ALL DONE"