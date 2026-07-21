# V2-PERF-ACCEPT 测试验收切片计划

**修订历史:**

- V1 (2026-07-22): 初始版本。PRD §性能目标第 82 行（80–100 GB 4K Remux 连续播放 30 分钟稳定性）+ §验收原则第 99 行（SMB 断线恢复）硬性验收测试矩阵。基于用户 4 项约束确认（无 100GB 媒体 / 无 fnOS SSH / 无外部断网手段 / F 改 Seek 中部）设计客户端侧模拟方案 + 73.8GB 4K REMUX 媒体偏差说明。
- V2 (2026-07-22): 内环③对抗审查修订。Subagent A（0C/1H/4M/3L）+ Subagent B（1C/2H/3M/3L）。修复阻断项：C-1 §4.3 错误码映射按代码事实重写（播放 stream 路径不调 `set_smb_error_code`，仅 browse session 路径有错误码前缀）；H-1 M1 删除 `adb shell am broadcast` 不可行选项，明确 UI 触发路径；H-2 统一 §3.1 与 §4.1 文件名为完整版（含「内封简繁英双语特效字幕」）。修复非阻断项：M-1 场景 B 标题改为「浏览会话空闲超时重连」；M-2 PathRedactor 描述精确化（Kotlin 侧 vs native 侧）；M-3 EACCES 映射路径差异说明；L-1 场景 B 客观验收标准；L-2 双指缩放保持 V46 弱旁证明示；L-3 场景 C 恢复 host 后重启应用说明。Subagent A H-1（PROJECT-PROGRESS.md「当前基线」表 HEAD 字段仍写 `3dd4741`，实际 HEAD=`af0ff1f`）留待 V54 同步修复；Subagent A M-1（PRD §验收原则第 99 行 4 项硬性验收覆盖声明）在 §1.2 补充说明。
- V3 (2026-07-22): 内环③第二轮对抗审查修订。Subagent A（0C/1H/0M/0L，代码事实核查）+ Subagent B（0C/0H/4M/3L，流程合规）。修复阻断项：H-1 §4.2 场景 A 「打开 URL」路径与代码事实不符（`MPVActivity.kt:1388` 用 `loadfile <uri> append` 非 `replace`，`append` 不替换当前播放、不触发旧 SmbCookie 关闭），剔除该子路径仅保留「退出播放器 → 重新点击文件」路径。修复非阻断项：M-1 §7.1 增加 AGENTS.md 5 条时间线硬门禁逐项映射表；M-2 §5 V53 6 Low 项补全 L-1/L-5/L-6 处理说明（L-1/L-6 留待后续切片，L-5 本切片顺手修）；M-3 §4.2 场景 A 后增加场景 B-F 证据清单统一说明；M-4 §6 内环④ TDD 转测试矩阵执行映射说明；L-1 §6 内环①脏树分类说明；L-2 §6 内环③出口条件显式标注；L-3 §6 内环⑥出口条件显式标注。Subagent B 评分通过（带 WARN），无阻断项。
- V4 (2026-07-22): 内环④执行中发现两处重大偏差，据实修订。**(1)** §3.1 媒体表重大修正：「73.8GB 头号玩家」实为**目录名**（空目录，非文件大小），共享 "1" 中实际最大 4K 视频文件为 `X-Men.First.Class.2011.2160p.BluRay.REMUX.HEVC.DTS-HD.MA.5.1-FGT.mkv`（42.0 GB）。PRD §性能目标第 82 行要求 80–100GB，42GB 偏差 47.5%（差 PRD 下限 38GB），不属同一量级。30min 稳定性测试改用 42GB X-Men 为主测媒体，标 PASS-WEAK 且**不可升级为 PASS**（除非获取 ≥80GB 媒体）。**(2)** §4.1 新增「§4.1.1 硬解失败发现（Critical Blocker）」：内环④执行 42GB X-Men 播放时，logcat 确认 mpv 尝试 `hevc_mediacodec` + `hevc_mediacodec-copy` 均失败（Redroid 容器无 HEVC 硬件 MediaCodec 解码器），最终退化为纯软解。根因：`mpv.sh:24` 显式 `-Dvaapi=disabled -Dvaapi-drm=disabled`（注释「no Intel GPU /dev/dri」与实际环境矛盾——容器有 `/dev/dri/renderD128` + `libva.so.2` + Intel i3-12100T iGPU），且 `patch_vaapi_drm.py` / `patch_main_cpp.py` 两份 VAAPI patch 脚本存在但无任何 build 脚本调用。修复需构建脚本 + native 重编译 + Kotlin DecodeMode 三层联动，超出本测试验收切片范围。**§1.2 V2 完整交付判定修订**：硬解保持是 PRD §验收原则硬性标准，本切片发现该标准在当前构建下无法满足，**V2 不可标 Closed**；建议新切片 R0-8「启用 VAAPI 硬解（x86_64 Redroid）」作为前置阻塞项。详见 `build_output/v2_perf_accept_qa/100gb_30min/HARDDEC_FAILURE_FINDING.md`。

