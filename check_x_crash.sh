#!/system/bin/sh
echo "=== X/Twitter 崩溃日志 ==="
logcat -d -b crash | grep -iE "twitter|x.com.android" | tail -100
echo ""
echo "=== X/Twitter 进程死亡日志 ==="
logcat -d | grep -iE "twitter|x.com.android" | grep -iE "die|crash|kill|signal|fatal|abort" | tail -50
echo ""
echo "=== AndroidRuntime错误（X相关） ==="
logcat -d | grep -iE "androidruntime" | grep -i twitter | tail -50
echo ""
echo "=== 最近X启动日志 ==="
logcat -d -t 500 | grep -iE "twitter|x.com" | tail -80