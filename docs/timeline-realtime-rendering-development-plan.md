# 播放中实时渲染时间线低干扰开发计划

> **文档状态：** 实施计划候选，须在架构冻结后执行
> **适用项目：** `YAQINHUANG/redroid_player`
> **来源依据：** 《播放中实时渲染时间线且不影响视频播放性能：深度研究与配套架构文档
> **报告使用的已知基线：** `263157189edef50f07e31b7937ee3f7b86d0fb74`
> **执行原则：** 每个阶段必须重新锁定真实分支、HEAD、工作区和远端；前一阶段未通过退出门禁，不得进入后一阶段。

---

## 1. 目标

在不改变 MPV 视频解码、输出、硬解、demux、cache 和 Surface 的前提下，将正常播放时间线从“每帧重画完整静态内容”改造成“静态场景复用 + 横向 GPU 位移 + 独立轻量播放头覆盖”。

最终产品必须同时满足：

- API 23–28 Canvas A 功能完整。
- API 29+ RenderNode B 通过 OFF/A/B 对照。
- PLAYING 和 Pinch 的时间线 SMB、磁盘、decode、screenshot、seek 为零。
- 视频掉帧增量不超过 `0.1 个百分点`。
- B 相比 OFF 的 jank 增量不超过 `0.5 个百分点`。
- 可自动降级到 NoThumbnailFill、30Hz、Minimal、Canvas、OFF。
- 所有证据绑定真实 Git SHA、APK SHA-256、设备和媒体样本。

---

## 2. 实施前提

### 2.1 治理前提

这是时间线核心架构和并发/性能边界改造，应按三级风险处理。正式产品代码实施前必须具备：

1. 独立对抗方案复审通过。
2. 架构 Freeze 通过。
3. Local 可实施性审核通过。
4. 正式 Issue 冻结根因、范围、非目标、验收门槛和外部证据。

缺少任意一项，只允许只读核验、补充计划和测试设计，不允许提前实现后续阶段。

### 2.2 基线前提

每一阶段开始时记录：

```text
repository
target branch
HEAD
origin/upstream HEAD
working tree
audit time
approved scope
```

预期 SHA 与真实 HEAD 不一致时：

- 不 reset 或覆盖用户工作。
- 重新读取真实代码和文档。
- 比较时间线、播放器、SMB、诊断和构建变化。
- 发现架构重叠或新三级风险时停止并重新 Freeze。

### 2.3 设备与数据前提

- 5555 永久只读。
- 5556 只有获得本阶段明确授权后可测试。
- 不清应用数据、不覆盖 SMB 配置、不写或删除用户媒体。
- 测试媒体使用已核对的只读样本或隔离目录。
- 凭证、真实路径和内部网络信息不得进入代码、日志或报告。

---

## 3. 全局工程约束

### 3.1 允许修改

- 时间线 clock、scheduler、scene、renderer、thumbnail repository、metrics、degradation 和相关测试。
- QA/Benchmark 专用配置和结果结构。
- 与本功能直接相关的架构、计划、测试和项目进度文档。

### 3.2 禁止修改

- MPV video output、decoder、hardware decode、demux、cache、Surface。
- 主播放器 thumbnail seek/screenshot 路径。
- SMB 根、凭证、路径映射或用户媒体语义。
- 与本阶段无关的文件浏览、删除、压缩、TXT、播放列表等功能。
- 第三方独立仓，除非另有明确授权。

### 3.3 TDD 规则

每个可实施切片执行：

```text
RED 失败测试
→ 记录准确失败原因
→ 最小实现
→ GREEN 定向测试
→ 相关全量回归
→ 独立代码审核
→ 整改与重测
→ 文档同步
→ 本地验收
```

不得先写大量实现后补宽松测试。

---

## 4. 阶段总览

| 阶段 | 名称 | 主要产出 | 默认产品行为 |
|---|---|---|---|
| 0 | 治理与可实施性 | Freeze、Issue、真实代码映射 | 无变化 |
| 1 | 测量底座 | OFF/Canvas 模式、metrics、trace、benchmark | 保持当前 Canvas |
| 2 | 热路径防火墙与时钟拆分 | zero-side-effect 合同、TimelineClock/Scheduler | 视觉不变 |
| 3 | Canvas A 稳定回退 | 静态/动态拆分、低分配 Canvas | API 23–28 主路径 |
| 4 | RenderNode B 基础 | 共享 SceneModel、静态节点、overlay | 默认仍可 Canvas |
| 5 | 三屏窗口与双缓冲 | active/pending、guard、原子 swap | B QA/灰度 |
| 6 | Thumbnail Repository 硬隔离 | 状态许可、generation、真正 quiescence | B QA/灰度 |
| 7 | 自动降级与事故回退 | Full→OFF 状态机、滞回 | B 灰度 |
| 8 | 对抗性验收与发布 | OFF/A/B、4K SMB、长稳、最终裁定 | Gate 通过后启用 B |

