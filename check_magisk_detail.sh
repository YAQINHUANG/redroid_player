#!/system/bin/sh
echo "=== Magisk logs (zygisk related) ==="
su -c "cat /cache/magisk.log | grep -i 'zygisk\|zygote\|inject\|deny'" 2>&1 | tail -50
echo ""
echo "=== Check zygote processes ==="
ps -ef | grep zygote
echo ""
echo "=== Check magisk daemon ==="
su -c "ps -ef | grep magisk" 2>&1
echo ""
echo "=== Check libnb.so ==="
su -c "ls -la /system/lib64/libnb.so /system/lib/libnb.so" 2>&1
echo ""
echo "=== Check if zygisk is loaded in zygote ==="
ZYPID=$(pidof zygote64)
echo "Zygote64 PID: $ZYPID"
if [ -n "$ZYPID" ]; then
  su -c "cat /proc/$ZYPID/maps | grep -i 'magisk\|zygisk\|libnb'" 2>&1 | head -20
fi
