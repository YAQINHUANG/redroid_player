# Redroid 镜像版本与改版选型调研（深度）

**修订历史:**

- V1 (2026-07-14): 综合 regulad/redroid-script、官方 redroid、其他改版分支的调研，结合本项目已实测的 `13.0.0-latest` 与 `14.0.0_64only_patched_mindthegapps` 经验，给出分层选型结论。

> 目的：回答「regulad/redroid-script 和其他 redroid 改版里，哪些版本/分支适合我们」。
> 核心结论先说：**redroid 镜像版本基本不影响 4K 硬解**（硬解只取决于 mpv 的 VA-API 构建 + 容器内 libva/iHD）；
> 镜像版本/改版真正影响的是 **GMS（谷歌服务）、ARM 转译、Widevine DRM、以及绿线类渲染问题**。

---

## 1. 结论速览（TL;DR）

| 维度 | 我们的现状 | 选型建议 |
| ------ | ----------- | ---------- |
| **核心产品：mpv-android 本地/SMB 4K 播放** | 硬解未闭环（默认构建无 VA-API） | **镜像版本不是杠杆**。保持 `host` GPU 模式（需 `/dev/dri` 供 VA-API），用 mpv-android 的 `vaapi` 构建即可。任何 amd64 官方 redroid 都行。 |
| **ARM App（抖音/X/Grok）** | `13.0.0-latest` + libndk + GApps 已跑通 | 继续用官方 amd64 镜像 + 启动参数开启 libndk；GMS 用 regulad 注入或手动刷。无需为「能跑 ARM」换版本。 |
| **绿线（SurfaceView 视频 App）** | 抖音火山版/极速版在 Mesa host 下绿线 | 与镜像「patched」无关，根因是 Mesa YUV layer 采样 bug。解法：抖音正式版（TextureView）/ 切 `guest` 模式 / LSPosed。详见 §6。 |
| **Widevine（DRM 流媒体）** | 未验证 | 官方与 regulad 当前脚本**均不含** Widevine（regulad 因法律风险已移除）。需要则走 rote66 分支或手动注入。 |

**一句话**：不要指望换某个「redroid 版本」来解决 4K 卡顿或绿线；4K 硬解靠 mpv VA-API 构建，绿线靠渲染路径/模式，GMS/ARM 靠启动参数与 GApps 注入。

---

## 2. redroid 生态全景

| 仓库 | 性质 | x86_64 可用 | 注入能力（GMS / libndk / Widevine / Magisk） | 对我们的价值 |
| ------ | ------ | ------------ | ----------------------------------------------- | -------------- |
| **remote-android/redroid**（官方） | 基础镜像源 | ✅ 8.1→16，含 `_64only` | 基础镜像**已内置 libndk_translation**；无 GMS、无 Widevine | 我们当前底座（`13.0.0-latest`）。所有改版都基于它。 |
| **remote-android/redroid-patches** | 框架补丁集 | 随官方镜像生效 | 含 SoftwareRenderer YUV→RGBA 绕过、恢复 Google **软件** OMX 解码器、忽略 SELinux 等 | 官方镜像已编译进去；**不提供 Intel 硬件 MediaCodec**，只恢复软解。 |
| **regulad/redroid-script** | 镜像构建/注入工具 + 预编译仓库 | ✅（amd64 仅 14；15 仅 arm64） | 现仅注入 **GMS（MindTheGapps）+ 跨架构编译**；**已移除** libndk/houdini、Widevine、Magisk | GMS 注入最省事；但已不能「一键加 ARM 转译/Widevine」。 |
| **rote66/redroid-script-openwrt** | redroid-script 的分支 | ✅ x86_64，最高 15.0.0 | 仍保留 **libndk / houdini / Magisk / Widevine / GApps** | 想要「一个镜像包揽 GMS+转译+Widevine」时的候选（OpenWrt 取向，Ubuntu 宿主需少量适配）。 |
| **casualsnek/waydroid_script** | redroid-script 的上游 | 主要面向 waydroid，亦可 redroid | GApps / libndk / Widevine / Magisk | 另一条「全家桶」路线，但面向 waydroid 为主。 |
| **zhouziyang/libndk_translation** | 预编译 libndk | ✅ | 仅转译 | 官方镜像已含，通常无需单独拉。 |
| **CNflysky/redroid-rk3588** | RK3588（ARM）专用改版 | ❌ ARM 板 | Mali-G610 GPU 加速 + GApps + Magisk | **不适用于我们的 x86_64/Intel 环境**。 |
| **qiang/redroid-doc**（老 fork） | 旧文档/镜像说明 | ✅ | mesa3d GPU、VNC | 参考性质，版本偏旧。 |

