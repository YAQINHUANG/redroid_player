# 24 · WSL2/Ubuntu 构建与部署手册（mpv-android x86_64）

**修订历史:**
- V1 (2026-07-13): 初版。固化构建机结论 + 9 个坑 + 正确流程 + Redroid 部署。
- V2 (2026-07-13): 归档规则校正：修订历史移至标题后；当前实测设备口径为 Redroid x86_64 / Android 13。

**用途**：把 2026-07-13 实际踩过的坑与正确流程固化下来，供任何 agent（或人）照做即可在本项目环境复现 mpv-android x86_64 的构建、打包与部署到 Redroid。配套设计文档见 `00-索引与结论.md`（索引）、`14-技术验证APK方案.md`（Phase 0 验证）、`23-项目进度与阶段状态.md`（进度）。

---

## 0. 一句话结论

- 本机（Windows）没有 Linux 构建机；**WSL2 + Ubuntu 是本项目的 x86_64 原生代码 + APK 构建机**。
- 原生代码（libmpv/FFmpeg）与 Gradle 打包都在 WSL 内完成；**部署 / 联调 Redroid 必须回 Windows 用 `adb.exe`**（WSL 内无 adb）。
- 致命陷阱：Gradle 只打包 `src/main/jniLibs/`，而 `ndk-build` 写到 `src/main/libs/`——不处理会产出"空包"（无原生库）。用一条 `jniLibs -> libs` 符号链接解决（见第 4 节）。

---

## 1. 环境前置

- **WSL2 + Ubuntu 26.04 x86_64**（内核 `6.6.114.1-microsoft-standard-WSL2`）。若 `wsl` 被「系统级工具」安全策略禁用，需先在策略中开放；之后 `wsl -l -v` 可见 `Ubuntu`(WSL2, Stopped) + `docker-desktop`(WSL2, Running)。
- 本机 WSL 已带：gcc/make/git/python3；需 apt 装：`meson ninja pkg-config yasm autoconf gperf dos2unix openjdk-17-jdk`。
- **NDK/SDK 由项目脚本自动下载**到 `buildscripts/sdk/android-ndk-r29` 与 `android-sdk-linux`，**不依赖系统预装 NDK**（mpv-android 要求 r29）。
- **JDK**：AGP 9.1.1 需 JDK17 → `JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64`。
- 工具链缺口与本机构建可行性结论：见 `00`/`14`/`23`。

---

## 2. 正确构建流程（严格按顺序）

1. **准备源码（在 WSL 内）**：推荐在 Windows 侧 `git clone` 后 `cp -r` 进 WSL 的 `~/build/mpv-android`（**不要放在 `/mnt` 下**——跨挂载 I/O 慢且易带 CRLF）。
2. **`buildscripts/download.sh`**：装 apt 依赖 + 下载 NDK/SDK/各依赖源码。**必须先于 buildall 跑**（README 写明：`loadndk` 只检查 `sdk/android-ndk-r29` 目录是否存在，不存在即报错退出）。
3. **`buildscripts/buildall.sh --arch x86_64 mpv-android`**：编译 libmpv（x86_64）及 FFmpeg/libass/dav1d/mbedtls 等。产物 `buildscripts/prefix/x86_64/lib/libmpv.so`（约 8.2MB）。
4. **`buildscripts/scripts/mpv-android.sh build`**：脚本内部先 `PREFIX_X64=$(nativeprefix x86_64) ndk-build -C app/src/main`（增量复制 libmpv/libplayer/FFmpeg 到 `libs/x86_64`），再 `./gradlew assembleDebug`。
   - 跳过 Release 加速：`DONT_BUILD_RELEASE=1 ./buildscripts/scripts/mpv-android.sh build`。
5. **产物**：`app/build/outputs/apk/default/debug/app-default-x86_64-debug.apk`（x86_64 单 ABI）与 `app-default-universal-debug.apk`（通用）。拷回 Windows：`cp` 到 `/mnt/e/Qin/ai/redroid_player/build_output/`。

> `mpv-android.sh` 通过 `Application.mk` 的 `APP_ABI` 只构建"存在 native prefix 的架构"；只装了 x86_64 prefix 就只出 x86_64。

---

## 3. 九个坑（现象 → 原因 → 修法）

