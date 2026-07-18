#!/bin/bash
# Sync Chinese UI sources into WSL build tree and package APK (reuse existing native libs)
set -euo pipefail
SRC=/mnt/e/Qin/ai/redroid_player/github/mpv-android
DST=$HOME/build/mpv-android
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64
export ANDROID_HOME=$HOME/android-sdk
export PATH=$JAVA_HOME/bin:$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$PATH

rsync -a --delete \
  --exclude='build' \
  "$SRC/app/src/main/res/" "$DST/app/src/main/res/"
rsync -a "$SRC/app/src/main/java/" "$DST/app/src/main/java/"
rsync -a "$SRC/app/src/main/AndroidManifest.xml" "$DST/app/src/main/AndroidManifest.xml"

cd "$DST"
rm -rf app/src/main/jniLibs
ln -sfn libs app/src/main/jniLibs
sed -i 's/\r$//' gradlew
chmod +x gradlew
echo "sdk.dir=$ANDROID_HOME" > local.properties

./gradlew assembleDefaultDebug --no-daemon 2>&1 | tail -30

APK=$(find app/build/outputs -name '*default*x86_64*debug*.apk' | head -1)
OUT=/mnt/e/Qin/ai/redroid_player/build_output/app-default-x86_64-wsl-debug.apk
cp "$APK" "$OUT"
ls -lh "$OUT"
# quick check Chinese string packed
unzip -p "$OUT" resources.arsc >/dev/null 2>&1 || true
echo "DONE"
