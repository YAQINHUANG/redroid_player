# 播放中实时渲染时间线低干扰架构设计 V2

**修订历史:**

- V1–V2 (2026-08-21—2026-08-24): 形成对抗性审核修订候选并补齐 Native/SMB settled、唯一帧 owner、媒体身份置信度和 Bitmap 租约合同。
- V3 (2026-08-24): 根据三路独立复审补齐请求身份、callback/owner settle、Pinch 输入门、Scene 公共合同、无手工 recycle 策略和可证伪证据枚举。
- V4 (2026-08-24): 收敛复审残留，冻结 PinchActivationGate、暂停真值、operation owner 类型、mpv provenance schema 和机器终态。
- V5 (2026-08-24): 增加 PlayResumeGate、可撤销 PinchInteractionToken、完整 Native ack schema 和可复算 mpv provenance 工件链。
- V6 (2026-08-24): 增加 request-level QuiesceResult、原子 GateSnapshot、RFC 8785 字节规范和外部 provenance evidence root。
- V7 (2026-08-24): 将外部 provenance evidence envelope 与 hash 对纳入 Architecture Freeze 检查项。
- V8 (2026-08-24): 记录阶段 0B 实际 libmpv clean source、patch、toolchain、binary 与 Candidate APK 的候选证据及独立复核缺口，并更新审查基线。
- V9 (2026-08-25): 纳入 Stage 0C 最终重放闭环，拆分构建来源、打包二进制静态 API 适用性、第一方 seam 实现和运行时证据状态。
- V10 (2026-08-25): 根据项目内独立复审统一 packaged libmpv API 适用性为 `INCONCLUSIVE`，分离静态 Architecture Freeze 与未实现 seam，补齐 zero-target session 语义及历史 APK/当前 HEAD 身份边界。
- V11 (2026-08-25): 重新锁定当前 `main@13f7c55`；确认新增提交仅为治理流程变更、未触及时间线架构源码，并要求后续独立复审使用当前基线和角色对应的 Project。

> **文档状态：** 对抗性审核修订候选，**尚未 Freeze**
> **适用项目：** `YAQINHUANG/redroid_player`
> **来源依据：** 《播放中实时渲染时间线且不影响视频播放性能：深度研究与对抗性审核报告》、V1 架构/计划/测试文档及其独立对抗性审核结论
> **本次审查基线快照：** `main@13f7c556739becbfb3a6d7e44aaee33a47473520`
> **事实边界：** 上述分支与 SHA 只代表本轮文档修订时重新确认的 GitHub 快照。任何实施、测试、Issue Freeze 或验收均必须再次读取真实分支、HEAD、工作区、`AGENTS.md`、工程流程、项目进度事实源和项目覆盖层。
> **阶段边界：** 本文件定义的是一个新的时间线性能架构候选，不改变 `docs/PROJECT-PROGRESS.md` 所记载的当前项目阶段；未获得用户明确阶段授权前，只允许只读审核与 Local 可实施性验证。
> **路线标识：** `TL-REALTIME-RENDER-V2`；不得与项目进度中的历史“V2 Closed”混同。

---

## 1. 文档目的

本文件将研究结论和对抗性审核问题收敛为可实施、可测试、可回滚的 V2 架构合同。

目标不是承诺“时间线绝对零开销”，而是冻结以下产品原则：

> **视频播放具有不可抢占的性能优先级；时间线只能消费有上限、可测量、可中止、可降级的 UI/GPU 预算。**

最终系统需要做到：

1. Mini Timeline 与 Detail Timeline 在视频持续播放时连续更新。
2. 时间线不能主动制造视频掉帧、音画不同步、SMB 竞争、主线程阻塞、RenderThread/GPU 周期尖峰、持续对象分配或 GC 抖动。
3. 时间线能力不足时，只降低时间线复杂度；不得修改 MPV 解码、视频输出、硬件解码、demux、播放缓存或视频 Surface。
4. 先把现有 Canvas 路径优化并实测；**Canvas A 已满足全部目标时可以停止，不必继续开发 RenderNode B。**
5. 只有 Canvas A 在目标环境不能满足门槛，且瓶颈确实来自重复静态绘制时，才进入 RenderNode B。
6. OpenGL / 独立 Surface C 只允许在 A/B 都已完成、媒体副作用已隔离、降级仍不达标且系统 trace 明确指向 Android UI renderer 上限后另立项目。

---

## 2. 范围与非目标

### 2.1 本架构包含

- 播放器位置锚点、状态和倍速的只读适配。
- 时间线单调时钟外推、失效与重锚。
- 唯一显示帧循环与一次 VSYNC 最多一次更新时间线的合并规则。
- Canvas A 静态/动态分层。
- 条件式 RenderNode B 渲染器。
- 水平分块的静态场景、active/pending 双缓冲和原子切换。
- 缩略图媒体版本键、内存租约、暂停态生成和真正静默。
- PLAYING、播放恢复和 Pinch 的媒体任务准入防火墙。
- 独立状态轴、generation、取消、生命周期与错误处理。
- 低开销指标、trace、同 APK 对照、性能降级和渲染故障回退。

### 2.2 本轮明确排除

- OpenGL / EGL 时间线重写。
- 独立时间线 Surface、第二套 GPU render loop 或新的图形线程。
- 修改 MPV 的 video output、decoder、hardware decode、demux、cache 或视频 Surface。
- 使用主播放器 `seek → screenshot → seek back` 生成缩略图。
- PLAYING 状态的时间线磁盘读取、SMB 读取、视频抽帧或后台缩略图生成。
- Pinch 有效缩放窗口内的 Seek、截图、解码、SMB I/O 和隐藏全量 UI 重绑。
- 通过降低视频质量、关闭硬解或缩小播放缓存使时间线通过性能门槛。
- 把 Host、JVM、Robolectric、ADB 自动化、Debug APK 或历史 APK冒充当前目标环境 Release PASS。
- 把非 Redroid 实体 Android 默认设为当前产品阻断项；只有另行批准跨硬件兼容声明后才纳入强制门禁。

---

## 3. 架构路线裁定

| 路线 | 定位 | V2 裁定 |
|---|---|---|
| `RENDER_OFF_FIXED_LAYOUT` | 保持布局和视频显示面积不变的因果性能基线 | 必须实现 |
| `PRODUCT_OFF_GONE` | 产品关闭和事故止血模式 | 必须实现，但不作为唯一性能基线 |
| A：Canvas 深度优化 | API 23–28 主路径、所有 API 的稳定回退 | **先实施、先验收** |
| B：RenderNode 静态分块场景 + transform | API 29+ 条件候选 | **仅在 A 未达标时启动** |
| C：OpenGL / 独立 Surface | 二线架构研究 | 本轮禁止实施 |

### 3.1 A 路线停止门

Canvas A 完成后必须先做正式目标环境对照：

```text
RENDER_OFF_FIXED_LAYOUT ↔ Canvas A
```

若 A 同时满足：

- UI 门槛；
- 视频掉帧门槛；
- PLAYING 与 Pinch 媒体副作用硬合同；
- 内存与生命周期门槛；
- 4K SMB、Seek、倍速和长稳门槛；

则本项目可以裁定：

```text
CANVAS_A_SUFFICIENT
RENDERNODE_B_NOT_REQUIRED
```

B 不得因为计划中已列出而自动成为必做功能。

### 3.2 B 路线启动条件

只有同时满足以下条件才允许进入 B：

1. A 已完成、独立审核并在目标环境完成测量。
2. A 至少一个正式门槛未达标。
3. Perfetto / System Trace 证明主要成本来自静态刻度、文字、缩略图的重复 record/draw/raster 或相应 UI renderer 工作，而不是视频解码、SMB、系统热降频或宿主负载。
4. Local 可实施性审核确认当前 Gradle/API/View 架构能够安全使用公开 RenderNode API。
5. B 的 Issue、验收条件和回退路径已单独 Freeze。

---

## 4. 全局不可违反合同

### 4.1 视频优先

- 时间线故障只允许影响时间线。
- 不得改变播放器画质、硬解、缓存、视频输出或视频 Surface。
- UI 更流畅但视频掉帧回归超过门槛，整项方案仍判失败。
- 性能判断必须同时查看 UI 帧与播放器帧，不能只看主线程平均耗时。

### 4.2 PLAYING 媒体副作用

在 `PlaybackState.PLAYING` 的时间线来源路径中，以下计数必须为零：

| 操作 | 允许值 |
|---|---:|
| timeline-origin SMB open/read/bytes | 0 |
| timeline-origin disk thumbnail lookup/read | 0 |
| timeline-origin thumbnail decode | 0 |
| screenshot / frame grab | 0 |
| timeline-triggered seek | 0 |
| database query | 0 |
| blocking wait / `join` / latch / Future wait | 0 |
| 每帧新 coroutine/thread | 0 |

