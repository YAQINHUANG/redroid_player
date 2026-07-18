#!/usr/bin/env python3
import subprocess
import os

ADB = r"D:\Dev\Android\sdk\platform-tools\adb.exe"
DEVICE = "192.168.192.159:5555"
CDIR = r"e:\Qin\ai\redroid_player"

def adb_shell(cmd):
    full_cmd = [ADB, "-s", DEVICE, "shell"] + cmd
    print(f">>> adb shell {' '.join(cmd)}")
    result = subprocess.run(full_cmd, capture_output=True, text=True)
    print(result.stdout)
    if result.stderr:
        print("STDERR:", result.stderr)
    return result.stdout

def adb_logcat_filter():
    print(">>> adb logcat -d (filtering VA-API keywords)")
    cmd = [ADB, "-s", DEVICE, "logcat", "-d"]
    result = subprocess.run(cmd, capture_output=True, text=True)
    lines = result.stdout.split('\n')
    keywords = ["vaapi", "libva", "ihd", "hwdec", "using software", "failed to start", "drm", "va_", "VA-API", "VAAPI", "hardware", "vdpau"]
    matched = []
    for line in lines:
        lower = line.lower()
        for kw in keywords:
            if kw in lower:
                matched.append(line)
                break
    print(f"匹配到 {len(matched)} 行相关日志:")
    print("="*80)
    for line in matched:
        print(line.rstrip())
    print("="*80)
    return matched

def main():
    print("=== Step i: 收集VA-API初始化日志 ===")
    logcat_output = adb_logcat_filter()
    print()

    print("=== Step j: 检查/dev/dri/设备 ===")
    adb_shell(["ls", "-la", "/dev/dri/"])
    print()

    print("=== Step j: vainfo (VA-API环境检测) ===")
    vainfo_cmd = "LIBVA_DRIVER_NAME=iHD LIBVA_DRIVERS_PATH=/vendor/lib64/dri vainfo 2>&1"
    adb_shell(["sh", "-c", vainfo_cmd])
    print()

    print("=== 额外检查: 系统内vainfo ===")
    adb_shell(["which", "vainfo"])
    adb_shell(["ls", "-la", "/vendor/lib64/dri/"])
    print()

    log_file = os.path.join(CDIR, "build_output", "vaapi_logcat.txt")
    with open(log_file, 'w', encoding='utf-8') as f:
        f.write('\n'.join(logcat_output))
    print(f"日志已保存到: {log_file}")

if __name__ == "__main__":
    main()
