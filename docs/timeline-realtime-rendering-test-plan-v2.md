# 播放中实时渲染时间线测试与验收方案 V2

**修订历史:**

- V1–V2 (2026-08-21—2026-08-24): 形成对抗性审核后的测试合同候选，并补齐 Native/SMB settled、active 计数范围、同 URI 媒体身份、单一帧 callback 和证据可用性测试。
- V3 (2026-08-24): 根据三路独立复审补齐逐 case availability、请求/owner/callback 证据、确定性 Native/QA seam、OFF composition、无手工 recycle 和 runner 终态合同。
- V4 (2026-08-24): 收敛模式域、PinchActivationGate、必需 ID 集合、机器终态、failure code 与 mpv provenance 引用。
- V5 (2026-08-24): 增加 PlayResumeGate、Pinch token 时序、完整 Native ack、registry 防 optional 降级和 provenance 工件复算。
- V6 (2026-08-24): 增加 request-level QuiesceResult、原子 GateSnapshot、RFC 8785 golden 与 provenance evidence root。
- V7 (2026-08-24): 禁止用缺失 owning-stage 工件降低适用性，并让 Resume/Pinch Gate 只消费 request-level QuiesceResult。
- V8 (2026-08-24): 将候选测试合同基线更新到治理提交后的真实 HEAD；不改变未实现 runner 和目标环境证据边界。
- V9 (2026-08-25): 纳入 Stage 0C provenance closure，拆分构建/打包绑定、静态 API 适用性、第一方实现和运行时证据终态。
- V10 (2026-08-25): 根据项目内独立复审统一 packaged libmpv API 适用性为 `INCONCLUSIVE`，补充静态 Freeze 与实现/运行时证据分层、zero-target session 条件及历史 APK 身份字段。
- V11 (2026-08-25): 重新锁定当前 `main@13f7c55`；确认新增提交仅为治理流程变更、未触及时间线架构源码，并要求后续独立复审使用当前基线和角色对应的 Project。

> **文档状态：** 对抗性审核修订后的测试合同候选，**尚未 Freeze**
> **适用项目：** `YAQINHUANG/redroid_player`
> **配套文档：** `timeline-realtime-rendering-architecture-v2.md`、`timeline-realtime-rendering-development-plan-v2.md`
> **本次审查基线快照：** `main@13f7c556739becbfb3a6d7e44aaee33a47473520`
> **证据限制：** 本文件定义待验证的指标、公式、测试矩阵和通过规则，不声明当前 HEAD、当前 APK 或任何历史设备记录已经通过。
> **路线标识：** `TL-REALTIME-RENDER-V2`；当前测试合同仍为候选，未建立的 runner/task 必须写 `NOT_IMPLEMENTED`，不得与历史“V2 Closed”混同。

## 0. Stage 0C provenance 证据状态

当前测试合同引用的 provenance run 为 `20260824T124100Z`。第 17 轮独立只读复核允许该 run
标记为 `STAGE 0C PROVENANCE CLOSURE: ALLOWED`，但测试 runner 尚未建立，不能把静态证据写成
设备、SMB、quiescence 或 Final Release PASS。

```text
SOURCE_TO_BINARY_BINDING: RECOVERED_HISTORICAL_BUILD_REPLAY: PROVEN
BINARY_TO_APK_BINDING: PROVEN
PACKAGED_LIBMPV_STATIC_CONTRACT_APPLICABILITY: INCONCLUSIVE
FIRST_PARTY_SETTLED_SEAM_IMPLEMENTATION: NOT_IMPLEMENTED
RUNTIME_SETTLED_BEHAVIOR: NOT_RUN
NORMAL_CURRENT_PREFIX_REBUILD: NON_IDENTICAL
```

本 run 的结果根为：

```text
runContextIdentitySha256 = BED13104A41F21B6216A25C603AC6BDDB2D0C28DEBE7BD32B27EAE44792C3E12
mpvProvenanceManifestSha256 = FFF6EFDEA5D17FE6BD5C58C15D05B384151F63F1936B4799F2820F0FF43A0ADC
machineVerificationReportSha256 = FC6E150182922179FA8E08F378C78ED589BA3A6B844D670449DFB0629AAF5416
provenanceEvidenceEnvelopeSha256 = 0E74F2FF7A3767DD55B1F49A625FED9D5907A16434C6758D5866EDB83475E727
```

MET-12/22～31 必须引用同一组 hash；缺失、漂移、重复、字段互换或跨 case 混用仍以
`INVALID_NATIVE_API_PROVENANCE` 非零终止。`FIRST_PARTY_SETTLED_SEAM_IMPLEMENTATION` 和
`RUNTIME_SETTLED_BEHAVIOR` 的非 PASS 状态必须保留为 `NOT_IMPLEMENTED`/`NOT_RUN`，不得被
provenance closure 覆盖。历史 Candidate APK 还必须提供 `evidenceAuditGitHead`、
`apkBuildGitHead`、`apkSourceTreeIdentity`、`apkRole` 和 `currentHeadApkBindingStatus`；缺失时
当前 HEAD→APK 绑定为 `INCONCLUSIVE`。静态 Architecture Freeze 不等于实现或运行时 PASS。

---

## 1. 测试必须回答的问题

测试必须分别回答，不能互相替代：

1. 时间线功能是否正确。
2. 时间线与播放器时间是否一致。
3. 时间线开启后是否增加 UI jank、deadline miss 或场景切换尖峰。
4. 时间线是否增加视频掉帧、音画偏差或缓存压力。
5. PLAYING、播放恢复和有效 Pinch 是否真正没有时间线媒体副作用。
6. active/pending Scene、Bitmap lease、generation、取消和生命周期是否安全。
7. Canvas A 是否已足够；若足够，是否正确停止而没有无理由进入 RenderNode B。
8. B 适用时，是否只在硬件加速、有效 display list 和正确生命周期下启用。
9. 生产降级是否真正降低成本且不振荡。
10. Benchmark PASS 是否被正确限制在 benchmark variant，没有冒充 Final Release PASS。

以下均不能单独构成通过：

- “看起来不卡”；
- 主线程平均值很低；
- 4K SMB 能播放一次；
- JVM/Host 全绿；
- Redroid 上 Debug APK 能启动；
- JankStats 百分比不错但视频掉帧回归；
- generation 失效但 in-flight I/O 仍在继续；
- 标记为 B 的运行中途自动退成 A/OFF。

---

## 2. 两种 OFF 与正式比较对象

### 2.1 `RENDER_OFF_FIXED_LAYOUT`

主要性能基线：

- 时间线占位尺寸不变；
- View 层级和视频 Surface 区域不变；
- 不绘制 Scene；
- 不注册持续 frame callback；
- 不访问缩略图；
- 不执行场景构建。

用于：

```text
ActualRenderer.OFF_FIXED ↔ ActualRenderer.CANVAS
ActualRenderer.OFF_FIXED ↔ ActualRenderer.RENDERNODE
```

### 2.2 `PRODUCT_OFF_GONE`

产品关闭模式：

- View 真正隐藏或移除；
- 用于事故止血和用户行为；
- 不作为 renderer 因果比较的唯一 OFF。

### 2.3 正式模式域

```text
RequestedRenderMode:
  RENDER_OFF_FIXED_LAYOUT
  CANVAS_A
  RENDERNODE_B（仅在 B 已获批准时）
  PRODUCT_OFF_GONE（独立测试）

ActualRenderer:
  OFF_FIXED
  CANVAS
  RENDERNODE
  RENDERNODE_B_UNAVAILABLE
  PRODUCT_OFF
```

请求域与实际渲染域必须分别落盘，不能把 `OFF_FIXED` 写进 `RequestedRenderMode`，也不能把
`CANVAS_A` 写进 `ActualRenderer`。正式 A/B 性能窗口内必须固定 renderer 和 quality state。
任何非脚本模式切换使该次运行无效。

---

## 3. 候选 SLO 与阻断级别

| 指标 | 候选门槛 | 级别 | 主要证据 |
|---|---:|---|---|
| Renderer ON 相比 OFF_FIXED 的 jank 增量 | ≤ 0.5 个百分点 | Release gate | JankStats + FrameTiming + trace |
| deadline miss 比例 | ≤ 1% | Release gate | FrameTiming/Perfetto |
| 视频掉帧率百分点增量 | ≤ 0.1 个百分点，前提是分母可信 | Release gate | MPV counters +可信分母 |
| clock model steady error | ≤ 50 ms | 功能/性能 gate | anchor/clock sample |
| Seek/倍速 current-generation 重同步 | ≤ 250 ms | 功能 gate | 事件 trace |
| PLAYING timeline disk/SMB/decode/screenshot/seek | 0 | 硬门禁 | permit/origin/active counters |
| 第一帧有效 Pinch 前 timeline admission 域 active media operation | 0 | 硬门禁 | quiescence + Native settled trace |
| `PINCH_ACTIVE` 上述副作用 | 0 | 硬门禁 | interaction-window counters |
| PLAYING 开始前 thumbnail worker active / headless SMB open | 0 | 硬门禁 | resume gate + Native settled trace |
| 稳态热路径持续可归因 allocation 流 | 不允许 | Release gate | allocation trace/profiler |
| Crash/ANR/native lifecycle error | 0 | Release blocker | logs/ANR/native evidence |
| renderer/quality mode drift | 0 | run-validity | per-frame state |
| OFF/A/B layout/composition drift | 0 | run-validity | LayoutFingerprint + Surface/composition evidence |

