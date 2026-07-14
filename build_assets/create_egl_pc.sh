#!/bin/bash
# Provide a synthetic egl.pc for the Android NDK cross-compilation environment
# so that mpv's meson build can find EGL via pkg-config.
# NDK's EGL headers and lib are at:
#   headers: $ANDROID_NDK/sysroot/usr/include
#   lib:     $ANDROID_NDK/platforms/android-23/arch-x86_64/usr/lib/libEGL.so
set -e

ANDROID_NDK=~/build/mpv-android/buildscripts/sdk/android-ndk-r29
PKG_DIR=~/build/mpv-android/buildscripts/prefix/x86_64/lib/pkgconfig

mkdir -p "$PKG_DIR"

cat > "$PKG_DIR/egl.pc" << 'EOF'
prefix=/usr
exec_prefix=${prefix}
libdir=${prefix}/lib
includedir=${prefix}/include

Name: egl
Description: EGL (Android NDK)
Version: 1.5
Libs: -lEGL
Cflags: -I${includedir}
EOF

echo "Created $PKG_DIR/egl.pc"

# Also add the NDK sysroot include path to PKG_CONFIG_PATH if not already set
export PKG_CONFIG_PATH="$PKG_DIR:$PKG_CONFIG_PATH"
# Need to point pkg-config to the NDK's EGL library location
export PKG_CONFIG_LIBDIR="$PKG_DIR"
export PKG_CONFIG_SYSROOT_DIR="$ANDROID_NDK/toolchains/llvm/prebuilt/linux-x86_64/sysroot"

echo "PKG_CONFIG_PATH=$PKG_CONFIG_PATH"
echo "PKG_CONFIG_LIBDIR=$PKG_CONFIG_LIBDIR"
echo ""

# Verify pkg-config can find egl
echo "Testing pkg-config egl:"
pkg-config --cflags --libs egl 2>&1 || echo "pkg-config test FAILED (expected if no sysroot)"

# Alternative: verify the .pc file is syntactically valid
echo "Verifying egl.pc:"
grep -E "^(Name|Description|Version|Libs|Cflags):" "$PKG_DIR/egl.pc"

# Also need the actual EGL library in the pkg-config search path
# NDK places libEGL.so in: $ANDROID_NDK/platforms/android-23/arch-x86_64/usr/lib/
echo ""
echo "NDK EGL library:"
ls -la "$ANDROID_NDK/platforms/android-23/arch-x86_64/usr/lib/libEGL.so" 2>/dev/null || echo "NDK libEGL.so not found at standard path"
find "$ANDROID_NDK" -name "libEGL.so" 2>/dev/null | head -5