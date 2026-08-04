# 13 · Redroid 硬解检测与回退设计

**修订历史:**

- V1 (2026-07-13): 建立 Redroid 硬解真实性判定与回退设计补充。
- V2 (2026-07-13): 将 VA-API 调整为优先验证候选，但保留 Android 产品路径未确认边界。
- V3 (2026-07-13): 合并早期精简版（原 `13-Redroid硬解检测与回退.md`，已删除）的"失败触发器"与"VA-API 边界"两段；将解码顺序修正为与文档 05 一致的 `mediacodec→mediacodec-copy→no`，VA-API 仅作独立 POC；用户已确认 Redroid 内 `libva`+`iHD` 驱动在、且其他播放器实测 GPU 有占用（环境候选条件具备，但本项目尚未取得三项硬解证据，不能宣称硬解可用）。
- V4 (2026-07-13): 恢复证据边界：当前 MediaCodec 失败同时包含 Surface/NativeWindow 初始化异常，不能推断设备无硬解；VA-API Native POC 是 4K 准入项，硬解判定补为解码器、稳定帧输出与宿主 Video 引擎三项证据。
- V5 (2026-07-14): 第二轮对抗性审核修正 V3 修订注——"硬解基本可用"降级为"环境候选条件具备"；补硬解失败 Plan B 分级回退策略。
- V6 (2026-07-14): LibVLC 路线放弃——L1 回退动作中"验证 LibVLC 的 MediaCodec 硬解路径"已证伪（LibVLC MediaCodec 在 Redroid 同样不可用），改为"评估 mpv 自身 MediaCodec 路径时序修正或直接进入 L2 软解降级"。
- V7 (2026-07-15): 第七轮原型同步审核——补 P0 最终证据状态：`vaapi-copy`、稳定帧、CPU 对比和 GPU 频率已按覆盖层例外闭环；`intel_gpu_top` 直接采样仍是后续增强证据。诊断 UI 继续同时展示所选模式、实际解码器和证据等级。

> 针对 00 问题 1/2 的核心设计：如何证伪“假硬解”、如何回退、如何显示真实路径。分级见 `00-索引与结论.md`。

## 13.1 核心事实与结论

- ✅ **Linux 层 VA-API 可用**：Redroid 映射 `/dev/dri`，`vainfo` 加载 `iHD_drv_video.so`，暴露 HEVC/VP9/AV1 的 **VLD 解码入口**（redroid-doc issue #131）。
- 🔴 **Android MediaCodec 是否接上 Intel 硬件解码器：未确认**。当前失败日志还包含 `surface`/`native_window` 为空，必须先排除 Surface 绑定时序和配置问题；不能据此断言设备没有可用 MediaCodec 硬解器。
- ✅ **P0 结论**：VA-API Native 路径已取得 `vaapi-copy`、稳定帧、CPU 对比和 GPU 频率证据，并按覆盖层的无 SSH 例外通过准入；`intel_gpu_top` 直接 Video/VE 采样尚未取得，故证据等级仍标为“部分闭环”。MediaCodec 仍未确认。
- ✅ **可靠保底**：FFmpeg 软件解码（`hwdec=no`）不依赖 MediaCodec 软件组件，完全可控。

## 13.2 解码模式映射（与文档 05 一致）

```text
自动(auto)  : mediacodec → mediacodec-copy → no(软解)   // 默认产品顺序
硬件解码    : hwdec=mediacodec
兼容硬解    : hwdec=mediacodec-copy
软件解码    : hwdec=no
(实验)POC真实硬解: hwdec=vaapi   ← 验证 APK 重点测试项（独立 POC，不进默认顺序）
```

- 默认产品顺序以实测稳定性为准：`mediacodec`（注意 mpv 官方 `mediacodec` 强制 RGB、10-bit 降至 8-bit，HDR 经此丢位深）→ `mediacodec-copy` → `no` 软解兜底。
- VA-API 只有在构建和 DRM/EGL 互操作实测通过后才作为“真实 Intel 硬解”候选提升优先级。驱动存在和其他播放器 GPU 占用只是环境候选条件；POC 要确认 VA-API→EGL 落点。MediaCodec 是否为硬件路径同样由实际解码器、稳定帧输出和宿主机负载判定。

## 13.3 自动回退触发条件（对应状态机 8.5）

1. **初始化失败**：libmpv 报解码器创建错误（codec 配置失败）→ 下一档。
2. **首帧超时**：超过阈值仍未出首帧 → 下一档。
3. **长期无帧**：首帧后 N 秒无 `frame-display` 事件 → 下一档。
4. **绿屏/黑屏/花屏/颜色空间错误**：
   - 可选采样：首帧后取一帧检测"全绿/全黑/异常单色比例"超阈值 → 下一档。
   - 或依赖用户手动切"兼容模式"按钮（更稳，避免误判）。
5. **10-bit 降级不可接受**：在要求保留位深的场景下，确认被强制降到 8-bit → 记录并提示。
6. **解码器丢帧异常高**：`decoder-frame-drop` 持续高位、解码帧率持续低于目标且软解/兼容模式明显更稳定 → 提示并考虑回退/降档。

