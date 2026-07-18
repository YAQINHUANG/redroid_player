#!/bin/bash
echo "=== NDK toolchains ==="
ls -la $HOME/android-sdk/ndk/29.0.14206865/toolchains/llvm/prebuilt/
echo "=== sdk symlink ==="
ls -la /mnt/e/Qin/ai/redroid_player/github/mpv-android/buildscripts/sdk/
echo "=== gradlew file type ==="
file /mnt/e/Qin/ai/redroid_player/github/mpv-android/gradlew
head -1 /mnt/e/Qin/ai/redroid_player/github/mpv-android/gradlew | od -c | head -3
