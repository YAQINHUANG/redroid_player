# TL-PERF-01 测量基础切片计划

**修订历史:**

- V1 (2026-08-27): 基于 C5 Freeze、Scope X、C6 Issue #11 和当前仓库基线建立 TL-PERF-01 的 C7 实施计划。
- V2 (2026-08-27): 增加 Host/Robolectric 结构隔离证据；明确其不能替代真实 SurfaceFlinger/目标设备 composition。
- V3 (2026-09-03): 增加 Windows 源契约测试的换行归一化范围；该调整只消除 CRLF/LF 测试误报，不改变生产实现或验收标准。
- V4 (2026-09-03): 记录 Stage 1R1 对 Web A `REQUIRED-01/02/03` 的整改接口、窗口并发边界和 Canvas 热路径缓存；HWC/Composer 与有效逐帧证据继续延期。

## 1. 切片身份与当前基线

```text
SLICE: TL-PERF-01 / Stage 1
ISSUE: https://github.com/YAQINHUANG/redroid_player/issues/11
C5_FREEZE_REFERENCE: C5-TL-REALTIME-RENDER-V2-CANVAS-A-20260827-4d779f3d-V1
IMPLEMENTATION_SCOPE_X: X-TL-REALTIME-RENDER-V2-CANVAS-A-20260827-V1
BASELINE_BRANCH: main
BASELINE_SHA: 4d779f3d9a34a54366fcb3b048c1d80447c9fcd0
BASELINE_TREE: f75a17d784a1645307c3d7fe32a398624371616e
ORIGIN_MAIN_SHA: def94cbe363c06415ce07a0daa7307db8ea257d3
REMOTE_CANDIDATE_SHA: 4d779f3d9a34a54366fcb3b048c1d80447c9fcd0
REMOTE_CANDIDATE_TREE: f75a17d784a1645307c3d7fe32a398624371616e
```

基线重新核验时，根仓只有既有 PRD 修改和未跟踪的 Stage 0C provenance 工件；这些内容不属于本切片的实现 allowlist，必须保持原样。`github/mpv-android` 当前只有 `:app`，未发现 benchmark module、JankStats、Macrobenchmark、Perfetto query 或已有 Timeline metrics/trace 类。

## 2. 产品目标与硬边界

本切片只建立能够比较 `RENDER_OFF_FIXED_LAYOUT`、`PRODUCT_OFF_GONE` 和当前 `CANVAS_A` 的测量合同，默认产品行为仍为当前 Canvas。任何指标采集不得改变 MPV decoder、硬解、视频质量、播放缓存、视频 Surface、主播放 seek 或 SMB/NAS 行为。

允许本切片修改的第一方文件：

- `github/mpv-android/app/src/main/java/is/xyz/mpv/timeline/TimelineRenderMode.kt`（新增）
- `github/mpv-android/app/src/main/java/is/xyz/mpv/timeline/TimelineOperationOrigin.kt`（新增）
- `github/mpv-android/app/src/main/java/is/xyz/mpv/timeline/TimelineMetricSnapshot.kt`（新增）
- `github/mpv-android/app/src/main/java/is/xyz/mpv/timeline/TimelineMetrics.kt`（新增）
- `github/mpv-android/app/src/main/java/is/xyz/mpv/timeline/TimelineTrace.kt`（新增）
- `github/mpv-android/app/src/main/java/is/xyz/mpv/timeline/TimelineMetricRegistry.kt`（新增）
- `github/mpv-android/app/src/main/java/is/xyz/mpv/timeline/TimelineStripView.kt`（最小接入）
- `github/mpv-android/app/src/main/java/is/xyz/mpv/timeline/TimelineController.kt`（最小接入）
- `github/mpv-android/app/src/test/java/is/xyz/mpv/timeline/TimelineRenderModeTest.kt`（新增）
- `github/mpv-android/app/src/test/java/is/xyz/mpv/timeline/TimelineMetricsTest.kt`（新增）
- `github/mpv-android/app/src/test/java/is/xyz/mpv/timeline/TimelineMetricRegistryTest.kt`（新增）
- `github/mpv-android/app/src/test/java/is/xyz/mpv/timeline/TimelineTraceTest.kt`（新增）
- `github/mpv-android/app/src/test/java/is/xyz/mpv/timeline/TimelineStripViewRenderModeTest.kt`（新增）
- `github/mpv-android/app/src/test/java/is/xyz/mpv/timeline/TimelineControllerRenderModeTest.kt`（新增）
- `github/mpv-android/app/src/test/java/is/xyz/mpv/timeline/TimelineSurfaceIsolationTest.kt`（新增，Host 结构隔离证据）
- `github/mpv-android/app/src/test/java/is/xyz/mpv/smb/SmbNativeSafetyWiringTest.kt`（只允许源读取换行归一化）
- `github/mpv-android/app/src/test/java/is/xyz/mpv/smb/SmbSafetySourceContractTest.kt`（只允许源读取换行归一化）
- `github/mpv-android/app/src/test/java/is/xyz/mpv/timeline/HeadlessNativeSafetyWiringTest.kt`（只允许源读取换行归一化）