## 1. 范围与目标

### 1.1 切片性质

本切片是**测试验收切片**，不是功能开发切片。主要工作：

- 真机长时间播放 + SMB 断线恢复测试矩阵执行
- 证据采集与归档
- 若测试发现需修复的代码，走 RED→GREEN→REFACTOR

### 1.2 验收范围（PRD 硬性验收）

| PRD 条目 | 验收内容 | 验收强度 |
| --- | --- | --- |
| §性能目标第 82 行 | 80–100 GB 4K Remux 连续播放 30 分钟稳定性 | PASS-WEAK（用 42GB X-Men 媒体，差 PRD 下限 38GB / 47.5%，**不可升级为 PASS**） |
| §验收原则第 99 行 | SMB 断线恢复 | PASS-WEAK（6 场景全部客户端侧模拟，非服务端真实断线） |
| §验收原则第 99 行 | 硬解保持（hwdec=vaapi-copy 或同等） | **FAIL**（Critical Blocker；详见 §4.1.1） |

**§验收原则第 99 行 4 项硬性验收覆盖说明**：PRD §验收原则第 99 行实际含 4 项硬性验收（硬解 / HDR / SMB 断线恢复 / 100GB 级 Seek）。本切片覆盖「SMB 断线恢复」与「100GB 级稳定性（30min）」两项；**硬解项在本切片发现 Critical Blocker**（详见 §4.1.1），原 V2-INTERACT-1 切片场景 5/6.3 的 `hevc_mediacodec` 硬解 + bt.709 色彩 + 162.1Mbps 验收结论需复核（可能仅针对短媒体有效，长媒 4K HEVC 主 10 profile 在当前构建下退化为软解）；HDR 项不在本切片单独验收。100GB 级 Seek 不在本切片单独验收（用户约束 F 改 Seek 中部触发新缓冲，属弱旁证）。

**V2 完整交付判定**：由于硬解保持项 FAIL，**V2 不可标 Closed**。建议新切片 R0-8「启用 VAAPI 硬解（x86_64 Redroid）」作为前置阻塞项；R0-8 完成后重跑本切片 100GB 30min 稳定性 + 硬解保持验证。

### 1.3 不在范围

- 功能开发（除非测试发现需修复）
- R0-7 libsmb2 凭证（Critical 开放，需用户授权另开切片）
- 100GB 级 Seek（PRD §验收原则第 99 行提及，本切片仅 30min 稳定性 + SMB 断线恢复）
- V1.5 复制/移动/传输/冲突
- 时间线 A/D 弱旁证强化

## 2. 前置确认（用户已答）

| 不确定项 | 用户回答 | 影响 |
| --- | --- | --- |
| 100GB 媒体是否存在 | 无 100GB，用现有最大 4K | 用 73.8GB 头号玩家 4K REMUX，标 PASS-WEAK |
| fnOS SSH 权限 | 无 SSH，A/D 改模拟 | A/D 走客户端模拟，非服务端真实断线 |
| 外部断网手段 | 无外部断网手段 | B/C 走客户端模拟 |
| 场景 F 触发方式 | 改 Seek 到中部触发新缓冲 | F 走 Seek 中部 + 客户端模拟断线 |

## 3. 媒体与设备基线

### 3.1 测试媒体

| 媒体 | 大小 | 编码 | 用途 |
| --- | --- | --- | --- |
| X-Men.First.Class.2011.2160p.BluRay.REMUX.HEVC.DTS-HD.MA.5.1-FGT.mkv | 42.0 GB | 4K HEVC REMUX（Main 10 profile，DTS-HD MA 5.1） | **主测媒体**（30min 稳定性 + SMB 断线 6 场景；V4 修订：原 73.8GB 头号玩家为空目录，非文件大小） |
| timeline_4k_smb_100s.mp4 | 241.6 MB | 4K HEVC | SMB 断线快速验证（短媒体） |
| v2close_90s.mp4 | 2.0 MB | 短媒体 | 备用 |

