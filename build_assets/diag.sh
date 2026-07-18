#!/bin/bash
echo "=== is ~/build/mpv-android a symlink? ==="
ls -ld ~/build/mpv-android
echo "=== mpv.sh (WSL build dir) ==="
cat ~/build/mpv-android/buildscripts/scripts/mpv.sh
echo "=== ffmpeg.sh vaapi/libva lines (WSL) ==="
grep -n "vaapi\|libva" ~/build/mpv-android/buildscripts/scripts/ffmpeg.sh
echo "=== deps/mpv meson.build vaapi feature block ==="
grep -n -i "vaapi" ~/build/mpv-android/deps/mpv/meson.build
echo "=== prefix libva state ==="
ls -l ~/build/mpv-android/buildscripts/prefix/x86_64/lib/libva* 2>&1
echo "=== libva-drm.pc ==="
cat ~/build/mpv-android/buildscripts/prefix/x86_64/lib/pkgconfig/libva-drm.pc 2>&1
echo "=== iHD + igdgmm in prefix ==="
ls -l ~/build/mpv-android/buildscripts/prefix/x86_64/lib/iHD_drv_video.so ~/build/mpv-android/buildscripts/prefix/x86_64/lib/libigdgmm.so 2>&1
echo "=== libdrm_intel present? ==="
ls -l ~/build/mpv-android/buildscripts/prefix/x86_64/lib/libdrm_intel* 2>&1
echo "ALL DONE"
