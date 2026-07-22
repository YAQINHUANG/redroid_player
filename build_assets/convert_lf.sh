#!/bin/bash
# 将 buildscripts 顶层 + include/ + scripts/ 下的 CRLF .sh 转为 LF
set -e
cd ~/build/mpv-android/buildscripts
for f in buildall.sh download.sh include/*.sh scripts/*.sh; do
    if file "$f" | grep -q CRLF; then
        sed -i 's/\r$//' "$f"
        echo "converted: $f"
    fi
done
echo "ALL DONE"
