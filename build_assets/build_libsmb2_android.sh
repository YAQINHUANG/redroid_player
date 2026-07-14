#!/bin/bash -e
#
# libsmb2 交叉编译脚本 for Android x86_64
# POC 阶段独立构建
#

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT_DIR="$(dirname "$SCRIPT_DIR")"
LIBSMB2_SRC="$ROOT_DIR/github/libsmb2"
MPV_BUILDSCRIPTS="$ROOT_DIR/github/mpv-android/buildscripts"
OUTPUT_DIR="$ROOT_DIR/build_output/libsmb2"
ARCH="x86_64"
APILVL=23

# 加载 depinfo 获取 NDK 版本
cd "$MPV_BUILDSCRIPTS"
. ./include/depinfo.sh

ndk="$MPV_BUILDSCRIPTS/sdk/android-ndk-${v_ndk}"
toolchain=$(echo "$ndk/toolchains/llvm/prebuilt/"*)
if [ ! -d "$toolchain" ]; then
    echo "错误: 找不到 NDK toolchain，请先运行 mpv-android 的 download.sh"
    exit 1
fi
export PATH="$toolchain/bin:$ndk:$PATH"

cores=$(grep -c ^processor /proc/cpuinfo)
cores=${cores:-4}

ndk_triple=x86_64-linux-android
cc_triple=${ndk_triple}${APILVL}
export CC=${cc_triple}-clang
export CXX=${cc_triple}-clang++
export AR=llvm-ar
export RANLIB=llvm-ranlib
export CFLAGS="-O2 -fPIC"
export LDFLAGS="-Wl,-O1,--icf=safe -Wl,-z,max-page-size=16384"

echo "=== NDK 路径: $ndk"
echo "=== CC: $CC"
echo "=== 输出目录: $OUTPUT_DIR"

build_libsmb2() {
    mkdir -p "$OUTPUT_DIR"
    BUILD_DIR="$LIBSMB2_SRC/_build_android_$ARCH"
    rm -rf "$BUILD_DIR"
    mkdir -p "$BUILD_DIR"
    cd "$BUILD_DIR"

    echo "=== CMake 配置 ==="
    cmake "$LIBSMB2_SRC" \
        -DCMAKE_SYSTEM_NAME=Android \
        -DCMAKE_SYSTEM_VERSION=$APILVL \
        -DCMAKE_ANDROID_ARCH_ABI=$ARCH \
        -DCMAKE_ANDROID_NDK="$ndk" \
        -DCMAKE_C_COMPILER="$CC" \
        -DCMAKE_CXX_COMPILER="$CXX" \
        -DCMAKE_AR="$AR" \
        -DCMAKE_RANLIB="$RANLIB" \
        -DCMAKE_INSTALL_PREFIX="$OUTPUT_DIR" \
        -DCMAKE_BUILD_TYPE=Release \
        -DBUILD_SHARED_LIBS=OFF \
        -DENABLE_EXAMPLES=OFF \
        -DENABLE_TESTS=OFF \
        -DLIBKRB5=OFF \
        -DGSSAPI=OFF \
        -DCMAKE_C_FLAGS="$CFLAGS" \
        -DCMAKE_EXE_LINKER_FLAGS="$LDFLAGS"

    echo "=== 编译 ==="
    make -j$cores

    echo "=== 安装 ==="
    make install

    echo ""
    echo "=== 编译完成 ==="
    ls -lh "$OUTPUT_DIR/lib/"
    ls -lh "$OUTPUT_DIR/include/smb2/"
}

clean_libsmb2() {
    rm -rf "$LIBSMB2_SRC/_build_android_$ARCH"
    rm -rf "$OUTPUT_DIR"
    echo "已清理 libsmb2 构建产物"
}

case "${1:-build}" in
    build)
        build_libsmb2
        ;;
    clean)
        clean_libsmb2
        ;;
    *)
        echo "Usage: $0 [build|clean]"
        exit 1
        ;;
esac
