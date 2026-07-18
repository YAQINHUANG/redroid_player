#!/usr/bin/env python3
import subprocess
import time
import os

ADB = r"D:\Dev\Android\sdk\platform-tools\adb.exe"
DEVICE = "192.168.192.159:5555"
CDIR = r"e:\Qin\ai\redroid_player"

def adb(*args):
    cmd = [ADB, "-s", DEVICE] + list(args)
    result = subprocess.run(cmd, capture_output=True, text=True)
    return result.stdout + result.stderr

def main():
    print("=== 清空logcat ===")
    adb("logcat", "-c")
    time.sleep(0.5)

    print("=== 强制停止MPV ===")
    adb("shell", "am", "force-stop", "is.xyz.mpv")
    time.sleep(1)

    print("=== 启动播放4K HEVC视频 ===")
    adb("shell", "am", "start", "-a", "android.intent.action.VIEW",
        "-d", "file:///data/local/tmp/generated_4k_hevc_main10_20mbps_5s.mp4",
        "-t", "video/*", "-n", "is.xyz.mpv/.MPVActivity")

    print("=== 等待8秒让视频初始化和播放 ===")
    time.sleep(8)

    print("=== 抓取完整mpv日志 ===")
    logcat = subprocess.run([ADB, "-s", DEVICE, "logcat", "-d", "-s", "mpv:V"],
                            capture_output=True, text=True)
    output = logcat.stdout
    print(output)

    log_file = os.path.join(CDIR, "build_output", "mpv_full_log.txt")
    with open(log_file, 'w', encoding='utf-8') as f:
        f.write(output)
    print(f"\n完整日志保存到: {log_file}")

    print("\n=== 关键词过滤 ===")
    keywords = ["vaapi", "libva", "va_", "drm", "hwdec", "software", "failed", "egl", "opengl", "drmprime", "prime", "fd", "export"]
    for line in output.split('\n'):
        lower = line.lower()
        for kw in keywords:
            if kw in lower:
                print(line)
                break

if __name__ == "__main__":
    main()
