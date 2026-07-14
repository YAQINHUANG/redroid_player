#!/bin/bash
set -e
cd ~/build/mpv-android/buildscripts

echo "Reverting -Degl=enabled from mpv.sh meson setup..."
sed -i 's/-Degl=enabled -Dvaapi=enabled -Dvaapi-drm=enabled/-Dvaapi=enabled -Dvaapi-drm=enabled/' scripts/mpv.sh

grep -n "vaapi\|Degl" scripts/mpv.sh | head -5
