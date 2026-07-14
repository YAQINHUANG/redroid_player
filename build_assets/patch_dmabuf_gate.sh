#!/bin/bash
set -e
cd ~/build/mpv-android/buildscripts/deps/mpv

line=$(grep -n "dmabuf-interop-gl: features\[.egl.\].*drm" meson.build | head -1 | cut -d: -f1)
echo "Changing dmabuf-interop-gl gate at line $line"
echo "Before:"
sed -n "${line}p" meson.build

# Change: features['egl'] and drm.found()
# To:     (features['egl'] or features['egl-android']) and drm.found()
sed -i "${line}s/features\['egl'\] and drm\.found()/(features['egl'] or features['egl-android']) and drm.found()/" meson.build

echo "After:"
sed -n "${line}p" meson.build
