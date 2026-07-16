#!/bin/bash
set -e

PROJDIR=/mnt/e/Qin/ai/redroid_player/github/mpv-android
BSDIR=$PROJDIR/buildscripts

export JAVA_HOME=/usr/lib/jvm/default-java
export PATH=$JAVA_HOME/bin:$PATH

# 转换 Windows CRLF 为 LF（WSL 访问 NTFS 分区上的脚本需要）
echo "=== Converting CRLF -> LF ==="
find "$PROJDIR" -maxdepth 1 -name "gradlew" -exec sed -i 's/\r$//' {} \;
chmod +x "$PROJDIR/gradlew"
find "$BSDIR" -name "*.sh" -exec sed -i 's/\r$//' {} \;
find "$BSDIR" -name "*.sh" -exec chmod +x {} \;
find "$BSDIR/scripts" -name "*.py" -exec sed -i 's/\r$//' {} \;

# 设置 SDK 符号链接（path.sh 会用 $BSDIR/sdk/android-sdk-linux）
export ANDROID_HOME=$HOME/android-sdk
mkdir -p "$BSDIR/sdk"
rm -rf "$BSDIR/sdk/android-sdk-linux"
ln -sf "$ANDROID_HOME" "$BSDIR/sdk/android-sdk-linux"

v_ndk=r29
v_ndk_n=29.0.14206865
NDK_PATH="$ANDROID_HOME/ndk/$v_ndk_n"
rm -rf "$BSDIR/sdk/android-ndk-$v_ndk"
ln -sf "$NDK_PATH" "$BSDIR/sdk/android-ndk-$v_ndk"

mkdir -p "$BSDIR/sdk/bin"
if [ ! -f "$BSDIR/sdk/bin/gas-preprocessor.pl" ]; then
    wget -q 'https://github.com/FFmpeg/gas-preprocessor/raw/master/gas-preprocessor.pl' \
        -O "$BSDIR/sdk/bin/gas-preprocessor.pl"
    chmod +x "$BSDIR/sdk/bin/gas-preprocessor.pl"
fi

git config --global http.postBuffer 524288000
git config --global http.lowSpeedLimit 0
git config --global http.lowSpeedTime 999999

# 确保 deps 源码
echo "=== Step 1: Ensure deps sources ==="
cd "$BSDIR"
if [ ! -d "deps/mpv/.git" ] || [ ! -d "deps/ffmpeg/.git" ] || [ ! -d "deps/libplacebo/.git" ]; then
    for i in 1 2 3; do
        if IN_CI=1 ./include/download-deps.sh 2>&1 | tail -20; then break; else sleep 5; fi
    done
fi

# 安装 platform-tools（Gradle 需要）
export SDKMANAGER="$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager"
export PATH=$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$JAVA_HOME/bin:$PATH
yes | $SDKMANAGER --licenses >/dev/null 2>&1 || true
if [ ! -d "$ANDROID_HOME/platform-tools" ]; then
    echo "=== Installing platform-tools ==="
    $SDKMANAGER "platform-tools" 2>&1 | tail -3
fi

# 构建 mpv native prefix (x86_64)
echo "=== Step 2: Build mpv native prefix (x86_64) ==="
if [ ! -f "$BSDIR/prefix/x86_64/lib/libmpv.so" ]; then
    cd "$BSDIR"
    ./buildall.sh --arch x86_64 mpv 2>&1 | tail -80
    if [ ! -f "$BSDIR/prefix/x86_64/lib/libmpv.so" ]; then
        echo "ERROR: libmpv.so not built!"
        exit 1
    fi
else
    echo "libmpv.so already exists, skipping native build"
fi

# 使用 mpv-android.sh 构建 APK（debug, x86_64 only）
echo "=== Step 3: Build APK via mpv-android.sh ==="
cd "$PROJDIR"
echo "sdk.dir=$ANDROID_HOME" > local.properties

export DONT_BUILD_RELEASE=1
# 只提供 PREFIX_X64（其他 PREFIX 为空，Application.mk 会自动只构建 x86_64）
export PREFIX_X64="$BSDIR/prefix/x86_64"
unset PREFIX32 PREFIX64 PREFIX_X8

# ndk-build -> libs/；Gradle 只打包 jniLibs/（文档 24 坑6）
rm -rf app/src/main/jniLibs
ln -sfn libs app/src/main/jniLibs

bash ./buildscripts/scripts/mpv-android.sh build 2>&1 | tail -80

echo "=== Build output ==="
find "$PROJDIR/app/build/outputs" -name "*.apk" -exec ls -lh {} \;
