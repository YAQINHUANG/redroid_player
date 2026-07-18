#!/bin/bash
set -e

JNI_DIR=~/build/mpv-android/app/src/main/jni

echo "=== 修正头文件目录结构 ==="
rm -rf "$JNI_DIR/smb2/include"
mkdir -p "$JNI_DIR/smb2/include/smb2"
cp ~/build/libsmb2/output/include/smb2/* "$JNI_DIR/smb2/include/smb2/"
ls -la "$JNI_DIR/smb2/include/smb2/"
# 改回smb_stream.cpp的include路径
sed -i 's|#include <smb2.h>|#include <smb2/libsmb2.h>|' "$JNI_DIR/smb_stream.cpp"
grep "include.*smb2" "$JNI_DIR/smb_stream.cpp"

echo "=== 重新构建 ==="
cd ~/build/mpv-android
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64
export NDK_ROOT=$PWD/buildscripts/sdk/android-ndk-r29
export PATH=$JAVA_HOME/bin:$NDK_ROOT:$NDK_ROOT/toolchains/llvm/prebuilt/linux-x86_64/bin:$PATH
DONT_BUILD_RELEASE=1 ./buildscripts/scripts/mpv-android.sh build 2>&1 | tail -80
echo "=== 构建完成 ==="
ls -lh app/build/outputs/apk/default/debug/*x86_64*.apk
cp app/build/outputs/apk/default/debug/*x86_64*.apk /mnt/e/Qin/ai/redroid_player/build_output/mpv-android-x86_64-libsmb2-debug.apk
ls -lh /mnt/e/Qin/ai/redroid_player/build_output/mpv-android-x86_64-libsmb2-debug.apk
