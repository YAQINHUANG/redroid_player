# 播放中实时渲染时间线低干扰开发计划 V2

**修订历史:**

- V1–V2 (2026-08-21—2026-08-24): 形成对抗性审核后的实施候选，并按完整媒体操作生命周期修订 TL-PERF-02、唯一帧 owner、媒体身份/租约和测量证据边界。
- V3 (2026-08-24): 根据三路独立复审补齐逐切片授权 Gate、请求/owner 身份、可执行测试 seam、Canvas 公共 Scene 合同和证据 schema。
- V4 (2026-08-24): 收敛第四轮合同，统一 PinchActivationGate、operation owner、mpv provenance 与必需测试终态。
- V5 (2026-08-24): 增加 PlayResumeGate、PinchInteractionToken、完整 Native ack、provenance 工件复算和 registry 防降级规则。
- V6 (2026-08-24): 增加 request-level QuiesceResult、原子 GateSnapshot、RFC 8785 provenance 与外部 evidence envelope。
- V7 (2026-08-24): 将 provenance evidence envelope/hash 对贯穿 Freeze、Native sub-slice、停止条件和 DoD。
- V8 (2026-08-24): 记录阶段 0B 实际 libmpv provenance 候选证据与独立复核缺口，并将候选实施基线更新到治理提交后的真实 HEAD。
- V9 (2026-08-25): 纳入 Stage 0C 最终重放闭环，分离 provenance、静态 API 适用性、实现状态与运行证据，修正 Local PASS 的前置语义。
- V10 (2026-08-25): 根据项目内独立复审统一 packaged libmpv API 适用性为 `INCONCLUSIVE`，将静态 Freeze 与实现/运行时状态分离，并补齐 zero-target 与历史 APK 身份规则。
- V11 (2026-08-25): 重新锁定当前 `main@13f7c55`；确认新增提交仅为治理流程变更、未触及时间线架构源码，并要求后续独立复审使用当前基线和角色对应的 Project。

> **文档状态：** 对抗性审核修订后的实施候选，须先完成 Local 可实施性审核与架构 Freeze
> **适用项目：** `YAQINHUANG/redroid_player`
> **配套文档：** `timeline-realtime-rendering-architecture-v2.md`、`timeline-realtime-rendering-test-plan-v2.md`
> **本次审查基线快照：** `main@13f7c556739becbfb3a6d7e44aaee33a47473520`
> **当前阶段声明：** 本计划是新的时间线性能阶段候选，不改变项目进度事实源中已经记录的当前阶段；阶段存在于文档中不等于用户已经批准实施。
> **执行模式：** 默认审核后提交；每个获批切片完整执行基线、计划、独立计划审核、TDD、测试、独立代码审核、整改、验收，再按用户授权决定 Git。
> **路线标识与当前权限：** `TL-REALTIME-RENDER-V2`；当前为 `STAGE 0 ONLY / NO IMPLEMENTATION AUTHORIZATION`，不得与历史“V2 Closed”混同。

---

## 1. 目标与产品路线

本计划按“先证明、再优化、满足即停止”的路线推进：

```text
测量底座
→ 媒体副作用硬隔离
→ 唯一帧循环与时间锚点
→ 缩略图身份/租约
→ Canvas A
→ 目标环境裁定
├─ A 达标：停止，B 不做
└─ A 未达标且 trace 指向重复静态绘制：RenderNode B
```

最终产品目标：

- API 23–28 使用稳定 Canvas A。
- API 29+ 默认也先使用 A；只有 B 通过单独 Freeze 和目标环境验证后才升级。
- PLAYING、播放恢复完成后和有效 Pinch 期间，时间线来源磁盘、SMB、decode、screenshot、seek 均为零。
- 时间线不能改变 MPV 视频输出、解码、硬解、demux、cache 或 Surface。
- 所有结论绑定真实 Git SHA、APK SHA-256、目标环境、媒体样本和测试模式。

---

## 2. 治理与安全前提

### 2.1 三级风险 Gate

产品代码实施前必须具备：

1. V2 架构/计划/测试独立对抗复审 PASS。
2. Local 可实施性审核 PASS。
3. 用户明确批准新的时间线性能阶段或指定切片。
4. 对应根因已独立 Freeze。
5. 对应 Issue 已 Open 且 scope 已 Frozen。
6. 用户明确批准当前单一 slice。
7. 当前 Git 基线与 Freeze 一致。

缺少任一项时只允许：

- 只读代码映射；
- Gradle/SDK 可实施性检查；
- 测试设计和文档修订；
- 不修改产品代码、设备、SMB 或 GitHub Issue 状态。

### 2.2 每个切片的真实基线

每一切片开始时重新记录：

```text
repository
target branch
HEAD
origin HEAD
working tree
audit time
approved issue/scope
```

规则：

- 预期 SHA 不是 reset 目标。
- HEAD 变化时重新读取 `AGENTS.md`、工程流程、项目进度事实源、项目覆盖层和直接相关代码。
- 存在重叠 WIP 时不得覆盖；先分类所有本地改动。
- 新三级风险、冻结冲突或必需外部条件缺失时停止。

### 2.3 设备与数据边界

- `192.168.192.159:5555` 永久只读，本计划任何写操作都禁止。
- 5556 只有用户对当前切片明确授权后才能安装、启动、测试或采集。
- 不清应用数据，不改现有 SMB 配置，不写、移动、覆盖或删除用户媒体。
- 测试写入只允许在经确认的隔离目录；本时间线任务原则上以只读媒体为主。
- 任何日志、Issue、trace 标签、导出 JSON 不得包含密码、用户名、真实根路径或可逆媒体路径。
- 第三方独立仓未经授权不得修改。

---

## 3. 全局实施约束

### 3.1 禁止修改

- MPV video output、decoder、hardware decode、demux、cache、视频 Surface。
- 以主播放器 Seek/截图生成缩略图。
- Native SMB 路径、锁、凭证和错误码；唯一例外是 TL-PERF-02 经独立三级 Freeze 后，可对本仓第一方 headless/JNI/stream 适配增加仅限 timeline origin 的 cancel/settled 证明。TL-PERF-01 严禁触碰 Native/SMB。
- `github/mpv`、`github/libsmb2`、`github/mpvKt` 等第三方独立仓。
- 与本阶段无关的文件浏览、删除、压缩、TXT、播放列表等功能。

### 3.2 共享核心写入

- `TimelineController.kt`、`TimelineStripView.kt`、`MpvCommandGate.kt`、缩略图 worker 和共享 Native 核心不能由多个写 Agent 并行修改。
- 每个切片在开始时确定唯一写 owner。
- 独立 reviewer 只读，不与开发者共享未说明的修改。

### 3.3 TDD 模板

每个任务执行：

```text
写一个确定性 RED 测试
→ 运行并记录准确失败原因
→ 最小实现
→ GREEN 定向测试
→ 相关全量回归
→ 独立代码审核
→ 整改与重测
→ 文档同步
→ 本地验收
```

不允许：

- 先做大规模重构再补测试；
- 把时间/线程相关测试写成随机 sleep；
- 用 source-string 测试代替真实行为；
- 降低断言或扩大超时掩盖竞态。

---

## 4. Issue 与实施切片拆分

本项目应使用父级路线任务加多个独立整改 Issue。推荐拆分如下：

