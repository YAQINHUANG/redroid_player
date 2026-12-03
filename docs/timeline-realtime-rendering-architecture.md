# 播放中实时渲染时间线低干扰架构设计

> **文档状态：** 架构冻结候选（Freeze Candidate）
> **适用项目：** `YAQINHUANG/redroid_player`
> **来源依据：** 《播放中实时渲染时间线且不影响视频播放性能：深度研究与对抗性审核报告》
> **报告使用的已知基线：** `263157189edef50f07e31b7937ee3f7b86d0fb74`
> **重要限制：** 该 SHA 只是报告绑定的已知基线。任何实施、审核或验收都必须重新确认真实分支、远端 HEAD、工作区和相关源码；本文件不声明当前代码或当前设备已经达到性能门槛。

---

## 1. 文档目的

本文件把研究报告中的架构判断整理为可冻结、可实现、可测试、可回滚的系统设计。

目标不是证明时间线“完全没有性能开销”，而是建立以下可验证的产品合同：

> **视频播放具有不可抢占的性能优先级；时间线只能消费严格受控、可测量、可自动降级的 UI/GPU 预算。**

系统必须保证：

1. 视频持续播放时，Mini Timeline 和 Detail Timeline 可以连续更新。
2. 时间线不得成为视频掉帧、音画不同步、SMB 读取竞争、主线程卡顿、RenderThread/GPU 周期尖峰或 GC 抖动的来源。
3. 时间线资源不足时，优先降级时间线，不得降低视频画质、修改硬解路径、改变 MPV 缓存或牺牲播放稳定性。
4. API 23–28 有稳定 Canvas 回退；API 29+ 使用 RenderNode 主候选路径。
5. 所有性能结论必须通过 OFF/A/B 同设备对照证明，而不是根据代码结构或主观观感推断。

---

## 2. 范围与非目标

### 2.1 本架构包含

- 播放器位置锚点适配。
- 时间线单调时钟外推与重锚。
- VSYNC 驱动的显示帧调度。
- 静态时间线场景建模、缓存、窗口和原子切换。
- Canvas 与 RenderNode 两条渲染路径。
- 固定播放头和轻量时间徽标覆盖层。
- 缩略图内存命中、暂停态生成和 generation 取消。
- PLAYING/Pinch 热路径副作用防火墙。
- 性能指标、违规计数、trace 和自动降级。
- API 兼容、生命周期、错误处理和回退。

### 2.2 本轮明确排除

- OpenGL/EGL 时间线重写。
- 独立时间线 Surface、第二套 GPU render loop 或新图形线程。
- 修改 MPV video output、decoder、hardware decode、demux、cache 或视频 Surface。
- 使用主播放器执行 `seek → screenshot → seek back` 生成缩略图。
- PLAYING 状态因缩略图缺失触发磁盘、SMB、解码或截图。
- Pinch 期间 Seek、截图、解码、SMB I/O 或隐藏全量 UI 重绑定。
- 为通过性能测试而降低视频画质、关闭硬解或缩小播放缓存。
- 把 Host、模拟器、Redroid、Debug APK 或历史 APK 当作实体设备 Release PASS。

---

## 3. 事实、推断与待验证边界

### 3.1 报告已有证据支持的方向

报告基于同一已知 SHA 的既有审计，支持以下方向：

- 播放器精确位置可作为时间锚点。
- 两次播放器回调之间可使用单调时钟平滑外推。
- UI 更新已有按显示帧合并的基础。
- 播放期间不应持续生成缩略图。
- Pinch 已存在取消或隔离媒体任务的基础。
- `TimelineStripView.onDraw()` 同时绘制刻度、文本、缩略图、播放头和徽标，是主要剩余性能热点。

这些结论可作为设计输入，但正式实现前必须重新绑定真实 HEAD、文件和测试。

### 3.2 不能由报告直接证明的事项

本文件不得据此宣称：

- 当前 HEAD 已经满足 jank、deadline miss 或视频掉帧门槛。
- 当前实现稳态没有对象分配或 GC。
- 当前 Pinch 已经证明 in-flight SMB/解码真正静默。
- RenderNode 在目标设备上一定优于 Canvas。
- 当前 4K SMB 播放成功等于时间线 ON/OFF 性能通过。
- 当前 Debug 或历史 APK 等于 Release 验收通过。

