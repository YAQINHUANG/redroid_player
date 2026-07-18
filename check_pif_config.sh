#!/system/bin/sh
echo "=== pif.prop content ==="
su -c "cat /data/adb/modules/playintegrityfix/pif.prop"
echo ""
echo "=== Check how PIF uses pif.prop ==="
su -c "cat /data/adb/modules/playintegrityfix/post-fs-data.sh"
