#!/system/bin/sh
echo "=== Check Magisk boot scripts ==="
su -c "ls -la /data/adb/" 2>&1
echo ""
echo "=== Check post-fs-data.d ==="
su -c "ls -la /data/adb/post-fs-data.d/" 2>&1
echo ""
echo "=== Check service.d ==="
su -c "ls -la /data/adb/service.d/" 2>&1
echo ""
echo "=== Check Magisk startup in init ==="
su -c "ls -la /system/etc/init/magisk* /system/etc/init/*magisk*" 2>&1
echo ""
echo "=== Check magisk.rc ==="
su -c "find /system /vendor -name '*magisk*' -type f 2>/dev/null" 2>&1
echo ""
echo "=== Check if magisk is in PATH ==="
which magisk
su -c "which magisk"
echo ""
echo "=== Check /sbin/ ==="
su -c "ls -la /sbin/" 2>&1 | head -20
echo ""
echo "=== Check magisk binary ==="
su -c "ls -la /system/bin/magisk /system/bin/su" 2>&1
echo ""
echo "=== Check resetprop ==="
su -c "resetprop ro.dalvik.vm.native.bridge" 2>&1
echo ""
echo "=== Check zygisk config ==="
su -c "ls -la /data/adb/magisk/zygisk/" 2>&1
echo ""
echo "=== Check chromeos folder (redroid ChromeOS variant) ==="
su -c "ls -la /data/adb/magisk/chromeos/" 2>&1
echo ""
echo "=== Check boot_patch.sh ==="
su -c "head -80 /data/adb/magisk/boot_patch.sh" 2>&1