### 3.3 正式实施前必须重新确认

- 真实仓库、分支、HEAD、origin、working tree。
- API 最低版本及当前 Gradle/AGP/Kotlin/AndroidX 兼容性。
- 时间线 View、Controller、worker、cache 和诊断代码的真实调用链。
- RenderNode 记录、安装、平移和销毁的线程与生命周期。
- 现有取消语义是否只是“丢弃旧结果”，还是能证明 in-flight I/O/解码到达静默点。
- Macrobenchmark、JankStats 和 Perfetto 的实际接入方式。

---

## 4. 架构决策摘要

| 路线 | 角色 | 决策 |
|---|---|---|
| OFF | 时间线完全关闭的播放性能基线与事故回退 | 必须长期保留 |
| A：Canvas 深度优化 | API 23–28、兼容路径、紧急回退 | 必须实现并长期保留 |
| B：RenderNode 静态场景缓存 + GPU 位移 | API 29+ 主候选 | 推荐主方案 |
| C：OpenGL / 独立 Surface | B 完整实施仍无法达标后的二线研究 | 本轮不实施 |

### 4.1 选择 B 的原因

时间线的主要视觉内容在正常播放时并不变化：刻度、标签、缩略图槽和已有缩略图是静态场景；真正持续变化的是“场景相对固定播放头的横向位移”。

因此正确的问题建模是：

```text
不是：每一帧重新生成时间线
而是：静态场景复用 + 每帧更新 translationX + 轻量播放头覆盖
```

RenderNode 能记录绘制命令并更新节点变换，符合该模型。Canvas 路径继续复用同一 SceneModel，保证 API 23–28 和紧急回退。

### 4.2 不选择 C 的原因

OpenGL/独立 Surface 会引入 EGL context、texture atlas、buffer queue、render thread、fence、z-order、context loss 和 GPU driver 差异。当前问题尚不足以证明需要新建第二套图形流水线。C 只有在 B 已完整实现、媒体副作用已完全隔离、自动降级仍失败，并且 Perfetto 明确指向 Android UI renderer 上限后才允许另立项目。

---

## 5. 全局硬契约

### 5.1 视频优先合同

- 时间线优化失败时，只允许时间线降级。
- 不得修改视频输出、解码器、硬件解码、播放 Surface、demux 或缓存参数。
- 不得以降低视频质量换取时间线流畅。
- 视频掉帧增量超过门槛时，即使时间线 UI 更流畅，方案仍失败。

### 5.2 PLAYING 热路径合同

在 PLAYING 状态的时间线显示帧热路径中，以下操作必须为零：

| 操作 | 允许值 |
|---|---:|
| 时间线来源 SMB open/read/bytes | 0 |
| 磁盘缩略图 cache lookup | 0 |
| 视频缩略图解码 | 0 |
| MPV screenshot / frame grab | 0 |
| 时间线触发 Seek | 0 |
| 数据库查询 | 0 |
| 阻塞 Future、`join()`、latch 等待 | 0 |
| 每帧创建 coroutine/thread | 0 |
| 可避免的持续对象分配流 | 不允许 |

正常帧只允许：

1. 读取不可变或快照状态。
2. 使用 `frameTimeNanos` 估算显示位置。
3. 计算横向像素位移。
4. 更新场景 transform。
5. 绘制固定播放头和极轻量覆盖层。
6. 更新内存计数器或受控 trace。

### 5.3 Pinch 合同

Pinch 手势从进入到结束期间：

- Seek = 0。
- screenshot = 0。
- decode = 0。
- SMB I/O = 0。
- 隐藏全量 UI rebind = 0。
- 旧 generation 结果不得写回当前场景。
- 取消必须异步完成，不得在主线程阻塞等待。
- 手势结束后只允许一次必要的正式场景刷新。

### 5.4 兼容与回退合同

- API 23–28 强制 Canvas A。
- API 29+ 可以选择 RenderNode B。
- RenderNode 初始化、记录或运行失败时，必须确定性退 Canvas。
- OFF、Canvas、RenderNode、30Hz、Minimal、NoThumbnailFill 必须可独立控制。
- 回退不需要修改 MPV 或重新安装另一套播放器内核。

