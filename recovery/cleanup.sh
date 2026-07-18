#!/bin/bash
WIN_PROJ='/mnt/e/Qin/ai/redroid_player/github/mpv-android'
cd "$WIN_PROJ"

echo "Removing buildscripts/deps/ (third-party sources, not our code)..."
rm -rf buildscripts/deps/

echo "Removing other untracked directories from buildscripts..."
cd buildscripts
for d in */; do
  dname="${d%/}"
  if [ "$dname" != "include" ] && [ "$dname" != "scripts" ]; then
    echo "Removing buildscripts/$dname/"
    rm -rf "$dname"
  fi
done
cd ..

echo "Cleanup done"
echo "Remaining buildscripts files:"
find buildscripts -type f | sort
