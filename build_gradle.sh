#!/bin/bash
set -e
PROJDIR=/mnt/e/Qin/ai/redroid_player/github/mpv-android
export JAVA_HOME=/usr/lib/jvm/default-java
export ANDROID_HOME=/home/huang/android-sdk
NDK_PATH="$ANDROID_HOME/ndk/29.0.14206865"
export PATH="$JAVA_HOME/bin:$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$NDK_PATH:$PATH"
cd "$PROJDIR"
echo "sdk.dir=$ANDROID_HOME" > local.properties
./gradlew --stop 2>/dev/null || true
rm -rf .gradle/configuration-cache
./gradlew assembleDefaultDebug --no-configuration-cache 2>&1 | tail -50
echo "=== APK output ==="
find app/build/outputs -name "*default*debug*.apk" -exec ls -lh {} \;