这些数值在目标设备自然噪声基线完成前先作为候选；正式 Freeze 时必须记录哪些已升级为硬门槛，哪些仍是观察指标。

---

## 4. 指标精确定义

### 4.1 Jank 百分点

在同一工具版本、同一设备/API、同一刷新率和同一场景中：

\[
JankRate={JankyFrames\over TotalMeasuredFrames}\times100\%
\]

\[
\Delta Jank_{pp}=JankRate_{renderer}-JankRate_{OFF\_FIXED}
\]

例：OFF_FIXED `0.8%`，A/B `1.3%`，增量为 `0.5 个百分点`。

不得：

- 把百分点写成相对百分比；
- 跨 Android API 直接比较不等价的 JankStats 能力；
- 把启动、Seek、Pinch 和稳态混为一个百分比；
- 用不同 APK 的结果直接相减。

### 4.2 Deadline miss

TL-PERF-01 Freeze 后，优先使用届时锁定的 AndroidX Benchmark 版本提供的正式 FrameTiming
指标；冻结前保持 `BENCHMARK_TOOLCHAIN_VERSION: UNRESOLVED` 且对应指标
`available=false`。若不同 API/版本提供的字段不同：

- 只在同一设备/API/工具版本内比较；
- 结果记录 metric name/version；
- 不把缺失字段用自行猜测的等价值填补；
- Perfetto frame timeline 作为根因旁证。

\[
DeadlineMissRate={DeadlineMissFrames\over TotalMeasuredFrames}\times100\%
\]

### 4.3 视频掉帧

V1 没有定义可信分母。V2 冻结证据优先级：

#### 一级：播放器提供可信总帧计数

若当前 MPV/绑定层能获得测量窗口内：

```text
displayed/decoded frame count
dropped frame count
```

则：

\[
DropRate={\Delta Dropped\over \Delta Displayed+\Delta Dropped}\times100\%
\]

#### 二级：可审计派生分母

若没有总帧计数，但能在非暂停、非 buffering、非 seeking 的窗口中可靠积分实际视频帧率：

\[
ExpectedFrames=\int FPS_{video}(t)\cdot |speed(t)|\,dt
\]

\[
DropRate_{derived}={\Delta Dropped\over ExpectedFrames}\times100\%
\]

必须标记：

```text
DENOMINATOR = DERIVED
```

并记录采样间隔和 VFR 限制。

#### 三级：只有累计 drop counter

若无法得到可信分母，只报告：

```text
drops per measured playback minute
player drop delta
decoder drop delta
```

此时不得声称“≤0.1 个百分点”已经通过，只能标：

```text
VIDEO_DROP_RATE_GATE: INCONCLUSIVE
```

Local 可实施性审核必须在 Freeze 前选择当前项目能够支持的可信层级。

### 4.4 Clock model error

内部数学误差：

\[
ClockModelError=|EstimatedTimelinePosition-TrustedAnchorProjection|
\]

用途：验证 `TimelineClock` 数学、晚帧和重锚。

限制：这不能单独证明屏幕视频画面与播放头视觉一致。

### 4.5 视觉时间一致性

最终验收另需使用带烧录时间码/帧号的可控测试媒体：

- 视频画面显示已知时间码或帧号；
- 时间线中线显示对应时间；
- 通过目标环境录屏/截图或人工逐步检查；
- 记录允许误差和采集链路延迟。

若 scrcpy/录屏自身延迟使自动计算不可信，则明确标为人工视觉证据，不能伪造毫秒精度。

### 4.6 Seek 重同步

起点：

```text
current-generation TimelineSeekCommitRequested
```

终点必须同时满足：

1. current generation 的播放器 seek/restart 确认；
2. 可信位置进入目标容差；
3. 时间线 clock 已使用新锚点；
4. 如当前播放器路径能够提供首个匹配视频帧确认，则必须包含该确认。

\[
SeekResyncLatency=T_{confirmed}-T_{request}
\]

没有匹配视频帧确认时，自动测试只能标 `POSITION_CONFIRMED`；最终视觉验收使用烧录时间码补证。

### 4.7 倍速重同步

起点：倍速命令被当前 generation 接受。

终点：

- 播放器报告新 speed；
- 新 anchor 建立；
- 下一有效显示帧使用新 speed；
- 时间误差回到容差。

### 4.8 Allocation

“不得持续 allocation stream”冻结为：

- 稳态播放窗口排除启动/Seek/scene build；
- 时间线 frame trace 中没有随 frame 数线性增长的可归因对象分配；
- 连续 5 分钟稳态中，timeline package allocation slope 接近零；
- 具体字节阈值由目标设备基线标定并写入最终 Freeze。

只凭一次 heap snapshot 不能通过。

### 4.9 Timeline-induced GC

GC 总次数不要求绝对为零，因为播放器和系统可能产生 GC。失败条件是：

- GC 与时间线 frame/scene/thumbnail 操作稳定相关；
- ON 相比 OFF_FIXED 新增可重复 GC；
- GC pause 与 jank/视频 drop 同窗；
- 分配来源可归因时间线。

---

## 5. Run 有效性与无效条件

一轮结果只有满足以下条件才可进入统计：

- Git SHA、APK SHA-256、build variant、device、sample ID 完整。
- `RequestedRenderMode → ActualRenderer` 符合冻结的确定性映射；两者属于不同枚举域，不直接比较字符串相等。
- quality state 在正式窗口内未漂移。
- 自动降级按测试脚本固定或关闭。
- 视频进入预定稳态。
- 无意外 pause/buffer/reconnect/notification 覆盖。
- 温度/宿主负载在预设范围。
- 日志/trace 未丢失关键段。
- 测量窗口长度满足。
- 媒体版本键与样本一致。

无效码至少包括：

```text
INVALID_MODE_DRIFT
INVALID_RENDERER_FALLBACK
INVALID_THERMAL_OUTLIER
INVALID_BUFFERING
INVALID_HOST_LOAD
INVALID_TRACE_LOSS
INVALID_MEDIA_IDENTITY
INVALID_APK_PROVENANCE
INVALID_USER_INTERRUPTION
INVALID_UNKNOWN_OPERATION_ORIGIN
INVALID_QUIESCENCE_UNPROVEN
INVALID_NATIVE_SETTLEMENT
INVALID_METRIC_UNAVAILABLE
INVALID_NATIVE_API_PROVENANCE
INVALID_OFF_COMPOSITION_DRIFT
```

无效 run 不得被删除后只保留好结果；必须在报告中列出数量和原因。

每项 metric 的规范结构为：

```text
applicable
requiredForCase
available
source
confidence
unavailableReason
value
```

- `available=false` 时 `value=null/absent`，禁止用 0 冒充已测量。
- 只有 `requiredForCase=true && available=false` 才使 case invalid；预期未实现且不适用的字段
  不得使阶段 1 所有 run 自动无效。
- 已观察到副作用非零、提前 resume、错误 ack 放行、double release 等合同违例必须
  `FAIL_*`，不得降级为 invalid 后排除。
- `FailureReasonCode` 的最小稳定集合为：`FAIL_SIDE_EFFECT`、`FAIL_EARLY_RESUME`、
  `FAIL_ACK_IDENTITY`、`FAIL_OWNER_IDENTITY`、`FAIL_OPERATION_LIFETIME`、
  `FAIL_NATIVE_SETTLEMENT`、`FAIL_BITMAP_OWNERSHIP`、`FAIL_FRAME_OWNER`、
  `FAIL_MODE_CONTRACT`、`FAIL_REQUIRED_METRIC`、`FAIL_REQUIRED_CASE_SET`。Freeze 后新增或改名
  必须走合同变更；自由文本只允许放在 detail 字段。
- Gate 的 required case 只有 `PASS` 才能贡献聚合退出码 0；`FAIL`、`INVALID`、`NOT_RUN`、
  `NOT_IMPLEMENTED`、`INCONCLUSIVE`、`BLOCKED` 均非零退出，同时保留完整结果包。

---

## 6. 证据等级

| 层级 | 能证明 | 不能证明 |
|---|---|---|
| JVM unit | 数学、状态机、permit、lease、generation | Android 渲染性能 |
| Robolectric | View 生命周期、API 分派、单循环语义 | 真机 GPU/SurfaceFlinger |
| Instrumentation | Android View/Activity/手势行为 | 完整目标性能 |
| Benchmark variant | release-like UI 性能对照 | Final Release 正式包 |
| JankStats | jank 与应用状态关联 | GPU/native 根因 |
| Perfetto/System Trace | Main/RenderThread/GPU/GC/worker/系统调度根因 | 产品视觉正确性需另证 |
| MPV diagnostics | player/decoder drop、FPS、cache、位置 | UI jank 根因 |
| origin/permit counters | 时间线主动副作用 | 主播放器持续解码不在 timeline active count 内；未标记 Native 路径需 settled/trace 旁证 |
| 目标 Redroid | 当前产品运行时 | 非 Redroid 跨硬件声明 |
| 人工真实 Pinch | 双指产品交互 | 自动性能分布 |
| Final Release | 正式包关键行为 | 未执行长测项目 |

