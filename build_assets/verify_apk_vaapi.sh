#!/bin/bash
# 验证 APK 内 VAAPI .so 打包情况
set -e
APK="$HOME/build/mpv-android/app/build/outputs/apk/default/debug/app-default-universal-debug.apk"
echo "===== APK: $APK ====="
ls -lh "$APK"
echo "===== VAAPI .so in APK ====="
unzip -l "$APK" | grep -E "libva|libdrm|iHD|igdgmm|libmpv"
echo "===== lib/x86_64/ full list ====="
unzip -l "$APK" | grep "lib/x86_64/" | head -30
echo "===== verify libmpv.so has vaapi symbols (inside APK) ====="
mkdir -p /tmp/apk_extract
cd /tmp/apk_extract
unzip -o "$APK" "lib/x86_64/libmpv.so" > /dev/null
nm -D lib/x86_64/libmpv.so | grep -E "vaGetDisplayDRM|vaInitialize|vaTerminate" | head
echo "ALL DONE"