**偏差说明（V4 修订）**：PRD §性能目标第 82 行要求 80–100 GB 4K Remux。共享 "1" 内**无任何 ≥80GB 视频**：

- `Top154.头号玩家 (2018)...[73.8G]`：**目录名**（空目录，非文件大小），原 V1-V3 计划误将其当作 73.8GB 文件
- `X-Men.First.Class.2011.2160p.BluRay.REMUX.HEVC.DTS-HD.MA.5.1-FGT.mkv`：实际 42.0 GB，为共享 "1" 中最大视频文件

现有最大媒体 42GB X-Men 差 PRD 下限 38GB（47.5%），**不属同一量级**。30 分钟稳定性结论限定为「42GB 4K REMUX 级别」，标 PASS-WEAK，**不可升级为 PASS**（除非用户后续获取 ≥80GB 媒体补测）。

**实际 4K HEVC 解码路径**（V4 新增）：logcat 确认当前构建下 mpv 走纯软解（`hevc_mediacodec` + `hevc_mediacodec-copy` 均失败，详见 §4.1.1）。42GB 4K HEVC Main 10 软解对 i3-12100T（4 核 8 线程）CPU 负载重，丢帧率可能 >1%，30min 稳定性测试的其他 4 项标准（无崩溃/丢帧率/缓存稳定/SMB 连接稳定）在软解下的实测数据仍采集，但硬解保持项已确定 FAIL。

### 3.2 设备角色（AGENTS.md 硬门禁）

| 设备 | 角色 | 允许操作 |
| --- | --- | --- |
| 192.168.192.159:5555 | 参考机只读 | 禁止安装/停止/清除/改配置/写入媒体 |
| 192.168.192.159:5556 | 新机可测试 | 安装通用 APK、播放、采证 |
| fnOS NAS | SMB 服务端只读 | 禁止写入/删除文件 |

### 3.3 APK 基线

- 当前 HEAD：`af0ff1f`（V53 文档同步 commit；零业务 diff）
- V53 业务基线：`3dd4741`（V52 切片 V2-INTERACT-1 commit）
- 5556 当前已装：versionCode=8046（对应 `3dd4741`）
- 计划：重新安装当前 HEAD 的通用 Debug APK（即使 V53 零业务 diff，重装确保基线一致）
- APK 路径：`app/build/outputs/apk/default/debug/app-default-universal-debug.apk`

## 4. 测试矩阵

### 4.1 主线 1：42GB 4K REMUX 30 分钟稳定性（V4 修订）

**测试步骤**：

1. 在 5556 安装当前 HEAD 通用 Debug APK（已安装 versionCode=8046）
2. 通过 SMB 浏览器打开 `nassmb://smb/r1/X-Men.First.Class.2011.2160p.BluRay.REMUX.HEVC.DTS-HD.MA.5.1-FGT.mkv`（rootId=1，从最近播放或浏览路径触发）
3. 启动播放，连续播放 ≥30 分钟
4. 期间采集：
   - logcat 全程录制（过滤 SMB / timeline / mpv / hevc / hwdec 关键字）
   - 诊断 HUD 截图每 5 分钟 1 张（含 dropped / cache / speed / hwdec 字段）
   - 30 分钟结束时采 media info 截图
5. 播放期间手动验证一次（无回归）：
   - 拖动时间线（Scrub）
   - 双指缩放（V46 已确认保持；本轮无相关代码改动；ADB 单指不能替代双指验收，保持 V46 弱旁证，标 PASS-WEAK）
   - 长按倍速
   - 双击快进/后退
   - 画面横滑
   - 收藏

**验收标准**（5 项，V4 修订硬解保持项已确定 FAIL）：

| 标准 | 状态 | 说明 |
| --- | --- | --- |
| 无崩溃/无ANR/无OOM | 待测 | 30min 全程监控 |
| 丢帧率 < 1% | 待测 | 软解下大概率失败；HUD `dropped` 字段 |
| 缓存稳定 | 待测 | 无持续 underrun |
| **硬解保持** | **FAIL** | 详见 §4.1.1；Critical Blocker |
| SMB 连接稳定 | 待测 | 无重连风暴 |
| 时间线功能无回归 | 待测 | 6 项手动验证 |