---

## 阶段 0：治理冻结与 Local 可实施性审核

### 0.1 目标

在任何架构代码修改前，确认真实 HEAD、现有调用链、工具兼容性和取消语义，并冻结正式边界。

### 0.2 必须读取和映射

#### 现有实现

至少核验：

```text
TimelineStripView.kt
TimelineController.kt
TimelineCoordinateModel.kt
TimelineUiFrameCoalescer.kt
TimelinePlaybackSync.kt
TimelineSeekCoordinator.kt
TimelineGestureLock.kt
MpvCommandGate.kt
FilmstripThumbnailWorker.kt
CurrentFrameThumbnailSource.kt
IdleCurrentFrameFillScheduler.kt
PausedAdjacentFillSession.kt
ThumbnailMemoryCache.kt
ThumbnailDiskCache.kt
TimelineThumbnailKeys.kt
现有 timeline tests
现有 diagnostics
app/build.gradle 与根构建配置
```

#### 输出代码映射

对每个职责给出真实文件、入口和所有调用者：

- player position anchor。
- play/pause/buffering/seek/speed/media generation。
- frame callback/coalescing。
- onDraw 静态与动态内容。
- thumbnail memory/disk/decode/SMB 路径。
- Pinch 开始、取消、quiescence、结束恢复。
- worker release 和 lifecycle。
- dropped-frame/diagnostic 读取。

### 0.3 Local 可实施性核验

#### RenderNode

确认：

- minSdk 和 API 29 分派。
- API <29 不加载 RenderNode-only 类。
- 当前 View 架构下 record、install、translation、release 的正式用法。
- 记录线程、UI 线程和 RenderThread 边界。
- Canvas 与 RenderNode 共用 SceneModel 的最小改动方式。
- active/pending 原子 swap 的可实现方式。

#### Benchmark

确认：

- 当前 AGP、Gradle、Kotlin、AndroidX 兼容性。
- Macrobenchmark 模块和 profileable/benchmark variant。
- FrameTimingMetric/JankStats 可用 API。
- Perfetto 输出和 APK provenance。
- 不需要大范围构建系统升级。

#### Pinch quiescence

分别核验：

- queued task。
- command-gate task。
- issued seek。
- decode in-flight。
- SMB read in-flight。
- callback pending。

必须明确当前取消能真正停止到哪一层，不能用 stale-result suppression 冒充 I/O quiescence。

### 0.4 冻结内容

冻结：

- B/A/C 决策。
- PLAYING/Pinch zero-side-effect。
- clock 和重锚合同。
- three-screen、guard、pixel upper bound。
- active/pending immutable。
- thumbnail 状态许可矩阵。
- generation/lock/cancel/release。
- OFF/A/B 和 SLO。
- rollback chain。
- 设备、SMB、媒体和证据边界。

### 0.5 阶段测试

本阶段只读，不运行破坏性操作。允许：

- 代码搜索和静态核验。
- 现有 Host/JVM 测试只读运行。
- Gradle tasks/依赖兼容性检查。
- 不访问设备、SMB 或用户媒体。

### 0.6 出口门禁

- 独立计划审核 PASS。
- Local 可实施性审核 PASS。
- Freeze 无歧义。
- Issue acceptance 与 Freeze 一致。
- 没有待用户进行技术选择的分叉。
- 未修改产品代码。

失败状态：

```text
STAGE 0: CHANGES REQUIRED
STAGE 0: BLOCKED
```

---

## 阶段 1：测量底座与当前 Canvas 基线

### 1.1 目标

在不改变现有视觉和媒体行为的前提下，建立同一 APK 的 OFF 与当前 Canvas 对照、低开销 metrics、trace 和可重复 benchmark。

### 1.2 文件职责候选

#### 新增

```text
TimelineRenderMode.kt
TimelineMetrics.kt
TimelineMetricSnapshot.kt
TimelineTrace.kt
TimelineBenchmarkScenario.kt（测试模块）
benchmark module 或项目等价正式结构
```

