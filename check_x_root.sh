#!/system/bin/sh
su -c "
echo '=== X PID ==='
PID=\$(pidof com.twitter.android)
echo \"PID: \$PID\"
if [ -n \"\$PID\" ]; then
  echo '=== X process maps for zygisk/magisk ==='
  cat /proc/\$PID/maps | grep -i 'zygisk\|magisk\|pif\|playintegrity' 2>&1 | head -20
  echo ''
  echo '=== Check system props (resetprop should have modified) ==='
  resetprop ro.build.fingerprint
  resetprop ro.debuggable
  resetprop ro.build.tags
  resetprop ro.product.model
  echo ''
  echo '=== Check if PIF dex is loaded ==='
  cat /proc/\$PID/maps | grep -i 'classes\|dex' 2>&1 | head -10
fi
"
