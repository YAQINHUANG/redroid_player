#!/system/bin/sh
XAPKDIR="/data/app/~~QC24qdJK2eXxyVCQ7ZKdCA==/com.twitter.android-o1JrujPyX1WlkNsAhgFFTg=="
SPLIT="$XAPKDIR/split_config.x86_64.apk"
NATIVEDIR="$XAPKDIR/lib/x86_64"

echo "=== 强制停止X ==="
am force-stop com.twitter.android

echo ""
echo "=== 复制libjnidispatch.so到nativeLibDir ==="
ls -la "$NATIVEDIR/"
cp /data/local/tmp/libjnidispatch.so "$NATIVEDIR/libjnidispatch.so"
chmod 755 "$NATIVEDIR/libjnidispatch.so"
chown system:system "$NATIVEDIR/libjnidispatch.so"
ls -la "$NATIVEDIR/"

echo ""
echo "=== 文件架构验证 ==="
file "$NATIVEDIR/libjnidispatch.so"

echo ""
echo "=== 启动X测试 ==="
logcat -c
am start -W -n com.twitter.android/.StartActivity
sleep 8

echo ""
echo "=== X进程状态 ==="
ps -A | grep twitter

echo ""
echo "=== AndroidRuntime错误 ==="
logcat -d | grep -iE "AndroidRuntime|FATAL EXCEPTION" | grep -v bluetooth | tail -30

echo ""
echo "=== X加载的so ==="
XPID=$(pidof com.twitter.android)
echo "X PID: $XPID"
if [ -n "$XPID" ]; then
    cat /proc/$XPID/maps | grep jnidispatch
fi

echo ""
echo "=== 是否还有JNA错误 ==="
logcat -d | grep -iE "jna|jnidispatch" | tail -10