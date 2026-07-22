#!/bin/bash
set -e
APK="$HOME/build/mpv-android/app/build/outputs/apk/default/debug/app-default-universal-debug.apk"
ls -lh "$APK"
echo "===== VAAPI .so in APK ====="
unzip -l "$APK" | grep -E "libva|libdrm|iHD|igdgmm|libmpv"
echo "===== all x86_64 .so in APK ====="
unzip -l "$APK" | grep "lib/x86_64/"
echo "===== verify libplayer.so DT_NEEDED (iHD_drv_video should NOT be present) ====="
mkdir -p /tmp/apk_mf2
cd /tmp/apk_mf2
rm -rf libmpv libplayer
unzip -o "$APK" "lib/x86_64/libplayer.so" "lib/x86_64/libmpv.so" > /dev/null 2>&1
readelf -d lib/x86_64/libplayer.so 2>/dev/null | grep NEEDED | head -20
echo "===== check iHD_drv_video in libplayer DT_NEEDED ====="
if readelf -d lib/x86_64/libplayer.so 2>/dev/null | grep -q "iHD_drv_video"; then
    echo "FAIL: libplayer.so still has DT_NEEDED on iHD_drv_video"
else
    echo "PASS: libplayer.so does NOT depend on iHD_drv_video (dlopen only)"
fi
echo "===== verify libmpv.so still has vaapi symbols ====="
nm -D lib/x86_64/libmpv.so 2>/dev/null | grep -E "vaGetDisplayDRM|vaInitialize|vaTerminate" | head
echo "ALL DONE"
