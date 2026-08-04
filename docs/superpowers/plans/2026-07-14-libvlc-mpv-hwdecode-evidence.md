# P0-B-1 续 + P0-A-2 续：LibVLC 硬解配置 + mpv 硬解证据闭环（无 SSH）

**修订历史:**

- V1 (2026-07-14): 初始版本。
- V2 (2026-07-14): 多Agent审核后修正证据方案——B1改用dumpsys cpuinfo为主；B3分层探测非debugfs/debugfs；新增B6 gfxinfo帧率、B7频率对比；mpv软解基线通过mpv.conf实现；管道命令加引号；B4命令兼容多版本。

## 1. 切片目标

| 项 | 值 |
| --- | --- |
| 切片 ID | P0-B-1 续 + P0-A-2 续 |
| 范围 | LibVLC AAR 硬解路径探测与配置；无 SSH 方案下硬解证据采集；mpv VA-API 证据补采集 |
| 退出条件 | 见 §7 验收标准 |
| 硬约束 | 不写 PlayerCore 业务代码；不自定义构建 LibVLC；证据必须真实采集，禁止伪造；共享 MainActivity.kt 串行修改 |

## 2. 事实基线

| 项 | 值 |
| --- | --- |
| 设备 | 192.168.192.159:5555，Android 13，x86_64，已在线 |
| 真实片源 | `content://media/external_primary/video/media/1000001093`，63.74GB，3840×2160，23.976fps，HEVC HDR10/P010，BT.2020 PQ |
| LibVLC POC | commit 3c0cbc4，content:// URI 播放已修复，首帧/Pause/Stop/Resume/Seek/错误回调通过，当前软解 |
| mpv VA-API APK | 已安装（is.xyz.mpv），输出 `Using hardware decoding (vaapi-copy)`，首帧和稳定帧已确认 |
| SSH | 不可连飞牛 NAS；intel_gpu_top 无法远程采集 |
| adb | 可用（connect/install/shell/logcat/screencap） |
| LibVLC 版本 | `org.videolan.android:libvlc-all:3.6.5`（AAR，非自定义构建） |

## 3. 子切片 A：LibVLC 硬解路径调研与配置

### 3.1 关键判断（实测前假设）

1. **LibVLC 3.6.5 AAR 硬解路径为 Android MediaCodec**：LibVLC 官方 Android 构建使用 `mediacodec_jni`（或 `mediacodec_ndk`）codec 模块通过 Android MediaCodec API 调用系统编解码器；AAR **不包含 VA-API**（VA-API 是 Linux Desktop 路径，需要 libva + libdrm + iHD 驱动，LibVLC Android 构建默认不启用）。
2. **MediaCodec 路径在 Redroid x86_64 上可能失败**：mpv 的 FFmpeg MediaCodec wrapper 已确认报错 `surface and native_window NULL`。LibVLC 有独立的 mediacodec 模块实现（不经过 FFmpeg），可能行为不同，但底层同样依赖 Android MediaCodec 服务和 Surface 绑定。
3. **LibVLC 硬解选项**：需要通过 LibVLC options 传入 `--avcodec-hw` 来启用。`--avcodec-hw` 典型值：`none`（禁用）、`mediacodec`（Android MediaCodec）、`any`（自动选择）、`vdpau`/`vaapi`/`dxva2`（桌面平台，Android AAR 不含对应模块，设置无效）。VLC 命令行选项在 LibVLC 初始化时通过 `LibVLC(context, options)` 传入。
4. **日志 tag**：VLC native 日志在 Android logcat 中的 tag 因版本而异，3.6.5 可能输出到 `VLC`、`libvlc`、`VLC/...`（子模块）；过滤策略：`*:W` 加上 PocLibVLC:V 确保拿到应用层日志，再用关键字搜索。

### 3.2 调研步骤

1. 修改 MainActivity.kt 的 LibVLC options，加入 `-vvv` verbose 日志和硬解选项（先试 `--avcodec-hw=any`，一次性让 VLC 协商最佳硬解）。
2. 构建安装，启动真实片源播放，采集 VLC native 日志。
3. 日志分析目标：
   - VLC 加载了哪些 codec 模块（查找 `codec`、`mediacodec`、`omx`、`vaapi`、`avcodec` 关键字）。
   - 解码器选择日志（`using decoder` / `codec is` / `Trying hardware decoding` / `Using` / `hevc` 等）。
   - 是否有 MediaCodec 初始化错误（`MediaCodec`、`native_window`、`surface`、`AMediaCodec`、`ANativeWindow` 关键字）。
   - 如果 VLC verbose 日志过多无法直接过滤，先抓全量 logcat 到文件再搜索关键字。