目标 Redroid 是当前产品有效运行时证据；ADB 单指注入仍不能替代人工双指。

---

## 7. 环境锁定

正式比较固定：

```text
same device/container instance
same Android image
same host CPU/GPU/cgroup limits
same screen resolution
same refresh rate
same locale
same font scale
same theme
same system animation scales
same power mode
same network path
same media byte identity
same media time range
same APK
same renderer script
similar thermal range
similar host background load
```

Redroid 额外记录：

```text
container image/tag
host kernel
CPU/GPU allocation
cgroup quota
memory limit
renderer/display path
scrcpy state/version（如使用）
remote desktop state
host thermal/load
```

路径使用每次 run 随机 salt 的不可逆标识：

```text
path_id = HMAC(run_salt, canonical_path)
```

run salt 不写入公开 Issue；只在本地证据包受控保存。

---

## 8. Benchmark variant 与 Final Release

### 8.1 Benchmark variant

要求：

- 从 release 配置派生或等价优化；
- non-debuggable；
- profileable；
- 同一 APK 支持 OFF_FIXED/A/B；
- 包含专用测试控制和 metrics；
- APK hash、Git SHA 可验证；
- 不包含影响负载的 Debug 日志。

官方 Macrobenchmark 合同要求独立 `com.android.test` module，目标 app 必须 profileable、
non-debuggable 且尽量与 release 一致；配置错误不得 suppress 后作为正式数据：
<https://developer.android.com/topic/performance/benchmarking/macrobenchmark-overview>。

### 8.2 Final Release

Benchmark PASS 后仍需：

- 正式 Release 构建/签名边界；
- 无 QA/benchmark seam；
- 当前 SHA/APK/Native hash 绑定；
- 目标 Redroid 关键复验；
- 人工 Pinch；
- 4K SMB；
- 回退；
- 关键稳态和长播窗口。

结果分别标记：

```text
BENCHMARK_VARIANT_PERF_PASS
FINAL_RELEASE_RUNTIME_PASS
```

二者不得合并成一个模糊 PASS。

---

## 9. 工具接入要求

当前仓只锁定 AGP `9.1.1`、Gradle `9.3.1`、Kotlin `2.2.21`，尚无 benchmark module、
Macrobenchmark/JankStats/Tracing 依赖或冻结的 Perfetto query。TL-PERF-01 Freeze 前必须记录
这些工具的精确版本、metric schema version、trace config 和 query/hash；当前状态为
`BENCHMARK_TOOLCHAIN_VERSION: UNRESOLVED`，不能写成“当前 AndroidX 版本已锁定”。

### 9.1 JVM / Robolectric

覆盖：

- 状态轴；
- permit/active/quiescence；
- TimelineClock；
- 唯一 Frame Owner；
- SceneModel/tiles/guard；
- lease/leaseCount；
- renderer eligibility；
- degradation/fallback；
- lifecycle。

### 9.2 Instrumentation

覆盖：

- API 23/28 Canvas；
- API 29+ eligibility；
- hardware acceleration off；
- `hasDisplayList` 恢复；
- Mini/Detail；
- View attach/detach；
- Activity recreation；
- 真实触控手势基础；
- fixed-layout OFF。

### 9.3 JankStats

每帧关联：

```text
requested_renderer
actual_renderer
quality_state
timeline_mode
committed_zoom
interaction_state
playback_state
scene_state
thumbnail_state
media_source
playback_speed
```

listener 只把状态编码为 primitive 并与 run-start 冻结值比较，累计 frame/transition/drift/
dropped-sample 计数；不逐帧保存 Map/String/FrameData。`actual_renderer` 由真实 draw/install
路径提供 `rendererGeneration + implementationId + frameId`，不能回显 benchmark 参数。

JankStats 按 Window 创建，Activity 后台停止、恢复后重新启用；listener 可能逐帧调用，必须
快速返回，且传入的 FrameData 会被复用，不能保存其可变引用：
<https://developer.android.com/topic/performance/jankstats>。

### 9.4 Perfetto / System Trace

至少采集：

- Main thread；
- RenderThread；
- SurfaceFlinger；
- CPU scheduling/frequency；
- GPU counters（支持时）；
- Binder；
- GC；
- filesystem/socket；
- MPV native threads；
- thumbnail worker；
- scene builder/record；
- frame callback。

### 9.5 应用 trace

```text
Timeline::Frame
Timeline::EstimatePosition
Timeline::SceneModelBuild
Timeline::TileRecord
Timeline::SceneInstall
Timeline::SceneSwap
Timeline::ThumbnailMemoryPeek
Timeline::ThumbnailDiskRead
Timeline::ThumbnailDecode
Timeline::SMBRead
Timeline::OperationPermit
Timeline::NativeSettled
Timeline::Quiescence
Timeline::PlayResumeGate
Timeline::PinchRequest
Timeline::PinchActive
```

### 9.6 播放器诊断

读取当前项目已有的只读数据，不建立高频第二轮询器：

- player frame drop；
- decoder frame drop；
- FPS；
- cache；
- position；
- speed；
- buffering/restart；
- A/V sync 或项目已有等价指标。

### 9.7 Native Host 与 QA JNI seam

QUI-10～QUI-22 的 Native 部分必须绑定专用 runner；当前 runner 尚不存在，因此这些 case
的可执行状态为 `NOT_IMPLEMENTED`，旧 `thumbnail_headless_native_cancel_test` 只可作为 read
quiescence 参考，不得冒充完整链路 PASS。

实施时冻结：

```text
Host file: app/src/test/cpp/timeline_native_settled_contract_test.cpp
Host runner: app/src/test/scripts/run_timeline_native_contract_tests.ps1
QA seam: read-enter/read-return/close-complete/release-result phase barriers
Sentinel: OperationSettledAcknowledgementEnvelope + operation payload + request-level QuiesceResult
```

- phase barrier 确定性阻塞 read、close、release；禁止用随机 sleep 判断“仍在途”。
- suite watchdog 只防挂死，不是 correctness 事件。
- QA APK 验证打包 JNI seam；Candidate/ReleaseCheck manifest 必须证明 seam symbol/string 为零。
- 本地源把 SMB phase 标成 `NOT_APPLICABLE`，但仍验证 local read/decode/file-close。

### 9.8 真实命令与 Test Contract Registry

当前可用命令边界：

```powershell
# 定向 JVM；真实 filter task
.\gradlew.bat :app:testDefaultQaUnitTest --tests '<class.method>'

# 全量聚合别名；禁止附加 --tests
.\gradlew.bat :app:testDefaultDebugUnitTest
```

`:timelineBenchmark` 创建后必须从 `gradlew tasks` 锁定真实 compile/run task；在此之前统一
`NOT_IMPLEMENTED`。每个 test ID 在实施前进入唯一 registry，字段至少为：

```text
id
issue/stage
requiredForGate
applicabilityPredicate
optionalReasonCode
applicabilityInputSnapshot
layer
class#method or native case
exact command
observable / phase barriers
requiredMetrics
allowedUnavailableMetrics
requiredEvidenceLevel
expected terminal code
artifact/sentinel
```

没有 registry entry 或精确命令的 ID 不可被标记 PASS。

owning Gate 中所有 `applicabilityPredicate == true` 的 ID 默认且必须
`requiredForGate=true`。optional/conditional 只允许由 Freeze 前写入 registry 的确定性
applicability predicate 和稳定 `optionalReasonCode` 产生。谓词输入域只允许 Freeze 时锁定的 API
level、目标环境类别和已批准 renderer 路线；reason 只允许 `NOT_APPLICABLE_API`、
`NOT_APPROVED_ROUTE`、`NOT_TARGET_ENVIRONMENT`。已批准路线、owning Gate 或 owning stage 所要求的
artifact、runner、seam、task 或证据工件是否存在，绝不是 applicability 输入；缺失时该 ID 仍须留在
`expectedRequiredTestIds`，并产生 `NOT_IMPLEMENTED`、`NOT_RUN` 或 `BLOCKED` 的非零结果。不得依据
运行结果、指标可用性、失败或执行成本临时降级，也不得在 run 开始后改变。predicate ID、输入快照
和结果必须进入 registry/run-context identity。

每个冻结 Issue/stage 必须在 run 前从 registry 生成排序后的 `expectedRequiredTestIds` 及其 hash，
并绑定 test-plan hash、registry hash 和 run-context identity。聚合器必须证明每个 expected
required ID 恰有一个本轮结果；缺失、重复、未知或来自旧 run-context identity 的结果一律为
`FAIL_REQUIRED_CASE_SET`，不得聚合 PASS。optional case 不得补齐 required case 的空位；任意已
执行 case 的 `FAIL` 均使聚合非零，required case 则只有 `PASS` 可接受。

Registry 的最小 group defaults 如下；单个 ID 只能增加 required 项，例外必须在 entry 显式写明：

