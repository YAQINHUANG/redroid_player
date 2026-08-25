# 播放中实时渲染时间线测试与验收方案

> **文档状态：** 测试合同与验收门槛候选
> **适用项目：** `YAQINHUANG/redroid_player`
> **来源依据：** 《播放中实时渲染时间线且不影响视频播放性能：深度研究与配套架构/计划文档
> **重要限制：** 本文件定义的是待验证 SLO 和证据流程，不声明报告绑定 SHA 或当前 HEAD 已经通过。

---

## 1. 测试目标

测试必须回答五个独立问题：

1. 时间线功能是否正确。
2. 时间线是否平滑且与播放器时间一致。
3. 时间线开启后是否增加 UI jank/deadline miss。
4. 时间线是否影响视频掉帧、音画同步、SMB 播放和播放器稳定性。
5. PLAYING 和 Pinch 的媒体副作用是否严格为零。

“看起来不卡”“主线程平均值低”“4K SMB 能播放”均不能单独构成通过。

---

## 2. 验收 SLO

| 指标 | 强制门槛 | 证据 |
|---|---:|---|
| B ON 相比 OFF 的 jank 增量 | ≤ 0.5 个百分点 | JankStats + Macrobenchmark |
| missed/deadline frame 比例 | ≤ 1% | FrameTiming/Perfetto |
| 视频掉帧率相对增量 | ≤ 0.1 个百分点 | MPV player/decoder counters |
| 稳态显示时间误差 | ≤ 50 ms | TimelineClock error samples |
| Seek/倍速后的重新同步 | ≤ 250 ms | anchor/discontinuity trace |
| PLAYING timeline-origin SMB open/read/bytes | 0 | origin counter + trace |
| PLAYING thumbnail disk read | 0 | origin counter |
| PLAYING thumbnail decode | 0 | counter + trace |
| PLAYING screenshot/frame grab | 0 | counter + command trace |
| PLAYING timeline seek | 0 | command counter |
| Pinch 时间窗上述操作 | 全部 0 | interaction-window counters |
| 稳态持续 allocation stream | 不允许 | allocation profiler |
| 与时间线稳定相关的 GC | 失败 | GC trace + correlation |
| Crash/ANR/native lifecycle error | 0 | log/ANR/native diagnostics |

### 2.1 百分点计算

```text
jank_delta_pp = jank_B_percent - jank_OFF_percent
video_drop_delta_pp = drop_B_percent - drop_OFF_percent
```

示例：OFF `0.8%`，B `1.3%`，增量为 `0.5 个百分点`。

### 2.2 零 I/O 口径

要求为零的是：

```text
origin = TIMELINE 或 TIMELINE_THUMBNAIL
```

的 SMB open/read/bytes。MPV 播放 SMB 视频自身的读取不应计入时间线违规。

---

## 3. 证据等级

| 层级 | 能证明什么 | 不能证明什么 |
|---|---|---|
| JVM unit | 数学、状态机、generation、policy | Android 渲染性能 |
| Robolectric/component | View 生命周期、API 分派、调度语义 | 真机 GPU/SurfaceFlinger |
| Instrumentation | Android 真实 View/Activity 行为 | 完整目标设备性能 |
| Macrobenchmark | 可重复 UI 帧分布 | 单独不能证明视频不受影响 |
| JankStats | jank 与应用状态关联 | 单独不能解释 GPU/native 根因 |
| Perfetto/System Trace | Main/RenderThread/GPU/GC/worker 根因 | 需要与播放器指标共同解释 |
| MPV diagnostics | player/decoder drops、FPS、cache、A/V | UI jank 细节 |
| origin counters | 时间线是否主动 I/O/decode/seek | native 未标记路径需旁证 |
| Redroid | 项目目标容器运行时行为 | 非 Redroid 实体 Android |
| 实体 Android | 物理硬件兼容和真实触控 | 不自动代表 Release 包 |
| Release APK | 发布构建行为 | 必须绑定当前 SHA/设备 |

任何层级不得冒充更高层级。

---

## 4. 测试环境记录

每次正式 case 必须记录：