4. 决策点：

| 结果 | 动作 |
| --- | --- |
| 日志明确输出硬件解码器名称（如 `hevc_mediacodec`/`mediacodec_jni`），且稳定帧 ≥30s，无 EncounteredError | 进入证据采集（§4），采集 B1/B2/B3/B6/B7 |
| MediaCodec 初始化失败（surface/native_window NULL 或类似错误） | 记录结论；尝试 `--avcodec-hw=none`（纯软解）确认基线；转向 mpv 证据闭环（§5） |
| 无硬解相关日志，仅 avcodec 软解（如 `Using avcodec codec hevc`） | 记录结论"LibVLC AAR 未启用硬解/MediaCodec不可用"，转向 mpv 路线 |
| 发现 VA-API 相关加载日志（概率极低） | 立即记录，按惊喜路径处理 |

### 3.3 LibVLC 硬解选项组合（按优先级测试）

代码中不做多组切换（保持改动最小）；如果第一组 `--avcodec-hw=any` 结果不明确，再修改代码换下一组重新构建。

| 组 | options | 目的 |
| --- | --- | --- |
| V-hardware（首选） | `--aout=opensles -vvv --avcodec-hw=any` | 让 VLC 自动选择可用硬解方式；verbose 日志看模块加载链 |
| V-mediacodec | `--aout=opensles -vvv --avcodec-hw=mediacodec` | 如 V-hardware 未触发硬解，显式指定 MediaCodec |
| V-software | `--aout=opensles -vvv --avcodec-hw=none` | 明确软解，作为 CPU 基线对照 |

V4（强制指定 codec）暂不列入：VLC 的 `--codec` 参数用于指定偏好解码器模块名，但 Android mediacodec 模块的确切名称需从第一轮 verbose 日志中确认，不在计划阶段假设。

### 3.4 MainActivity.kt 改动范围

最小化改动：

- 将 options 改为包含 `-vvv --avcodec-hw=any`。
- 不新增按钮/UI/抽象层；不重构现有代码。
- 硬解选项加简短注释说明来源。

## 4. 子切片 B：无 SSH 硬解证据采集方案（审核修正版）

### 4.1 证据分级标准

| 等级 | 条件 | 结论 |
| --- | --- | --- |
| 硬解闭环通过（无SSH下最高等级） | 证据1（解码器名）+ 证据2（稳定帧≥30s）+ B1（CPU占用显著下降）+ B6（帧率稳定满帧） | 高置信度判定硬解生效，B3/B4 可选 |
| 部分证据 | 证据1 + 证据2，CPU对比不显著或不可得 | 记录"部分证据，CPU/GPU负载证据不足"，不宣称硬解通过 |
| 候选路径 | 仅日志有解码器名，无稳定帧或有错误 | 记录"候选路径"，需进一步验证 |

### 4.2 采集方法（按优先级，经多Agent审核修正）

