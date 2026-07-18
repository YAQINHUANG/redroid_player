#!/usr/bin/env python3
import zipfile
import os
import sys

APK_PATH = r"e:\Qin\ai\redroid_player\build_output\mpv-android-x86_64-vaapi-debug.apk"
EXPECTED_SO = {
    "libva.so",
    "libva-drm.so",
    "libdrm.so",
    "libdrm_intel.so",
    "iHD_drv_video.so",
    "libigdgmm.so",
    "libmpv.so",
    "libc++_shared.so",
}

def main():
    print("=== APK .so 文件验证 ===")
    print(f"APK路径: {APK_PATH}")
    print(f"APK大小: {os.path.getsize(APK_PATH) / (1024*1024):.2f} MB")
    print()

    x86_64_so = []
    all_libs = []
    with zipfile.ZipFile(APK_PATH, 'r') as zf:
        for name in zf.namelist():
            if name.startswith('lib/'):
                all_libs.append(name)
                if 'x86_64' in name and name.endswith('.so'):
                    x86_64_so.append(name)

    print(f"lib/ 目录下总文件数: {len(all_libs)}")
    print(f"x86_64 .so 文件数: {len(x86_64_so)}")
    print()

    print("=== x86_64 .so 列表 ===")
    so_basenames = set()
    for so_path in sorted(x86_64_so):
        basename = os.path.basename(so_path)
        so_basenames.add(basename)
        size_info = ""
        with zipfile.ZipFile(APK_PATH, 'r') as zf:
            info = zf.getinfo(so_path)
            size_info = f" ({info.file_size / 1024:.1f} KB)"
        print(f"  {basename}{size_info}")
    print()

    print("=== 预期VA-API相关库检查 ===")
    missing = []
    for expected in EXPECTED_SO:
        status = "✓" if expected in so_basenames else "✗ 缺失"
        if expected not in so_basenames:
            missing.append(expected)
        print(f"  {status} {expected}")
    print()

    av_libs = [s for s in so_basenames if s.startswith('libav')]
    print(f"=== FFmpeg相关库 ({len(av_libs)}个) ===")
    for lib in sorted(av_libs):
        print(f"  {lib}")
    print()

    print("=== 结果汇总 ===")
    print(f"总x86_64 .so数量: {len(x86_64_so)}")
    if missing:
        print(f"缺失的预期库: {missing}")
        sys.exit(1)
    else:
        print("所有预期VA-API库均存在 ✓")
        print("验证通过")

if __name__ == "__main__":
    main()
