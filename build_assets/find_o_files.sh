#!/bin/bash
echo "=== ls _build_x86_64 ==="
ls ~/build/mpv-android/buildscripts/deps/mpv/_build_x86_64/ | head -20
echo ""
echo "=== find .o files containing dmabuf ==="
find ~/build/mpv-android/buildscripts/deps/mpv/_build_x86_64 -name "*.o" | grep dmabuf | head -5
echo ""
echo "=== find all .o files count ==="
find ~/build/mpv-android/buildscripts/deps/mpv/_build_x86_64 -name "*.o" | wc -l
echo ""
echo "=== list a few .o files ==="
find ~/build/mpv-android/buildscripts/deps/mpv/_build_x86_64 -name "*.o" | head -5