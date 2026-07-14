#!/bin/bash
cd ~/build/mpv-android/buildscripts
echo "=== config.h egl/dmabuf/vaapi ==="
grep -E "HAVE_DMABUF|HAVE_EGL|HAVE_VAAPI" deps/mpv/_build_x86_64/config.h

echo ""
echo "=== meson-log egl status ==="
grep -E "egl|dmabuf" deps/mpv/_build_x86_64/meson-logs/meson-log.txt | grep -i "enabled\|disabled\|Dependency\|feature" | head -20

echo ""
echo "=== libmpv.so size and timestamp ==="
ls -la /home/huang/build/mpv-android/buildscripts/prefix/x86_64/lib/libmpv.so

echo ""
echo "=== nm -D vaapi symbols in libmpv ==="
nm -D /home/huang/build/mpv-android/buildscripts/prefix/x86_64/lib/libmpv.so 2>/dev/null | grep -i vaapi | head -5 || echo "no exported vaapi symbols (expected - internal)")
