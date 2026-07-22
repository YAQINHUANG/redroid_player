#!/bin/bash
# 修复 VAAPI 依赖安装：meson 未生成 versioned .so，手动复制并创建符号链接
set -e

PREFIX_LIB="$HOME/build/mpv-android/buildscripts/prefix/x86_64/lib"
BUILD=/tmp/vaapi_build

echo "===== before fix ====="
ls -la "$PREFIX_LIB" | grep -E 'libva|libdrm'

# 复制无版本号 .so 为带版本号
cp -f "$BUILD/libva/build/va/libva.so"      "$PREFIX_LIB/libva.so.2"
cp -f "$BUILD/libva/build/va/libva-drm.so"  "$PREFIX_LIB/libva-drm.so.2"
cp -f "$BUILD/libdrm/build/libdrm.so"       "$PREFIX_LIB/libdrm.so.2"
cp -f "$BUILD/libdrm/build/intel/libdrm_intel.so" "$PREFIX_LIB/libdrm_intel.so.1"

# 重新创建符号链接（指向带版本号的）
cd "$PREFIX_LIB"
ln -sf libva.so.2          libva.so
ln -sf libva-drm.so.2      libva-drm.so
ln -sf libdrm.so.2         libdrm.so
ln -sf libdrm_intel.so.1   libdrm_intel.so

echo "===== after fix ====="
ls -la "$PREFIX_LIB" | grep -E 'libva|libdrm'

echo "===== verify ELF ====="
file libva.so.2 libva-drm.so.2 libdrm.so.2 libdrm_intel.so.1

echo "===== verify symbols ====="
nm -D libva.so.2 | grep -E "vaInitialize|vaTerminate" | head -5
nm -D libdrm.so.2 | grep -E "drmOpen|drmClose" | head -5

echo "ALL DONE"
