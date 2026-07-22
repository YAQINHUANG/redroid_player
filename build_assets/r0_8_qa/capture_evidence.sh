#!/bin/bash
# R0-8 内环⑦ 真机验收 - 三证据采集
# 需先手动启动 4K HEVC HDR10 REMUX 媒体播放后再运行本脚本
# 证据1: logcat 出现 "Using hardware decoding (vaapi-copy)" 或 "[vd:v] Trying hardware decoding via hevc-vaapi-copy"
# 证据2: 稳定帧 - 截图可见正常画面（无花屏/绿屏/黑屏）
# 证据3: GPU 频率 ≥700MHz（fnOS SSH 不可得时的替代方案）
set -e

DEVICE="192.168.192.159:5556"
OUT_DIR="/mnt/e/Qin/ai/redroid_player/build_output/r0_8_qa/three_evidence"
mkdir -p "$OUT_DIR"
TS=$(date +%Y%m%d_%H%M%S)

echo "===== R0-8 三证据采集 [$TS] ====="

echo "----- 证据1: logcat VAAPI 启用证据（10 秒采样）-----"
# 清缓冲后采 10 秒
adb -s $DEVICE logcat -c
echo "已清缓冲，等待 10 秒采集 mpv/vaapi 日志..."
sleep 10
adb -s $DEVICE logcat -d -v time | grep -iE "vaapi|hwdec|libva|iHD" > "$OUT_DIR/evidence1_logcat_${TS}.txt"
echo "采集完成，关键行："
grep -iE "Using hardware decoding|Trying hardware decoding|hwdec-current|vaapi-copy" "$OUT_DIR/evidence1_logcat_${TS}.txt" | head -20
echo "完整日志: $OUT_DIR/evidence1_logcat_${TS}.txt"

# 判定
if grep -qE "Using hardware decoding \(vaapi-copy\)|Trying hardware decoding via hevc-vaapi-copy|hwdec-current.*vaapi" "$OUT_DIR/evidence1_logcat_${TS}.txt"; then
    echo "PASS: 证据1 VAAPI 硬解已启用"
    E1=PASS
else
    echo "FAIL: 证据1 未检测到 VAAPI 启用"
    E1=FAIL
fi

echo ""
echo "----- 证据2: 稳定帧截图 -----"
adb -s $DEVICE exec-out screencap -p > "$OUT_DIR/evidence2_screen_${TS}.png"
ls -lh "$OUT_DIR/evidence2_screen_${TS}.png"
echo "截图保存: $OUT_DIR/evidence2_screen_${TS}.png（需人工目视确认无花屏/绿屏/黑屏）"
E2="PENDING_MANUAL"

echo ""
echo "----- 证据3: GPU 频率 -----"
# 多次采样取最大值
MAX_FREQ=0
for i in 1 2 3 4 5; do
    FREQ=$(adb -s $DEVICE shell cat /sys/class/drm/card0/gt_cur_freq_mhz 2>/dev/null | tr -d '\r\n ')
    if [[ -n "$FREQ" && "$FREQ" =~ ^[0-9]+$ ]]; then
        echo "采样 $i: ${FREQ} MHz"
        if [[ "$FREQ" -gt "$MAX_FREQ" ]]; then
            MAX_FREQ=$FREQ
        fi
    else
        echo "采样 $i: 读取失败（$FREQ）"
    fi
    sleep 1
done
echo "最大 GPU 频率: ${MAX_FREQ} MHz"
if [[ "$MAX_FREQ" -ge 700 ]]; then
    echo "PASS: 证据3 GPU 频率 ${MAX_FREQ}MHz ≥ 700MHz"
    E3=PASS
else
    echo "WARN: 证据3 GPU 频率 ${MAX_FREQ}MHz < 700MHz（可能空闲态，需播放时再采）"
    E3=WARN
fi

# 顺便采集 CPU 占用对比
echo ""
echo "----- 附加: CPU 占用 -----"
adb -s $DEVICE shell "top -n 1 -b | grep -E 'is.xyz.mpv|PID'" | head -20 > "$OUT_DIR/cpu_usage_${TS}.txt"
cat "$OUT_DIR/cpu_usage_${TS}.txt"

echo ""
echo "===== 三证据汇总 ====="
echo "证据1 (logcat VAAPI): $E1"
echo "证据2 (稳定帧截图): $E2"
echo "证据3 (GPU 频率): $E3"
echo "结果目录: $OUT_DIR"
