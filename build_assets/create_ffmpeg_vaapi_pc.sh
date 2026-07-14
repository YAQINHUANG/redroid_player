#!/bin/bash
set -e
PREFIX=~/build/mpv-android/buildscripts/prefix/x86_64/usr/local
PKGDIR=$PREFIX/lib/pkgconfig
mkdir -p "$PKGDIR"

# Create libva.pc
cat > "$PKGDIR/libva.pc" << 'EOF'
prefix=/usr/local
exec_prefix=${prefix}
libdir=${exec_prefix}/lib
includedir=${prefix}/include

Name: libva
Description: VA-API (Video Acceleration API)
Version: 2.21.0
Libs: -L${libdir} -lva
Libs.private: -ldl
Cflags: -I${includedir}
EOF

# Create libva-drm.pc
cat > "$PKGDIR/libva-drm.pc" << 'EOF'
prefix=/usr/local
exec_prefix=${prefix}
libdir=${exec_prefix}/lib
includedir=${prefix}/include

Name: libva-drm
Description: VA-API DRM backend
Version: 2.21.0
Requires: libva
Libs: -L${libdir} -lva-drm
Cflags: -I${includedir}
EOF

echo "Created .pc files in $PKGDIR"
cat "$PKGDIR/libva.pc"
echo "---"
cat "$PKGDIR/libva-drm.pc"

# Patch ffmpeg.sh to add PKG_CONFIG_PATH
FFMPEG_SH=~/build/mpv-android/buildscripts/scripts/ffmpeg.sh
if grep -q "PKG_CONFIG_PATH" "$FFMPEG_SH"; then
    echo "ffmpeg.sh already has PKG_CONFIG_PATH"
else
    # Add PKG_CONFIG_PATH right after the shebang / first few lines
    sed -i '3iexport PKG_CONFIG_PATH="/home/huang/build/mpv-android/buildscripts/prefix/x86_64/usr/local/lib/pkgconfig:$PKG_CONFIG_PATH"' "$FFMPEG_SH"
    echo "ffmpeg.sh patched with PKG_CONFIG_PATH"
fi

grep -n "PKG_CONFIG" "$FFMPEG_SH" | head -5

echo ""
echo "=== Verify pkg-config can find libva ==="
PKG_CONFIG_PATH="$PKGDIR" pkg-config --cflags --libs libva 2>&1
echo ""
PKG_CONFIG_PATH="$PKGDIR" pkg-config --cflags --libs libva-drm 2>&1
