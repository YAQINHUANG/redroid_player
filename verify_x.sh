#!/system/bin/sh
XPID=$(pidof com.twitter.android 2>/dev/null)
echo "X PID: $XPID"
if [ -n "$XPID" ]; then
    echo ""
    echo "=== X加载的jnidispatch ==="
    cat /proc/$XPID/maps | grep -i jnidispatch
    echo ""
    echo "=== X加载的所有.so（关键库） ==="
    cat /proc/$XPID/maps | grep -E "\.so$" | grep -vE "libart|libc\.|libdl|libm\.|libutils|libc\+\+|libsystem|libvnd" | head -20
    echo ""
    echo "=== X进程状态（运行多少秒） ==="
    ps -o pid,etime,comm -p $XPID
    echo ""
    echo "=== X当前活动 ==="
    dumpsys activity activities | grep -E "twitter|XLiteActivity" | head -5
fi