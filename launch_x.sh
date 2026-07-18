#!/system/bin/sh
echo "=== 启动X并捕获崩溃 ==="
logcat -c
am force-stop com.twitter.android
sleep 2
am start -W -n com.twitter.android/.StartActivity &
SPID=$!
sleep 10
echo ""
echo "=== X进程状态 ==="
ps -A | grep twitter
echo ""
echo "=== X crash log ==="
logcat -d -b crash | tail -100
echo ""
echo "=== X相关日志 ==="
logcat -d | grep -iE "twitter|com\.twitter" | grep -v "bluetooth" | tail -100
echo ""
echo "=== AndroidRuntime错误 ==="
logcat -d | grep -iE "AndroidRuntime|FATAL EXCEPTION" | tail -30