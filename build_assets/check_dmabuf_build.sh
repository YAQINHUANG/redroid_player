#!/bin/bash
cd ~/build/mpv-android/buildscripts/deps/mpv/_build_x86_64
echo "=== config.h HAVE_DMABUF ==="
grep "HAVE_DMABUF" config.h
echo ""
echo "=== build.ninja dmabuf_interop_gl ==="
grep "dmabuf_interop_gl" build.ninja | head -5
echo ""
echo "=== hwdec_vaapi compile command (check HAVE_DMABUF_INTEROP_GL in .o) ==="
nm video_out_hwdec_hwdec_vaapi.c.o 2>/dev/null | grep -i dmabuf | head -5 || echo "no dmabuf symbol in hwdec_vaapi.o"
echo ""
echo "=== dmabuf_interop_gl.o symbols ==="
nm video_out_hwdec_dmabuf_interop_gl.c.o 2>/dev/null | grep -i "dmabuf_interop_gl_init\|MP_VERBOSE\|ra_get_native" | head -10
echo ""
echo "=== strings check dmabuf_interop_gl_init libmpv ==="
strings ../../prefix/x86_64/lib/libmpv.so 2>/dev/null | grep "dmabuf_interop_gl_init" | head -5