# 播放中实时渲染时间线且不影响视频播放性能：深度研究与对抗性审核报告

## 执行摘要

本报告围绕一个非常具体的工程目标展开：**视频持续播放时，时间线、刻度、缩略图和播放头能够实时更新，但时间线不能成为视频掉帧、音画不同步、SMB 读取竞争、主线程卡顿或 GC 抖动的来源。**

研究结论是：这个目标可以工程化实现，但“完全零性能影响”不是一个可验证的目标。真正应该冻结的是：

> **视频播放具有不可抢占的性能优先级；时间线只能消费一个严格受控、可测量、可自动降级的 UI/GPU 预算。**

在已知 HEAD `263157189edef50f07e31b7937ee3f7b86d0fb74` 上，现有实现的方向大体正确：已有较精确的播放器位置锚点、两次播放器回调之间的单调时钟外推、按显示帧合并刷新、播放期间禁止缩略图生成、双指缩放期间隔离媒体任务等机制。此前代码审计还表明，主要剩余风险集中在 `TimelineStripView.onDraw()`：**正常播放期间，虽然“时间”更新本身很轻，但静态刻度、标签、缩略图等内容仍跟随动态播放头被频繁重绘。** fileciteturn16file0L2-L2 fileciteturn22file0L2-L2 fileciteturn17file0L2-L2 fileciteturn35file0L2-L2

因此，本报告最终裁定仍然是：

**推荐 B：静态时间线场景缓存 + GPU 位移 + 独立播放头覆盖层；A 作为 Android 6–9 及紧急回退路径；C 暂不实施，只作为 B 经真实设备验证仍无法达标后的二线架构。**

核心架构应当变成：

```mermaid
flowchart LR
    MPV["MPV / 视频解码路径"] -->|"位置锚点，只读"| CLOCK["TimelineClock"]
    CLOCK --> SCHED["VSync Frame Scheduler"]
    SCHED --> POS["计算显示位置"]
    POS --> TRANSFORM["更新 timeline translationX"]
    TRANSFORM --> GPU["缓存时间线内容层"]
    GPU --> DISPLAY["SurfaceFlinger / 屏幕"]

    CACHE["内存缩略图缓存"] --> SCENE["Timeline Scene"]
    SCENE --> GPU

    PAUSE["仅暂停状态"] --> WORKER["Thumbnail Worker"]
    WORKER --> CACHE

    SMB["SMB / 文件读取"] --> MPV
    SMB -. "播放期间严禁时间线访问" .-> WORKER
```

Android 的 `Choreographer` 本身就是围绕显示帧节奏调度 UI、动画和绘制工作的，因此时间线更新应跟 VSYNC 协调，而不是运行独立高频 timer。citeturn1view2 Android `RenderNode` 则允许把一组绘制命令记录为独立渲染节点，并对节点应用平移等属性，这正好对应“内容不变，只改变时间线横向位置”的场景；该公开 API 从 Android 10 / API 29 开始可用。citeturn1view1

最重要的架构原则不是 RenderNode 本身，而是以下**硬契约**：

> **PLAYING 状态的时间线帧热路径中，I/O = 0、视频解码 = 0、截图 = 0、Seek = 0、阻塞锁等待 = 0、磁盘缓存读取 = 0；正常帧只允许读取内存状态、计算位置、更新变换和绘制极轻量覆盖层。**

验收也不能只看“看起来不卡”。应做时间线隐藏 A 与新时间线开启 B 的同媒体、同设备、同温度、同播放区间对照，以 JankStats、Macrobenchmark `FrameTimingMetric`、Perfetto/系统 trace、GC/heap allocation、播放器掉帧指标及**时间线来源 SMB I/O 计数器**共同裁决。JankStats 的用途正是把逐帧性能数据与应用状态关联，使“详情时间线 + 4× 缩放 + SMB + 播放中”这种状态可以出现在卡顿记录里，而不是只有一个没有上下文的 jank 百分比。citeturn1view3

推荐冻结的核心门槛为：

| 指标 | 强制验收门槛 |
|---|---:|
| 时间线 ON 相比 OFF 的 jank 增量 | **≤ 0.5 个百分点** |
| missed/deadline frame 比例 | **≤ 1%** |
| 视频掉帧率相对增量 | **≤ 0.1 个百分点** |
| 稳态显示时间误差 | **≤ 50 ms** |
| Seek / 倍速改变后的重新同步 | **≤ 250 ms** |
| PLAYING 时间线主动 SMB I/O | **0** |
| PLAYING 时间线主动视频解码 / 截图 | **0** |
| PLAYING 时间线触发 Seek | **0** |
| Pinch 手势期间上述操作 | **全部 0** |
| 时间线热路径持续对象分配 / 诱发 GC | **不得出现持续性现象** |
| ANR / Fatal / native lifecycle error | **0** |

这些门槛是**本项目建议的产品性能 SLO**，不是 Android 官方给出的通用阈值，也不应声称当前 HEAD 已经达到；必须由下面的 A/B 和长时间压力测试证明。

## 现有实现核验与假设审计

需要首先把“已经有的能力”“此前审计推断”“仍需要实机证明”分开，否则最容易出现一种危险情况：看到代码结构合理，就错误地推导出运行时已经不卡。

已知 Git 提交身份为 `263157189edef50f07e31b7937ee3f7b86d0fb74`。本轮连接 GitHub 时确认该提交存在于 `YAQINHUANG/redroid_player`，提交信息对应 2026 年 8 月 10 日的 UI hotfix；但是本轮研究在工具预算终止前没有重新逐文件展开该 SHA 的完整源码，因此下表的具体时间线实现核验依据主要沿用此前针对同一 HEAD 的代码审计证据。也就是说，**设计判断可以使用，但在正式 Code Review 前仍应让 CI 或 reviewer 重新把这些断言绑定到具体文件/行号。**

