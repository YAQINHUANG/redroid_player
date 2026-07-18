#!/bin/bash
set -e

SRC="/home/huang/build/mpv-android/app/build/outputs/apk/default/debug/app-default-x86_64-debug.apk"
DST="/mnt/e/Qin/ai/redroid_player/build_output/mpv-android-x86_64-vaapi-debug.apk"

echo "=== 拷贝APK ==="
echo "源: $SRC"
echo "目标: $DST"

if [ ! -f "$SRC" ]; then
    echo "错误: 源APK不存在: $SRC"
    exit 1
fi

cp -v "$SRC" "$DST"

echo ""
echo "=== APK信息 ==="
ls -lh "$DST"
md5sum "$DST"
echo ""
echo "拷贝完成"
