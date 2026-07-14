#!/bin/bash
cd ~/build/mpv-android/buildscripts
grep -n "no-clean\|full_clean\|CLEAN\|checkout\|git restore\|git checkout\|git pull\|git reset\|-n\b|--no" buildall.sh | head -20
echo "==="
grep -n "n flag\|no-download\|nodownload" buildall.sh | head -10
