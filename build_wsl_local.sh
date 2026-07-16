#!/bin/bash
set -e

SRC=/mnt/e/Qin/ai/redroid_player/github/mpv-android
DST=$HOME/build/mpv-android

export JAVA_HOME=/usr/lib/jvm/default-java
export ANDROID_HOME=/home/huang/android-sdk
NDK_PATH="$ANDROID_HOME/ndk/29.0.14206865"
export PATH="$JAVA_HOME/bin:$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$NDK_PATH:$PATH"

# 创建本地构建目录（只复制必要文件）
mkdir -p "$DST"
cd "$DST"

# 第一次复制：如果没有 build.gradle 就全量复制（排除大目录）
if [ ! -f "$DST/build.gradle" ]; then
    echo "=== First-time copy: app source + gradle wrapper ==="
    rsync -a --info=progress2 \
        --exclude='.git' \
        --exclude='build' \
        --exclude='app/build' \
        --exclude='.gradle' \
        --exclude='buildscripts/deps' \
        --exclude='buildscripts/prefix' \
        --exclude='buildscripts/sdk' \
        --exclude='app/src/main/libs' \
        --exclude='app/src/main/obj' \
        "$SRC/" "$DST/"
else
    echo "=== Incremental sync of source files ==="
    rsync -a \
        --exclude='.git' \
        --exclude='build' \
        --exclude='app/build' \
        --exclude='.gradle' \
        --exclude='buildscripts/deps' \
        --exclude='buildscripts/prefix' \
        --exclude='buildscripts/sdk' \
        --exclude='app/src/main/libs' \
        --exclude='app/src/main/obj' \
        "$SRC/app/" "$DST/app/"
    rsync -a \
        --exclude='.git' \
        "$SRC/build.gradle" "$SRC/settings.gradle" "$SRC/gradle.properties" \
        "$SRC/gradlew" "$DST/"
    rsync -a "$SRC/gradle/" "$DST/gradle/"
    rsync -a --exclude='deps' --exclude='prefix' --exclude='sdk' \
        "$SRC/buildscripts/" "$DST/buildscripts/"
fi

# 创建必要符号链接
mkdir -p "$DST/buildscripts/sdk" "$DST/buildscripts/prefix" "$DST/buildscripts/deps"
rm -rf "$DST/buildscripts/sdk/android-sdk-linux"
ln -sf "$ANDROID_HOME" "$DST/buildscripts/sdk/android-sdk-linux"
rm -rf "$DST/buildscripts/sdk/android-ndk-r29"
ln -sf "$NDK_PATH" "$DST/buildscripts/sdk/android-ndk-r29"
rm -rf "$DST/buildscripts/prefix/x86_64"
ln -sf "$SRC/buildscripts/prefix/x86_64" "$DST/buildscripts/prefix/x86_64"
# deps 不需要符号链接（ndk-build 不需要），但空目录需要存在
for d in mpv ffmpeg libass libplacebo lua mbedtls dav1d libxml2 freetype2 fontconfig fribidi harfbuzz unibreak; do
    mkdir -p "$DST/buildscripts/deps/$d"
done

# gas-preprocessor.pl
mkdir -p "$DST/buildscripts/sdk/bin"
if [ ! -f "$DST/buildscripts/sdk/bin/gas-preprocessor.pl" ]; then
    wget -q 'https://github.com/FFmpeg/gas-preprocessor/raw/master/gas-preprocessor.pl' \
        -O "$DST/buildscripts/sdk/bin/gas-preprocessor.pl"
    chmod +x "$DST/buildscripts/sdk/bin/gas-preprocessor.pl"
fi

# 设置构建环境
echo "sdk.dir=$ANDROID_HOME" > local.properties

# 清理构建产物
rm -rf .gradle app/build
rm -rf app/src/main/libs app/src/main/obj

echo "=== ndk-build libplayer.so ==="
PREFIX32="" PREFIX64="" PREFIX_X64="$DST/buildscripts/prefix/x86_64" PREFIX_X8="" \
    ndk-build -C app/src/main -j$(nproc) 2>&1 | tail -20

# Gradle 只认 jniLibs/，ndk-build 只写 libs/ — 必须同步（见 docs/design/24）
rm -rf app/src/main/jniLibs
ln -sfn libs app/src/main/jniLibs
echo "=== jniLibs -> libs symlink ==="
ls -la app/src/main/jniLibs

echo "=== Gradle assembleDefaultDebug ==="
sed -i 's/\r$//' gradlew
chmod +x gradlew
./gradlew --stop 2>/dev/null || true
./gradlew assembleDefaultDebug --no-daemon 2>&1 | tail -50

echo "=== APK output ==="
find app/build/outputs -name "*default*debug*.apk" -exec ls -lh {} \;
APK_PATH=$(find app/build/outputs -name "*default*debug*.apk" | head -1)
if [ -n "$APK_PATH" ]; then
    cp "$APK_PATH" /mnt/e/Qin/ai/redroid_player/app-default-debug.apk
    echo "APK copied to /mnt/e/Qin/ai/redroid_player/app-default-debug.apk"
    ls -lh /mnt/e/Qin/ai/redroid_player/app-default-debug.apk
fi
