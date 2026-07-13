# 14 · 技术验证 APK 方案（Phase 0）

**修订历史:**
- V1 (2026-07-13): 定义最小 P0 APK、测试步骤、指标和通过标准。
- V2 (2026-07-13): 重心转向"成熟播放器做底座 + 注入 NAS SMB + 时间线"。据用户决策：Phase 0 改为 **mpvKt vs mpv-android 双底座对比 POC**；A7 预览两方案（Surface/Bitmap）实测；A8 缩略图分层策略实测（参考文档 22）；根据用户确认收敛部分前置盲点。
- V3 (2026-07-13): 补 **构建环境结论**——本机以 **WSL2/Ubuntu** 充当 x86_64 构建机（mpv-android 已实机跑通构建，产物含全部 x86_64 .so）；部署回 Windows 用 `adb.exe`；Redroid 设备 IP `192.168.192.159`。完整坑位与流程见 **文档 24**。

## 0. 本阶段目标（对齐重心）

用户需求已明确：**不从零造播放器，而是在成熟播放器上加两样东西——NAS SMB 文件夹 + 剪辑式时间线控制**。因此 Phase 0 不再验证"能否自建播放器"，而是回答三个问题：

1. **选哪个底座**：mpvKt 与 mpv-android，哪个在 Redroid 上更省事、更稳、更易注入时间线？
2. **NAS 能不能白嫖进底座**：libsmb2 + `mpv_stream_cb_add_ro` 自定义流能否喂给底座的 libmpv 播放 4K？
3. **时间线预览落点（A7/A8）**：预览输出走 Surface 还是 Bitmap，极端缩放缩略图吞吐能否达标？

## 1. 双底座对比 POC（核心变化）

两个底座各构建一个可运行的 x86_64 APK，跑同一套测试项，用数据选型：

| 对比维度 | mpvKt | mpv-android |
|----------|-------|-------------|
| x86_64 构建能否成功装进 Redroid | 记录 | 记录 |
| 自带解码是否命中硬解（三证据） | 记录 | 记录 |
| 现成手势/PiP/播放记忆在 Redroid 是否可用 | 记录 | 记录 |
| 注入自定义 SMB 流的改造成本 | 记录（Compose 架构） | 记录（View 架构） |
| 注入固定中线时间线的改造成本 | 记录 | 记录 |
| 首帧时间 / 稳定性 / 内存峰值 | 记录 | 记录 |

**选型判据**：在"硬解可用 + SMB 流可注入 + 时间线可注入"三项都过的前提下，取**改造成本更低、交互更成熟**者。默认倾向 mpvKt（Compose + 成熟交互），若其 Compose 架构注入 Surface 预览过于复杂则回退 mpv-android。

## 2. 最小范围（单页验证）

在选定底座的分支上，最小验证页：输入一组 SMB 连接参数 → 选一个 4K 文件 → 显示 libmpv Surface → 解码模式切换 → 读取速度 / 缓存 / codec / 丢帧 → 一条简易固定中线时间线（含缩略条与拖动预览）。不做完整文件管理、收藏、播放列表、正式视觉设计。

## 3. 验证顺序

1. **双底座构建**：**WSL2/Ubuntu 充当 x86_64 构建机**（本机 Windows 无 Linux 构建机；mpv-android 已于 2026-07-13 实机跑通构建，产出含全部 x86_64 .so 的 APK）。分别编译 mpvKt、mpv-android 的 x86_64 版本，装入目标 Redroid。完整坑位、正确流程与一键命令见 **文档 24（WSL2/Ubuntu 构建与部署手册）**。
2. **本地文件播放**：先排除 SMB 变量，确认两底座在 Redroid 能起、能播、能硬解。
3. **SMB Native Stream 注入**：同一文件经 libsmb2 + `mpv_stream_cb_add_ro` 播放，验证自定义流能喂进底座 libmpv。
4. **解码模式**：依次测 `mediacodec` → `mediacodec-copy` → `hwdec=no`（软解保底）；VA-API 作为**独立 POC**验证"解出的帧能否上 Android Surface"（A1），不作为默认路径。
5. **证据采集**：codec 声明、实际解码器、帧输出、宿主机 `intel_gpu_top`（三证据齐全才判硬解通过）。
6. **A7 预览落点对比**：同一文件，测 (a) 独立 Surface 直渲 与 (b) Bitmap 喂 UI 两条路的 scrub 帧率 / 反馈延迟 P95 / 内存 / 位深；各再叠加"低分辨率预览解码"测一组（参考文档 22 代理思想）。
7. **A8 缩略图吞吐**：10 秒可见窗、0.25–0.5s 间隔（约 20–40 槽位）下，测"可视优先 + 后台预热 + 关键帧对齐 + 低分辨率"的缩略图能否 <500ms 稳定返回；不达标记录降级路径。
8. **大文件与网络**：80–100GB 文件顺序播放、短退、长跳、断线重连。