播放帧只允许：

1. 读取不可变状态快照。
2. 根据可信锚点估算显示时间。
3. 计算像素位移。
4. 更新场景 transform。
5. 更新极轻量 overlay。
6. 写入无分配或固定容量的内存指标。

### 4.3 播放恢复准入

暂停态缩略图 worker 仍在执行时，不能先把主播放器恢复到 PLAYING，再等待 worker 自然结束，否则 PLAYING 零副作用合同无法成立。

`PlayResumeGate` 是唯一恢复播放放行谓词，定义为：

```text
current playResumeRequest is present and not cancelled
AND PlaybackState == PAUSED
AND timeline-media admission is closed for the current admissionGeneration
AND queuedOperationCount == 0
AND no queued item can enter a side-effect boundary
AND matchingPauseAcknowledgement(observedPausedState == true) is present
AND matchingSuccessfulQuiesceResult is present
AND activeMediaOperationCount == 0
AND headlessSmbOpenCount == 0
AND pendingOperationCallbackCount == 0
AND all applicable request/operation/media/admission/gesture/owner identities match
```

播放恢复流程只能引用该具名谓词：

```text
PAUSED
→ PLAY_RESUME_REQUESTED
→ close timeline-media admission
→ THUMBNAIL_QUIESCING
→ NATIVE_SETTLING
→ PlayResumeGate
→ PLAYING
```

这里的 `activeMediaOperationCount` 只统计由时间线准入域控制的离散媒体副作用：

```text
USER_SCRUB command
TIMELINE_THUMBNAIL disk/SMB/decode/screenshot
TIMELINE_RENDER side effect（合同上应为零）
DIAGNOSTICS side effect（正式窗口内应为零）
UNKNOWN（出现即降低证据等级并阻止正式 PASS）
```

主播放器持续视频解码不属于该计数，否则正常 PLAYING 永远无法归零。主播放器从
PLAYING 进入 PAUSED 的完成状态必须由独立、带身份的 pause acknowledgement 表示，不能
用 timeline active count 或无来源 Boolean 代替：

```kotlin
data class PauseAcknowledgement(
    val quiescenceRequestId: Long,
    val mediaGeneration: Long,
    val observedPausedState: Boolean,
    val source: PauseAckSource,
    val observedAtElapsedRealtimeNanos: Long,
)
```

有效的 `matchingPauseAcknowledgement` 必须同时满足：当前 request、当前媒体、来自播放器真实
pause property/state 事件、观测时间不早于请求创建时间，且 `observedPausedState == true`。创建
请求时播放器已暂停，也必须在同一串行边界内采样并生成带当前 request identity 的 true ack；
旧请求、旧媒体、乱序或无来源 ack 一律为 stale，不能放行。当前身份的 `pause=false` 只能作为
播放状态变化/失效事件，不能生成成功 ack；若它在 Gate 完成前晚于已接收的 true ack，则撤销该
pending true ack，直到同一请求再次观察到更新的 true ack。

规则：

- 收到播放请求后立即关闭缩略图新任务准入。
- 异步取消 queued 和 in-flight 可取消任务。
- UI 线程不得阻塞等待。
- 只有 `PlayResumeGate == true` 后，才调用一次真正的恢复播放入口；架构、计划和测试不得复制
  该谓词的较弱子集。
- `thumbCancel()`、generation 变化、worker callback 或同步 `stop` 返回都不是单独的 settled 证明。
- 超时返回 `TIMEOUT_STILL_ACTIVE`，不得静默恢复；应禁用本媒体会话的后续 thumbnail fill，并继续异步等待 owner 线程完成安全 release。
- libmpv 官方合同不允许同一 context 上并发调用其他 API 与 `mpv_terminate_destroy()`；因此不得从超时线程强拆仍在使用的 headless handle。只有所属 decode/command 返回后，owner 线程才可执行 destroy，并将结果升级为 `QUIESCED_AFTER_OWNER_DESTROY`。
- 必须记录恢复等待耗时和超时次数。

### 4.4 Pinch 请求与有效窗口

V1 把第二指按下到手势结束整体称为 Pinch，但这会把“取消请求”和“真正静默后的缩放”混为一谈。V2 冻结为：

```text
IDLE
→ PINCH_REQUESTED
→ QUIESCING
→ PINCH_ACTIVE
→ PINCH_COMMITTING
→ IDLE
```

#### `PINCH_REQUESTED`

第二指达到识别条件时：

- 创建不可复用的 `PinchInteractionToken`，并绑定当前 gesture epoch、双指会话和手势前
  `RESUME_AFTER_SETTLE | STAY_PAUSED` 策略。
- 立即关闭所有时间线媒体任务新准入。
- 递增 gesture epoch / media operation admission generation。
- 取消 queued 任务。
- 记录当时的 active operation 数量。
- 发起主播放器暂停，并等待匹配当前 request/media 的 `PauseAcknowledgement`；暂停请求本身不等于暂停完成。
- 只保留当前详情时间线静态画面；尚未允许提交正式缩放帧。
- View 只能缓存原始 span/焦点/指针样本；不得更新正式 coordinate model、zoom bucket 或 Scene。

#### `QUIESCING`

- 等待已经进入 decode、SMB、disk 或命令门的任务到达真正退出点。
- 等待 headless stream `cancel_fn` 触发后的实际 read 返回、`close_fn` 完成和 session owner 安全释放。
- 仅允许内存状态和原始触控样本更新；既有 View callback 必须被门禁，不得先应用 pending zoom。
- 不构建 Scene、不 record RenderNode、不提交 zoom bucket。
- 不得把“旧结果不写回 UI”当作静默完成。

#### `PINCH_ACTIVE`

`PinchActivationGate` 是唯一有效缩放放行谓词，定义为：

```text
InteractionState == QUIESCING
AND current PinchInteractionToken is present and not cancelled
AND two-pointer session for that token is still valid
AND PlaybackState == PAUSED
AND timeline-media admission is closed for the current admissionGeneration
AND queuedOperationCount == 0
AND no queued item can enter a side-effect boundary
AND matchingPauseAcknowledgement(observedPausedState == true) is present
AND
matchingSuccessfulQuiesceResult is present
AND
activeMediaOperationCount == 0
AND
headlessSmbOpenCount == 0
AND
pendingOperationCallbackCount == 0
AND
all applicable request/operation/media/admission/gesture/owner identities match
```

本地源的 SMB phase 写 `NOT_APPLICABLE`，但仍必须产生匹配且成功的 local
read/decode/file-close settled acknowledgement；无任何 target operation 时必须产生带当前 request
身份的 request-level `ALREADY_QUIESCED`，不得用缺失 result 或伪 operation ack 代替。只有
`PinchActivationGate == true` 后，第一帧有效缩放才可以发生。架构流程、最终决策、开发出口和
测试只能引用此具名谓词，不得复制较弱子集。该窗口内：

- Seek = 0；
- screenshot = 0；
- decode = 0；
- disk read = 0；
- SMB I/O = 0；
- hidden full rebind = 0；
- Scene build/record = 0；
- 只允许对当前详情时间线做临时 density transform 和重绘。

#### `PINCH_COMMITTING`

所有手指抬起后：

1. 冻结一个正式 zoom bucket。
2. 只调度一次 SceneModel 重建。
3. pending scene 完整 ready 后原子 swap。
4. 只有完成 commit 或安全回退后才重新开放暂停态媒体工作。

若手势在 `PinchActivationGate` 成立前已经结束，`ACTION_UP/CANCEL` 必须不可逆撤销当前
`PinchInteractionToken`，丢弃缓存样本并恢复手势前 model/zoom 基线，不得抢先调用
`applyPendingZoomFrame()`。同一 quiescence request 仍须继续 settle 以安全恢复播放，但迟到的 true
pause/Native ack 永远不能重新激活已撤销 token。只有当前 request 取得成功 quiescence code 后，
若 token 捕获的是 `RESUME_AFTER_SETTLE`，才创建绑定同一 request/media 的 play-resume request 并
经 `PlayResumeGate` 恢复一次；`STAY_PAUSED` 不得隐式恢复。

`PINCH_ACTIVE` 期间若当前身份观察到 `pause=false`，必须立即撤销 token、停止后续有效 zoom
frame、丢弃未提交 density/bucket，并转回 `QUIESCING` 完成安全回收；不得继续提交 transform、
Scene 或 zoom bucket，也不得在重新满足完整 Gate 前再次进入 ACTIVE。因为真实播放器此时已是
PLAYING，安全回收归零后转 `IDLE`，不得再次调用 resume 或重新开放播放中的 timeline 媒体工作。