| ID 前缀 | 默认层 | required metrics/evidence |
|---|---|---|
| `MODE` | JVM + Instrumentation | requested/actual renderer、renderer generation、LayoutFingerprint、pending frame callback |
| `MET` | JVM | availability/applicability、test-plan/registry/expected-set/provenance-root hash、run-context identity、集合核对、runner terminal code |
| `PERMIT` | JVM | request/operation/media/admission/origin identity、enter/close events |
| `QUI` | JVM + Native Host + QA seam | common operation envelope/payload、request-level QuiesceResult/target set、active/callback、Native phases、terminal code |
| `RESUME` | JVM + QA seam | atomic GateSnapshot/PlayResumeGate、pause/quiesce identity、active/callback/open、resume invocation |
| `PINCH` | JVM + Instrumentation + manual target | atomic GateSnapshot/PinchActivationGate/token、raw samples、model/bucket、quiesce、side effects |
| `CLOCK` | JVM | anchor generation、monotonic time、error sample |
| `FRAME` | JVM + Instrumentation | posted/removed/executed/pending、host id、frame id |
| `LEASE` | JVM + Instrumentation | bitmap/entry id、state/leaseCount、owner release observer、renderer lease |
| `CANVAS` | JVM + Instrumentation/API23+ | immutable scene、steady allocation、tile invalidation、visual golden |
| `SCENE` | JVM + Instrumentation | build generation、queue depth、active/pending/swap、lease handoff |
| `RN` | Instrumentation/API29+ | actual renderer、hardware state、display-list/install/discard、fallback |
| `DEG` | JVM + Instrumentation | policy state、hysteresis、actual renderer/quality、MPV non-change sentinel |
| `LIFE` | JVM + Instrumentation | lifecycle state、pending callback、worker/session、lease/display-list release |
| `RT` | Benchmark + target evidence | case-specific manifest 中全部 required 字段；不得继承缺失指标 |

旧 `build_assets/v2_perf_accept_2_qa` 采集脚本不属于本路线正式 runner；它们在指标缺失时可能
自然退出 0，除非经单独 RED→GREEN 改造并纳入 registry，否则只能作为历史参考。

---

## 10. 自动化测试清单

### 10.1 Render mode / OFF

- `MODE-01`：默认仍是当前安全 renderer。
- `MODE-02`：OFF_FIXED 保持完整 `LayoutFingerprint` 和 MPV View/Surface bounds。
- `MODE-03`：OFF_FIXED 不绘制。
- `MODE-04`：OFF_FIXED 不挂持续 frame callback。
- `MODE-05`：PRODUCT_OFF_GONE 真正隐藏。
- `MODE-06`：RenderNode unavailable 明确退 A。
- `MODE-07`：actual renderer 写入 metrics。
- `MODE-08`：模式漂移使 run 无效。
- `MODE-09`：View tree/Surface/composition 任一漂移使整个对照组 `INVALID_OFF_COMPOSITION_DRIFT`。
- `MODE-10`：actual renderer 由真实 draw/install 路径写入，不能回显 requested mode。

### 10.2 Metrics / identity

- `MET-01`：start/stop/reset/snapshot。
- `MET-02`：并发计数不丢失。
- `MET-03`：固定容量聚合。
- `MET-04`：无逐帧持久化。
- `MET-05`：导出含 Git/APK/device/sample identity。
- `MET-06`：路径为盐化标识。
- `MET-07`：不含凭证、真实路径和媒体名。
- `MET-08`：失败/无效 run 也被保留。
- `MET-09`：`available=false` 时 value 为 null/absent，禁止数字 0。
- `MET-10`：只有 case-required 指标不可用才 invalid，并使 runner 非零。
- `MET-11`：已观察到合同违例为 FAIL，不得降成 invalid；runner 非零。
- `MET-12`：manifest 包含工具/schema/query 版本，并引用完整 schema、工件和机器绑定均验证通过的 `MPV_PROVENANCE_MANIFEST`。
- `MET-13`：expected required ID 缺失使 `FAIL_REQUIRED_CASE_SET` 且非零退出。
- `MET-14`：同一 required ID 重复结果使 `FAIL_REQUIRED_CASE_SET` 且非零退出。
- `MET-15`：未知 ID 不能补齐 expected set，并使聚合非零。
- `MET-16`：旧 run-context identity 的结果不能补齐当前 set，并使聚合非零。
- `MET-17`：required case 的七种 verdict 中只有 `PASS` 允许聚合退出 0。
- `MET-18`：已执行 optional case 的 `FAIL` 仍使聚合非零。
- `MET-19`：未知或自由文本替代的 FailureReasonCode 被拒绝。
- `MET-20`：结果落盘 test-plan/registry/expected-set hash、无循环的 run-context identity 和集合核对摘要。
- `MET-21`：run 开始后不能把 applicable required case 改成 optional/conditional。
- `MET-22`：patch-set RFC 8785 canonical JSON、规范路径、raw bytes/hash/length 和空 patches 均可复算。
- `MET-23`：build manifest 的 RFC 8785 bytes 及源码/依赖/toolchain/flags/command/输入输出 hash 均可复算。
- `MET-24`：external→strip/packaging→APK-entry 转换链逐步复算；无转换时两端 hash 必须相等。
- `MET-25`：机器验证报告绑定全部 provenance 工件；任一缺失/篡改保持 INCONCLUSIVE/NOT FROZEN。
- `MET-26`：key 顺序、空白、Unicode 转义和数字表示不同的语义等价输入产生同一 RFC 8785 golden bytes/hash。
- `MET-27`：单字段篡改或 manifest/report 互换使 provenance envelope 校验失败。
- `MET-28`：MET-12/22～27 混用不同 envelope/manifest hash 时聚合非零。
- `MET-29`：applicability=true 但 requiredForGate=false、非法 predicate 输入或未知 optional reason 被拒绝。
- `MET-30`：run-context 不含 provenance root，envelope 单向绑定 run-context；不存在循环 hash。
- `MET-31`：patch 路径 NFC/分隔规范化碰撞、绝对路径或 `..` 被拒绝，raw bytes 不被换行转换。
- `MET-32`：已批准路线和目标 API/环境适用时，即使 owning-stage artifact、runner、seam、task 或
  证据工件缺失，对应 ID 仍保留在 expected required set，并以 `NOT_IMPLEMENTED`、`NOT_RUN` 或
  `BLOCKED` 非零终止；不得产生 optional。

### 10.3 Operation permit

- `PERMIT-01`：PLAYING 拒绝 timeline disk。
- `PERMIT-02`：PLAYING 拒绝 timeline SMB。
- `PERMIT-03`：PLAYING 拒绝 decode。
- `PERMIT-04`：PLAYING 拒绝 screenshot。
- `PERMIT-05`：PLAYING 拒绝 timeline seek。
- `PERMIT-06`：PAUSED stable 按策略允许 worker。
- `PERMIT-07`：准入关闭后 queued 任务不能执行。
- `PERMIT-08`：generation/epoch 变化后 permit 失效。
- `PERMIT-09`：Release 路径拒绝并计数，不崩溃。
- `PERMIT-10`：queued/admitted 不增加 active，只有 enter 成功才 `active++`。
- `PERMIT-11`：最终校验与 enter 同一串行边界，不存在 TOCTOU。
- `PERMIT-12`：`UNKNOWN` 不会被静默归为 PLAYER 或 TIMELINE；关键 UNKNOWN 使 run 不 complete。
- `PERMIT-13`：主播放器持续解码不计入 timeline active count，pause acknowledgement 单独记录。
- `PERMIT-14`：request/operation/media/admission/gesture/operation owner identity 贯穿 enter/settle；
  `USER_SCRUB=MAIN_PLAYER`、headless operation=`HEADLESS(token)`、Repository operation=
  `REPOSITORY(ownerId)`。
- `PERMIT-15`：origin 与 owner variant 不匹配返回 `FAIL_OWNER_IDENTITY`，不得伪造 headless token。

### 10.4 Active operation / quiescence

- `QUI-01`：operation enter active++。
- `QUI-02`：每种 operation 只在匹配 settled acknowledgement 后唯一一次 close/active--；普通 `finally` 不提前 close。
- `QUI-03`：异常不泄漏 active。
- `QUI-04`：queued empty 但 active>0 不算 quiesced。
- `QUI-05`：stale callback 不提交 UI。
- `QUI-06`：stale suppression 与 active==0 分开断言。
- `QUI-07`：session release/idle 条件满足后才 callback quiesced。
- `QUI-08`：cancel/release 并发幂等。
- `QUI-09`：quiescence timeout 不虚假放行。
- `QUI-10`：`thumbCancel()` 返回但 SMB read/stream close 未完成时 active 仍非零。
- `QUI-11`：headless stream cancel 触发 socket shutdown，read 返回后才进入 settling。
- `QUI-12`：headless stream `close_fn` 和 checked session release 后才发 Native settled。
- `QUI-13`：stop/release 错误返回 `RELEASE_FAILED`，不得被 catch 后报告成功。
- `QUI-14`：`TIMEOUT_STILL_ACTIVE` 保持 admission 关闭且不放行。
- `QUI-15`：在途 context API 存在时禁止并发 `mpv_terminate_destroy()`。
- `QUI-16`：owner 线程安全 destroy 后才可返回 `QUIESCED_AFTER_OWNER_DESTROY`。
- `QUI-17`：成功 acknowledgement 与 active-- 一一对应，重复回调不产生负计数。
- `QUI-18`：resource-bearing callback 已 post 未消费时不得 quiesced；撤回/消费并释放后才成功。
- `QUI-19`：browser/timeline owner token 独占；handoff timeout 阻止 timeline headless 启动。
- `QUI-20`：本地源 SMB phase 为 `NOT_APPLICABLE`，但 local read/decode/file-close 仍全部 settled。
- `QUI-21`：owner 永不返回进入 `STUCK_QUARANTINED`，Activity 可退出但 context 不复用、不成功。
- `QUI-22`：`USER_SCRUB` 只接受匹配 request 的 seek reply/`PLAYBACK_RESTART`，并写入
  `evidenceKind=USER_SCRUB` 的公共 envelope 后 close。
