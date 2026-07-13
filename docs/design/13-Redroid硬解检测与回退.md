# 13 · Redroid 硬解检测与回退设计

**修订历史:**
- V1 (2026-07-13): 定义硬解真实性判定、回退触发器和诊断字段。

## 探测信息

启动时记录 Android 版本、ABI、GPU Renderer、EGL/GL 信息、可用 MediaCodec 列表、codec MIME、profile、性能点、`isHardwareAccelerated()`、`isSoftwareOnly()`、vendor 和 canonical name。播放时记录媒体 codec、实际解码器名称、hwdec 模式、分辨率、帧率、位深、HDR、丢帧和缓存。

Android 官方明确提供硬件加速和纯软件标记，但这些是 codec 能力声明，不是宿主机 Intel Video 引擎实际运行证明。验证 APK 还必须在宿主机用 `intel_gpu_top` 采样 Video 引擎，并关联播放时间。

## 模式

```text
AUTO: 已验证 vaapi → mediacodec → mediacodec-copy → hwdec=no
HARDWARE: 只尝试 mediacodec，失败即明确失败，不静默伪装为软解
COMPATIBLE: mediacodec-copy
SOFTWARE: hwdec=no
```

默认模式是 AUTO，只有通过 P0 实测的硬解路径才加入顺序。用户选择“硬件解码”时不自动降级，但提供“切换软件解码”按钮。`mediacodec-copy` 是否真正使用硬件也必须按实际 codec 和宿主机负载判定。

## 失败触发器

- 初始化错误或 codec 配置失败。
- 首帧超时。
- 连续 N 帧无输出。
- 黑屏、绿条、花屏、颜色空间错误或 10 bit 降级不可接受。
- 解码帧率持续低于目标且软解/兼容模式明显更稳定。

自动回退必须记录原因、源模式、目标模式、媒体信息和时间戳；回退后的诊断页显示“实际使用路径”，而不是只显示用户选择。

## VA-API边界

Redroid 官方文档证明的是 GPU 加速 Android 容器和 `/dev/dri` 运行条件，不证明 Android MediaCodec 已桥接 Intel VA-API。VA-API 在 P0 作为 Native 独立实验优先验证；实验失败不改变 MediaCodec/软解主路线。