```text
git_sha
branch
apk_sha256
native_sha256（适用时）
build_variant
release_eligible
device_model/device_id_hash
android_version
api_level
display_refresh_rate
screen_resolution
thermal_state_start/end
battery/power mode
media_sample_id
codec/profile/bit_depth/resolution
average/peak_bitrate
duration
source_type = local/smb
smb_path_hash
network_condition
timeline_renderer = off/canvas/rendernode
mode = mini/detail
zoom_bucket
playback_speed
cache_state = cold/hot/partial
run_order
start/end timestamp
```

禁止记录 SMB 密码、用户名、真实根路径和用户媒体名。

---

## 5. 测试工具与接入

### 5.1 JVM / Robolectric

用于：

- TimelineClock。
- FrameScheduler。
- SceneWindow。
- generation/cancel。
- HotPathPolicy。
- Degradation state machine。
- Canvas/RenderNode API 分派。
- View hidden/detached/release。

### 5.2 Instrumentation

用于：

- API 23/28 Canvas。
- API 29+ RenderNode。
- Mini/Detail 显示。
- View/Activity 生命周期。
- 真实 Choreographer/postOnAnimation。
- 手势和可见性。

### 5.3 Macrobenchmark

场景：

```text
launch/warm start
→ 打开固定媒体
→ 等待播放稳定
→ 选择 OFF/A/B
→ 固定稳态窗口
→ detail show/hide
→ 独立 pinch case
→ 独立 seek case
→ 停止测量
```

至少保存：

- frame duration p50/p90/p95/p99。
- jank/deadline miss。
- run-to-run distribution。
- trace 文件。

### 5.4 JankStats

每帧关联状态：

```text
timeline_renderer
timeline_mode
timeline_zoom
media_source
play_state
thumbnail_worker
scene_state
playback_speed
degradation_level
```

listener 只做内存聚合；测量结束后一次性导出。

### 5.5 Perfetto / System Trace

正式 trace 至少覆盖：

- Main thread。
- RenderThread。
- SurfaceFlinger。
- CPU scheduling/frequency。
- GPU work/counters（设备支持时）。
- Binder。
- GC。
- socket/filesystem activity。
- MPV native threads。
- thumbnail worker。

代码 trace：

```text
Timeline::Frame
Timeline::EstimatePosition
Timeline::InstallScene
Timeline::SceneBuild
Timeline::RenderNodeRecord
Timeline::ThumbnailMemoryHit
Timeline::ThumbnailDiskLoad
Timeline::ThumbnailDecode
Timeline::SMBRead
Timeline::SceneSwap
```

### 5.6 播放器诊断

每个窗口读取开始/结束：

- frame-drop-count。
- decoder-frame-drop-count。
- FPS。
- cache 状态。
- speed。
- A/V sync 或项目可用等价指标。
- playback position。

不得为测量建立会显著改变负载的高频第二轮询器。

### 5.7 Allocation/GC

记录：

```text
java_alloc_bytes_in_timeline_frame
java_alloc_count_in_timeline_frame
gc_count_during_steady_playback
gc_pause_duration
timeline_scene_memory
thumbnail_memory_cache_bytes
graphics_memory（设备可获得时）
```

---

## 6. 自动化测试清单

### 6.1 TimelineClock

| 编号 | 场景 | 输入 | 期望 |
|---|---|---|---|
| CLK-01 | 1× 正常外推 | anchor + 250ms | +250ms |
| CLK-02 | 0.5× | anchor + 1000ms | +500ms |
| CLK-03 | 2× | anchor + 500ms | +1000ms |
| CLK-04 | 4× | anchor + 250ms | +1000ms |
| CLK-05 | pause | 时间推进 | 显示位置冻结 |
| CLK-06 | buffering | 时间推进 | 显示位置冻结 |
| CLK-07 | seek | 旧 anchor | 旧预测失效 |
| CLK-08 | speed change | 旧倍速 anchor | 必须重锚 |
| CLK-09 | media replacement | 旧 generation | 拒绝 |
| CLK-10 | lifecycle 长暂停 | 异常大 delta | 不盲目外推 |
| CLK-11 | 新可信 anchor | 偏差存在 | 立即以新锚为准 |
| CLK-12 | duration 边界 | 负数/超长 | clamp 到合法范围 |

### 6.2 FrameScheduler