本切片明确不修改 `github/mpv-android/app/src/main/jni`、`github/libmpv`、`github/libsmb2`、`github/mpvKt`、MPV 播放路径、SMB/Native 生命周期、`MpvCommandGate.kt`、thumbnail worker，以及任何设备、5555、未经当前动作授权的 5556、真实 SMB/NAS 或用户媒体。

## 3. 设计与精确改动

### 3.1 Requested mode、actual renderer 与布局身份

在 `TimelineRenderMode.kt` 中定义：

```kotlin
enum class TimelineRenderMode {
    RENDER_OFF_FIXED_LAYOUT,
    PRODUCT_OFF_GONE,
    CANVAS_A,
    RENDERNODE_B,
}

enum class TimelineActualRenderer {
    OFF_FIXED_LAYOUT,
    OFF_GONE,
    CANVAS_A,
    RENDERNODE_B_UNAVAILABLE,
}

data class TimelineRenderModeResolution(
    val requestedMode: TimelineRenderMode,
    val actualRenderer: TimelineActualRenderer,
    val drawContent: Boolean,
    val keepLayout: Boolean,
    val continuousFrameCallbackAllowed: Boolean,
)
```

`TimelineRenderMode.resolve()` 的固定规则：

- 默认和 `CANVAS_A` 使用当前 Canvas，绘制、布局和持续播放头回调均保持现有语义。
- `RENDER_OFF_FIXED_LAYOUT` 返回 `OFF_FIXED_LAYOUT`、`drawContent=false`、`keepLayout=true`、不允许持续 frame callback。
- `PRODUCT_OFF_GONE` 返回 `OFF_GONE`、`drawContent=false`、`keepLayout=false`、不允许持续 frame callback；View 必须使用 `View.GONE`。
- `RENDERNODE_B` 返回 `RENDERNODE_B_UNAVAILABLE`，明确没有 RenderNode 初始化；绘制实现确定性回到当前 Canvas A，不能把 requested mode 回显成实际 renderer。

同文件定义 `TimelineLayoutFingerprint`，只记录当前第一方 View 的 measured/layout bounds、visibility、translation 和 z；它不伪造 MPV Surface 或父级 composition。Surface bounds、crop、z-order、visible-area 和目标设备 composition 在本切片没有 Instrumentation 证据时保持 structured unavailable。

`TimelineStripView.kt` 只增加：