#### 修改

```text
TimelineController.kt：模式编排、metrics 生命周期
TimelineStripView.kt：OFF/Canvas 分派，不改绘制语义
Diagnostics：复用播放器掉帧/FPS/cache/speed，不增加高频第二轮询器
Gradle：只做最小 benchmark/JankStats 接入
```

真实文件名在阶段 0 确认后锁定。

### 1.3 开发任务

#### 任务 1：渲染模式

实现内部模式：

```text
OFF
CANVAS
RENDERNODE
```

行为：

- CANVAS 保持当前行为。
- OFF 关闭时间线绘制和 frame callback，不改变视频播放。
- RENDERNODE 本阶段明确 `UNAVAILABLE`，确定性回退 CANVAS。
- 普通用户无新设置入口。
- 同一 APK 可在 QA/Benchmark 稳定选择 OFF/CANVAS。

同时只建立配置模型、不改变行为：

```text
TIMELINE_THUMBNAIL_FILL_DISABLED
TIMELINE_ANIMATION_30HZ
TIMELINE_MINIMAL_MODE
```

#### 任务 2：低开销 metrics

至少聚合：

- timeline frame count/total/max。
- scene build/record/install/swap count/time。
- thumbnail memory hit/miss。
- disk read count/bytes。
- decode/screenshot/seek。
- timeline SMB open/read/bytes。
- clock error sample。
- current renderer/mode/zoom/play state。
- violation count。

要求：

- start/stop/reset/snapshot 明确。
- frame listener 不写文件、不访问网络、不大量日志。
- frame path 不创建 Map/List/String。
- snapshot 脱敏。

#### 任务 3：Trace API

接入可控 trace section，尚未实现的事件不伪造。

#### 任务 4：播放器诊断复用

读取已有：

- frame-drop-count。
- decoder-frame-drop-count。
- FPS。
- cache。
- speed。
- source state。

只做受控采样，不改变播放器属性。

#### 任务 5：Benchmark harness

同一 APK 场景：

- OFF steady playback。
- CANVAS steady playback。
- show/hide timeline。
- detail timeline。
- scripted seek/pinch（后续阶段启用完整测量）。

结果必须包含：

```text
git_sha
apk_sha256
device
android_version
refresh_rate
media_sample_id
source_type
mode
start/end counters
FrameTiming output
JankStats state
Perfetto location
```

### 1.4 RED 测试

先新增失败测试：

- OFF 不调度 timeline frame。
- CANVAS 默认行为不变。
- RENDERNODE 不进入半初始化。
- metrics reset/start/stop/snapshot。
- 并发计数准确。
- snapshot 不含凭证/真实路径。
- listener 不持久化。
- 结果缺 Git/APK/device/sample identity 时拒绝完成。

### 1.5 验证

- timeline 定向 JVM/Robolectric。
- app 全量 JVM tests。
- QA/Debug build。
- benchmark compile。
- lint/静态检查。
- `git diff --check`。
- 构建后 `git status`。

本阶段没有设备授权时，明确记录：

```text
PHYSICAL DEVICE PERFORMANCE: PENDING
SMB PERFORMANCE: PENDING
RELEASE ACCEPTANCE: PENDING
```

### 1.6 出口门禁

- 同一 APK 可产生 OFF 与当前 Canvas 完整结果。
- 采集本身不造成明显持续 allocation 或 I/O。
- 当前产品视觉与播放行为不变。
- 没有宣称 RenderNode PASS。
- 禁止副作用计数已具备测试接口。

### 1.7 回退

关闭 metrics、trace 和 benchmark 专用配置即可恢复当前行为；不需要改 MPV。

---

## 阶段 2：热路径防火墙、TimelineClock 与 FrameScheduler

### 2.1 目标

把“不能发生什么”升级为接口层硬约束，并从巨型 Controller 中抽出时钟和帧调度职责。

### 2.2 新增职责

```text
OperationOrigin.kt
PlaybackHotPathPolicy.kt
TimelineClock.kt
TimelineFrameScheduler.kt
PlaybackStateSnapshot.kt
PositionAnchor.kt
DiscontinuityReason.kt
```

### 2.3 开发任务

#### 任务 1：操作来源

至少：

```text
PLAYER
USER_SEEK
TIMELINE
TIMELINE_THUMBNAIL
DIAGNOSTICS
```

