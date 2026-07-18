#!/system/bin/sh
echo "=== Force stop X ==="
am force-stop com.twitter.android
sleep 2
echo "=== Start X ==="
am start -n com.twitter.android/.StartActivity
sleep 10
echo "=== X PID ==="
PID=$(pidof com.twitter.android)
echo "PID: $PID"
if [ -n "$PID" ]; then
  echo "=== Check X process maps for zygisk/magisk ==="
  cat /proc/$PID/maps | grep -i 'zygisk\|magisk\|libzygisk' 2>&1
  echo ""
  echo "=== Check X process for PIF classes.dex ==="
  cat /proc/$PID/maps | grep -i 'playintegrity\|pif\|classes' 2>&1 | head -10
  echo ""
  echo "=== Check current props in X process context ==="
  echo "ro.build.fingerprint: $(getprop ro.build.fingerprint)"
  echo "ro.debuggable: $(getprop ro.debuggable)"
  echo "ro.build.tags: $(getprop ro.build.tags)"
  echo "ro.product.model: $(getprop ro.product.model)"
fi