- 默认 `renderMode = CANVAS_A`；公开 `setRenderMode(mode)` 供 internal/QA/benchmark 使用，不新增普通用户设置入口。
- 增加 `internal fun attachMeasurement(metrics: TimelineMetrics?, trace: TimelineTrace?)`；默认 XML/生产实例不附加测量对象，Controller 注入可选对象时才启用采样和 trace。
- `onDraw` 先解析 mode；fixed OFF 只执行 framework `super.onDraw` 后跳过时间线内容绘制，Canvas A 才进入现有 ruler/filmstrip/playhead 绘制路径。
- 记录由真实 `onDraw` 分支产生的 `lastActualRenderer`、`drawContentPassCount` 和 `layoutFingerprintForTest`，这些仅用于测试/metrics，不新增逐帧 listener 或持久化。
- `PRODUCT_OFF_GONE` 设置 `visibility=View.GONE`；从 mode 切回时只恢复由 mode 自己隐藏的 View，不覆盖 Controller 对 mini/detail 的正常显示状态。
- 为 `onDraw` 包裹受控 `Timeline::Frame` trace 和一次 frame duration 采样；Trace 成对发生在同一 UI 线程。

`TimelineController.kt` 只增加：

- 构造参数末尾追加 `metrics: TimelineMetrics? = null`，不破坏现有调用；默认 `null` 保持普通产品路径无测量开销。
- 构造参数末尾同时追加 `trace: TimelineTrace? = null`，由 `attachStripListeners()`/mode 应用时把同一组可选对象附加到两个 strip；默认仍为 `null`。
- 增加 `setTimelineRenderMode(mode)`，把 mode 传给当前两个第一方 strip，并保存 requested mode；默认不调用时仍为 Canvas A。
- `ensurePlayheadFrames()` 在 `continuousFrameCallbackAllowed=false` 时直接返回；单次明确的 UI 更新仍可由现有 `TimelineUiFrameCoalescer` 执行。
- 在 `onPlaybackTime`、scrub 边界、UI 刷新请求和 thumbnail 调度点分别记录 `PLAYER`、`USER_SCRUB`、`TIMELINE_RENDER`、`TIMELINE_THUMBNAIL`；不改变准入、取消、seek、worker 或媒体逻辑。

### 3.2 最小 OperationOrigin

`TimelineOperationOrigin.kt` 只定义 `PLAYER`、`USER_SCRUB`、`TIMELINE_RENDER`、`TIMELINE_THUMBNAIL`、`DIAGNOSTICS`、`UNKNOWN`。Stage 1 不实现 permit、active operation、quiescence 或 Native settled；因此不能用这些枚举冒充 Stage 2 的 owner/origin 合同。

### 3.3 固定容量 Metrics 与 structured availability

`TimelineMetrics.kt` 使用 `AtomicLong`/`AtomicLongArray` 固定容量聚合，不在每帧创建 Map、List、String 或回调对象。精确 API：

```kotlin
class TimelineMetrics(
    private val nowNanos: () -> Long = System::nanoTime,
    private val frameBudgetNanos: Long = 16_666_667L,
) {
    fun start(runContextIdentity: TimelineRunContext? = null): Boolean
    fun stop(): Boolean
    fun reset()
    fun recordOperation(origin: TimelineOperationOrigin)
    fun recordModeDrift()
    fun beginFrame(): Long
    fun endFrame(actualRenderer: TimelineActualRenderer, startNanos: Long)
    fun snapshot(
        identity: TimelineRunIdentity? = null,
        reconciliation: TimelineRegistryReconciliation? = null,
    ): TimelineMetricSnapshot
}
```

Metrics 至少包括 frame count、总 duration、固定边界 histogram、deadline miss count、每种 OperationOrigin count、每种 actual renderer count、mode drift count 和 structured availability。每次 `start(runContextIdentity)` 创建新的 generation 窗口；事件先准入同一窗口，`stop/reset` seal 后等待已准入 writer drain，已停止窗口不接受新的样本；`snapshot` 是窗口结束后的一次性内存快照，当前切片不落盘。

`TimelineMetrics.snapshot()` 分开产生 `requiredCasesStructurallyComplete`、`localContractComplete`、`formalEvidenceComplete` 和 `complete`。结构完整只接受与当前窗口 `TimelineRunContext` 相等的 Registry reconciliation；本地完整还必须有非零 frame、histogram/renderer 总数与 frame count 相等、required metric 的 value/available 一致、`UNKNOWN=0` 和 mode drift 为零。调用方不能用裸 Boolean 填充 required set，也不能直接填写快照 complete；Stage 1 未提供的设备/Surface/provenance/HWC 字段仍会让正式 run 保持不可 complete。