| 假设或现状 | 审计结论 | 风险判断 | 正式实施前动作 |
|---|---|---|---|
| 使用播放器精确位置作为时间锚点 | **已有证据**：优先处理 `time-pos/full`，避免粗粒度时间源反复覆盖 | 低 | 保持，不重写播放器时间源 fileciteturn16file0L2-L2 |
| 播放器回调之间通过单调时钟平滑外推 | **已有证据** | 低 | 抽成独立 `TimelineClock`，方便单测和追踪 fileciteturn22file0L2-L2 |
| 更新已经按显示帧进行合并 | **已有证据** | 低 | 改造后继续保持“一 VSYNC 最多一次” fileciteturn17file0L2-L2 |
| 暂停、拖动、Pinch 时不会盲目继续时间外推 | **已有证据** | 中 | 增加状态机断言，特别覆盖 buffering / seeking fileciteturn23file0L2-L2 |
| 播放期间不会持续生成缩略图 | **已有证据** | 极关键，必须保持 | 提升为接口层硬约束，不能只靠调用者约定 fileciteturn35file0L2-L2 |
| Pinch 会取消/隔离时间线媒体任务 | **已有证据** | 低至中 | 加 generation token，任何旧任务完成都不得写回新场景 fileciteturn23file0L2-L2 |
| 当前 `onDraw()` 会绘制刻度、文本、缩略图、播放头和时间 badge | **已有代码审计证据** | **当前首要性能热点** | 拆分静态内容层和动态覆盖层 fileciteturn23file0L2-L2 fileciteturn24file0L2-L2 fileciteturn25file0L2-L2 |
| 绘制/布局热路径存在临时对象创建机会 | **已有代码审计迹象，但必须 profiler 复核实际分配量** | 中 | 先 instrument，再优化；禁止凭代码阅读宣称“GC 已解决” fileciteturn28file0L2-L2 fileciteturn29file0L2-L2 fileciteturn30file0L2-L2 |
| Android 6–9 也必须运行 | 此前项目配置审计显示最低版本覆盖 Android 6 | 影响 B 的兼容实现 | API 29+ RenderNode，API 23–28 Canvas fallback fileciteturn34file0L2-L2 |
| 已有大 SMB 文件播放成功，因此时间线性能没问题 | **不能成立** | 高 | 过去 45.1 GB SMB 播放成功只能证明播放链路，不是时间线 ON/OFF 性能 A/B fileciteturn7file0L2-L2 |

现有设计中最值得保留的是**“播放器是真实时间源，UI 是预测显示器”**这一抽象。

在播放器报告锚点：

\[
P_a = \text{player position at anchor}
\]

系统单调时间：

\[
T_a = \text{anchor monotonic time}
\]

当前 VSYNC 时间：

\[
T_f = \text{frame time}
\]

播放速度：

\[
v = \text{playback speed}
\]

那么正常稳定播放时显示位置可以是：

\[
P_f=P_a+(T_f-T_a)\cdot v
\]

但以下任何条件出现时都不得继续无限外推：

- pause；
- seek/discontinuity；
- buffering；
- media replacement；
- playback speed 改变；
-播放器明确报告新的可信锚点；
- 时间差异常大，说明生命周期或线程暂停。

这里的关键不是追求纳秒级“播放器时间”，而是避免把播放器属性回调频率等同于 UI 动画频率。播放器可以 10 Hz、20 Hz 或不规则地给锚点；UI 则通过显示帧调度在锚点之间平滑移动。`Choreographer` 提供的正是与显示系统帧节奏一致的 callback 模型。citeturn1view2

同时也必须纠正一个容易被忽略的假设：

**“调用 `invalidate()` 很快，所以每帧完整 Canvas 绘制没关系”是不成立的性能论证。**

真正要测的是整条 frame pipeline：

```text
UI frame callback
   ↓
时间位置计算
   ↓
View invalidation / display-list update
   ↓
RenderThread
   ↓
GPU raster / texture sampling
   ↓
SurfaceFlinger composition
   ↓
视频 Surface + UI layer 合成
   ↓
Display
```

即使 UI 线程某段代码只有 0.2 ms，也可能因为层上传、GPU contention、buffer queue、纹理 cache 或 SurfaceFlinger 合成使实际 deadline missed。因此本项目必须把“主线程 CPU 很低”和“视频没有受到影响”作为两个不同命题进行验证。

## 技术方案对比与架构裁定

三条路线的根本区别，不在于它们都“能画时间线”，而在于**每一个播放帧究竟重新做多少工作**。

| 维度 | A：Canvas 深度优化回退 | **B：静态缓存 + GPU 位移** | C：OpenGL / 独立 Surface |
|---|---|---|---|
| 核心思想 | 继续每帧画，但把每次绘制压到最低 | **静态内容只构建一次；播放时只移动场景** | 自己建立 GPU render loop / buffer queue |
| 正常播放 CPU 复杂度 | O(可见 tick + thumbnail) | **近似 O(1) 的位置/transform 更新** | O(1)～O(quad 数)，由自己的 GL renderer 控制 |
| 静态内容重复 raster | 有，除非额外缓存 | **基本避免** | 避免 |
| API 23–28 | **天然支持** | Bitmap/Canvas fallback | 支持 EGL/OpenGL ES |
| API 29+ | 支持 | **RenderNode 最匹配** | 可结合 Surface/SurfaceControl |
| 对 MPV 播放器侵入 | 很低 | **很低** | 中到高 |
| 生命周期复杂度 | 低 | 中 | **高** |
| GPU/Surface 同步风险 | 低 | 低至中 | **高** |
| 内存成本 | 低到中 | 中，可严格封顶 | 中到高，通常要多 buffer |
| 工程工作量 | 小 | **中** | 大 |
| 出问题回滚 | 简单 | **简单，可退 A** | 复杂 |
| 作为当前主方案 | 否 | **是** | 否，后备研究路线 |

**方案 A：Canvas 优化回退。**

实施步骤应该是先把目前 `TimelineStripView` 的 frame path 做到“机械式绘制”：