- SCH-01：一次 VSYNC 最多一次更新。
- SCH-02：重复 start 不重复注册。
- SCH-03：OFF 不注册 callback。
- SCH-04：hidden 停止。
- SCH-05：detached 停止。
- SCH-06：Activity stopped 停止。
- SCH-07：release 停止且幂等。
- SCH-08：PAUSED 不进行播放外推动画；允许必要静态更新。
- SCH-09：30Hz 模式在高刷设备按策略跳帧，不创建 timer。
- SCH-10：media change 后旧 callback 不更新新媒体。

### 6.3 HotPathPolicy

分别对 PLAYING 与 PINCH 测试：

- POL-01：timeline seek 被拒绝。
- POL-02：thumbnail decode 被拒绝。
- POL-03：screenshot 被拒绝。
- POL-04：disk cache lookup 被拒绝。
- POL-05：SMB open/read 被拒绝。
- POL-06：database query 入口不可达。
- POL-07：blocking wait 入口不可达。
- POL-08：Test/QA 违规失败。
- POL-09：Release 拒绝并计数，不崩溃。
- POL-10：PLAYER origin SMB 播放读取不被误计为 timeline violation。

### 6.4 SceneModel / SceneBuilder

- SCN-01：SceneModel 安装后不可变。
- SCN-02：相同 SceneKey 复用。
- SCN-03：媒体版本变化失效。
- SCN-04：zoom bucket 变化重建。
- SCN-05：连续精确 zoom 不制造无限 thumbnail key。
- SCN-06：PLAYING miss 使用 placeholder。
- SCN-07：PLAYING build 不触发 disk/SMB/decode。
- SCN-08：label 预计算，不在 frame path 格式化全部文本。
- SCN-09：viewport/theme/locale 变化只触发必要重建。
- SCN-10：scene memory 估算和 pixel upper bound。

### 6.5 Canvas Renderer

- CAN-01：API 23/28 选择 Canvas。
- CAN-02：固定中线坐标正确。
- CAN-03：Mini/Detail 几何正确。
- CAN-04：起点/终点空白允许边界落在中线。
- CAN-05：slot fit 不拉伸。
- CAN-06：稳态帧不创建可避免对象。
- CAN-07：badge 字符串按显示精度节流。
- CAN-08：cold cache placeholder。
- CAN-09：renderer hidden/release 不绘制。
- CAN-10：Canvas 与共享 SceneModel 一致。

### 6.6 RenderNode Renderer

- RND-01：API <29 不加载 RenderNode-only 类。
- RND-02：API 29+ 选择 B。
- RND-03：初始化失败退 Canvas。
- RND-04：record 失败退 Canvas。
- RND-05：稳态 frame 不 record。
- RND-06：translationX 与时间数学一致。
- RND-07：playhead 保持固定中线。
- RND-08：overlay 不随静态场景错误平移。
- RND-09：release 幂等。
- RND-10：fallback 不改变 MPV。

### 6.7 SceneWindow / Double Buffer

- WIN-01：三屏窗口数学。
- WIN-02：半屏 guard。
- WIN-03：pixel width 绝对上限。
- WIN-04：zoom 放大缩短时间跨度。
- WIN-05：pending 未 ready 不安装。
- WIN-06：media generation 不一致拒绝。
- WIN-07：scene generation 不一致拒绝。
- WIN-08：swap 前后中心时间相同。
- WIN-09：active 不被后台修改。
- WIN-10：快速 Seek 旧 pending 不覆盖。
- WIN-11：连续 Pinch 旧 pending 不覆盖。
- WIN-12：media replacement 旧 pending 不覆盖。
- WIN-13：旧场景释放/复用后内存有界。

### 6.8 Thumbnail Repository

- THM-01：PLAYING 只调用 `peekMemory`。
- THM-02：memory miss 无 side effect。
- THM-03：pause stable debounce 前不启动。
- THM-04：pause stable 后单 worker 启动。
- THM-05：play 恢复立即禁止新任务。
- THM-06：Pinch 取消 queued。
- THM-07：in-flight decode 到安全点静默。
- THM-08：in-flight SMB read 的取消/静默可证明。
- THM-09：旧 generation result 不提交。
- THM-10：同路径媒体版本变化不命中旧图。
- THM-11：cancel/release 幂等。
- THM-12：不持锁执行 I/O。
- THM-13：主播放器未用于 thumbnail Seek/screenshot。
- THM-14：pause fill 只刷新对应 slot/scene。