`TimelineMetricSnapshot.kt` 定义 `TimelineApkRole`、`TimelineRunIdentity`、`TimelineMetricValue` 和快照结构。身份绑定由 expected/observed repository、branch、compare base、scope、freeze、Review SHA、audit/APK Git Head、Source Tree、固定 typed role、盐化后的 `deviceIdHash`/`sampleIdHash` 和 `TimelineRunContext` 的字段关系推导；不接受 `currentHeadApkBindingStatus` 或其他 PASS 字符串。不接受原始 SMB 路径、用户名、密码或媒体名作为字段。快照和 Registry reconciliation 的构造函数不暴露给调用方，complete 只能由实现推导；`formalEvidenceComplete` 固定为 false。

`available=false` 的指标必须使用 `value=null`；Stage 1 尚未实现的 Scene、RenderNode、active/quiescence、SMB、Native settled、JankStats、正式 FrameTiming 和 allocation profiler 指标保留 `available=false`/`NOT_IMPLEMENTED`，不能以数字零代替。`UNKNOWN` 来源、mode drift、缺失 run identity 和 required case 缺失均使快照不可 complete；观察到真实合同违例时保留 `FAIL_*`，不得改成 invalid 后过滤。

### 3.4 受控 Trace

`TimelineTrace.kt` 定义固定 `TimelineTraceSection` 常量和可注入 `TimelineTraceSink`：默认 sink 使用 Android `Trace.beginSection/endSection`，测试使用 fake sink。Stage 1 只在真实已实现的 `Timeline::Frame` 路径发事件；`EstimatePosition`、Scene、Tile、Install、Swap、thumbnail、SMB、Quiescence、NativeSettled 等尚未接入的路径不发零事件假证据。

### 3.5 Registry

`TimelineMetricRegistry.kt` 固定 `TL-PERF-01` schema version、Stage 1 expected required IDs 和每项的 `applicable/requiredForCase/available/source/confidence/unavailableReason`。当前 required test ID 至少覆盖 `MODE-01..MODE-10`、`MET-01..MET-11`；缺失、重复、未知或旧 run-context 的结果不能被聚合为 complete。正式 provenance 的 RFC 8785、manifest、expected-set reconciliation 和 benchmark runner 仍标为未实现，不在本切片伪造。

Stage 1R1（Web A Review SHA `cb2d973b03b0708550a03928150d60d040ee0ccc` 的整改）只修改上述 Timeline 测量类、最小 View 接入和对应 JVM/Robolectric 测试：Registry 使用受约束的 `TimelineRunContext`；Metrics 使用 generation、writer admission、seal/drain 和线程局部 frame 绑定；每个 `TimelineRenderMode` 缓存 immutable resolution。HWC/Composer 实际呈现和有效逐帧采集链路保持 `DEFERRED / NOT_RUN`，这些本地测试不构成 `ZERO_STUTTER` 或设备播放验收。

## 4. TDD 执行顺序

### RED-1：纯逻辑合同

先新增 `TimelineRenderModeTest.kt`、`TimelineMetricsTest.kt`、`TimelineTraceTest.kt` 和 `TimelineMetricRegistryTest.kt`。测试固定覆盖：默认 Canvas、两种 OFF、B unavailable→Canvas fallback、持续 callback policy、固定 histogram、start/stop/reset、并发计数、unknown origin、缺失 identity、`available=false/value=null`、registry required set 和 fake trace 成对调用。先运行定向 JVM，记录首个编译/断言失败；不得用 sleep 放大竞态。

### GREEN-1：纯逻辑实现

按 3.1～3.5 的精确 API 新增六个 timeline 类，先让纯逻辑测试通过。实现不引入新的外部依赖，不改变现有 Gradle 工具链。