所有 Seek、decode、screenshot、disk、remote I/O 入口必须携带来源或通过可审计适配层。

#### 任务 2：HotPathPolicy

- QA/Test 违规失败。
- Release 拒绝并计数，不崩溃。
- PLAYING 与 Pinch 规则自动断言。

#### 任务 3：TimelineClock

实现：

- PLAYING 外推。
- PAUSED/BUFFERING 冻结。
- seek/speed/media/lifecycle 重锚。
- generation 校验。
- 异常大 delta 保护。

#### 任务 4：FrameScheduler

- 使用 Choreographer/postOnAnimation 语义。
- 一 VSYNC 最多一次。
- hidden/detached/stopped/release/OFF 停止。
- 支持正常刷新率和未来 30Hz cadence。

#### 任务 5：Pinch 异步静默屏障

- 立即禁止新任务。
- invalidate gesture epoch。
- cancel queued。
- 追踪 in-flight 类型。
- 后台等待 cancellation-safe point。
- quiescence 未确认前不恢复填图。
- 主线程不等待。

### 2.4 RED 测试

- PLAYING timeline seek/decode/screenshot/disk/SMB 被拒绝。
- Pinch 同上。
- Release 拒绝并计数，不抛用户可见崩溃。
- 0.5×/1×/2×/4× 外推。
- pause/buffering 冻结。
- seek/speed/media replacement 失效旧锚。
- hidden/detached/release callback 为零。
- 一 VSYNC 最多一次。
- quiescence 前不得恢复 worker。
- stale-result suppression 不能把 in-flight I/O 计为已静默。

### 2.5 出口门禁

- zero-side-effect 单元/组件测试全绿。
- clock 与 scheduler 不改变视觉语义。
- 主线程没有阻塞等待。
- Pinch quiescence 合同有可审计状态和计数。
- 现有 Scrub/Seek 行为回归通过。

### 2.6 回退

保留旧编排适配开关；若时钟或 scheduler 回归，可退现有 Canvas 时钟路径，但 HotPathPolicy 不得移除。

---

## 阶段 3：Canvas A 稳定回退路径

### 3.1 目标

让 API 23–28 和事故回退具有长期可维护、低分配、可测量的 Canvas 实现。

### 3.2 新增职责

```text
TimelineSceneModel.kt
TimelineSceneBuilder.kt
TimelineRenderer.kt
CanvasTimelineRenderer.kt
TimelineLabelCache.kt（若现有结构需要）
```

### 3.3 开发任务

#### 任务 1：静态/动态分层

静态：tick、label、slot、thumbnail、background。
动态：playhead、必要 badge、极轻状态。

#### 任务 2：SceneModel immutable

- 预计算几何。
- 缓存 label 文本。
- 绑定内存 bitmap 或 placeholder。
- active 安装后不可变。

#### 任务 3：Canvas mechanical frame

- 复用 Paint/Rect/RectF/Path。
- 无帧内集合/字符串规划。
- 无 disk/network/database/decode/seek。
- badge 按显示精度节流。

#### 任务 4：API 分派

API 23–28 强制 Canvas；API 29+ 此阶段仍可默认 Canvas。

### 3.4 RED 测试

- SceneModel 不可变。
- geometry/label 只在 scene change 重算。
- frame path allocation 防回归测试。
- API 23/28 renderer 选择。
- cold cache PLAYING 显示 placeholder，不补图。
- visual coordinate 与旧实现一致。
- Mini/Detail、zoom、边界、起止空白正确。

### 3.5 验证

- JVM/Robolectric。
- API 23/28 instrumentation（有环境时）。
- Canvas OFF/A benchmark。
- allocation/GC profiler。
- dropped-frame 对照。

### 3.6 出口门禁

- API 23–28 功能完整。
- PLAYING/Pinch 媒体副作用计数为零。
- 稳态无持续可观测 allocation stream。
- A 可一键启用。
- 未修改播放器参数。

### 3.7 回退

退旧 Canvas 仅作为短期开发保险；正式合入后 A 本身就是长期回退。

---

## 阶段 4：RenderNode B 静态场景基础

### 4.1 目标

API 29+ 将稳态帧成本降为时钟估算、translationX 和轻量 overlay。

### 4.2 新增职责

```text
RenderNodeTimelineRenderer.kt
TimelineRendererFactory.kt
RenderNodeFailurePolicy.kt（可合并进 factory/metrics）
```