## 4. 每项测试的共同日志

记录测试 ID、底座标识、文件指纹、连接 ID、媒体参数、解码模式、开始/结束时间、首帧时间、读取吞吐、缓存时长、P95/P99 Seek 延迟、总丢帧、解码丢帧、内存峰值、错误码和回退原因。日志脱敏，不记录密码。

## 5. 通过标准

- 两底座至少一个 x86_64 APK 可稳定安装并播放本地文件与 SMB 文件。
- SMB 顺序读取达到目标网络 300 Mbps 设计目标或明确记录瓶颈。
- 至少一种解码模式能稳定播放目标测试文件；硬解只有在三项真实性证据齐全时标记通过。
- Scrub 旧请求不覆盖最新请求；松手后误差不超过 1 帧间隔。
- A7 至少一条路（Surface 或 Bitmap）在极端缩放下达到可接受帧率与延迟；A8 缩略图在降级策略内可用。
- 任何失败都能切换到可观察的下一模式，不黑屏无提示。
- **产出一份底座选型结论**（mpvKt / mpv-android + 理由 + 数据）。

## 6. 失败替代

- 底座构建失败：冻结上游版本、修复构建环境；两底座都失败再评估 LibVLC。
- Stream 回调不稳定：启用 SMBJ + HTTP Range 原型（`mpv_stream_cb_add_ro` 头文件自警"不稳定"，需隔离层包裹）。
- 双实例资源过高：独立 FFmpeg 取帧并降低预览频率，或走文档 22 的"局部代理缓存"。
- A7 两路都扛不住极端缩放：A8 降级为"仅缓存瓦片 + 主实例暂停帧"。

## 7. 已据用户确认收敛的前置项（不再阻塞 Phase 0）

- **硬解**：用户实测其他播放器在 Redroid 播放时 fnOS GPU 有占用 → 硬解基本可用，A1 从"阻断级"降为"POC 内确认落点"。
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

## 9. Phase 0 初步验证结果（mpv-android 底座）

已于 2026-07-13 完成 mpv-android x86_64 的**构建 → 部署 → 启动 → 本地视频播放**验证，Redroid 设备 `192.168.192.159:5555`。

| 验证项 | 结果 | 关键证据 |
|--------|------|----------|
| APK 安装 | ✅ 成功 | `adb install` 返回 `Success`；包名 `is.xyz.mpv` 已安装 |
| App 启动 | ✅ 成功 | 主界面（打开目录树 / 打开 URL / 旧文件选择器 / 设置）正常渲染 |
| 本地 720p H.264 播放 | ✅ 成功 | 测试片 `test_assets/sample_720p_h264.mp4` 播放至 EOF；画面为彩条测试图；logcat `playback restart complete` |
| 容器 `/dev/dri` 透传 | ✅ 就绪 | `ls /dev/dri` 可见 `card0` (226,0) 与 `renderD128` (226,128) |
| 默认硬解（MediaCodec） | ❌ 失败 | logcat：`MediaCodec 0x0 failed to start`、`Both surface and native_window are NULL` |
| 默认硬解（VA-API） | ❌ 未启用 | 默认构建的 `enabled features` 中无 `vaapi`；configuration 无 VA-API 开关 |
| 720p 软解 | ✅ 成功 | 回退 `software decoding` 后 720p 30fps 正常播放 |

**关键结论**：
1. **mpv-android 默认 x86_64 构建能跑通播放链路，但默认不提供 4K 硬解能力**。默认仅走 Android MediaCodec，而 x86_64 Redroid 上没有可用的 MediaCodec H.264 解码器。
2. **硬解目标必须启用 VA-API**：`/dev/dri` 已透传，但 libmpv 构建时未启用 `vaapi`。若继续使用 mpv-android，需要修改 `buildscripts/deps/mpv` / FFmpeg 的 meson/build 配置以启用 VA-API，并确保 Redroid 容器内有 `libva` + Intel iHD 驱动（`i965_drv_video` / `iHD_drv_video`）可用。
3. **mpyKt 底座**需同步验证：如果 mpvKt 的预构建 libmpv 同样未启用 VA-API，也会遇到相同问题；需要确认 mpvKt 是否提供自定义 libmpv 构建路径。

**下一步**：在 mpvKt vs mpv-android 双底座中分别确认 VA-API 改造可行性，或改用 FFmpeg 软解 + 代理缓存作为保底方案。

