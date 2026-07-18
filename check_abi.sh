#!/system/bin/sh
echo "=== Device ABI ==="
getprop ro.product.cpu.abi
getprop ro.product.cpu.abilist
echo ""
echo "=== PIF zygisk libs ==="
su -c "ls -la /data/adb/modules/playintegrityfix/zygisk/"
echo ""
echo "=== Check if Zygisk loaded into GMS process ==="
GMSPID=$(pidof com.google.android.gms)
echo "GMS PID: $GMSPID"
if [ -n "$GMSPID" ]; then
  su -c "cat /proc/$GMSPID/maps | grep -i 'zygisk\|magisk\|pif\|playintegrity'" 2>&1 | head -20
fi
echo ""
echo "=== Check Zygisk modules loaded in zygote64 ==="
su -c "cat /proc/627/maps | grep -i '\.so' | grep zygisk" 2>&1
echo ""
echo "=== Check loaded zygisk modules (from magisk tmpfs) ==="
su -c "ls -la /sbin/.magisk/zygisk/" 2>&1
