#!/bin/bash
set -e
cd ~/build/mpv-android/buildscripts
PREFIX="$PWD/prefix/x86_64"
NDK="$PWD/sdk/android-ndk-r29"
TOOLCHAIN=$(echo "$NDK"/toolchains/llvm/prebuilt/*)
READELF="$TOOLCHAIN/bin/llvm-readelf"
BUILD=/tmp/vaapi_build
LIB="$PREFIX/lib"

echo "=== copy built .so to versioned names ==="
cp -f "$BUILD/libva/build/va/libva.so"            "$LIB/libva.so.2"
cp -f "$BUILD/libva/build/va/libva-drm.so"        "$LIB/libva-drm.so.2"
cp -f "$BUILD/libdrm/build/libdrm.so"             "$LIB/libdrm.so.2"
cp -f "$BUILD/libdrm/build/intel/libdrm_intel.so" "$LIB/libdrm_intel.so.1"

echo "=== recreate unversioned symlinks (for ndk-build LOCAL_SRC_FILES) ==="
ln -sf libva.so.2        "$LIB/libva.so"
ln -sf libva-drm.so.2    "$LIB/libva-drm.so"
ln -sf libdrm.so.2       "$LIB/libdrm.so"
ln -sf libdrm_intel.so.1 "$LIB/libdrm_intel.so"

echo "=== verify sonames ==="
for l in libva.so.2 libva-drm.so.2 libdrm.so.2 libdrm_intel.so.1; do
  echo "--- $l ---"
  "$READELF" -d "$LIB/$l" 2>/dev/null | grep -i "soname" || echo "  (no soname / readelf failed)"
done

echo "=== verify ELF machine (expect x86-64) ==="
"$READELF" -h "$LIB/libva.so.2" 2>/dev/null | grep -i "machine\|class"
"$READELF" -h "$LIB/libdrm_intel.so.1" 2>/dev/null | grep -i "machine\|class"

echo "=== final lib listing ==="
ls -l "$LIB"/libva* "$LIB"/libdrm* "$LIB"/libigdgmm.so "$LIB"/iHD_drv_video.so
echo "ALL DONE"
