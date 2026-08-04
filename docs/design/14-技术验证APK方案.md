# 14 · 技术验证 APK 方案（Phase 0）

**修订历史:**

- V1 (2026-07-13): 定义最小 P0 APK、测试步骤、指标和通过标准。
- V2 (2026-07-13): 重心转向"成熟播放器做底座 + 注入 NAS SMB + 时间线"。据用户决策：Phase 0 改为 **mpvKt vs mpv-android 双底座对比 POC**；A7 预览两方案（Surface/Bitmap）实测；A8 缩略图分层策略实测（参考文档 22）；根据用户确认收敛部分前置盲点。
- V3 (2026-07-13): 补 **构建环境结论**——本机以 **WSL2/Ubuntu** 充当 x86_64 构建机（mpv-android 已实机跑通构建，产物含全部 x86_64 .so）；部署回 Windows 用 `adb.exe`；Redroid 设备 IP `192.168.192.159`。完整坑位与流程见 **文档 24**。
- V4 (2026-07-13): mpvKt 上游归档后取消双底座 POC；将 mpv-android 固定为唯一底座，补充 4K、VA-API 输出链路和双实例资源上限的准入验证，并校正 MediaCodec 失败的证据边界。
- V5 (2026-07-14): 增加 mpv、Nova、VLC 官方 APK 的 Redroid 本地 4K POC 结果；后续候选验证不再预设 mpv 为唯一底座。
- V6 (2026-07-14): 第二轮对抗性审核——补 LibVLC 验证方案（第 9 节）；补底座对比标准（第 10 节）；补真实 SMB 长片测试方案（第 11 节）；修正 V4 注"固定为唯一底座"。
- V7 (2026-07-14): LibVLC 路线放弃——§9 LibVLC 分支验证方案和 §10 底座对比标准已废弃，底座冻结为 mpv 单底座。
- V8 (2026-07-15): 第七轮原型同步审核——明确本文档为 P0 归档证据；真实 SMB 和 mpv 单底座已通过，未完成的预览/缩略图研究随 V2 时间线处理，不得把历史 P0 步骤作为 V1-UI-1 指令。

> **归档状态**：P0 已完成，底座已冻结为 mpv-android 单底座；§9–§10 的 LibVLC/双分支比较仅作历史记录，不得执行。A7/A8 预览和缩略图仍未实现，属于后续 V2 时间线工作；V1-UI-1 的当前指令以文档 16、19 和覆盖层为准。

## 0. 本阶段目标（对齐重心）

用户需求已明确：**不从零造播放器，而是在成熟播放器上加两样东西——NAS SMB 文件夹 + 剪辑式时间线控制**。因此 Phase 0 不再验证"能否自建播放器"，而是回答三个问题：

1. **mpv-android 能否承载改造**：SMB 自定义流、时间线与预览能否注入已验证可构建的底座？
2. **4K 硬解能否成立**：VA-API Native 构建与输出链路能否稳定播放目标 4K 文件，并取得三项真实性证据？
3. **时间线预览落点（A7/A8）**：预览输出走 Surface 还是 Bitmap，双实例的资源上限与极端缩放缩略图吞吐能否达标？

## 1. mpv-android 准入 POC（核心变化）

mpvKt 已归档，不再构建或比较。仅对 mpv-android 跑以下准入项：

| 准入维度 | 通过证据 |
| ---------- | ---------- |
| x86_64 基础播放 | 已有构建、部署、720p 本地播放记录；补目标 4K 文件播放 |
| VA-API Native 输出 | 构建特性含 VA-API；VA-API 解码帧稳定进入 Android/EGL 输出；宿主机 Video 引擎有对应负载 |
| SMB 自定义流 | libsmb2 + `mpv_stream_cb_add_ro` 可顺序播放、长跳并取消旧读请求 |
| 时间线预览 | Surface/Bitmap 分别测反馈延迟、内存、位深；主播放 + 预览并发时记录资源上限与降级行为 |

