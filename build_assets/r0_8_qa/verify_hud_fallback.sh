#!/bin/bash
# R0-8 内环⑦ 真机验收 - HUD fallback 三模式验证
# 需先启动任意视频播放后再运行本脚本
# 验证三种模式：
#   1. VAAPI_COPY 模式：HUD 显示 vaapi-copy，无 fallback 文案
#   2. SOFTWARE 模式：HUD 显示 no，无 fallback 文案
#   3. AUTO 模式：HUD 显示 vaapi-copy（x86_64 设备），无 fallback 文案
set -e

DEVICE="192.168.192.159:5556"
OUT_DIR="/mnt/e/Qin/ai/redroid_player/build_output/r0_8_qa/hud_fallback"
mkdir -p "$OUT_DIR"
TS=$(date +%Y%m%d_%H%M%S)

echo "===== R0-8 HUD fallback 三模式验证 [$TS] ====="

# 唤醒 HUD（点击视频区域中央）
wake_hud() {
    echo "唤醒 HUD..."
    adb -s $DEVICE shell input tap 540 540
    sleep 2
}

# 切换解码模式（通过 mpv 命令）
set_decode_mode() {
    local mode=$1
    echo "切换解码模式: $mode"
    # 通过 prefs 修改 decode_mode
    adb -s $DEVICE shell "am broadcast -a is.xyz.mpv.SET_DECODE_MODE --es mode $mode" 2>/dev/null || true
    # 也尝试直接 mpv 命令（如果支持）
    # adb -s $DEVICE shell "am start -n is.xyz.mpv/.MPVActivity --es hwdec $mode" 2>/dev/null || true
    sleep 3
}

# 采集 HUD 截图 + logcat hwdec-current
capture_hud() {
    local label=$1
    wake_hud
    adb -s $DEVICE exec-out screencap -p > "$OUT_DIR/${label}_${TS}.png"
    adb -s $DEVICE logcat -d -v time | grep -iE "hwdec-current|hwdec=|vaapi|mediacodec" | tail -20 > "$OUT_DIR/${label}_logcat_${TS}.txt"
    echo "截图: $OUT_DIR/${label}_${TS}.png"
    echo "logcat:"
    cat "$OUT_DIR/${label}_logcat_${TS}.txt"
    echo ""
}

# 验证三种模式
echo "----- 模式1: VAAPI_COPY -----"
set_decode_mode "vaapi-copy"
capture_hud "mode1_vaapi_copy"

echo "----- 模式2: SOFTWARE -----"
set_decode_mode "no"
capture_hud "mode2_software"

echo "----- 模式3: AUTO (x86_64 应自动选 vaapi-copy) -----"
set_decode_mode "auto"
capture_hud "mode3_auto"

echo "===== HUD fallback 验证完成 ====="
echo "结果目录: $OUT_DIR"
echo "请人工目视确认："
echo "  - mode1_vaapi_copy: HUD 显示 vaapi-copy，无 fallback 文案"
echo "  - mode2_software: HUD 显示 no，无 fallback 文案"
echo "  - mode3_auto: HUD 显示 vaapi-copy（x86_64 设备），无 fallback 文案"
