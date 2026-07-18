#!/bin/bash -e

. "$(dirname "$0")/../include/path.sh"

# Absolute locations so this script works regardless of CWD it is invoked from.
SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
build="$SCRIPT_DIR/../deps/mpv/_build$ndk_suffix"

if [ "$1" == "build" ]; then
	true
elif [ "$1" == "clean" ]; then
	rm -rf "$build"
	exit 0
else
	exit 255
fi

unset CC CXX # meson wants these unset

# Patch mpv meson: on Android/bionic, features['drm'] requires libdisplay-info + a VT
# header (both absent). We only need VA-API decode (vaapi-copy) which uses libva-drm's
# vaGetDisplayDRM at runtime; decouple vaapi-drm from the full DRM VO so it can enable.
sed -i "s/ and features\['drm'\])/)/" "$prefix_dir/../../deps/mpv/meson.build"

# Patch mpv hwdec_vaapi.c: on Android the gpu (EGL) VO does not provide a
# drm_params_v2 render fd, so make the VA-API DRM backend open /dev/dri/renderD128 itself.
python3 "$SCRIPT_DIR/patch_vaapi_drm.py" "$prefix_dir/../../deps/mpv/video/out/hwdec/hwdec_vaapi.c"

# Patch mpv-android main.cpp to inject LIBVA_DRIVERS_PATH / LIBVA_DRIVER_NAME so
# libva can find the bundled iHD driver regardless of the randomized install path.
python3 "$SCRIPT_DIR/patch_main_cpp.py" "$prefix_dir/../../../app/src/main/jni/main.cpp"

# meson needs to run from the mpv source tree.
cd "$SCRIPT_DIR/../deps/mpv"

meson setup "$build" --cross-file "$prefix_dir"/crossfile.txt \
	--default-library shared \
	-Diconv=disabled -Dlua=enabled -Dvaapi=enabled -Dvaapi-drm=enabled \
	-Dlibmpv=true -Dcplayer=false \
	-Dmanpage-build=disabled

ninja -C "$build" -j$cores
if [ -f "$build/libmpv.a" ]; then
	echo >&2 "Meson fucked up, forcing rebuild."
	$0 clean
	exec $0 build
fi
DESTDIR="$prefix_dir" ninja -C "$build" install