### 4.3 开发任务

#### 任务 1：共享 Renderer 契约

Canvas 和 RenderNode 使用相同 SceneModel、坐标和 overlay 语义。

#### 任务 2：静态节点记录

记录：

- tick。
- label。
- slot/background。
- 内存 thumbnail。

#### 任务 3：动态覆盖层

固定 playhead 和必要 badge 不进入静态场景平移的错误坐标系。

#### 任务 4：稳态 translation

每帧只：

- clock estimate。
- compute translationX。
- update node transform。
- update overlay。
- metrics/trace。

#### 任务 5：失败回退

- API <29 不加载。
- 初始化/record/install 异常退 Canvas。
- failure 计数和原因可诊断。

### 4.4 RED 测试

- API 分派。
- RenderNode unavailable/failure 确定性退 Canvas。
- static record count 不随稳态帧增长。
- Canvas/RenderNode 坐标和 SceneModel 一致。
- playhead 固定中线。
- renderer release 幂等。
- fallback 不修改 MPV。

### 4.5 验证

- API 29+ instrumentation。
- OFF/A/B 初步 Macrobenchmark。
- Perfetto 确认稳态无 record/rebuild。
- player drop 对照。

### 4.6 出口门禁

- B 功能等价。
- 稳态 scene record 不持续增长。
- 无新增 PLAYING 副作用。
- B 可独立退 A。
- 本阶段仍不把 B 升为默认 Release 路径。

---

## 阶段 5：三屏窗口、双缓冲和原子场景切换

### 5.1 目标

避免 scene 边界同步 rebuild 产生周期性 p99 尖峰。

### 5.2 新增职责

```text
TimelineSceneWindow.kt
TimelineSceneWindowCoordinator.kt
TimelineSceneGeneration.kt
```

### 5.3 开发任务

#### 任务 1：三屏窗口

- 当前屏 + 左一屏 + 右一屏。
- pixel width 绝对上限。
- zoom 放大时缩短时间跨度。

#### 任务 2：半屏 guard

进入 guard 后请求 pending；不等真正出界。

#### 任务 3：pending build

PLAYING 只查询内存并使用 placeholder。

#### 任务 4：原子 swap

- pending 完整 ready。
- 校验 media/scene generation。
- 安全帧边界 swap。
- 中心时间不变。
- old scene 有界释放/复用。

#### 任务 5：快速变化处理

- 快速 Seek。
- 连续 zoom。
- media replacement。
- theme/locale/size change。
- 旧 pending 不得覆盖新 pending。

### 5.4 RED 测试

- window/guard 数学。
- pixel upper bound。
- pending 未 ready 不显示。
- old generation 不 swap。
- swap 前后中心时间一致。
- active immutable。
- rapid seek/zoom/media replacement。
- scene memory 不持续增长。

### 5.5 验证

- Macrobenchmark scene boundary case。
- Perfetto scene build/record/swap。
- p99 周期尖峰检查。
- 长时间窗口切换内存观察。

### 5.6 出口门禁

- 无视觉跳变、空白或重复。
- p99 不与 scene swap 周期相关。
- 旧 pending 不污染新场景。
- graphics/heap 有界。
- B 仍可退 A。

---

## 阶段 6：Thumbnail Repository 硬隔离

### 6.1 目标

统一内存读取、暂停预热、暂停生成、generation、取消和 quiescence，确保 PLAYING/Pinch 的媒体副作用为零。

### 6.2 新增职责

```text
TimelineThumbnailRepository.kt
MediaVersionKey.kt
ThumbnailKey.kt
ThumbnailRequest.kt
ThumbnailGeneration.kt
ThumbnailOperationMetrics.kt
```

### 6.3 开发任务

#### 任务 1：唯一 PLAYING 图片接口

```text
peekMemory(key)
```

纯内存、不阻塞、不触发 miss side effect。

#### 任务 2：暂停态预热/生成

- pause stable debounce `300–500 ms`。
- 单 worker。
- 低优先级。
- disk/SMB/decode 受控。
- slot/scene 定向更新。

#### 任务 3：媒体版本键

- resource identity。
- size/mtime。
- remote id/etag（可用时）。
- transform/generator version。
- zoom/size bucket。

#### 任务 4：取消与 quiescence

- play/seek/pinch/media change generation++。
- 阻止新任务。
- cancel queued/in-flight。
- 后台等待 safe point。
- old result 释放、不提交。
- quiescence 未确认不恢复。

