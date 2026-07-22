#!/bin/bash -e

. ../../include/path.sh

build=_build$ndk_suffix

if [ "$1" == "build" ]; then
	true
elif [ "$1" == "clean" ]; then
	rm -rf $build
	exit 0
else
	exit 255
fi

unset CC CXX # meson wants these unset

# R0-8: VA-API 仅在 x86_64 启用（Intel GPU + Redroid /dev/dri/renderD128）。
# 其他 ABI 保持 disabled，避免 libmpv.so 含 VAAPI 符号引用但 prefix 无 libva.so 导致链接失败。
# meson DRM-decouple 补丁保留幂等执行（sed 无匹配时不报错）。
sed -i "s/ and features\['drm'\])/)/" "$prefix_dir/../../deps/mpv/meson.build"

if [[ "$ndk_triple" == "x86_64-linux-android" ]]; then
	VAAPI_OPTS="-Dvaapi=enabled -Dvaapi-drm=enabled"
	# patch_vaapi_drm.py 仅 x86_64 调用：让 mpv 在 Android EGL gpu VO 不提供 drm_params_v2 时
	# 主动打开 /dev/dri/renderD128（脚本幂等，重复执行无副作用）
	python3 "$prefix_dir/../../scripts/patch_vaapi_drm.py" \
		"$prefix_dir/../../deps/mpv/video/out/hwdec/hwdec_vaapi.c"
else
	VAAPI_OPTS="-Dvaapi=disabled -Dvaapi-drm=disabled"
fi

meson setup $build --cross-file "$prefix_dir"/crossfile.txt \
	--default-library shared \
	-Diconv=disabled -Dlua=enabled $VAAPI_OPTS \
	-Dlibmpv=true -Dcplayer=false \
	-Dmanpage-build=disabled

ninja -C $build -j$cores
if [ -f $build/libmpv.a ]; then
	echo >&2 "Meson fucked up, forcing rebuild."
	$0 clean
	exec $0 build
fi
DESTDIR="$prefix_dir" ninja -C $build install
