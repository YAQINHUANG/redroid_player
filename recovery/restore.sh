#!/bin/bash
set -e
WSL_BACKUP='/mnt/e/Qin/ai/redroid_player/recovery/wsl_backup'
WIN_PROJ='/mnt/e/Qin/ai/redroid_player/github/mpv-android'

cd "$WSL_BACKUP"

echo "Restoring app/src/main/java (excluding timeline/)..."
rsync -a --exclude='timeline/' --exclude='.git/' app/src/main/java/ "$WIN_PROJ/app/src/main/java/"

echo "Restoring app/src/main/jni..."
rsync -a app/src/main/jni/ "$WIN_PROJ/app/src/main/jni/"

echo "Restoring app/src/main/res..."
rsync -a --delete app/src/main/res/ "$WIN_PROJ/app/src/main/res/"

echo "Restoring app/build.gradle and root build files..."
cp app/build.gradle "$WIN_PROJ/app/"
cp build.gradle "$WIN_PROJ/"
cp settings.gradle "$WIN_PROJ/"
cp gradle.properties "$WIN_PROJ/" 2>/dev/null || true

echo "Restoring AndroidManifest..."
cp app/src/main/AndroidManifest.xml "$WIN_PROJ/app/src/main/"

echo "Restoring buildscripts shell scripts..."
mkdir -p "$WIN_PROJ/buildscripts/include"
mkdir -p "$WIN_PROJ/buildscripts/scripts"
for f in buildscripts/buildall.sh buildscripts/download.sh buildscripts/README.md buildscripts/.gitignore; do
  [ -f "$f" ] && cp "$f" "$WIN_PROJ/$f"
done
for f in buildscripts/include/*.sh; do
  [ -f "$f" ] && cp "$f" "$WIN_PROJ/$f"
done
for f in buildscripts/scripts/*.sh; do
  [ -f "$f" ] && cp "$f" "$WIN_PROJ/$f"
done
for f in buildscripts/scripts/*.py; do
  [ -f "$f" ] && cp "$f" "$WIN_PROJ/$f"
done

echo "Restoring gradlew..."
cp gradlew "$WIN_PROJ/" 2>/dev/null || true
cp gradlew.bat "$WIN_PROJ/" 2>/dev/null || true

echo "Restore complete!"
