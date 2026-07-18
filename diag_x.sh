#!/system/bin/sh
echo "=== Step1: 清空日志 ==="
logcat -c
logcat -b crash -c

echo ""
echo "=== Step2: 强制停止X ==="
am force-stop com.twitter.android
sleep 1

echo ""
echo "=== Step3: 实时logcat（捕获X启动） ==="
# 后台启动logcat
logcat -v threadtime > /data/local/tmp/x_logcat.txt &
LOGPID=$!
sleep 1

echo "=== Step4: 启动X ==="
am start -W -n com.twitter.android/.StartActivity
echo ""
echo "=== Step5: 等待15秒 ==="
sleep 15

echo ""
echo "=== Step6: X进程状态 ==="
ps -A | grep twitter

echo ""
echo "=== Step7: 停止logcat ==="
kill $LOGPID 2>/dev/null
sleep 1

echo ""
echo "=== Step8: crash日志（X相关） ==="
logcat -d -b crash | grep -iE "twitter|com\.twitter" | tail -100

echo ""
echo "=== Step9: AndroidRuntime/FATAL相关 ==="
logcat -d | grep -iE "AndroidRuntime|FATAL|tombstone" | grep -iv "bluetooth\|com\.android\.bluetooth" | tail -50

echo ""
echo "=== Step10: X进程所有E/F日志 ==="
logcat -d | grep -i "twitter" | grep -E "^[0-9].*[EF]/" | tail -60

echo ""
echo "=== Step11: X进程错误（去掉Permission denied噪声） ==="
logcat -d | grep -i "twitter" | grep -v "Permission denied" | grep -v "ResourceManager" | grep -v "Clash" | tail -100