1. tick 位置、label 文本、thumbnail slot 布局在 scene 变化时预计算；
2. `Rect`、`RectF`、slot descriptor、时间字符串等对象复用；
3. 播放帧内禁止 map/filter/list-copy/string formatting；
4. 已有缩略图只从内存直接引用；
5. 时间 badge 不必每个 VSYNC 格式化，显示到秒时最多每秒重新生成文字；
6. 使用 `postOnAnimation` / `Choreographer` 节奏，而不是自有 16 ms timer；
7. View 不可见、window detached、timeline collapsed 时 frame callback 必须注销。

其优势是兼容 Android 6，改动风险最低。缺陷也很明显：即使没有对象分配，tick、文字、bitmap 的 Canvas 调用数量仍然随可见元素数量线性增长。对低端设备、4K 视频、高刷新率和 GPU 较忙场景，A 的性能余量最小。

其**设计预算而非实测值**可以设成：正常播放时 timeline 自身 UI-thread slice p95 目标低于约 `0.5 ms`，不得出现持续 allocation；如果完整 Canvas 仍长期超过这个预算，就不继续在 A 上做微优化，直接让 API 29+ 进入 B。

**方案 B：静态时间线缓存 + GPU 位移。**

这是本项目最符合问题结构的方案。

时间线可以拆成：

```mermaid
flowchart TB
    STATIC["静态内容层<br/>刻度 / labels / thumbnail slots / thumbnails"]
    DYNAMIC["动态覆盖层<br/>固定播放头 / 必要的时间 badge"]
    X["translationX"]
    STATIC --> X
    X --> COMPOSE["GPU / RenderThread 合成"]
    DYNAMIC --> COMPOSE
    COMPOSE --> SCREEN["Timeline View"]
```

对 API 29+，静态层使用 `RenderNode` 非常合适。RenderNode 是 Android 图形系统公开的渲染节点抽象，可记录 drawing commands，并具有 translation 等变换属性；这意味着内容不变时没有必要重新提交所有刻度、文字、缩略图绘制命令。citeturn1view1

播放帧变成：

```text
onFrame(frameTimeNanos)
    ↓
TimelineClock.estimate(frameTimeNanos)
    ↓
pixelOffset = timeDelta × pxPerSecond
    ↓
activeTimelineNode.translationX = -pixelOffset
    ↓
更新极轻量 playhead overlay
    ↓
return
```

而不是：

```text
计算所有可见 tick
→ 格式化 tick 文本
→ 计算每个 thumbnail rect
→ drawBitmap N 次
→ drawLine N 次
→ drawText N 次
→ draw playhead
```

B 的主要成本不再是 frame CPU，而是：

- 缓存场景占用 GPU/graphics memory；
- 场景窗口越界时要重新构建；
- zoom、theme、尺寸变化时需要重录静态内容；
- RenderNode 兼容路径要与 Android 6–9 保持一致；
- 如果 rebuild 不受控，仍可能在边界处制造大帧。

因此 B 的关键不是“用了 RenderNode 就不卡”，而是**双缓冲 + 有界缓存 + rebuild 不进入播放帧关键路径**。

对 API 23–28，不能假定公开 RenderNode 接口可用，应保持 A 路径，或者把静态场景 raster 成尺寸严格受控的 bitmap，再对 bitmap 做 Canvas translation。API 29+ 才采用公开 RenderNode 快速路径。citeturn1view1

**方案 C：OpenGL / 独立 Surface 重写。**

理论上它可以做到最高自由度：tick 和 thumbnail 做纹理 atlas，全部使用 quad，播放时修改一个 matrix，甚至完全在单独 render thread 驱动。

但这个方案解决的问题远远超出了当前需求。

它将引入：

```text
EGL context
GL resource lifecycle
texture atlas
buffer queue
Surface lifecycle
render thread
fence / synchronization
z-order / alpha composition
device-specific GPU driver behaviour
context loss recovery
与视频 Surface 的合成关系
```

真正危险的是，当前视频本身已经占有一个对时序非常敏感的 Surface/解码/合成链路。为一个高度只有几十到几百像素的时间线增加另一套独立图形流水线，可能把一个“Canvas 重画稍重”的问题升级成“两个 Surface producer 的生命周期和 GPU scheduling 问题”。

C 只有在以下证据同时成立后才值得启动：

> B 已按照本报告架构实施；RenderNode scene rebuild 已隔离；thumbnail I/O 已完全退出播放热路径；A/B 性能测试仍在目标设备上显著超过门槛；Perfetto 明确证明瓶颈来自现有 Android UI renderer 而不是 MPV、GPU 饱和或 SMB。

否则 C 属于过度架构。

因此最终架构关系建议冻结如下：

```mermaid
classDiagram
    class PlayerClockAdapter {
        +onPositionAnchor()
        +onPlaybackState()
        +onSpeedChanged()
    }

    class TimelineClock {
        +updateAnchor()
        +estimatePosition(frameNanos)
        +invalidatePrediction()
    }

    class TimelineFrameScheduler {
        +start()
        +stop()
        +onVsync()
    }

    class TimelineSceneBuilder {
        +buildSceneModel()
    }

    class TimelineRenderer {
        <<interface>>
        +installScene()
        +setTranslationX()
        +drawOverlay()
    }

    class RenderNodeTimelineRenderer
    class CanvasTimelineRenderer

    class ThumbnailRepository {
        +peekMemory()
        +prewarm()
        +generateWhenPaused()
    }

    class PlaybackHotPathGuard {
        +assertNoIO()
        +assertNoSeek()
        +assertNoDecode()
    }

    class TimelineMetrics {
        +frameSlice()
        +sceneRebuild()
        +thumbnailIO()
        +smbReadCount()
    }

    PlayerClockAdapter --> TimelineClock
    TimelineClock --> TimelineFrameScheduler
    TimelineFrameScheduler --> TimelineRenderer
    TimelineSceneBuilder --> TimelineRenderer
    TimelineRenderer <|-- RenderNodeTimelineRenderer
    TimelineRenderer <|-- CanvasTimelineRenderer
    TimelineSceneBuilder --> ThumbnailRepository
    TimelineFrameScheduler --> PlaybackHotPathGuard
    TimelineRenderer --> TimelineMetrics
```

