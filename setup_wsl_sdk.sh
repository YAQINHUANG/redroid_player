#!/bin/bash
set -e

export ANDROID_HOME=$HOME/android-sdk
export JAVA_HOME=/usr/lib/jvm/default-java
export PATH=$ANDROID_HOME/cmdline-tools/latest/bin:$JAVA_HOME/bin:$PATH

echo "=== Checking environment ==="
which sdkmanager || echo "sdkmanager not in PATH, listing cmdline-tools dir:"
ls -la $ANDROID_HOME/cmdline-tools/ 2>/dev/null || echo "cmdline-tools dir not found"
ls -la $ANDROID_HOME/cmdline-tools/latest/bin/ 2>/dev/null | head -5 || echo "latest/bin not found"
java -version 2>&1

# If cmdline-tools not extracted properly, redo
if [ ! -x "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" ]; then
    echo "=== Re-downloading cmdline-tools ==="
    mkdir -p $ANDROID_HOME
    cd /tmp
    wget -q 'https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip' -O cmdline-tools.zip
    rm -rf /tmp/cmdline-tools
    unzip -q -d /tmp/cmdline-tools cmdline-tools.zip
    mkdir -p $ANDROID_HOME/cmdline-tools
    rm -rf $ANDROID_HOME/cmdline-tools/latest
    mv /tmp/cmdline-tools/cmdline-tools $ANDROID_HOME/cmdline-tools/latest
    rm -rf /tmp/cmdline-tools /tmp/cmdline-tools.zip
    echo "cmdline-tools installed."
fi

chmod +x $ANDROID_HOME/cmdline-tools/latest/bin/*
export PATH=$ANDROID_HOME/cmdline-tools/latest/bin:$JAVA_HOME/bin:$PATH

echo "=== Accepting licenses ==="
yes | sdkmanager --licenses >/dev/null 2>&1 || true

echo "=== Installing platform-36, build-tools-36, NDK 29 ==="
sdkmanager 'platforms;android-36' 'build-tools;36.0.0' 'ndk;29.0.14206865' 2>&1 | tail -10

echo "=== SDK components installed ==="
ls $ANDROID_HOME/platforms/
ls $ANDROID_HOME/build-tools/
ls $ANDROID_HOME/ndk/

echo "=== SDK setup complete ==="