- **坑1 CRLF**：Windows `git clone` 默认 CRLF，cp 进 WSL 后 `.sh`/`.py` 带 `\r` → bash 报 `$'\r': command not found`、语法全错。修：`sudo apt install dos2unix` + `find . -name '*.sh' -exec dos2unix {} \;`（`.py` 同样处理）；`git config core.autocrlf false`。
- **坑2 apt 无 `-y`**：`download-sdk.sh` 的 `apt-get install` 无 `-y`，遇新包（如 gperf）卡 "[Y/n]" 静默中止。修：预装 `sudo apt-get install -y gperf`；并给 `download-sdk.sh` 第 16 行 `apt-get install` 加 `-y`。
- **坑3 WSL 后台静默**：`setsid bash script &` / `nohup` 在 WSL 子 shell 里不常驻（外层退出整组被回收），日志也空。修：前台同步跑（Bash 工具长 timeout），或脚本内自行 `> log 2>&1` 并用 `timeout` 包住。
- **坑4 GitHub 403（已绕行）**：WSL 内未认证 `git clone` 触发 GitHub 限流 403；`curl`/`wget` 到 release 域可用但 git 受限。修：在 **Windows 侧**用带 token 的 `git clone` 下载依赖（mpv/libplacebo/…），再 `cp -r` 进 WSL `deps/`；或 WSL 内 `wget` 下载 tarball。
- **坑5 meson 版本**：libass/fontconfig 需 meson ≥ 1.11，而发行版可能自带 1.10 → fontconfig 拒绝。修：`pip install meson==1.11.x` 到 venv，建 `/usr/local/bin/meson` 包装脚本指向 venv 的 meson，使其成为默认。
- **坑6 jniLibs→libs 打包陷阱（最关键）**：见第 4 节。
- **坑7 wsl 调用形式**：`wsl bash -c '...'` 在本机可能报 `bash: not found`（默认发行版 Stopped / 解析问题）。修：始终用 `wsl -d Ubuntu -e bash -c '...'` 显式指定发行版。
- **坑8 libplacebo 可选**：`mpv.sh` 编译命令未引用 libplacebo，目录不完整不阻断 mpv 编译；它是渲染增强，基础播放非必需，可暂跳过。
- **坑9 令牌卫生**：不要把 GitHub PAT 写进 `git config --global url.<token>@github.com/.insteadof`（会让后续所有 WSL git 操作偷偷带令牌）。构建完成后务必 `git config --global --unset` 该 key，并去 github.com **撤销（revoke）**该 PAT；同时清掉各依赖仓 `.git/config` 里 `https://<token>@github.com` 的痕迹。

---

## 4. 最关键陷阱详解：gradle 只认 `jniLibs`，ndk-build 只写 `libs`

- **现象**：`BUILD SUCCESSFUL`，但 APK 仅 ~8MB，且用 `unzip -l` / Python `zipfile` 检查 `lib/x86_64/` 为空——**0 个原生库**。
- **原因**：`app/build.gradle` 的 `splits.abi.include` 与 jniLibs 源集只看 `app/src/main/jniLibs/${abi}`；而 `ndk-build -C app/src/main` 把 `.so` 写到 `app/src/main/libs/${abi}`（NDK 默认 `NDK_APP_LIBS_OUT`）。两处不一致 → gradle 找不到库就不打进 APK。
- **修法（一条符号链接）**：在 `app/src/main` 下执行 `ln -sfn libs jniLibs`，让 `jniLibs` 指向 `libs`。之后 gradle 的 `jniLibs/x86_64` 检查通过，并把 `libs/x86_64/*.so` 全部打进 `lib/x86_64/`。
- **验证 APK 是否真的含库**（Python）：
  ```python
  import zipfile
  with zipfile.ZipFile("app-default-x86_64-debug.apk") as z:
      so = [n for n in z.namelist() if n.startswith("lib/x86_64/")]
  assert any(n.endswith("libmpv.so") for n in so), "NO NATIVE LIBS PACKAGED"
  ```
  正确产物 51MB，含 `libmpv.so`(6.7MB)、`libplayer.so`、libavcodec/format/filter/util/swresample/swscale、`libc++_shared.so` 等共 10 个 x86_64 `.so`。

---

## 5. 部署到 Redroid（Windows 侧，WSL 无 adb）