---

## 6. 系统上下文

```mermaid
flowchart LR
    MPV["MPV / 视频解码路径"] -->|"只读位置锚点、状态、倍速"| ADAPTER["PlayerClockAdapter"]
    ADAPTER --> CLOCK["TimelineClock"]
    CLOCK --> SCHED["TimelineFrameScheduler / VSYNC"]
    SCHED --> POS["估算显示位置"]
    POS --> RENDERER["TimelineRenderer"]
    RENDERER --> STATIC["静态场景层"]
    RENDERER --> OVERLAY["固定播放头 / 轻量徽标"]
    STATIC --> DISPLAY["Android UI / RenderThread / SurfaceFlinger"]
    OVERLAY --> DISPLAY

    MEM["Thumbnail Memory Cache"] --> BUILDER["TimelineSceneBuilder"]
    BUILDER --> STATIC

    PAUSE["PAUSED stable"] --> WORKER["单 Thumbnail Worker"]
    WORKER --> MEM

    SMB["SMB / 文件读取"] --> MPV
    SMB -. "PLAYING 与 Pinch 禁止时间线访问" .-> WORKER

    POLICY["PlaybackHotPathPolicy"] -. "拒绝违规操作" .-> WORKER
    POLICY -. "拒绝违规操作" .-> RENDERER
    METRICS["TimelineMetrics"] <-->|"计数 / trace / state"| SCHED
    METRICS <-->|"计数 / trace / state"| BUILDER
```

---

## 7. 核心组件与职责

### 7.1 `PlayerClockAdapter`

**职责：** 把 MPV 的只读状态转换为时间线可消费的锚点事件。

输入：

- 精确位置。
- 播放/暂停/缓冲/Seek 状态。
- 播放倍速。
- 媒体代次。
- discontinuity。

输出：

- `PositionAnchor`。
- `PlaybackStateSnapshot`。
- `DiscontinuityReason`。

禁止：

- 修改播放器属性。
- 主动 Seek。
- 截图。
- 为时间线改变解码或缓存配置。

### 7.2 `TimelineClock`

**职责：** 在可信播放器锚点之间，使用单调时间估算显示位置。

必须处理：

- PLAYING 正常外推。
- PAUSED/BUFFERING 冻结。
- Seek、倍速改变、媒体替换和生命周期长暂停后的失效。
- 新可信锚点到达时重锚。
- 异常大时间差时停止盲目外推。

### 7.3 `TimelineFrameScheduler`

**职责：** 与显示 VSYNC 对齐，保证一次 VSYNC 最多一次时间线更新。

必须：

- View 可见且 PLAYING 时启动。
- View hidden、detached、Activity stopped、媒体 release 或 OFF 时停止。
- 不使用独立 16 ms timer。
- 支持显示刷新率和 30Hz 降级节奏。
- 不在每一帧创建新 coroutine/thread。

### 7.4 `TimelineSceneModel`

**职责：** 表示不可变静态时间线场景。

建议包含：

- 媒体版本键。
- scene generation。
- zoom bucket。
- viewport、timeline height。
- 场景开始/结束时间。
- 刻度位置与样式。
- 已缓存的标签文本。
- 缩略图槽位置。
- 内存命中的图片引用或 placeholder。
- 样式版本、主题、locale。
- 场景像素宽度和内存预算。

active scene 安装后不可被 worker 修改。

### 7.5 `TimelineSceneBuilder`

**职责：** 在非播放帧热路径准备 SceneModel。

PLAYING 时只允许：

- 查询内存缩略图。
- 使用 placeholder。
- 计算纯 CPU 几何和文本缓存。

PLAYING 时禁止：

- 磁盘 cache lookup。
- SMB I/O。
- 视频 decode。
- screenshot。
- 主播放器 Seek。

### 7.6 `TimelineRenderer`

共享渲染接口，Canvas 和 RenderNode 使用同一 SceneModel。

```kotlin
interface TimelineRenderer {
    fun installScene(scene: TimelineSceneModel)
    fun setContentTranslationX(px: Float)
    fun updatePlayhead(positionMs: Long)
    fun setVisible(visible: Boolean)
    fun release()
}
```

### 7.7 `CanvasTimelineRenderer`