## 缓存、缩略图与自动降级

时间线缓存不能用“缓存三屏应该差不多”作为隐藏 magic number，应该从物理尺寸、缩放比例和播放方向导出。

设：

- `Wv`：时间线 viewport 宽度，单位 px；
- `H`：时间线高度；
- `ρ`：当前缩放下 `px / second`；
- `L`：左边预留多少个 viewport；
- `R`：右边预留多少个 viewport；
- `t`：当前中心播放时间。

则缓存像素宽度：

\[
W_c=W_v(1+L+R)
\]

对应可覆盖时间：

\[
T_c={W_c\over \rho}
\]

如果播放头位于 viewport 中心，那么缓存时间范围：

\[
t_{left}=t-\left({1\over2}+L\right){W_v\over \rho}
\]

\[
t_{right}=t+\left({1\over2}+R\right){W_v\over \rho}
\]

默认可从：

\[
L=1,\quad R=1
\]

开始，即**当前屏 + 左一屏 + 右一屏，共三屏**。

这不是永久固定值。正常正向播放时可以在通过测试后改为略微非对称，例如左 `0.5` 屏、右 `1.5` 屏；但考虑 rewind、负速率、手势和 seek，第一版使用对称窗口更容易证明正确。

需要另外定义 guard：

\[
G=g\cdot W_v
\]

例如 `g = 0.5`。当可见窗口距离 active scene 边界不足半屏时，开始准备 pending scene，而不是等到内容真正出界才同步 rebuild。

双缓冲流程建议严格固定：

```mermaid
sequenceDiagram
    participant F as Frame Scheduler
    participant A as Active Scene A
    participant B as Pending Scene B
    participant C as Memory Thumbnail Cache

    F->>A: translationX 持续移动
    F->>F: 检测进入 guard 区域
    F->>B: 请求下一窗口 SceneModel
    B->>C: 仅查询已存在缓存
    C-->>B: bitmap 或 placeholder
    Note over B: PLAYING 时禁止 cache miss 引发 I/O/解码
    B-->>F: Pending scene ready
    F->>F: 下一安全帧边界原子 swap
    F->>B: 成为 Active
    F->>A: 释放/复用旧 scene
```

必须注意：**双缓冲不是两个超大 bitmap 无限存在。**

如果使用 RGBA bitmap fallback，粗略显存/内存预算为：

\[
M \approx W_c\cdot H\cdot4\cdot N_{buffers}
\]

以三屏、双缓冲计算：

- `1080 × 180` 时间线：约 **4.45 MiB**；
- `1440 × 240` 时间线：约 **7.91 MiB**。

这只是 bitmap fallback 的估算。RenderNode 的实际 display-list/GPU 资源管理方式不能简单等同于固定 RGBA bitmap，因此实际 graphics memory 必须通过设备测量，而不能把上述数字当成 RenderNode 真实占用。RenderNode 本质上保存的是供硬件渲染使用的节点及记录的绘制内容。citeturn1view1

还应设置绝对上限，例如：

```text
cacheWidthPx <= min(
    viewportWidth × 3,
    MAX_TIMELINE_CACHE_WIDTH_PX
)
```

缩放放大时，应该减少“时间跨度”，而不是允许缓存像素宽度无限增长。

**缩略图需要完全分离三类操作：**

| 操作 | PLAYING | PAUSED | SCRUB/PINCH |
|---|---:|---:|---:|
| 查询已在内存的 thumbnail | 允许 | 允许 | 允许 |
| 磁盘 cache lookup | 不在帧路径执行 | 允许后台预热 | 延后 |
| SMB 读取 | **禁止** | 可后台执行 | **禁止** |
| 视频抽帧 / decode | **禁止** | 可单 worker | **禁止** |
| 修改 MPV playback position | **禁止** | 不应用主播放器做 thumbnail worker | 手势结束才允许正式 seek |
| placeholder | **允许** | 允许 | 允许 |

尤其不建议为了“时间线必须马上有图”而拿主播放器 seek → screenshot → seek back。这即使表面恢复了原播放位置，也会污染解码缓存、I/O 队列、A/V pipeline 和统计指标，是架构层面应该禁止的行为。

缩略图键应当标识的是**媒体版本**，而不只是文件路径。建议：

```text
MediaVersionKey =
    canonicalResourceId
  + fileSize
  + modificationTime
  + remoteFileId/etag（若 SMB 层可获得）
  + transformVersion
```

thumbnail key：

```text
ThumbnailKey =
    MediaVersionKey
  + targetTimestampBucket
  + targetWidth
  + targetHeight
  + rotation
  + generatorVersion
```

scene key：

```text
TimelineSceneKey =
    MediaVersionKey
  + zoomBucket
  + viewportWidth
  + timelineHeight
  + locale/timeLabelFormat
  + theme/styleVersion
```

不要把“当前 zoom 精确浮点值”直接塞进 thumbnail key，否则连续 pinch 会制造大量几乎相同但完全不能复用的缓存。缩略图应该量化到少数尺寸桶；scene 则可以随着 zoom 重新排列已有图片。

**缓存补齐状态机应当是：**

```text
PLAYING
  └─ cache hit → 显示
  └─ cache miss → placeholder，仅记录缺失

PAUSE stable 300~500 ms
  └─ 取缺失队列
  └─ low-priority single worker
  └─ disk/SMB/decode
  └─ 写 cache
  └─ 只刷新对应 scene slot

PLAY / SEEK / PINCH / MEDIA CHANGE
  └─ generation++
  └─ cancel worker
  └─ 等任务到达 cancellation-safe point
  └─ 旧 generation 结果禁止提交 UI
```

