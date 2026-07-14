#!/bin/bash
set -e
cd ~/build/mpv-android/buildscripts

echo "Before patch:"
grep -n "Degl\|vaapi" scripts/mpv.sh | head -5

# Add -Degl=enabled to the meson setup line
sed -i 's/-Dvaapi=enabled -Dvaapi-drm=enabled/-Degl=enabled -Dvaapi=enabled -Dvaapi-drm=enabled/' scripts/mpv.sh

echo ""
echo "After patch:"
grep -n "Degl\|vaapi" scripts/mpv.sh | head -5