**适用：** API 23–28 以及 B 的紧急回退。

要求：

- scene geometry、标签、slot 预计算。
- frame path 只执行机械式绘制。
- `Rect`、`RectF`、Path、Paint 等复用。
- 时间徽标按显示精度节流，例如显示到秒时最多每秒重算字符串。
- 禁止帧内 map/filter/list-copy/string formatting。
- 只引用内存图片。

### 7.8 `RenderNodeTimelineRenderer`

**适用：** API 29+。

结构：

- 静态内容 RenderNode：刻度、标签、缩略图槽、内存缩略图。
- 动态覆盖：固定播放头和必要徽标。
- 正常播放帧只更新静态节点 `translationX` 和覆盖层。
- scene 变化时才 record，不得每帧 record。

必须记录：

- record count/time。
- install count/time。
- swap count/time。
- RenderNode failure/fallback count。

### 7.9 `SceneWindowCoordinator`

**职责：** 管理 active/pending scene、三屏窗口、guard 和原子 swap。

- active scene：当前屏幕使用，安装后不可变。
- pending scene：后台准备，未完整 ready 前不能显示。
- 进入 guard 区时开始构建 pending。
- 安全帧边界原子交换。
- 旧 generation pending 永远不能覆盖新场景。

### 7.10 `TimelineThumbnailRepository`

```kotlin
interface TimelineThumbnailRepository {
    fun peekMemory(key: ThumbnailKey): Thumbnail?
    suspend fun prewarmFromDisk(keys: List<ThumbnailKey>)
    suspend fun generateWhenAllowed(
        request: ThumbnailRequest,
        generation: Long
    )
}
```

硬边界：

- `peekMemory()` 是 PLAYING frame path 唯一允许的图片接口。
- `prewarmFromDisk()` 不得由显示帧调用。
- `generateWhenAllowed()` 只能在允许状态、单 worker、低优先级下运行。
- 主播放器永远不是 thumbnail worker。

### 7.11 `PlaybackHotPathPolicy`

```kotlin
interface PlaybackHotPathPolicy {
    fun assertCanSeek(origin: OperationOrigin)
    fun assertCanDecodeThumbnail(origin: OperationOrigin)
    fun assertCanReadRemote(origin: OperationOrigin)
    fun assertCanReadDisk(origin: OperationOrigin)
    fun assertCanCaptureFrame(origin: OperationOrigin)
}
```

行为：

- Test/QA：违规直接使测试失败。
- Release：拒绝违规操作，增加 violation counter，不让 assertion 造成用户崩溃。

### 7.12 `TimelineMetrics`

负责低开销内存聚合：

- timeline frame count/total/max。
- scene build/record/install/swap。
- thumbnail memory hit/miss。
- disk read、decode、screenshot。
- timeline seek。
- timeline SMB open/read/bytes。
- clock error。
- current renderer、zoom、play state、scene state。
- violation count。
- degradation transitions。

### 7.13 `TimelineDegradationController`

控制降级链：

```text
Full → NoThumbnailFill → Timeline30 → Minimal → Canvas → OFF
```

使用 deadline miss、jank、播放器掉帧和 timeline frame slice 作为主信号；使用滞回避免振荡。

---

## 8. 时间模型

### 8.1 外推公式

设：

- `Pa`：播放器锚点位置。
- `Ta`：锚点单调时间。
- `Tf`：当前 VSYNC 时间。
- `v`：播放倍速。

正常 PLAYING 稳态：

\[
P_f=P_a+(T_f-T_a)\cdot v
\]

### 8.2 不允许继续外推的条件

以下任意条件出现，立即冻结或失效预测：

- pause。
- buffering。
- seek/discontinuity。
- media replacement。
- speed changed。
- lifecycle 长暂停或异常大时间差。
- 当前锚点 generation 与媒体 generation 不一致。
- 播放器明确提供新可信锚点。

### 8.3 重锚规则

- 新锚点必须携带媒体 generation。
- 旧媒体锚点不得更新当前时间线。
- Seek 后第一条可信位置立即成为新锚点。
- 倍速改变时，不从旧倍速继续积分。
- 稳态误差超过容忍区时直接吸附新锚点，不做长时间视觉追赶。

---

## 9. 交互与状态模型