#### 超时

- quiescence 超时不得进入 `PINCH_ACTIVE`。
- 保持当前场景不变，拒绝本次缩放提交。
- 继续禁止新媒体任务，直到旧任务确认退出或手势结束后完成安全回收。
- 记录 `PINCH_QUIESCENCE_TIMEOUT`，作为 Required 失败处理。
- owner 永不返回时进入 `STUCK_QUARANTINED`；Activity 可以退出，但该 context 不得复用、
  不得恢复播放或报告成功。

> 产品体验目标是让 quiescence 足够快，使用户几乎感受不到延迟；但在 Local 可实施性和真机测量完成前，不预先伪造一个已通过的延迟数字。

---

## 5. 状态模型：六个独立状态轴

不得把 `PLAYING`、`PINCHING`、`SCENE_BUILDING`、`DEGRADED` 压进一个总枚举，因为它们可以同时存在。

### 5.1 `PlaybackState`

```text
IDLE
LOADING
PLAYING
PAUSED
BUFFERING
SEEKING
RECONNECTING
ERROR
```

### 5.2 `InteractionState`

```text
IDLE
SCRUBBING
PINCH_REQUESTED
QUIESCING
PINCH_ACTIVE
PINCH_COMMITTING
```

### 5.3 `SceneState`

```text
EMPTY
ACTIVE_STABLE
PENDING_MODEL
PENDING_RECORD
PENDING_READY
SWAPPING
FAILED
```

### 5.4 `ThumbnailWorkerState`

```text
DISABLED
IDLE
QUEUED
RUNNING
CANCELLING
QUIESCED
RELEASING
FAILED
```

### 5.5 `TimelineQualityState`

```text
FULL
THIRTY_HZ
MINIMAL
PRODUCT_OFF
```

### 5.6 `LifecycleState`

```text
DETACHED
ATTACHED_HIDDEN
ATTACHED_VISIBLE
STOPPED
RELEASED
```

所有 Gate 和准入规则只读取一次不可变 `TimelineGateSnapshot`：

```kotlin
PlaybackState
InteractionState
SceneState
ThumbnailWorkerState
TimelineQualityState
LifecycleState
snapshotVersion
mediaGeneration
gestureEpoch
admissionGeneration
rendererGeneration
quiescenceRequestId
currentPlayResumeRequest / cancelled
pinchInteractionToken
twoPointerSessionValid
timelineMediaAdmissionClosed
queuedOperationCount
queuedItemCanEnterSideEffect
matchingPauseAcknowledgement
matchingQuiesceResult
quiescenceTargetOperationSetHash
gateIdentityReconciliationPassed
activeHeadlessOwnerToken
activeMediaOperationCount
pendingOperationCallbackCount
headlessSmbOpenCount
```

上述字段由同一串行 owner 在一个线性化点捕获；`matchingPauseAcknowledgement`、
`matchingQuiesceResult` 和 identity reconciliation 也必须在该边界内计算。Gate 是该 snapshot 的
纯函数；任何 Gate 操作数变化都必须递增 `snapshotVersion`。状态转移提交时必须校验同一版本；
版本已变化则重新取快照，不能在一次操作中多次读取可变字段后拼出虚假 true。

### 5.7 规范枚举与身份

三份 V2 文档只使用以下规范域；简称只可用于表格展示，落盘结果必须使用完整枚举：

| 域 | 规范值 |
|---|---|
| `RequestedRenderMode` | `RENDER_OFF_FIXED_LAYOUT`、`PRODUCT_OFF_GONE`、`CANVAS_A`、`RENDERNODE_B` |
| `ActualRenderer` | `OFF_FIXED`、`PRODUCT_OFF`、`CANVAS`、`RENDERNODE`、`RENDERNODE_B_UNAVAILABLE` |
| `InteractionState` | `IDLE`、`PINCH_REQUESTED`、`QUIESCING`、`PINCH_ACTIVE`、`PINCH_COMMITTING` |
| `OperationTerminalCode` | `CANCELLED_BEFORE_ENTER`、`SETTLED`、`FAILED_SETTLED`、`STUCK_QUARANTINED` |
| `QuiesceResultCode` | `QUIESCED`、`ALREADY_QUIESCED`、`QUIESCED_AFTER_OWNER_DESTROY`、`STALE_REQUEST`、`TIMEOUT_STILL_ACTIVE`、`RELEASE_FAILED`、`STUCK_QUARANTINED` |
| `RunValidity` | `VALID` 或测试文档冻结的 `INVALID_*` |
| `CaseVerdict` | `PASS`、`FAIL`、`INVALID`、`NOT_RUN`、`NOT_IMPLEMENTED`、`INCONCLUSIVE`、`BLOCKED` |
| `FailureReasonCode` | 测试文档冻结的稳定 `FAIL_*` 枚举；自由文本只作详情，不能替代 code |

媒体操作 owner 使用显式 tagged identity：

```text
MAIN_PLAYER
HEADLESS(HeadlessOwnerToken)
REPOSITORY(RepositoryOwnerId)
NOT_APPLICABLE
```

只有实际进入 headless MPV/SMB/decode 的 operation 才允许并必须使用 `HEADLESS(token)`；
`USER_SCRUB` 必须使用 `MAIN_PLAYER`，Repository 内存/磁盘所有权操作使用
`REPOSITORY(ownerId)`，确实无 owner 的纯计数项才可使用 `NOT_APPLICABLE`。origin 与 owner
variant 不匹配是 `FAIL_OWNER_IDENTITY`，不得伪造 token 或静默改类。

每个离散媒体操作至少携带 `QuiescenceRequestId + ActiveOperationId + origin +
mediaGeneration + admissionGeneration + gestureEpoch + OperationOwnerIdentity`。pause、Scrub
settle、Native acknowledgement、SMB counter 和最终结果必须比较各自适用的同一身份；共享
Boolean、全局最新值或非本请求的 `PLAYBACK_RESTART` 均不能作为完成证据。

---

## 6. 唯一显示帧所有者

### 6.1 设计裁定

当前实现已经存在 `TimelineUiFrameCoalescer` 与 `View.postOnAnimation`。V2 不再默认新增第二个直接 Choreographer 循环。

冻结为：

> **时间线只能有一个 Frame Owner。第一版由现有 `TimelineUiFrameCoalescer + 当前唯一可见 TimelineStripView.postOnAnimation` 演进为 `TimelineFrameLoop`；禁止同时存在独立 Choreographer FrameCallback。**

概念接口：

```kotlin
interface TimelineFrameLoop {
    fun requestFrame(reason: FrameReason)
    fun cancelPendingFrame()
    fun setFrameHost(host: TimelineStripView?)
    fun setVisible(visible: Boolean)
    fun release()
}
```

底层 scheduler 必须可注入并返回 callback token；只读快照至少包含
`postedCount/removedCount/executedCount/pendingCount/currentHostId`。这既是测试 seam，也是
hidden/detach/release 后证明“已撤回”而非“未来早退”的依据。

实现要求：

- 全部时间线 View 合计最多一个 pending `postOnAnimation` callback；mini/detail 切换必须先迁移 host，再请求下一帧。
- 同一 VSYNC 最多消费一次合并更新。
- 多个 position、layout、scene-ready 事件只设置 dirty flags。
- 帧结束前到达的新事件进入下一帧，不能递归触发。
- Controller 的播放头更新和 View 的 Pinch 更新必须委托给同一个 owner；`TimelineStripView.scheduleZoomFrame()` 不得继续独立投递。
- Pinch 只在触控输入或 dirty flag 到达时请求帧，不得额外建立永久动画循环。
- `PRODUCT_OFF_GONE`、`RENDER_OFF_FIXED_LAYOUT`、hidden、detached、stopped、released 后 callback 数为零。
- `cancelPendingFrame()` 必须通过当前 host 的 `removeCallbacks(runnable)` 或等价公开 API撤回已投递 callback，并同步清除 pending 标志；仅让 callback 未来早退不算归零。
- 不得由 Controller 和 View 各自维持一个永久动画循环。
- 若未来需要直接 Choreographer，必须另行证明现有 View 循环无法满足并修订 Freeze。

### 6.2 晚帧策略

播放头代表视频时间，不是独立动画角色。晚帧后应优先与真实播放位置重新一致，而不是为了视觉平滑长期落后。

默认规则：

- 稳态：使用锚点外推。
- 单次轻微晚帧：直接使用当前 frame time 估算。
- 时间差超过可配置阈值、生命周期恢复、buffering 结束、Seek 或倍速改变：放弃旧预测，等待或应用新可信锚点。
- 不做无限制“缓慢追赶”，避免播放头长期滞后于视频。

