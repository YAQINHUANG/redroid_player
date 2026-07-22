#!/bin/bash
# 初始化 ~/build/mpv-android/buildscripts/prefix/x86_64/ 实际目录 + crossfile.txt
set -e

PREFIX_DIR="$HOME/build/mpv-android/buildscripts/prefix/x86_64"

# 如果是悬空符号链接，删除
if [ -L "$PREFIX_DIR" ] && [ ! -d "$PREFIX_DIR" ]; then
    echo "Removing dangling symlink: $PREFIX_DIR"
    rm "$PREFIX_DIR"
fi

# 创建实际目录
mkdir -p "$PREFIX_DIR"
cd "$PREFIX_DIR"

# 创建 usr/local 平坦结构符号链接
[ -e usr ] || ln -s . usr
[ -e local ] || ln -s . local

# 生成 crossfile.txt（x86_64 配置）
cat > crossfile.txt <<'CROSSFILE'
[built-in options]
buildtype = 'release'
default_library = 'static'
wrap_mode = 'nodownload'
prefix = '/usr/local'
[binaries]
c = 'x86_64-linux-android23-clang'
cpp = 'x86_64-linux-android23-clang++'
ar = 'llvm-ar'
nm = 'llvm-nm'
strip = 'llvm-strip'
pkgconfig = 'pkg-config'
pkg-config = 'pkg-config'
[host_machine]
system = 'android'
cpu_family = 'x86_64'
cpu = 'x86_64-linux-android'
endian = 'little'
CROSSFILE

echo "===== crossfile.txt created at: $PREFIX_DIR/crossfile.txt ====="
cat crossfile.txt
echo "===== prefix dir contents ====="
ls -la "$PREFIX_DIR"