**证据归档**：`build_output/v2_perf_accept_qa/100gb_30min/`

- `baseline_build.log`（基线构建日志）
- `install.log`（APK 安装日志）
- `logcat_30min.txt`（全程 logcat）
- `hud_00min.png` ~ `hud_30min.png`（每 5 分钟 HUD 截图，共 7 张）
- `media_info_end.png`（30min 结束时 media info 截图）
- `regression_check.md`（6 项手动回归验证结论）
- `HARDDEC_FAILURE_FINDING.md`（硬解失败发现报告，V4 新增）
- `summary.txt`（PASS/FAIL/WEAK 结论）

#### 4.1.1 硬解失败发现（Critical Blocker，V4 新增）

**发现时间**：2026-07-21 09:41（Beijing）

**现象**：42GB 4K HEVC Remux 媒体播放时，mpv 无法启用硬件解码，退化为纯软解。logcat 关键证据（`09:37:53.088-09:37:53.092`）：

```
[vd:v] Codec profile: Main 10 (0x2)
[vd:v] Requesting pixfmt 'mediacodec' from decoder.
[ffmpeg/video:error] hevc_mediacodec: MediaCodec 0x0 failed to start
[vd:error] Could not open codec.
[vd:v] Looking at hwdec hevc_mediacodec-mediacodec-copy...
[ffmpeg/video:error] hevc_mediacodec: Both surface and native_window are NULL
[ffmpeg/video:error] hevc_mediacodec: MediaCodec 0x0 failed to start
[vd:v] Using software decoding.
[vd:v] Selected decoder: hevc - HEVC (High Efficiency Video Coding)
```

**根因**（三层联动缺失）：

1. **环境侧资源齐全**：Redroid 容器有 `/dev/dri/card0` + `/dev/dri/renderD128` + `/vendor/lib64/libva.so.2` + `libva-drm.so.2`，CPU 为 Intel i3-12100T（12 代 Alder Lake，iGPU 支持 HEVC Main 10 硬解），ABI=x86_64。**VAAPI 硬解所需资源全部就位**。
2. **构建侧显式禁用**：`github/mpv-android/buildscripts/scripts/mpv.sh:24` 设置 `-Dvaapi=disabled -Dvaapi-drm=disabled`。注释「no Intel GPU /dev/dri」（第 18 行）与实际环境矛盾，注释过时。
3. **VAAPI patch 休眠**：`buildscripts/scripts/patch_vaapi_drm.py`（修改 mpv `hwdec_vaapi.c` 主动打开 `/dev/dri/renderD128`）+ `patch_main_cpp.py`（注入 `setup_libva_env` 设置 `LIBVA_DRIVERS_PATH` + `LIBVA_DRIVER_NAME=iHD`）两份 patch 脚本存在但**无任何 build 脚本调用**。
4. **运行时缺 VAAPI 选项**：`DecodeMode.kt` 枚举仅 `AUTO(mediacodec,mediacodec-copy)` / `MEDIACODEC` / `MEDIACODEC_COPY` / `SOFTWARE`，无 `VAAPI` / `VAAPI_COPY` 项。
5. **测试侧已存在期望**：`DiagnosticSnapshotTest.kt:39` 测试夹具 `actualDecoder = "vaapi-copy"`，说明设计意图本就是使用 vaapi-copy，但实现未跟上。

**修复方案（建议新切片 R0-8）**：

- Layer 1（构建）：`mpv.sh` 改 `-Dvaapi=enabled -Dvaapi-drm=enabled` + 调用 `patch_vaapi_drm.py` + `patch_main_cpp.py`；WSL 安装 `libva-dev` + `libva-drm-dev`；打包 `iHD_drv_video.so` 到 jniLibs
- Layer 2（Kotlin）：`DecodeMode` 新增 `VAAPI` / `VAAPI_COPY` 项；`AUTO` 按 ABI 分流（x86_64 → `vaapi,vaapi-copy`；arm64 → `mediacodec,mediacodec-copy`）；新增 `R.string.decode_mode_vaapi` 等 zh-rCN 字符串
- Layer 3（验证）：WSL 重构 libmpv + APK（30+ 分钟）；真机验证 `hwdec-current=vaapi-copy`；重跑 V2-PERF-ACCEPT 100GB 30min

**本切片处置**：硬解保持项已确定 FAIL，**V2 不可标 Closed**。其他 4 项标准仍按计划采集实测数据。完整发现报告归档 `build_output/v2_perf_accept_qa/100gb_30min/HARDDEC_FAILURE_FINDING.md`。

