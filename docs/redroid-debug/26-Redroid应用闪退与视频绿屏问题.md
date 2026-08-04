# Redroid 应用闪退与视频绿屏问题

**修订历史:**

- V1 (2026-07-14): 补充既有调试文档的修订历史记录，内容保持不变。
- V2 (2026-07-14): 更新§2.1根因分析（详见[27号文档](27-Redroid抖音绿线问题深度调研与解决方案.md)）：Mesa YUV bug仅影响SurfaceView路径，TextureView路径正常；新增抖音正式版测试结论（正式版无绿线）。

> 适用：redroid 已装好 GApps、Play 商店可用，但具体 App 出现「打开闪退」「播放视频绿线/彩条」等场景。

---

## 0. 诊断三板斧

连上设备后，先定位是 **native 崩溃** 还是 **渲染问题**。

```bat
:: 1. 看设备支持的 ABI
adb shell getprop ro.product.cpu.abilist

:: 2. 抓取某个 App 崩溃栈（以 com.twitter.android 为例）
adb logcat -c
adb shell am start -n com.twitter.android/.StartActivity
adb logcat -d | grep -iE "FATAL EXCEPTION|AndroidRuntime|has died|UnsatisfiedLink|libyoga"

:: 3. 看当前视频编解码器与 GPU 后端
adb shell dumpsys media.codec
adb shell getprop ro.hardware.egl
adb shell getprop ro.hardware.vulkan
```

---

## 1. X (Twitter) 打开闪退

### 1.1 现象与根因

- 已安装 X，但点击后约几秒闪退。
- `logcat` 出现：

```text
java.lang.UnsatisfiedLinkError: dlopen failed: library "libyoga.so" not found
    at com.facebook.yoga.YogaNative.<clinit>(...)
```

**根因**：X 最新版已**不再在 `config.x86_64.apk` 中携带原生库**（很多 App 都如此），仅保留 `config.arm64_v8a.apk` 含 `libyoga.so` 等 native 库。若只装了 x86_64 分包或 base.apk，启动时 SoLoader 找不到 `libyoga.so` 即崩溃。

redroid（x86_64 + `libndk_translation.so`）是**能跑 arm64 App** 的，因此应安装 arm64 分包。

### 1.2 修复命令

用项目脚本自动下载完整 XAPK 并选择 arm64 分包安装，同时把安装来源伪装成 Play 商店：

```bat
python docs/redroid-debug/install_apk_as_play.py com.twitter.android 192.168.192.159:5555
```

等价手动命令：

```bat
adb connect 192.168.192.159:5555
adb uninstall com.twitter.android

:: 在 x_extract 目录下执行，确保含 base + arm64 + 语言/密度 分包
adb install-multiple -r -i com.android.vending ^
  com.twitter.android.apk config.arm64_v8a.apk config.en.apk config.mdpi.apk
```

### 1.3 验证

```bat
adb shell pidof com.twitter.android
adb shell dumpsys package com.twitter.android | findstr installerPackageName
:: 应显示 installerPackageName=com.android.vending
adb logcat -d | grep -iE "libyoga|UnsatisfiedLink|FATAL EXCEPTION"
:: 不应再出现这些关键字
```

### 1.4 通用规则

若其他 App 也报 `UnsatisfiedLinkError` 或 `dlopen failed: library "..." not found`，优先：

1. 重新用 arm64_v8a 分包安装；
2. 安装来源伪装为 `com.android.vending`（若 App 有 PairIP / LicenseCheck 保护）；
3. 确认 `/data` 已持久化，否则每次重装后账号数据丢失。

---

## 2. 抖音火山版（及其他视频 App）播放视频绿线/彩条

### 2.1 现象与根因

- 抖音火山版（`com.ss.android.ugc.live`）、VLC 等播放视频时画面是**绿线、绿屏、彩条测试图**。
- `logcat` 中能看到 App 自己的解码器（如 `ByteVC1_dec`）已创建，但画面仍异常。

**根因**：redroid 标准镜像中，Android 的 `SoftwareRenderer` 在 Mesa 上协商 YUV 缓冲区（如 `HAL_PIXEL_FORMAT_YV12`），而 Mesa 无法正确把 YUV 纹理映射到屏幕上，导致视频帧被渲染成绿色伪影或彩条。

> **🔍 V2 更新**：经过对抖音火山版/极速版/正式版三版本控制变量对比测试，根因已进一步明确为 **Mesa YUV 采样 bug × SurfaceView 渲染路径**的叠加问题。抖音正式版（使用 TextureView，App 内完成 YUV→RGB 转换）在同一 Mesa 环境下播放完全正常。详细对比测试、根因更新和解决方案优先级排序见 [27-Redroid抖音绿线问题深度调研与解决方案.md](27-Redroid抖音绿线问题深度调研与解决方案.md)。

