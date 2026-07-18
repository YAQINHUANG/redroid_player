#!/system/bin/sh
echo "=== Check zygote64 (PID 627) maps for magisk/zygisk ==="
su -c "cat /proc/627/maps | grep -i 'magisk\|zygisk'" 2>&1 | head -20
echo ""
echo "=== Check magiskd mount info ==="
su -c "ls -la /sbin/.magisk/" 2>&1 | head -20
echo ""
echo "=== Check magisk tmpfs ==="
su -c "ls -la /sbin/.magisk/mirror/" 2>&1 | head -10
echo ""
echo "=== Check if zygisk module exists in magisk ==="
su -c "ls -la /data/adb/modules/playintegrityfix/zygisk/" 2>&1
echo ""
echo "=== Check zygisk settings ==="
su -c "cat /data/adb/magisk/config" 2>&1
echo ""
echo "=== Magisk version ==="
su -c "magisk -v" 2>&1
echo ""
echo "=== Check if /system/bin/app_process is magisk patched ==="
su -c "ls -la /system/bin/app_process*" 2>&1
echo ""
echo "=== Check init.environ.rc or prop for native bridge ==="
su -c "cat /proc/627/maps | grep -i 'native_bridge\|libnb\|ndk'" 2>&1 | head -10