---

## 7. 时间锚点与外推

设播放器可信锚点位置：

\[
P_a
\]

锚点单调时间：

\[
T_a
\]

显示帧时间：

\[
T_f
\]

播放速度：

\[
v
\]

仅在 `PLAYING` 且预测仍可信时：

\[
P_f=P_a+(T_f-T_a)\cdot v
\]

以下事件必须使预测失效或重锚：

- pause；
- buffering；
- seek/discontinuity；
- playback speed 改变；
- media replacement；
- activity stop / long suspension；
- reconnect；
- 播放器报告新的可信位置；
- 时间差异常大；
- 播放方向改变。

`TimelineClock` 不得读取文件、SMB、数据库或 UI View。

---

## 8. 渲染模式与启用门禁

### 8.1 模式

```text
RENDER_OFF_FIXED_LAYOUT
PRODUCT_OFF_GONE
CANVAS_A
RENDERNODE_B
```

#### `RENDER_OFF_FIXED_LAYOUT`

- 保留时间线布局尺寸、View 层级、视频 Surface 区域和 Window composition 结构。
- 不绘制时间线内容。
- 不注册持续帧 callback。
- 不查询缩略图。
- 用于 A/B 因果性能比较。

同一 APK 的 OFF/A/B 必须生成 `LayoutFingerprint`，至少绑定 timeline root/mini/detail 的
measured/layout bounds、父子顺序、visibility、insets、z/elevation，以及 MPV View/Surface
的 bounds、crop、z-order 和可见面积。授权目标环境还要绑定 Window/Surface composition
快照；任一差异使整个对照组 `INVALID_OFF_COMPOSITION_DRIFT`。

#### `PRODUCT_OFF_GONE`

- 时间线真正隐藏。
- 用于事故止血和产品行为。
- 不作为 renderer 成本比较的唯一 OFF。

### 8.2 RenderNode B 启用条件

B 不是简单的 `API >= 29`。

必须同时满足：

```text
SDK_INT >= 29
AND host canvas/window hardware acceleration available
AND renderer initialization success
AND active RenderNode has a valid display list
AND no recorded fatal renderer fault for current session
```

运行时检查至少包括：

- `Canvas.isHardwareAccelerated` 或等价拥有硬件加速的宿主条件；
- `RenderNode.hasDisplayList()`；
- attach/window 重建后的 display list 是否仍有效；
- record/install 是否成功；
- 资源预算是否允许。

失败处理：

```text
RENDERNODE_B fault
→ record fault metric
→ release invalid node
→ deterministic fallback to CANVAS_A
```

不得：

- 反射隐藏 API；
- 在 API <29 发生 RenderNode-only 类加载；
- RenderNode 失败后影响视频 Surface；
- 把“绘制命令复用”写成未经实测的“GPU 永不重新 raster/upload”。

官方约束来源：<https://developer.android.com/reference/android/graphics/RenderNode>。该 API
明确要求 custom View 使用的 RenderNode 只能由 UI 线程使用，并要求绘制前检查
`hasDisplayList()`；系统可能在节点不再绘制时丢弃 display list。

---

## 9. Scene 架构：水平分块而非单个巨型节点

### 9.1 为什么不用一个大 Scene Node

单个三屏大节点会使任意一张缩略图补齐、文字改变或局部失效都可能重录整条场景，制造周期尖峰。

V2 冻结为水平 tile：

```text
TimelineScene
├─ Tile L
├─ Tile C
├─ Tile R
└─ Overlay（固定播放头 / 极轻徽标）
```

每个 tile 默认覆盖约一个 viewport，实际像素宽度受绝对上限约束。可以在 Local 可实施性审核中调整为更小固定 tile，但禁止退回无界巨型节点。

### 9.2 Tile 内容

每个移动 tile 可包含：

- 背景；
- 刻度；
- 标签；
- 缩略图槽；
- 当前已持有 lease 的内存缩略图；
- placeholder。

固定 overlay 不随内容平移：

- 中线播放头；
- 必要时间徽标；
- 轻量状态指示。

### 9.3 SceneModel

`TimelineSceneModel` 必须不可变，至少包含：

```text
MediaInstanceKey
sceneGeneration
zoomBucket
viewportWidthPx
timelineHeightPx
locale/style/theme version
tile time ranges
tick/label layout
thumbnail slots
ThumbnailLease references
```

active scene 不得被异步 worker 修改。

---

## 10. Bitmap 所有权与租约

### 10.1 所有权合同

- `ThumbnailRepository` 的 cache entry 拥有 Bitmap 强引用。
- Scene 不拥有 Bitmap，只持有 `ThumbnailLease`。
- Cache eviction 可以移除查找入口，但 `leaseCount > 0` 时仍保留 entry 强引用。
- active/pending scene 都可以持有 lease。
- Scene swap 后旧 scene 在安全帧边界释放 lease。
- `leaseCount == 0` 且 cache 已淘汰后，entry 只丢弃最后一个强引用，交由 Android/GC 回收。
- timeline 共享缩略图统一禁止手工 `Bitmap.recycle()`；View、Scene、renderer、worker callback 和 cache 均不得调用。
- old generation callback 获得 Bitmap 后若不能进入 cache，必须先撤销资源型 callback token，再由 Repository 丢弃唯一强引用。
- decoder 返回的 Bitmap 先由 Repository 持有一个未转移的 `OwnedBitmap`；成功写入 cache 后所有权只转移一次，失败、stale 或 release 竞态时只执行一次 disposer/drop-reference。
- 同一 scene 对同一 key 最多持一个 lease；每帧绘制只读取已持有 Bitmap，不在热路径 acquire/release 或更新 `leaseCount`。
- cache entry 状态固定为 `CACHED` 或 `EVICTED`，并带 `leaseCount` 与一次性
  `ownerReferenceReleased`；所有变更必须有单一线性化点。
- RenderNode/display list 若引用 Bitmap，renderer 必须持独立 lease；只能在 UI owner 上将
  node 移出所有未来 draw、必要时 `discardDisplayList()`，再关闭 renderer lease。

候选接口：

```kotlin
interface ThumbnailLease : AutoCloseable {
    val bitmap: Bitmap
    val key: ThumbnailKey
    override fun close()
}
```

`close()` 必须幂等；第一次 close 原子释放一个 lease，后续 close 不得再次减少 `leaseCount`。
`ThumbnailMemoryCache.clear()` 只撤销查找入口并标记 evicted；仍有 lease 时不得丢弃 entry
强引用。测试使用注入式 disposer/release observer 证明每个 owner reference 只释放一次；生产
disposer 不调用 `Bitmap.recycle()`。

### 10.2 必须防止

- active scene 使用期间 Bitmap owner reference 被提前释放；
- pending 与 active 共用 Bitmap 时重复释放 owner reference；
- media replacement 后旧 lease 永不释放；
- scene record 后错误假设 Bitmap 可以立即回收；
- cache clear 导致当前屏幕异常；
- callback、release、swap 并发造成 double-close；
- RenderNode 仍可能 draw 时释放 renderer lease。

---

## 11. Scene 构建、记录和交换

### 11.1 两阶段流水线

```text
Pure SceneModel build
→ Renderer record/install preparation
→ PENDING_READY
→ frame boundary swap
```

#### Pure SceneModel build

- 单 worker；
- 有界队列；
- latest-wins；
- 可取消；
- 不持有 active scene 锁；
- PLAYING 只允许读取内存 cache/lease；
- cache miss 使用 placeholder；
- 不访问 disk/SMB/decode。

#### RenderNode record

默认安全合同：

- 在 renderer 所有线程之外不得擅自 record。
- 第一版按 Local 可实施性审核确认的 owning thread 执行。
- 禁止在播放帧 callback 内同步完成大节点 record。
- 同时最多一个 pending record。
- 每次只 record 失效 tile。
- 如果 Local 审核无法证明后台 record 的公开 API 和生命周期安全，则保持 owning/UI thread 上的受预算维护任务；不得自行跨线程优化。

### 11.2 原子交换

- pending model、tiles、leases 全部 ready 后才进入 `PENDING_READY`。
- swap 只改变 active 引用和必要 renderer handle。
- swap 前后视口中心代表的时间必须一致。
- 旧 scene 在 swap 后安全释放。
- old generation pending 永远不能覆盖新媒体、新 zoom 或新 viewport。

### 11.3 Pending 未及时完成

禁止同步阻塞重建。

优先级：

1. 继续使用 active tiles。
2. 对超出区域使用预录制通用 placeholder tile。
3. 保持播放头与时间正确。
4. 记录 scene deadline miss。
5. 必要时降低到 30Hz / Minimal。

