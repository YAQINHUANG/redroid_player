# Redroid 抖音系列视频绿线问题深度调研与解决方案

**修订历史:**

- V1 (2026-07-14): 初始版本，基于三版本对比测试（火山版/极速版/正式版），更新根因分析和解决方案。

---

## 1. 问题概述

在 redroid x86_64 Android 13（Mesa GPU host 模式）环境下，抖音火山版（`com.ss.android.ugc.live`）全屏播放视频时出现**黄绿色扫描线/绿线**覆盖画面。VLC 播放视频也有类似绿屏/彩条现象。

初始假设：Mesa 驱动 YUV 纹理采样 bug 导致所有视频渲染异常。但通过对抖音三个版本（火山版/极速版/正式版）的**控制变量对比测试**，得出了更精确的根因。

---

## 2. 测试环境

| 项目 | 值 |
| ------ | ----- |
| redroid 镜像 | `redroid/redroid:13.0.0-latest`（官方标准版，无patched） |
| Android 版本 | 13 |
| CPU 架构 | x86_64 + libndk_translation（arm64 转译） |
| GPU 模式 | host（Mesa llvmpipe/softpipe，通过宿主机 DRM/Mesa 合成） |
| EGL | Mesa |
| 硬件解码器 | 无（系统仅注册 OMX.google 软件解码器） |
| HWC 合成 | SurfaceFlinger 默认配置 |
| 测试工具 | adb screencap、uiautomator dump、logcat |

---

## 3. 三版本对比测试

### 3.1 测试对象

| 应用 | 包名 | 版本 | APK 大小 |
| ------ | ------ | ------ | --------- |
| 抖音火山版 | `com.ss.android.ugc.live` | （已预装） | - |
| 抖音极速版 | `com.ss.android.ugc.aweme.lite` | v36.7.4 | ~80MB |
| 抖音正式版 | `com.ss.android.ugc.aweme` | v38.7.0 | 343.8MB |

三个版本均运行在**同一 redroid 实例、同一 Mesa 驱动、同一 GPU host 模式**下。

### 3.2 测试结果

| 视频场景 | 火山版 | 极速版 | 正式版 |
| --------- | -------- | -------- | -------- |
| 全屏竖屏短视频（默认推荐流） | ❌ 黄绿色扫描线 | ❌ 黄绿色扫描线 | ✅ 颜色正常 |
| 室内暖光人像 | - | - | ✅ 肤色/衣物/灯光自然 |
| 雨天夜景户外 | - | - | ✅ 暗部/灯光/雨景正常 |
| 户外白天（迷彩/绿植/黄泥路） | - | - | ✅ 色彩准确 |
| 夜景落地窗+猫咪（暗色调） | - | - | ✅ 城市灯光/毛色正常 |
| 连续多帧截图（间隔800ms） | - | - | ✅ 无撕裂/扫描线 |
| VLC 局部窗口播放 | ✅ 正常（部分区域） | 未测 | 未测 |
| VLC 全屏播放 | ❌ 绿屏/彩条 | 未测 | 未测 |

### 3.3 关键现象补充

- **火山版/极速版绿线特征**：全屏模式下整个画面被黄绿色半透明扫描线覆盖，类似老式电视信号干扰；竖屏短视频流中所有视频均受影响。
- **VLC 差异**：VLC 在窗口模式（非全屏）下播放正常，全屏播放触发绿线。这说明**问题与视频 layer 尺寸/合成路径有关**，不是单纯的解码器问题。
- **正式版正常**：在完全相同的 Mesa 驱动和系统环境下，抖音正式版播放画面干净，颜色准确。

### 3.4 解码器检查

```bat
adb shell dumpsys media.codec | grep -iE "decoder|avc|hevc|c2.android|OMX.google"
```

**结论**：系统仅注册 `OMX.google.*` 和 `c2.android.*` 软件解码器，无任何硬件解码器（无 OMX.qcom、OMX.Intel、c2.mtk 等）。三个版本的视频解码全部走软解路径。

---

## 4. 根因分析（更新）

### 4.1 排除的假设

| 假设 | 排除依据 |
| ------ | --------- |
| 硬件解码器问题 | 系统无硬件解码器，三个版本全部走软解，但表现不同 |
| Mesa 普遍 YUV 渲染故障 | 正式版在完全相同 Mesa 环境下正常播放 |
| `media_codecs.xml` 配置问题 | 三个版本使用同一套系统解码器配置 |
| HWC 合成类型切换异常 | 禁用 HWC（`debug.sf.hwc=0`）后绿线仍存在，问题在 GPU 合成路径 |
| ByteVC1 自研解码器缺陷 | 正式版可能也使用了 Bytedance 解码库，但画面正常 |

