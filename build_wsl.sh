#!/bin/bash
set -e

# 进入项目目录（WSL 中通过 /mnt/e/ 访问 Windows 文件系统）
PROJDIR=/mnt/e/Qin/ai/redroid_player/github/mpv-android
cd "$PROJDIR"

export JAVA_HOME=/usr/lib/jvm/default-java
export PATH=$JAVA_HOME/bin:$PATH

# 设置 ANDROID_HOME 指向 WSL 本地已装好的 SDK
export ANDROID_HOME=$HOME/android-sdk
mkdir -p sdk
# 删除旧的符号链接或目录
rm -rf sdk/android-sdk-linux
# 创建符号链接
ln -sf "$ANDROID_HOME" sdk/android-sdk-linux

# 设置 NDK 符号链接
v_ndk=r29
v_ndk_n=29.0.14206865
NDK_PATH="$ANDROID_HOME/ndk/$v_ndk_n"
if [ -d "$NDK_PATH" ] && [ ! -L "sdk/android-ndk-$v_ndk" ]; then
    ln -sf "$NDK_PATH" "sdk/android-ndk-$v_ndk"
fi
# 将 NDK 加入 PATH，让 ndk-build 可被 mpv-android.sh 找到
export PATH="$NDK_PATH:$PATH"
echo "=== NDK in PATH: $(which ndk-build) ==="

# 下载 gas-preprocessor（如果没有）
mkdir -p sdk/bin
if [ ! -f sdk/bin/gas-preprocessor.pl ]; then
    wget -q 'https://github.com/FFmpeg/gas-preprocessor/raw/master/gas-preprocessor.pl' -O sdk/bin/gas-preprocessor.pl
    chmod +x sdk/bin/gas-preprocessor.pl
fi

echo "=== Environment check ==="
echo "ANDROID_HOME=$ANDROID_HOME"
echo "NDK_PATH=$NDK_PATH"
ls sdk/android-sdk-linux/platforms/
ls sdk/android-sdk-linux/build-tools/
ls sdk/android-ndk-$v_ndk/source.properties | head -1

# 设置 ABI filter：仅构建 arm64-v8a（Redroid 模拟器是 x86_64，但我们的设备是 arm64 真机；
# 但 Redroid 是 x86_64，所以也需要 x86_64？先查 Redroid ABI）
# 为了速度先构建所有 ABI（universal APK），或只构建 x86_64（Redroid 是 x86_64）
echo "=== Starting debug build (DONT_BUILD_RELEASE=1) ==="
export DONT_BUILD_RELEASE=1
# 只构建 x86_64 ABI（Redroid 运行在 x86_64）和 arm64-v8a（真机）
# 通过 GRADLE_CONFIG 设置 abiFilters
# 先尝试只构建 defaultDebug，使用 abi 过滤
echo "sdk.dir=$ANDROID_HOME" > local.properties
echo "ndk.dir=$NDK_PATH" >> local.properties

# 查看 build.gradle 支持的 ABI 过滤
cat local.properties

./buildscripts/scripts/mpv-android.sh build 2>&1 | tail -80

# ndk-build 输出到 app/src/main/libs，但 gradle 读 app/src/main/jniLibs
# 同步 libs/ 到 jniLibs/，确保 gradle 打包最新 native 库
echo "=== Syncing libs -> jniLibs ==="
for abi in $(ls app/src/main/libs/ 2>/dev/null); do
    mkdir -p "app/src/main/jniLibs/$abi"
    cp -f "app/src/main/libs/$abi/"*.so "app/src/main/jniLibs/$abi/"
    echo "Synced $abi: $(ls app/src/main/jniLibs/$abi/ | wc -l) libs"
done

# 重新打包 APK（native libs 变化后 gradle 不会自动重打）
echo "=== Re-assemble debug APK with new native libs ==="
./gradlew assembleDebug 2>&1 | tail -30
