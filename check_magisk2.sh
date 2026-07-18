#!/system/bin/sh
echo "=== .disable_magisk file ==="
su -c "ls -la /data/adb/.disable_magisk; cat /data/adb/.disable_magisk" 2>&1
echo ""
echo "=== Check magiskd processes details ==="
su -c "ps -ef | grep magiskd" 2>&1
echo ""
echo "=== Check zygote mount namespace ==="
su -c "cat /proc/627/mountinfo | grep -i magisk" 2>&1 | head -20
echo ""
echo "=== Check if Zygisk is supposed to be loaded (check zygisk binary) ==="
su -c "find /data/adb -name '*zygisk*' -type f" 2>&1
echo ""
echo "=== Check Magisk app installed? ==="
pm list packages | grep -i magisk
echo ""
echo "=== Check magisk service.sh ==="
su -c "cat /data/adb/magisk/service.sh" 2>&1
echo ""
echo "=== Check post-fs-data.sh ==="
su -c "cat /data/adb/magisk/post-fs-data.sh" 2>&1
echo ""
echo "=== Check module service scripts ==="
su -c "cat /data/adb/modules/playintegrityfix/service.sh" 2>&1
echo ""
echo "=== Check module post-fs-data scripts ==="
su -c "cat /data/adb/modules/playintegrityfix/post-fs-data.sh" 2>&1
