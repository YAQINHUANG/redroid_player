#!/bin/bash
cd ~/build/mpv-android/buildscripts/deps/mpv/_build_x86_64

echo "=== hwdec.c config.h include ==="
grep -n "HAVE_VAAPI\|HAVE_VDPAU\|HAVE_CUDA\|HAVE_VIDEOTOOLBOX\|HAVE_DRMPRIME\|HAVE_D3D" config.h

echo ""
echo "=== hwdec.c compile ==="
grep "hwdec\.c" build.ninja | head -5

echo ""
echo "=== hwdec.c.o symbols ==="
objdump -t libmpv.so.p/video_out_gpu_hwdec.c.o 2>/dev/null | grep -i "vaapi\|hwdec\|d3d\|videotool" | head -20