这是 **redroid 官方已知问题**，需要框架层补丁（强制使用 `HAL_PIXEL_FORMAT_RGBA_8888`）。参考：

- [redroid-patches: Video Rendering Workarounds](https://zread.ai/remote-android/redroid-patches/12-video-rendering-workarounds)
- [regulad/redroid-script](https://github.com/regulad/redroid-script)（提供预打好补丁的镜像）

> ⚠️ 这不是某个 App 的 bug，也不是 `media_codecs.xml` 能解决的。Android 系统本身必须被 patched。

### 2.2 根治方案：换已打好视频补丁的 redroid 镜像

`regulad/redroid-script` 提供预编译镜像，已包含 `SoftwareRenderer` YUV 绕过和 OMX 软件解码器恢复补丁。可直接从 Docker 仓库拉取：

```bash
# 镜像仓库（项目说明见 https://github.com/regulad/redroid-script）
cr.regulad.xyz/redroid/redroid
```

**可用的 amd64（x86_64）预编译标签（写稿时）**：

```text
14.0.0_64only_patched_mindthegapps-latest
15.0.0_64only_patched_mindthegapps-latest   # arm64 only
```

> ⚠️ **Android 13 没有预编译 patched 镜像**（regulad 仅提供 11 / 12 / 14 / 15）。
> 因此「直接换预编译 patched 镜像」这条路，对你（Android 13）必然等于升到 14 →
> **跨大版本 → /data 不兼容 → 谷歌账号与已装 App 全部丢失**。这条路对你不成立，
> 除非你接受升 Android 14（见 §2.3，需重新注册 GApps、重装软件）。

（注：14 的 patched 镜像内置 MindTheGapps，无需再手动刷 GApps；但 GSF ID 在 /data，
升 14 后 GMS 缓存可能不兼容，需按 §2.3 第 5 步清三个包数据并重启。）

### 2.3 在 redroid 宿主机上的操作步骤

> 请在运行 redroid 容器的**那台主机**上执行（不是本 Windows 侧）。若该主机也是这台机器，可直接运行；否则把下面命令复制过去。

1. **确认当前容器配置**（保留 `/data` 卷、端口、内核参数）：

```bash
docker ps --filter "ancestor=redroid/redroid" --format "table {{.ID}}\t{{.Image}}\t{{.Names}}\t{{.Ports}}"
REDCID=$(docker ps --filter "ancestor=redroid/redroid" -q)
docker inspect $REDCID | jq -r '.[0].Config.Labels, .[0].HostConfig.Binds, .[0].HostConfig.PortBindings, .[0].Config.Cmd'
```

<!-- markdownlint-disable MD029 -->

2. **停止并备份容器**（可选，但推荐）：

```bash
docker stop $REDCID
docker rename $REDCID redroid13_backup
```

3. **拉取并启动 patched Android 14 镜像**：

```bash
# 假设原容器把宿主机 ~/redroid-data 挂载到 /data
DATA_VOL="$HOME/redroid-data"

# 拉取镜像
docker pull cr.regulad.xyz/redroid/redroid:14.0.0_64only_patched_mindthegapps-latest

# 用与原容器一致的端口、参数启动（按需调整）
docker run -d --name redroid14 --privileged \
  -v "$DATA_VOL:/data" \
  -p 192.168.192.159:5555:5555 \
  cr.regulad.xyz/redroid/redroid:14.0.0_64only_patched_mindthegapps-latest \
  androidboot.redroid_width=1080 \
  androidboot.redroid_height=1920 \
  androidboot.redroid_fps=60 \
  androidboot.redroid_gpu_mode=guest
```

> ⚠️ 注意：把 `-p 192.168.192.159:5555:5555` 换成你实际需要的绑定方式。如果原容器是 `-p 5555:5555`，请保持一致。

4. **确认新设备在线**（在 Windows 侧）：

```bat
adb connect 192.168.192.159:5555
adb shell getprop ro.build.version.release
adb shell getprop ro.hardware.egl
adb shell dumpsys media.codec | grep -iE "decoder|avc|hevc"
```

若显示 `egl` 仍为 Mesa、且 `media.codec` 能看到软件解码器，说明补丁生效。

5. **GApps 是否需要重新注册？**

- `/data` 挂载保留 ⇒ GSF 数据库和 Play 服务数据都在，**通常无需重新注册**。
- 若 Android 13→14 导致 GMS 缓存不兼容，可清三个包数据并重启：

```bat
adb shell pm clear com.android.vending
adb shell pm clear com.google.android.gms
adb shell pm clear com.google.android.gsf
adb reboot
```

- 如果 GSF ID 变了，再用 `get_gsf_id.py` 取新 ID，到 <https://www.google.com/android/uncertified/> 重新提交。

<!-- markdownlint-enable MD029 -->

### 2.4 如果坚持使用 Android 13

若必须使用 Android 13，可用 `regulad/redroid-script` 自行构建一个带视频补丁的 Android 13 镜像：

```bash
git clone https://github.com/regulad/redroid-script.git --depth 1
cd redroid-script
python3 -m venv venv && source venv/bin/activate
pip install -r requirements.txt

# 以 Android 13 + MindTheGapps 构建 patched 镜像
python3 -m rds \
  --redroid-image redroid/redroid \
  --android 13.0.0-latest \
  --architecture amd64 \
  --gapps mindthegapps
```

> 这是 Docker 构建，不需要完整 AOSP 编译，但仍需宿主机磁盘空间和网络。

### 2.5 临时/不可行的方案

| 方案 | 结论 |
| ------ | ------ |
| 修改 `media_codecs.xml` | 无效。green line 是 YUV→surface 渲染问题，不是解码器缺失。 |
| `setprop debug.stagefright.ccodec 0` | 对 抖音 无效。抖音用自家 `ByteVC1` 解码器，不经过系统 MediaCodec。 |
| 应用内关硬件解码（抖音） | 抖音无入口，root 原因在系统层，App 内改不了。 |
| 应用内关硬件解码（VLC） | **可行**：VLC → 设置 → 视频 → 硬件加速 →「禁用」，强制软件 YUV→RGB，可绕过绿线（仅 VLC 生效，抖音无效）。 |

> 关于「切换 GPU 模式（guest / swiftshader）」：见 §2.6 路线 B，它是**可逆、保 /data** 的最低成本尝试，不是「不可行」。

### 2.6 不换镜像、不丢数据的修法（✅ 已实测本机 `/system` 可写）

本机 redroid 是 `test-keys` / `ro.debuggable=1`，实测 `adb remount` 后 `/system/lib64` **可写**。
因此**完全不需要换镜像**也能修绿线，下面按「丢数据风险」从低到高排列三条路线：

#### 路线 A：切换 GPU 模式（最省事，可逆，保 /data）— 推荐先试

绿线是 Mesa 上 YUV 协商失败。把容器**重启**为 non-Mesa 模式（guest / swiftshader），
gralloc 换成 redroid 自带实现，YUV 可能被正确处理。**只改容器启动参数、重启容器，/data 完全保留**，
GApps 仍在当前 /system，谷歌/软件全部不动。失败可随时切回 mesa。

在 redroid 宿主机上，把原 `docker run` 的 `androidboot.redroid_gpu_mode` 改为 `guest`（或 `swiftshader`）后重启容器：

```bash
# 在宿主机：停旧容器（/data 卷保留），用 guest 模式重建
docker stop redroid13 && docker rm redroid13
docker run -d --name redroid13 --privileged \
  -v "$HOME/redroid-data:/data" -p 192.168.192.159:5555:5555 \
  redroid/redroid:13.0.0-latest \
  androidboot.redroid_gpu_mode=guest \
  ro.product.cpu.abilist=x86_64,arm64-v8a \
  ro.enable.native.bridge.exec=1 ro.dalvik.vm.native.bridge=libndk_translation.so
```

> 注意保留原容器的 `-v /data`、`-p`、native bridge 等参数（用 `docker inspect` 取，见 §2.3）。
> 风险：guest/swiftshader 性能低于 Mesa，且个别场景可能闪屏；可逆。

#### 路线 B：只推一个打过补丁的系统库（`adb remount` + push）— 需从源头正确构建

> ⚠️ **已验证：对运行中的库做「二进制盲打补丁」不可行，已放弃（设备未改动）。**
> 实测依据（仅分析本地备份 `libstagefright.so.orig`，**未触碰设备**）：
>
> 1. 该库 **stripped + PIC**，`resetFormatIfChanged` 函数名被剥，且 `"color-format"`
>    字符串走常量池间接寻址，**无法可靠锚定补丁点**；
> 2. `HAL_PIXEL_FORMAT_YCbCr_420_888` 数值为 **`0x21`**，它与 `HAL_PIXEL_FORMAT_BLOB`
>    是**同一个值（33）**，`libstagefright.so` 内 `0x21` 立即数共出现 **29 处**，语义高度重载；
> 3. 最「显眼」的 0x21 簇（VA `0x114100-0x114320`）经反汇编确认是**缓冲区大小/跨距计算器**
>    （`mov ebx,0x21` / `cmp al,0x21` 喂给逐像素字节累加器），**并非** format 选择逻辑——
>    盲改这里会破坏视频 buffer 分配 → 媒体管线崩溃；
> 4. 即使补丁点找对、改对了，**抖音火山版用自带 `ByteVC1` 解码器 + 自己的 GL YUV→RGB 路径**，
>    未必经过框架 `SoftwareRenderer`，补丁可能对抖音**无效**。
>
> 结论：「外科手术式」二进制 patch 风险收益比极差，**不应尝试**。

**唯一可行的 B 路径 = 从源头构建匹配的 patched `.so`**（不是盲打）：

1. 在 redroid 宿主机用 `regulad/redroid-script` 构建带视频补丁的 Android 13 镜像
   （Docker 构建，非完整 AOSP 编译；当前 regulad 未提供预编译 13，需自建），
   从构建产物里提取 `libstagefright.so`；
2. 本机（Windows 侧，有 adb）执行：

```bat
adb connect 192.168.192.159:5555
adb root
adb remount
:: 先备份原库（回退用），再推匹配版本的 patched lib
adb pull /system/lib64/libstagefright.so ./libstagefright.so.bak
adb push libstagefright_patched.so /system/lib64/libstagefright.so
adb reboot
```

> ⚠️ 该路径代价高（宿主机构建）、且对抖音**疗效不确定**（见上第 4 点）。优先试 **路线 A**。
> 本地备份 `downloads/lib_backup/libstagefright.so.orig` 仅供回退保险，未使用、未推送。

#### 路线 C：升 Android 14 patched 镜像 — 会丢 /data，不推荐

即 §2.2/§2.3，跨大版本导致 /data 不兼容，谷歌与软件需重来。仅在你**愿意升 Android 14** 时考虑。

#### 路线对比

| 路线 | 换镜像 | 丢 /data | 丢 GApps | 难度 | 可逆 |
| ------ | -------- | ---------- | ---------- | ------ | ------ |
| A GPU 模式切换 | 否（仅重启容器） | 否 | 否 | 低 | 是 |
| B 推 patched 库 | 否 | 否 | 否 | 中（需匹配 .so） | 是（有备份） |
| C 升 14 patched | 是 | 是 | 否（14 镜像内置） | 高 | 否 |

> 结论：**A 或 B 都能做到「不换镜像、不丢数据」**。建议先试 A（改一行启动参数），
> 不行再上 B（推库）。都不想动镜像时就用 VLC 的「禁用硬件加速」先看视频。

---

## 3. 通用工具

### 3.1 `install_apk_as_play.py`

位置：`docs/redroid-debug/install_apk_as_play.py`

用法：

```bat
python docs/redroid-debug/install_apk_as_play.py <package_name> [redroid_ip:port]
```

它会自动：

1. 从 APKPure 下载 XAPK；
2. 解压所有 split APK；
3. 如果同时存在多个 ABI 分包，**优先选择 `arm64_v8a`**；
4. 卸载旧版后，用 `-i com.android.vending` 伪装 Play 来源安装；
5. 验证 `installerPackageName=com.android.vending`。

### 3.2 快速确认 native 库是否到位

```bat
adb shell pm path com.example.app
adb shell find /data/app -path "*com.example.app*" -name "*.so" | head
```

若看到 `lib/arm64-v8a/libxxx.so` 在 apk 内（`extractNativeLibs=false` 时代不抽到 lib 目录），说明分包已安装；
若完全没有任何 `.so`，说明缺 ABI 分包。

---

## 4. 已验证案例

| App | 问题 | 根因 | 解法 |
| ----- | ------ | ------ | ------ |
| Grok (`ai.x.grok`) | Play 商店不兼容 / 旁加载后秒退 | PairIP LicenseCheck 校验 `installerPackageName`；Grok 只有 arm64 构建 | 用 `install_apk_as_play.py` 安装 arm64 XAPK，伪装 `com.android.vending` |
| X (`com.twitter.android`) | 打开闪退，`libyoga.so not found` | X 的 x86_64 分包无 native 库，缺 arm64 分包 | 同上，强制安装 arm64 版本 |
| 抖音火山版 (`com.ss.android.ugc.live`) / VLC | 视频绿线、彩条 | redroid 标准镜像 Mesa YUV 渲染 bug | 换 `regulad/redroid-script` 的 `patched` 镜像（含 SoftwareRenderer 补丁） |

---

## 5. 相关文件

- `docs/redroid-debug/25-Redroid谷歌设备注册与GApps集成.md` — GSF 注册流程。
- `docs/redroid-debug/get_gsf_id.py` — 取 GSF ID（换 patched 镜像后若需要重新注册）。
- `docs/redroid-debug/install_apk_as_play.py` — 旁加载 + 伪装 Play 来源安装。
- `docs/redroid-debug/video_corruption_color_bars.png` — 本机 VLC 视频彩条证据。
