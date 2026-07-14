#!/bin/bash
cd ~/build/mpv-android/buildscripts/deps/mpv/_build_x86_64

echo "=== readelf dmabuf_interop_gl.o symbols ==="
readelf -Ws video_out_hwdec_dmabuf_interop_gl.c.o 2>/dev/null | grep -i "dmabuf\|TEXT\|init\|map\|unmap\|ra_get\|mp_verbose" | head -20

echo ""
echo "=== readelf dmabuf_interop_gl.o sections ==="
readelf -S video_out_hwdec_dmabuf_interop_gl.c.o 2>/dev/null | head -20

echo ""
echo "=== objdump -d dmabuf_interop_gl.o (first 50 lines) ==="
objdump -d video_out_hwdec_dmabuf_interop_gl.c.o 2>/dev/null | head -50

echo ""
echo "=== nm libmpv.so dmabuf symbols ==="
nm -D ../../prefix/x86_64/lib/libmpv.so 2>/dev/null | grep -i dmabuf | head -5

echo ""
echo "=== strings libmpv.so dmabuf_interop ==="
strings ../../prefix/x86_64/lib/libmpv.so 2>/dev/null | grep -i "dmabuf_interop\|interop_gl\|Using EGL" | head -10

echo ""
echo "=== readelf libmpv.so dmabuf ==="
readelf -Ws ../../prefix/x86_64/lib/libmpv.so 2>/dev/null | grep -i dmabuf | head -10