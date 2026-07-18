@echo off
set ADB=D:\Dev\Android\sdk\platform-tools\adb.exe
set CDIR=e:\Qin\ai\redroid_player

echo === Step a: Connect to device ===
%ADB% connect 192.168.192.159:5555
echo.

echo === Step b: Uninstall old mpv ===
%ADB% uninstall is.xyz.mpv
echo.

echo === Step c: Install new VA-API APK ===
%ADB% install "%CDIR%\build_output\mpv-android-x86_64-vaapi-debug.apk"
echo.