这里的 `300–500 ms` 是建议的 debounce 设计值，不是官方规定；目的是避免用户快速 pause→play 时马上启动远端 I/O。

自动降级则必须使用**滞回机制**，避免时间线在 30/60 FPS 之间来回抖动：

```mermaid
stateDiagram-v2
    [*] --> Full
    Full: 正常帧率 + 缓存预构建
    Full --> NoThumbFill: jank/CPU/GPU 压力持续超限
    NoThumbFill: 禁止所有后台 thumbnail 工作
    NoThumbFill --> Timeline30: 压力继续
    Timeline30: 时间线动画降至 30Hz
    Timeline30 --> Minimal: 压力继续或严重内存压力
    Minimal: 播放头 + 简化刻度/placeholder
    Minimal --> Timeline30: 稳定窗口满足恢复条件
    Timeline30 --> NoThumbFill: 持续稳定
    NoThumbFill --> Full: 更长稳定窗口
```

推荐触发次序：

**第一级**：任何视频掉帧/jank 压力出现，立即停止 thumbnail fill 和 pending remote work。

**第二级**：2 秒滚动窗口内 UI jank 持续超过目标、或者 timeline frame slice 明显失控，时间线更新频率从显示刷新率降到 30 Hz。

**第三级**：graphics memory / heap 压力或 GPU 饱和继续恶化，停止构建大范围 pending scene，只保留当前场景和 placeholder。

**恢复**：不能一帧恢复；例如要求连续 5–10 秒性能回到安全区，再逐级恢复。

这些 CPU/GPU 瞬时阈值应该在目标 SoC 上标定，不宜硬编码“GPU > 80% 就降级”这种跨设备并不等价的数字。真正跨设备可靠的主反馈信号仍应是：**deadline miss、jank、player dropped frame 和时间线 frame slice。** JankStats 能提供逐帧 jank 判断并附带应用状态，非常适合作为线上/长测中的反馈信号之一。citeturn1view3

## 对抗性测试、数据采集与验收

性能测试必须尽量主动“找茬”，而不是选择最容易通过的 1080p 本地 H.264。

建议测试矩阵如下：

| 场景 | 媒体 | 时间线 | 操作 | 目的 |
|---|---|---|---|---|
| Baseline | 本地 1080p | OFF | 连续播放 | 建立设备基线 |
| Canvas A | 同媒体 | A ON | 连续播放 | A 相对 baseline 成本 |
| RenderNode B | 同媒体 | B ON | 连续播放 | B 主实验 |
| 4K local | 4K HEVC | B ON | 30 min | GPU/decoder 压力叠加 |
| 4K SMB | SMB 4K HEVC 长文件 | B ON | 30 min | 网络 + decode + UI 竞争 |
| Cache cold | SMB + 空 thumbnail cache | B ON | 直接播放 | 验证播放中零补图 I/O |
| Cache hot | 同媒体全 cache | B ON | 连续播放 | 最佳路径 |
| Pause fill | SMB | B ON | pause 10s→play | worker 取消和恢复 |
| Zoom stress | 4K SMB | detail | 连续 pinch 1×↔4× | scene generation / cancellation |
| Seek stress | 4K SMB | detail | 多次跨区 seek | clock 重锚和 scene replacement |
| Speed stress | 任意 | B ON | 0.5×/1×/2×/4× | 外推数学及缓存推进 |
| Visibility | 任意 | show/hide | 高频切换 | callback 是否泄漏 |
| Refresh rate | 任意 | B ON | 60/90/120 Hz | 高刷 frame overhead |
| Network fault | SMB | B ON | 限速/断链 | 时间线不得放大播放故障 |
| Memory pressure | 4K SMB | B ON | 缓存压力 | eviction / fallback |
| Long soak | 4K SMB | B ON | 2–4 h | 泄漏、代次残留、累计漂移 |

其中最关键的实验不是 B 自己跑得多流畅，而是：

\[
\Delta Jank = Jank_{B}-Jank_{TimelineOff}
\]

以及：

\[
\Delta Drop = DropRate_{B}-DropRate_{TimelineOff}
\]

因为只有这样才能回答用户真正的问题：**时间线是否影响了视频。**

测试工具应形成四层证据链。

**应用帧层：JankStats。**

至少注入这些 state：

```text
timeline_renderer = off/canvas/rendernode
timeline_mode = mini/detail
timeline_zoom = 1x/2x/4x
media_source = local/smb
play_state = playing/paused/seeking/buffering
thumbnail_worker = idle/running/cancelling
scene_state = stable/building/swapping
playback_speed = ...
```

这样出现 jank 时可以直接回答“是不是发生在 SMB + RenderNode + scene swap”，而不是猜。Android 官方对 JankStats 的设计目的正包括收集 jank frame，并把应用状态和 frame performance 联系起来。citeturn1view3

**可重复 benchmark 层：Macrobenchmark `FrameTimingMetric`。**

建议对 OFF/A/B 分别执行同一套 scripted interaction：

```text
cold/warm launch
→ 打开同一个固定媒体
→ 等播放进入稳定态
→ 开启/关闭详情时间线
→ 固定播放区间
→ pinch
→ seek
→ 恢复稳定播放
```

正式裁决不应只看平均值，应保存至少：

- frame duration p50；
- p90；
- p95；
- p99；
- deadline missed/jank 比率；
- run-to-run distribution。

由于本轮工具调用在取得 Macrobenchmark 官方页面前被终止，本报告不对 2026 年具体 AndroidX 版本中的 `FrameTimingMetric` 字段名称做逐字段断言；实现时应以项目锁定的 AndroidX Benchmark 版本 API 为准。这里推荐的是测试结构和比较方法，而不是绑定某一版 API 字段。

**系统层：Perfetto / System Trace。**

关键 trace 窗口要覆盖：