### 6.9 Degradation

- DEG-01：短 jank 尖峰不立即振荡。
- DEG-02：持续压力 Full→NoThumb。
- DEG-03：继续压力 NoThumb→30Hz。
- DEG-04：继续压力 30Hz→Minimal。
- DEG-05：严重情况 Minimal→Canvas→OFF。
- DEG-06：连续稳定 5–10s 后逐级恢复。
- DEG-07：不从 OFF 一帧跳 Full。
- DEG-08：每一级 QA 可强制。
- DEG-09：切换不触发 Seek/decode/SMB。
- DEG-10：切换不改变 MPV 参数。

### 6.10 生命周期与并发

- LIFE-01：View hidden。
- LIFE-02：View detached。
- LIFE-03：Activity stop/resume。
- LIFE-04：rotation/configuration。
- LIFE-05：media replacement。
- LIFE-06：player release。
- LIFE-07：renderer B→A fallback。
- LIFE-08：cancel 与 release 并发。
- LIFE-09：scene swap 与 media change 并发。
- LIFE-10：Pinch 与 worker completion 并发。
- LIFE-11：无 late callback 崩溃。
- LIFE-12：无 generation 逆序写回。

---

## 7. 功能测试矩阵

| 类别 | 场景 | 通过标准 |
|---|---|---|
| Mini Timeline | 正常播放 | 固定中线、连续左移、时间正确 |
| Detail Timeline | 打开/关闭 | 不泄漏 callback，状态保持 |
| 边界 | 0 秒/结尾 | 边界可落中线，空白正确 |
| Zoom | 1×↔4× | 中线时间不漂移 |
| Scrub | 慢拖/快拖/反向 | latest request 优先，最终一次 Seek |
| Pause | pause/resume | clock 冻结/重锚，worker 合规 |
| Speed | 0.5×/1×/2×/4× | 显示速度与播放器一致 |
| Seek | 短跳/长跳/长 GOP | 250ms 内重新同步 |
| Buffering | 网络/播放器缓冲 | 时间线不跑在视频前面 |
| Media change | 快速切换 | 不显示旧场景/旧图 |
| Theme/locale | 变化 | scene 正确重建，无 frame 热路径格式化 |
| Fallback | B→A→OFF | 视频不中断，播放器参数不变 |

---

## 8. 媒体与压力矩阵

### 8.1 媒体维度

- 本地 1080p H.264。
- 本地 4K HEVC 8-bit。
- 本地 4K HEVC 10-bit。
- SMB 4K HEVC 长文件。
- 长 GOP 样本。
- 高平均/峰值码率样本。
- 项目支持范围内的 VP9/AV1 样本。
- 短样片用于功能，不得替代长片性能。

### 8.2 状态维度

- OFF。
- Canvas A。
- RenderNode B。
- Mini/Detail。
- 1×/2×/4× zoom。
- 0.5×/1×/2×/4× speed。
- cache cold/hot/partial。
- local/SMB。
- 60/90/120Hz。
- 正常温度/热压力。

---

## 9. 对抗性真机场景

| ID | 场景 | 媒体/状态 | 操作 | 推荐窗口 | 核心判定 |
|---|---|---|---|---:|---|
| RT-01 | OFF 基线 | 本地 1080p | 稳态播放 | 5 min | 设备自然基线 |
| RT-02 | Canvas A | 同媒体 | 稳态播放 | 5 min | A 相对 OFF |
| RT-03 | RenderNode B | 同媒体 | 稳态播放 | 5 min | B 相对 OFF/A |
| RT-04 | 4K local | 4K HEVC B | 稳态播放 | 30 min | GPU/decoder 叠加 |
| RT-05 | 4K SMB | 4K HEVC B | 稳态播放 | 30 min | 网络+decode+UI |
| RT-06 | Cold cache | SMB B | 直接播放 | 10 min | timeline I/O/decode=0 |
| RT-07 | Hot cache | 同媒体 B | 稳态播放 | 10 min | 最佳路径 |
| RT-08 | Pause fill | SMB B | pause 10s→play | 多轮 | worker 启停/quiescence |
| RT-09 | Pinch stress | 4K SMB Detail | 1×↔4× 连续 | 5 min | Pinch 副作用全零 |
| RT-10 | Seek stress | 4K SMB Detail | 跨区 Seek 30–50 次 | 独立窗口 | 重锚与 scene replacement |
| RT-11 | Speed stress | local/SMB B | 0.5/1/2/4× | 各 5 min | 外推和窗口推进 |
| RT-12 | Visibility | 任意 | show/hide 100 次 | 循环 | callback/lifecycle |
| RT-13 | Activity lifecycle | 任意 | 前后台/旋转/换媒体 | 多轮 | generation/release |
| RT-14 | High refresh | 任意 B | 60/90/120Hz | 各 5 min | 高刷额外成本 |
| RT-15 | Network fault | SMB B | 限速/短断链 | 10 min | 时间线不放大故障 |
| RT-16 | Memory pressure | 4K SMB B | 系统压力 | 10 min | 有界缓存/降级 |
| RT-17 | Scene boundary | B | 长时间跨 guard/swap | 10 min | p99 周期尖峰 |
| RT-18 | Long soak | 4K SMB B | 播放+Seek+Pinch 循环 | 2–4 h | 泄漏/热/累计漂移 |
| RT-19 | Rollback | 4K SMB | B→30Hz→Minimal→A→OFF | 多轮 | 播放器不中断 |

