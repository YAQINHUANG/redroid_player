#!/bin/bash
set -e

PROJDIR=/mnt/e/Qin/ai/redroid_player/github/mpv-android
BSDIR=$PROJDIR/buildscripts

export JAVA_HOME=/usr/lib/jvm/default-java
export PATH=$JAVA_HOME/bin:$PATH

# 转换 CRLF
find "$PROJDIR" -maxdepth 1 -name "gradlew" -exec sed -i 's/\r$//' {} \;
chmod +x "$PROJDIR/gradlew"
find "$BSDIR" -name "*.sh" -exec sed -i 's/\r$//' {} \;
find "$BSDIR" -name "*.sh" -exec chmod +x {} \;

# SDK 链接
export ANDROID_HOME=$HOME/android-sdk
mkdir -p "$BSDIR/sdk"
rm -rf "$BSDIR/sdk/android-sdk-linux"
ln -sf "$ANDROID_HOME" "$BSDIR/sdk/android-sdk-linux"

v_ndk=r29
v_ndk_n=29.0.14206865
NDK_PATH="$ANDROID_HOME/ndk/$v_ndk_n"
rm -rf "$BSDIR/sdk/android-ndk-$v_ndk"
ln -sf "$NDK_PATH" "$BSDIR/sdk/android-ndk-$v_ndk"

mkdir -p "$BSDIR/sdk/bin"
if [ ! -f "$BSDIR/sdk/bin/gas-preprocessor.pl" ]; then
    wget -q 'https://github.com/FFmpeg/gas-preprocessor/raw/master/gas-preprocessor.pl' \
        -O "$BSDIR/sdk/bin/gas-preprocessor.pl"
    chmod +x "$BSDIR/sdk/bin/gas-preprocessor.pl"
fi

# platform-tools
export SDKMANAGER="$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager"
export PATH=$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$JAVA_HOME/bin:$PATH
yes | $SDKMANAGER --licenses >/dev/null 2>&1 || true
[ ! -d "$ANDROID_HOME/platform-tools" ] && $SDKMANAGER "platform-tools" | tail -3

# === 直接构建 libmpv.so (跳过已构建的依赖) ===
echo "=== Building libmpv.so (x86_64, no-vaapi) ==="
cd "$BSDIR"
export ndk_suffix=_x86_64
export prefix_dir="$PWD/prefix/x86_64"
export ndk_triple=x86_64-linux-android
export cc_triple=${ndk_triple}23
export CC=$cc_triple-clang
export CXX=$cc_triple-clang++
export LDFLAGS="-Wl,-O1,--icf=safe -Wl,-z,max-page-size=16384"
export AR=llvm-ar
export RANLIB=llvm-ranlib
export PKG_CONFIG_SYSROOT_DIR="$prefix_dir"
export PKG_CONFIG_LIBDIR="$PKG_CONFIG_SYSROOT_DIR/lib/pkgconfig"

# NDK toolchain 到 PATH
toolchain=$(echo "$BSDIR/sdk/android-ndk-$v_ndk/toolchains/llvm/prebuilt/"*)
export PATH="$toolchain/bin:$BSDIR/sdk/android-ndk-$v_ndk:$BSDIR/sdk/bin:$PATH"
cores=$(nproc 2>/dev/null || echo 4)
export cores

# 检查 crossfile.txt 是否存在
if [ ! -f "$prefix_dir/crossfile.txt" ]; then
    echo "ERROR: crossfile.txt missing, deps not fully built"
    exit 1
fi

# 运行 mpv.sh build
cd "$BSDIR/deps/mpv"
rm -rf _build_x86_64
bash ../../scripts/mpv.sh build 2>&1 | tail -40

if [ ! -f "$BSDIR/prefix/x86_64/lib/libmpv.so" ]; then
    echo "ERROR: libmpv.so not built!"
    exit 1
fi
echo "libmpv.so built successfully: $(ls -lh $BSDIR/prefix/x86_64/lib/libmpv.so)"

# === 构建 APK ===
echo "=== Building APK ==="
cd "$PROJDIR"
echo "sdk.dir=$ANDROID_HOME" > local.properties
export PREFIX_X64="$BSDIR/prefix/x86_64"
unset PREFIX32 PREFIX64 PREFIX_X8 DONT_BUILD_RELEASE

bash ./buildscripts/scripts/mpv-android.sh build 2>&1 | tail -80

echo "=== Build output ==="
find "$PROJDIR/app/build/outputs" -name "*.apk" -exec ls -lh {} \;