- `QUI-23`：wrong gesture epoch 的 Native settled ack 不能关闭当前 operation 或放行 Gate。
- `QUI-24`：wrong origin 的 Native settled ack 被拒绝并记录 `FAIL_ACK_IDENTITY`。
- `QUI-25`：非目标 activeOperationId/operationType 的 ack 不能替代当前 operation settle。
- `QUI-26`：两个 target operation 全成功且 ack 乱序时只生成一个成功 request-level `QuiesceResult`。
- `QUI-27`：一个成功、一个 `RELEASE_FAILED/STUCK_QUARANTINED` 时 terminal failure 粘性压过成功，不放行。
- `QUI-28`：zero-target 在没有适用 session/owner 时产生规范空集 hash 与 `ALREADY_QUIESCED`，不含
  伪造 operation identity；存在适用 session/owner 时必须先取得 release 成功 acknowledgement。
- `QUI-29`：target ack 缺失、重复、unknown、non-target 或 stale 时不能生成成功 request result。
- `QUI-30`：admission-close 与 operation enter 竞态只允许 included-target 或 rejected-enter。
- `QUI-31`：`TIMEOUT_STILL_ACTIVE` 保留历史；仅全部目标后续成功且 owner 安全 destroy 才升级为
  `QUIESCED_AFTER_OWNER_DESTROY`，terminal failure 不可升级。

### 10.5 Play resume gate

- `RESUME-01`：pause worker running 时收到 play request。
- `RESUME-02`：quiescence 前不恢复 PLAYING。
- `RESUME-03`：active==0 后只恢复一次。
- `RESUME-04`：timeout 禁用 fill 并安全 release。
- `RESUME-05`：重复 play request 不重复 resume。
- `RESUME-06`：media replacement 取消旧 resume。
- `RESUME-07`：当前 request/media 的匹配 `PauseAcknowledgement` 缺失时不放行。
- `RESUME-08`：per-operation Native settled ack 早于其他 reducer 输入或反向乱序时，均不能单独
  生成成功 request-level `QuiesceResult`，也不能提前恢复。
- `RESUME-09`：`TIMEOUT_STILL_ACTIVE` 后继续等待 owner settle，不并发 destroy。
- `RESUME-10`：旧 media/request、乱序或无来源 pause ack 不能放行。
- `RESUME-11`：只在完整 `PlayResumeGate` 持有匹配且成功的 request-level `QuiesceResult`，并且同一
  原子 `TimelineGateSnapshot` 的其余全部操作数成立时恢复一次；per-operation Native ack 只可作为
  request reducer 输入，绝不是 Gate 操作数。
- `RESUME-12`：Pinch 在 settle 前结束或 timeout 后松手，仍不得提前恢复。
- `RESUME-13`：当前 request 的 `observedPausedState=false` 不能生成成功 pause ack，false-only 不放行。
- `RESUME-14`：Gate 完成前当前身份 true ack 后到达更新的 false 会撤销 pending true ack。
- `RESUME-15`：旧请求/旧媒体的 false 不得使当前身份的更新 true ack 失效。
- `RESUME-16`：`headlessSmbOpenCount>0` 时即使其他条件满足也不恢复。
- `RESUME-17`：架构、实现和 runner 只使用唯一 `PlayResumeGate`，不接受较弱子谓词。
- `RESUME-18`：播放器已非 PAUSED、准入未关闭、queue 非零或 queued item 仍可 enter 时 Gate 不成立。
- `RESUME-19`：pause/admission/queue/quiesce/token/counter 在旧式分读间变化时，过期
  `TimelineGateSnapshot.snapshotVersion` 不能提交恢复。

### 10.6 Pinch gate

- `PINCH-01`：第二指进入 `PINCH_REQUESTED`。
- `PINCH-02`：请求后新 side effect 为零。
- `PINCH-03`：active>0 时处于 QUIESCING。
- `PINCH-04`：第一帧有效 zoom 前 active==0。
- `PINCH-05`：ACTIVE 期间 disk/SMB/decode/screenshot/seek/scene record 全零。
- `PINCH-06`：ACTIVE 只更新临时 density transform。
- `PINCH-07`：手势结束只提交一个 zoom bucket。
- `PINCH-08`：只调度一次正式 Scene build。
- `PINCH-09`：timeout 不进入 ACTIVE，不提交 zoom。
- `PINCH-10`：旧 pending Scene 不覆盖 committed zoom。
- `PINCH-11`：主播放器 pause request 未确认时不进入 ACTIVE。
- `PINCH-12`：headless SMB open/read/close 未 settle 时第一帧有效 zoom 为零。
- `PINCH-13`：ack 前只缓存 raw samples，正式 model/zoom bucket 保持手势前值。
- `PINCH-14`：`ACTION_UP/CANCEL` 在 ack 前不调用 `applyPendingZoomFrame()`，并丢弃样本。
- `PINCH-15`：timeout 后 committed bucket/Scene request 均不变，成功当前 request 才恢复一次。
- `PINCH-16`：只在完整 `PinchActivationGate` 持有匹配且成功的 request-level `QuiesceResult`，并且
  同一原子 `TimelineGateSnapshot` 的其余全部操作数成立时进入 ACTIVE；per-operation Native ack
  只可作为 request reducer 输入，绝不是 Gate 操作数。
- `PINCH-17`：Gate 成立前 ACTION_UP 后迟到的 true pause/native ack 永远不能激活已撤销 token。
- `PINCH-18`：Gate 成立前 CANCEL 后继续完成 quiescence 只可安全恢复，不得进入 ACTIVE。
- `PINCH-19`：ACTIVE 后当前身份 `pause=false` 立即撤销 token、停止有效 zoom/commit；完整 Gate
  重新成立前无后续有效帧；安全回收后转 IDLE，不重复 resume、不开放播放中媒体工作。
- `PINCH-20`：播放器非 PAUSED、准入未关闭、queue 非零或 queued item 仍可 enter 时不激活。
- `PINCH-21`：激活前取消后仅 `RESUME_AFTER_SETTLE` 创建同身份 resume request；
  `STAY_PAUSED` 不隐式恢复。
- `PINCH-22`：Gate 任一操作数在 snapshot 后变化时，旧 snapshot 不能激活；新 snapshot 必须重新核对。

### 10.7 TimelineClock

- `CLOCK-01`：1× 外推。
- `CLOCK-02`：0.5×/2×/4×。
- `CLOCK-03`：pause freeze。
- `CLOCK-04`：buffer freeze。
- `CLOCK-05`：seek invalidation。
- `CLOCK-06`：speed change re-anchor。
- `CLOCK-07`：media generation reject。
- `CLOCK-08`：old anchor ordering reject。
- `CLOCK-09`：long suspension 不盲目外推。
- `CLOCK-10`：reverse/方向变化（项目支持时）。
- `CLOCK-11`：duration boundary clamp。

### 10.8 唯一 Frame Owner

- `FRAME-01`：多请求同一 VSYNC 只消费一次。
- `FRAME-02`：Controller 播放头与 View Pinch 委托同一 owner，无双循环。
- `FRAME-03`：hidden 无 callback。
- `FRAME-04`：detach 无 callback。
- `FRAME-05`：Activity stop 无 callback。
- `FRAME-06`：release 无 callback且幂等。
- `FRAME-07`：OFF_FIXED 无持续 callback。
- `FRAME-08`：late frame 使用当前 frame time。
- `FRAME-09`：大 discontinuity 等待/使用新 anchor。
- `FRAME-10`：mini/detail 切换后全部 strip 合计最多一个 pending callback。
- `FRAME-11`：cancel 会撤回已投递 runnable；仅早退不算 callback 归零。
- `FRAME-12`：scheduler token 的 posted/removed/executed/pending 与 currentHostId 一致，host 迁移后旧 pending 为零。

### 10.9 Media identity / Lease