```text
Main thread
RenderThread
Binder
SurfaceFlinger
GPU work/counters（设备支持时）
CPU scheduling + frequency
GC
network/socket activity
MPV native threads
timeline thumbnail worker
```

同时在代码中加入 trace section：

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

目标是当一个 48 ms frame 出现时，可以从 trace 一路定位：

```text
是 main thread 忙？
→ scene rebuild？

还是 RenderThread？
→ display list / upload？

还是 GPU？
→ video + UI contention？

还是 GC？
→ onDraw allocation？

还是 thumbnail worker？
→ 抢 CPU / SMB / filesystem？

还是播放器自身？
→ 与时间线无关？
```

**内存和 I/O 层。**

需要分别记录：

```text
java_alloc_bytes_in_timeline_frame
java_alloc_count_in_timeline_frame
gc_count_during_steady_playback
gc_pause_duration
timeline_scene_memory
thumbnail_memory_cache_bytes
thumbnail_disk_read_bytes
thumbnail_decode_count
timeline_smb_open_count
timeline_smb_read_count
timeline_smb_read_bytes
```

SMB 的“零 I/O”指标必须定义清楚：

> **不是设备在播放时 SMB 总读取为 0。MPV 播视频当然必须读取 SMB。要求为 0 的是 origin=TIMELINE 的 SMB open/read/bytes。**

因此最可靠的实现是给时间线数据路径明确加 `IOOrigin.TIMELINE_THUMBNAIL` 标签并在 SMB 边界计数。如果播放器的 SMB 完全在 native/libmpv 内部，则至少应保证时间线 Java/Kotlin/native thumbnail 路径拥有独立计数器，并结合 Perfetto socket/read 行为做旁证。

测试结果建议每个 case 保存：

```text
git_sha
apk_sha256
device_model
android_version
display_refresh_rate
thermal_state_start/end
media_id
codec/resolution/bitrate
source_type
smb_path_hash
timeline_renderer
zoom
playback_speed
cache_state
test_start/end
JankStats output
Macrobenchmark output
Perfetto trace
player dropped-frame counters
GC/allocation stats
timeline SMB counters
```

最终 Gate：

| 类别 | Gate | 解释 |
|---|---|---|
| Jank regression | `B_ON - OFF <= 0.5 pp` | 最重要的 UI 相对指标 |
| Deadline miss | `<= 1%` | 长测也必须满足 |
| Video dropped-frame regression | `<= 0.1 pp` | 时间线不能吃掉视频余量 |
| Clock steady error | `<= 50 ms` | 与可信 player position 对照 |
| Discontinuity convergence | `<= 250 ms` | Seek/speed change 后 |
| PLAYING timeline SMB reads | `0` | 硬契约 |
| PLAYING thumbnail decode | `0` | 硬契约 |
| PLAYING screenshot | `0` | 硬契约 |
| PLAYING timeline seek | `0` | 硬契约 |
| Pinch 内上述动作 | `0` | 硬契约 |
| 稳态 hot-path allocation | 不得持续产生可观测 allocation stream | profiler 审核 |
| timeline-induced GC | `0` 为目标；发现与时间线稳定相关则 FAIL | 不能只看 GC 总量 |
| crash/ANR/native lifecycle | `0` | release blocker |

一个细节需要特别强调：**0.5 个百分点不是 0.5%。**

例如 OFF 为 `0.8%` jank，则 B 最多为：

\[
0.8\%+0.5\%=1.3\%
\]

而不是 `0.804%`。

## 实施切片、代码改动与接口契约

建议不要把这次改造做成一个“时间线性能优化”巨型 PR。最安全的方式是每个切片都能单独测量、单独回退。

```mermaid
gantt
    title 时间线低卡顿架构建议实施里程碑
    dateFormat  YYYY-MM-DD
    axisFormat  %m-%d

    section 测量基础
    性能埋点与 OFF 基线             :a1, 2026-08-24, 4d
    A/B benchmark harness           :a2, after a1, 3d

    section Canvas 回退
    热路径零分配与状态清理           :b1, after a1, 5d
    API 23-28 Canvas fallback 验收  :b2, after b1, 3d

    section RenderNode 主路径
    Scene/Clock/Renderer 职责拆分    :c1, after b1, 5d
    RenderNode 静态层与 overlay      :c2, after c1, 5d
    双缓冲窗口和原子 swap            :c3, after c2, 4d

    section 缓存与降级
    Thumbnail Repository 硬隔离     :d1, after c1, 5d
    自动降级与 hysteresis           :d2, after c3, 4d

    section 对抗性验证
    4K SMB / Pinch / Seek 压测      :e1, after d2, 5d
    长时间 soak 与最终 A/B          :e2, after e1, 4d
```

这张图只是工程排期建议，不是对未来完成时间的承诺；实际周期取决于现有测试基础设施和设备矩阵。

**基线切片。**

不先改 renderer，只增加：

- frame state；
- trace sections；
- thumbnail/decode/I/O counter；
- player clock error monitor；
- timeline OFF feature switch；
- 可重复 benchmark 路径。

验收条件：

> 能对同一个 APK 在同一设备上生成 Timeline OFF 与当前实现 ON 的完整性能报告。

没有这个阶段，后面的“优化了 40%”没有可信 baseline。

**Canvas 清理切片。**

目标是得到稳定 fallback：

- 清除帧内分配；
- scene geometry 预计算；
- 文本缓存；
- 只访问内存 thumbnail；
- 不可见停止 callback；
- 保持现有视觉效果。

验收：

> API 23 路径功能完全正确，所有 PLAYING 热路径媒体副作用计数均为 0。

**架构拆分切片。**

建议新增或抽取以下实体：

```text
TimelineClock
TimelineFrameScheduler
TimelineSceneModel
TimelineSceneBuilder
TimelineRenderer
CanvasTimelineRenderer
RenderNodeTimelineRenderer
TimelineThumbnailRepository
TimelinePerformanceGuard
TimelineMetrics
```

