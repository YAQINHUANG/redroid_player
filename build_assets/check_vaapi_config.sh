#!/bin/bash
set -e
cd ~/build/mpv-android/buildscripts

echo "=== JAVA_HOME ==="
echo "JAVA_HOME=$JAVA_HOME"
if [ -z "$JAVA_HOME" ]; then
    export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64
    echo "set JAVA_HOME=$JAVA_HOME"
fi

echo ""
echo "=== jniLibs symlink ==="
ls -la ../app/src/main/jniLibs 2>/dev/null || echo "NO jniLibs symlink"

echo ""
echo "=== mpv.sh vaapi flags ==="
grep -i vaapi scripts/mpv.sh || echo "NO VAAPI IN MPV.SH"

echo ""
echo "=== mpv.sh drm gate patch (sed) ==="
grep -E "vaapi-drm.*require|features\['drm'\]" scripts/mpv.sh || echo "NO DRM GATE PATCH FOUND (may be already applied to meson.build directly)"

echo ""
echo "=== ffmpeg.sh vaapi flags ==="
grep -i vaapi scripts/ffmpeg.sh || echo "NO VAAPI IN FFMPEG.SH"

echo ""
echo "=== Android.mk VA-API libs ==="
grep -E "libva|libdrm|iHD_drv|igdgmm" ../app/src/main/jni/Android.mk | head -20

echo ""
echo "=== main.cpp LIBVA env ==="
grep -E "LIBVA_DRIVER|LIBVA_DRIVERS_PATH" ../app/src/main/jni/main.cpp

echo ""
echo "=== MPVView.kt hwdec order ==="
grep -i "hwdec\|vaapi\|HWDECS" ../app/src/main/java/is/xyz/mpv/MPVView.kt | head -10

echo ""
echo "=== build.gradle useLegacyPackaging ==="
grep "useLegacyPackaging" ../app/build.gradle || echo "NO useLegacyPackaging (need check)"

echo ""
echo "=== meson-info vaapi feature ==="
MPVDIR=~/build/mpv-android/buildscripts/deps/mpv/_build_x86_64
if [ -d "$MPVDIR" ]; then
    echo "mpv build dir exists at $MPVDIR"
    if [ -f "$MPVDIR/meson-info/intro-features.json" ]; then
        python3 -c "
import json
with open('$MPVDIR/meson-info/intro-features.json') as f:
    d = json.load(f)
for k,v in sorted(d.items()):
    kl = k.lower()
    if 'va' in kl or 'drm' in kl or 'egl' in kl or k == 'android' or 'gbm' in kl:
        val = v.get('enabled', v.get('value', '?'))
        print(f'  {k}: {val}')
"
    else
        echo "NO intro-features.json in $MPVDIR"
        ls "$MPVDIR/" 2>/dev/null | head -10
    fi
else
    echo "NO mpv build dir at $MPVDIR"
    find ~/build/mpv-android -name "_build_x86_64" -type d 2>/dev/null | head -5
fi

echo ""
echo "=== existing APKs ==="
ls -lh ../app/build/outputs/apk/default/debug/*.apk 2>/dev/null || echo "NO default/debug APK"
ls -lh ../app/build/outputs/apk/api29/debug/*.apk 2>/dev/null || echo "NO api29/debug APK"
ls -lh ../app/build/outputs/apk/debug/*/*.apk 2>/dev/null || echo "NO debug/* APK"

echo ""
echo "=== prefix libs (vaapi/drm) ==="
ls -lh prefix/x86_64/lib/libva* prefix/x86_64/lib/libdrm* prefix/x86_64/lib/libdrm_intel* 2>/dev/null || echo "VAAPI LIBS MISSING from prefix"
ls -lh prefix/x86_64/lib/iHD_drv_video.so prefix/x86_64/lib/libigdgmm.so 2>/dev/null || echo "iHD/igdgmm MISSING from prefix (should be in libs/x86_64 via Android.mk)"

echo ""
echo "=== libmpv.so size ==="
ls -lh prefix/x86_64/lib/libmpv.so 2>/dev/null

echo ""
echo "=== libmpv.so vaapi symbols (nm check) ==="
nm -D prefix/x86_64/lib/libmpv.so 2>/dev/null | grep -i vaapi | head -5 || echo "NO vaapi symbols in libmpv.so"
