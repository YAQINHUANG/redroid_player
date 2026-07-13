@echo off
setlocal
REM ============================================================
REM  Redroid x86_64 部署脚本 (mpv-android Phase 0 POC)
REM  用途: 把本地构建的 mpv-android x86_64 APK 安装到 Redroid
REM  前置: Redroid 已启动且 adb 网络调试已开 (默认端口 5555)
REM  用法: deploy_to_redroid.bat
REM ============================================================
set ADB=D:\Dev\Android\sdk\platform-tools\adb.exe
set APK=E:\Qin\ai\redroid_player\build_output\mpv-android-x86_64-debug.apk
set REDROID=192.168.192.159:5555
set PKG=is.xyz.mpv

echo ============================================
echo [1/5] connect %REDROID%
echo ============================================
"%ADB%" connect %REDROID%

echo.
echo ============================================
echo [2/5] list devices
echo ============================================
"%ADB%" devices -l

echo.
echo ============================================
echo [3/5] install -r %APK%
echo ============================================
"%ADB%" install -r "%APK%"

echo.
echo ============================================
echo [4/5] verify package %PKG%
echo ============================================
"%ADB%" shell pm list packages | findstr /i "%PKG%"

echo.
echo ============================================
echo [5/5] launch %PKG%/.MainActivity
echo ============================================
"%ADB%" shell am start -n %PKG%/.MainActivity

echo.
echo done.
endlocal
