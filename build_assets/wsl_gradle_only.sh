#!/bin/bash
set -euo pipefail

DST="$HOME/build/mpv-android"
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64
export ANDROID_HOME="$HOME/android-sdk"
export PATH="$JAVA_HOME/bin:$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$PATH"

cd "$DST"
sed -i 's/\r$//' gradlew
chmod +x gradlew
echo "sdk.dir=$ANDROID_HOME" > local.properties

# 确保 Gradle 打包 ndk-build 产物（libs），而非 stale 的 jniLibs 副本
rm -rf app/src/main/jniLibs
ln -sfn libs app/src/main/jniLibs

echo "=== Verify libplayer SMB symbols (from libs/) ==="
strings app/src/main/libs/x86_64/libplayer.so | grep Java_is_xyz_mpv_MPVLib_smb | sort -u

echo "=== Gradle assembleDefaultDebug ==="
./gradlew --stop 2>/dev/null || true
./gradlew assembleDefaultDebug --no-daemon

echo "=== APK output ==="
find app/build/outputs -name '*default*debug*.apk' -exec ls -lh {} \;

APK=$(find app/build/outputs -name '*default*x86_64*debug*.apk' | head -1)
if [ -n "$APK" ]; then
  OUT=/mnt/e/Qin/ai/redroid_player/build_output/app-default-x86_64-wsl-debug.apk
  cp "$APK" "$OUT"
  echo "Copied to $OUT"
  ls -lh "$OUT"
fi
