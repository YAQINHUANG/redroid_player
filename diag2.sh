#!/bin/bash
DEVICE="192.168.192.159:5555"

echo "=== 设备基本信息 ==="
adb -s $DEVICE shell getprop ro.product.model
adb -s $DEVICE shell getprop ro.product.brand
adb -s $DEVICE shell getprop ro.hardware
adb -s $DEVICE shell getprop ro.boot.hardware
adb -s $DEVICE shell getprop ro.debuggable
adb -s $DEVICE shell getprop ro.boot.verifiedbootstate
adb -s $DEVICE shell getprop ro.boot.flash.locked
adb -s $DEVICE shell getprop ro.build.fingerprint
adb -s $DEVICE shell getprop ro.tags
echo ""

echo "=== ABI架构 ==="
adb -s $DEVICE shell getprop ro.product.cpu.abi
adb -s $DEVICE shell getprop ro.product.cpu.abilist
echo ""

echo "=== build.prop关键属性检查 ==="
adb -s $DEVICE shell "grep -E 'ro.debuggable|ro.tags|ro.build.type|ro.build.tags|ro.build.selinux|ro.adb.secure' /system/build.prop /vendor/build.prop 2>/dev/null"
echo ""

echo "=== Magisk版本 ==="
adb -s $DEVICE shell "su -c 'magisk -v'"
echo ""

echo "=== Zygisk状态 ==="
adb -s $DEVICE shell "su -c 'magisk --path'"
echo ""

echo "=== X (Twitter) 是否安装 ==="
adb -s $DEVICE shell "pm list packages | grep -i twitter"
echo ""

echo "=== GMS版本信息 ==="
adb -s $DEVICE shell "dumpsys package com.google.android.gms | grep versionName | head -1"
echo ""

echo "=== 当前PIF模块文件 ==="
adb -s $DEVICE shell "ls -la /data/adb/modules/playintegrityfix/zygisk/ 2>/dev/null"
echo ""

echo "=== 检查Zygisk注入X进程 ==="
XPID=$(adb -s $DEVICE shell pidof com.twitter.android 2>/dev/null | tr -d '\r\n')
if [ -n "$XPID" ]; then
    echo "X PID: $XPID"
    adb -s $DEVICE shell "cat /proc/$XPID/maps | grep -i zygisk" || echo "Zygisk NOT injected"
else
    echo "X not running"
fi
echo ""

echo "=== GMS进程 ==="
GMSPID=$(adb -s $DEVICE shell pidof com.google.android.gms.unstable 2>/dev/null | tr -d '\r\n' | awk '{print $1}')
if [ -n "$GMSPID" ]; then
    echo "GMS unstable PID: $GMSPID"
    adb -s $DEVICE shell "cat /proc/$GMSPID/maps | grep -i zygisk" || echo "Zygisk NOT in GMS"
else
    echo "GMS unstable not running"
fi