不得为了避免一小段 placeholder 去抢占视频播放。

---

## 12. 动态 Guard 公式

固定“半屏 guard”只能作为初始下限，不是跨倍速、缩放和设备的正确公式。

设：

- `B99`：SceneModel build p99；
- `R99`：record p99；
- `I99`：install/swap preparation p99；
- `S`：安全余量；
- `v`：播放速度绝对值；
- `ρ`：当前 px/sec。

则：

\[
G_t=clamp(B99+R99+I99+S, G_{min}, G_{max})
\]

\[
G_{px}=|v|\cdot \rho\cdot G_t
\]

再将 `Gpx` 限制到场景窗口可支持范围。

第一版在尚无真机 p99 时可以使用保守初始值，但必须标记为“待标定参数”，并在阶段测量后更新。不得把 `0.5 viewport` 写成永久产品事实。

---

## 13. 缩略图 Repository 与真正静默

### 13.1 接口方向

```kotlin
interface TimelineThumbnailRepository {
    fun peekMemory(key: ThumbnailKey): ThumbnailLease?
    fun recordMissing(key: ThumbnailKey)
    fun requestPausedPrewarm(request: PrewarmRequest)
    fun cancelAndQuiesce(reason: QuiesceReason, callback: (QuiesceResult) -> Unit)
    fun release()
}
```

### 13.2 状态许可矩阵

| 操作 | PLAYING | PAUSED stable | PINCH_REQUESTED / QUIESCING / ACTIVE |
|---|---:|---:|---:|
| memory `peek` | 允许 | 允许 | 仅当前 scene 已持有数据 |
| disk prewarm | 禁止 | 后台允许 | 禁止 |
| SMB read | 禁止 | 后台受控允许 | 禁止 |
| decode/frame extraction | 禁止 | 单 worker 允许 | 禁止 |
| scene build | 允许纯内存 pending | 允许 | ACTIVE 期间禁止 |
| main-player seek for thumbnail | 永久禁止 | 永久禁止 | 永久禁止 |
| placeholder | 允许 | 允许 | 允许 |

### 13.3 媒体版本键

内存实例身份与可跨会话内容身份必须分开，禁止把进程内 generation 塞入磁盘 key：

```text
MediaInstanceKey =
  canonicalResourceId
+ mediaLoadGeneration
+ rootBindingGeneration

MediaContentVersionKey =
  canonicalResourceId
+ stableRemoteFileId/etag/contentVersion（若可信）
+ fileSize/modificationTime（仅冻结为可信 MEDIUM 时）
+ rootBindingGeneration
+ transformVersion
```

`mediaLoadGeneration` 必须在每次真实 `file-loaded` 或等价媒体装载完成时递增，即使 URI
字符串完全相同。它只用于当前内存 operation/scene/cache 隔离，不进入跨会话磁盘 key。
`rootBindingGeneration` 是不含凭证的根绑定/配置代次，防止同一规范路径在根重绑后误命中。

跨会话磁盘复用还必须记录版本置信度：

```text
STRONG = stable remoteFileId/etag/contentVersion 或平台等价版本标识
MEDIUM = 数据源合同明确保证 canonicalResourceId + size + mtime/changeTime 足以标识内容
SESSION_ONLY = 其他情况；只使用 MediaInstanceKey
```

- `STRONG/MEDIUM` 可以按已冻结策略使用磁盘缓存。
- `SESSION_ONLY` 禁止跨会话磁盘命中；同 URI 重新装载必须产生新 key。
- 当前 SMB 无稳定 remote id/content-version 合同，因此一律 `SESSION_ONLY`；不得仅凭相同
  size/mtime 自行升级为 `MEDIUM`。未来只有数据源合同与替换反例测试共同通过后才能 Freeze
  `MEDIUM`。
- 内部 key 可以使用规范化资源身份；导出指标只能使用每个 run 随机盐 HMAC，禁止输出
  原始 URI、SMB 用户名、根路径或文件名。

```text
ThumbnailKey =
  MediaInstanceKey（memory）或 MediaContentVersionKey（eligible disk）
+ timestampBucket
+ sizeBucket
+ rotation
+ generatorVersion
```

```text
TimelineSceneKey =
  MediaInstanceKey
+ committedZoomBucket
+ viewportSize
+ locale/style/theme version
```

连续 Pinch 的临时浮点 density 不进入正式 key。只有 `PINCH_COMMITTING` 生成一个 committed zoom bucket。

### 13.4 Quiescence 证明

Repository 必须区分：

```text
queued
admitted
entered
cancel requested
executing disk read
executing SMB read
executing decode/screenshot/seek
native settling
callback pending
settled
```

统一生命周期为：

```text
QUEUED
→ ADMITTED
→ ENTERED
→ [CANCEL_REQUESTED]
→ SETTLING
→ SETTLED
```

- queued task 只持 admission request，不增加 active count。
- 在最后一次 generation/epoch/admission 校验之后、真正进入 side-effect 临界区之前，
  `OperationPermit.enter()` 原子产生 `ActiveMediaOperation` 并 `active++`。
- `CANCELLED_BEFORE_ENTER` 不得先加再减伪造一次执行。
- success、error 和 cancel 都只有在实际操作与所属资源完成 settle 后才能 `active--`。
- `MpvCommandGate` 必须在同一串行边界内完成最终校验与 enter，避免准入检查和命令执行间的 TOCTOU。
- `ActiveMediaOperation.close()` 只能由匹配 operation identity 的 settled acknowledgement
  调用一次；普通 Kotlin `finally` 不得提前 close。
- resource-bearing callback 从 post 起增加 `pendingOperationCallbackCount`，被撤回或消费并
  完成 Bitmap/lease/permit 释放后才减少。成功 quiescence 前该计数必须为零。
- old tombstone callback 只有在已经原子移交/释放全部 Bitmap、lease、permit 和 owner token，
  且不再能启动副作用时才可留在 UI 队列；否则必须撤回或执行完成后才能 quiesced。

Headless handle 是 browser 与 timeline 的共享稀缺资源。Native registration、stream cookie、
counter 和 acknowledgement 必须携带显式 `HEADLESS(HeadlessOwnerToken) + OperationOrigin`。browser→timeline
必须执行独占 acquire/release handoff；旧 owner release 超时或调用方忽略失败时，timeline 只能
禁用 headless fill/使用内存 placeholder，不能启动第二 owner 或把旧 owner 计数归给 timeline。

当前 headless MPV/SMB 路径的冻结完成点为：

```text
thumbCancel request
→ mpv stop/cancel reaches nassmb stream cancel_fn
→ in-flight smb2_pread returns
→ thumbnail decode/command returns to owner worker
→ nassmb stream close_fn completes
→ headless session stop/release result is checked
→ NativeSettledAcknowledgement
→ ActiveMediaOperation.close()
```

上式的 SMB cancel/read/close 步骤只适用于 `nassmb://`。本地源必须用对应的
local read/decode/file-close settle；不适用步骤写为 `NOT_APPLICABLE`，不得伪造成功事件。
所有 operation-specific settled 证据先进入唯一公共 envelope：

```text
OperationSettledAcknowledgementEnvelope
quiescenceRequestId
activeOperationId
operationType
origin
mediaGeneration
admissionGeneration
gestureEpoch
operationOwnerIdentity
operationTerminalCode
settleResultCode
evidenceKind
evidencePayloadSha256
observedAtElapsedRealtimeNanos
```

`operationTerminalCode` 使用 `OperationTerminalCode`；`settleResultCode` 使用
`QuiesceResultCode`。`evidenceKind` 固定为 `NATIVE_HEADLESS`、`LOCAL_IO`、`USER_SCRUB` 或
`REPOSITORY`；payload 使用 RFC 8785 canonical JSON 并由 SHA-256 绑定。Native 路径的唯一
`NativeSettledAcknowledgement` 是上述 envelope 加以下 payload：

```text
readEntered / readReturned
streamCloseCompleted
sessionReleaseResult
ownerThreadDestroyResult
```

`matchingSuccessfulNativeSettledAcknowledgement` 必须完整匹配所有适用身份，且 terminal 为
`SETTLED`、settle result 为三个成功码之一；Host、QA sentinel、正式报告与 registry observable
只能引用公共 envelope 与对应 payload，不得另列较弱字段子集。`FAILED_SETTLED` 映射 request-level
`RELEASE_FAILED`，`STUCK_QUARANTINED` 保持同名最高优先级失败。