时间窗口是报告中的建议测试长度；实际执行必须记录完整时长，不得把短样片或单次成功升级为长稳 PASS。

---

## 10. OFF/A/B 实验设计

### 10.1 控制变量

实验单位必须保持：

```text
同一设备
+ 同一系统版本
+ 同一显示刷新率
+ 同一 APK
+ 同一媒体
+ 同一播放时间区间
+ 同一 SMB 网络环境
+ 尽可能相近温度/电源状态
```

### 10.2 轮换顺序

避免设备越来越热总是污染 B：

```text
Run 1: OFF → A → B
Run 2: B → OFF → A
Run 3: A → B → OFF
```

如果三轮方差仍大，增加完整轮换，而不是挑选最好的一次。

### 10.3 稳定窗口

每次正式 measurement 前：

- 固定预热。
- 排除 decoder 初始化和首次打开瞬态。
- 不把刚 Seek 后瞬态混入 steady-state。
- Seek/Pinch 另作为独立 case 测量。

### 10.4 主要比较

```text
ΔJank = Jank_B - Jank_OFF
ΔDrop = DropRate_B - DropRate_OFF
```

同时比较 A：

- B 是否显著优于 A。
- A 是否已足够满足目标。
- B 的维护成本是否由真实收益支撑。

---

## 11. 场景切换专项

### 11.1 目的

检测平均值良好但每次 active/pending swap 出现 30–80ms 周期大帧的问题。

### 11.2 测试

- 固定速度跨越多个 scene guard。
- 记录每次 `SceneBuild/Record/Swap` 时间。
- 对齐 frame p99 和 swap timestamp。
- cold/hot thumbnail 分别运行。
- 1×/2×/4× zoom。
- 60/120Hz。

### 11.3 失败条件

- p99 尖峰与 swap 周期一致。
- pending 未 ready 导致空白或重复。
- swap 改变屏幕中心时间。
- old generation scene 被安装。
- scene memory 随时间增长。

---

## 12. Pinch 静默专项

### 12.1 审计窗口

从第二指确认进入 Pinch 起，到：

1. gesture end。
2. quiescence 已确认。
3. 一次必要正式刷新完成。

分别记录窗口。

### 12.2 必测 in-flight 状态

- queued thumbnail。
- command-gate waiting。
- issued seek。
- decode entered。
- SMB read entered。
- UI callback pending。

### 12.3 硬断言

Pinch 窗口：

```text
timeline_seek_count == 0
thumbnail_decode_count == 0
thumbnail_screenshot_count == 0
timeline_smb_open_count == 0
timeline_smb_read_count == 0
hidden_full_rebind_count == 0
```

若某操作在 Pinch 前已进入 in-flight，必须有可证明的 cancellation-safe point 和 quiescence 时间；仅丢弃结果不算通过。

### 12.4 人工与自动证据

- 单元/组件测试证明状态机和计数。
- ADB 自动化可证明部分事件序列。
- 真实双指手势必须使用目标设备人工证据；ADB 单指/脚本不能替代。

---

## 13. Thumbnail 冷/热缓存专项

### Cold cache

预期：

