#!/bin/bash
# R0-8 内环⑦ 真机验收 - APK 安装与启动
# 目标设备：192.168.192.159:5556（5555 只读禁装）
set -e

APK="/mnt/e/Qin/ai/redroid_player/build_output/r0_8_qa/app-default-universal-debug.apk"
DEVICE="192.168.192.159:5556"

echo "===== R0-8 APK 安装 ====="
echo "APK: $APK"
ls -lh "$APK"

echo "===== 连接设备 ====="
adb connect $DEVICE
adb devices

echo "===== 确认设备身份（避免误装 5555） ====="
SERIAL=$(adb -s $DEVICE shell getprop ro.serialno)
ABI=$(adb -s $DEVICE shell getprop ro.product.cpu.abi)
echo "serial=$SERIAL abi=$ABI"
if [[ "$ABI" != "x86_64" ]]; then
    echo "ERROR: 目标设备 ABI 非 x86_64，禁止安装 VAAPI APK"
    exit 1
fi

echo "===== 安装 APK ====="
adb -s $DEVICE install -r "$APK"

echo "===== 启动 HomeActivity ====="
adb -s $DEVICE shell am start -n is.xyz.mpv/.home.HomeActivity

echo "===== 等待 5 秒后抓取启动日志 ====="
sleep 5
adb -s $DEVICE logcat -d -v time -t 200 | grep -iE "mpv|libva|vaapi|hwdec" | head -50

echo "===== 安装完成 ====="
