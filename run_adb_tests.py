#!/usr/bin/env python3
import subprocess
import time
import os
import sys

ADB = r"D:\Dev\Android\sdk\platform-tools\adb.exe"
DEVICE = "192.168.192.159:5555"
CDIR = r"e:\Qin\ai\redroid_player"

def adb_cmd(*args, check=True, capture_output=False):
    cmd = [ADB, "-s", DEVICE] + list(args)
    print(f">>> adb {' '.join(args)}")
    result = subprocess.run(cmd, capture_output=capture_output, text=True)
    if capture_output:
        print(result.stdout)
        if result.stderr:
            print("STDERR:", result.stderr)
    if check and result.returncode != 0:
        print(f"命令失败，返回码: {result.returncode}")
        sys.exit(1)
    return result

def main():
    print("=== Step a: 确认设备连接 ===")
    result = subprocess.run([ADB, "devices"], capture_output=True, text=True)
    print(result.stdout)
    time.sleep(1)

    print("\n=== Step d: 启动MPV主界面 ===")
    adb_cmd("shell", "am", "start", "-n", "is.xyz.mpv/.MPVActivity")
    time.sleep(3)

    print("\n=== Step e: 主界面截图 ===")
    adb_cmd("shell", "screencap", "-p", "/sdcard/mpv_main.png")
    main_png = os.path.join(CDIR, "build_output", "mpv_vaapi_main.png")
    adb_cmd("pull", "/sdcard/mpv_main.png", main_png)
    print(f"主界面截图已保存: {main_png}")
    print(f"文件大小: {os.path.getsize(main_png)} bytes")

    print("\n=== Step f: 推送测试视频 ===")
    test_video = os.path.join(CDIR, "test_assets", "generated_4k_hevc_main10_20mbps_5s.mp4")
    adb_cmd("push", test_video, "/data/local/tmp/")

    print("\n=== Step g: 启动视频播放 ===")
    adb_cmd("shell", "am", "start", "-a", "android.intent.action.VIEW",
            "-d", "file:///data/local/tmp/generated_4k_hevc_main10_20mbps_5s.mp4",
            "-t", "video/*", "-n", "is.xyz.mpv/.MPVActivity")

    print("\n=== 等待5秒播放... ===")
    time.sleep(5)

    print("\n=== Step h: 播放截图 ===")
    adb_cmd("shell", "screencap", "-p", "/sdcard/mpv_play.png")
    play_png = os.path.join(CDIR, "build_output", "mpv_vaapi_play.png")
    adb_cmd("pull", "/sdcard/mpv_play.png", play_png)
    print(f"播放截图已保存: {play_png}")
    print(f"文件大小: {os.path.getsize(play_png)} bytes")

    print("\n=== 截图步骤完成 ===")

if __name__ == "__main__":
    main()