- `LEASE-01`：同路径新版本不命中。
- `LEASE-02`：active scene 持 lease 时 eviction 不释放 owner reference。
- `LEASE-03`：active/pending 共享同 Bitmap。
- `LEASE-04`：swap 后旧 lease 释放。
- `LEASE-05`：cache clear 不破坏 active。
- `LEASE-06`：media replacement 清理旧 lease。
- `LEASE-07`：double-close 检测/幂等按合同。
- `LEASE-08`：callback/release/swap 并发 owner reference 只释放一次。
- `LEASE-09`：lease==0 且 evicted 才由 disposer 丢弃 owner reference。
- `LEASE-10`：同 URI 再次 `file-loaded` 的 `mediaLoadGeneration` 不同。
- `LEASE-11`：`SESSION_ONLY` 禁止跨会话 disk hit。
- `LEASE-12`：当前 SMB 相同 size/mtime 且无稳定 content version 时保持 `SESSION_ONLY`。
- `LEASE-13`：decoder→Repository→cache 所有权只转移一次。
- `LEASE-14`：所有 timeline 生产组件均不手工 recycle；stale callback 由 Repository drop reference。
- `LEASE-15`：每帧绘制不 acquire/release lease 或更新 `leaseCount`。
- `LEASE-16`：同 URI 同 size/mtime 但内容替换不跨会话命中；root 重绑不命中。
- `LEASE-17`：entry `CACHED/EVICTED + leaseCount + ownerReferenceReleased` 线性化且 disposer 只调用一次。
- `LEASE-18`：Canvas draw 与 eviction/clear 确定性交错仍可绘制。
- `LEASE-19`：RenderNode fallback/detach/recreate 先停止未来 draw/discard，再释放 renderer lease。

### 10.10 SceneModel / Canvas A

- `CANVAS-01`：SceneModel immutable。
- `CANVAS-02`：tick/label/slot 只在 Scene build 计算。
- `CANVAS-03`：frame path 不格式化全量标签。
- `CANVAS-04`：frame path 不创建可避免集合/Rect/String。
- `CANVAS-05`：badge 值不变不刷新文字。
- `CANVAS-06`：tile 局部失效。
- `CANVAS-07`：API 23/28 功能。
- `CANVAS-08`：Mini/Detail visual golden。
- `CANVAS-09`：1×/2×/4× visual golden。
- `CANVAS-10`：pixel snapping/文字清晰度。

### 10.11 RenderNode eligibility / renderer

- `RN-01`：API<29 不加载类。
- `RN-02`：API29+ hardware accelerated 才可启用。
- `RN-03`：software Canvas 退 A。
- `RN-04`：init failure 退 A。
- `RN-05`：`hasDisplayList=false` 重建或退 A。
- `RN-06`：detach/attach。
- `RN-07`：Activity recreation。
- `RN-08`：record/install failure 不影响视频。
- `RN-09`：steady frame 只更新 transform。
- `RN-10`：record count 不随显示帧线性增长。
- `RN-11`：一张 thumbnail 只失效对应 tile。
- `RN-12`：A/B visual golden 一致。
- `RN-13`：release 幂等。

### 10.12 Scene window / Guard / Swap

- `SCENE-01`：L/C/R tile 时间范围。
- `SCENE-02`：pixel width upper bound。
- `SCENE-03`：build queue 有界。
- `SCENE-04`：latest-wins。
- `SCENE-05`：guard 随 build p99 变化。
- `SCENE-06`：guard 随 speed/px-per-sec 变化。
- `SCENE-07`：pending 未 ready 不 swap。
- `SCENE-08`：swap center time 不变。
- `SCENE-09`：old generation reject。
- `SCENE-10`：pending miss 使用 placeholder，不同步 build。
- `SCENE-11`：旧 scene lease 安全释放。
- `SCENE-12`：快速 Seek/zoom/media replace 并发。

### 10.13 Degradation / fallback

- `DEG-01`：FULL→30Hz。
- `DEG-02`：30Hz→Minimal。
- `DEG-03`：MINIMAL→PRODUCT_OFF。
- `DEG-04`：短尖峰不降级。
- `DEG-05`：恢复有稳定窗口。
- `DEG-06`：不跳级恢复。
- `DEG-07`：fill disable 独立状态。
- `DEG-08`：B fault→A。
- `DEG-09`：A 不被假定为性能降级一级。
- `DEG-10`：所有策略不修改 MPV。

### 10.14 生命周期

- `LIFE-01`：show/hide 100 次。
- `LIFE-02`：attach/detach。
- `LIFE-03`：Activity rotate/recreate。
- `LIFE-04`：background/foreground。
- `LIFE-05`：media replacement。
- `LIFE-06`：player release。
- `LIFE-07`：renderer switch。
- `LIFE-08`：worker callback 与 release 并发。
- `LIFE-09`：scene swap 与 release 并发。
- `LIFE-10`：无 callback/thread/Bitmap/RenderNode leak。

---

## 11. 视觉 Golden / Pixel Diff

必须建立 Canvas A 与 RenderNode B 的受控视觉基线：

- Mini/Detail；
- light/dark 或项目实际主题；
- 中英文/locale；
- 字体倍率；
- 1×/2×/4×；
- 视频起点/中间/结尾；
- placeholder/部分缩略图/完整缩略图；
- 1080p/1440p 或目标分辨率；
- hardware acceleration on/off（适用时）。

检查：

- 中线时间不漂移；
- 文字无明显模糊/半像素抖动；
- slot 不拉伸；
- badge 不压缩略图；
- Scene swap 前后无跳变；
- A/B 坐标一致。

Pixel diff 允许抗锯齿容差，但不能把整个文本区域排除。

---

## 12. Pinch 真正静默专项

### 12.1 事件时间点

```text
T0 = second pointer accepted / PINCH_REQUESTED
T0A = current PinchInteractionToken created
T1 = admission closed
T1A = matching PauseAcknowledgement(request/media/source/time, observedPausedState=true)
T2 = matching successful request-level QuiesceResult
T2A = timeline activeMediaOperationCount becomes 0
T2B = pendingOperationCallbackCount becomes 0
T2C = headlessSmbOpenCount becomes 0
T3 = first effective zoom frame / PINCH_ACTIVE
T4 = all pointers up
T4C = pre-activation ACTION_UP/CANCEL irreversibly cancels token（条件事件）
T3F = current pause=false after ACTIVE invalidates token（条件事件）
T5 = committed zoom Scene request
T6 = pending Scene swap
```

必须满足：

```text
T1 >= T0 且尽可能同事件循环
T0A >= T0
T3 >= T1A
T3 >= T2
T3 >= T2A
T3 >= T2B
T3 >= T2C
activated case requires T3 < T4
if T4C occurs before T3, T3 must never occur for that token
after T3F, no effective zoom frame or commit until a new complete Gate succeeds
new side effects in [T0, T4] = 0
effectively active media operations in [T3, T4] = 0
scene record/build in [T3, T4] = 0
committed scene request count after T4 = 1
```

记录：

```text
active_at_T0
playback_pause_ack_latency = T1A - T0
quiescence_latency = T2 - T0
pinch_activation_latency = T3 - T0
timeout_count
new_disk/smb/decode/screenshot/seek_count
request/media/admission/owner identity
pinch interaction token / cancelled state
pending_operation_callback_count
headless_smb_open_count
```

`T3` 的单一判定来源是架构 `PinchActivationGate`；各时间点只是该谓词的观测证据，不能被实现
重新组合为较弱条件。

### 12.2 通过规则

- active_at_T0 可以非零，但第一帧有效缩放前必须归零。
- `activeMediaOperationCount` 只覆盖时间线准入域的离散副作用；主播放器暂停完成由 T1A
  独立证明。
- T0 后不能新增 side effect。
- T0～T3 只缓存原始触控样本；正式 model/zoom bucket/Scene request 不变。
- quiescence 超时使该次 Pinch 失败，不能把缩放结果判 PASS。
- 旧结果不写 UI 只是必要条件，不是静默充分条件。
- T3 前 `ACTION_UP/CANCEL` 必须丢弃样本，不得应用 pending zoom；当前 request 未成功时不得恢复播放。
- T3 前 `ACTION_UP/CANCEL` 必须撤销 token；其后迟到 ack 只能完成安全 settle，不能产生 T3。
- T3 后当前身份 `pause=false` 必须撤销 ACTIVE；不得继续有效 zoom 或提交当前 bucket。
- 人工双指在目标 Redroid 上必须单独完成。

---

## 13. 播放恢复静默专项

事件：

```text
R0 = user play request
R1 = thumbnail admission closed
R1A = matching pause acknowledgement(observedPausedState=true)
R2 = matching successful request-level QuiesceResult
R2A = worker/timeline activeMediaOperationCount becomes 0
R2B = pendingOperationCallbackCount becomes 0
R2C = headlessSmbOpenCount becomes 0
R3 = main player resumes
```

必须：

```text
R3 >= R1A
R3 >= R2
R3 >= R2A
R3 >= R2B
R3 >= R2C
new thumbnail side effects after R0 = 0
PLAYING window active thumbnail op = 0
```

测试：

- pause fill 正在 decode；
- pause fill 正在 SMB read；
- queued 多任务；
- cancel exception；
- session release 慢；
- repeated play；
- play 后立即 Seek；
- media replacement；
- timeout。

`R3` 的单一判定来源是架构 `PlayResumeGate`；任何必需条件尚未满足时发生 R3 都是硬失败。

超时必须记录 `TIMEOUT_STILL_ACTIVE` 并保持主播放器未恢复；不得从另一线程并发 destroy
仍在使用的 headless context。owner 完成安全 destroy 后，可记录
`QUIESCED_AFTER_OWNER_DESTROY` 并继续恢复流程。

旧 request/media 的 pause/native/restart ack、错误 owner token、无来源 Boolean 均不能更新当前
Gate。owner 永不返回时进入 `STUCK_QUARANTINED`，Activity 可退出，但不得恢复播放或复用该
context。