**准入判据**：SMB 流可注入、时间线可注入、至少一种稳定播放路径必须通过；4K 硬解只有在 VA-API 三项真实性证据齐全时通过。任一项失败按第 6 节启用对应替代，不以归档的 mpvKt 回退。

## 2. 最小范围（单页验证）

在选定底座的分支上，最小验证页：输入一组 SMB 连接参数 → 选一个 4K 文件 → 显示 libmpv Surface → 解码模式切换 → 读取速度 / 缓存 / codec / 丢帧 → 一条简易固定中线时间线（含缩略条与拖动预览）。不做完整文件管理、收藏、播放列表、正式视觉设计。

## 3. 验证顺序

1. **mpv-android 构建**：**WSL2/Ubuntu 充当 x86_64 构建机**；已有基础构建产物。以同一上游版本补 VA-API Native 构建，完整流程见 **文档 24（WSL2/Ubuntu 构建与部署手册）**。
2. **本地文件播放**：先排除 SMB 变量，补 4K H.264/HEVC（含高码率或长 GOP）测试文件，确认能起、能播、能取得硬解真实性证据或明确回退软件解码。
3. **SMB Native Stream 注入**：同一文件经 libsmb2 + `mpv_stream_cb_add_ro` 播放，验证自定义流能喂进底座 libmpv。
4. **解码模式**：依次测 `mediacodec` → `mediacodec-copy` → `hwdec=no`（软解保底）；VA-API Native POC 验证“解出的帧能否稳定上 Android/EGL 输出”，通过后才可作为自动模式候选。
5. **证据采集**：codec 声明、实际解码器、帧输出、宿主机 `intel_gpu_top`（三证据齐全才判硬解通过）。
6. **A7 预览落点对比**：同一文件，测 (a) 独立 Surface 直渲 与 (b) Bitmap 喂 UI 两条路的 scrub 帧率 / 反馈延迟 P95 / 内存 / 位深；各再叠加低分辨率**输出**测一组。记录它只降低输出/拷贝，还是也经实测降低了解码负载；不能把后处理缩放当作代理媒体。
7. **A8 缩略图吞吐**：10 秒可见窗、0.25–0.5s 间隔（约 20–40 槽位）下，测“可视优先 + 后台预热 + 关键帧对齐 + 低分辨率输出”的缩略图能否 <500ms 稳定返回；不达标记录降级路径。
8. **大文件与网络**：80–100GB 文件顺序播放、短退、长跳、断线重连。

## 4. 每项测试的共同日志

记录测试 ID、底座标识、文件指纹、连接 ID、媒体参数、解码模式、开始/结束时间、首帧时间、读取吞吐、缓存时长、P95/P99 Seek 延迟、总丢帧、解码丢帧、内存峰值、错误码和回退原因。日志脱敏，不记录密码。

## 5. 通过标准

- mpv-android x86_64 APK 可稳定安装并播放本地文件与 SMB 文件。
- SMB 顺序读取达到目标网络 300 Mbps 设计目标或明确记录瓶颈。
- 至少一种解码模式能稳定播放目标测试文件；硬解只有在三项真实性证据齐全时标记通过。
- Scrub 旧请求不覆盖最新请求；松手后误差不超过 1 帧间隔。
- A7 至少一条路（Surface 或 Bitmap）在极端缩放下达到可接受帧率与延迟；A8 缩略图在降级策略内可用。
- 任何失败都能切换到可观察的下一模式，不黑屏无提示。
- **产出一份 mpv-android 准入结论**（SMB 流、4K 解码、时间线预览各自的理由与数据）。

## 6. 失败替代