#### 任务 5：来源计数

所有 disk/SMB/decode/screenshot/seek 按 origin 计数和 trace。

### 6.4 RED 测试

- cold cache PLAYING placeholder。
- PLAYING disk/SMB/decode/screenshot/seek 为零。
- pause stable 才启动 worker。
- 快速 pause→play 不启动远程工作或能立即静默。
- Pinch 开始取消 queued/in-flight。
- old media result 不写回。
- 同路径新版本不命中旧 cache。
- cancel/release/media replacement 并发。
- 不持锁执行阻塞 I/O。

### 6.5 验证

- Host fake source deterministic tests。
- instrumentation lifecycle。
- 受控本地媒体暂停填图。
- 获授权后只读 SMB pause-fill/play-resume。
- Perfetto worker 与主播放竞争。

### 6.6 出口门禁

- PLAYING 与 Pinch 四类媒体副作用全部 0。
- worker 真正静默，不只是丢弃 UI 回调。
- generation 正确。
- cache key 能区分媒体版本。
- 主播放器从未用于 thumbnail seek/screenshot。

---

## 阶段 7：自动降级、滞回和事故开关

### 7.1 目标

设备性能不足时让时间线自动退让，并确保不会在模式间抖动。

### 7.2 新增职责

```text
TimelineDegradationController.kt
TimelinePerformanceWindow.kt
TimelineDegradationState.kt
TimelineFeatureSwitches.kt
```

### 7.3 开发任务

#### 任务 1：状态机

```text
Full → NoThumbnailFill → Timeline30 → Minimal → Canvas → OFF
```

#### 任务 2：输入信号

- JankStats。
- deadline miss。
- player/decoder drop。
- timeline frame slice。
- memory/graphics pressure。

#### 任务 3：滞回

- 持续压力才降级。
- 连续稳定 `5–10 s` 才逐级恢复。
- 不因单帧来回切换。

#### 任务 4：事故开关

每一级都能由 QA 独立强制：

```text
THUMBNAIL_FILL_DISABLED
ANIMATION_30HZ
MINIMAL
CANVAS
OFF
```

#### 任务 5：不变量

降级/恢复不得：

- 改 MPV。
- 触发 Seek。
- 启动 thumbnail。
- 执行隐藏全量重绑。
- 破坏 media/scene generation。

### 7.4 RED 测试

- 短尖峰不振荡。
- 持续压力按顺序降级。
- 恢复经过稳定窗口。
- 每一级可独立进入和退出。
- 降级不改变播放器配置。
- media replacement 后状态合理重置。

### 7.5 验证

- synthetic signal tests。
- Macrobenchmark under load。
- memory pressure。
- 60/90/120Hz。
- 4K SMB 与视频掉帧联动。

### 7.6 出口门禁

- 状态机确定性。
- 无抖动。
- 无播放器副作用。
- 一键退 A/OFF 有效。
- 指标和状态可诊断。

---

## 阶段 8：对抗性真机验收与默认路径升级

### 8.1 目标

用同一 APK 的 OFF/A/B 对照和长时间压力测试决定 B 是否能成为 API 29+ 默认路径。

### 8.2 前置条件

- 阶段 0–7 全部通过。
- 独立代码审核无未关闭 Critical/Required。
- 当前 SHA 的 Host、Android、Benchmark 构建通过。
- 获得 5556 或正式目标设备授权。
- 当前 Candidate/Release APK hash 可绑定。
- 测试媒体、SMB 路径和数据边界已核对。

### 8.3 执行顺序

1. 生成当前 SHA Candidate/Release。
2. 记录 APK SHA-256、Native hash、设备和环境。
3. OFF/A/B 轮换顺序运行。
4. 本地 1080p 基线。
5. 本地 4K。
6. 4K SMB 长文件。
7. cold/hot thumbnail cache。
8. pause fill→play。
9. Pinch 1×↔4×。
10. Seek stress。
11. 0.5×/1×/2×/4×。
12. visibility/lifecycle/media replacement。
13. network fault/memory pressure。
14. 2–4 小时 long soak。
15. 独立 Fix Review。
16. 最终验收。

### 8.4 裁定

