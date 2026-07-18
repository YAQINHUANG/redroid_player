#!/system/bin/sh
# Check if Zygisk/PlayIntegrityFix is injected into X process
PID=$(pidof com.twitter.android)
echo "X PID: $PID"
if [ -n "$PID" ]; then
  echo "=== Zygisk modules loaded in X process ==="
  su -c "cat /proc/$PID/maps | grep -i 'zygisk\|playintegrity\|pif'" 2>&1
  echo "=== Native bridge ==="
  getprop ro.dalvik.vm.native.bridge
  echo "=== Check if PIF spoofs props for X ==="
  su -c "cat /proc/$PID/maps | grep -i 'magisk\|zygisk'" 2>&1 | head -20
fi
