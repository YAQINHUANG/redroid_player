#!/bin/bash -e
# VA-API fix rebuild driver.
# - libmpv (mpv.sh) must run with CWD = buildscripts  (it sources ../../include/path.sh)
# - app   (mpv-android.sh) must run with CWD = repo root (it sources ./buildscripts/include/path.sh)
# - loadndk/loadarch/setup_prefix are defined in buildall.sh (extracted into vaapi_env.sh)
B=~/build/mpv-android/buildscripts
R=~/build/mpv-android

cd "$B"
. "$B/vaapi_env.sh"
loadndk
loadarch x86_64
setup_prefix
echo "=== prefix_dir=$prefix_dir ==="

if [ ! -d deps/mpv ]; then
  echo "=== cloning mpv source into deps/mpv ==="
  git clone https://github.com/mpv-player/mpv deps/mpv
fi

echo "=== clean prior mpv build (force patched hwdec_vaapi.c to recompile) ==="
bash scripts/mpv.sh clean || true

echo "=== building libmpv: mpv.sh applies hwdec_vaapi.c + main.cpp patches then builds ==="
bash scripts/mpv.sh build

echo "=== verify hwdec patch compiled into libmpv.so ==="
LIB="$prefix_dir/lib/libmpv.so"
if nm -D "$LIB" 2>/dev/null | grep -qi mpv_android_open_render_node; then
  echo "OK: mpv_android_open_render_node present in libmpv.so (dynamic symbols)"
elif nm "$LIB" 2>/dev/null | grep -qi mpv_android_open_render_node; then
  echo "OK: mpv_android_open_render_node present in libmpv.so (static symbols)"
else
  echo "WARN: mpv_android_open_render_node NOT found in libmpv.so"
fi

echo "=== building app from repo root (mpv-android.sh compiles patched main.cpp) ==="
cd "$R"
DONT_BUILD_RELEASE=1 bash buildscripts/scripts/mpv-android.sh build

echo "=== locate APK ==="
APK=$(ls -t app/build/outputs/apk/*/debug/*.apk 2>/dev/null | head -1)
echo "APK=$APK"
ls -lh "$APK"
cp -f "$APK" /mnt/e/Qin/ai/redroid_player/build_output/mpv-android-x86_64-debug.apk

echo "=== verify VA-API driver libs bundled in APK ==="
unzip -l /mnt/e/Qin/ai/redroid_player/build_output/mpv-android-x86_64-debug.apk | grep -E "libva|libdrm|iHD|libmpv" | head

echo "=== DONE ==="
