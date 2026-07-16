#!/bin/bash
# Rebuild libplayer.so + APK after smb_stream path fix
set -euo pipefail

SRC=/mnt/e/Qin/ai/redroid_player/github/mpv-android
DST=$HOME/build/mpv-android

export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64
export ANDROID_HOME=$HOME/android-sdk
NDK_PATH=$ANDROID_HOME/ndk/29.0.14206865
export PATH=$JAVA_HOME/bin:$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$NDK_PATH:$PATH

# Sync only the patched JNI source
mkdir -p $DST/app/src/main/jni
rsync -a --exclude='smb2' --exclude='*.o' --exclude='*.a' \
  $SRC/app/src/main/jni/ $DST/app/src/main/jni/

cd $DST
rm -rf app/src/main/jniLibs
ln -sfn libs app/src/main/jniLibs

echo "=== ndk-build libplayer.so ==="
PREFIX32="" PREFIX64="" PREFIX_X64=$DST/buildscripts/prefix/x86_64 PREFIX_X8="" \
  ndk-build -C app/src/main -j$(nproc) APP_ABI=x86_64 2>&1 | tail -30

echo "=== Verify smbAddRoot + path comment ==="
strings app/src/main/libs/x86_64/libplayer.so | grep -E 'smbAddRoot|STATUS_INVALID|list_dir' | head -5
ls -la app/src/main/libs/x86_64/libplayer.so

echo "=== Gradle ==="
sed -i 's/\r$//' gradlew
chmod +x gradlew
echo "sdk.dir=$ANDROID_HOME" > local.properties
./gradlew assembleDefaultDebug --no-daemon 2>&1 | tail -25

APK=$(find app/build/outputs -name '*default*x86_64*debug*.apk' | head -1)
OUT=/mnt/e/Qin/ai/redroid_player/build_output/app-default-x86_64-wsl-debug.apk
cp "$APK" "$OUT"
ls -lh "$OUT"
echo "DONE: $OUT"