### 9.1 播放状态

```text
IDLE
LOADING
PLAYING
PAUSED
SEEKING
BUFFERING
RECONNECTING
ERROR
RELEASED
```

### 9.2 时间线交互状态

```text
HIDDEN
IDLE_PLAYING
IDLE_PAUSED
SCRUBBING
PINCHING
AWAITING_EXACT_SEEK
SCENE_BUILDING
SCENE_SWAPPING
DEGRADED
RELEASED
```

### 9.3 操作许可矩阵

| 操作 | PLAYING | PAUSED stable | SCRUB | PINCH | SEEKING/BUFFERING |
|---|---:|---:|---:|---:|---:|
| 内存 thumbnail peek | 允许 | 允许 | 允许 | 允许 | 允许 |
| 磁盘 thumbnail prewarm | 显示帧禁止 | 后台允许 | 延后 | 禁止 | 延后 |
| SMB thumbnail I/O | 禁止 | 受控后台允许 | 禁止 | 禁止 | 禁止 |
| thumbnail decode | 禁止 | 单 worker 允许 | 禁止 | 禁止 | 禁止 |
| 主播放器 thumbnail Seek | 永久禁止 | 永久禁止 | 永久禁止 | 永久禁止 | 永久禁止 |
| 用户最终 Seek | 用户操作结束后 | 允许 | 松手后一次 | 禁止 | 由状态机管理 |
| scene pure build | 允许后台 | 允许后台 | 允许纯计算 | 只保留临时画面 | 允许纯计算 |
| scene disk/network fill | 禁止 | 受控允许 | 禁止 | 禁止 | 禁止 |
| placeholder | 允许 | 允许 | 允许 | 允许 | 允许 |

---

## 10. 场景窗口与双缓冲

### 10.1 三屏窗口

设：

- `Wv`：viewport 宽度。
- `ρ`：当前 `px/second`。
- `L`、`R`：左右预留 viewport 数。

第一版：

```text
L = 1
R = 1
```

缓存像素宽度：

\[
W_c=W_v(1+L+R)=3W_v
\]

覆盖时间：

\[
T_c={W_c\over\rho}
\]

### 10.2 Guard

建议第一版：

```text
g = 0.5 viewport
```

当可见窗口距离 active scene 边界不足半屏时，开始准备 pending scene。

### 10.3 像素上限

```text
cacheWidthPx <= min(viewportWidthPx × 3, MAX_TIMELINE_CACHE_WIDTH_PX)
```

缩放放大时缩短时间跨度，不扩大缓存像素到无界。

### 10.4 原子交换

```mermaid
sequenceDiagram
    participant F as FrameScheduler
    participant A as ActiveScene
    participant B as PendingScene
    participant M as MemoryThumbnailCache

    F->>A: 持续更新 translationX
    F->>F: 检测进入 guard
    F->>B: 请求下一窗口 SceneModel
    B->>M: 仅 peekMemory
    M-->>B: 图片或 placeholder
    B-->>F: 完整 ready + generation
    F->>F: 校验媒体/scene generation
    F->>B: 安全帧边界 install/swap
    F->>A: 释放或复用旧场景
```

必须保证：

- pending 未 ready 不可显示。
- swap 前后屏幕中心时间不变。
- 旧 generation 永不提交。
- active 不被后台修改。
- 旧场景资源有界释放或复用。

---

## 11. 缩略图缓存与键

### 11.1 媒体版本键

```text
MediaVersionKey =
    canonicalResourceId
  + fileSize
  + modificationTime
  + remoteFileId/etag（可获得时）
  + transformVersion
```

### 11.2 Thumbnail 键

```text
ThumbnailKey =
    MediaVersionKey
  + targetTimestampBucket
  + targetWidthBucket
  + targetHeightBucket
  + rotation
  + generatorVersion
```

连续 Pinch 不得把精确 zoom 浮点数直接作为 key；使用有限尺寸桶。

### 11.3 Scene 键

```text
TimelineSceneKey =
    MediaVersionKey
  + zoomBucket
  + viewportWidth
  + timelineHeight
  + locale/timeLabelFormat
  + theme/styleVersion
```

### 11.4 填充状态机