**对 V2-INTERACT-1 切片硬解验收结论的影响**：V2-INTERACT-1 场景 5/6.3 曾验收 `hevc_mediacodec` 硬解 + bt.709 色彩 + 162.1Mbps PASS。本切片发现 4K HEVC Main 10 长媒在当前构建下退化为软解，原 V2-INTERACT-1 验收结论需复核（可能仅针对短媒体/不同 profile 有效）。建议在 R0-8 切片中重跑 V2-INTERACT-1 硬解验收场景以确认。

### 4.2 主线 2：SMB 断线恢复测试矩阵（6 场景）

**客户端模拟方案总述**：

由于 5556 是 Redroid 容器（uid=shell 非 root，无 `ip link` / `ip route add blackhole` 权限）+ 无 fnOS SSH + 无外部断网手段，所有 6 场景只能通过**客户端侧模拟**触发 SMB 重连或连接失败。**这不等同 PRD §验收原则第 99 行要求的真实实测**，因此 6 场景全部标 PASS-WEAK。

**模拟手段**：

| 手段 | 实现 | 适用场景 |
| --- | --- | --- |
| M1 重新加载文件 | 通过 mpv `loadfile <uri> replace` 命令触发 `smb_open_cb` 重新执行 | A / D / E / F |
| M2 临时改 SMB host | 通过应用 UI 修改 SMB root host 为不可达 IP（10.255.255.1），重新打开文件触发连接失败 | C |
| M3 等待会话超时 | 暂停播放 ≥5 分钟（`SMB_SESSION_IDLE_TIMEOUT=300s`）触发浏览会话重连 | B（弱模拟） |

#### 场景 A：播放中 SMB 服务重启（模拟）

**操作**：

1. 播放 73.8GB 媒体 ≥1 分钟
2. 通过 UI 退出播放器（按返回键 finish MPVActivity）→ 在 SMB 浏览器重新点击当前文件 → 触发 `smb_open_cb` 重新执行
3. 观察：旧 SmbCookie 关闭 → 新 SmbCookie 创建 → 播放恢复

**UI 触发路径说明**：
- **可行路径**：退出播放器（finish MPVActivity）→ SMB 浏览器重新点击文件 → `Intent.ACTION_VIEW` 启动新 MPVActivity → `onCreate` → `playFile` → `smb_open_cb` 重新执行
- **不可行路径**（V2 修订剔除）：播放器菜单「打开 URL」→ 粘贴 SMB URI。`MPVActivity.kt:1388` 实际使用 `loadfile <uri> append`（非 `replace`），`append` 模式把 URI 加到 playlist 末尾，**不会替换**当前播放，**不会触发**旧 SmbCookie 关闭，不符合场景 A 验收目标
- mpv-android 无 `am broadcast` 触发 loadfile 的 BroadcastReceiver，只能走 UI 路径

**预期**：

- 旧 SMB 连接 `smb_close_cb` 关闭（logcat 可见 `smb2_disconnect_share` + `smb2_destroy_context`）
- 新 SMB 连接 `smb_open_cb` 重新执行（logcat 可见 `smb2_connect_share` + `smb2_open`）
- 播放器不崩溃、不绿屏/花屏
- 播放位置丢失（新 MPVActivity 实例从 0 开始），需手动 seek 回原位置

**证据归档**：`build_output/v2_perf_accept_qa/smb_disconnect/A/`

- `logcat.txt`（断线瞬间 + 恢复后 30s）
- `hud_disconnect.png` / `hud_recover.png`
- `recovery_behavior.txt`（恢复行为记录）

**场景 B/C/D/E/F 证据清单统一说明**：每个场景归档目录下证据清单同场景 A（`logcat.txt` + `hud_disconnect.png` + `hud_recover.png` + `recovery_behavior.txt`）；场景 B 额外含 `idle_timeout_logcat.txt`（5 分钟暂停期间的浏览会话超时日志片段）。

#### 场景 B：浏览会话空闲超时重连（模拟）

**操作**：

1. 播放 73.8GB 媒体 ≥1 分钟
2. 暂停播放 ≥5 分钟（触发浏览会话空闲超时；播放 stream cookie 不受影响，仅浏览会话重连）
3. 恢复播放，观察是否继续
4. 在恢复播放后立即进入 SMB 浏览器，触发浏览会话重连路径