- 底座构建失败：冻结上游版本、修复构建环境；mpv-android 无法满足准入再评估是否降级目标或暂停 4K。
- Stream 回调不稳定：启用 SMBJ + HTTP Range 原型（`mpv_stream_cb_add_ro` 头文件自警"不稳定"，需隔离层包裹）。
- 双实例资源过高：独立 FFmpeg 取帧并降低预览频率，或走文档 22 的"局部代理缓存"。
- A7 两路都扛不住极端缩放：A8 降级为"仅缓存瓦片 + 主实例暂停帧"。

## 7. 已据用户确认收敛的前置项（不再阻塞 Phase 0）

- **硬解环境条件**：用户实测其他播放器在 Redroid 播放时 fnOS GPU 有占用，且 `/dev/dri` 已透传；这不等于本项目的硬解已通过。A1 仍需 VA-API Native POC 闭环。
- **SMB 可达性**：容器↔宿主 SMB 已用其他播放软件验证可达（A4 关闭）。
- **内存**：Redroid 分配 8G+（A3 双解码 OOM 风险大幅下降）。
- **scrcpy 压缩**：用户接受分辨率/fps 可能被压缩，"先能成功播放"为第一目标（A2 不阻塞，仅记录观感差异）。

## 8. 构建环境与部署（WSL2/Ubuntu）

- **构建机结论**：本机（Windows）无 Linux 构建机，**WSL2 + Ubuntu 26.04 x86_64 即本项目的 x86_64 原生 + APK 构建机**。mpv-android 已于 2026-07-13 实机验证可完整构建（libmpv.so 8.2MB + 全 FFmpeg + libplayer.so，APK 51MB 含全部 10 个 x86_64 .so）。
- **环境缺口清单**：
  1. **libplacebo 为渲染增强，基础播放非必需**，本构建未包含（可后续按需补）。
  2. **部署 / 联调 Redroid 必须在 Windows 侧用 `adb.exe`**（`D:\Dev\Android\sdk\platform-tools\adb.exe`）——WSL 内没有 adb。
  3. GitHub 在 WSL 内 git clone 受 403 限流，依赖需 Windows 侧克隆后拷入 WSL（见文档 24 坑4）。
- **Redroid 设备 IP：`192.168.192.159`**（默认 adb 端口 5555）。部署命令（Windows 侧）：

  ```bat
  D:\Dev\Android\sdk\platform-tools\adb.exe connect 192.168.192.159:5555
  D:\Dev\Android\sdk\platform-tools\adb.exe install E:\Qin\ai\redroid_player\build_output\mpv-android-x86_64-debug.apk
  ```

- **完整流程、9 个坑、jniLibs→libs 打包陷阱与一键命令**：见 **文档 24**。任何 agent 照文档 24 即可复现构建与部署，无需重新踩坑。

## 9. LibVLC 分支验证方案（V6 新增）

> **⚠️ 已废弃（2026-07-14）**：LibVLC 路线经 P0-B-1 证伪后放弃（官方 AAR 仅软解、MediaCodec 不可用、UI 不符合剪辑式时间线需求）。本节保留为历史存档，不再执行。

LibVLC 优先验证的是"内建 SMB + AAR 可嵌入"，而非"官方声称硬解"。以下准入项与 mpv 分支对齐，但验证路径不同。

### 9.1 LibVLC AAR 嵌入验证

| 准入维度 | 通过证据 |
| ---------- | ---------- |
| AAR 集成 | `org.videolan.android:libvlc-all:X.Y.Z` 成功导入 Android Studio 项目，编译通过 |
| Surface 绑定 | `LibVLC` + `MediaPlayer` 绑定到 `SurfaceView`/`TextureView`，首帧渲染成功 |
| 播放控制 | 播放/暂停/seek/停止 均可回调，无 ANR |
| 硬解判定 | 同 13 号文档三项证据（解码器名 + 稳定帧 + `intel_gpu_top`） |

### 9.2 LibVLC 内建 SMB 验证

