#!/bin/bash
cd ~/build/mpv-android/buildscripts
echo "=== config.h dmabuf/egl/gl ==="
grep -E "HAVE_DMABUF|HAVE_EGL|HAVE_GL" deps/mpv/_build_x86_64/config.h

echo ""
echo "=== build options ==="
python3 -c "
import json
with open('deps/mpv/_build_x86_64/meson-info/intro-buildoptions.json') as f:
    opts = json.load(f)
for o in opts:
    if o.get('name') in ['egl', 'egl-android', 'gl', 'drm', 'gbm', 'vaapi']:
        print('  %s = %s' % (o.get('name'), o.get('value')))
"
