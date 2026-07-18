#!/bin/bash
set -e
BSDIR=/mnt/e/Qin/ai/redroid_player/github/mpv-android/buildscripts
cd "$BSDIR"

# 加载 path.sh
. ./include/path.sh
echo "PWD=$PWD"
echo "DIR=$DIR"
echo "ANDROID_HOME=$ANDROID_HOME"

# 模拟 loadarch x86_64
ndk="$PWD/sdk/android-ndk-r29"
toolchain=$(echo "$ndk/toolchains/llvm/prebuilt/"*)
echo "toolchain=$toolchain"
export PATH="$toolchain/bin:$ndk:$PWD/sdk/bin:$PATH"

prefix_name=x86_64
prefix_dir="$PWD/prefix/$prefix_name"
echo "prefix_dir=$prefix_dir"
echo "prefix_dir/../../app = $prefix_dir/../../app"
ls -la "$prefix_dir/../../app/src/main/jni/main.cpp" 2>&1 || echo "NOT FOUND at 2 levels"
echo "prefix_dir/../../../app = $prefix_dir/../../../app"
ls -la "$prefix_dir/../../../app/src/main/jni/main.cpp" 2>&1 || echo "NOT FOUND at 3 levels"
