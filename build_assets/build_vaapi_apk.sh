#!/bin/bash
set -e
cd ~/build/mpv-android/buildscripts
echo "===== [1/4] clean mpv build dir (_build_x86_64) to force reconfigure with vaapi-drm ====="
rm -rf deps/mpv/_build_x86_64
echo "===== [2/4] rebuild mpv (vaapi + vaapi-drm) ====="
bash buildall.sh -n --arch x86_64 mpv
echo "mpv build OK"
echo "===== [3/4] verify libmpv has vaapi symbols ====="
nm -D prefix/x86_64/lib/libmpv.so 2>/dev/null | grep -i vaapi | head
echo "(if the lines above are empty, vaapi was NOT compiled in)"
echo "===== [4/4] rebuild mpv-android APK (bundles libva + iHD driver) ====="
bash buildall.sh -n --arch x86_64 mpv-android
echo "APK BUILD DONE"
echo "===== APK outputs ====="
ls -l app/build/outputs/apk/debug/*/ 2>/dev/null
echo "===== confirm vaapi libs inside the APK (universal) ====="
APK=$(ls app/build/outputs/apk/debug/*/*universal*.apk 2>/dev/null | head -1)
if [ -n "$APK" ]; then
  echo "APK=$APK"
  unzip -l "$APK" | grep -E "libva|libdrm|iHD|igdgmm|libmpv" | head -20
fi
echo "ALL DONE"
