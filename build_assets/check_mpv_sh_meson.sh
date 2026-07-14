#!/bin/bash
cd ~/build/mpv-android/buildscripts
grep -n "meson setup\|Degl\|-Dgl=" scripts/mpv.sh | head -30
echo "---"
grep -n "meson setup" scripts/mpv.sh | head -3