现有 Activity/Fragment 不应继续同时承担：

```text
player property callback
+ timing prediction
+ thumbnail scheduling
+ gesture state
+ timeline drawing
+ cache invalidation
```

否则后面所有“禁止 I/O”都只能靠人为纪律。

核心接口可以冻结成类似下面的形式：

```kotlin
interface TimelineClock {
    fun updateAnchor(
        positionMs: Long,
        anchorElapsedRealtimeNanos: Long,
        speed: Double,
        state: PlaybackState
    )

    fun estimatePositionMs(frameTimeNanos: Long): Long
    fun invalidatePrediction(reason: DiscontinuityReason)
}

interface TimelineRenderer {
    fun installScene(scene: TimelineScene)
    fun setContentTranslationX(px: Float)
    fun updatePlayhead(positionMs: Long)
    fun setVisible(visible: Boolean)
}

interface TimelineThumbnailRepository {
    // 唯一允许在 PLAYING frame path 使用的图片接口：
    // 纯内存、不阻塞、不触发磁盘/网络/decode。
    fun peekMemory(key: ThumbnailKey): Thumbnail?

    // 只能由非播放热路径调度。
    suspend fun prewarmFromDisk(keys: List<ThumbnailKey>)

    // 必须满足 playbackState != PLAYING。
    suspend fun generateWhenAllowed(
        request: ThumbnailRequest,
        generation: Long
    )
}
```

再增加一个非常值得做的**副作用防火墙**：

```kotlin
interface PlaybackHotPathPolicy {
    fun assertCanSeek(origin: OperationOrigin)
    fun assertCanDecodeThumbnail(origin: OperationOrigin)
    fun assertCanReadRemote(origin: OperationOrigin)
}
```

调试/测试构建可以直接：

```text
PLAYING + TIMELINE + seek       => assertion failure
PLAYING + TIMELINE + SMB read   => assertion failure
PLAYING + TIMELINE + decode     => assertion failure
PINCH   + TIMELINE + 上述操作   => assertion failure
```

Release 则拒绝操作并增加 violation counter，避免 assertion 造成用户 crash。

RenderNode 路径的 scene lifecycle：

```text
SceneModel immutable
        ↓
record Pending RenderNode
        ↓
pending.ready = true
        ↓
frame boundary
        ↓
swap(active, pending)
        ↓
之后 playback frame 仅 setTranslationX()
```

`SceneModel` 应尽可能 immutable，避免 active renderer 同时看到 worker 正在修改的 list。

需要特别禁止以下“看起来很方便”的接口：

```kotlin
// 禁止
timelineView.setPosition() {
    thumbnailRepository.load(...)
    file.exists(...)
    smb.read(...)
    mpv.seek(...)
    generatePreview(...)
}

// 禁止
onDraw() {
    formatAllLabels()
    queryDatabase()
    readDiskCache()
    computeThumbnailPlanFromScratch()
}

// 禁止
onFrame() {
    launchCoroutine { ... }   // 每个 VSYNC 创建任务
}
```

播放器解码路径原则上**零修改**。允许新增的只是：

```text
只读播放器状态 adapter
位置锚点观察
播放状态观察
倍速观察
可选 dropped-frame telemetry
```

不允许为时间线：

```text
改变 video output
改变 decoder
改变 hardware decode
改变 demux/cache 参数
Seek 主播放器获取 thumbnail
复制播放 Surface
截播放器画面作为连续 thumbnail source
```

换句话说：

> **时间线优化失败时，只允许时间线退化，不能拿视频画质、解码策略或 SMB playback cache 来给时间线“买性能”。**

## 风险、应急回退与 Code Review / A/B 设计

优先级最高的风险不是“RenderNode API 写错”，而是无意中重新打通时间线与播放媒体管线。

| 优先级 | 风险 | 典型故障 | 防护 | 应急回退 |
|---|---|---|---|---|
| **P0** | PLAYING cache miss 触发 SMB/decode | 网络竞争、decoder 抢 CPU | policy guard + origin counter | 全局关 thumbnail fill |
| **P0** | scene rebuild 落在关键 frame | 周期性 30–80 ms spike | guard window + pending scene | 退 A / 增大 placeholder 使用 |
| **P0** | 时间线造成视频 dropped frame | UI 看似流畅、视频反而掉帧 | player counter + Perfetto | 自动降 30 Hz / 关闭复杂层 |
| **P0** | timeline 触发 seek | 解码缓存失效、A/V disruption | API 防火墙 | 禁用该功能路径 |
| **P1** | RenderNode/bitmap cache 太大 | graphics memory pressure | pixel upper bound | 缩小窗口、退 A |
| **P1** | 旧 thumbnail task 写回新媒体 | 错图、泄漏、崩溃 | media generation token | cancel + clear scene |
| **P1** | player anchor 跳变 | playhead 抖动/漂移 | discontinuity detection | 直接 snap 新锚点 |
| **P1** | buffering 期间继续外推 | 播放头跑在视频前面 | playback state gate | freeze playhead |
| **P1** | 120 Hz 成本翻倍 | UI/GPU 压力 | adaptive cadence | 60/30 Hz |
| **P1** | SMB 文件同路径被替换 | 旧缩略图污染 | versioned media key | invalidate cache |
| **P2** | API 23 fallback 行为不一致 | 老设备 bug | shared scene model | 强制 Canvas renderer |
| **P2** | pixel translation 导致文字发虚 | 视觉质量下降 | text/layout scene 与 transform 测试 | pixel snapping / scene rebake |

紧急回退能力必须从第一天存在，而不是发布后再加。

最小 feature switch：

```text
TIMELINE_RENDERER_OFF
TIMELINE_RENDERER_CANVAS
TIMELINE_RENDERER_RENDERNODE
TIMELINE_THUMBNAIL_FILL_DISABLED
TIMELINE_ANIMATION_30HZ
```

正常 rollback 顺序：