- PLAYING 显示 placeholder。
- memory miss 只记录缺失。
- disk/SMB/decode/screenshot/seek 均为 0。
- 视频性能与 OFF 的增量在 SLO 内。

### Pause fill

预期：

- pause stable debounce 后启动单 worker。
- origin 正确。
- 不使用主播放器 Seek/screenshot。
- play/pinch/seek/media change 后及时静默。

### Hot cache

预期：

- scene 只引用内存缩略图。
- 无 disk/SMB/decode。
- B 达到最佳 frame 分布。

---

## 14. 网络故障专项

### 场景

- SMB 限速。
- 短暂断链。
- 高延迟/抖动。
- 播放器 buffering/reconnecting。

### 判定

- TimelineClock 在 buffering 时冻结，不跑到视频前面。
- 时间线不因 cache miss 增加 SMB 请求。
- thumbnail worker 在 PLAYING/Pinch 禁止。
- 时间线错误不改变播放器重连逻辑。
- 不泄露凭证/路径。
- 单次 SMB 成功不等于故障矩阵完成。

---

## 15. 内存与长稳专项

### 15.1 内存预算

记录：

- active/pending scene。
- thumbnail memory cache。
- bitmap fallback。
- RenderNode/graphics 相关可用指标。
- Java/native heap。

验证：

- cache pixel upper bound。
- 缩放不无限扩大像素。
- active/pending 释放或复用。
- media replacement 清理旧 scene/cache 引用。

### 15.2 2–4 小时 soak

循环：

```text
steady play
→ detail open
→ pinch
→ close
→ seek
→ pause fill
→ play
→ media change（受控）
```

检查：

- heap/graphics memory 趋势。
- callback 数量。
- worker/thread 数量。
- generation 残留。
- clock 累计漂移。
- scene swap p99。
- player drop。
- ANR/Fatal/native lifecycle。

---

## 16. 失败归因流程

```mermaid
flowchart TD
    FAIL["发现 jank / drop / 大帧"] --> MAIN{"Main thread 忙?"}
    MAIN -->|是| SCENE{"Scene build/label/allocation?"}
    MAIN -->|否| RT{"RenderThread 忙?"}
    SCENE -->|是| FIX1["移出 frame path / 预计算 / 降级"]
    RT -->|是| GPU{"GPU/texture/upload/composition?"}
    RT -->|否| GC{"GC?"}
    GPU -->|是| FIX2["缩小 scene / 30Hz / Minimal / Canvas"]
    GC -->|是| FIX3["消除 allocation / cache 上限"]
    GC -->|否| WORKER{"thumbnail worker / SMB / decode 竞争?"}
    WORKER -->|是| FIX4["Policy violation / quiescence / origin 修复"]
    WORKER -->|否| PLAYER{"播放器自身掉帧?"}
    PLAYER -->|是| BASE["与 OFF 对照，确认是否时间线回归"]
    PLAYER -->|否| TRACE["扩大 Perfetto 窗口继续定位"]
```

归因必须同时看：

- UI frame。
- RenderThread/GPU。
- player drop。
- GC/allocation。
- scene build/swap。
- worker/I/O。

不能因某一层平均值低就排除其他层。

---

## 17. 通过/失败裁定矩阵

| 结果 | 裁定 |
|---|---|
| B 所有 Gate 通过，明显优于 A | B 主路径候选 PASS |
| A/B 均通过，B 优势小 | 不自动升级默认；评估维护成本 |
| B jank 更低但视频 drop >0.1pp | B FAIL |
| PLAYING timeline SMB 非零 | 无条件 FAIL |
| PLAYING thumbnail decode 非零 | 无条件 FAIL |
| PLAYING screenshot/seek 非零 | 无条件 FAIL |
| Pinch 副作用非零 | 无条件 FAIL |
| 平均好但 p99 swap 周期尖峰 | FAIL，返工 scene window |
| 低端设备失败但 30Hz/Minimal 通过 | 可按产品范围接受降级，不改视频 |
| B 降级仍失败，trace 指向 UI renderer | 允许另立 C 研究 |
| Host/Redroid 通过、无实体/Release | 仅对应层级 PASS，最终验收未完成 |

---

## 18. 反假通过规则

以下证据不得升级为最终 PASS：