```text
PLAYING
  ├─ memory hit  → 显示
  └─ memory miss → placeholder + 记录缺失

PAUSED stable 300–500 ms
  ├─ 读取缺失队列
  ├─ low-priority single worker
  ├─ disk/SMB/decode（受控）
  ├─ 写入 cache
  └─ 仅刷新对应 slot 或下一场景

PLAY / SEEK / PINCH / MEDIA CHANGE
  ├─ generation++
  ├─ 阻止新任务
  ├─ cancel queued/in-flight
  ├─ 等待 cancellation-safe point（异步）
  └─ 旧结果禁止提交 UI
```

`300–500 ms` 是报告建议的 debounce 设计值，正式冻结可在目标设备校准，但不得改成 pause 即刻启动远程工作。

---

## 12. 并发、generation 与生命周期

### 12.1 Generation 维度

至少区分：

- media generation。
- scene generation。
- thumbnail request generation。
- interaction/gesture epoch。
- lifecycle generation（必要时）。

任务提交和回调提交都必须重新检查 generation。

### 12.2 取消语义

必须区分：

1. queued：尚未开始。
2. entered command gate：已进入串行命令门。
3. seek issued：命令已发送。
4. decode in-flight：解码已开始。
5. SMB read in-flight：远程读取已开始。
6. callback pending：资源工作已完成，只剩 UI 回调。

“旧结果不写回”只能解决第 6 类，不等同于第 3–5 类真正静默。Pinch 和 PLAYING 合同要求对正在执行的媒体副作用有可证明的停止或等待边界。

### 12.3 锁规则

- active scene 不允许可变共享集合。
- 不持有应用锁执行磁盘、SMB、decode 或可能阻塞的播放器命令。
- generation 校验和实际受保护命令之间不能存在可交错窗口。
- 取消等待必须在后台线程，主线程不执行 latch/join。
- release 与 cancel 必须幂等。

### 12.4 生命周期

以下事件必须停止 scheduler、取消任务并失效旧回调：

- View hidden。
- View detached。
- Activity stopped/destroyed。
- media replacement。
- player release。
- renderer fallback。
- OFF mode。

---

## 13. Canvas A 设计

### 13.1 静态与动态拆分

静态：

- 时间刻度。
- 刻度标签。
- 缩略图槽。
- 内存已有缩略图。
- 背景和分隔。

动态：

- 固定播放头。
- 必要时间徽标。
- 极轻状态指示。

### 13.2 热路径规则

Canvas frame 不得：

- 重新规划全部 slot。
- 重新格式化全部 label。
- 创建临时 List、Map、Rect、RectF、Path、String。
- 查询 cache 以外的任何存储。
- 启动 worker 或 coroutine。

### 13.3 触发重建的事件

- 媒体版本变化。
- zoom bucket 变化。
- viewport 或 timeline height 变化。
- theme/style/locale 变化。
- active scene 出 guard。
- 缩略图在允许状态下补齐，且只更新必要场景。

---

## 14. RenderNode B 设计

### 14.1 图层

```mermaid
flowchart TB
    STATIC["静态 RenderNode\n刻度 / labels / slots / thumbnails"]
    X["translationX"]
    OVERLAY["轻量 overlay\n固定播放头 / badge"]
    STATIC --> X
    X --> COMPOSE["RenderThread / GPU 合成"]
    OVERLAY --> COMPOSE
```

### 14.2 稳态帧

```text
onVsync(frameTimeNanos)
  → clock.estimatePositionMs()
  → compute translationX
  → activeNode.translationX = value
  → update lightweight overlay
  → metrics/trace
  → return
```

### 14.3 Record 条件

仅当 SceneModel 变化时 record：

- 新媒体。
- 新 scene window。
- zoom bucket。
- 尺寸/主题/locale。
- 允许状态下缩略图补齐后重建 pending。

不得每帧 record。

### 14.4 失败处理

- API <29：不加载 B。
- record/install 异常：记录一次失败并退 A。
- graphics memory 压力：缩小窗口或退 Minimal/A。
- 持续 jank/video drop：自动降级。
- B 失败不得修改 MPV 参数。

---

## 15. 自动降级与滞回

### 15.1 降级顺序

```text
Full
  ↓
NoThumbnailFill
  ↓
Timeline30
  ↓
Minimal
  ↓
Canvas
  ↓
OFF
```