| 方案 | 方法 | 证据类型 | 可行性 | 具体命令（PowerShell/ adb） |
| --- | --- | --- | --- | --- |
| B2 | VLC/mpv verbose 日志输出解码器名称、模块加载链 | 证据1（解码器名） | 高 | `adb -s 192.168.192.159:5555 logcat -c; start-sleep 5; adb -s 192.168.192.159:5555 logcat -d -v threadtime \| Out-File -Encoding utf8 build_output/<tag>_logcat.txt`（全量保存后搜索） |
| B1a | `dumpsys cpuinfo` 稳定 CPU 平均值（首选） | 间接证据（CPU负载） | 高 | `adb -s 192.168.192.159:5555 shell "dumpsys cpuinfo \| grep -E 'VLC\|mpv\|code.videolan\|is.xyz.mpv\|com.redroid'"` |
| B1b | `top -b -n 1` batch 模式单次快照（次选/辅助） | 间接证据 | 中高 | `adb -s 192.168.192.159:5555 shell "top -b -n 1 \| grep -E 'VLC\|mpv\|code.videolan\|is.xyz.mpv\|com.redroid'"` |
| B7 | GPU/CPU 频率播放前后对比（gt_cur_freq_mhz + scaling_cur_freq） | 间接证据（频率变化） | 中高 | 播放前/后各执行：`adb -s ... shell "cat /sys/class/drm/card0/device/gt_cur_freq_mhz; cat /sys/devices/system/cpu/cpu0/cpufreq/scaling_cur_freq"` |
| B6 | `dumpsys gfxinfo` 掉帧率/总帧统计 | 间接证据（流畅度） | 中高 | `adb -s ... shell "dumpsys gfxinfo com.redroid.player.poc_libvlc 2>&1 \| grep -A5 -E 'Total frames\|Janky frames'"`；mpv 同理 |
| B3a | 非debugfs sysfs：actmon 活动计数器、power/energy_uj 差值 | 直接 GPU 证据 | 中 | `adb -s ... shell "ls /sys/class/drm/card0/device/actmon/ 2>&1; for f in /sys/class/drm/card0/device/actmon/*; do echo \$f=; cat \$f 2>&1; done"` |
| B3b | debugfs：`i915_engines` vcs 引擎 busy% | 直接 GPU 证据 | 低（容器大概率未挂载 debugfs） | `adb -s ... shell "cat /sys/kernel/debug/dri/0/i915_engines 2>&1"` |
| B4 | 用户在飞牛 NAS Web 终端执行 `intel_gpu_top`（可选） | 直接 GPU 证据 | 低（依赖用户） | 给用户一条命令（见 §4.5） |
| B5 | dumpsys gpu / interrupts | 极低可行性 | 仅尝试性探测 | `adb -s ... shell "dumpsys gpu 2>&1 \| head -10"` |

**命令注意**：所有含管道 `|` 的 adb shell 命令必须将整个远端命令用双引号包裹，确保管道在设备 shell 内执行而非宿主机。

### 4.3 采集流程（每个播放器独立执行）

时间轴（T=0 为启动播放命令）：

| 时间 | 动作 | 采集方案 |
| --- | --- | --- |
| T-5s | 播放前：清空 logcat，采集空闲状态 CPU/GPU 频率 | B2: `logcat -c`；B7: 频率；B1a: dumpsys cpuinfo |
| T=0 | 启动播放（am start） | — |
| T+5s | 确认首帧（screencap 快速看是否黑屏） | 截图（临时，不作为证据2） |
| T+15s | 稳定状态：采集 CPU、GPU频率、gfxinfo、DRI | B1a, B1b, B6, B7, B3a, B3b |
| T+20s | 抓取 logcat 保存到文件 | B2（全量保存） |
| T+30s | 最终稳定帧截图（证据2） | screencap 保存到 build_output/ |
| T+32s | 再次采集 CPU/GPU 频率确认稳定 | B1a, B7 |
| T+35s | 停止播放（发送 HOME 或 adb shell input keyevent KEYCODE_MEDIA_STOP） | — |

每个播放器（LibVLC 软解、LibVLC 硬解配置、mpv vaapi、mpv 软解基线）跑一轮上述流程，日志/截图/top 输出分别保存到 `build_output/` 下带标签的文件。

### 4.4 B1 判定阈值（基于 i3-12100T 4核8线程）

- **注意**：Android `top` 和 `dumpsys cpuinfo` 的 %CPU 是**多核累加**（8线程满负载 = 800%）。
- **软解预期**：播放器进程 CPU > 200%（2核以上满负载）；持续播放时系统整体 CPU 高。
- **硬解预期**：播放器进程 CPU < 80%（音频解码 + 渲染 + IO + 少量拷贝）。
- **帧率阈值**：软解 4K HEVC HDR 可能出现 janky frames > 20%；硬解应 janky < 5%，总帧数稳定增长。
- **频率阈值**：软解时 CPU scaling_cur_freq 锁定高频（3.0GHz+），GPU gt_cur_freq_mhz 低频（<500MHz）；硬解时 CPU 频率下降，GPU 频率升高（>800MHz）。

### 4.5 B4（用户可选）飞牛 NAS 终端命令

> 如果你方便打开飞牛 NAS 的 Web 终端（fnOS 桌面→终端），请在视频播放 15 秒稳定后执行以下命令并复制输出：
>
> ```bash
> sudo intel_gpu_top -s 2 -l 1 2>&1 || sudo intel_gpu_top -o - 2>&1 | head -30
> ```
>
> 关注点：`Render/3D` 或 `Video`/`VCS`/`VideoEnhance` 引擎的 busy%。空闲时通常 < 5%，硬解 4K HEVC 时 Video/VCS 引擎可达 50–90%。
> 如果提示未安装，执行 `sudo apt update && sudo apt install -y intel-gpu-tools`。
> （此步骤可选，不阻塞本切片完成。）