---

## 14. Scene Boundary / Swap 专项

目的：发现平均值掩盖的周期 p99 spike。

脚本：

- 固定速度跨越至少 20 次 scene guard/swap；
- 1×、2×、4×；
- 多个 committed zoom；
- cold memory placeholders；
- hot memory thumbnails；
- 快速 Seek 触发 old pending cancel；
- pending record 延迟注入。

记录：

```text
model build p50/p95/p99
record p50/p95/p99
install prep p50/p95/p99
swap duration
scene deadline miss
frame p99 around swap
center-time delta before/after swap
lease count before/after
```

失败：

- 与 swap 周期一致的 30–80ms spike；
- 同步 build；
- 旧 pending 覆盖；
- 中线时间跳变；
- lease 增长不回落。

---

## 15. 目标环境运行矩阵

| ID | 场景 | 媒体/状态 | 操作 | 窗口 | 关键判定 |
|---|---|---|---|---:|---|
| RT-01 | OFF_FIXED 基线 | 本地 1080p | 稳态 | 5 min | 自然 UI/视频基线 |
| RT-02 | Canvas A | 同媒体 | 稳态 | 5 min | A 相对 OFF_FIXED |
| RT-03 | Product OFF | 同媒体 | 稳态 | 5 min | 产品止血行为 |
| RT-04 | Canvas 4K local | 4K HEVC | 稳态 | 30 min | 解码+UI |
| RT-05 | Canvas 4K SMB | 4K HEVC SMB | 稳态 | 30 min | 网络+解码+UI |
| RT-06 | Cold cache | SMB | 直接播放 | 10 min | placeholder，timeline I/O=0 |
| RT-07 | Hot cache | 同媒体 | 稳态 | 10 min | 最佳 Canvas 路径 |
| RT-08 | Pause fill | SMB | pause 10s→play | 20 rounds | resume gate |
| RT-09 | Manual Pinch | 4K SMB Detail | 1×↔4× | 5 min | 真正静默+交互 |
| RT-10 | Seek stress | 4K SMB | 远近 Seek | 30–50 | current-generation sync |
| RT-11 | Speed | local/SMB | 0.5/1/2/4× | 各5 min | clock/guard |
| RT-12 | Scene boundary | A（适用时 B） | 连续跨窗 | 10 min | 周期尖峰 |
| RT-13 | Visibility | 任意 | show/hide | 100 rounds | callback leak |
| RT-14 | Lifecycle | 任意 | 前后台/旋转/换媒体 | 多轮 | release/generation |
| RT-15 | Network fault | SMB | 限速/短断链 | 10 min | 时间线不放大故障 |
| RT-16 | Memory pressure | 4K SMB | 压力 | 10 min | lease/eviction/降级 |
| RT-17 | Long soak | 4K SMB | 播放+Seek+Pinch | 2–4 h | 热/泄漏/漂移 |
| RT-18 | A rollback | 4K SMB | Full→30→Minimal→Off | 多轮 | 播放器不中断 |
| RT-19 | RenderNode B | A 未达标且 B 获批 | 稳态 | 5/30 min | B 相对 OFF/A |
| RT-20 | B boundary | B | 多次 guard/swap | 10 min | record/swap p99 |
| RT-21 | B fallback | B | fault→A | 多轮 | deterministic fallback |
| RT-22 | Final Release | 目标 Redroid | 关键复验 | 30 min+ | 正式包边界 |

非 Redroid 实体 Android 只有在另行批准跨硬件兼容时增加为必需矩阵。

---

## 16. OFF/A/B 实验设计

### 16.1 控制变量

```text
same target Redroid
same host allocation/load
same APK
same media bytes
same time range
same fixed layout
same resolution/refresh
same network
same locale/font/theme
similar thermal state
```

### 16.2 轮换顺序

```text
Run set 1: OFF_FIXED → A → B
Run set 2: B → OFF_FIXED → A
Run set 3: A → B → OFF_FIXED
```

若 B 未启动，则：

```text
Run set 1: OFF_FIXED → A
Run set 2: A → OFF_FIXED
```

### 16.3 样本量

正式稳态候选：

- 每个短场景至少 10 个有效 measured iterations；
- 至少 3 组轮换；
- 30 分钟场景至少 3 个有效 run；
- 2–4 小时 soak 至少 1 个完整 run，发布前推荐 2 个不同启动顺序；
- 无效 run 另计。

统计：

- median；
- p90/p95/p99；
- 最小/最大；
- 95% bootstrap confidence interval（样本允许时）；
- run-to-run distribution；
- 不只报告平均值。

### 16.4 测量窗口

稳态窗口排除：

- app launch；
- decoder init；
- media opening；
- 刚 Seek 的瞬态；
- buffering/reconnect；
- scene warm-up。

Seek、Pinch、scene swap 作为独立测试，不被稳态排除后遗忘。

---

## 17. Canvas A 停止门测试

阶段 6 必须给出一张裁定表：

| Gate | OFF_FIXED | Canvas A | Delta | PASS/FAIL |
|---|---:|---:|---:|---|
| jank | | | | |
| deadline miss | | | | |
| player drop | | | | |
| decoder drop | | | | |
| clock error | | | | |
| side effects | | | | |
| allocation/GC | | | | |
| 4K SMB | | | | |
| Pinch | | | | |
| soak | | | | |

A 全部通过时，测试报告必须明确写：

```text
CANVAS_A_SUFFICIENT
RENDERNODE_B_NOT_REQUIRED
```

不得因为缺少 B 数据把 A 判“未完成”。

---

## 18. RenderNode B 专项（仅条件适用）

### 18.1 Eligibility

真实设备分别验证：

- API 29+ hardware acceleration on；
- software rendering / hardware off；
- attach/detach；
- window recreation；
- display list invalidation；
- record/install fault injection；
- graphics memory pressure；
- B→A fallback。

### 18.2 性能假设

B 要证明的是：

- steady frame record count 不随帧增长；
- transform path 比 A 降低 UI/RenderThread 成本；
- tile record 没有周期 spike；
- 视频掉帧不增加；
- graphics memory 有界。

不得预先宣称：

- GPU 永不重新 raster；
- RenderNode 一定比 Canvas 快；
- API 29+ 一律启用 B。

---

## 19. 生产自动降级测试

正式 renderer benchmark 固定模式；生产降级另测。

### 性能链

```text
FULL → THIRTY_HZ → MINIMAL → PRODUCT_OFF
```

### Fill 链

```text
ENABLED → DISABLED_FOR_MEDIA → DISABLED_FOR_SESSION
```

### Renderer fault

```text
B fault → A
```

注入：

- 短 jank 尖峰；
- 持续 jank；
- player drop；
- scene miss；
- memory pressure；
- record fault；
- stable recovery。

验证：

- 短尖峰不振荡；
- 持续压力按顺序；
- 恢复有滞回；
- 不跳级；
- 不改 MPV；
- renderer/quality 每次转换有原因；
- B→A 是故障回退，不被冒充性能一级。

---

## 20. 失败归因流程

```text
发现 jank/drop
→ 检查 run validity / mode drift
→ 与 OFF_FIXED 比较
→ 检查 player/decoder drop
→ 检查 timeline side-effect counters
→ 检查 Main/RenderThread/GPU/GC
→ 检查 scene build/record/swap
→ 检查 thumbnail worker/SMB/disk
→ 检查 host thermal/load
→ 分类：timeline / player / network / host / inconclusive
```

分类必须是：

```text
TIMELINE_CAUSED
PLAYER_BASELINE
NETWORK_BASELINE
HOST_ENVIRONMENT
MIXED
INCONCLUSIVE
```

证据不足时只能 `INCONCLUSIVE`，不能倾向性判 PASS。

---

## 21. 硬失败规则

以下任一出现，无条件 FAIL：

- PLAYING timeline-origin SMB/disk/decode/screenshot/seek 非零。
- 第一帧有效 Pinch 前 active media operation 非零。
- 第一帧有效 Pinch 前匹配身份的 pause 未确认、headless Native/SMB 未 settled，或 resource-bearing callback 非零。
- `PINCH_ACTIVE` side effect 非零。
- 主播放器在 thumbnail 路径被 Seek。
- 播放恢复发生在 worker quiescence 前。
- Renderer/quality mode drift 仍被当作有效 B 结果。
- Scene swap 中线时间改变。
- old generation 覆盖新媒体/新 zoom。
- active/renderer lease 尚在时 owner reference 被提前释放，或任意 timeline 生产路径手工 recycle Bitmap。
- UI 线程阻塞等待 quiescence。
- `thumbCancel()`、generation、callback 丢弃或同步 stop 返回被冒充 Native settled。
- 单个成功 operation ack 被冒充 request-level quiescence，或 terminal failure 被成功子集覆盖。
- Gate 使用多个时间点的可变字段拼出 true，或过期 `snapshotVersion` 仍提交状态转移。
- 在途 libmpv context 调用存在时并发 `mpv_terminate_destroy()`。
- `MPV_PROVENANCE_MANIFEST` 任一必需字段缺失或绑定关系不可验证时，把 Native lifecycle/quiescence 标成 PASS。
- 旧 request/media/owner 的 pause/native/restart ack 放行当前 Gate。
- browser→timeline handoff 失败后仍启动/复用 headless context。
- 已观察到合同违例被改标 invalid 后排除，或 FAIL/required-metric INVALID 时 runner 仍退出 0。
- applicable required case 被运行时降成 optional，expected set 缺失/重复/未知/陈旧仍聚合 PASS，
  或任意已执行 case FAIL 后 runner 仍退出 0。
