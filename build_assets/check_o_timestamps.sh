#!/bin/bash
cd ~/build/mpv-android/buildscripts/deps/mpv/_build_x86_64
echo "=== .o file timestamp vs source ==="
ls -la libmpv.so.p/video_out_hwdec_dmabuf_interop_gl.c.o
ls -la ../video/out/hwdec/dmabuf_interop_gl.c
echo ""
echo "=== first 5 symbols ==="
objdump -t libmpv.so.p/video_out_hwdec_dmabuf_interop_gl.c.o 2>/dev/null | grep -E "dmabuf|interop" | head -10
echo ""
echo "=== strings in .o ==="
strings libmpv.so.p/video_out_hwdec_dmabuf_interop_gl.c.o 2>/dev/null | grep -i "dmabuf\|ra_is\|ra_get\|eglGet\|mp_verbose" | head -15
echo ""
echo "=== libmpv.so timestamp ==="
ls -la libmpv.so