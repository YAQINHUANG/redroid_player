#!/bin/bash
set -e
cd ~/build/mpv-android
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64
export NDK_ROOT=$PWD/buildscripts/sdk/android-ndk-r29
export PATH=$JAVA_HOME/bin:$NDK_ROOT:$NDK_ROOT/toolchains/llvm/prebuilt/linux-x86_64/bin:$PATH
ln -sfn libs app/src/main/jniLibs
echo "=== 构建环境检查 ==="
which ndk-build
which clang
ndk-build --version | head -1
echo "=== 开始构建 ==="
DONT_BUILD_RELEASE=1 ./buildscripts/scripts/mpv-android.sh build
echo "=== 构建完成，APK列表 ==="
ls -lh app/build/outputs/apk/default/debug/*.apk 2>/dev/null || ls -lh app/build/outputs/apk/*/debug/*.apk 2>/dev/null
# 复制APK到Windows项目目录
mkdir -p /mnt/e/Qin/ai/redroid_player/build_output
cp app/build/outputs/apk/default/debug/*x86_64*.apk /mnt/e/Qin/ai/redroid_player/build_output/mpv-android-x86_64-libsmb2-debug.apk 2>/dev/null || \
cp app/build/outputs/apk/*/debug/*x86_64*.apk /mnt/e/Qin/ai/redroid_player/build_output/mpv-android-x86_64-libsmb2-debug.apk 2>/dev/null
ls -lh /mnt/e/Qin/ai/redroid_player/build_output/mpv-android-x86_64-libsmb2-debug.apk
