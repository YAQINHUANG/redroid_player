#!/bin/bash -e

BUILD="./buildscripts"

. $BUILD/include/path.sh
. $BUILD/include/depinfo.sh # for $v_sdk_build_tools

if [ "$1" == "build" ]; then
	true
elif [ "$1" == "clean" ]; then
	rm -rf {app,.}/build app/src/main/{libs,obj}
	exit 0
else
	exit 255
fi

[ -n "$ANDROID_SIGNING_KEY" ] && BUNDLE=1

nativeprefix () {
	if [ -f $BUILD/prefix/$1/lib/libmpv.so ]; then
		echo "$(realpath "$BUILD/prefix/$1")"
	else
		echo >&2 "Warning: libmpv.so not found in native prefix for $1, support will be omitted"
	fi
}

prefix32=$(nativeprefix "armv7l")
prefix64=$(nativeprefix "arm64")
prefix_x64=$(nativeprefix "x86_64")
prefix_x86=$(nativeprefix "x86")

if [[ -z "$prefix32" && -z "$prefix64" && -z "$prefix_x64" && -z "$prefix_x86" ]]; then
	echo >&2 "Error: no mpv library detected."
	exit 1
fi

### Native parts
# R0-8: patch_main_cpp.py 在所有 ABI 调用（幂等）：注入 setup_libva_env()，
# 通过 dladdr 定位 native lib 路径并 setenv LIBVA_DRIVERS_PATH/LIBVA_DRIVER_NAME=iHD。
# 非 x86_64 设备即使调用也无副作用（libva 找不到 iHD 驱动时返回错误，mpv 走 hwdec 回退链）。
python3 ./buildscripts/scripts/patch_main_cpp.py app/src/main/jni/main.cpp
PREFIX32="$prefix32" PREFIX64="$prefix64" PREFIX_X64="$prefix_x64" PREFIX_X86="$prefix_x86" \
ndk-build -C app/src/main -j$cores

# R0-8: iHD_drv_video.so 是 libva 运行时 dlopen 的驱动，不放入 libplayer.so 的 DT_NEEDED
# （避免驱动异常时 app 崩溃）。ndk-build 不会打包它（Android.mk 无 PREBUILT 块），
# 这里手动复制到 libs/x86_64/，保持原文件名供 libva 通过 LIBVA_DRIVER_NAME=iHD 加载。
if [ -n "$prefix_x64" ] && [ -f "$prefix_x64/lib/iHD_drv_video.so" ]; then
	mkdir -p app/src/main/libs/x86_64
	cp -f "$prefix_x64/lib/iHD_drv_video.so" app/src/main/libs/x86_64/iHD_drv_video.so
	echo "R0-8: copied iHD_drv_video.so to libs/x86_64/ (libva dlopen target)"
else
	echo >&2 "WARNING: iHD_drv_video.so not found in prefix/x86_64/lib/, VAAPI driver will be missing"
fi

### Java parts
targets=(assembleDebug)
if [ -z "$DONT_BUILD_RELEASE" ]; then
	targets+=(assembleRelease)
	[ -n "$BUNDLE" ] && targets+=(bundleRelease)
fi
./gradlew "${targets[@]}"

### Signing
if [ -n "$ANDROID_SIGNING_KEY" ]; then
	cd "app/build/outputs/apk"
	apksigner=${ANDROID_HOME}/build-tools/${v_sdk_build_tools}/apksigner
	for v in default api29; do
		pushd $v
		# sign only the universal debug APK
		"$apksigner" sign --ks "${ANDROID_SIGNING_KEY}" \
			--in debug/app-$v-universal-debug.apk --out debug/app-$v-universal-debug-signed.apk
		# but all of the release APKs
		for apk in release/*-unsigned.apk; do
			"$apksigner" sign --ks "${ANDROID_SIGNING_KEY}" \
				--in $apk --out ${apk/-unsigned/-signed}
		done
		popd
	done
	# and the bundle
	cd ../bundle
	if [ -n "$BUNDLE" ]; then
		if [ -z "$ANDROID_SIGNING_ALIAS" ]; then
			echo >&2 "Error: ANDROID_SIGNING_ALIAS must be set to use jarsigner"
			exit 1
		fi
		pushd defaultRelease
		jarsigner -keystore "${ANDROID_SIGNING_KEY}" -signedjar \
			app-default-release-signed.aab app-default-release.aab \
			"${ANDROID_SIGNING_ALIAS}"
		popd
	fi
fi
