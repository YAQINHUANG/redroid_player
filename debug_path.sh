#!/bin/bash
set -e
cd /mnt/e/Qin/ai/redroid_player/github/mpv-android/buildscripts

# 模拟 buildall.sh 一开始的执行
. ./include/depinfo.sh

# loadndk (从 buildall.sh)
unset ANDROID_NDK_ROOT
v_ndk=r29
ndk="$PWD/sdk/android-ndk-${v_ndk}"
toolchain=$(echo "$ndk/toolchains/llvm/prebuilt/"*)
export PATH="$toolchain/bin:$ndk:$PWD/sdk/bin:$PATH"

# loadarch x86_64
unset CC CXX CPATH LIBRARY_PATH C_INCLUDE_PATH CPLUS_INCLUDE_PATH
unset CFLAGS CXXFLAGS CPPFLAGS LDFLAGS
unset PKG_CONFIG_PATH
apilvl=23
ndk_triple=x86_64-linux-android
cc_triple=${ndk_triple}${apilvl}
prefix_name=x86_64
ndk_suffix=_$prefix_name
prefix_dir="$PWD/prefix/$prefix_name"
export CC=$cc_triple-clang
export CXX=$cc_triple-clang++

echo "=== Before pushd deps/mpv ==="
echo "PWD=$PWD"
echo "prefix_dir=$prefix_dir"

# 模拟 pushd deps/mpv
pushd deps/mpv >/dev/null
echo "=== After pushd deps/mpv ==="
echo "PWD=$PWD"
echo "prefix_dir=$prefix_dir"
echo "prefix_dir resolved: $(cd $prefix_dir && pwd)"
echo "prefix_dir/../../app resolved: $(cd $prefix_dir/../../app 2>&1 && pwd || echo 'NOT FOUND')"
echo "prefix_dir/../../../app resolved: $(cd $prefix_dir/../../../app 2>&1 && pwd || echo 'NOT FOUND')"

# 模拟 mpv.sh source path.sh
. ../../include/path.sh
echo "=== After source path.sh from mpv.sh ==="
echo "DIR=$DIR"
echo "ANDROID_HOME=$ANDROID_HOME"
popd >/dev/null