| Issue | 根因与边界 | 主要阶段 |
|---|---|---|
| TL-PERF-01 | 固定布局 OFF、指标、trace、benchmark 基础 | 1 |
| TL-PERF-02 | OperationOrigin、permit、active operation、headless Native/SMB settled、播放恢复与 Pinch 真正静默；独立三级风险 | 2 |
| TL-PERF-03 | 唯一 Frame Owner、TimelineClock、生命周期 | 3 |
| TL-PERF-04 | MediaInstance/ContentVersionKey、ThumbnailLease、cache ownership、repository | 4 |
| TL-PERF-05 | Canvas A SceneModel、公共 SceneWindow/active-pending swap、静态/动态分层、零分配 | 5 |
| TL-PERF-06 | Canvas A 目标环境验收与 B 启动裁定 | 6 |
| TL-PERF-07 | RenderNode B 启用门禁、分块 renderer | 7，条件式 |
| TL-PERF-08 | RenderNode B 专项 tile record/install 与动态 guard 标定 | 8，条件式 |
| TL-PERF-09 | 性能降级、暂停 fill 降级、renderer 故障回退 | 9 |
| TL-PERF-10 | Benchmark/Release 最终证据与默认路径升级 | 10 |

不同 Issue 不得用一个测试结果批量关闭。每个 Issue 单独走正式问题流程。表中的阶段顺序只表示
技术依赖，不授予任何切片权限。

---

## 5. 阶段总览与强制依赖

| 阶段 | 名称 | 默认产品行为 | 技术路线条件（不代表授权） |
|---|---|---|---|
| 0 | 治理、真实基线、Local 可实施性 | 无变化 | 否 |
| 1 | 测量基础 + 最小 OperationOrigin | 当前 Canvas | 否 |
| 2 | 媒体任务准入与真正 quiescence | 视觉不变 | 否 |
| 3 | TimelineClock 与唯一 Frame Owner | 视觉不变 | 否 |
| 4 | Thumbnail identity、lease、repository | 视觉不变 | 否 |
| 5 | Canvas A SceneModel 与热路径清理 | Canvas A | 否 |
| 6 | Canvas A 目标环境裁定 | A | 否 |
| 7 | RenderNode B 分块 renderer | 默认仍 A | **A 未达标才允许** |
| 8 | B 专项 tile record/install 与动态 guard | B QA/灰度 | **阶段 7 通过后** |
| 9 | 降级与回退 | A 或 B 灰度 | 否/按实际主路 |
| 10 | 最终 Benchmark/Release 验收 | Gate 后升级 | 否 |

**阶段 6 是产品停止门。**

阶段 1–10 的每个入口都必须重新满足：

```text
ADVERSARIAL_PASS
+ CURRENT_LOCAL_PASS
+ ROOT_CAUSE_FREEZE
+ ISSUE_OPEN_SCOPE_FROZEN
+ USER_SLICE_AUTH
+ BASELINE_RELOCK
```

任一不成立时停止，不得把上一阶段通过或父路线存在解释为下一阶段授权。

---

## 阶段 0：治理、真实基线与 Local 可实施性

### 0.1 目标

在修改代码前确认真实调用链、现有能力、SDK/Gradle 兼容性和取消上限，形成可 Freeze 的最终设计。

### 0.2 必读与映射

至少核验：

```text
AGENTS.md
docs/AI-ENGINEERING-WORKFLOW.md
docs/PROJECT-PROGRESS.md
docs/PROJECT-AGENT-OVERLAY.md

github/mpv-android/app/src/main/java/is/xyz/mpv/MPVActivity.kt
github/mpv-android/app/src/main/java/is/xyz/mpv/timeline/TimelineController.kt
github/mpv-android/app/src/main/java/is/xyz/mpv/timeline/TimelineStripView.kt
github/mpv-android/app/src/main/java/is/xyz/mpv/timeline/TimelineUiFrameCoalescer.kt
github/mpv-android/app/src/main/java/is/xyz/mpv/timeline/TimelinePlaybackSync.kt
github/mpv-android/app/src/main/java/is/xyz/mpv/timeline/TimelineCoordinateModel.kt
github/mpv-android/app/src/main/java/is/xyz/mpv/timeline/TimelineZoomFrameCoordinator.kt
github/mpv-android/app/src/main/java/is/xyz/mpv/timeline/TimelineProvisionalFrameIndex.kt
github/mpv-android/app/src/main/java/is/xyz/mpv/timeline/FilmstripThumbnailWorker.kt
github/mpv-android/app/src/main/java/is/xyz/mpv/timeline/MpvCommandGate.kt
github/mpv-android/app/src/main/java/is/xyz/mpv/timeline/TimelineSeekCoordinator.kt
github/mpv-android/app/src/main/java/is/xyz/mpv/timeline/ThumbnailMemoryCache.kt
github/mpv-android/app/src/main/java/is/xyz/mpv/timeline/ThumbnailDiskCache.kt
github/mpv-android/app/src/main/java/is/xyz/mpv/timeline/TimelineThumbnailKeys.kt
现有 timeline tests、diagnostics 和构建文件
```

输出真实职责图：

- 位置锚点；
- pause/buffer/seek/speed/media generation；
- 唯一 frame callback 路径；
- View/Controller 是否有双循环；
- onDraw 静态/动态工作；
- disk/SMB/decode/screenshot/seek 路径；
- Pinch request、quiescence、active、commit；
- pause fill 与 play resume；
- cache Bitmap ownership；
- release 和 lifecycle。

### 0.3 Local 可实施性问题

#### RenderNode

确认：

- API 29 分派和 API <29 类加载边界；
- 硬件加速检查；
- `hasDisplayList`、record、draw、translation、detach/attach；
- 当前 View 架构下 owning thread；
- 水平 tile 可实现方式；
- record/install failure 的 Canvas fallback；
- graphics memory 观测方式。

#### Frame Owner

确认当前：

- `TimelineUiFrameCoalescer`；
- `postOnAnimation`；
- Controller 与 View callback；
- hidden/detach/release 路径。

输出唯一 owner 方案，禁止平行 Choreographer。

#### Quiescence

分别验证：

```text
queued
command gate admitted
issued seek
in-flight disk read
in-flight SMB read
in-flight decode
callback pending
session release
```

明确哪些可取消、哪些只能等待、最大等待在哪里、是否可在不阻塞 UI 的情况下证明 active count 归零。
Local 审核还必须确认：

- `activeMediaOperationCount` 只统计时间线准入域的离散副作用，不把主播放器持续解码计入，也不把 `UNKNOWN` 静默映射为其他来源；
- pause、Scrub、Native/SMB、callback 与最终 result 能否由同一 request/operation/media/owner identity 贯穿；
- resource-bearing callback 是否可撤回或消费并释放，`pendingOperationCallbackCount` 能否真正归零；
- `smb_stream` 的 `cancel_fn`、socket shutdown、read 返回和 `close_fn` 能否组成 headless stream 的保守 settled 边界；
- browser 与 timeline 共用 headless handle 时能否完成显式 owner-token 独占 handoff；
- `thumbCancel()` 和 `thumbLoadFile("")` 当前没有完成 acknowledgement，后续需要的最小第一方 JNI 适配；
- libmpv 禁止同一 context 的 API 与 `mpv_terminate_destroy()` 并发，超时不能靠跨线程强拆伪造 quiescence；
- owner 线程何时可以安全 destroy，以及 `TIMEOUT_STILL_ACTIVE` 如何保持 fail-closed。
- 默认 mpv 下载脚本仍未 pin commit/tag，不能作为未来构建的来源合同；但 Stage 0C final run
  `20260824T124100Z` 已为当前实际打包 D06 binary 生成并独立复核
  `MPV_PROVENANCE_MANIFEST`、外部 `provenance-evidence-envelope.json`、对象摘要、operand map、
  resolved link trace、replay log 和 `runContextIdentitySha256 + provenanceEvidenceEnvelopeSha256`。
  该 run 的 source→binary 为 `RECOVERED_HISTORICAL_BUILD_REPLAY: PROVEN`，binary→APK 为 `PROVEN`；
  普通 current-prefix rebuild 仍为 `NON_IDENTICAL`。所有 provenance case、APK 和最终报告必须继续
  绑定同一 hash 对，缺失、漂移、重复、字段互换或跨 case 混用统一以
  `INVALID_NATIVE_API_PROVENANCE` 非零终止。
