#!/bin/bash
set -e
BSDIR=/mnt/e/Qin/ai/redroid_player/github/mpv-android/buildscripts
cd "$BSDIR"

# 模拟 buildall.sh 环境
export JAVA_HOME=/usr/lib/jvm/default-java
export PATH=$JAVA_HOME/bin:$PATH
export ANDROID_HOME=$HOME/android-sdk
v_ndk=r29
NDK_PATH="$ANDROID_HOME/ndk/29.0.14206865"
mkdir -p sdk
rm -rf sdk/android-sdk-linux sdk/android-ndk-$v_ndk
ln -sf "$ANDROID_HOME" sdk/android-sdk-linux
ln -sf "$NDK_PATH" sdk/android-ndk-$v_ndk
mkdir -p sdk/bin
[ -f sdk/bin/gas-preprocessor.pl ] || (wget -q 'https://github.com/FFmpeg/gas-preprocessor/raw/master/gas-preprocessor.pl' -O sdk/bin/gas-preprocessor.pl; chmod +x sdk/bin/gas-preprocessor.pl)

# 直接运行 python 测试路径
p="$BSDIR/prefix/x86_64/../../app/src/main/jni/main.cpp"
echo "Testing path: $p"
ls -la "$p"
python3 -c "import sys; p=sys.argv[1]; s=open(p).read(); print('OK, len=', len(s))" "$p"