**预期**：

- 浏览会话 `get_or_create_browse_session` 检测到 idle timeout，触发 `smb2_disconnect_share` + 重新连接
- 播放 stream cookie（独立 smb2_context）不受影响
- 播放器不崩溃

**客观验收标准**：logcat 中可观测 `browse session idle timeout, reconnecting` 或等价日志（`SMB_SESSION_IDLE_TIMEOUT=300s` 触发）；播放 stream 不中断（无 `smb2_pread failed` 连续错误）。

**说明**：此为弱模拟，仅验证浏览会话超时重连，不验证播放 stream 网络中断。场景标题从原「网络中断」改为「浏览会话空闲超时重连」以准确反映实际触发路径。

**证据归档**：`build_output/v2_perf_accept_qa/smb_disconnect/B/`

#### 场景 C：播放中 IP 不可达（模拟）

**操作**：

1. 播放 timeline_4k_smb_100s.mp4（短媒体，便于快速验证）
2. 通过应用 UI 进入 SMB 根管理，编辑当前 root，将 host 改为 `10.255.255.1`（不可达 IP）
3. 退出播放，重新打开同一文件
4. 观察：连接失败 → 错误显示 → 恢复 host 后重新打开

**预期**：

- `smb_connect_and_open` 失败，返回 `MPV_ERROR_LOADING_FAILED`
- 错误码 7（NETWORK）正确映射（`set_smb_error_code(7, ...)`）
- 播放器显示明确错误（不绿屏/花屏）
- 密码不入日志（PathRedactor 覆盖）
- 恢复 host 后重新打开成功

**说明**：此场景需修改 app 配置，测试后必须恢复原 host。恢复 host 后需重启应用（强制停止 + 重新启动）以确保 SmbRootConfig 重新加载，避免缓存旧 host。

**证据归档**：`build_output/v2_perf_accept_qa/smb_disconnect/C/`

#### 场景 D：播放中 SMB 会话超时（模拟）

**操作**：

1. 播放 73.8GB 媒体 ≥1 分钟
2. 通过 `loadfile <uri> replace` 重新加载（与 A 相同手段，但关注会话级行为）
3. 观察：旧会话关闭 → 新会话建立

**预期**：同场景 A

**说明**：A/D 在客户端模拟下行为等价，区别仅在描述维度（服务重启 vs 会话超时）。

**证据归档**：`build_output/v2_perf_accept_qa/smb_disconnect/D/`

#### 场景 E：暂停状态下断线 → 恢复后继续播放（模拟）

**操作**：

1. 播放 73.8GB 媒体 ≥1 分钟
2. 暂停播放
3. 通过 `loadfile <uri> replace` 重新加载
4. seek 回原暂停位置
5. 恢复播放

**预期**：

- 暂停状态下重连成功
- seek 回原位置后可继续播放
- 播放器不崩溃

**证据归档**：`build_output/v2_perf_accept_qa/smb_disconnect/E/`

#### 场景 F：Seek 到未缓冲区域时断线 → 恢复（模拟）

**操作**：

1. 播放 73.8GB 媒体 ≥1 分钟（缓冲头部）
2. Seek 到 50% 位置（用户指定「中部」）触发新缓冲读取
3. 在 seek 期间通过 `loadfile <uri> replace` 重新加载
4. seek 回 50% 位置
5. 恢复播放

**预期**：

- seek 触发 `smb_seek_cb` 更新 offset
- 重连后 seek 回 50% 位置可继续播放
- 播放器不崩溃

**说明**：用户指定 F 改 Seek 到中部触发新缓冲（非真「未缓冲」边界），标 PASS-WEAK。

**证据归档**：`build_output/v2_perf_accept_qa/smb_disconnect/F/`

### 4.3 SMB 断线恢复统一验收标准

- 播放器不得崩溃
- 断线时显示明确错误（不绿屏/花屏）
- 恢复后可继续播放（自动重连或用户手动重试）
- SMB 错误码映射验收（按 `smb_stream.cpp` 代码事实，分两条路径）：