- provenance 闭环不等于第一方 settled seam 已实现或运行时已通过。单独记录：
  `PACKAGED_LIBMPV_STATIC_CONTRACT_APPLICABILITY: INCONCLUSIVE`、
  `FIRST_PARTY_SETTLED_SEAM_IMPLEMENTATION: NOT_IMPLEMENTED`、`RUNTIME_SETTLED_BEHAVIOR: NOT_RUN`；
  阶段 1 不得把任一项升级为 PASS。静态 Architecture Freeze 只冻结已经通过复审的合同、API
  适用性和证据身份，不要求实现/运行时先伪造成功；实现与运行时证据必须由后续冻结 Issue 取得。
- 历史 Candidate APK 不得冒充当前 HEAD 构建；run identity 至少记录
  `evidenceAuditGitHead`、`apkBuildGitHead`、`apkSourceTreeIdentity`、`apkRole` 和
  `currentHeadApkBindingStatus`。字段缺失时保持 `INCONCLUSIVE`。

#### Benchmark

确认：

- 当前 AGP/Gradle/Kotlin/AndroidX；
- benchmark module；
- `initWith release` 或等价 release-like variant；
- non-debuggable、profileable、专用模式控制；
- JankStats/FrameTimingMetric 在目标 API 的可用性；
- Final Release 与 benchmark APK 的证据关系。
- Macrobenchmark/runner、JankStats、Tracing、Perfetto/trace_processor 的精确版本、metric schema、trace config/query hash；未锁定前标记 `BENCHMARK_TOOLCHAIN_VERSION: UNRESOLVED`。

### 0.4 出口

必须输出：

```text
LOCAL FEASIBILITY REVIEW: PASS / CHANGES REQUIRED / BLOCKED
```

只有当前四件套精确新哈希的 Local PASS、V2 独立复审 PASS、整体 Architecture Freeze、
TL-PERF-01 Issue Open/scope Frozen、用户当前 slice 授权和基线重锁全部成立，才允许阶段 1。

---

## 阶段 1：测量基础与最小 OperationOrigin

### 1.1 目标

不改变当前时间线视觉和媒体行为，建立因果干净的 OFF/Canvas 基线、低开销计数、trace、结果身份和最小来源分类。

### 1.2 允许修改

候选新增：

```text
TimelineRenderMode.kt
TimelineOperationOrigin.kt
TimelineMetrics.kt
TimelineMetricSnapshot.kt
TimelineTrace.kt
TimelineBenchmarkConfig.kt
benchmark module / benchmark variant 最小配置
```

候选修改：

```text
TimelineController.kt
TimelineStripView.kt
现有 diagnostics adapter
app/build.gradle / settings.gradle（只做最小接入）
```

### 1.3 任务

#### 任务 1：Requested mode 与 actual renderer 骨架

实现：

```text
RENDER_OFF_FIXED_LAYOUT
PRODUCT_OFF_GONE
CANVAS_A（本阶段等价当前 Canvas）
RENDERNODE_B（requested；本阶段 actual=`RENDERNODE_B_UNAVAILABLE` 后确定性回 Canvas）
```

要求：

- 默认行为仍是当前 Canvas。
- `RENDER_OFF_FIXED_LAYOUT` 保持尺寸、层级、MPV View/Surface 几何和 composition，但不绘制、不挂持续 frame callback。
- `PRODUCT_OFF_GONE` 真正隐藏。
- RenderNode 未实现时明确 unavailable，确定性回 Canvas，不能半初始化。
- 普通用户设置页不新增入口；只用于 QA/Benchmark/internal。
- OFF/A/B 在同一 APK 输出 `LayoutFingerprint`；任一 View tree、Surface bounds/crop/z-order/
  visible-area 或目标环境 composition 差异使对照组 `INVALID_OFF_COMPOSITION_DRIFT`。
- `actualRenderer` 只能由真实 OFF/Canvas/draw-install 路径写入
  `rendererGeneration + implementationId + frameId`，不能回显 requested mode。

#### 任务 2：最小 OperationOrigin

第一阶段只定义足以计数的来源：

```text
PLAYER
USER_SCRUB
TIMELINE_RENDER
TIMELINE_THUMBNAIL
DIAGNOSTICS
UNKNOWN
```

本阶段不改变准入逻辑，只保证后续计数有稳定来源。

#### 任务 3：低开销 Metrics

至少聚合：

```text
frame count / duration histogram
scene build/record/install/swap count/duration
actual renderer / quality state
thumbnail memory hit/miss
disk read count/bytes
decode count
screenshot count
seek count
SMB open/read/bytes
active media operation count
violation count
clock anchor/error sample
mode drift count
metric availability / evidence confidence
```

要求：

- 固定容量或 primitive counters；
- 不逐帧 Map/List/String；
- start/stop/reset/snapshot 明确；
- 导出时使用本轮随机盐化路径哈希；
- 测量窗口结束后一次性写文件。
- 每项指标固定为 `{applicable, requiredForCase, available, source, confidence,
  unavailableReason, value}`。`available=false` 时 `value=null/absent`，禁止数值 0。
- 阶段 1 尚未实现 active tracker、Scene 或 RenderNode；对应字段输出
  `applicable=false` 或 `available=false / NOT_IMPLEMENTED`，由 case registry 决定是否必需。
- 正式结果存在关键 `UNKNOWN` origin 时标记 `EVIDENCE_DEGRADED_UNKNOWN_ORIGIN`，不得标记 complete。
- 已观察到 active 非零、提前 resume、side effect 或 owner/lease 违例必须 `FAIL_*`，不得改成
  invalid 后从统计中排除；`FAIL_*` 必须来自测试合同冻结的 `FailureReasonCode`，自由文本只作详情。
- Gate 的 required case 只有 `PASS` 才能贡献聚合退出码 0；`FAIL`、`INVALID`、`NOT_RUN`、
  `NOT_IMPLEMENTED`、`INCONCLUSIVE`、`BLOCKED` 均使 runner 非零退出并保留结果。

#### 任务 4：Trace

