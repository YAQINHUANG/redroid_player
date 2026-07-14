#!/bin/bash
set -e
cd ~/build/mpv-android/buildscripts

echo "===== fix ffmpeg.sh options ====="
# Remove --enable-libva (not a valid ffmpeg configure option)
sed -i 's/,libva}//' scripts/ffmpeg.sh
sed -i 's/--enable-{jni,mediacodec,mbedtls,libdav1d,libxml2,vaapi}/--enable-{jni,mediacodec,mbedtls,libdav1d,libxml2,vaapi}/' scripts/ffmpeg.sh

grep "enable.*vaapi" scripts/ffmpeg.sh

echo ""
echo "===== [1/5] clean ffmpeg build dir ====="
rm -rf deps/ffmpeg/_build_x86_64

echo "===== [2/5] rebuild ffmpeg ====="
bash buildall.sh -n --arch x86_64 ffmpeg

echo "===== [3/5] verify hwcontext_vaapi ====="
echo "--- .o files ---"
find deps/ffmpeg/_build_x86_64 -name "*hwcontext_vaapi*" -type f 2>/dev/null
echo "--- nm symbols ---"
nm -D prefix/x86_64/usr/local/lib/libavutil.so 2>/dev/null | grep -i "vaapi\|va_device" | head -5 || echo "NO vaapi symbols in libavutil"
echo "--- strings hwcontext ---"
strings prefix/x86_64/usr/local/lib/libavutil.so 2>/dev/null | grep "hwcontext_vaapi" | head -3

echo "===== [4/5] rebuild mpv ====="
rm -rf deps/mpv/_build_x86_64
bash buildall.sh -n --arch x86_64 mpv

echo "===== [5/5] rebuild mpv-android APK ====="
bash buildall.sh -n --arch x86_64 mpv-android

echo "===== APK outputs ====="
ls -lh app/build/outputs/apk/default/debug/app-default-x86_64-debug.apk

echo "===== verify libavcodec.so VA-API size ====="
ls -lh prefix/x86_64/usr/local/lib/libavcodec.so
echo "---- vaapi symbols in libavcodec ---"
nm -D prefix/x86_64/usr/local/lib/libavcodec.so 2>/dev/null | grep -i "vaapi_hwaccel\|hevc_vaapi\|h264_vaapi" | head -5

echo "ALL DONE"