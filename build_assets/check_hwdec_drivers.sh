#!/bin/bash
cd ~/build/mpv-android/buildscripts/deps/mpv

echo "=== hwdec driver registrations ==="
grep -rn "ra_hwdec_driver\|ra_hwdec.*=" video/out/hwdec/ --include="*.c" | grep -i "vaapi\|copy" | head -10

echo ""
echo "=== Look for vaapi_copy in hwdec source ==="
grep -n "vaapi_copy\|copy.*vaapi\|\.name.*copy\|\.copying" video/out/hwdec/hwdec_vaapi.c | head -10

echo ""
echo "=== hwdec driver array (where all drivers registered) ==="
grep -rn -A3 "ra_hwdec_driver.*\[\]" **/hwdec.c 2>/dev/null | head -20
grep -rn "&ra_hwdec_vaapi\|&ra_hwdec" video/ --include="*.c" | head -10

echo ""
echo "=== hwdec.c content ==="
cat video/out/hwdec.c 2>/dev/null | head -50
ls video/out/hwdec.c 2>/dev/null && echo "exists" || echo "not found"
find video/out -name "hwdec.c" 2>/dev/null