- 每次回退记录 `{decoderName, hwdec, reason, sourceMode, targetMode, ts}` → 诊断页 + 日志。自动回退必须记录原因、源模式、目标模式、媒体信息；回退后的诊断页显示"实际使用路径"，而不是只显示用户选择。

## 13.4 真实解码路径证伪（防“假硬解”）

诊断页基线应同时采集**三**类证据；当前 fnOS 无 SSH 时允许按覆盖层记录的例外以 CPU 对比和 GPU 频率补足，但不得把该例外写成 `intel_gpu_top` 已采集：

| 证据 | 来源 | 含义 |
| ------ | ------ | ------ |
| 当前解码器名称 | mpv `video-codec` / `current-decoder` / `hwdec` 属性 | 播放器“认为自己”用的解码器 |
| 稳定帧输出 | 首帧、连续帧事件、画面校验与错误日志 | 解码帧确实进入目标输出链路，而非只创建了解码器 |
| 宿主机 GPU Video 负载 | 宿主机执行 `intel_gpu_top`（Video/VE 引擎占用） | Intel 硬件是否真的在解码 |

- **判定规则**：
  - `hwdec=mediacodec`、稳定帧输出且 `intel_gpu_top` Video 引擎有负载 ⇒ 真 Intel 硬解 ✅。
  - `hwdec=mediacodec` 但 `intel_gpu_top` Video 引擎空闲、CPU 占用高 ⇒ **假硬解（实际软件）** ⚠️。
  - `hwdec=vaapi`、稳定帧输出且 `intel_gpu_top` Video 引擎有负载 ⇒ 真 Intel 硬解 ✅（预期路径）。
  - `hwdec=no` ⇒ 明确软件解码（预期保底）。
- 验证 APK 必须输出这两类指标（文档 14）。

## 13.5 诊断页指标（文档 09.13）

Android 版本、ABI、GPU Renderer（EGL/GBM）、MediaCodec 列表、解码器硬件加速声明、当前编码、解码器名称、hwdec 状态、分辨率、帧率、位深、HDR 类型、丢帧、解码器丢帧、SMB 读取速度、缓存状态、CPU/GPU 路径推断。

## 13.6 宿主机验证说明（给用户）

- 在 fnOS 宿主机（或能访问该 Intel GPU 的 shell）运行 `intel_gpu_top`，观察 Video/VE 引擎百分比。
- 播放时若 Video 引擎持续 >0，说明 Intel 硬件参与解码；若长期 0 且 CPU 高，说明是软件解码。
- 🔴 注意：Redroid 容器内 `vainfo` 能看到驱动，但 MediaCodec 是否调用是另一回事；必须以 `intel_gpu_top` 为准。

## 13.7 风险与备注

- `mediacodec-copy` 在 Redroid 上的实际价值（A2）需实测：若无 Intel 组件，它与 `mediacodec` 等价（都是软件）。
- `vaapi` 在 mpv-android（Android）上是否可用取决于 mpv 构建是否开启 FFmpeg VAAPI 且具备 EGL/GBM 互操作；🔴 验证 APK 实测，可能需自定义构建选项。
- 绿屏/花屏判定启发式需打磨，初期建议以"用户手动切兼容模式"为主、自动检测为辅，避免误伤。

## 13.8 VA-API 边界（合并自早期精简版）

- Redroid 官方文档证明的是 GPU 加速 Android 容器和 `/dev/dri` 运行条件，不证明 Android MediaCodec 已桥接 Intel VA-API。VA-API 在 P0 作为 Native 独立实验优先验证；实验失败时保留 MediaCodec 与软解回退，但 4K 硬解目标不视为已达成。
- 常规判定“真硬解”必须 `intel_gpu_top` 实测 Video/VE 引擎负载（见 13.4），单凭 GPU 映射或“HW”字样不可信；当前 P0 采用的无 SSH 例外只构成“部分证据闭环”，后续可获得宿主 shell 时必须补采。

## 13.9 硬解失败 Plan B 分级回退（V5 新增）

VA-API Native POC 是 4K 硬解准入项。若验证失败，按以下分级回退：

| 级别 | 触发条件 | 回退动作 | 影响 |
| ------ | ---------- | ---------- | ------ |
| L1 | VA-API→EGL 互操作失败 | 评估 mpv 自身 MediaCodec 路径时序修正或直接进入 L2 软解降级 | 可能成功也可能失败，受 mpv MediaCodec 时序/配置问题制约 |
| L2 | L1 仍失败 | 评估 i3-12100T 软解 4K 高码率 HEVC 的实际帧率（用 FFmpeg `benchmark` 模式量化） | 若软解 ≥24fps 可接受，降级目标为 24/30fps 内容；若不足则进 L3 |
| L3 | 软解无法维持目标帧率 | 降低目标分辨率至 1080p 或使用本地代理媒体（非 `vf=scale` 后处理缩放） | 4K 播放目标降级，需在 PRD 标注 |
| L4 | 以上均不可行 | 项目暂停 4K 目标，评估是否更换宿主硬件或容器方案 | 项目核心目标受影响，需用户决策 |

> Plan B 不是"硬解失败就放弃"，而是"逐级降级直到找到可接受方案"。每级验证必须记录数据（帧率、CPU 占用、intel_gpu_top），不凭主观判断。
