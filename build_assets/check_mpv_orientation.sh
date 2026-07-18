#!/bin/bash
cd ~/build/mpv-android
echo "=== AndroidManifest.xml activity ==="
grep -B2 -A5 "MPVActivity\|MPVView" app/src/main/AndroidManifest.xml
echo ""
echo "=== MPVActivity.kt orientation ==="
grep -n "orientation\|landscape\|portrait\|screenOrientation\|configChanges" app/src/main/java/is/xyz/mpv/MPVActivity.kt | head -20
echo ""
echo "=== MPVView.kt surface handling ==="
grep -n "surface\|Surface\|setVideoSurface\|android-surface-size\|dwidth\|dheight\|resize\|configChange\|onMeasure\|measure\|layout" app/src/main/java/is/xyz/mpv/MPVView.kt | head -30