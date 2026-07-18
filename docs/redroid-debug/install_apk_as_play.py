#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
在 redroid 上把 XAPK/APK 伪装成 Play 商店来源安装，用于绕过 PairIP 等 LicenseCheck。

用法：
    python install_apk_as_play.py <package_name> [redroid_ip:port]

示例：
    python install_apk_as_play.py ai.x.grok 192.168.192.159:5555
    python install_apk_as_play.py com.twitter.android 192.168.192.159:5555

逻辑：
1. 从 APKPure 下载 XAPK
2. 解压出 split APK
3. 自动选择最合适的 ABI 分包（redroid 优先 arm64_v8a，因为多数 App 已停更 x86_64 native 库）
4. 卸载旧版（保持干净）
5. adb install-multiple -i com.android.vending 重装
6. 验证 installerPackageName

注意：
- 新版 X(Twitter) 等 App 的 x86_64 分包里可能根本没有 native 库（如 libyoga.so），
  直接装 arm64_v8a 版本并依赖 redroid 的 ARM 翻译层反而更稳。
"""
import os
import re
import sys
import shutil
import subprocess
import tempfile
import zipfile
from pathlib import Path

# Windows 侧 adb 路径（按项目环境）
ADB = r"D:\Dev\Android\sdk\platform-tools\adb.exe"
APKPURE_XAPK_URL = "https://d.apkpure.com/b/XAPK/{pkg}?version=latest"

# redroid 上优先的 ABI 顺序。arm64 分包通常包含完整原生库，且 redroid 已内置 libndk_translation。
ABI_PRIORITY = ["arm64_v8a", "x86_64", "armeabi_v7a", "x86", "armeabi"]


def run(cmd, cwd=None, check=True, quiet=False):
    if not quiet:
        print(f"[cmd] {' '.join(str(c) for c in cmd)}")
    res = subprocess.run(cmd, cwd=cwd, capture_output=True, text=True)
    if res.stdout and not quiet:
        print(res.stdout, end="")
    if res.stderr and not quiet:
        sys.stderr.write(res.stderr)
    if check and res.returncode != 0:
        raise RuntimeError(f"command failed: {res.returncode}")
    return res


def ensure_adb_connect(device: str):
    run([ADB, "connect", device], check=False)


def download_apk(pkg: str, out_path: Path) -> None:
    url = APKPURE_XAPK_URL.format(pkg=pkg)
    print(f"==> 下载 {url} -> {out_path}")
    run([
        "curl", "-sL", "-A", "Mozilla/5.0 (Windows NT 10.0; Win64; x64)",
        "-o", str(out_path), url, "-w", "HTTP:%{http_code} SIZE:%{size_download}\n",
        "--max-time", "120"
    ])
    if not out_path.exists() or out_path.stat().st_size < 1000:
        raise RuntimeError("下载失败或文件过小，请检查包名与网络")


def extract_apk(xapk_path: Path, extract_dir: Path) -> list[Path]:
    print(f"==> 解压 XAPK 到 {extract_dir}")
    with zipfile.ZipFile(xapk_path) as zf:
        zf.extractall(extract_dir)
    apks = sorted(extract_dir.glob("*.apk"))
    if not apks:
        raise RuntimeError("XAPK 内未找到 apk 文件")
    print("找到 APK：", [p.name for p in apks])
    return apks


def pick_abi(apks: list[Path]) -> list[Path]:
    """
    如果 XAPK 里同时包含多个 ABI 分包，只保留优先级最高的一个。
    redroid 默认优先 arm64_v8a（libndk_translation 可翻译运行）。
    """
    abi_pattern = re.compile(r"^config\.(arm64_v8a|x86_64|armeabi_v7a|x86|armeabi)\.apk$")
    abi_apks = {p: m.group(1) for p in apks if (m := abi_pattern.match(p.name))}
    if not abi_apks:
        # 没有 ABI 分包（所有原生库都在 base.apk 里），直接全部安装
        return apks
    abi_rank = {abi: idx for idx, abi in enumerate(ABI_PRIORITY)}
    chosen_abi = min(abi_apks.values(), key=lambda a: abi_rank.get(a, 99))
    print(f"==> 选择 ABI 分包: {chosen_abi}")
    kept = [p for p in apks if p not in abi_apks or abi_apks[p] == chosen_abi]
    return kept


def install_as_play(pkg: str, apks: list[Path]):
    print(f"==> 卸载旧版 {pkg}")
    run([ADB, "uninstall", pkg], check=False)
    print("==> install-multiple -i com.android.vending")
    cmd = [ADB, "install-multiple", "-r", "-i", "com.android.vending"] + [str(p) for p in apks]
    run(cmd)


def verify_installer(pkg: str) -> str:
    res = run([ADB, "shell", f"dumpsys package {pkg} 2>/dev/null | grep installerPackageName"], check=False)
    txt = res.stdout.strip()
    print(f"==> 安装来源: {txt}")
    if "com.android.vending" not in txt:
        raise RuntimeError("installer 伪装失败，请检查权限或 adb 状态")
    return txt


def main():
    if len(sys.argv) < 2:
        print(__doc__)
        sys.exit(1)
    pkg = sys.argv[1]
    device = sys.argv[2] if len(sys.argv) > 2 else "192.168.192.159:5555"

    ensure_adb_connect(device)
    workdir = Path(tempfile.mkdtemp(prefix=f"install_as_play_{pkg}_"))
    try:
        xapk = workdir / f"{pkg}.xapk"
        download_apk(pkg, xapk)
        apks = extract_apk(xapk, workdir / "extracted")
        apks = pick_abi(apks)
        install_as_play(pkg, apks)
        verify_installer(pkg)
        print(f"\n✅ {pkg} 已伪装 Play 来源安装成功，可直接启动使用")
    finally:
        shutil.rmtree(workdir, ignore_errors=True)


if __name__ == "__main__":
    main()