| 结果 | 决策 |
|---|---|
| B 全部 Gate 通过且优于 A | API 29+ 升级 B，A 保留 |
| A/B 都通过且 B 优势很小 | 评估维护成本，默认路径不自动升级 |
| B jank 好但视频 drop 增量 >0.1pp | B FAIL |
| PLAYING timeline SMB/decode/screenshot/seek 非零 | B 无条件 FAIL |
| 平均值好但 p99 scene-swap 周期尖峰 | B FAIL，返工阶段 5 |
| 低端设备失败 | 先 30Hz/Minimal/窗口缩小，不改视频 |
| B 完整降级仍失败且 trace 指向 UI renderer | 另立 C OpenGL 研究，不混入本 Issue |

### 8.5 默认路径升级条件

只有：

- SLO 全部通过。
- 回退全部有效。
- 当前 Release 证据绑定。
- Web B Fix Review PASS。
- Web A Final Acceptance PASS。

才允许把 B 设为默认并关闭正式 Issue。

---

## 5. 推荐提交切片

| 切片 | 范围 | 默认行为 | 独立回滚 |
|---|---|---|---|
| S0 | Freeze/Issue/可实施性 | 无变化 | 文档/Issue 修订 |
| S1 | OFF/Canvas 模式、metrics、trace、benchmark | 当前 Canvas | 关闭采集 |
| S2 | Policy、Clock、Scheduler、quiescence | 视觉不变 | 退旧编排；Policy 保留 |
| S3 | SceneModel + Canvas A | API 23–28 A | 退旧 Canvas（临时） |
| S4 | RenderNode B 基础 | 默认仍 A | B→A |
| S5 | 三屏、pending、swap | B QA/灰度 | B→A |
| S6 | Thumbnail Repository | B QA/灰度 | 禁用 fill / B→A |
| S7 | 自动降级 | B 灰度 | 30Hz/Minimal/A/OFF |
| S8 | 真机证据和默认升级 | Gate 后 B | A/OFF |

不要把多个独立风险切片合成一个巨型 PR。

---

## 6. 每个切片的完成报告

必须包含：

```text
REAL BASELINE
- repository
- branch
- base SHA
- current HEAD
- origin HEAD
- working tree

APPROVED SCOPE
- stage/slice
- in-scope
- non-goals

CHANGES
- changed files
- purpose
- explicit non-changes

TDD
- RED command/result
- GREEN command/result

VERIFICATION
- targeted tests
- full tests
- benchmark compile/run
- lint/static
- build/APK
- diff check

INDEPENDENT REVIEW
- findings
- remediation
- retest

EVIDENCE LIMITS
- host/runtime/device/SMB/release

GIT STATE
- status
- commit/push executed or not

FINAL STATUS
```

未运行写 `NOT_RUN`；外部条件缺失写 `EXTERNAL_BLOCKED`；不得用历史结果填充。

---

## 7. 强制停止条件

出现任一项立即停止：

- 真实 HEAD 变化导致架构重叠。
- 新三级风险或 Freeze 冲突。
- 需要修改 MPV 解码/输出/cache/Surface。
- 需要未授权设备、SMB、凭证或用户媒体操作。
- 需要操作 5555。
- PLAYING/Pinch zero-side-effect 无法证明。
- in-flight SMB/decode 无可取消边界。
- Benchmark 接入要求大范围构建迁移。
- Host/Android/Native/必需真机门禁失败。
- RenderNode B 只能靠降低视频质量通过。
- 发现范围外 P0/P1。

停止时输出明确阻断和最小下一步，不自动进入下一阶段。

---

## 8. 开发完成定义

- [ ] 阶段 0–8 按门禁完成。
- [ ] API 23–28 Canvas A 完整。
- [ ] API 29+ RenderNode B 完整。
- [ ] PLAYING/Pinch SMB/disk/decode/screenshot/seek 为零。
- [ ] Scene active/pending、generation、cancel、release 正确。
- [ ] 自动降级和回退有效。
- [ ] OFF/A/B 真实设备证据达标。
- [ ] 视频掉帧增量 ≤0.1pp。
- [ ] B jank 增量 ≤0.5pp。
- [ ] deadline miss ≤1%。
- [ ] clock steady error ≤50ms。
- [ ] discontinuity convergence ≤250ms。
- [ ] 无稳定相关 allocation/GC。
- [ ] Crash/ANR/native lifecycle error 为 0。
- [ ] 当前 SHA、APK 和设备 provenance 完整。
- [ ] 独立 Fix Review 与 Final Acceptance 均通过。
- [ ] 5555、SMB 配置和用户媒体边界未被破坏。