## 5. 子切片 C：mpv VA-API 证据闭环（审核修正版）

### 5.1 mpv 软解基线方案

经审核，mpv 支持通过配置文件 `/sdcard/mpv/mpv.conf` 读取选项（不需要 Intent extra）：

```powershell
# 写入 hwdec=no 配置强制软解
adb -s 192.168.192.159:5555 shell "mkdir -p /sdcard/mpv && echo 'hwdec=no' > /sdcard/mpv/mpv.conf"
# 按 §4.3 流程跑 mpv 软解采集
# 采集完成后恢复 vaapi 配置
adb -s 192.168.192.159:5555 shell "echo 'hwdec=vaapi-copy,vaapi,mediacodec,mediacodec-copy' > /sdcard/mpv/mpv.conf"
```

如配置文件方式不可行（mpv Android 可能不读 /sdcard/mpv/mpv.conf），则记录此限制，使用 LibVLC 软解 CPU 数据作为间接参考基线。

### 5.2 mpv 测试轮次

| 轮次 | mpv.conf 内容 | 目的 |
| --- | --- | --- |
| mpv-soft | `hwdec=no` | 软解基线（CPU/帧率/频率） |
| mpv-hw | `hwdec=vaapi-copy,vaapi,mediacodec,mediacodec-copy` | VA-API 硬解证据采集（证据1已有，补 B1/B3/B6/B7） |

每轮按 §4.3 流程执行。mpv 启动命令：

```powershell
adb -s 192.168.192.159:5555 shell am start -a android.intent.action.VIEW `
  -d "content://media/external_primary/video/media/1000001093" `
  -t "video/*" -n is.xyz.mpv/.MPVActivity
```

停止 mpv：`adb -s ... shell am force-stop is.xyz.mpv`

## 6. 风险

| 风险 | 影响 | 缓解 |
| --- | --- | --- |
| LibVLC AAR 硬解模块不可用（无 mediacodec 或 mediacodec 失败） | LibVLC 路线仅软解，需明确记录 | 记录结论，不自定义构建，加速 mpv 路线 |
| B3b（debugfs i915_engines）不可访问 | 无法取得最直接 GPU 引擎 busy% | 以 B1a+B2+B6+B7 组合形成高置信度证据链（解码器名+CPU降+帧率稳+GPU频率升），明确标注未取得 intel_gpu_top 直接数据 |
| mpv 不读 /sdcard/mpv/mpv.conf | 无法获得 mpv 软解基线 | 用 LibVLC 软解 CPU 作为跨播放器间接参考；记录限制 |
| dumpsys cpuinfo 采样间隔不可控 | 数据是过去几秒平均值，可能包含启动阶段 | T+15s 和 T+32s 各采一次，取播放中稳定值 |
| verbose 日志量过大导致 logcat 溢出 | 丢失关键解码器选择日志 | 启动前 `logcat -c`，T+20s 立即抓取全量到文件；用 `-v threadtime` 保留时间戳 |
| VLC native 日志 tag 不确定 | 过滤可能漏掉关键行 | 首次抓全量 logcat（不限 tag）到文件，再本地搜索关键字 |

## 7. 验收标准

### 7.1 代码验收

- [ ] assembleDebug + lintDebug BUILD SUCCESSFUL
- [ ] APK 包含 `lib/x86_64/libvlc.so` + `libvlcjni.so`
- [ ] 同一 MediaStore URI 启动，首帧 + 播放 ≥30s + Pause/Resume 不崩溃
- [ ] MainActivity.kt 改动最小化，硬解选项有注释，不引入新抽象层

### 7.2 调研结论验收（必须有明确结论）

以下二选一必须有明确结论：

- [ ] **LibVLC 可硬解**：日志输出明确的硬件解码器名称 + 稳定帧 ≥30s + B1 CPU 占用与软解有显著差异（CPU < 80%）→ 记录为"LibVLC MediaCodec 硬解路径在 Redroid 上可用"
- [ ] **LibVLC 不可硬解**：MediaCodec 初始化失败日志明确，或无硬解模块加载日志 → 记录为"LibVLC 3.6.5 AAR 在 Redroid x86_64 上仅软解，MediaCodec 硬解不可用"

### 7.3 证据验收

