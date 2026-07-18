#!/system/bin/sh
echo "=== All props via getprop ==="
getprop ro.build.fingerprint
getprop ro.debuggable
getprop ro.build.tags
getprop ro.build.type
getprop ro.product.model
getprop ro.product.brand
getprop ro.boot.flash.locked
getprop ro.boot.verifiedbootstate
echo ""
echo "=== Check PIF module is enabled ==="
su -c "cat /data/adb/modules/playintegrityfix/disable 2>/dev/null; cat /data/adb/modules/playintegrityfix/remove 2>/dev/null; ls /data/adb/modules/playintegrityfix/"
echo ""
echo "=== Check if PIF post-fs-data ran (check log) ==="
su -c "logcat -d -b all | grep -i 'playintegrity\|PIF\|pif' | tail -30" 2>&1
echo ""
echo "=== Manually run PIF post-fs-data.sh ==="
su -c "sh /data/adb/modules/playintegrityfix/post-fs-data.sh" 2>&1
echo ""
echo "=== Props after manual run ==="
getprop ro.build.fingerprint
getprop ro.debuggable
getprop ro.build.tags
getprop ro.build.type
getprop ro.product.model