```mermaid
flowchart TD
    INCIDENT["发现视频回归 / jank / crash"] --> THUMB["立即关闭 thumbnail fill"]
    THUMB --> CHECK{"恢复？"}
    CHECK -->|是| KEEP["保留 B，继续定位"]
    CHECK -->|否| FPS["时间线降至 30Hz"]
    FPS --> CHECK2{"恢复？"}
    CHECK2 -->|是| KEEP
    CHECK2 -->|否| FALLBACK["RenderNode B → Canvas A"]
    FALLBACK --> CHECK3{"恢复？"}
    CHECK3 -->|是| ROOT["离线分析 B trace"]
    CHECK3 -->|否| MINIMAL["关闭时间线动画，仅保留最小 UI"]
    MINIMAL --> PLAYER["播放器参数保持完全不动"]
```

最后，下面这份清单可以直接放进 PR Template / Code Review。

### 播放热路径 Code Review 核查清单

- [ ] `onFrame/onDraw/setPosition` 中不存在网络访问。
- [ ] 不存在磁盘 thumbnail cache lookup。
- [ ] 不存在数据库 query。
- [ ] 不存在 thumbnail decode。
- [ ] 不存在 MPV screenshot。
- [ ] 不存在 MPV seek。
- [ ] 不存在媒体 metadata refresh。
- [ ] 不存在 blocking future / `join()` / latch。
- [ ] 不存在每帧新 coroutine / thread。
- [ ] 不存在每帧 list/map/string/Rect 等可避免对象分配。
- [ ] 时间预测只读取 immutable/snapshot state。
- [ ] 所有 frame callback 在 View hidden/detached 后取消。
- [ ] buffering / pause 不继续盲目外推。
- [ ] seek / speed change / media change 会重置时间锚点。
- [ ] RenderNode active scene 不会被异步线程同时修改。
- [ ] pending scene 只在完整 ready 后 swap。
- [ ] scene swap 不改变当前屏幕的视觉时间坐标。
- [ ] cache pixel dimensions 有绝对 upper bound。
- [ ] thumbnail worker 有 generation token。
- [ ] 旧媒体 worker 完成后不能写入当前媒体。
- [ ] PLAYING 状态的 timeline SMB counter 有自动测试断言 `== 0`。
- [ ] PLAYING 状态的 decode/screenshot/seek counter 有自动测试断言 `== 0`。
- [ ] Pinch 时间窗相同计数全部 `== 0`。
- [ ] API < 29 不引用 RenderNode-only 路径。
- [ ] renderer 能单独切回 Canvas，而无需改 MPV。
- [ ] feature rollback 不修改播放器解码、缓存或输出参数。
- [ ] PR 附 OFF/A/B 的同设备 frame metrics，而不只附录屏。
- [ ] PR 附至少一个 4K SMB Perfetto trace。
- [ ] PR 附 steady-state allocation/GC 结果。
- [ ] PR 附 dropped-frame ON/OFF 差异。
- [ ] 所有性能结论绑定 Git SHA、APK hash 和设备信息。

### 最终 A/B 测试设计

实验单位必须是：

```text
同一个设备
+ 同一系统版本
+ 同一显示刷新率
+ 同一媒体
+ 同一 SMB 网络环境
+ 同一播放时间区间
+ 尽可能相同温度状态
```

分组为：

```text
OFF = 时间线隐藏
A   = 优化 Canvas
B   = RenderNode 静态缓存 + translation
```

推荐每一组不要简单连续跑 `OFF→A→B`，因为设备会越来越热。应轮换顺序，例如：

```text
Run 1: OFF → A → B
Run 2: B → OFF → A
Run 3: A → B → OFF
```

每次正式 measurement 前留固定稳定窗口，不把刚打开视频、decoder 初始化或刚 seek 的瞬态混进 steady-state 样本；但 seek/pinch 本身又应作为独立 benchmark case 保存。

最终决策矩阵：

| 结果 | 裁定 |
|---|---|
| B 满足所有 Gate，且明显优于 A | **B 正式主路径；A 为兼容/rollback** |
| A、B 均满足 Gate，B 优势很小 | B 可保留，但评估维护成本；API 23–28 坚持 A |
| B jank 更低但视频 drop regression >0.1 pp | **B FAIL**，视频优先 |
| B UI 很流畅但 PLAYING 出现 timeline SMB read | **B FAIL，无条件** |
| B 出现 PLAYING thumbnail decode | **B FAIL，无条件** |
| B 平均很好但 p99/scene swap 周期 spike | **B FAIL，先解决 rebuild** |
| B API 29+ PASS，Canvas 老设备 PASS | **理想发布状态** |
| B 在低端目标设备仍无法 PASS | 优先降低 timeline cadence / scene complexity |
| 经过降级 B 仍 FAIL，且 trace 明确是 UI renderer 上限 | 才启动 **C OpenGL prototype** |
| C 才能通过且收益稳定 | 另立架构项目，不与 B PR 混合 |

最终推荐可以压缩成一句工程决策：

> **不要让“实时更新时间线”等价于“每帧重新生成时间线”。把视频播放器当作只读时钟源，把时间线静态场景当作可平移的 GPU 资产；播放时只做时间预测和场景位移，所有缩略图 I/O、视频抽帧、缓存 miss 和重建工作退出播放帧热路径，并通过 OFF/A/B 对照证明时间线带来的 jank 增量 ≤ 0.5 个百分点、视频掉帧增量 ≤ 0.1 个百分点、时间线 SMB I/O/解码/seek 为零。**

在这三个方案中，**B 是架构收益、兼容风险、回滚能力和工程复杂度之间最合理的平衡点**；`RenderNode` 的设计能力与这一“记录静态场景、改变节点变换”的模型天然匹配，而 `Choreographer` 提供了与显示帧同步的时间驱动基础。citeturn1view1turn1view2 JankStats 则应成为验证“这种优化是否真的没有把卡顿藏到另一个状态”的核心运行时证据之一。citeturn1view3