per-operation acknowledgement 不能直接放行 Gate。关闭 admission 的同一串行边界必须冻结当前
request 的 `targetOperationIds`：只包含在该边界前已经成功 enter 副作用临界区的 operation；边界
后的 enter 必须被拒绝。目标集合按无符号 ID 排序，以 RFC 8785 canonical JSON 数组计算
`targetOperationSetSha256`。`operationAcknowledgementSetSha256` 对按 active operation ID 排序的完整
公共 envelope 数组计算；Native、Scrub、本地 I/O 和 Repository operation 均进入同一归约器。

request-level `QuiesceResult` schema 固定为：

```text
quiescenceRequestId
mediaGeneration
admissionGeneration
gestureEpoch
targetOperationIds
targetOperationSetSha256
operationAcknowledgementSetSha256
expectedOperationCount
successfulOperationCount
failedOperationCount
pendingOperationCount
queuedOperationCount
pendingOperationCallbackCount
headlessSmbOpenCount
identityReconciliationPassed
code
terminalFailureCodes
observedAtElapsedRealtimeNanos
```

每个目标 operation 必须恰有一个匹配的公共 terminal acknowledgement；missing、duplicate、unknown、
non-target 或 stale ack 均不能完成归约。只有全部目标均为成功码、无 terminal failure、queue/
callback/open 归零且身份核对通过，才生成 `matchingSuccessfulQuiesceResult`。任一 `RELEASE_FAILED` 或
`STUCK_QUARANTINED` 对当前 request 是粘性 terminal failure，优先级为
`STUCK_QUARANTINED > RELEASE_FAILED`，另一个成功 ack 不得覆盖。`TIMEOUT_STILL_ACTIVE` 是可继续
settle 的非终态观察；它必须保留在证据历史中，且只有之后全部目标成功并由 owner 安全 destroy，
才可形成 `QUIESCED_AFTER_OWNER_DESTROY`。

零目标 request 使用空 RFC 8785 JSON 数组 `[]` 的固定 SHA-256
`4F53CDA18C2BAA0C0354BB5F9A3ECBE5ED12AB4D8E11BA873C2F11161202B945`，直接生成
`targetOperationSetSha256` 和 `operationAcknowledgementSetSha256`，并在 queue/callback/open 均为零
时生成 request-level `ALREADY_QUIESCED`；不创建、复用或伪造
`activeOperationId/operationType/owner`。Gate 只消费当前 request 的 request-level
`QuiesceResult`，不消费单个 operation ack 的“存在性”。

`USER_SCRUB` 使用独立 operation：命令返回不等于 settled，必须把匹配 request identity 的
seek reply/`PLAYBACK_RESTART`（或锁定版本的等价事件）、timeout/quarantine 与 active close
绑定到 `evidenceKind=USER_SCRUB` 的公共 envelope；thumbnail seek 永远不得借用该 origin。

现有 `smb_stream.cpp` 已有 `cancel_fn`、socket shutdown、`close_fn` 和 Host read-quiescence
夹具，可作为后续实现基础；现有 `thumbCancel()`、`thumbLoadFile("")` 和 Kotlin catch
仍没有把这些事件汇总为 settled acknowledgement，不能直接复用为完成信号。

`QuiesceResult.code` 必须从以下稳定集合取值：

```text
QUIESCED
ALREADY_QUIESCED
QUIESCED_AFTER_OWNER_DESTROY
STALE_REQUEST
TIMEOUT_STILL_ACTIVE
RELEASE_FAILED
STUCK_QUARANTINED
```

只有当前 request 的完整 `matchingSuccessfulQuiesceResult` 可以放行；前三个 code 只是其中一项
必要条件，不能替代 target/ack/identity/callback/open 归约。`STALE_REQUEST` 只结束旧请求回调，不能
改变新请求状态；`TIMEOUT_STILL_ACTIVE`、`RELEASE_FAILED` 和 `STUCK_QUARANTINED` 必须保持
fail-closed。

`quiesced` 的定义是：

```text
queue empty
AND activeOperationCount == 0
AND headlessSmbOpenCount == 0
AND pendingOperationCallbackCount == 0
AND (
  applicable session release has an explicit success acknowledgement
  OR no applicable session/owner exists for this request
)
AND no callback can perform side effects for old generation
```

仅 generation 失效、结果丢弃或 callback 不提交 UI，不等于 quiesced。

libmpv 生命周期依据：<https://github.com/mpv-player/mpv/blob/v0.41.0/include/mpv/client.h>。
`mpv_terminate_destroy()` 会阻塞等待终止，且不得与同一 context 的其他调用并发；因此它
只能在 Native owner 确认没有在途 context 调用后执行。

2026-08-24 Stage 0C final run `20260824T124100Z` 从 clean `mpv-player/mpv` commit
`e5486b96d7d06dd148337899bfdc46bf25101663` 和 4 文件 raw patch 开始，按锁定 NDK
`29.0.14206865`、Android Clang/LLD `21.0.0`、API 23、Meson `1.11.2`、Ninja `1.13.2`、
对象摘要、operand map、resolved link trace 和 replay log 形成恢复历史链接重放。920/920 source
materialization、225 个对象、269 个 operand 均通过独立校验；普通 current-prefix rebuild 仍为
`NON_IDENTICAL`，不得被写成当前可复现编译。

恢复历史重放得到 8,224,912 bytes、SHA-256
`D06B50B33123E64C54F4190A97EF34E6B24BE2E029383D4AA11595AACEBAB30D`，与既有
V1.9 Candidate APK `2FCA6ADFC08FD14993CE596ACD0CDE9743B0DDAC5BAF7360690DB6274E236533`
的 `lib/x86_64/libmpv.so` entry 逐字节一致。该 run 的结果根为：

```text
runContextIdentitySha256 = BED13104A41F21B6216A25C603AC6BDDB2D0C28DEBE7BD32B27EAE44792C3E12
mpvProvenanceManifestSha256 = FFF6EFDEA5D17FE6BD5C58C15D05B384151F63F1936B4799F2820F0FF43A0ADC
machineVerificationReportSha256 = FC6E150182922179FA8E08F378C78ED589BA3A6B844D670449DFB0629AAF5416
provenanceEvidenceEnvelopeSha256 = 0E74F2FF7A3767DD55B1F49A625FED9D5907A16434C6758D5866EDB83475E727
```

第 17 轮独立只读复核确认 Stage 0C closure 可用；这只关闭 provenance 的构建/打包绑定，
不等于设备运行时、SMB、quiescence 或 Final Release 性能 PASS。

当前分层状态固定为：

```text
SOURCE_TO_BINARY_BINDING: RECOVERED_HISTORICAL_BUILD_REPLAY: PROVEN
BINARY_TO_APK_BINDING: PROVEN
PACKAGED_LIBMPV_STATIC_CONTRACT_APPLICABILITY: INCONCLUSIVE
FIRST_PARTY_SETTLED_SEAM_IMPLEMENTATION: NOT_IMPLEMENTED
RUNTIME_SETTLED_BEHAVIOR: NOT_RUN
```

整体 V2 Architecture Freeze（不仅是 TL-PERF-02）唯一接受的 provenance 合同命名为
`MPV_PROVENANCE_MANIFEST`，schema 固定为：

```text
schemaVersion
hashAlgorithm
mpvSourceRepository
mpvSourceCommit
mpvPatchSetHash
mpvPatchSetArtifact
reproducibleBuildManifestHash
reproducibleBuildManifestArtifact
mpvClientApiVersion
abi
externalLibmpvSha256
apkEntryLibmpvSha256
packagingTransformChain
apkSha256
machineVerificationReportSha256
machineVerificationReportArtifact
```

