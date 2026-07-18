#!/bin/bash
# Patch smb_stream.cpp: libsmb2 share-relative paths must NOT use leading '/'
# Share root = "" ; subdir = "a/b" (no leading slash)
set -euo pipefail
SRC=/mnt/e/Qin/ai/redroid_player/github/mpv-android/app/src/main/jni/smb_stream.cpp
DST=$HOME/build/mpv-android/app/src/main/jni/smb_stream.cpp

# Sync source to WSL build tree
cp "$SRC" "$DST"

echo "Patched source synced. Checking build_full_path..."
grep -n "build_full_path\|dir_path\|stat_path\|smb_path" "$DST" | head -40