---

## 3. 两个独立的选型维度（关键心智模型）

本项目把 redroid 用于两类**完全不同**的场景，选型标准不能混为一谈：

### 维度 A：核心产品 = mpv-android 播放 4K

- 诉求：稳定、尽量硬解（VA-API）、支持 SMB 流。
- 与 redroid 版本的关系：**几乎无关**。红roid 容器内已自带 `libva + iHD` 驱动（`vainfo` 可见 HEVC/VP9/AV1 的 VLD 入口，见文档 00/20 证据 A）。
- 真正杠杆：`mpv-android` 构建时启用 `vaapi`（当前默认构建的 `enabled features` 无 `vaapi`，见文档 14）；以及运行时 `androidboot.redroid_gpu_mode=host` 以透传 `/dev/dri`。
- **结论**：保持任意 amd64 官方镜像即可，别为「硬解」去追某个改版。

### 维度 B：运行 ARM App = 抖音 / X / Grok 等

- 诉求：能装能跑（ARM→x86 转译）、有 GMS（谷歌服务/Play 校验）、必要时 DRM。
- 与 redroid 版本的关系：**有关**，但只体现在 GMS/转译/Widevine 的注入便利性上。
- **结论**：官方镜像 + 启动参数开 libndk 已能跑 ARM；GMS 用 regulad 注入或手动；Widevine 走 rote66/手动。

---

## 4. 官方 redroid 版本矩阵（x86_64 适用）

来源：remote-android/redroid-doc README（2026-05 仍维护）。以下均支持 `amd64` 与 `_64only` 变体：

| Android | Tag 示例 | ARM 转译友好度 | 备注 |
| --------- | ---------- | --------------- | ------ |
| 16 | `16.0.0_64only-latest` | Houdini 未列（保守） | 最新，生态 apk 适配可能滞后 |
| 15 | `15.0.0_64only-latest` | Houdini 支持（13/14 同列） | regulad 仅提供其 arm64 patched |
| **14** | `14.0.0_64only-latest` | Houdini 支持 | regulad 提供 amd64 `patched_mindthegapps` |
| **13** | `13.0.0-latest` | libndk 实测可用（本项目已跑通） | **我们当前生产镜像** |
| 12 | `12.0.0_64only-latest` | libndk 官方最佳支持 | 干净 64-bit，转译稳 |
| 11 | `11.0.0-latest` | libndk + OpenGapps 最佳 | 较旧 |

> 注：redroid-script 的兼容表把 libndk 限制为 11/12，但本项目在 **13 + libndk_translation** 上实测抖音/X 正常，说明 13 实际可用（兼容表偏保守）。Houdini 则在 13/14 明确支持。

**跨版本陷阱**：`/data` 分区**不跨大版本兼容**。13→14 升级会丢失谷歌账号与已装 App（文档 26 §2.3）。选型时若无必要不要跨大版本。

---

## 5. regulad/redroid-script 详解

### 5.1 它现在能做什么

- 把 **MindTheGapps（GMS）** 注入到官方 redroid 基础镜像，**无需完整 AOSP 重编**（Docker 构建）。
- 支持 **amd64↔arm64 交叉编译**（在 x86 宿主造 arm64 镜像，反之亦然）。
- 提供预编译仓库 `cr.regulad.xyz/redroid/redroid`，amd64 现仅有：
  - `14.0.0_64only_patched_mindthegapps-latest`（amd64 + arm64）
  - `15.0.0_64only_patched_mindthegapps-latest`（**仅 arm64**）

