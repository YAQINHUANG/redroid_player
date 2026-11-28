#!/usr/bin/env bash
set -euo pipefail

# Prepare the x86_64 Android native prefix before running buildall.sh.
if [[ $# != 3 ]]; then
    printf 'Usage: %s NDK_R29_DIR NEW_NATIVE_PREFIX NEW_BUILD_DIR\n' "$0" >&2
    exit 2
fi

ndk=$(realpath "$1")
prefix=$(realpath -m "$2")
work=$(realpath -m "$3")
lock=$(dirname "$(realpath "$0")")/stage01-vaapi-inputs.json
jobs=${STAGE01_JOBS:-4}
toolchain="$ndk/toolchains/llvm/prebuilt/linux-x86_64/bin"
if ! grep -Fxq 'Pkg.Revision = 29.0.14206865' "$ndk/source.properties" ||
        [[ ! -x "$toolchain/x86_64-linux-android23-clang" ]]; then
    echo 'Expected Linux x86_64 Android NDK 29.0.14206865' >&2
    exit 2
fi
if [[ ! "$jobs" =~ ^[1-9][0-9]*$ ]]; then
    echo 'STAGE01_JOBS must be a positive integer' >&2
    exit 2
fi
if [[ "$prefix" == "$work" || "$prefix" == "$work/"* || "$work" == "$prefix/"* ]]; then
    echo 'Native prefix and build directory must be separate' >&2
    exit 2
fi
for dir in "$prefix" "$work"; do
    if [[ -e "$dir" || -L "$dir" ]]; then
        printf 'Refusing existing directory: %s\n' "$dir" >&2
        exit 2
    fi
done
for tool in curl meson ninja pkg-config python3; do
    command -v "$tool" >/dev/null
done

mkdir -p "$prefix" "$work/src"
ln -s . "$prefix/usr"
ln -s . "$prefix/local"
export PATH="$toolchain:$PATH"
unset CC CXX CFLAGS CXXFLAGS CPPFLAGS LDFLAGS PKG_CONFIG_PATH
export PKG_CONFIG_LIBDIR="$prefix/lib/pkgconfig"
export PKG_CONFIG_SYSROOT_DIR="$prefix"

python3 - "$lock" "$work" <<'PY'
import hashlib
import json
import pathlib
import subprocess
import sys

lock, work = map(pathlib.Path, sys.argv[1:])
inputs = json.loads(lock.read_text())
if inputs.pop("schema") != 1:
    raise SystemExit("Unsupported VA-API source lock schema")
for name, source in inputs.items():
    archive = not name.endswith(".so")
    path = work / (name + ".tar" if archive else name)
    subprocess.run(["curl", "--fail", "--location", "--silent", "--show-error",
                    "--retry", "2", "--max-time", "120", "--proto", "=https",
                    "--output", str(path), source["url"]], check=True)
    with path.open("rb") as stream:
        digest = hashlib.file_digest(stream, "sha256").hexdigest()
    if digest != source["sha256"]:
        raise SystemExit(f"{name}: SHA-256 mismatch ({digest})")
    print(f"Verified {name} SHA-256 {digest}", flush=True)
    if archive:
        destination = work / "src" / name
        destination.mkdir()
        subprocess.run(["tar", "-xf", str(path), "-C", str(destination),
                        "--strip-components=1", "--no-same-owner"], check=True)
PY

cat > "$work/android.cross" <<'CROSS'
[binaries]
c = 'x86_64-linux-android23-clang'
cpp = 'x86_64-linux-android23-clang++'
ar = 'llvm-ar'
strip = 'llvm-strip'
pkg-config = 'pkg-config'
[host_machine]
system = 'android'
cpu_family = 'x86_64'
cpu = 'x86_64'
endian = 'little'
[built-in options]
c_link_args = ['-Wl,-z,max-page-size=16384']
CROSS
# libpciaccess selects its sysfs backend by Meson host system, while the compiler still targets Android.
sed "s/system = 'android'/system = 'linux'/" "$work/android.cross" > "$work/sysfs.cross"

compile() {
    local component=$1 machine=$2
    shift 2
    local build="$work/build-$component"
    meson setup "$build" "$work/src/$component" --wrap-mode=nodownload \
        --prefix=/usr/local --libdir=lib --buildtype=release --cross-file="$work/$machine.cross" "$@"
    meson compile -C "$build" -j "$jobs"
    DESTDIR="$prefix" meson install -C "$build" --no-rebuild
}

# Static libpciaccess keeps an extra runtime SONAME out of the APK closure.
compile libpciaccess sysfs --default-library=static -Dzlib=disabled
compile libdrm android --default-library=shared -Dauto_features=disabled -Dintel=enabled -Dtests=false
compile libva android --default-library=shared -Ddisable_drm=false \
    -Dwith_x11=no -Dwith_glx=no -Dwith_wayland=no -Dwith_win32=no
install -m 0644 "$work/iHD_drv_video.so" "$work/libigdgmm.so" "$prefix/lib/"

pkg-config --exists libva libva-drm libdrm libdrm_intel
for library in libdrm.so libdrm_intel.so libva.so libva-drm.so libigdgmm.so iHD_drv_video.so; do
    elf="$prefix/lib/$library"
    llvm-readelf -h "$elf" | grep -Fq 'Advanced Micro Devices X86-64'
    llvm-readelf -d "$elf" | grep -Fq "Library soname: [$library]"
done
(cd "$prefix" && sha256sum lib/{libdrm.so,libdrm_intel.so,libva.so,libva-drm.so,libigdgmm.so,iHD_drv_video.so})
