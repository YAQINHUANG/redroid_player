#!/system/bin/sh
APK="/data/app/~~QC24qdJK2eXxyVCQ7ZKdCA==/com.twitter.android-o1JrujPyX1WlkNsAhgFFTg==/base.apk"
LIBDIR="/data/app/~~QC24qdJK2eXxyVCQ7ZKdCA==/com.twitter.android-o1JrujPyX1WlkNsAhgFFTg==/lib/x86_64"

echo "=== APK所有lib/目录内容 ==="
unzip -l "$APK" 2>/dev/null | grep "lib/" | head -30
echo ""
echo "=== split_config.x86_64.apk 完整内容 ==="
SPLIT="/data/app/~~QC24qdJK2eXxyVCQ7ZKdCA==/com.twitter.android-o1JrujPyX1WlkNsAhgFFTg==/split_config.x86_64.apk"
unzip -l "$SPLIT" 2>/dev/null | head -20
echo ""
echo "=== 查找X APK中所有.dex文件 ==="
unzip -l "$APK" 2>/dev/null | grep -E "\.dex$|classes" | head -10
echo ""
echo "=== split_config.*.apk列表 ==="
ls -la /data/app/~~QC24qdJK2eXxyVCQ7ZKdCA==/com.twitter.android-o1JrujPyX1WlkNsAhgFFTg==/ 2>/dev/null
echo ""
echo "=== 实际加载的lib（X进程运行时） ==="
XPID=$(pidof com.twitter.android 2>/dev/null)
echo "X PID: $XPID"
if [ -n "$XPID" ]; then
    cat /proc/$XPID/maps 2>/dev/null | grep -E "\.so$" | head -30
else
    echo "X not running, will start and check"
    am start -W -n com.twitter.android/.StartActivity > /dev/null 2>&1
    sleep 5
    XPID=$(pidof com.twitter.android 2>/dev/null)
    echo "New X PID: $XPID"
    if [ -n "$XPID" ]; then
        cat /proc/$XPID/maps 2>/dev/null | grep -E "\.so$" | head -30
    fi
fi