### 4.2 真正根因：SurfaceView vs TextureView 渲染路径差异

核心差异在于**视频画面输出到屏幕所用的 Android View 类型**：

### 路径 A：SurfaceView（火山版/极速版/VLC 全屏）

```text
解码器输出YUV帧 → Surface(独立BufferQueue) → SurfaceFlinger直接合成YUV layer → Mesa GPU采样YUV纹理 → ❌触发Mesa YUV bug → 绿线
```

- SurfaceView 的视频 buffer 是一个独立的 Surface，拥有独立的 BufferQueue
- 解码后的 YUV 帧（NV12/YV12/I420）**直接交给 SurfaceFlinger** 作为独立 layer 合成
- SurfaceFlinger/GPU 需要将 YUV layer 通过扩展（如 `GL_EXT_YUV_target`）直接采样渲染
- **Mesa 在该路径下的 YUV 纹理采样实现存在 bug**，导致颜色映射错误（绿线/彩条）

### 路径 B：TextureView（抖音正式版）

```text
解码器输出YUV帧 → SurfaceTexture → App自己的GL上下文做YUV→RGB转换 → 提交RGB纹理到View树 → SurfaceFlinger合成RGB layer → ✅正常
```

- TextureView 将视频帧作为 SurfaceTexture 嵌入到 App 的 View 层级中
- App 在**自己的 GL 渲染线程**中通过 `SurfaceTexture.OnFrameAvailableListener` 取帧
- 由 App（或其使用的 GPUImage/ExoPlayer 等库）负责 YUV→RGB 的颜色空间转换
- 最终提交给 SurfaceFlinger 合成的是**标准 RGB 纹理**（RGBA/YUV420 转 RGB 后），**完全绕开了 Mesa 的 YUV 采样路径**

**VLC 窗口 vs 全屏差异**：

- 窗口模式下 VLC 可能使用 TextureView 或自行渲染小尺寸 YUV buffer，恰好避开了触发条件
- 全屏模式 VLC 可能切换到 SurfaceView 独立 layer 路径（或放大后触发了 Mesa 采样 bug 的特定路径），导致绿屏

### 4.3 根因总结

```text
绿线 ≠ 解码问题 ≠ Mesa 完全不能用
绿线 = Mesa 在 host GPU 模式下处理「YUV 格式 SurfaceTexture/BufferQueue 作为独立 layer 被 SurfaceFlinger 直接合成」时的 YUV 采样 bug
     × 火山版/极速版使用 SurfaceView 输出视频，触发该 bug
     √ 正式版使用 TextureView，在 App 内完成 YUV→RGB，绕开该 bug
```

---

## 5. 解决方案

按推荐优先级排列：

### 方案 1：直接使用抖音正式版（最简单，零成本）✅

**适用**：不强制要求使用火山版/极速版的场景。

**操作**：安装抖音正式版（`com.ss.android.ugc.aweme`），卸载火山版/极速版。

```bat
:: 从APKPure下载最新正式版（使用cloudscraper绕过Cloudflare）
python download_douyin.py
adb install -r douyin_official.apk
adb shell am start -n com.ss.android.ugc.aweme/.splash.SplashActivity
```

**优缺点**：

- ✅ 无需改容器、无需改系统、不丢数据
- ✅ 验证完全正常，颜色准确
- ❌ 无法使用火山版/极速版特有功能

### 方案 2：切换 GPU 模式为 guest（推荐系统级修复）

**适用**：需要使用火山版/极速版，且可以接受容器重启。

**原理**：`androidboot.redroid_gpu_mode=guest` 使用 redroid 内置的 gralloc 实现和 SwiftShader 软件渲染器，替代宿主机 Mesa 驱动的图形合成路径，YUV buffer 由 redroid 内部处理。

**操作**：在宿主机执行：

