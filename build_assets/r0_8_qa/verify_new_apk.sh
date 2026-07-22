#!/bin/bash
APK="/home/huang/build/mpv-android/app/build/outputs/apk/default/debug/app-default-universal-debug.apk"
echo "===== APK 信息 ====="
ls -lh "$APK"
echo ""
echo "===== VAAPI .so in APK ====="
unzip -l "$APK" | grep -E "libva|libdrm|iHD|igdgmm|libmpv|libplayer"
echo ""
echo "===== APK 内 resources.arsc 是否含 UI 重构关键字 ====="
mkdir -p /tmp/apk_verify2
cd /tmp/apk_verify2
rm -rf *
unzip -o "$APK" resources.arsc > /dev/null 2>&1
strings resources.arsc | grep -iE "ui_acc|AppTheme.Browser|decode_mode_vaapi|vaapi-copy|vaapi" | head -10
echo ""
echo "===== APK 内 classes.dex 是否含 VAAPI 枚举 ====="
unzip -o "$APK" classes.dex > /dev/null 2>&1
strings classes.dex | grep -iE "VAAPI|vaapi-copy" | head -10
echo "ALL DONE"