建立受控 trace 名称：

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
Timeline::Quiescence
Timeline::NativeSettled
```

尚未实现的路径不得发 trace event；其 event count 可以为零，但对应 metric 必须
`available=false/NOT_IMPLEMENTED,value=null`，不得把零事件冒充“已经测量且未发生”。

#### 任务 5：四类测试产物与 Benchmark 骨架

必须先冻结并在 manifest 区分：

```text
TIMELINE_QA_SEAM             debuggable；只用于故障注入
TIMELINE_BENCHMARK           release-like、non-debuggable、profileable
TIMELINE_CANDIDATE           无 QA seam；候选功能/证据
TIMELINE_FINAL_RELEASE_CHECK 正式 Release 边界复验
```

- OFF 与当前 Canvas 在同一 benchmark APK 内切换。
- 与 release 优化尽量一致。
- non-debuggable/profileable。
- 绑定 Git SHA、APK SHA-256、device、sample ID。
- 不把 benchmark APK 冒充最终正式 Release。
- 候选 module 名为 `:timelineBenchmark`；创建后必须用 `gradlew tasks` 记录实际 compile/run task，
  在此之前统一标记 `BENCHMARK FOUNDATION: NOT_IMPLEMENTED`，不得虚构任务或声称可执行闭环。
- TL-PERF-01 Freeze 时锁定 Macrobenchmark、runner、JankStats、Tracing、Perfetto/
  trace_processor 版本，以及 metric schema、trace config/query hash；不顺手升级 AGP/Gradle/Kotlin。

### 1.4 RED 测试

至少：

- `RENDER_OFF_FIXED_LAYOUT` 不调度持续 frame。
- fixed-layout OFF 与 Canvas 的 `LayoutFingerprint`、Surface 几何和授权环境 composition 一致。
- `PRODUCT_OFF_GONE` 真正隐藏。
- RenderNode unavailable 不进入半初始化。
- metrics 并发 start/stop/reset/snapshot 正确。
- listener 不逐帧持久化。
- 导出不含原始 SMB 路径、用户名、密码和媒体名。
- mode drift 能使 run 无效。
- Git/APK/device/sample identity 缺失时结果不可标记 complete。
- 不适用与不可用字段遵守 structured availability；必需字段不可用使 runner 非零。
- actual renderer 来源于真实执行点，非脚本 transition/requested mismatch/sample loss 使 run 无效。

### 1.5 验证

- 定向 JVM/Robolectric。
- app 全量 JVM。
- QA/Debug 构建。
- benchmark module compile（module 未建立时明确 `NOT_IMPLEMENTED`，不写成 PASS）。
- lint/静态检查。
- `git diff --check`。
- 测试后工作区核对。

### 1.6 出口

- 同一 APK 可产生 `RENDER_OFF_FIXED_LAYOUT` 与当前 Canvas 的结构化结果。
- Metrics 自身没有可观测持续污染。
- 没有行为变化。
- 尚未实现的 quiescence/Scene/RenderNode 指标明确不可用，没有伪造零事件。
- 时间线 QA/Benchmark/Candidate/Final ReleaseCheck 的身份与 seam 边界明确；只有实际创建并
  验证的任务可标 complete。
- 没有宣称 RenderNode、真机、SMB 或 Release PASS。

回滚：关闭 metrics/benchmark 接入，保持当前 Canvas。

---

## 阶段 2：媒体任务准入与真正 Quiescence

### 2.1 目标

把 PLAYING、播放恢复和 Pinch 的零副作用从调用者约定提升为统一 permit 和 active-operation 合同。

### 2.2 候选新增

```text
TimelineMediaOperation.kt
TimelineMediaAdmission.kt
TimelineOperationPermit.kt
TimelineQuiescenceTracker.kt
TimelineQuiescenceResult.kt
TimelineInteractionGate.kt
TimelineNativeSettledAck.kt
```

候选修改：

```text
FilmstripThumbnailWorker.kt
MpvCommandGate.kt
TimelineController.kt
TimelineStripView.kt（仅输入门与 ack 前禁止应用 zoom；唯一 frame owner 仍在阶段 3）
CurrentFrameThumbnailSource.kt / headless source adapter
MpvHeadlessFilmstripFrameSource.kt
MPVLib.kt
browser headless owner/acquire-release 调用方
app/src/main/jni/thumbnail_headless.cpp
app/src/main/jni/smb_stream.cpp / smb_stream.h（仅 headless origin settle 适配）
相关 tests
```

本阶段不得修改第三方 mpv/libsmb2 仓、主播放器参数、SMB 凭证/根配置、用户媒体或主播放
Surface。`smb_stream.cpp` 是共享 Native 核心，必须作为 TL-PERF-02 内单独批准的唯一写
sub-slice 执行，并先完成 Host RED 测试。该 sub-slice 冻结前还必须补齐实际打包
`MPV_PROVENANCE_MANIFEST`、外部 `provenance-evidence-envelope.json` 及一致的
`runContextIdentitySha256 + provenanceEvidenceEnvelopeSha256`；不能用未 pin 的上游默认分支
替代当前二进制来源，任一缺失、漂移或跨 case 混用必须以
`INVALID_NATIVE_API_PROVENANCE` 非零终止。

### 2.3 任务

#### 任务 1：Permit

所有 timeline-origin side effect 在真正执行前获得 permit：

```text
disk read
SMB open/read
decode
screenshot
seek
```

Permit 必须携带：

```text
origin
operation type
quiescenceRequestId
activeOperationId
mediaGeneration
gestureEpoch
admissionGeneration
operationOwnerIdentity
```

`operationOwnerIdentity` 只能取架构冻结的 tagged variant：`MAIN_PLAYER`、
`HEADLESS(token)`、`REPOSITORY(ownerId)`、`NOT_APPLICABLE`。`USER_SCRUB` 使用
`MAIN_PLAYER`；只有实际 headless operation 使用 `HEADLESS(token)`；origin/owner 不匹配必须
返回 `FAIL_OWNER_IDENTITY`，不得伪造 headless token。

准入关闭后，queued 任务即使已创建也不能真正执行。

- queued/admitted 不增加 active count。
- 最终 generation/epoch/admission 校验和 `permit.enter()` 必须位于同一串行边界。
- `enter()` 成功后返回唯一 `ActiveMediaOperation`；只有它的 owner 可以完成 settled 和 close。
- `UNKNOWN` 不能自动转成 PLAYER/TIMELINE；关键 UNKNOWN 使正式证据降级。

#### 任务 2：Active operation tracker

- permit 进入 side-effect 临界区时 `active++`。
- 只有 side effect、Native read/decode/command、stream close 和 session release 全部到达
  settled 后才 `active--`；Kotlin `finally` 不得早于 Native 完成点。
- 操作类型分别计数。
- 不持有全局锁执行 I/O/decode。
- 计数归零时触发 quiescence callback。
- tracker 范围不包含主播放器持续解码；主播放器暂停完成使用独立
  `PauseAcknowledgement(requestId, mediaGeneration, observedState, source, monotonicTime)`。
- 只有身份、来源、时间均匹配且 `observedState == true` 的 pause ack 才有效；当前身份的
  `observedState == false` 只能使 pending true ack 失效，不能成为成功 ack。
- resource-bearing UI callback 从 post 到撤回/消费并释放 Bitmap/lease/permit 期间计入
  `pendingOperationCallbackCount`；该计数未归零不能 quiesced。
- `ActiveMediaOperation.close()` 只能由匹配 identity 的 settled acknowledgement 调用一次；
  普通 Kotlin `finally` 只可转入 settling，不能提前 close。

#### 任务 3：Native/SMB settled acknowledgement

以当前 headless 调用链为基础建立保守完成点：

```text
cancel request
→ nassmb cancel_fn / socket shutdown
→ smb2_pread returns
→ thumbSeekAndGrab/decode returns to owner
→ nassmb close_fn finishes
→ checked headless stop/release
→ NativeSettledAcknowledgement
```

- Native registration、stream cookie、counter 和 ack 携带 `HEADLESS(HeadlessOwnerToken) + origin`；只为
  当前 timeline owner 维护 open/read/close 计数，不混入主播放器或 browser owner。
- browser→timeline 必须完成显式独占 handoff；旧 owner 超时/失败时 timeline 禁用 headless
  fill 并使用 placeholder，不得忽略 Boolean 或复用旧 context。
- `thumbCancel()` 仍只表示 request；必须新增显式、可测试的 settled result。
- 当前 `thumbLoadFile("")` 忽略 stop 错误，实施时必须返回并验证真实结果。
- 不允许在 decode/command 尚在使用同一 context 时并发调用
  `mpv_terminate_destroy()`。
- 超时返回 `TIMEOUT_STILL_ACTIVE` 并保持 admission 关闭；decode 返回后由 owner 线程安全
  destroy，可转换为 `QUIESCED_AFTER_OWNER_DESTROY`。
- 成功码只允许 `QUIESCED`、`ALREADY_QUIESCED`、
  `QUIESCED_AFTER_OWNER_DESTROY`；`STALE_REQUEST`、`TIMEOUT_STILL_ACTIVE`、
  `RELEASE_FAILED`、`STUCK_QUARANTINED` 均不得放行。
- 所有 operation 先写架构唯一 `OperationSettledAcknowledgementEnvelope`；Native payload 使用
  `NativeSettledAcknowledgement`，完整携带
  request/operation/origin/media/admission/gesture/operation-owner identity、read-enter/
  read-return/close-complete/session-release-result/owner-destroy/operation-terminal/
  settle-result/time；本地源把 SMB
  阶段记为 `NOT_APPLICABLE`，但仍需证明 local read/decode/file-close settle。
- admission 关闭的同一串行边界冻结已 enter 的 `targetOperationIds`；Native、Scrub、本地 I/O 和
  Repository operation 每个目标恰有一个公共 terminal
  ack 后，按架构唯一 request-level `QuiesceResult` 归约。Gate 只读取该结果，不读取单个成功 ack。
- terminal failure 对 request 粘性且压过成功子集；zero-target 以规范空 target set 直接产生不含
  伪 operation identity 的 `ALREADY_QUIESCED`，其前提是本请求没有适用 session/owner。若存在
  适用 session，则必须先取得 session release 成功 acknowledgement。missing/duplicate/non-target/
  stale ack 均不能完成归约。
- headless owner 状态为 `ACTIVE→CANCEL_REQUESTED→SETTLING→DESTROY_PENDING→SETTLED |
  STUCK_QUARANTINED`；后者允许 Activity 退出但禁止 context 复用和成功报告。
- `USER_SCRUB` 单独绑定 request identity、seek reply/`PLAYBACK_RESTART`、timeout/quarantine
  和 active close；命令返回不等于 settled。

#### 任务 4：播放恢复 Gate

实现：

```text
PLAY_RESUME_REQUESTED
→ close thumbnail admission
→ cancel worker
→ PlayResumeGate
→ resume main player
```

`PlayResumeGate` 直接引用架构唯一谓词：当前未取消的 resume request、matching true pause ack、
matching successful request-level `QuiesceResult`、active==0、pending callback==0、headless SMB open==0，且所有
适用身份一致；当前播放器仍 PAUSED、准入已关闭、queue==0 且 queued item 不能进入副作用边界。不得在计划、
实现或测试中复制较弱子集。

超时：

- 禁用当前媒体后续 fill；
- 保持 `TIMEOUT_STILL_ACTIVE` 并继续异步 settle；
- 只在 owner 完成 session release/destroy 后恢复；
- 不在未静默时直接进入 PLAYING；
- 记录 Required failure。
- owner 永不返回则进入 `STUCK_QUARANTINED`；Activity 可退出，但不恢复播放、不复用 context。

#### 任务 5：Pinch Gate

实现：

```text
pointer 2 accepted
→ create current PinchInteractionToken with pre-gesture resume policy / PINCH_REQUESTED
→ close admission / invalidate epoch / request player pause
→ QUIESCING
→ cache raw touch samples only
→ PinchActivationGate
→ first effective zoom frame
→ PINCH_ACTIVE
```

`PinchActivationGate` 直接引用架构唯一谓词：matching true pause ack、matching successful
request-level `QuiesceResult`、active==0、pending callback==0、headless SMB open==0，且所有适用的
request/operation/media/admission/gesture/owner identity 一致；同时必须处于 `QUIESCING`，当前
`PinchInteractionToken` 未取消、双指会话仍有效、播放器仍 PAUSED、准入关闭且 queued item
为零且不能进入副作用边界。不得在计划或实现中复制较弱子集。

有效 Zoom 前不得修改正式 model/zoom bucket、执行 `applyPendingZoomFrame()`、Scene build/record、
Seek、decode、disk、SMB 或 screenshot。手势若在 ack/settle 前结束或 timeout，丢弃样本并恢复
手势前基线，不可逆撤销 interaction token；quiescence request 继续 settle，但迟到 ack 不得进入
ACTIVE。token 为 `RESUME_AFTER_SETTLE` 时才创建同身份 resume request 并经 `PlayResumeGate`
恢复一次，`STAY_PAUSED` 不恢复。`PINCH_ACTIVE` 后当前身份 `pause=false` 必须撤销 token、停止
有效 zoom/commit 并回到 `QUIESCING`；安全回收归零后转 `IDLE`，不重复 resume，也不开放
PLAYING 的 timeline 媒体工作。

两个 Gate 只能对同一串行 owner 在一个线性化点生成的不可变 `TimelineGateSnapshot` 做纯函数
计算；提交状态转移时比较同一 `snapshotVersion`，变化则重新取样。禁止分别读取 pause、admission、
queue、quiesce result、token 或 counter 后拼接结果。

#### 任务 6：取消语义

对每种 source 明确：

- queued cancel；
- cooperative cancel point；
- session release；
- callback stale suppression；
- true quiescence。
- resource-bearing callback 撤回/消费；
- browser/timeline owner handoff；
- `STUCK_QUARANTINED` 隔离。

不能取消的操作必须在 Local feasibility 中被识别；若其最大时长不可控，阶段 BLOCKED，不能用超时放行。

### 2.4 RED 测试

- 准入关闭后 queued decode 不执行。
- operation 进入与退出 active 计数正确。
- exception/cancel 只在真实 settled 后 close，不泄漏也不提前减少 active count。
- play resume 在 quiescence 前不调用 `setPaused(false)` 或等价恢复入口。
- 第二指请求后无新增 side effect。
- 第一帧有效 zoom 前 active count 为零。
- quiescence 超时不进入 `PINCH_ACTIVE`。
- stale callback 不提交 UI，但单独验证 active operation 真正结束。
- callback 已 post 未消费时不得 quiesced；撤回/消费并释放资源后才成功。
- cancel/release/media replacement 并发幂等。
- queued cancel 不产生 active++/active-- 假事件。
- `thumbCancel()` 返回但 stream read/close 未完成时 active 仍非零。
- stream cancel→socket shutdown→read return→close 的 Host 测试。
- stop/release 错误不能被 Kotlin catch 吞掉后报告 quiesced。
- timeout 不能并发 destroy；owner 安全 destroy 后才产生成功 acknowledgement。
- pause/native/restart stale ack、乱序 ack 和错误 owner token 均不能放行。
- `pause=false` 不能生成成功 ack；false-only 不放行，Gate 完成前晚到的当前身份 false 使旧 true
  ack 失效，旧身份 false 不得误伤当前 true ack。
- `USER_SCRUB`/Repository/headless operation 的 owner variant 正确；origin/owner 不匹配返回
  `FAIL_OWNER_IDENTITY`。
- Native ack 的 wrong gesture、wrong origin 和非目标 operation identity 均不能放行。
- Pinch ack 前 model/bucket 不变；ACTION_UP/CANCEL 不抢先应用 pending zoom。
- ACTION_UP/CANCEL 撤销 interaction token 后，迟到的 true pause/native ack 不能进入 ACTIVE。
- ACTIVE 后当前身份 `pause=false` 立即停止有效 zoom/commit，重新满足完整 Gate 前无新帧。
- `PlayResumeGate` 任一项缺失，尤其 headless SMB open 非零时，不恢复播放器。
- 两个 operation 全成功乱序可归约；一成功一 terminal failure 不放行；zero-target 在没有适用
  session/owner 时只产生 request-level `ALREADY_QUIESCED`，不伪造 operation identity；存在适用
  session/owner 时必须先取得 release 成功 acknowledgement。
- target set 缺失/重复/non-target/stale ack 不完成；admission-close 与 operation enter 竞态只允许
  “被纳入 target”或“enter 被拒绝”两种线性化结果。
- 在每两个旧式分读之间改变 pause/admission/queue/quiesce result/token/counter，均不能让过期
  `snapshotVersion` 提交 Gate true。
- browser handoff timeout 阻止 timeline headless 启动。
- Host 使用 phase barrier 分别阻塞 read/close/release；watchdog 只防 suite 挂死，不作正确性条件。
- QA JNI seam 在打包路径阻塞 read/close/release；Candidate/ReleaseCheck manifest 证明 seam 不存在。
- 关键 `UNKNOWN` origin 使结果不 complete。

旧绿色测试不得直接继承为 V2 证据：`TimelineControllerScrubTest` 的 immediate-resume 断言、
`TimelineDensityQuiescenceTest` 的 initially-paused Host、源码字符串 wiring tests 和依赖真实时间的
poll/sleep 测试必须先被新合同打成 RED，再用 fake executor、virtual clock、可控 main callback
queue 与 Native phase barrier 替换。真实超时只作 suite watchdog，不作功能断言。

### 2.5 出口

- PLAYING side-effect 硬门禁可自动断言。
- 播放恢复前 `PlayResumeGate == true`；有效 Pinch 前 `PinchActivationGate == true`。
- headless Native/SMB settled 与 active==0 绑定，不能只证明 Kotlin worker 返回。
- UI 线程无阻塞等待。
- 现有播放、暂停、Scrub 功能不回归。

回滚：关闭暂停填图和 Pinch 缩放，不允许绕过 permit。

---

## 阶段 3：TimelineClock 与唯一 Frame Owner

### 3.1 目标

保留现有 `TimelineUiFrameCoalescer/postOnAnimation` 基础，收敛为唯一 frame loop，并把时钟数学从 Controller 抽出。

### 3.2 候选新增

```text
TimelineClock.kt
TimelineAnchor.kt
TimelineDiscontinuity.kt
TimelineFrameLoop.kt
TimelineFrameDirtyFlags.kt
TimelineFrameScheduler.kt
```

候选修改：

```text
TimelineUiFrameCoalescer.kt
TimelineController.kt
TimelineStripView.kt
TimelinePlaybackSync.kt
```

### 3.3 任务

#### 任务 1：TimelineClock

- update trusted anchor；
- estimate only in valid PLAYING state；
- pause/buffer/seek/speed/media/lifecycle invalidation；
- long-suspension protection；
- same-generation anchor ordering；
- no View/I/O dependency。

#### 任务 2：唯一 Frame Loop

- 现有 coalescer + visible strip `postOnAnimation` 成为唯一 owner。
- 全部 strip 合计最多一个 pending callback；mini/detail 切换迁移唯一 frame host。
- Controller 播放头和 View Pinch 都委托同一 owner，不再各自投递。
- dirty flags 合并 position、overlay、scene-ready、layout。
- 一 VSYNC 最多一次 consume。
- cancel 使用 `removeCallbacks` 或等价公开 API撤回 pending callback；只早退不算归零。
- OFF/hidden/detach/stop/release pending 与执行 callback 都为零。
- scheduler 可注入并返回 callback token；快照提供
  `posted/removed/executed/pending/currentHostId`，host 迁移先撤回旧 token 再投递新 host。

#### 任务 3：晚帧/恢复

- 晚帧按当前 frame time 估算。
- 大 discontinuity 直接重锚或冻结，禁止长期视觉追赶。
- Activity 恢复第一帧不使用陈旧 elapsed delta。

### 3.4 RED 测试

- 0.5×/1×/2×/4× 外推。
- pause/buffer freeze。
- seek/speed/media change invalidation。
- old-generation anchor reject。
- 100 次 request 同一帧只消费一次。
- hidden/detach/stop/release 无 callback。
- hidden/detach/stop/release/OFF 和 mini/detail host 迁移后全局 `pending==0`，不是残留 runnable 执行后 no-op。
- OFF 不注册 frame。
- Controller/View 不产生双循环。
- long suspension 后等待可信锚点。

### 3.5 出口

- 只有一个 Frame Owner。
- 时间线位置行为与当前功能一致或更稳定。
- 无新增 timer、thread 或每帧任务。

回滚：恢复现有 coalescer，但仍禁止第二循环。

---

## 阶段 4：Thumbnail Identity、Lease 与 Repository

### 4.1 目标

在 SceneModel 之前先冻结媒体身份和 Bitmap ownership，避免后续 active/pending 场景悬挂或泄漏。

### 4.2 候选新增

```text
MediaInstanceKey.kt
MediaContentVersionKey.kt
ThumbnailKeyV2.kt
ThumbnailLease.kt
TimelineThumbnailRepository.kt
ThumbnailRepositoryState.kt
```

候选修改：

```text
ThumbnailMemoryCache.kt
ThumbnailDiskCache.kt
TimelineThumbnailKeys.kt
FilmstripThumbnailWorker.kt
TimelineController.kt
```

### 4.3 任务

#### 任务 1：媒体版本身份

键拆为：

```text
MediaInstanceKey = canonicalResourceId + mediaLoadGeneration + rootBindingGeneration
MediaContentVersionKey = canonicalResourceId + stable content version
                       + rootBindingGeneration + transformVersion
