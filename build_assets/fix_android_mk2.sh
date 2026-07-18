#!/bin/bash
JNI_DIR=~/build/mpv-android/app/src/main/jni
cd $JNI_DIR

# 直接用sed替换有问题的行
# 第110行是TAB + smb_stream.cpp，替换为8空格 + smb_stream.cpp
sed -i 's/^\tsmb_stream.cpp$/        smb_stream.cpp/' Android.mk

echo "=== Fixed Android.mk ==="
cat -n Android.mk | sed -n '102,115p'
echo ""
echo "=== Verify indentation with cat -A ==="
sed -n '109,111p' Android.mk | cat -A