### 15.2 触发信号

主要信号：

- deadline miss。
- JankStats jank。
- player dropped frame / decoder dropped frame。
- timeline frame slice。
- 内存/graphics resource 压力。

不使用跨设备不可比的固定“GPU > 80%”作为核心规则。

### 15.3 滞回

- 短暂单帧尖峰不立即恢复或反复切换。
- 压力持续达到观察窗口后才降级。
- 连续稳定 5–10 秒后才逐级恢复。
- 恢复必须逐级，不允许从 OFF 一帧跳回 Full。

### 15.4 降级不变量

- 不改变视频解码、输出或缓存。
- 不触发 Seek。
- 不启动缩略图工作。
- 不执行隐藏全量 UI rebind。
- 当前媒体 generation 和 scene 一致。

---

## 16. 可观测性

### 16.1 Frame state

至少标记：

```text
timeline_renderer = off/canvas/rendernode
timeline_mode = mini/detail
timeline_zoom = 1x/2x/4x
media_source = local/smb
play_state = playing/paused/seeking/buffering
thumbnail_worker = idle/running/cancelling
scene_state = stable/building/swapping
playback_speed = value
degradation_level = full/no_thumb/30hz/minimal/canvas/off
```

### 16.2 Trace sections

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

### 16.3 指标

- frame duration p50/p90/p95/p99。
- jank 和 deadline missed。
- player/decoder dropped frame。
- A/V sync。
- steady clock error。
- discontinuity convergence。
- scene build/record/swap。
- allocation/GC。
- timeline scene memory。
- thumbnail cache memory。
- timeline-origin disk/SMB/decode/screenshot/seek。
- degradation transitions。

### 16.4 脱敏

结果不得保存：

- SMB 用户名、密码。
- 完整真实根路径。
- 真实媒体文件名。
- 设备或网络敏感信息。

使用 sample ID、source type 和路径哈希。

---

## 17. 错误处理

| 故障 | 处理 |
|---|---|
| 内存 thumbnail miss | 显示 placeholder，PLAYING 不补图 |
| scene pending 未完成 | 继续使用 active，不显示半成品 |
| old generation 回调 | 释放资源，不提交 UI |
| RenderNode record/install 失败 | 记录失败，退 Canvas |
| scene swap 超预算 | 保持 active，降低复杂度或退 A |
| graphics memory 压力 | 缩小窗口、Minimal、Canvas、OFF |
| Pinch quiescence 未确认 | 保持媒体工作禁用，不恢复填图 |
| 时间锚点失效 | 冻结播放头，等待新可信锚点 |
| SMB/thumbnail 失败 | 不影响主播放器；保持 placeholder |
| metrics/trace 不可用 | 不影响播放；标记证据缺失，不伪造 PASS |

---

## 18. 项目安全与设备边界

- `192.168.192.159:5555` 永远只读，任何安装、停止应用、清数据、改配置、写媒体均禁止。
- `192.168.192.159:5556` 只有在明确授权后测试。
- 用户媒体不得静默删除、覆盖、移动或改写。
- SMB 凭证、路径和跨根行为必须保护。
- 不得为测试清除既有 SMB 配置。
- Native/JNI 生命周期、锁、generation、取消和错误码不得弱化。
- ADB 自动化不等于人工 Pinch；Redroid 不等于实体 Android；Debug 不等于 Release。

---

## 19. 性能 SLO 与发布门槛

以下是项目候选 SLO，必须通过真实设备 OFF/A/B 验证；不是当前 PASS：

| 指标 | 门槛 |
|---|---:|
| B ON 相比 OFF 的 jank 增量 | ≤ 0.5 个百分点 |
| missed/deadline frame 比例 | ≤ 1% |
| 视频掉帧率相对增量 | ≤ 0.1 个百分点 |
| 稳态显示时间误差 | ≤ 50 ms |
| Seek/倍速改变后的重新同步 | ≤ 250 ms |
| PLAYING timeline-origin SMB I/O | 0 |
| PLAYING thumbnail decode | 0 |
| PLAYING screenshot | 0 |
| PLAYING timeline seek | 0 |
| Pinch 内上述操作 | 全部 0 |
| 稳态热路径持续 allocation stream | 不允许 |
| 与时间线稳定相关的 GC | 失败 |
| ANR/Fatal/native lifecycle error | 0 |