- 只附录屏或“肉眼流畅”。
- 只看平均帧耗时。
- 只看 UI jank，不看视频 drop。
- 只看主线程，不看 RenderThread/GPU/SurfaceFlinger。
- 只看 stale-result suppression，不证明 in-flight I/O 静默。
- 只跑本地 1080p。
- 只跑短样片。
- 单次 SMB 成功。
- Host、Robolectric 或 Macrobenchmark compile。
- Redroid 冒充实体 Android。
- Debug APK 冒充 Release。
- 历史 APK 或旧 SHA 的 PASS。
- 未绑定 APK hash、设备或媒体样本的结果。

---

## 19. 正式测试报告模板

```markdown
# Timeline Performance Acceptance Report

## 1. Provenance
- Repository:
- Branch:
- Git SHA:
- APK SHA-256:
- Native SHA-256:
- Build variant:
- Device:
- Android/API:
- Refresh rate:
- Test time:

## 2. Media
- Sample ID:
- Source: local/SMB
- Path hash:
- Codec/profile/bit depth:
- Resolution:
- Average/peak bitrate:
- Duration:

## 3. Conditions
- Renderer: OFF/A/B
- Mini/Detail:
- Zoom:
- Speed:
- Cache state:
- Thermal start/end:
- Run order:

## 4. UI Frames
- p50:
- p90:
- p95:
- p99:
- jank %:
- deadline miss %:

## 5. Video
- player dropped frames start/end/delta:
- decoder dropped frames start/end/delta:
- video drop rate:
- A/V sync max:

## 6. Clock
- steady error p95/max:
- seek convergence:
- speed-change convergence:

## 7. Side Effects
- timeline SMB open/read/bytes:
- disk reads/bytes:
- thumbnail decode:
- screenshot:
- timeline seek:
- Pinch window counts:

## 8. Memory
- timeline allocations:
- GC count/pause:
- scene memory:
- thumbnail cache memory:
- leak trend:

## 9. Trace
- JankStats artifact:
- Macrobenchmark artifact:
- Perfetto artifact:
- notable slices:

## 10. Result
- Functional:
- UI performance:
- Video regression:
- Zero-side-effect:
- Lifecycle:
- Evidence limits:
- Final verdict:
```

---

## 20. 最终验收清单

### 功能

- [ ] Mini/Detail 正确。
- [ ] 固定中线正确。
- [ ] Zoom 中心不漂移。
- [ ] Scrub/Seek/倍速/暂停/缓冲/换媒体正确。

### 兼容

- [ ] API 23–28 Canvas A。
- [ ] API 29+ RenderNode B。
- [ ] B→A→OFF 回退。

### 性能

- [ ] B jank 增量 ≤0.5pp。
- [ ] deadline miss ≤1%。
- [ ] video drop 增量 ≤0.1pp。
- [ ] steady clock error ≤50ms。
- [ ] discontinuity convergence ≤250ms。

### 热路径安全

- [ ] PLAYING SMB=0。
- [ ] PLAYING disk=0。
- [ ] PLAYING decode=0。
- [ ] PLAYING screenshot=0。
- [ ] PLAYING timeline seek=0。
- [ ] Pinch 同类计数全部 0。
- [ ] 无主线程 blocking wait。

### 内存与生命周期

- [ ] 无持续 allocation stream。
- [ ] 无时间线稳定相关 GC。
- [ ] scene/cache 有界。
- [ ] 无 callback/thread/bitmap/RenderNode 泄漏。
- [ ] Crash/ANR/native lifecycle error=0。

### 证据

- [ ] OFF/A/B 同 APK、同设备、同媒体。
- [ ] 轮换顺序运行。
- [ ] JankStats。
- [ ] Macrobenchmark。
- [ ] 至少一份 4K SMB Perfetto。
- [ ] player drop ON/OFF 差异。
- [ ] allocation/GC。
- [ ] Git/APK/device/media provenance。
- [ ] 未把 Host/Redroid/Debug/历史证据升级为 Final PASS。

### 安全

- [ ] 未操作 5555。
- [ ] 5556 操作有明确授权。
- [ ] 未修改 SMB 配置。
- [ ] 未写、删、移动用户媒体。
- [ ] 未泄露凭证和真实路径。

只有全部适用项通过，才能裁定 RenderNode B 可成为 API 29+ 默认路径。
