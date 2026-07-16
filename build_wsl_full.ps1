# WSL 全量 native 构建（必须用 Ubuntu 发行版，不能用默认 docker-desktop）
# 用法: .\build_wsl_full.ps1
$ErrorActionPreference = "Stop"
$repo = Split-Path -Parent $MyInvocation.MyCommand.Path

Write-Host "=== WSL full build (Ubuntu) ===" -ForegroundColor Cyan
Write-Host "Tip: default WSL is docker-desktop (no bash). Always use -d Ubuntu."

wsl -d Ubuntu -- bash -c "sed -i 's/\r$//' /mnt/e/Qin/ai/redroid_player/build_wsl_local.sh /mnt/e/Qin/ai/redroid_player/build_assets/wsl_gradle_only.sh && bash /mnt/e/Qin/ai/redroid_player/build_wsl_local.sh"

if ($LASTEXITCODE -ne 0) {
    Write-Host "ndk-build step failed, trying gradle-only..." -ForegroundColor Yellow
    wsl -d Ubuntu -- bash -c "sed -i 's/\r$//' /mnt/e/Qin/ai/redroid_player/build_assets/wsl_gradle_only.sh && bash /mnt/e/Qin/ai/redroid_player/build_assets/wsl_gradle_only.sh"
}

$apk = Join-Path $repo "build_output\app-default-x86_64-wsl-debug.apk"
if (Test-Path $apk) {
    Write-Host "APK ready: $apk" -ForegroundColor Green
    Write-Host "Install: adb install -r $apk  (uninstall first if signature mismatch)"
} else {
    Write-Host "APK not found at $apk" -ForegroundColor Red
    exit 1
}
