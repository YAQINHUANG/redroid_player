#!/bin/bash
set -e

# 路径配置
MPV_BUILD_DIR=~/build/mpv-android
LIBSMB2_SRC=~/build/libsmb2
OUTPUT_DIR=~/build/libsmb2/output
ARCH=x86_64
APILVL=23

# 加载 NDK 版本
cd "$MPV_BUILD_DIR"
. buildscripts/include/depinfo.sh
NDK_PATH="$MPV_BUILD_DIR/buildscripts/sdk/android-ndk-${v_ndk}"
TOOLCHAIN_FILE="$NDK_PATH/build/cmake/android.toolchain.cmake"
echo "=== NDK: $NDK_PATH"
echo "=== Toolchain file: $TOOLCHAIN_FILE"
test -f "$TOOLCHAIN_FILE" || { echo "错误: 找不到 NDK CMake 工具链文件"; exit 1; }

# 准备输出目录
mkdir -p "$OUTPUT_DIR"
BUILD_DIR="$LIBSMB2_SRC/_build_android_$ARCH"
rm -rf "$BUILD_DIR"
mkdir -p "$BUILD_DIR"
cd "$BUILD_DIR"

echo "=== CMake 配置 ==="
cmake "$LIBSMB2_SRC" \
    -DCMAKE_TOOLCHAIN_FILE="$TOOLCHAIN_FILE" \
    -DANDROID_ABI=$ARCH \
    -DANDROID_PLATFORM=android-$APILVL \
    -DANDROID_NDK="$NDK_PATH" \
    -DCMAKE_INSTALL_PREFIX="$OUTPUT_DIR" \
    -DCMAKE_BUILD_TYPE=Release \
    -DBUILD_SHARED_LIBS=OFF \
    -DENABLE_EXAMPLES=OFF \
    -DENABLE_TESTS=OFF \
    -DCMAKE_C_FLAGS="-O2 -fPIC"

echo "=== 编译 ==="
make -j$(nproc)

echo "=== 安装 ==="
make install

echo ""
echo "=== 编译完成，产物列表 ==="
ls -lh "$OUTPUT_DIR/lib/"
ls -lh "$OUTPUT_DIR/include/smb2/"

# 复制产物到 Windows 项目目录
echo ""
echo "=== 复制产物到 Windows 项目 build_output ==="
mkdir -p /mnt/e/Qin/ai/redroid_player/build_output/libsmb2
cp -r "$OUTPUT_DIR"/* /mnt/e/Qin/ai/redroid_player/build_output/libsmb2/
ls -lh /mnt/e/Qin/ai/redroid_player/build_output/libsmb2/lib/
echo "=== 验证静态库符号 ==="
llvm-ar t /mnt/e/Qin/ai/redroid_player/build_output/libsmb2/lib/libsmb2.a | head -20