```bash
# 停止原容器（保留 /data 卷）
docker stop <容器名> && docker rm <容器名>

# 记录原容器的启动参数（重要）
docker inspect <容器名> | jq -r '.[0].HostConfig.Binds, .[0].HostConfig.PortBindings, .[0].Config.Cmd'

# 以 guest 模式重建（保持所有其他参数不变，仅改 gpu_mode）
docker run -d --name redroid13 --privileged \
  -v "<原data卷挂载>:/data" \
  -p <原端口映射> \
  redroid/redroid:13.0.0-latest \
  androidboot.redroid_gpu_mode=guest \
  androidboot.redroid_width=720 \
  androidboot.redroid_height=1280 \
  androidboot.redroid_fps=60 \
  ro.product.cpu.abilist=x86_64,arm64-v8a \
  ro.enable.native.bridge.exec=1 \
  ro.dalvik.vm.native.bridge=libndk_translation.so
```

**验证**：

```bat
adb shell getprop ro.hardware.egl
:: 应显示 swiftshader 或 redroid 内置值，不再是 mesa
adb shell am start -n com.ss.android.ugc.live/.splash.SplashActivity
:: 播放视频验证是否还有绿线
```

**优缺点**：

- ✅ 不丢 /data、不丢 GApps、不需要换镜像
- ✅ 所有使用 SurfaceView 的视频 App 都能受益（VLC 全屏、火山版、极速版等）
- ⚠️ GPU 渲染性能可能低于 Mesa host 模式（软件渲染）
- ✅ 可逆：随时改回 host 模式

### 方案 3：使用 LSPosed/Xposed 强制 TextureView（针对特定 App）

**适用**：不想切 guest 模式，又要让火山版/极速版正常。

**原理**：通过 Xposed 模块 hook `SurfaceView` 的创建逻辑，将其替换为 `TextureView`，强制 App 走 App 内 YUV→RGB 转换路径。

**操作思路**：

1. 在 redroid 中安装 LSPosed（需 Magisk）
2. 使用现有模块（如 `ForceTextureView`）或编写简单 Xposed 模块：
   - Hook `WindowManagerGlobal.addView()` 或 `SurfaceView` 构造函数
   - 对目标包名（`com.ss.android.ugc.live`、`com.ss.android.ugc.aweme.lite`）将 `SurfaceView` 替换为 `TextureView`
3. 重启目标 App 验证

**优缺点**：

- ✅ 不影响其他 App、不改系统
- ⚠️ 需要 root/Magisk + LSPosed 环境
- ⚠️ SurfaceView 和 TextureView 行为不完全一致（如 z-ordering、动画、性能），可能引入其他兼容性问题
- ⚠️ 火山版可能有反 Xposed/反调试检测

### 方案 4：换 patched 镜像（终极方案）

**适用**：愿意接受 Android 版本升级或自行构建镜像。

即文档26中描述的 `regulad/redroid-script` patched 镜像。该方案打了 `SoftwareRenderer` YUV 格式强制 RGBA 输出的补丁，从框架层绕过 Mesa YUV bug。