所有 hash 固定为大写十六进制 SHA-256。所有 JSON 证据使用
[RFC 8785 JSON Canonicalization Scheme](https://www.rfc-editor.org/rfc/rfc8785) 产生唯一 UTF-8
字节序列；不再自行定义 object key、空白、转义、Unicode、数字或末尾换行规则。
`mpv-patch-set.json` 的 patch 路径先规范为 Unicode NFC、`/` 分隔、仓库相对路径，禁止空段、`.`、
`..` 和绝对路径；规范化后重复/碰撞直接失败，再按规范化 UTF-8 字节升序排列。每个 raw patch artifact 按存储的原始字节
计算 SHA-256 和 byte length，禁止换行或编码转换；无补丁以空 `patches` 数组表示。
`mpv-build-manifest.json` 至少记录源码、依赖、NDK/compiler/toolchain、配置/flags、完整构建命令、
输入 hash 和输出 hash。正式证据包必须包含这两个 manifest 及其引用的 patch artifact，或提供
权限稳定、内容寻址且可只读复算的 artifact locator。

`externalLibmpvSha256` 与从目标 APK 实际提取的 `apkEntryLibmpvSha256` 若字节未变必须相等；若
strip/packaging 确实改变字节，`packagingTransformChain` 必须逐步记录工具、版本、确定性命令、
输入/输出 artifact 与 SHA-256。机器验证报告必须复算两个 manifest、patch artifacts、转换链、
APK entry 和 APK 本体，并由 `machineVerificationReportSha256` 绑定；
`machineVerificationReportArtifact` 提供同样可只读复算的内容寻址位置。

上述字段和工件必须绑定同一次恢复历史重放和同一 APK；其他文档、Gate 与结果只能引用
`MPV_PROVENANCE_MANIFEST` 及其外部 evidence envelope，不得另写较弱字段子集。任一 provenance
字段/工件缺失、hash 不能复算或绑定关系不可验证时，source→binary 或 binary→APK 仍标记
`INCONCLUSIVE`，不得把 Native lifecycle 或正式 quiescence 结果升级为 PASS。当前历史 Candidate
APK 还必须与审计 HEAD 分开记录：`evidenceAuditGitHead`、`apkBuildGitHead`、
`apkSourceTreeIdentity`、`apkRole` 和 `currentHeadApkBindingStatus`；缺少这些字段时，当前
HEAD→APK 绑定只能是 `INCONCLUSIVE`，不能把历史 Candidate 当作当前构建。

`FIRST_PARTY_SETTLED_SEAM_IMPLEMENTATION: NOT_IMPLEMENTED` 与 `RUNTIME_SETTLED_BEHAVIOR: NOT_RUN`
是实现/运行时证据状态，不是静态 Architecture Freeze 的同义词。Architecture Freeze 只能冻结
已经通过独立复审的静态合同、API 适用性及证据身份边界；它不代表 seam 已实现或运行时已通过。
只有在静态合同、provenance 身份和治理门禁全部通过后，才可 Freeze；实现和运行时结果必须由后续
冻结 Issue 单独取得。TL-PERF-01 仍不得因“自身不改 Native”绕过总 Gate。
不得用当前 `master` 或 tag 文档替代实际二进制来源。

为避免 manifest 自引用，另定义外部 `provenance-evidence-envelope.json`，同样使用 RFC 8785：

```text
schemaVersion
runContextIdentitySha256
mpvProvenanceManifestSha256
machineVerificationReportSha256
apkSha256
```

`run-context-identity.json` 同样使用 RFC 8785，固定包含 Git/build variant/device/sample/requested
mode 等 run 上下文，但明确不含 provenance envelope/hash，避免循环引用。先分别生成 run context、provenance manifest
与机器验证报告，再生成并哈希 envelope；结果根记录
`runContextIdentitySha256 + provenanceEvidenceEnvelopeSha256`。MET-12/22～31、APK 和最终报告必须
使用同一对 hash；任何漂移、缺失、重复、manifest/report 互换或跨 case 混合都使结果
`INVALID_NATIVE_API_PROVENANCE` 且聚合非零。

---

## 14. 性能降级、媒体工作降级和渲染故障回退

V1 的单一链：

```text
Full → NoThumbnailFill → 30Hz → Minimal → Canvas → OFF
```

并非严格单调。V2 拆为三条独立策略。

### 14.1 播放中性能降级

```text
FULL
→ THIRTY_HZ
→ MINIMAL
→ PRODUCT_OFF
```

- `FULL`：完整静态场景和正常显示帧 cadence。
- `THIRTY_HZ`：时间线最多 30Hz，视频仍保持原有刷新。
- `MINIMAL`：只保留播放头、简化刻度和 placeholder，不构建大 pending scene。
- `PRODUCT_OFF`：隐藏时间线，播放器完全不变。

恢复必须有滞回：连续稳定窗口后逐级恢复，禁止一帧从 OFF 跳 FULL。

### 14.2 暂停态媒体工作降级

```text
PAUSE_FILL_ENABLED
→ PAUSE_FILL_DISABLED_FOR_MEDIA
→ PAUSE_FILL_DISABLED_FOR_SESSION
```

这是 thumbnail worker 策略，不是播放中性能链的一部分。

### 14.3 渲染故障回退

```text
RENDERNODE_B initialization/record/install/display-list fault
→ CANVAS_A
```

Canvas 是否更省性能必须由实测决定；在没有数据前，Canvas 只能作为兼容/故障回退，不能自动视为性能降级一级。

---

## 15. 指标与运行模式完整性

### 15.1 同 APK 对照

正式 renderer 对照必须使用同一 benchmark APK：

```text
RENDER_OFF_FIXED_LAYOUT
CANVAS_A
RENDERNODE_B
```

`PRODUCT_OFF_GONE` 另测。

### 15.2 模式不可漂移

正式 A/B 测量窗口内自动降级必须关闭或固定，否则标称 B 的运行可能中途变成 A/OFF。

正式 run 开始前冻结期望状态。每一帧只用预编码 primitive 值与冻结状态做无分配比较：

```text
requestedRenderer
actualRenderer
qualityState
sceneState
playbackState
interactionState
rendererGeneration
frameId
```

`actualRenderer` 必须由 OFF/Canvas/RenderNode 的真实 draw/install 成功路径写入，不能回显请求
参数。热路径只累计每 renderer frame count、transition count、dropped metric sample count，并
保留首个 drift 的固定容量记录；不逐帧保存对象或字符串。导出时提供首尾值和 transition 列表。
测量窗口内非脚本切换、requested/actual 不符或样本缺失，该 run 分别标记
`INVALID_MODE_DRIFT`、`INVALID_RENDERER_FALLBACK` 或 `INVALID_METRIC_UNAVAILABLE`，不得混入
B 结果。

生产自动降级另设独立测试。

### 15.3 低开销要求

- 指标 listener 只做固定容量内存聚合。
- 不逐帧写文件、网络或大量日志。
- 路径标识使用每次测试随机盐化哈希。
- 测量结束一次性导出。
- Release 默认关闭详细 trace，仅保留有上限的 violation/health 计数。
- 每项 metric 使用 `{applicable, requiredForCase, available, source, confidence,
  unavailableReason, value}`；`available=false` 时 `value` 必须为 null/absent，禁止用 0
  冒充测量。只有 `requiredForCase=true && available=false` 使该 case invalid。

---

## 16. 生命周期与错误处理

### 16.1 生命周期

以下事件必须取消 frame、scene、worker 或 generation：

- View hidden；
- detach；
- Activity stop/destroy；
- media replacement；
- player release；
- renderer switch；
- `PRODUCT_OFF_GONE`；
- fatal renderer fallback。

所有 `release()`、`cancel()`、`close()` 必须幂等。

Headless owner 生命周期固定为：

```text
ACTIVE
→ CANCEL_REQUESTED
→ SETTLING
→ DESTROY_PENDING
→ SETTLED | STUCK_QUARANTINED
```

`STUCK_QUARANTINED` 不是成功。Activity 生命周期可以继续退出，UI 线程不得等待；但该
context/owner token 必须隔离，不能移交、复用或使主播放器恢复。只有外部停止应用/进程终止
才能最终回收时，必须如实记录为 BLOCKED，不能伪造 `QUIESCED_AFTER_OWNER_DESTROY`。

### 16.2 错误原则

| 错误 | 行为 |
|---|---|
| memory cache miss | placeholder，禁止热路径补图 |
| disk/SMB/decode error | 记录并保持 placeholder，不影响播放 |
| quiescence timeout | 拒绝 Pinch 激活或播放恢复，禁用 fill，完成安全回收 |
| Scene build failure | 继续 active / placeholder，必要时降级 |
| RenderNode record/install failure | 退 Canvas A |
| graphics memory pressure | 缩小 tiles / Minimal / Product OFF |
| stale generation result | 释放资源，不提交 UI |
| metrics/trace failure | 不影响播放器，报告证据缺失 |

quiescence timeout 后不得并发 destroy headless context；保持 `TIMEOUT_STILL_ACTIVE`，
继续异步 settle。只有 owner 线程完成安全 destroy 并发出成功 acknowledgement 后，才允许
恢复播放或下一次有效 Pinch。

---

## 17. 现有实现迁移映射

以下是候选职责映射，实施前必须由 Local 审核重新绑定真实行号：

| 现有组件 | V2 处理 |
|---|---|
| `TimelineController` | 保留协调职责，逐步移出 clock、frame loop、repository 和 scene ownership |
| `TimelineUiFrameCoalescer` | 演进为唯一 `TimelineFrameLoop`，不再新增平行循环 |
| `TimelineStripView` | 保留手势和 Canvas host；静态 scene 与 overlay 分层 |
| `TimelineCoordinateModel` | 保留坐标数学，输入 committed zoom 与 scene viewport |
| `TimelineZoomFrameCoordinator` | 保留临时 Pinch transform 合并；ACTIVE 前不提交缩放 |
| `TimelineProvisionalFrameIndex` | Pinch 期间复用现有画面；不得触发补图 |
| `FilmstripThumbnailWorker` | 置于 Repository 后，补 active operation/quiescence/lease 合同 |
| `MpvHeadlessFilmstripFrameSource`、`MPVLib` | 将 cancel request 与 Native settled acknowledgement 分离；错误不得吞掉后伪装成功 |
| `thumbnail_headless.cpp`、`smb_stream.cpp` | 复用现有 stream cancel/socket shutdown/close 基础，建立仅限 headless origin 的 open/read/close 计数与 owner-thread settle；不得修改第三方 mpv/libsmb2 仓 |
| Browser headless 调用方 | 与 timeline 共享 handle 时增加显式 owner token、独占 acquire/release handoff；handoff 失败只允许禁用 timeline fill |
| `ThumbnailMemoryCache` | 由 Repository 统一 entry/lease/leaseCount；生产路径禁止手工 recycle |
| `MpvCommandGate` | 保留 media/gesture epoch 屏障，补 OperationOrigin/permit 与 active operation 证明 |
| `TimelineSeekCoordinator` | 只处理用户 Scrub/最终 Seek，不得承担 thumbnail seek |
| Diagnostics | 复用 dropped-frame、FPS、cache 等只读数据，不建立高频第二轮询器 |

不得一次性重写 `TimelineController` 或共享 Native 核心。

---

## 18. GitHub Issue 拆分

本架构不是一个单根因 Issue。可以有父级路线任务，但正式整改至少拆为：

1. **测量与基线基础**：固定布局 OFF、metrics、trace、benchmark variant。
2. **媒体准入与真正静默**：OperationOrigin、permit、active operation、headless Native/SMB settled acknowledgement、播放恢复与 Pinch quiescence；这是单独三级风险切片，不能混入 TL-PERF-01。
3. **唯一帧循环与时钟**：Frame Owner、clock、生命周期。
4. **缩略图身份与 Bitmap ownership**：MediaInstanceKey/MediaContentVersionKey、lease、cache eviction、generation。
5. **Canvas A 热路径优化**：SceneModel、静态/动态分层、renderer-neutral SceneWindow、latest-wins build queue、active/pending 原子 swap、lease handoff、零分配。
6. **Canvas A 目标环境裁定**：OFF/A、4K SMB、长稳和停止门。
7. **RenderNode B**：仅在 A 未达标时创建/激活。
8. **RenderNode B 专项窗口/record/install**：只增加 B 的 tile display list、record/install 和动态 guard 标定，不重复 Canvas A 已完成的公共 Scene/swap 合同。
9. **自动降级与事故回退**。
10. **最终 Release 性能与默认路径升级**。

每个 Issue 按项目正式流程独立 Freeze、整改、Web B Fix Review、Web A Final Acceptance；不得因为父任务存在而批量关闭。

---

## 19. 设备与证据等级

当前产品目标是 Redroid Android 13 x86_64，因此授权的目标 Redroid 运行时是有效产品证据。

主门禁应为：

```text
授权的 5556 目标 Redroid
+ 当前 APK hash 精确匹配
+ 当前 SHA
+ 人工真实 Pinch
+ 4K SMB
+ OFF/A/B 或 OFF/A
+ Benchmark variant 性能
+ Final Release 关键复验
```

仍需保持：

- 5555 永远只读；
- ADB 注入不能替代人工双指；
- Debug 不能替代 Release；
- 历史 APK 不能替代当前 SHA；
- 单次短片不能替代长稳；
- 非 Redroid 实体 Android 仅在另行批准跨硬件兼容声明时成为强制项。

---

## 20. 候选产品 SLO

以下门槛是待真机校准和正式 Freeze 的产品候选，不代表当前 PASS：

| 指标 | 候选门槛 |
|---|---:|
| Renderer ON 相比 `RENDER_OFF_FIXED_LAYOUT` 的 jank 增量 | ≤ 0.5 个百分点 |
| deadline miss 比例 | ≤ 1% |
| 视频掉帧率百分点增量 | ≤ 0.1 个百分点，前提是分母可可信计算 |
| clock model steady error | ≤ 50 ms |
| Seek/倍速后 current-generation 重同步 | ≤ 250 ms，按测试文档事件口径 |
| PLAYING timeline-origin disk/SMB/decode/screenshot/seek | 0 |
| `PINCH_ACTIVE` 上述操作 | 0 |
| 第一帧有效 Pinch 前 active media operation | 0 |
| Crash/ANR/native lifecycle error | 0 |
| 稳态热路径 | 不得存在持续可归因 allocation 流 |

最终公式、分母、排除窗口、样本量和统计方法以 V2 测试文档为准。

---

## 21. Freeze 前检查清单

- [ ] 已重新确认真实分支、HEAD、origin 和工作区。
- [ ] 已确认这是新阶段候选，不覆盖当前项目阶段。
- [ ] Canvas A 先实施，并有 A 达标即停止的产品门。
- [ ] 两种 OFF 已区分。
- [ ] 唯一 Frame Owner 已冻结，不存在双循环。
- [ ] Pinch request、quiescing、active、commit 语义已区分。
- [ ] PinchInteractionToken 在激活前抬手/取消时不可逆撤销，ACTIVE 后 pause=false 有 fail-closed 迁移。
- [ ] 播放恢复只由唯一 `PlayResumeGate` 放行并等待 thumbnail quiescence。
- [ ] `activeMediaOperationCount` 的统计范围已明确，不包含主播放器持续解码，也不允许 UNKNOWN 静默归类。
- [ ] Native settled 只有在 read/decode/stream close/session release 完成后产生，timeout 不伪造成功。
- [ ] 已确认不会并发调用 `mpv_terminate_destroy()` 和同一 headless context 的其他 API。
- [ ] 【整体 Architecture Freeze 阻断项】`MPV_PROVENANCE_MANIFEST` 全字段、被 hash 工件、转换链和机器验证均可复算，且绑定同一次可复现构建和同一 APK。
- [ ] 【整体 Architecture Freeze 阻断项】`provenance-evidence-envelope.json`、
  `runContextIdentitySha256 + provenanceEvidenceEnvelopeSha256` 可复算且与全部 provenance case、APK
  和最终报告一致；缺失、漂移、重复、字段互换或跨 case 混用均以
  `INVALID_NATIVE_API_PROVENANCE` 非零终止。
- [ ] 六个独立状态轴已冻结。
- [ ] RenderNode 启用条件包含 API、硬件加速、初始化和 display list。
- [ ] RenderNode 性能收益被标为待验证假设。
- [ ] Scene 使用水平 tiles，不是无界巨型节点。
- [ ] Scene model/build、record、swap 线程和队列合同明确。
- [ ] Guard 使用 p99 构建预算，而不是永久半屏 magic number。
- [ ] Bitmap cache owner、无手工 recycle、renderer lease 和 `leaseCount` 语义明确。
- [ ] 同 URI 重载、根重绑和弱远端身份已通过 `MediaInstanceKey`/`MediaContentVersionKey`/`SESSION_ONLY` 处理。
- [ ] Thumbnail Repository 能证明 active、resource-bearing callback 和 headless owner 真正归零。
- [ ] 性能降级、暂停媒体工作降级和 renderer 故障回退已拆开。
- [ ] 正式 B 测量窗口禁止模式漂移。
- [ ] Benchmark variant 与 Final Release 证据分层明确。
- [ ] Redroid 产品证据和非 Redroid 兼容证据已正确分层。
- [ ] Issue 已按根因拆分。
- [ ] 设备、SMB、用户媒体和凭证红线完整保留。

---

## 22. V2 最终架构决策

> **先完成测量、媒体准入、唯一帧循环、缩略图 lease 和 Canvas A；Canvas A 在目标 Redroid 上满足全部门槛时停止。只有 A 未达标且 trace 证明重复静态绘制是主要瓶颈，API 29+ 才进入 RenderNode B。B 必须在硬件加速、有效 display list 和初始化成功时启用，使用水平分块静态场景、active/pending 原子交换和独立 overlay。第二指按下仅发起 Pinch 请求；只有唯一 `PinchActivationGate` 全部条件满足后，才允许第一帧有效缩放；播放恢复只由唯一 `PlayResumeGate` 放行。PLAYING、播放恢复完成后和 `PINCH_ACTIVE` 的 timeline-origin 磁盘/SMB/decode/screenshot/seek 必须为零。**

文档状态：`ARCHITECTURE V2 STATUS: REVISION CANDIDATE — NOT FROZEN`
