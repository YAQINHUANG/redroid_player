#!/system/bin/sh
echo "=== X版本信息 ==="
dumpsys package com.twitter.android | grep -E "versionName|versionCode|targetSdk|firstInstall|lastUpdate|primaryCpuAbi" | head -10
echo ""
echo "=== X的native库目录 ==="
ls /data/app/*/com.twitter.android*/lib/ 2>/dev/null
ls /data/app/*com.twitter.android*/lib/ 2>/dev/null
find /data/app -name "*twitter*" -type d 2>/dev/null | head -5
echo ""
echo "=== APK里的lib目录 ==="
APK=$(pm path com.twitter.android | sed 's/package://')
echo "APK: $APK"
unzip -l "$APK" 2>/dev/null | grep -E "\.so$" | head -30
echo ""
echo "=== 检查libjnidispatch.so ==="
unzip -l "$APK" 2>/dev/null | grep -i jnidispatch