- [ ] LibVLC：B2 日志采集完成（解码器名称或错误日志），保存到 build_output/
- [ ] mpv：B1a dumpsys cpuinfo 数据采集完成（软解基线+硬解各一轮，或跨播放器对比）
- [ ] B3a/B3b DRI 探测尝试完成（成功或失败都记录原始输出）
- [ ] B6 gfxinfo 帧率/掉帧数据采集完成
- [ ] B7 GPU/CPU 频率播放前后对比采集完成
- [ ] 稳定帧截图各 1 张
- [ ] 所有证据数据来自真实 adb 输出，原始输出保存到 build_output/，不伪造

### 7.4 文档验收

- [ ] docs/design/23-项目进度与阶段状态.md 更新 P0-B-1/P0-A-2 状态
- [ ] docs/design/29-代码审核记录.md 追加 LibVLC 硬解调研结果和设备验证记录
- [ ] 如发现文档漂移，同步更新 13/26/28

## 8. 执行步骤（TDD 顺序）

共享 MainActivity.kt 串行修改；shell 操作串行执行（避免 top/cpuinfo 互相干扰）。

### Step 1：代码修改（内环④ RED）

- 修改 MainActivity.kt：将 `options` 改为 `arrayListOf("--aout=opensles", "-vvv", "--avcodec-hw=any")`，加注释说明硬解探测目的。
- 预期：改动不超过5行，保持现有功能不变。

### Step 2：构建 + 安装（内环④ GREEN）

```powershell
$env:JAVA_HOME='D:\Dev\Tools\MicrosoftOpenJDK21\jdk-21.0.11+10'
$env:Path="$env:JAVA_HOME\bin;$env:Path"
cd E:\Qin\ai\redroid_player\poc-libvlc
.\gradlew.bat assembleDebug --stacktrace
.\gradlew.bat lintDebug --stacktrace
adb -s 192.168.192.159:5555 install -r app\build\outputs\apk\debug\app-debug.apk
```

### Step 3：LibVLC 证据采集（内环④测试）

按 §4.3 时间轴执行：

1. 播放前采集 idle 状态（B1a, B7）。
2. 启动 LibVLC 播放 `content://media/external_primary/video/media/1000001093`。
3. T+15s 采集 CPU/gfxinfo/DRI（B1a, B1b, B6, B3a, B3b）。
4. T+20s 抓取全量 logcat 保存到 `build_output/libvlc_hw_logcat.txt`。
5. T+30s 截图保存到 `build_output/libvlc_hw_frame.png`。
6. T+32s 再次采集 CPU/频率（B1a, B7）。
7. 停止播放。
8. 分析日志：
   - 搜索 `mediacodec`/`vaapi`/`avcodec`/`hardware`/`hevc` 关键字确认解码器。
   - 如有 MediaCodec 错误，记录具体错误；回到 Step 1 改为 `--avcodec-hw=none` 跑软解基线，再进入 Step 4。
   - 如果硬解成功，直接进入 Step 4（mpv 采集），软解基线可后续补跑。

### Step 4：mpv 证据采集

1. 先写 mpv 软解配置（§5.1），按 §4.3 时间轴跑 mpv-soft 轮，保存日志/截图/CPU 到 `build_output/mpv_soft_*`。
2. 改回硬解配置，按 §4.3 跑 mpv-hw 轮，保存到 `build_output/mpv_hw_*`。
3. 如果 mpv 不读配置文件，记录限制，只跑 mpv-hw 默认配置（vaapi-copy），LibVLC 软解作为跨播放器基线。

### Step 5：证据分析与结论

- 整理 build_output/ 下的原始数据。
- 对每个播放器给出证据分级（§4.1）。
- 形成 LibVLC 硬解调研结论（§7.2）。

### Step 6：五轴审核（内环⑥）

- 正确性：硬解结论有日志+CPU+帧率数据支撑，不是推测
- 可读性：MainActivity 改动最小化（预计仅修改 options 一行）
- 架构：不引入新抽象层，保持 POC 简洁
- 安全：日志中不泄露设备敏感信息
- 性能：CPU 对比 + 帧率 + 频率数据完整

### Step 7：文档同步（内环⑦）

- 更新 docs/design/23-项目进度与阶段状态.md（V10）
- 更新 docs/design/29-代码审核记录.md（V4）
- 如有文档漂移再同步 13/26/28

### Step 8：commit（内环⑧）

- 只提交：MainActivity.kt 源码 + docs/ 下修改的文档
- 不提交：build_output/ 下的 APK/截图/日志（实验产物保留不纳入 commit）
- commit message 中文，多行描述具体发现
- 默认不 push
