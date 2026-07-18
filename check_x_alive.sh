#!/system/bin/sh
echo "=== X进程崩溃检查 ==="
XPID=$(pidof com.twitter.android)
if [ -n "$XPID" ]; then
    echo "X运行中 PID: $XPID  ELAPSED: $(ps -o etime= -p $XPID)"
else
    echo "X 已崩溃"
fi

echo ""
echo "=== 最近X相关日志（JNA/崩溃） ==="
logcat -d -t 200 | grep -iE "twitter|jna|UnsatisfiedLink|fatal" | grep -v "Permission denied" | grep -v "bluetooth" | tail -40