- **Redroid 设备 IP：`192.168.192.159`**（默认 adb 端口 5555）。
- 在 **Windows** 执行（WSL 内没有 adb）：
  ```bat
  D:\Dev\Android\sdk\platform-tools\adb.exe connect 192.168.192.159:5555
  D:\Dev\Android\sdk\platform-tools\adb.exe install E:\Qin\ai\redroid_player\build_output\mpv-android-x86_64-debug.apk
  D:\Dev\Android\sdk\platform-tools\adb.exe shell am start -n is.xyz.mpv/.MPVActivity
  ```
  - 端口 / Activity 按实际 Redroid 与 mpv-android 配置微调；若 adb 连不上，先在 Redroid 侧确认 `android:debuggable` 与 adb 端口已暴露。
- 部署后进入 Phase 0 实测：SMB 注入播放 + A7/A8 预览落点 + 硬解三项证据采集（见 `14-技术验证APK方案.md`）。

---

## 6. 一键复现速查（WSL 内）

```bash
cd ~/build/mpv-android
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64
export PATH=$JAVA_HOME/bin:$PWD/buildscripts/sdk/android-ndk-r29:$PATH
ln -sfn libs app/src/main/jniLibs
DONT_BUILD_RELEASE=1 ./buildscripts/scripts/mpv-android.sh build
```

> 前提是已完成 `download.sh` 与 `buildall.sh --arch x86_64`（见第 2 节）。若从零开始，先跑这两步再执行上面一段。

---

## 7. 相关文档

- `00-索引与结论.md`（索引与十大优先问题）· `14-技术验证APK方案.md`（Phase 0 验证与通过标准）· `23-项目进度与阶段状态.md`（进度）。
- 构建问题逐条时间线见 workspace 记忆 `2026-07-13.md`。

---

## 8. 实机验证结果（2026-07-13）

以下结果来自按本手册构建的产物，在 **Redroid 192.168.192.159:5555** 上实机部署、启动与播放。

| 验证项 | 结果 | 证据/命令 |
|--------|------|-----------|
| adb 连接 | ✅ | `adb.exe connect 192.168.192.159:5555` → `connected`；`devices` 显示 `redroid_x86_64` |
| APK 安装 | ✅ | `adb.exe install -r .../mpv-android-x86_64-debug.apk` → `Success` |
| 主界面启动 | ✅ | `is.xyz.mpv/.MainActivity` 正常渲染；screencap 显示主菜单（打开目录树/URL/文件选择器/设置） |
| 本地 720p H.264 播放 | ✅ | 测试片 `test_assets/sample_720p_h264.mp4` push 到 `/data/local/tmp` 后，`am start -a VIEW -d file://...` 触发 `is.xyz.mpv/.MPVActivity` 播放成功，画面为彩条测试图，播放到 EOF |
| `/dev/dri` 透传 | ✅ | 容器内 `ls /dev/dri` 可见 `card0` (226,0) 与 `renderD128` (226,128) |
| 默认硬解（MediaCodec） | ❌ | logcat 显示 `MediaCodec 0x0 failed to start`、`Both surface and native_window are NULL`，回退软件解码 |
| 默认硬解（VA-API） | ❌ | 默认构建的 `enabled features` 中无 `vaapi`，未启用 |
| 4K 硬解可行性 | ⚠️ | 硬件路径（`/dev/dri`）已通，但**必须改造 FFmpeg/mpv 构建启用 VA-API**，并确保 Redroid 容器内有 `libva` + Intel iHD 驱动；否则只能软解，无法撑 4K 高码率 |

**关键结论**：
1. 本手册构建的 mpv-android **能安装、启动、播放本地 720p H.264**，基础链路完整。
2. **默认构建不满足项目 4K 硬解目标**：MediaCodec 在 x86_64 Redroid 上不可用，VA-API 未编译进 libmpv。
3. 若选 mpv-android 作为底座，下一步是 **VA-API 改造 POC**（修改 `buildscripts/deps/mpv` 与 FFmpeg 的 meson/build 配置，启用 `vaapi`）；同时检查 Redroid 容器内是否有 `libva` 与 Intel iHD 驱动（`iHD_drv_video`）。
4. 建议同步验证 mpvKt 底座：若 mpvKt 也依赖预构建 libmpv 且未启用 VA-API，问题相同；需确认其是否支持自定义 libmpv 构建。