| 准入维度 | 通过证据 |
| ---------- | ---------- |
| SMB 协议 | LibVLC `mediaLocator` 形式 `smb://user:pass@host/share/path` 可播放 |
| 多根浏览 | 可枚举多个 SMB share 根目录（非仅单文件路径） |
| 高码率带宽 | 100Mbps+ 4K 文件经 SMB 连续播放 60s 无缓冲中断 |
| 断线恢复 | SMB 连接断开后 LibVLC 行为可观察（报错/重连/卡帧） |

### 9.3 LibVLC 时间线可行性评估

| 评估维度 | 通过标准 |
| ---------- | ---------- |
| 精准 seek | `MediaPlayer.setTime(ms)` 后实际帧与目标偏差 ≤ 1 帧 |
| 缩略图生成 | LibVLC 是否支持 `Thumbnailer` 或低分辨率输出取帧 |
| 双实例 | 两个 `MediaPlayer` 实例同时运行无崩溃（V2 功能，不阻塞 V1） |

### 9.4 LibVLC 验证步骤

1. **AAR 集成**：新建空白 Android 项目，导入 LibVLC AAR，绑定 SurfaceView 播放本地 4K 文件。
2. **硬解取证**：同 mpv 分支，采集三项证据。
3. **SMB 验证**：用真实 NAS SMB 路径播放长片（≥ 5 分钟），记录带宽、缓冲、帧率。
4. **时间线评估**：测 seek 精度与缩略图可行性。
5. **产出结论**：与 mpv 分支按第 10 节对比标准冻结底座。

## 10. 底座对比标准（V6 新增）

> **⚠️ 已废弃（2026-07-14）**：底座已冻结为 mpv 单底座，无需再对比。

两分支验证完成后，按以下维度对比冻结底座：

| 维度 | 权重 | mpv-android | LibVLC |
| ------ | ------ | ------------- | -------- |
| 4K 硬解可用性 | 高 | VA-API POC 结果 | MediaCodec/VA-API 结果 |
| SMB 集成成本 | 高 | 需自建 libsmb2 + stream_cb | 内建，需验证多根与高码率 |
| 时间线控制精度 | 中 | libmpv 帧级 seek | LibVLC setTime 精度 |
| 双实例预览 | 中 | libmpv 双 handle | 两个 MediaPlayer |
| AAR 嵌入难度 | 低 | NDK 集成 | 标准AAR |
| 许可证兼容性 | 中 | GPLv2+ | LGPLv2.1+（AAR 动态链接） |
| 维护风险 | 低 | 上游活跃 | 上游活跃 |
| 自定义控制程度 | 高 | 全部可控 | 回调受限 |

> 冻结条件：硬解可用 + SMB 可用 + 时间线可行，三项全过即冻结；否则选过两项且关键缺失项有 Plan B 的底座。

## 11. 真实 SMB 長片测试方案（V6 新增）

当前所有 POC 均为本地文件，从未验证 SMB 路径。以下为 mpv 单底座必做项：

### 11.1 测试文件规格

| 参数 | 值 |
| ------ | ----- |
| 分辨率 | 3840×2160 |
| 编码 | HEVC Main 10 / H.264 High |
| 码率 | 50–100 Mbps |
| 时长 | ≥ 5 分钟（覆盖多 GOP） |
| HDR | HDR10（验证色彩映射） |
| 音频 | E-AC-3 / TrueHD（验证解码能力） |

### 11.2 测试路径

1. 本地文件 → 确认解码路径与硬解证据
2. SMB 短文件（5s 样片）→ 确认 SMB 协议可连通
3. SMB 长片（≥ 5min）→ 确认连续播放稳定性、带宽、缓冲
4. SMB 长片 seek → 测 P95/P99 seek 延迟（4K 长 GOP seek 是播放器常见硬伤）
5. SMB 断线恢复 → 拔网线/禁用网卡后恢复，观察播放器行为

### 11.3 通过标准

- 连续播放 60s 无缓冲中断（或中断可恢复）
- P95 seek 延迟 ≤ 2s
- 音画同步无累积偏差
- 内存峰值不超过 Redroid 分配的 50%