### 5.2 它「曾经有、现在移除」的能力（重要）

README「Removed features」明确：

- ❌ **Magisk**（安全考量）
- ❌ **Widevine**（法律风险）
- ❌ **libndk / houdini 转译**（重心转向 arm64）

> 推论：**绝不能把 regulad 当前脚本当作「一键加 ARM 转译 + Widevine」工具**。它现在只是「GMS 注入器」。
> 但好消息：官方 redroid 基础镜像**已内置 libndk_translation**，只要在容器启动参数里开启（见 §7），regulad 的 14 镜像照样能跑 arm64 App。

### 5.3 它对我们「patched」二字的真实含义

- `patched` = GMS 框架补丁（让 MindTheGapps 在 redroid 上落地，如签名/权限/DCLA 相关）+ 官方基础镜像本就带 redroid-patches 视频补丁。
- **它不等于**「修了 Mesa YUV 绿线」。绿线是 SurfaceFlinger 直接合成 YUV layer 时 Mesa 的采样 bug（见 §6），regulad 镜像未对此做额外处理。

---

## 6. 关键纠偏：绿线根因 ≠ 镜像「patched」，patched 镜像救不了抖音火山版

结合文档 26（乐观）与文档 27（同日的深度控制变量测试），修正如下：

- 红roid 官方镜像已含 `SoftwareRenderer` YUV→RGBA 绕过补丁（redroid-patches）。它修的是**框架自带视频渲染**（如 MediaPlayer+Surface）在 Mesa 上的 YUV 协商失败。
- 但**抖音火山版/极速版用 SurfaceView**：解码后的 YUV 帧被 SurfaceFlinger 当作独立 layer 直接合成，由 Mesa 对 YUV 纹理采样——这条路径的 Mesa YUV 采样 bug **不在 SoftwareRenderer 补丁覆盖范围内**。
- 文档 27 的三版本对比证明：同一 Mesa 环境下，**抖音正式版（TextureView，App 内完成 YUV→RGB）完全正常**，火山版/极速版（SurfaceView）绿线。这坐实根因是「SurfaceView + Mesa YUV layer 采样」，不是解码器、不是 media_codecs.xml、不是 HWC。
- 因此：regulad 的 `patched` 镜像（主打 GMS + SoftwareRenderer 补丁）**不能根治抖音火山版绿线**；真正有效的是：
  1. **抖音正式版**（TextureView，零成本，已验证正常）；
  2. **切 `androidboot.redroid_gpu_mode=guest`**（绕开 Mesa，改 redroid 内置 gralloc/SwiftShader，保 `/data`、可逆，但渲染性能下降）；
  3. **LSPosed hook SurfaceView→TextureView**（需 Magisk，火山版可能有反 Xposed 检测）。

---

## 7. 关键纠偏：4K 硬解不由 redroid 版本决定

- redroid-patches **只恢复 Google 软件 OMX 解码器**，没有任何把 Intel VA-API 桥接到 Android MediaCodec 的组件（文档 00/13/20 证据）。
- 容器内虽有 `libva + iHD`（VA-API 在 Linux 层可用），但 **Android MediaCodec 走不到它**；且 `hwdec=mediacodec` 即便通也会把 10-bit/HDR 降到 8-bit（文档 20 证据 B）。
- **唯一现实硬解路径 = mpv 的 `hwdec=vaapi`**：FFmpeg 直连 VA-API → `/dev/dri` → Intel GPU。这要求：
  1. `mpv-android` 构建启用 `vaapi`（当前未启用，需改 `buildscripts/deps/mpv` + FFmpeg 的 meson 配置，见文档 24/28）；
  2. 运行时 `androidboot.redroid_gpu_mode=host`（透传 `/dev/dri`，Mesa EGL 输出）。
- 注意：**`guest` 模式会失去 `/dev/dri`，VA-API 不可用**。所以「核心播放实例」必须 host 模式；「抖音实例」若需绿线修复才考虑 guest（抖音本就软解，无所谓）。

---

## 8. 推荐方案（分层落地）

### 8.1 核心播放实例（mpv-android 4K）