- B fault 影响视频 Surface。
- 为通过测试改变 MPV 画质、解码或缓存。
- 5555 被写操作。
- 未授权 5556/SMB/媒体操作。
- 历史或 Debug APK 冒充 Final Release。

---

## 22. 反假通过清单

- [ ] OFF 使用 fixed-layout，而不是只用 GONE。
- [ ] OFF/A/B 使用同一 benchmark APK。
- [ ] 自动降级没有污染正式 renderer 比较。
- [ ] actual renderer 来自真实执行点，首尾/transition/frame-count 可追溯且无逐帧对象持久化。
- [ ] 无效 run 数量被报告。
- [ ] jank 使用百分点。
- [ ] 视频 drop 分母可信；否则标 INCONCLUSIVE。
- [ ] 50ms clock error 没有冒充视觉帧一致性。
- [ ] Seek 250ms 有明确起止事件。
- [ ] stale-result suppression 没有冒充 quiescence。
- [ ] `activeMediaOperationCount` 的统计范围明确，关键 UNKNOWN 已使 run 降级/无效。
- [ ] Native settled 包含 SMB read return、stream close 和 session release，而不是 cancel request。
- [ ] Native/pause/Scrub/callback ack 使用各自唯一 schema 并匹配所有适用 identity。
- [ ] Native ack 使用唯一 schema，origin/gesture/operation owner 均可观察并匹配。
- [ ] resource-bearing callback 在成功 quiescence 前已撤回/消费并释放。
- [ ] 尚未实现的指标输出 structured availability、value=null，没有用 0 冒充。
- [ ] required metric unavailable 与真正合同 FAIL 已分开，runner terminal code 正确。
- [ ] registry/expected-set/run-context identity 已绑定，applicable required case 不能临时降为 optional。
- [ ] OFF/A/B LayoutFingerprint 与目标 composition 无漂移。
- [ ] Redroid 目标证据没有被错误降级为“无效”，也没有把 ADB 冒充人工 Pinch。
- [ ] Benchmark PASS 没有冒充 Final Release。
- [ ] Canvas A 达标时确实停止。
- [ ] B 的收益被实测，不依赖 API 名称推断。

---

## 23. 正式结果包

每个 case 保存：

```text
manifest.json
test-plan.sha256
test-contract-registry.json + SHA-256
expected-required-test-ids.json + SHA-256
run-context-identity.json + SHA-256（不含 provenance envelope/hash）
required-set-reconciliation.json
metrics.json
jankstats summary
macrobenchmark output
perfetto trace
player diagnostic snapshot start/end
operation/quiescence timeline
allocation/GC summary
visual evidence（适用）
logcat/native error summary
APK/Git/Native hashes
MPV_PROVENANCE_MANIFEST
provenance-evidence-envelope.json + SHA-256
mpv-patch-set.json + referenced patch artifacts（或可复算只读 locator）
mpv-build-manifest.json（或可复算只读 locator）
mpv-provenance-machine-verification.json
tool/schema/trace-config/query versions
LayoutFingerprint / Surface composition identity
run validity record
```

禁止把 APK、截图、录屏、trace 等大产物提交到 Git；按项目允许的本地证据目录保存。

---

## 24. 正式验收报告模板

```text
TEST ID:
CASE APPLICABILITY:
REQUIRED FOR GATE:
OPTIONAL REASON CODE:
TEST PLAN SHA-256:
REGISTRY SHA-256:
EXPECTED REQUIRED SET SHA-256:
RUN CONTEXT IDENTITY SHA-256:
REQUIRED SET RECONCILIATION:
DATE:
REPOSITORY:
BRANCH:
GIT SHA:
APK SHA-256:
NATIVE SHA-256:
MPV_PROVENANCE_MANIFEST:
MPV PROVENANCE MACHINE VERIFICATION:
PROVENANCE EVIDENCE ENVELOPE SHA-256:
BUILD VARIANT:
RELEASE ELIGIBLE:
TARGET ENVIRONMENT:
HOST/CONTAINER:
MEDIA SAMPLE ID:
MEDIA VERSION KEY:
SOURCE TYPE:
REQUESTED RENDER MODE:
ACTUAL RENDERER:
QUALITY STATE:
MODE DRIFT:
RUN VALIDITY:
CASE VERDICT ENUM:
RUNNER EXIT CODE:
TOOL / METRIC SCHEMA VERSIONS:
TRACE CONFIG / QUERY HASH:
LAYOUT FINGERPRINT:
SURFACE / COMPOSITION IDENTITY:
OPERATION SETTLED ENVELOPE / PAYLOAD:
REQUEST-LEVEL QUIESCE RESULT / TARGET SET HASH:
GATE SNAPSHOT VERSION / IDENTITY RECONCILIATION:

ENVIRONMENT
- API/Android:
- resolution/refresh:
- locale/font/theme:
- power/thermal start/end:
- host load:
- network:

WINDOW
- warm-up:
- measured duration:
- excluded intervals:

UI
- total frames:
- janky frames/rate:
- deadline miss rate:
- p50/p90/p95/p99:
- OFF_FIXED delta:

VIDEO
- player drop delta:
- decoder drop delta:
- denominator type:
- drop rate / drops per minute:
- OFF_FIXED delta:
- A/V evidence:

CLOCK
- steady model error:
- Seek resync:
- speed resync:
- visual timecode evidence:

SIDE EFFECTS
- PLAYING disk/SMB/decode/screenshot/seek:
- active at pinch request:
- active count scope:
- quiescence request / operation / media / admission / owner identity:
- pause acknowledgement request/source/generation/time:
- headless SMB open count:
- pending operation callback count:
- native settled result:
- per-metric applicability/required/availability/source/confidence/reason/value:
- first zoom active count:
- PINCH_ACTIVE counts:
- play resume before quiescence:

SCENE
- build/record/install p50/p95/p99:
- swap p99:
- deadline miss:
- center-time delta:
- mode/fallback:

MEMORY
- allocation slope:
- timeline-related GC:
- cache bytes:
- lease high-water:
- entry/bitmap ids and owner-release observer:
- renderer lease/display-list release order:
- leak check:

STABILITY
- crash:
- ANR:
- native lifecycle:
- soak:

EVIDENCE LIMITS:
FAILURE REASON CODE:
FINAL CASE VERDICT: PASS | FAIL | INVALID | NOT_RUN | NOT_IMPLEMENTED | INCONCLUSIVE | BLOCKED
```

---

## 25. 最终发布检查清单

### 功能

- [ ] Mini/Detail。
- [ ] pause/play。
- [ ] Seek/Scrub。
- [ ] 倍速。
- [ ] committed zoom。
- [ ] media replacement。
- [ ] 生命周期。

### 架构

- [ ] 两种 OFF。
- [ ] 唯一 Frame Owner。
- [ ] permit/active/quiescence。
- [ ] active count scope / UNKNOWN evidence rule。
- [ ] Native/SMB settled acknowledgement。
- [ ] play resume gate。
- [ ] Pinch request→active gate。
- [ ] MediaInstanceKey / MediaContentVersionKey / rootBindingGeneration。
- [ ] mediaLoadGeneration / version confidence / SESSION_ONLY。
- [ ] ThumbnailLease。
- [ ] 无手工 Bitmap recycle，renderer lease 在停止未来 draw 后释放。
- [ ] Canvas A。
- [ ] A 停止门。
- [ ] B 适用时 eligibility/tile/swap/fallback。

### 性能

- [ ] jank pp delta。
- [ ] deadline miss。
- [ ]可信视频 drop。
- [ ] clock model error。
- [ ] visual timecode。
- [ ] scene swap p99。
- [ ] allocation/GC。
- [ ] OFF composition / actual-renderer drift 均为零。
- [ ] tool/schema/query/provenance manifest 完整。
- [ ] 30min 4K SMB。
- [ ] 2–4h soak。

### 副作用

- [ ] PLAYING disk=0。
- [ ] PLAYING SMB=0。
- [ ] PLAYING decode=0。
- [ ] PLAYING screenshot=0。
- [ ] PLAYING timeline seek=0。
- [ ] first effective Pinch 前 active=0。
- [ ] PINCH_ACTIVE 全部=0。
- [ ] play resume 前 active=0。

### 证据

- [ ] benchmark variant 当前 SHA/APK。
- [ ] Final Release 当前 SHA/APK/Native。
- [ ] 目标 Redroid。
- [ ] 人工双指。
- [ ] 未操作 5555。
- [ ] 未改 SMB 配置或用户媒体。
- [ ] 没有 Host/ADB/Debug/历史证据冒充更高等级。

只有全部适用项通过，才可以升级默认路径或关闭对应 Issue。

文档状态：`TEST PLAN V2 STATUS: REVISION CANDIDATE — NOT FROZEN`