**路径 1：浏览会话（browse session）路径**
  - 触发：SMB 浏览器操作（list_dir / stat / rename / unlink / mkdir / rmdir / move_to_trash / restore_from_trash / purge_from_trash / verify_trash / add_root）
  - 错误码前缀格式 `CODE:msg`（由 `set_smb_error_code` 写入 `g_smb_last_error`）：
    - 1=AUTH_FAILED（连接/认证失败）
    - 2=PERMISSION_DENIED（EACCES）
    - 3=NOT_FOUND（文件未找到）
    - 7=NETWORK（网络错误）
    - 99=UNKNOWN（兜底）
  - 验收：logcat 中可见 `set_smb_error_code` 调用，Kotlin 侧可解析 CODE 前缀

**路径 2：播放 stream 路径（smb_open_cb → smb_open_real → smb_connect_and_open → smb_read_cb → smb_seek_cb → smb_close_cb）**
  - smb_connect_and_open 失败：调 `set_smb_error`（无错误码前缀），返回 `MPV_ERROR_LOADING_FAILED`（覆盖连接/认证/文件未找到三类）
  - smb_read_cb 失败（`smb2_pread` 错误）：仅 `ALOGE` + 返回 -1，**不调** `set_smb_error_code`，**不映射** project_memory 中的 1/3/7/99 错误码前缀
  - smb_seek_cb（SMB 分支）：仅设置 `c->offset`，无 IO，无错误码
  - 验收：logcat 中播放 stream 路径错误**不出现** `CODE:` 前缀（与浏览会话路径区分）；mpv 层报 `MPV_ERROR_LOADING_FAILED`（open 失败）或读错误（read 失败，mpv 自行处理）

**密码不入日志**：
  - Kotlin 侧 `PathRedactor`（正则匹配 `://user:pass@` 与 `?password=`）覆盖 UI 日志
  - native 侧 `smb_set_config` 仅记录 `pass_len`，不记录 pass 内容
  - 新增日志点必须经 PathRedactor（Kotlin 侧）或仅记录长度（native 侧）

## 5. 顺手清理项（V53 审查遗留）

若本切片有空余容量且不影响主线，顺手清理：

- 补齐 `values-zh-rCN/strings.xml` 缺失的 17 个 V52 新增 key
- 修正 V52 审查报告 §2.1 C1-1 PRD 引用失真（「收藏列表在播放器菜单或快速访问中可访问」在 PRD 中不存在）
- V53 审查 6 Low 注释修正：
  - **L-2/L-3/L-4**（本切片顺手修）：`MPVActivity.kt:2487/2499` 注释标号错位；GestureZone 锁定规则文档描述错位；倍速硬门禁注释措辞偏强
  - **L-1**（留待后续相关切片）：`MPVActivity.kt:2388` 入口守卫保守修复（条件性未来工作，本切片不涉及相关代码改动）
  - **L-5**（本切片顺手修）：V52 修订条目文件数描述不一致（文档级修正）
  - **L-6**（留待后续相关切片）：`BackgroundPlaybackService.grabThumbnail()` 不受 H2 守卫覆盖（条件性未来工作，本切片不涉及相关代码改动）

**约束**：顺手清理不得影响测试验收主线；若主线耗时超预期，跳过顺手清理。

## 6. 执行顺序

1. 内环①已完成：基线 BUILD SUCCESSFUL + 设备/媒体确认；本切片为测试验收切片，无代码改动场景，脏树分类为空
2. 内环②当前：计划文档 V2 落盘（V1 经 Subagent A/B 对抗审查后修订）
3. 内环③下一步：V2 重新提交 ≥2 search subagent 对抗审查；出口：≥2 subagent 审查通过（无 Critical + 无 High）且用户批准
4. 内环④：在 5556 真机逐项执行测试矩阵（本切片为测试验收切片，内环④ 由"多 Subagent 并行 TDD"映射为"测试矩阵执行"；若测试发现需修复的代码，则该子项走 TDD RED→GREEN）
5. 内环⑤：6 场景全部采集证据
6. 内环⑥：search subagent 审查证据链完整性；出口：无未修 Critical/High
7. 内环⑦：同步 PROJECT-PROGRESS.md V54 + 新增对抗审查报告
8. 内环⑧：commit（中文 message，不 push）

## 7. 硬门禁

### 7.1 时间线硬门禁（仍生效）

本切片不改时间线代码，但 30min 播放期间需确认时间线功能无回归（6 项手动验证）。

**AGENTS.md 5 条时间线硬门禁逐项映射**：