- 镜像：**保持 `redroid/redroid:13.0.0-latest`**（或升 `14.0.0_64only-latest` 求长寿，需重建 `/data`），**无需 GMS/转译/Widevine**。
- 启动：必须 `androidboot.redroid_gpu_mode=host` + `/dev/dri` 透传。
- 硬解：用启用 `vaapi` 的 mpv-android 构建（文档 28 POC），`hwdec=vaapi`，`--vaapi-device=/dev/dri/renderD128`。
- 绿线风险：mpv 走自身 GL 输出 RGBA，**不受 Mesa YUV layer bug 影响**，host 模式安全。

### 8.2 ARM App 实例（抖音/X/Grok）

- 镜像：**官方 `redroid/redroid:13.0.0-latest`**（已实测）；想内置 GMS 则 `cr.regulad.xyz/redroid/redroid:14.0.0_64only_patched_mindthegapps-latest`（接受升 14 + 重装）。
- 启动参数（开启 libndk 转译，官方镜像已内置）：

  ```text
  ro.product.cpu.abilist=x86_64,arm64-v8a \
  ro.enable.native.bridge.exec=1 \
  ro.dalvik.vm.native.bridge=libndk_translation.so
  ```

- App 安装：抖音用**正式版**（`com.ss.android.ugc.aweme`，TextureView，无绿线）；X/Grok 用 `install_apk_as_play.py` 装 **arm64** 分包并伪装 Play 来源（文档 26 §3）。
- 火山版/极速版必要场景：切 `guest` 模式，或 LSPosed 强制 TextureView。

### 8.3 需要 Widevine（DRM 流媒体）时

- regulad 当前镜像**不含** Widevine。候选：
  - `rote66/redroid-script-openwrt`（`-w` 注入 Widevine L3，x86_64，最高 15），在 Ubuntu 宿主上需少量适配；
  - 或手动注入 Widevine blob（法律合规需自行评估）。

---

## 9. 决策矩阵

| 需求 | 首选镜像/做法 | 是否需跨版本 | 备注 |
| ------ | -------------- | -------------- | ------ |
| mpv 4K 硬解 | 任意 amd64 官方 + `vaapi` 构建 + host 模式 | 否 | 与改版无关 |
| 跑 ARM App（无 GMS） | 官方 amd64 + libndk 启动参数 | 否 | 当前 13 已验证 |
| 跑 ARM App（要 GMS） | regulad `14...patched_mindthegapps` 或手动刷 GApps | 升 14 需重建 /data | GMS 注入 |
| 抖音火山版绿线 | 正式版 / guest 模式 / LSPosed | 否 | 非镜像问题 |
| DRM 流媒体 | rote66 分支（含 Widevine）或手动 | 视版本 | regulad 已移除 |
| 最新 Android 特性 | 14/15/16 `_64only` | 是（/data 不兼容） | 仅当确有需求 |

---

## 10. 待验证 / 下一步

- [ ] mpv-android `vaapi` 构建在 redroid host 模式下跑通 4K HEVC，并用 `intel_gpu_top` 取证（文档 28 POC，当前最高优先级）。
- [ ] 确认当前生产 redroid 实际运行的镜像 tag 与 GPU 模式（`adb shell getprop ro.build.version.release` / `ro.hardware.egl`），写入部署记录。
- [ ] 若决定升 14 用 regulad 内置 GMS，先备份 `/data` 并规划重装。
- [ ] Widevine 是否真为产品必需？先做需求确认再决定是否引入 rote66/手动注入（含法务评估）。

## 11. 参考

- regulad/redroid-script：<https://github.com/regulad/redroid-script>
- remote-android/redroid-doc：<https://github.com/remote-android/redroid-doc>
- remote-android/redroid-patches：<https://github.com/remote-android/redroid-patches>
- rote66/redroid-script-openwrt：<https://github.com/rote66/redroid-script-openwrt>
- zhouziyang/libndk_translation：<https://github.com/zhouziyang/libndk_translation>
- 本项目文档：00-索引与结论、13/14/20（硬解）、26/27（绿线/GApps 实测）
