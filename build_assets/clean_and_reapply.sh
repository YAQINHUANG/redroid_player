#!/bin/bash
set -e
JNI_DIR=~/build/mpv-android/app/src/main/jni
cd $JNI_DIR

# 清理之前的修改
rm -f smb_stream.cpp smb_stream.h
echo "Cleaned old smb_stream files"

# 从git恢复main.cpp和Android.mk
cd ~/build/mpv-android
git checkout app/src/main/jni/main.cpp app/src/main/jni/Android.mk
echo "Restored main.cpp and Android.mk from git"

# 重新执行add_stream_cb.sh
bash /mnt/e/Qin/ai/redroid_player/build_assets/add_stream_cb.sh