| AGENTS.md 硬门禁 | 本切片覆盖方式 |
| --- | --- |
| 1. 拖动预览使用主播放器真实 Surface；不得走 screenshot-raw / grabThumbnail / 全屏 Bitmap 遮罩 / 第二播放器 | §4.1 步骤 5「拖动时间线（Scrub）」手动验证；logcat 监控无 `screenshot-raw` / `grabThumbnail` 调用 |
| 2. 双指缩放期间播放器暂停；不得发 seek / 截图 / 解码 / SMB 请求 | §4.1 步骤 5「双指缩放」保持 V46 弱旁证（ADB 单指不能替代双指验收）；本轮无相关代码改动 |
| 3. 缩放每帧只能重绘当前详情时间线；不得重绑隐藏普通条带 / 详情条带 / HUD | 同上，保持 V46 弱旁证 |
| 4. 松手后只做一次必要的完整刷新并恢复原播放状态 | 同上，保持 V46 弱旁证 |
| 5. 所有手势性能修复必须先有失败回归测试，并在 5556 使用真实双指和 4K SMB 媒体验证；ADB 单指不能替代双指验收 | 本切片无手势性能修复；30min 稳定性 + 6 场景 SMB 断线均使用 4K SMB 媒体在 5556 验证 |

### 7.2 SMB 凭证安全

- libsmb2 必须使用同步 API（已落地，smb_stream.cpp 全程同步）
- URI 格式 `nassmb://smb/<绝对路径>`（已落地）
- SMB 密码不得入日志：
  - **Kotlin 侧**：`PathRedactor`（正则匹配 `://user:pass@` 与 `?password=`）覆盖所有 UI 日志、logcat 上报、错误对话框文本
  - **native 侧**：`smb_set_config` 仅记录 `pass_len`，不记录 pass 内容；新增 native 日志点禁止直接打印 URI 或 pass
- 新增日志点必须走 PathRedactor（Kotlin 侧）或仅记录长度（native 侧）
- **禁止触碰 R0-7**（`github/libsmb2/` 仓不得修改）

**EACCES 映射路径差异（M-3 说明）**：浏览会话路径 EACCES 映射为错误码 2（PERMISSION_DENIED，由 `set_smb_error_code(2, ...)`）；播放 stream 路径 EACCES 由 `smb_connect_and_open` 统一映射为 `MPV_ERROR_LOADING_FAILED`（不区分 EACCES 与其他错误），无错误码前缀。

### 7.3 设备角色

- 5555 只读参考机：禁止任何写操作
- 5556 新机：允许安装通用 APK + 测试
- fnOS NAS：禁止写入/删除文件
- 真机安装仅允许通用 APK，目标只能是 5556

### 7.4 UI 强制中文（PRD V12）

- 若有 UI 改动，必须走 `@string/`
- 顺手补齐 `values-zh-rCN/strings.xml` 缺失的 17 个 V52 新增 key

### 7.5 其他

- 禁止擅自 push；git 操作仅在用户明确要求时执行
- 100GB 媒体不可得，用 73.8GB 并在计划与最终报告中说明偏差
- SMB 断线测试无 fnOS SSH + 无外部断网手段，全部客户端模拟，标 PASS-WEAK

## 8. 验收标准汇总

- [ ] 内环 ①→⑧ 全部通过
- [ ] 73.8GB 4K 30 分钟稳定性 PASS-WEAK（媒体规模偏差 7.75%）
- [ ] SMB 断线恢复 6 场景全部有证据（PASS-WEAK，客户端模拟）
- [ ] 0 新增 Critical / 0 新增 High（代码修复若有）
- [ ] 5555 未被改动
- [ ] `docs/PROJECT-PROGRESS.md` V54 同步；新增对抗审查报告
- [ ] commit message 中文；不 push
- [ ] **V2 完整交付不可标 Closed**（基于 73.8GB + 客户端模拟，未达 PRD §验收原则第 99 行真实实测要求）
- [ ] **不得**触碰 R0-7（libsmb2 凭证）

## 9. 报告格式

完成后输出：

1. 切片 ID：`V2-PERF-ACCEPT`
2. 改动文件清单（若有代码修复）
3. 测试结果（73.8GB 30min PASS-WEAK + SMB 断线 6 场景 PASS-WEAK）
4. 内环⑥对抗审查结论
5. V2 完整交付是否可标 Closed（基于上述结果：不可标）
6. 候选交付状态：「候选交付：测试验收完成（受限条件），等待真机证据复核」
7. 下一切片建议（V2 仍不可 Closed；建议 R0-7 用户授权或获取 ≥80GB 媒体 + fnOS SSH 后补测）
