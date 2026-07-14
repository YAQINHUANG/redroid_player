#!/bin/bash
set -e
cd ~/build/mpv-android/buildscripts
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64

echo "=== meson-info dir contents ==="
MPVDIR=deps/mpv/_build_x86_64/meson-info
ls -la "$MPVDIR/" 2>/dev/null || echo "no meson-info dir"

echo ""
echo "=== check for intro-features.json in various locations ==="
find deps/mpv/_build_x86_64 -name "intro-features.json" 2>/dev/null
find ~/build/mpv-android -name "intro-features.json" 2>/dev/null | head -5

echo ""
echo "=== check meson-logs for vaapi ==="
if [ -f deps/mpv/_build_x86_64/meson-logs/meson-log.txt ]; then
    grep -i "vaapi\|libva\|vaapi-drm" deps/mpv/_build_x86_64/meson-logs/meson-log.txt | tail -20
else
    echo "no meson-log.txt"
fi

echo ""
echo "=== nm -D check (all symbols matching va) ==="
nm -D prefix/x86_64/lib/libmpv.so 2>/dev/null | grep -i "va" | head -20
echo "---"
echo "=== check if vaapi .o/.a was linked ==="
strings prefix/x86_64/lib/libmpv.so 2>/dev/null | grep -i "vaapi\|libva" | head -10

echo ""
echo "=== config.h HAVE_VAAPI ==="
grep -i "vaapi\|HAVE_VA" deps/mpv/_build_x86_64/config.h 2>/dev/null | head -10

echo ""
echo "=== MPVView.kt HWDECS constant ==="
grep -B2 -A2 "HWDECS" ../app/src/main/java/is/xyz/mpv/MPVView.kt | head -20

echo ""
echo "=== build.ninja vaapi files ==="
grep -i "vaapi\|hwdec_vaapi" deps/mpv/_build_x86_64/build.ninja 2>/dev/null | head -10
