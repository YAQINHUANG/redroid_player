#!/bin/bash
set -e
cd ~/build/mpv-android/buildscripts
NDK="$PWD/sdk/android-ndk-r29"
TOOLCHAIN=$(echo "$NDK"/toolchains/llvm/prebuilt/*)
export PATH="$TOOLCHAIN/bin:$NDK:$PWD/sdk/bin:$PATH"
export ndk_triple=x86_64-linux-android
export cc_triple=x86_64-linux-android23
export prefix_dir="$PWD/prefix/x86_64"
export CC=$cc_triple-clang
export CXX=$cc_triple-clang++
export AR=llvm-ar
export RANLIB=llvm-ranlib
export NM=llvm-nm
export STRIP=llvm-strip
export PKG_CONFIG_SYSROOT_DIR="$prefix_dir"
export PKG_CONFIG_LIBDIR="$prefix_dir/lib/pkgconfig"
export LDFLAGS="-Wl,-O1,--icf=safe -Wl,-z,max-page-size=16384"
export CROSSFILE="$prefix_dir/crossfile.txt"
BUILD=/tmp/vaapi_build
rm -rf "$BUILD"; mkdir -p "$BUILD"
echo "===== libpciaccess (needed by libdrm intel) ====="
# libpciaccess must be built with host system=linux so it selects the sysfs backend
sed "s/system = 'android'/system = 'linux'/" "$CROSSFILE" > /tmp/crossfile_linux.txt
cd "$BUILD"
git clone --depth 1 https://gitlab.freedesktop.org/xorg/lib/libpciaccess.git libpciaccess
cd libpciaccess
meson setup build --cross-file /tmp/crossfile_linux.txt --default-library=shared
DESTDIR="$prefix_dir" ninja -C build install
echo "libpciaccess installed"
echo "===== libdrm 2.4.130 ====="
cd "$BUILD"
git clone --depth 1 --branch libdrm-2.4.130 https://gitlab.freedesktop.org/mesa/drm.git libdrm
cd libdrm
meson setup build --cross-file "$CROSSFILE" \
  --default-library=shared \
  -Dintel=enabled -Dradeon=disabled -Damdgpu=disabled -Dnouveau=disabled \
  -Dvmwgfx=disabled -Domap=disabled -Dexynos=disabled -Dfreedreno=disabled \
  -Dtegra=disabled -Detnaviv=disabled -Dvc4=disabled
DESTDIR="$prefix_dir" ninja -C build install
echo "libdrm installed"
echo "===== libva 2.22.0 ====="
cd "$BUILD"
git clone --depth 1 --branch 2.22.0 https://github.com/intel/libva.git libva
cd libva
meson setup build --cross-file "$CROSSFILE" \
  --default-library=shared \
  -Ddisable_drm=false \
  -Dwith_x11=no -Dwith_glx=no -Dwith_wayland=no
DESTDIR="$prefix_dir" ninja -C build install
echo "libva installed"
echo "===== create unversioned .so symlinks (mirror ffmpeg pattern) ====="
cd "$prefix_dir/lib"
for p in libva.so.2 libva-drm.so.2 libdrm.so.2 libdrm_intel.so.1; do
  ln -sf "$p" "${p%%.so*}.so"
done
ls -l libva*.so* libdrm*.so*
echo "===== copy device driver + igdgmm into prefix lib ====="
cp /mnt/e/Qin/ai/redroid_player/build_assets/iHD_drv_video.so "$prefix_dir/lib/"
cp /mnt/e/Qin/ai/redroid_player/build_assets/libigdgmm.so "$prefix_dir/lib/"
echo "===== verify pkgconfig ====="
ls "$prefix_dir/lib/pkgconfig/" | grep -E "libva|libdrm"
echo "ALL DONE"
