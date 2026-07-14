#!/bin/bash
set -e
SRC=~/build/mpv-android/buildscripts/../app/build/outputs/apk/default/debug/app-default-x86_64-debug.apk
DST=/mnt/e/Qin/ai/redroid_player/build_output/mpv-android-x86_64-vaapi-debug.apk

echo "Copying APK..."
ls -lh "$SRC"
cp -f "$SRC" "$DST"
ls -lh "$DST"
echo "COPIED OK"
