#!/bin/bash
echo "=== find _build ==="
find ~/build/mpv-android -name "_build_x86_64" -type d 2>/dev/null | head -5
echo ""
echo "=== find dmabuf_interop_gl.c.o ==="
find ~/build/mpv-android -name "dmabuf_interop_gl.c.o" 2>/dev/null | head -5
echo ""
echo "=== ls -la ~/build/mpv-android/buildscripts/deps/mpv/ ==="
ls -la ~/build/mpv-android/buildscripts/deps/mpv/ 2>/dev/null | head -10