#!/bin/bash
set -e
cd ~/build/mpv-android/buildscripts
echo "=== rebuild mpv-android (manifest: extractNativeLibs=true -> repackage) ==="
bash buildall.sh -n --arch x86_64 mpv-android
echo "=== locate output APK ==="
APK=$(ls -t app/build/outputs/apk/default/debug/*.apk app/build/outputs/apk/api29/debug/*.apk 2>/dev/null | head -1)
echo "APK=$APK"
ls -lh "$APK"
echo "=== copy to Windows build_output ==="
cp -f "$APK" /mnt/e/Qin/ai/redroid_player/build_output/mpv-android-x86_64-debug.apk
echo "=== verify VA-API libs bundled in APK ==="
unzip -l /mnt/e/Qin/ai/redroid_player/build_output/mpv-android-x86_64-debug.apk | grep -E "libva|libdrm|iHD|igdgmm|libmpv" | head
echo "=== DONE ==="
