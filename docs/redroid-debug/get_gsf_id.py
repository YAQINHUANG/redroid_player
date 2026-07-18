#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
Redroid 谷歌设备注册 - GSF ID 提取工具 (v2, sqlite 直读版)
在 redroid 上, GSF Android ID 存于
  /data/data/com.google.android.gsf/databases/gservices.db 的 main 表, 键名 android_id
该值即 Google 未认证设备注册页 https://www.google.com/android/uncertified/ 需要的 GSF Android ID (十进制)。
注: 它与 `settings get secure android_id` (框架 Android ID, hex) 通常是不同的标识。
"""
import subprocess
import re
import time

ADB = r"D:\Dev\Android\sdk\platform-tools\adb.exe"
DEVICE = "192.168.192.159:5555"
DB = "/data/data/com.google.android.gsf/databases/gservices.db"


def adb(args, timeout=30):
    try:
        return subprocess.run([ADB] + args, capture_output=True, text=True, timeout=timeout)
    except subprocess.TimeoutExpired:
        return subprocess.CompletedProcess([ADB] + args, 1, "", "timeout")


def main():
    adb(["connect", DEVICE])
    dev = adb(["devices", "-l"])
    if DEVICE not in dev.stdout:
        print("[!] 设备不可达, 请确认 redroid 已启动且网络可达。")
        return
    print(dev.stdout.strip())

    # 需要 root 才能读 /data 与 gservices provider
    adb(["root"])
    time.sleep(2)

    # 方法1: content provider (部分 GApps 构建读不到)
    r = adb(["shell", "content", "query",
             "--uri", "content://com.google.android.gsf.gservices/get/gsf_id"])
    m = re.search(r"gsf_id=([0-9a-fA-F]+)", r.stdout or "")
    if m:
        print(f"[provider] GSF ID(hex)={m.group(1)}  十进制={int(m.group(1), 16)}")

    # 方法2: sqlite 直读 gservices.db main 表 android_id (最可靠)
    sql = f'sqlite3 {DB} "SELECT value FROM main WHERE name=\'android_id\';"'
    r2 = adb(["shell", sql])
    val = (r2.stdout or "").strip()
    if val.isdigit():
        print(f"\n>>> [GSF Android ID / 注册用] = {val}")
        print("    复制这串十进制数字到 https://www.google.com/android/uncertified/ 提交。")
    else:
        print("[!] 未在 gservices.db 找到 android_id, GApps 可能未正确初始化。val=", repr(val))

    # 框架 Android ID (备用/对照)
    r3 = adb(["shell", "settings", "get", "secure", "android_id"])
    fid = (r3.stdout or "").strip()
    print(f"\n[对照] 框架 android_id(hex) = {fid}")
    try:
        print(f"       框架 android_id(十进制) = {int(fid, 16)}  (通常≠GSF ID, 一般不要注册这个)")
    except ValueError:
        pass


if __name__ == "__main__":
    main()