## 12. Phase 0 初步验证结果（mpv-android 底座）

已于 2026-07-13 完成 mpv-android x86_64 的**构建 → 部署 → 启动 → 本地视频播放**验证，Redroid 设备 `192.168.192.159:5555`。

| 验证项 | 结果 | 关键证据 |
| -------- | ------ | ---------- |
| APK 安装 | ✅ 成功 | `adb install` 返回 `Success`；包名 `is.xyz.mpv` 已安装 |
| App 启动 | ✅ 成功 | 主界面（打开目录树 / 打开 URL / 旧文件选择器 / 设置）正常渲染 |
| 本地 720p H.264 播放 | ✅ 成功 | 测试片 `test_assets/sample_720p_h264.mp4` 播放至 EOF；画面为彩条测试图；logcat `playback restart complete` |
| 容器 `/dev/dri` 透传 | ✅ 就绪 | `ls /dev/dri` 可见 `card0` (226,0) 与 `renderD128` (226,128) |
| 默认硬解（MediaCodec） | ❌ 失败 | logcat：`MediaCodec 0x0 failed to start`、`Both surface and native_window are NULL` |
| 默认硬解（VA-API） | ❌ 未启用 | 默认构建的 `enabled features` 中无 `vaapi`；configuration 无 VA-API 开关 |
| 720p 软解 | ✅ 成功 | 回退 `software decoding` 后 720p 30fps 正常播放 |

**关键结论**：

1. **mpv-android 默认 x86_64 构建已跑通基础播放，但尚未证明 4K 硬解能力**。MediaCodec 本次启动失败，同时出现 `surface`/`native_window` 为空；这只能说明当前调用时序或配置未成功，不能单凭该日志断言设备没有可用 MediaCodec 硬解器。
2. **硬解目标必须启用 VA-API**：`/dev/dri` 已透传，但 libmpv 构建时未启用 `vaapi`。若继续使用 mpv-android，需要修改 `buildscripts/deps/mpv` / FFmpeg 的 meson/build 配置以启用 VA-API，并确保 Redroid 容器内有 `libva` + Intel iHD 驱动（`i965_drv_video` / `iHD_drv_video`）可用。
3. **mpvKt 不再验证**：其上游已归档，不能作为 4K 硬解或生产 Fork 的回退。需要把 VA-API 构建、输出互操作与性能证据集中在 mpv-android。

**下一步**：在 mpv-android 上完成 VA-API 构建与 Android/EGL 输出 POC，用真实 4K 文件和 `intel_gpu_top` 取证；不通过则保留软件解码，并评估真实代理媒体，而不是把 `vf=scale` 误作代理。

## 10. 候选播放器横向实测（2026-07-14）

在 Redroid 13 x86_64 上，分别以 MediaStore `content://` URI 启动 mpv-android、Nova Video Player 6.4.40 与 VLC Android 3.7.0，测试 720P H.264 和 4K HEVC Main 10（3840×2160、30 fps、约 20 Mbps）短样片。

| 候选 | 4K 结果 | 可判定证据 | 后续动作 |
| --- | --- | --- | --- |
| mpv-android | 到达 EOF | MediaCodec 两条路径失败，日志明确为软件解码 | 验证 VAAPI/宿主 GPU 与自定义 SMB 输入 |
| Nova Video Player | 未完成播放 | 硬件组件不可用，软件 HEVC 组件初始化失败 | 仅保留交互参考 |
| VLC Android / LibVLC | 到达 EOF | `libvlc input: EOF reached`；硬解状态未知 | 已证伪放弃 |

完整环境、素材和限制见 [26-候选播放器横向POC报告.md](26-候选播放器横向POC报告.md)。本轮无实体显示焦点，不能将 Activity 启动或 EOF 单独解释为画面质量、硬解或交互体验已通过。