```

- 每次真实媒体装载完成递增 `mediaLoadGeneration`，即使 URI 相同；它只用于内存实例 key，
  不进入跨会话 disk key。
- `rootBindingGeneration` 防止根重绑后同规范路径误命中，不含凭证。
- 版本置信度分为 `STRONG / MEDIUM / SESSION_ONLY`；当前 SMB 无稳定 remote content-version
  合同，一律 `SESSION_ONLY`。只有数据源合同明确保证 size/mtime 语义并通过替换反例时才能
  Freeze `MEDIUM`。
- 同路径媒体被替换时旧图不能命中；相同 size/mtime 不得被宣称为绝对同一版本。

#### 任务 2：Lease

- Repository cache entry 是 Bitmap 强引用 owner。
- active/pending scene 只持 lease。
- eviction 不等于立即释放 owner reference。
- `ThumbnailLease.close()` 幂等，只允许第一次减少 `leaseCount`。
- lease==0 且已淘汰才可通过一次性 disposer 丢弃 owner reference。
- timeline 共享 Bitmap 的生产路径统一禁止手工 `Bitmap.recycle()`。
- decoder→Repository→cache 的所有权只转移一次；stale/失败 callback 由 Repository 统一
  drop reference，View/Scene/worker/cache 均不得 recycle。
- 每帧只读已有 lease，不在热路径 acquire/release 或更新 `leaseCount`。
- entry 状态为 `CACHED/EVICTED + leaseCount + ownerReferenceReleased`，变更有单一线性化点；
  测试注入 disposer/release observer。
- RenderNode/display list 持 renderer lease；UI owner 先 discard/移出未来 draw，再释放 lease。

#### 任务 3：Repository

提供：

```text
peekMemory
recordMissing
requestPausedPrewarm
generateWhenAllowed
cancelAndQuiesce
release
```

PLAYING 只能 `peekMemory`，miss 返回 placeholder。

#### 任务 4：Pause debounce

暂停稳定窗口后才启动 worker；具体 debounce 作为待标定配置，不在热路径硬编码魔法值。

### 4.4 RED 测试

- 同路径不同版本不命中。
- 同路径同 size/mtime 但不同内容在当前 SMB 策略下不跨会话命中；root 重绑不命中。
- 同 URI 重新 `file-loaded` 产生不同 memory key。
- `SESSION_ONLY` 不跨会话读取 disk cache。
- active scene 持 lease 时 eviction 不释放 owner reference。
- active/pending 共享同 Bitmap。
- swap 后旧 lease 释放。
- cache clear 不破坏 active scene。
- media replacement 清理旧 lease。
- callback/release/swap 并发只释放一次 owner reference；生产 Bitmap 从不手工 recycle。
- Canvas draw 与 eviction/clear 并发仍可绘制；RenderNode fallback/detach/recreate 先移除 draw 再释放 renderer lease。
- PLAYING miss 不访问 disk/SMB/decode。
- pause→play 快速切换不启动远程工作或在恢复前 quiesce。

### 4.5 出口

- Bitmap owner/lease/renderer release 合同可证明，无手工 recycle。
- Repository 成为唯一 thumbnail 数据入口。
- 当前视觉仍可保持不变。

回滚：禁用暂停 fill，保留内存只读 cache。

---

## 阶段 5：Canvas A SceneModel 与热路径清理

### 5.1 目标

在不引入 RenderNode 的前提下，将当前 Canvas 路径变成可长期维护的兼容主路，并实测是否已足够。

### 5.2 候选新增

```text
TimelineSceneModel.kt
TimelineTileModel.kt
TimelineSceneBuilder.kt
TimelineSceneWindow.kt
TimelineSceneBuildQueue.kt
TimelineSceneSwap.kt
PlaceholderTile.kt
CanvasTimelineRenderer.kt
TimelineOverlayModel.kt
TimelineRenderFactory.kt
```

候选修改：

```text
TimelineStripView.kt
TimelineController.kt
FilmstripSlotGeometry.kt
ThumbnailSlotPlanner.kt
相关 tests
```

### 5.3 任务

#### 任务 1：静态/动态分层

SceneModel 预计算：

- tick positions；
- label strings/positions；
- tile time range；
- thumbnail slots；
- placeholder；
- leases。

Overlay 只包含：

- fixed playhead；
- time badge（按秒或需要时更新）；
- 极轻状态。

#### 任务 2：水平 Tiles

- 默认 L/C/R 三个 viewport tile。
- 每 tile 有绝对像素上限。
- 一张 thumbnail 变化只失效对应 tile。
- 不创建一个无界三屏巨型节点模型。

#### 任务 3：Canvas 热路径

禁止：

- 每帧规划 slots；
- 格式化全部标签；
- 临时 List/Map/Rect/String；
- disk/SMB/decode；
- 数据库；
- coroutine/thread；
- blocking wait。

#### 任务 4：视觉一致性

- Mini/Detail；
- 主题、字体、locale；
- 1×/2×/4× committed zoom；
- 边界；
- placeholder；
- pixel snapping。

#### 任务 5：Renderer-neutral Scene lifecycle

- pure-model build queue 固定容量、single worker、latest-wins、old generation reject；
- active immutable，pending 完成后只在唯一 frame boundary 原子 swap；
- swap 保持中心时间，旧 leases 在安全边界释放；
- pending 未 ready 时继续 active，越界只用 generic placeholder，禁止同步 build；
- Pinch commit 只提交一个 committed bucket/scene request；
- 这些是 Canvas A 与 B 共用合同，不能延后到条件式 RenderNode 阶段。

### 5.4 RED 测试

- SceneModel immutable。
- View frame path 不重新规划静态内容。
- 单帧内不创建可避免对象（以可测试计数/基准夹具证明）。
- 文字/badge 只在值变化时刷新。
- tile 局部失效。
- Canvas 与当前坐标语义一致。
- API 23/28 功能路径。
- visual golden/pixel diff。
- PLAYING/Pinch side effects 全零。
- queue 有界/latest-wins，rapid Seek/zoom/media change 拒绝 old pending。
- active/pending swap 中心时间不变且 leases 正确。
- pending miss 不阻塞 frame，placeholder fallback 可预测。

### 5.5 出口

- A 功能完整。
- Host/JVM/Instrumentation 回归通过。
- 本地 profiler 无持续时间线分配流。
- 满足独立下一阶段 Gate 后，才可提请阶段 6 目标环境裁定；否则停止。

回滚：旧 Canvas renderer feature switch；不得绕过阶段 2/4 的 permit/lease。

---

## 阶段 6：Canvas A 目标环境裁定与停止门

### 6.1 目标

在授权的目标 Redroid 上判断 A 是否已经满足产品要求。

### 6.2 前置

- 当前 SHA、benchmark APK、Final Release candidate 均可绑定。
- 5556 获得当前测试授权。
- 使用只读媒体和既有 SMB 配置。
- Benchmark/Release 证据分层明确。

### 6.3 执行

至少：

```text
RENDER_OFF_FIXED_LAYOUT ↔ CANVAS_A
本地 1080p
本地 4K
4K SMB
cold/hot cache
pause fill → play resume
manual Pinch
Seek stress
0.5×/1×/2×/4×
scene boundary
30 min
2–4 h soak
```

### 6.4 裁定

#### A 全部通过

```text
CANVAS_A_SUFFICIENT
RENDERNODE_B_NOT_REQUIRED
```

- 不自动进入任何阶段；分别满足 TL-PERF-09/10 的独立 Gate 后才可提请回退/Release 工作。
- 不创建或不激活 TL-PERF-07/08。

#### A 未通过

必须输出：

- 具体失败指标；
- OFF/A 差异；
- Perfetto 根因；
- 是否确实是静态重复绘制；
- 是否可通过更小 Canvas 修正解决；
- B 的预计收益和风险。

只有 B 启动条件和 TL-PERF-07 独立 Gate 全部满足才可提请阶段 7；否则停止。

---

## 阶段 7：RenderNode B 分块 Renderer（条件式）

### 7.1 目标

API 29+ 复用同一 SceneModel，以水平 tile RenderNode 和独立 overlay 替代 Canvas 静态内容重复绘制。

### 7.2 候选新增

```text
RenderNodeTimelineRenderer.kt
RenderNodeTile.kt
RenderNodeEligibility.kt
RendererFault.kt
```

候选修改：

```text
TimelineRenderFactory.kt
TimelineStripView.kt 或专用 host View
TimelineMetrics.kt
```

### 7.3 任务

#### 任务 1：Eligibility

必须检查：

```text
SDK >= 29
hardware accelerated host
init success
valid display list
no session fatal fault
```

#### 任务 2：Tile record

- 每 tile 独立 node。
- 只 record 失效 tile。
- overlay 独立。
- owning thread 按 Local Freeze。
- 禁止播放 frame callback 内同步大 record。

#### 任务 3：Transform

播放帧只更新：

```text
content translationX
overlay position/text when changed
```

#### 任务 4：Fallback

- API<29 不加载类。
- software Canvas / no hardware acceleration 退 A。
- `hasDisplayList == false` 重新安全 record；无法恢复则退 A。
- detach/attach/window recreation 正确。
- record/install failure 退 A，不影响视频。

### 7.4 RED 测试

- eligibility 全组合。
- API 29 software path。
- no display list。
- detach/attach。
- Activity recreation。
- renderer init/record/install fault。
- B 与 A 坐标/visual golden 一致。
- steady playback record count 不随 frame 持续增长。
- tile 局部 record。
- release 幂等。

### 7.5 出口

- B 功能正确，默认仍 A。
- 仅 QA/Benchmark 显式启用。
- 初步 OFF/A/B 指标显示继续投入合理。

回滚：B→A，播放器不中断。

---

## 阶段 8：B 专项 Tile Record/Install 与动态 Guard（条件式）

### 8.1 目标

在复用 Canvas A 已完成的 SceneWindow/active-pending swap 基础上，校准 RenderNode B 的
record/install 预算和 tile display-list 生命周期。

### 8.2 候选新增

```text
TimelineGuardBudget.kt
RenderNodeRecordQueue.kt
RenderNodeInstallState.kt
```

### 8.3 任务

#### 任务 1：B record/install queue

- 只接收阶段 5 的 immutable pending model；
- record 请求有界、latest-wins，不持 active lock；
- UI owner install 前复核 generation/display list；
- B fault 丢弃 node 并回 Canvas A，不改变公共 Scene 状态机。

#### 任务 2：动态 Guard

根据：

```text
p99 model build
p99 tile record
p99 install prep
playback speed
px/sec
safety margin
```

计算 guard。初始值只是待标定配置。

#### 任务 3：Renderer lease 与 display-list release

- node/display list 持 renderer lease；
- fallback/detach/recreate 在 UI owner 上先停止未来 draw、discard display list，再释放 lease；
- install failure 不得提前释放 Canvas/active scene lease。

#### 任务 4：B record deadline fallback

pending 未 ready：

- 继续 Canvas A/既有 active scene；
- 禁止同步 record/install；
- 记录 B-specific miss；
- 必要时退 Canvas A，不重复实现公共 placeholder/build queue。

### 8.4 RED 测试

- B record/install queue 有界/latest-wins。
- rapid Seek/zoom/media change old node reject。
- guard 数学随 4×/zoom/p99 变化。
- renderer lease/discard/install 顺序正确。
- record miss 不阻塞 frame，确定性退 A。
- scene boundary p99 无周期尖峰。

### 8.5 出口

- 正式 B benchmark 没有 scene swap 周期 spike。
- active/pending 内存有界。
- 仍默认 A，直到最终验收。

---

## 阶段 9：性能降级、Fill 降级与 Renderer 故障回退

### 9.1 目标

把三类策略分离，避免不单调的单一状态机。

### 9.2 任务

#### 性能降级

```text
FULL → THIRTY_HZ → MINIMAL → PRODUCT_OFF
```

#### 暂停媒体工作降级

```text
FILL_ENABLED
→ DISABLED_FOR_MEDIA
→ DISABLED_FOR_SESSION
```

#### Renderer 故障回退

```text
RENDERNODE_B fault → CANVAS_A
```

#### 滞回

- 持续压力才降级；
- 连续稳定窗口才恢复；
- 不因单帧跳变；
- 每次转换记录原因；
- 正式 renderer benchmark 禁止自动转换，生产降级另测。

### 9.3 RED 测试

- 各状态转换。
- 短尖峰不振荡。
- 长压力逐级降级。
- 恢复不跳级。
- B fault 退 A。
- A 不因性能压力自动成为 B 的下一层，除非实测另行 Freeze。
- 降级不修改 MPV。
- media/session fill disable 不跨媒体错误继承。

### 9.4 出口

- 所有事故开关可独立验证。
- Product OFF 不影响播放器。
- 一键 B→A 或 Timeline OFF 有效。

---

## 阶段 10：最终 Benchmark、Release 与正式验收

### 10.1 Benchmark variant

正式 OFF/A/B 或 OFF/A 性能比较使用：

- release-like optimization；
- non-debuggable；
- profileable；
- 同一 benchmark APK；
- 同一设备、媒体、布局、刷新率和环境；
- 自动降级固定；
- mode drift run 无效。

接入必须遵循 Android 官方 Macrobenchmark 合同：独立 `com.android.test` module，目标
app 为 profileable、non-debuggable、尽量与 release 一致的 variant。配置错误不得通过
`suppressErrors` 伪装成正式结果：
<https://developer.android.com/topic/performance/benchmarking/macrobenchmark-overview>。

### 10.2 Final Release

Benchmark PASS 不能自动升级成 Release PASS。

Final Release 必须：

- 绑定当前 SHA、APK hash、Native hash；
- 使用正式 Release 构建/签名边界；
- 在授权目标 Redroid 上复验：启动、4K SMB、稳态、人工 Pinch、Seek、回退、长播关键窗口；
- 无 Debug/QA seam；
- 不复用历史 APK 证据。

### 10.3 正式流程

```text
Local implementation
→ Local independent code review
→ remediation/retest
→ local acceptance
→ authorized Git
→ Web B Fix Review
→ Web A Final Acceptance
→ close only the corresponding Issue
```

父级路线任务只有全部子 Issue 完成后才能关闭。

---

## 11. 每个切片完成报告模板

```text
REAL BASELINE
- repository:
- branch:
- baseline SHA:
- current HEAD:
- origin HEAD:
- working tree:
- audit time:

APPROVED SCOPE
- Issue:
- stage/slice:
- explicit non-goals:

IMPLEMENTATION
- changed files:
- behavior change:
- preserved contracts:

TDD
- RED command/result:
- failure reason:
- GREEN command/result:

VERIFICATION
- targeted tests:
- full JVM:
- instrumentation:
- benchmark compile/run:
- Native/Host:
- target Redroid:
- manual Pinch:
- SMB:
- Final Release:
- git diff --check:

INDEPENDENT REVIEW
- Critical:
- Required:
- Optional:
- remediation/retest:

EVIDENCE LIMITS
- NOT_RUN:
- EXTERNAL_BLOCKED:
- evidence that must not be upgraded:

GIT
- status:
- commit:
- push:
```

---

## 12. 强制停止条件

任一情况立即停止：

- V2 架构或测试合同需要修改 Freeze。
- 当前阶段未获用户批准。
- 当前 slice 缺少根因 Freeze、Issue Open/scope Frozen、用户 slice 授权或基线重锁。
- 新三级风险。
- HEAD/工作区与 Freeze 冲突。
- active media operation 无法证明归零。
- resource-bearing callback、headless owner token 或 browser/timeline handoff 无法证明归零/独占。
- Native/SMB settled 只能靠 generation、callback、同步 stop 返回或并发 destroy 伪造。
- PLAYING/有效 Pinch 出现 timeline-origin disk/SMB/decode/screenshot/seek。
- 唯一 Frame Owner 无法成立。
- Bitmap ownership/lease 不能证明。
- `MPV_PROVENANCE_MANIFEST`、外部 `provenance-evidence-envelope.json` 或
  `runContextIdentitySha256 + provenanceEvidenceEnvelopeSha256` 不完整、不可复算、不一致、漂移、
  重复、字段互换或跨 case 混用；此时必须以 `INVALID_NATIVE_API_PROVENANCE` 非零终止。
- required metric/tool version/schema 不可用或 runner 仍以退出码 0 掩盖 FAIL/INVALID。
- RenderNode 只能通过隐藏 API或跨线程未证明用法实现。
- 必需 Host/Native/目标环境门禁失败。
- 需要操作 5555、未授权 5556、未授权 SMB/媒体。
- 为使时间线通过需要改变 MPV 画质、解码或缓存。
- Canvas A 已达标但计划试图自动进入 B。

---

## 13. Definition of Done

只有适用路线满足以下项目才完成：

- [ ] 真实基线和批准范围可追溯。
- [ ] 两种 OFF 均实现且语义不同。
- [ ] OperationOrigin、permit、active operation 和真正 quiescence 完整。
- [ ] active count 范围明确，关键 UNKNOWN 不会被静默归类。
- [ ] request/operation/media/admission/gesture/headless owner identity 贯穿所有 ack。
- [ ] headless read/decode/stream close/session release 与 resource-bearing callback 有显式 settled acknowledgement。
- [ ] 不并发 destroy 正在使用的 libmpv context。
- [ ] 播放恢复前 thumbnail worker 已静默。
- [ ] 第一帧有效 Pinch 前 active media operation 为零。
- [ ] 唯一 Frame Owner，无双循环。
- [ ] TimelineClock 正确处理 pause/buffer/seek/speed/media/lifecycle。
- [ ] MediaInstanceKey、MediaContentVersionKey 和 ThumbnailLease 正确。
- [ ] 同 URI reload、根重绑、`SESSION_ONLY`、无手工 recycle 和所有权单次转移已覆盖。
- [ ] Canvas A 功能、性能和视觉通过。
- [ ] A 达标时已执行停止门，没有无理由开发 B。
- [ ] B 适用时通过 eligibility、tile、display-list、fallback 和 scene swap。
- [ ] PLAYING/有效 Pinch timeline-origin side effects 全零。
- [ ] 性能降级、fill 降级、renderer 故障回退分离。
- [ ] Benchmark variant 与 Final Release 证据分层。
- [ ] Benchmark/JankStats/Tracing/Perfetto 版本、schema、trace config/query hash 已绑定。
- [ ] FAIL 与 required-metric INVALID 使 runner 非零，旧性能脚本未被当作 V2 runner。
- [ ] `MPV_PROVENANCE_MANIFEST` 与全部被 hash 工件、转换链和机器验证报告可复算。
- [ ] 外部 `provenance-evidence-envelope.json` 及
  `runContextIdentitySha256 + provenanceEvidenceEnvelopeSha256` 与全部 provenance case、APK 和最终
  报告一致；缺失、漂移、重复、字段互换或跨 case 混用均以
  `INVALID_NATIVE_API_PROVENANCE` 非零终止。
- [ ] 目标 Redroid 当前 APK hash 精确匹配。
- [ ] 人工双指证据完成。
- [ ] 4K SMB、Seek、倍速、长稳和回退通过。
- [ ] Web B Fix Review PASS。
- [ ] Web A Final Acceptance PASS。
- [ ] 对应 Issue 才被关闭。

文档状态：`DEVELOPMENT PLAN V2 STATUS: REVISION CANDIDATE — WAITING FOR REVIEW/FREEZE`