### RED-2：View/Controller 行为

新增 `TimelineStripViewRenderModeTest.kt` 和 `TimelineControllerRenderModeTest.kt`，测试 fixed OFF 保持同一 View 布局 fingerprint、内容绘制计数为零、PRODUCT_OFF_GONE 为 `View.GONE`、B 不半初始化、默认 Canvas 仍绘制，以及 fixed OFF 不产生持续 playhead callback。使用 Robolectric 的同步 Looper/可注入 posted queue，不使用随机等待。

### GREEN-2：最小接入

只修改 `TimelineStripView.kt` 和 `TimelineController.kt` 的 3.1 接入点；现有默认调用不传新参数，已有播放/拖动/缩放/填槽路径的断言必须保持不变。

### Surface 结构隔离证据

在同一候选构建的 Robolectric 环境中膨胀 `player.xml`，固定窗口尺寸后比较 Canvas A 与
`RENDER_OFF_FIXED_LAYOUT` 的根 View 树、时间线布局 fingerprint、主 `MPVView`（`SurfaceView`）
几何和层级身份，并确认 `PRODUCT_OFF_GONE` 只隐藏时间线。该证据仅覆盖 Host/View 结构；
Robolectric 不提供真实 SurfaceFlinger、GPU 合成或 Redroid 设备证据，故不能升级
`SURFACE_COMPOSITION_EVIDENCE` 为 PASS。

## 5. 验证与出口

按以下顺序执行并保存新鲜输出：

1. `:app:testDefaultQaUnitTest --tests 'is.xyz.mpv.timeline.Timeline*Test'`（若 Gradle 任务筛选语法不接受，再使用等价定向测试任务并记录实际命令）。
2. `:app:testDefaultDebugUnitTest`，即项目已定义的 `testDefaultQaUnitTest` 别名。
3. `:app:assembleDefaultDebug`。
4. `:app:testDefaultQaUnitTest --tests 'is.xyz.mpv.timeline.TimelineSurfaceIsolationTest'`，保存 Host 结构指纹结果。
5. `git diff --check`，并检查 modified/untracked 是否严格落在本计划 allowlist；不得使用 `git add -A`。
6. 若执行 `gradlew tasks` 或依赖探测，记录当前 `BENCHMARK_TOOLCHAIN_VERSION: UNRESOLVED`；本切片不添加虚假的 `:timelineBenchmark`、Macrobenchmark、JankStats 或 profileable variant。正式 benchmark module/runner 进入 TL-PERF-10 或新的明确 slice。

本切片本地出口必须分别报告：

```text
TL-PERF-01_LOCAL_RESULT: PASS | CHANGES_REQUIRED | BLOCKED
BENCHMARK_FOUNDATION: NOT_IMPLEMENTED
RUNTIME_VALIDATION: NOT_RUN
DEVICE_VALIDATION: NOT_RUN
SMB_NAS_VALIDATION: NOT_AUTHORIZED
SURFACE_COMPOSITION_EVIDENCE: NOT_RUN
HOST_SURFACE_LAYOUT_ISOLATION: PASS | CHANGES_REQUIRED | BLOCKED
```

只有实现、定向测试、app 全量 JVM、Debug 构建、独立代码审核、文档/registry 同步和当前 SHA 证据均完成后，才可进入 C8 候选门。`TL-PERF-02` 的 permit/quiescence/Native/SMB settled 和 `TL-PERF-03` 的唯一 Frame Owner 不因本切片测试通过而自动进入实现。

## 6. 回滚与停止条件

如果出现主播放器卡顿、视频 Surface/decoder/质量变化、默认 Canvas 行为变化、View 层级漂移、线程泄漏、测试不稳定或身份/指标状态无法区分，立即停止并回退本切片第一方变更；保留用户既有 WIP 和 Stage 0C 工件。不得通过扩大超时、降低断言、删除失败结果、修改第三方仓或使用旧 APK/旧 SHA 清理阻断。