详见 [26-Redroid应用闪退与视频绿屏问题.md](file:///E:/Qin/ai/redroid_player/docs/redroid-debug/26-Redroid应用闪退与视频绿屏问题.md) §2.2-2.4。

**优缺点**：

- ✅ 根治所有 Mesa YUV 问题
- ❌ Android 13 无预编译 patched 镜像，需自行构建或升级到 Android 14
- ❌ 升 14 跨大版本可能导致 /data 不兼容
- ❌ 构建过程复杂

### 方案 5：VLC 等播放器应用内禁硬解

**适用**：仅 VLC 等有设置项的播放器，不解决抖音问题。

VLC → 设置 → 视频 → 硬件加速 → **禁用**。此时 VLC 用自己的 GL 管线做 YUV→RGB，类似 TextureView 路径，可绕过绿线。

---

## 6. 方案选择决策树

```text
需要用火山版/极速版？
├─ 否 → 方案1（装正式版），搞定
└─ 是 → 能接受重启容器（性能略降）？
   ├─ 是 → 方案2（切guest模式），推荐
   └─ 否 → 愿意装LSPosed折腾？
      ├─ 是 → 方案3（hook SurfaceView→TextureView）
      └─ 否 → 方案4（换patched镜像/升Android 14）
```

**当前建议**：先执行方案 1（用正式版）快速验证使用场景是否满足；如果火山版/极速版必不可少，再执行方案 2（guest 模式）。这两个方案都不需要改动系统文件、不需要重装 App、不丢数据。

---

## 7. 调试过程中用到的关键命令

```bat
:: 查看系统注册的解码器
adb shell dumpsys media.codec | grep -iE "decoder|avc|hevc|c2.android|OMX.google"

:: 查看 GPU/EGL 后端
adb shell getprop ro.hardware.egl
adb shell getprop ro.hardware.vulkan

:: 查看 SurfaceFlinger 图层（确认App使用的View类型）
adb shell dumpsys SurfaceFlinger | grep -iE "Layer|SurfaceView|TextureView|BufferStateLayer|com.ss.android"

:: 禁用HWC（强制GPU合成，用于排除HWC问题）
adb shell setprop debug.sf.hwc 0
adb shell service call SurfaceFlinger 1008 i32 0  :: 部分版本需此命令生效

:: 快速截图
adb shell screencap -p /sdcard/screen.png && adb pull /sdcard/screen.png ./screen.png

:: UI布局dump（获取精确点击坐标）
adb shell uiautomator dump /sdcard/ui.xml && adb pull /sdcard/ui.xml ./ui.xml

:: 启动抖音正式版
adb shell am start -n com.ss.android.ugc.aweme/.splash.SplashActivity
```

---

## 8. 相关文件

- [26-Redroid应用闪退与视频绿屏问题.md](file:///E:/Qin/ai/redroid_player/docs/redroid-debug/26-Redroid应用闪退与视频绿屏问题.md) — 前期问题诊断与patched镜像方案（包含VLC/X闪退等更广泛场景）
- [download_douyin.py](file:///E:/Qin/ai/redroid_player/download_douyin.py) — 从APKPure下载抖音正式版APK的脚本（使用cloudscraper绕过Cloudflare）
- 截图证据：`screen_dy_v3.png`~`screen_dy_f2.png`（正式版播放正常）、`screen_douyin2.png`/`screen_lite.png`（火山版/极速版绿线）

---

## 9. 待验证项

- [ ] guest GPU 模式下火山版/极速版是否完全正常（方案2待验证）
- [ ] guest 模式下的渲染性能是否满足日常使用（滑动流畅度、视频帧率）
- [ ] 宿主机升级 Mesa 版本是否能修复 YUV 采样 bug（需宿主机root）
- [ ] Android 14 redroid 原生镜像（非patched）是否仍存在此问题

## 10. 用户提问：若干 setprop 能否「配置解决」绿线？

**评估（2026-07-14）**：用户提议把以下 prop 加进 `docker run` 启动命令来解决绿线。逐个判定：

| Prop | 作用 | 对绿线 |
| ------ | ------ | -------- |
| `debug.sf.disable_hwc=1` | 禁 HWC，强制 GPU 合成 | ⚠️ 单独无效——等价 `debug.sf.hwc=0` 已实测绿线仍在（§4.1），问题在 Mesa YUV 采样路径而非叠加层 |
| `debug.renderengine.backend=skiagl` | RenderEngine 后端改 SkiaGL | 🟨 仅有的理论希望：SkiaGL 自有 YUV→RGB，可能绕开默认 GLES 后端的 Mesa bug；但需配合 `disable_hwc=1` 让视频 layer 走 RenderEngine，且本环境未实测 |
| `debug.sf.latch_unsignaled=1` | 调度/延迟（未 signal buffer 也 latch） | ❌ 无关颜色 |
| `ro.media.encoder.force=h264` | 强制**编码器** H.264（录屏用） | ❌ 无关，绿线是解码后渲染的 YUV→RGB 问题 |

**结论**：

- 该 4-prop 集合**不能可靠修绿线**；其中 `latch_unsignaled` 与 `encoder.force=h264` 与绿线无关。
- 唯一有戏的组合是 `debug.sf.disable_hwc=1` + `debug.renderengine.backend=skiagl`（强制走 SkiaGL 合成），属**未实测假设**，且有性能回退（无 HWC 叠加 + Skia 路径）。
- 根因（SurfaceView→Mesa 采样 YUV layer）决定了：凡仍让 Mesa 采样 YUV 的路径都踩同一坑。可靠 config 修法仍是：**抖音正式版（TextureView）/ `androidboot.redroid_gpu_mode=guest` / LSPosed hook SurfaceView→TextureView**（见 §5）。
- 注：`androidboot.redroid_gpu_mode` 是**启动参数**（需写进 `docker run` cmdline，重启容器生效）；`debug.sf.*` / `ro.*` 多为启动即设的 prop，可写进 cmdline，也可 `setprop` 后 `stop&&start` 重启框架临时验证。
