#!/bin/bash
set -e
cd ~/build/mpv-android/buildscripts
MPV=~/build/mpv-android/buildscripts/deps/mpv

echo "=== hwdec_vaapi.c probe function ==="
grep -n "probe\|Unsupported\|supported\|ra_hwdec_driver\|HWDEC_VAAPI\|vaapi" "$MPV/video/out/hwdec/hwdec_vaapi.c" | head -40

echo ""
echo "=== Does hwdec_vaapi_gl.c exist? ==="
ls -la "$MPV/video/out/hwdec/hwdec_vaapi_gl.c" 2>/dev/null || echo "FILE NOT FOUND"
ls -la "$MPV/video/out/hwdec/" 2>/dev/null | head -20

echo ""
echo "=== meson.build hwdec_vaapi_gl gate ==="
grep -B5 -A10 "hwdec_vaapi_gl\|hwdec_vaapi" "$MPV/meson.build" | head -40

echo ""
echo "=== meson feature egl ==="
grep -i "egl-android\|egl " "$MPV/meson_options.txt" 2>/dev/null || grep -i "egl" "$MPV/meson.build" 2>/dev/null | head -20

echo ""
echo "=== check egl in enabled features from build system ==="
python3 -c "
import json
try:
    with open('deps/mpv/_build_x86_64/meson-info/intro-buildoptions.json') as f:
        opts = json.load(f)
    for o in opts:
        if 'egl' in o.get('name','').lower():
            print(f\"  {o.get('name')} = {o.get('value')}\")
    print()
    for o in opts:
        if o.get('name') in ['egl', 'egl-android', 'gl', 'drm', 'gbm', 'vaapi']:
            print(f\"  {o.get('name')} = {o.get('value')}\")
except Exception as e:
    print(f'Error: {e}')
"

echo ""
echo "=== check vaapi gl driver registration ==="
grep -n "ra_hwdec_vaapi_gl\|ra_hwdec_driver\|hwdec_vaapi_gl" "$MPV/video/out/hwdec/hwdec_vaapi.c" | head -20
echo ""
grep -n "ra_hwdec_vaapi\|#include\|PROBE\|gl_" "$MPV/video/out/hwdec/hwdec_vaapi.c" | head -20