`0.5 个百分点`示例：OFF jank 为 `0.8%`，B 上限是 `1.3%`，不是 `0.804%`。

---

## 20. 代码落点候选

以下是职责映射候选，实施前必须重新确认真实 HEAD；文件名可以根据现有风格调整，但职责边界不可重新混回巨型 Controller/View。

### 20.1 现有文件优先复用或缩责

- `TimelineController.kt`：保留编排入口，逐步移出 clock、scene、scheduler、metrics 和 repository 细节。
- `TimelineStripView.kt`：转为渲染容器与手势入口，不再每帧重新生成静态时间线。
- `TimelineCoordinateModel.kt`：复用坐标数学，避免重复模型。
- `TimelineUiFrameCoalescer.kt`：复用“一 VSYNC 最多一次”能力。
- `FilmstripThumbnailWorker.kt`：复用单 worker 和 generation 基础，强化真正 quiescence。
- `ThumbnailMemoryCache.kt`：作为 PLAYING 唯一允许的图片读取层。
- `MpvCommandGate.kt`：复用命令串行和 gesture/media generation，避免校验与执行间竞态。
- 现有诊断模块：复用播放器掉帧、FPS、cache 和状态读取。

### 20.2 新增职责候选

```text
TimelineClock.kt
TimelineFrameScheduler.kt
TimelineSceneModel.kt
TimelineSceneBuilder.kt
TimelineRenderer.kt
CanvasTimelineRenderer.kt
RenderNodeTimelineRenderer.kt
TimelineSceneWindowCoordinator.kt
TimelineThumbnailRepository.kt
PlaybackHotPathPolicy.kt
TimelineMetrics.kt
TimelineDegradationController.kt
```

### 20.3 禁止形成的新耦合

- View 直接访问 SMB 或 disk cache。
- Renderer 直接控制 MPV。
- Clock 触发 thumbnail worker。
- Worker 直接修改 active scene 可变集合。
- Metrics listener 执行持久化或网络。
- Activity 同时承担时钟、场景构建、渲染、I/O 和状态机全部职责。

---

## 21. 架构冻结检查清单

冻结前必须逐项确认：

- [ ] 真实分支、HEAD 和工作区已重新锁定。
- [ ] B 为 API 29+ 主候选，A 为 API 23–28 和回退，C 本轮排除。
- [ ] 播放器是只读时间源，时间线不得修改播放器性能参数。
- [ ] PLAYING 热路径 I/O/decode/screenshot/seek/blocking 为零。
- [ ] Pinch 时间窗相同副作用为零，并区分 stale-result suppression 与真正 quiescence。
- [ ] TimelineClock 失效和重锚规则明确。
- [ ] SceneModel immutable，active/pending 生命周期明确。
- [ ] 三屏窗口、半屏 guard、像素绝对上限明确。
- [ ] Canvas 与 RenderNode 共用 SceneModel。
- [ ] API <29 不加载 RenderNode-only 路径。
- [ ] ThumbnailRepository 状态许可矩阵明确。
- [ ] generation、锁、取消、release 规则明确。
- [ ] 自动降级链和滞回明确。
- [ ] OFF/A/B、JankStats、Macrobenchmark、Perfetto 和播放器掉帧证据明确。
- [ ] 所有性能阈值仍标记为待真实设备证明，而不是当前 PASS。
- [ ] 回退不修改 MPV 解码、输出或缓存。
- [ ] 5555/5556、SMB、媒体和凭证边界明确。

---

## 22. 架构最终裁定

> **采用 B：API 29+ 使用静态时间线场景缓存、RenderNode 记录与 GPU translation；API 23–28 和事故回退使用 Canvas A；固定播放头与轻量徽标独立覆盖。播放器只提供只读可信锚点，显示帧由 VSYNC 驱动；PLAYING 和 Pinch 的时间线媒体副作用严格为零。所有缩略图 I/O、解码、磁盘读取和场景重建退出播放帧热路径，并通过 OFF/A/B 对照、播放器掉帧、Perfetto、JankStats、allocation/GC 和来源计数共同验收。**
