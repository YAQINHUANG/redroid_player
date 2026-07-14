# 26 · 候选播放器横向 POC 报告

**修订历史:**
- V1 (2026-07-14): 记录 mpv-android、Nova Video Player 与 VLC Android 在 Redroid x86_64 的本地 720P、4K HEVC 实测，更新底座选型状态。
- V2 (2026-07-14): 第二轮对抗性审核修正——LibVLC 优先理由从"官方支持硬解"改为"内建 SMB + AAR 可嵌入性"；判断列加"仅 5s 样片 liveness"前缀；补交叉引用说明 POC 用官方 APK 而非本项目自定义构建。
- V3 (2026-07-14): 新增 mpv VA-API 构建 APK 的本地 4K 硬解实测——`[vd:info] Using hardware decoding (vaapi-copy)` 确认，VA-API 1.22/iHD 驱动正常，dmabuf-interop-gl 编译通过。证据 1（解码器名）和证据 2（稳定帧）已采集。

## 1. 目的与边界

本 POC 用官方发布的 x86_64 APK 验证候选播放器在当前 Redroid 环境的本地播放能力，为 NAS SMB、时间线和播放器内核选型排除明显不成立的路线。

本轮不验证源码集成、真实 SMB、显示画面质量、拖拽时间线和宿主 GPU 占用；因此不能据此宣称硬解已经可用。

## 2. 环境与方法

| 项目 | 值 |
|---|---|
| 容器 | Redroid 13，`redroid13_x86_64` |
| 连接方式 | ADB `192.168.192.159:5555` |
| mpv-android | `2026-04-25-release`，包名 `is.xyz.mpv` |
| Nova Video Player | `6.4.40-20260628.2232`，包名 `org.courville.nova` |
| VLC Android | `3.7.0`，包名 `org.videolan.vlc` |
| 启动方式 | 授予视频读取权限后，以 Android MediaStore `content://` URI 显式启动播放器 |
| 完成判据 | 播放器日志出现媒体解析和 `EOF`；无物理显示焦点，未把启动 Activity 视为画面验证 |

Nova 和 VLC 均从项目官方发布页下载并校验 SHA-256。Nova 官方发行版为 Apache-2.0；VLC Android 应用为 GPL，LibVLC 为 LGPL，集成时必须只接入 LibVLC 产物并完成许可证复核。[Nova 发布页](https://github.com/nova-video-player/aos-AVP/releases) [VLC Android 仓库](https://github.com/videolan/vlc-android)

## 3. 测试媒体

| 样片 | 参数 | 用途 |
|---|---|---|
| `sample_720p_h264.mp4` | H.264 High，1280×720，30 fps，约 427 kbps，5 秒 | 验证本地文件启动路径 |
| `generated_4k_hevc_main10_20mbps_5s.mp4` | HEVC Main 10，3840×2160，30 fps，约 20.26 Mbps，5 秒 | 验证 4K HEVC 解码路径 |

4K 样片是短时、固定码率的合成素材，不代表 NAS 上长片、复杂 GOP、HDR、杜比视界或高码率峰值。

## 4. 结果

| 候选 | 720P H.264 | 4K HEVC Main 10 | 解码证据 | 当前判断 |
|---|---|---|---|---|
| mpv-android | 启动并播放 | 播放至 EOF | `hevc_mediacodec` 与 `mediacodec-copy` 启动失败，随后日志明确为 `Using software decoding` | 仅 5s 样片 liveness，非流畅度/硬解判定：播放控制和自定义输入路线可保留；当前不能作为硬解已验证的结论 |
| Nova Video Player | 启动并播放 | 未完成播放 | `OMX(hw)` 被拒绝，Google HEVC 软件组件初始化报错，随后原生解码接口缺失 | 仅 5s 样片 liveness，非流畅度/硬解判定：NAS 产品交互与媒体库可继续参考；当前环境不作为播放底座候选 |
| VLC Android / LibVLC | 启动并播放 | 播放至 EOF | 日志出现 `libvlc input: EOF reached`，但未取得硬解或软解选择的可判定日志 | 仅 5s 样片 liveness，非流畅度/硬解判定：进入下一轮 SMB 与可嵌入性验证 |

三者在 720P 样片上都能被 Android 显式启动。mpv 的 720P 日志同样落到软件解码；Nova 的日志命中 `OMX.google.h264.decoder`，这是 Google 软件组件，不能算作硬解证据。

## 5. 选型结论

生产底座尚未最终确定，原先“mpv-android 是唯一生产底座”的结论失效。

- **LibVLC 是下一轮优先候选**：本轮本地 4K 样片到达 EOF（仅 liveness），优先理由是**内建 SMB 多根目录浏览能力**（mpv 需自建 libsmb2 注入，而这正是本项目要写的核心代码）和 **AAR 可嵌入性**（回调/字幕/时间线扩展边界清晰）。Android 侧硬解仍取决于 MediaCodec/VA-API，与 mpv 同等未证——不把"官方声称支持硬解"等同于"本环境能硬解"。下一步验证其 AAR 嵌入、SMB 多根目录、真实 NAS 长片及时间线扩展成本。[LibVLC 功能说明](https://github.com/videolan/vlc-android)
- **mpv-android 保留为高可控备选**：适合自定义输入、精确播放控制和时间线代理路线，但本环境 MediaCodec 失败，必须单独验证 VAAPI/宿主 GPU 透传，不能把软件回退包装为硬解成功。[mpv-android 仓库](https://github.com/mpv-android/mpv-android)
- **Nova 不进入当前播放内核路线**：其 NAS 产品能力可作为交互参考，但这轮 4K 直放失败，且源码由多个仓库组成，短期不值得承担二次集成成本。

## 6. 未关闭验证项

1. 提供可访问的 NAS SMB 测试账号、至少一个真实高码率长片和可复现的文件路径；分别验证 LibVLC 内建 SMB 与 mpv 自定义 SMB 输入。
2. 在宿主机采集 VAAPI/Intel GPU 计数，并同时保留 Android 播放器日志，形成“容器接口、播放器选择、宿主 GPU 活动”三项硬解证据。
3. 用最小宿主工程验证 LibVLC AAR 的 Surface 生命周期、错误回调、外部字幕和时间线缩略图/代理素材的接入边界。
4. 以同一真实 SMB 长片比较首帧、拖动恢复、音画同步、后台恢复和连续播放稳定性后，再冻结底座。
