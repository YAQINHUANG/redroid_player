#!/system/bin/sh
echo "=== Check zygote64 (PID 627) maps for libzygisk ==="
su -c "cat /proc/627/maps | grep -i zygisk" 2>&1
echo ""
echo "=== Check if libzygisk.so exists on filesystem ==="
su -c "ls -la /system/lib64/libzygisk.so /system/lib/libzygisk.so /system/lib64/libzygisk-ld.so" 2>&1
echo ""
echo "=== Check zygote64 LD_PRELOAD or env ==="
su -c "cat /proc/627/environ | tr '\0' '\n' | grep -i 'zygisk\|magisk\|preload'" 2>&1
echo ""
echo "=== Check app_process64 size and magic ==="
su -c "ls -la /system/bin/app_process64" 2>&1
su -c "xxd /system/bin/app_process64 | head -5" 2>&1
echo ""
echo "=== Check if zygisk needs to be triggered via magisk command ==="
su -c "magisk --zygote-restart" 2>&1
echo ""
echo "=== Wait 3 sec after zygote restart ==="
sleep 3
echo ""
echo "=== Check new zygote64 PID ==="
ps -ef | grep zygote64 | grep -v grep
echo ""
NEWPID=$(su -c "pidof zygote64" | awk '{print $1}')
echo "New zygote64 PID: $NEWPID"
if [ -n "$NEWPID" ]; then
  echo "=== Check new zygote maps for zygisk ==="
  su -c "cat /proc/$NEWPID/maps | grep -i zygisk" 2>&1
fi
