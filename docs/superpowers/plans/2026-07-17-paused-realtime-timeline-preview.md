# 暂停式实时时间线预览实施计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**修订历史:**
- V1 (2026-07-17): 将暂停式实时预览设计拆分为可测试的定位协调、播放器事件、UI 和真机回归任务。
- V2 (2026-07-17): 根据真机拖动日志增加相同目标去重，并将 exact seek 超时从伪造成功改为保持暂停的失败状态。
- V3 (2026-07-17): 增加 500ms 预览节流回归测试，并在 SMB 4K 文件上验证采样预览与松手精确定位。
- V4 (2026-07-17): 增加双指缩放暂停/恢复播放的回归测试，并将缩放手势生命周期接入时间线控制器。
- V5 (2026-07-17): 预览 POC 改用精确 seek，并将预览 in-flight 释放从命令返回迁移到 libmpv 播放重启事件。
- V6 (2026-07-17): 记录 NAS 4K HEVC 真机 POC：精确预览实际完成约 0.55-0.68 秒，移除临时诊断日志后交付正式 APK。
- V7 (2026-07-17): 普通时间线增加稀疏主刻度，并将缩放中的缩略图缓存读取推迟到双指松开后。
- V8 (2026-07-18): 缩放逐帧更新仅由详情时间线自身重绘完成，移除控制器的双视图重绑；增加缩小手势倍率回归测试。
- V9 (2026-07-18): 增加缩放期 rebind/seek 契约与合成测量测试；拖动→捏合改为 suspendPreview，缩放期设置 operating 标志。
- V10 (2026-07-18): 根因热修转入 `2026-07-18-timeline-perf-rootcause-hotfix.md`：播放/拖动禁止逐帧槽位刷新；预览 seek 在 `PLAYBACK_RESTART` 之外增加超时完成以防 4K 卡住。
- V11 (2026-07-18): R0-3 完成：删除生产代码中的 `MainGrabThumbnailProvider`；新增 classpath 回归测试；Scrub 接线保持 `DisabledPreviewProvider`。
- V12 (2026-07-18): R0-4 文档对齐：正文与 Task 表述统一为 `absolute+exact`；快速定位不再写 keyframes；注明历史步骤中“期望仍为 keyframes”已过时。

**Goal:** 在不引入第二解码器的前提下，使时间线拖动以真实播放 Surface 跟随最新位置预览，并消除截图队列、黑色遮罩和缩放 seek。

**Architecture:** `TimelineSeekCoordinator` 作为纯 Kotlin 状态机管理一条执行中的快速定位（`absolute+exact`）和一个可覆盖的最新目标。`TimelineController` 只在协调器要求时向 `MpvCommandGate` 提交命令，并以 `MPV_EVENT_PLAYBACK_RESTART`（及超时）回送完成；视频始终由主播放器 Surface 绘制。详情时间线为底部面板，位置数据使用 `time-pos/full` 的 `Double`。预览 Provider 为 `DisabledPreviewProvider`。

**Tech Stack:** Kotlin、Android View/XML、JUnit4、libmpv、ADB、Gradle。

## 当前实现事实（以代码为准）

- `TimelineController.buildSeekCommand(Fast|Exact)` → `absolute+exact`。
- 生产代码无 `MainGrabThumbnailProvider`；`MPVActivity` 仅注入 `DisabledPreviewProvider`。
- 缩放热路径由详情条带自行 `invalidate()`，松手后再完整刷新；播放进度走墙钟外推轻量重绘。

## 全局约束

- 只修改 `E:\Qin\ai\redroid_player\github\mpv-android` 内与时间线修复直接相关的文件；保留现有未提交和未跟踪改动。
- 拖动预览禁止调用 `screenshot-raw`、`grabThumbnail`（时间线路径）、全屏 Bitmap 遮罩或第二播放器。
- 快速拖动时最多保留一条执行中的 `absolute+exact` 预览 seek 和一个可覆盖的最新目标；松手或取消只执行一次最终 `absolute+exact`。
- 双指缩放不得发起 seek、截图或缩略图生成；刷新合并到下一显示帧。
- 生产代码必须遵循 RED → GREEN → REFACTOR；每项行为先观察到测试按预期失败。
- 真机验收目标为 `192.168.192.159:5556`（可写）；`192.168.192.159:5555` 只读参考。测试视频使用用户现有的 4K SMB 媒体，不记录 SMB 凭证。

---

## 文件结构

- 新建 `app/src/main/java/is/xyz/mpv/timeline/TimelineSeekCoordinator.kt`：纯状态机，输出快速/精确 seek 动作。
- 新建 `app/src/test/java/is/xyz/mpv/timeline/TimelineSeekCoordinatorTest.kt`：验证最新目标覆盖、松手、取消和恢复时机。
- 修改 `app/src/main/java/is/xyz/mpv/timeline/TimelineController.kt`：接入协调器、移除截图预览链路、合并 UI 刷新。
- 修改 `app/src/main/java/is/xyz/mpv/timeline/TimelinePreviewProvider.kt`：删除主播放器截图式 Scrub 实现及其调用；保留非 Scrub 缩略图接口仅在确有独立来源时使用。
- 修改 `app/src/main/java/is/xyz/mpv/MPVView.kt`、`app/src/main/java/is/xyz/mpv/Utils.kt`、`app/src/main/java/is/xyz/mpv/MPVActivity.kt`：传递 `time-pos/full` 的 `Double` 并保持真实 Surface 可见。
- 修改 `app/src/main/java/is/xyz/mpv/timeline/TimelineStripView.kt`：按显示帧合并缩放回调。
- 修改 `app/src/main/res/layout/player.xml`：移除 Scrub 黑色全屏遮罩和详情静态预览区，详情根布局固定到底部。

## Task 1：定位协调器与回归测试

**Files:**
- Create: `app/src/main/java/is/xyz/mpv/timeline/TimelineSeekCoordinator.kt`
- Create: `app/src/test/java/is/xyz/mpv/timeline/TimelineSeekCoordinatorTest.kt`

**Interfaces:**

```kotlin
sealed interface TimelineSeekAction {
    data class Fast(val timeSec: Double) : TimelineSeekAction
    data class Exact(val timeSec: Double, val restorePlayback: Boolean) : TimelineSeekAction
}

class TimelineSeekCoordinator {
    fun begin(startTimeSec: Double)
    fun move(timeSec: Double): TimelineSeekAction?
    fun onFastSeekFinished(): TimelineSeekAction?
    fun end(timeSec: Double): TimelineSeekAction?
    fun cancel(): TimelineSeekAction?
    fun onExactSeekConfirmed()
}
```

- [ ] **Step 1：写失败测试——快速移动只保留最新目标。**

```kotlin
@Test fun movingWhileFastSeekRuns_replacesPendingTarget() {
    val coordinator = TimelineSeekCoordinator()
    coordinator.begin(10.0)
    assertEquals(TimelineSeekAction.Fast(20.0), coordinator.move(20.0))
    assertNull(coordinator.move(30.0))
    assertNull(coordinator.move(40.0))
    assertEquals(TimelineSeekAction.Fast(40.0), coordinator.onFastSeekFinished())
}
```

- [ ] **Step 2：运行失败测试。**

Run: `set JAVA_HOME=D:\Dev\Tools\MicrosoftOpenJDK21\jdk-21.0.11+10 && gradlew.bat :app:testDebugUnitTest --tests is.xyz.mpv.timeline.TimelineSeekCoordinatorTest`

Expected: 编译失败，提示 `TimelineSeekCoordinator` 或测试目标不存在。

- [ ] **Step 3：补充失败测试——松手、取消各自只输出一次 exact seek。**

```kotlin
@Test fun endWhileFastSeekRuns_discardsPendingAndThenSeeksExactFinalTarget() { /* 断言 Fast(20) 完成后只得到 Exact(50, true) */ }
@Test fun cancelWhileFastSeekRuns_discardsPendingAndThenSeeksExactStartTarget() { /* 断言 Fast(20) 完成后只得到 Exact(10, true) */ }
@Test fun endWithoutFastSeek_startsExactSeekImmediately() { /* 断言 Exact(50, true) */ }
```

- [ ] **Step 4：实现最小协调器。**

实现私有 `Phase`（`IDLE`、`SCRUBBING`、`ENDING`、`CANCELLING`），仅保存 `fastInFlight`、`pendingFastTarget`、`finalTarget`、`startTarget`。`move` 在无执行命令时返回 `Fast`，否则只覆盖待处理目标；`end`/`cancel` 清除待处理目标，并在执行命令结束后返回唯一的 `Exact`。

- [ ] **Step 5：运行协调器测试并确认通过。**

Run: `gradlew.bat :app:testDebugUnitTest --tests is.xyz.mpv.timeline.TimelineSeekCoordinatorTest`

Expected: PASS，所有新增断言通过。

## Task 2：控制器接入最新目标优先机制

**Files:**
- Modify: `app/src/main/java/is/xyz/mpv/timeline/TimelineController.kt`
- Modify: `app/src/main/java/is/xyz/mpv/timeline/TimelinePreviewProvider.kt`
- Test: `app/src/test/java/is/xyz/mpv/timeline/TimelineSeekCoordinatorTest.kt`

- [ ] **Step 1：为控制器命令派发写失败测试。**

将 `TimelineSeekCoordinator` 的动作映射抽为内部可测试函数，断言 `Fast` 与 `Exact` 均调用 `seek <t> absolute+exact`，并且不调用 `TimelinePreviewProvider.request` 或 `grabCurrent`。

- [ ] **Step 2：运行测试并确认因映射不存在或仍依赖截图而失败。**

Run: `gradlew.bat :app:testDebugUnitTest --tests is.xyz.mpv.timeline.TimelineSeekCoordinatorTest`

Expected: FAIL，原因是新的动作映射尚未实现。

- [ ] **Step 3：以最小方式改造 `TimelineController`。**

1. `beginScrub` 仅保存快照、暂停播放器、调用 `coordinator.begin`，不静音、不抓取当前帧、不显示遮罩。
2. `moveScrub` 立即更新 `model.playheadT` 和条带；向协调器传入时间。若得到 `Fast`，通过 `MpvCommandGate` 发送 `absolute+exact`；完成信号为 `MPV_EVENT_PLAYBACK_RESTART`（或超时），再调用 `onFastSeekFinished` 并继续派发其返回动作。
3. `endScrub` 与 `cancelScrub` 分别调用协调器。仅在协调器返回 `Exact` 时发送 `absolute+exact`；收到 `time-pos/full` 容差确认或超时后才恢复原播放状态。
4. 不得接线任何主实例截图预览 Provider；`MainGrabThumbnailProvider` 已删除。不得为保留旧接口而继续后台截图。

- [ ] **Step 4：运行时间线单元测试。**

Run: `gradlew.bat :app:testDebugUnitTest --tests is.xyz.mpv.timeline.*`

Expected: PASS；既有 `ScrubStateMachineTest` 不得退化。

## Task 3：高精度播放位置与按帧 UI 合并

**Files:**
- Modify: `app/src/main/java/is/xyz/mpv/MPVView.kt`
- Modify: `app/src/main/java/is/xyz/mpv/Utils.kt`
- Modify: `app/src/main/java/is/xyz/mpv/MPVActivity.kt`
- Modify: `app/src/main/java/is/xyz/mpv/timeline/TimelineController.kt`
- Modify: `app/src/main/java/is/xyz/mpv/timeline/TimelineStripView.kt`

- [ ] **Step 1：写失败测试——播放器位置不截断为整数秒。**

```kotlin
@Test fun timelineReceivesFractionalPlaybackPosition() {
    // 用 12.75 作为输入，断言控制器模型得到 12.75，而非 12.0
}
```

- [ ] **Step 2：运行测试并确认当前整数秒路径导致失败。**

Run: `gradlew.bat :app:testDebugUnitTest --tests is.xyz.mpv.timeline.TimelineSeekCoordinatorTest`

Expected: FAIL，当前路径会把 12.75 截断为 12。

- [ ] **Step 3：实现双精度事件和刷新合并。**

1. 观察 `time-pos/full`（`MPV_FORMAT_DOUBLE`），在 `PlaybackStateCache` 增加双精度位置字段，并保持旧整数秒字段只供不支持小数的旧 UI 使用。
2. `MPVActivity` 把双精度位置传给 `TimelineController.onPlaybackTime` 和 `onMpvTimePos`。
3. `TimelineController` 使用 `Choreographer` 或等价的主线程单帧任务合并 `rebindViews` 与 `refreshSlotsFromCacheOnly`；同一帧最多执行一次。
4. `TimelineStripView` 的 `onScale` 只记录最新密度并请求下一帧回调；该回调一次性通知 `onDensityChanged` 并 `invalidate`。缩放回调中不触发视频命令。

- [ ] **Step 4：运行相邻时间线测试。**

Run: `gradlew.bat :app:testDebugUnitTest --tests is.xyz.mpv.timeline.*`

Expected: PASS。

## Task 4：真实 Surface 详情面板与黑屏移除

**Files:**
- Modify: `app/src/main/res/layout/player.xml`
- Modify: `app/src/main/java/is/xyz/mpv/MPVActivity.kt`
- Modify: `app/src/main/java/is/xyz/mpv/timeline/TimelineController.kt`

- [ ] **Step 1：写失败的布局/控制器测试。**

断言详情模式不再请求静态预览、普通拖动不调用 `showScrubOverlay`，且详情根节点为底部 `wrap_content` 面板而不是 `match_parent` 不透明全屏层。

- [ ] **Step 2：运行测试并确认它因旧遮罩/全屏布局而失败。**

Run: `gradlew.bat :app:testDebugUnitTest --tests is.xyz.mpv.timeline.*`

Expected: FAIL，测试可定位到旧遮罩或布局属性。

- [ ] **Step 3：实施最小布局修改。**

1. 删除 `timelineScrubOverlay` 和 `timelineDetailPreview`，并清理对应 ViewBinding 调用。
2. `timelineDetailRoot` 改为贴底、`wrap_content` 高度、半透明面板背景；保留关闭按钮、HUD 和 `timelineDetailStrip`。
3. `showDetail` 只切换底部面板与时间线条带，不隐藏或覆盖 MPV 的 Surface；取消 `showScrubOverlay`/`hideScrubOverlay` 的 Host 职责。

- [ ] **Step 4：构建并运行时间线测试。**

Run: `gradlew.bat :app:assembleDebug :app:testDebugUnitTest --tests is.xyz.mpv.timeline.*`

Expected: BUILD SUCCESSFUL，时间线测试 PASS。

## Task 5：代码审查、安装与真机回归

**Files:**
- Review: 上述所有修改文件。

- [ ] **Step 1：静态审查。**

检查 `rg -n "screenshot-raw|grabThumbnailKeepAspect|timelineScrubOverlay|timelineDetailPreview" app/src/main` 的命中。时间线拖动路径不得保留任何截图或全屏遮罩调用；允许不相关的 native 缩略图能力保留，但必须没有时间线调用链。

- [ ] **Step 2：完成构建与测试基线。**

Run: `set JAVA_HOME=D:\Dev\Tools\MicrosoftOpenJDK21\jdk-21.0.11+10 && set ANDROID_HOME=D:\Dev\Android\sdk && gradlew.bat :app:testDebugUnitTest :app:assembleDebug`

Expected: BUILD SUCCESSFUL；若缺 SDK 或既有测试失败，记录原始输出并停止，不将失败归因于本修复。

- [ ] **Step 3：安装并采集真机基线。**

Run:

```powershell
D:\Dev\Android\sdk\platform-tools\adb.exe connect 192.168.192.159:5555
D:\Dev\Android\sdk\platform-tools\adb.exe -s 192.168.192.159:5555 install -r app\build\outputs\apk\debug\app-debug.apk
D:\Dev\Android\sdk\platform-tools\adb.exe -s 192.168.192.159:5555 logcat -c
```

- [ ] **Step 4：执行手工真机回归。**

1. 打开同一 4K SMB 视频，播放 10 秒。
2. 连续拖动迷你时间线 10 秒，快速跨越至少 60 秒；松手验证画面落在最终位置且按原状态恢复。
3. 进入详情时间线，确认播放区仍是实时 Surface；连续拖动 10 秒后关闭详情。
4. 在详情时间线双指缩放 10 秒，确认刻度连续变化、播放区不黑屏、日志无 seek。
5. 导出日志、`dumpsys gfxinfo is.xyz.mpv` 和 `dumpsys cpuinfo`。

- [ ] **Step 5：核对验收证据。**

Run:

```powershell
D:\Dev\Android\sdk\platform-tools\adb.exe -s 192.168.192.159:5555 logcat -d | Select-String 'screenshot-raw|queuing seek|Audio device underrun'
D:\Dev\Android\sdk\platform-tools\adb.exe -s 192.168.192.159:5555 shell dumpsys gfxinfo is.xyz
```

Expected: 拖动阶段无 `screenshot-raw`；无连续旧 seek 队列；无拖动引发的音频 underrun；黑屏和详情冻结不复现。若任何项失败，保留日志并回到对应任务排查。

## 自检

- 规格中的暂停、最新目标优先、最终精确定位、取消恢复、双精度游标、缩放零 seek、详情真实 Surface、真机 4K SMB 回归均有对应任务。
- 计划未包含 SMB、第二解码器、缩略图预取或无关 UI 重构。
- 本计划引用的 `TimelineSeekCoordinator`、`TimelineSeekAction` 和命令模式在任务间名称一致。

## Task 6：精确预览与 libmpv 画面完成事件 POC

**Files:**
- Modify: `app/src/main/java/is/xyz/mpv/timeline/TimelineController.kt`
- Modify: `app/src/main/java/is/xyz/mpv/MPVActivity.kt`
- Modify: `app/src/test/java/is/xyz/mpv/timeline/TimelineControllerScrubTest.kt`

**Consumes:** `TimelineSeekAction.Fast`、`MpvEvent.MPV_EVENT_PLAYBACK_RESTART`。

**Produces:** `TimelineController.onMpvPlaybackRestart(): Unit`，仅在预览 seek 执行中释放协调器的 fast in-flight 状态。

- [ ] **Step 1：写失败测试。**

```kotlin
@Test fun buildSeekCommand_preview_returnsExactCommand() {
    assertArrayEquals(
        arrayOf("seek", "20.0", "absolute+exact"),
        TimelineController.buildSeekCommand(TimelineSeekAction.Fast(20.0))
    )
}
```

- [ ] **Step 2：运行失败测试。**

Run: `gradlew.bat :app:testDefaultDebugUnitTest --tests is.xyz.mpv.timeline.TimelineControllerScrubTest.buildSeekCommand_preview_returnsExactCommand`

Expected（历史）：FAIL，当时实现仍为 `absolute+keyframes`。**当前代码已为 `absolute+exact`，该失败期望已过时；回归应期望 PASS。**

- [x] **Step 3：实施最小 POC（已完成）。**

1. `TimelineController.buildSeekCommand(Fast)` 返回 `arrayOf("seek", "<t>", "absolute+exact")`；保持 `Exact` 命令不变。
2. `dispatchFastSeek` 在提交命令前置 `previewSeekInFlight=true`，命令返回后不得调用 `coordinator.onFastSeekFinished()`。
3. 新增 `onMpvPlaybackRestart()`：若 `previewSeekInFlight` 为真，则置假、调用 `coordinator.onFastSeekFinished()`，并派发其返回的最新目标或最终 exact seek。
4. `MPVActivity.eventUi` 收到 `MpvEvent.MPV_EVENT_PLAYBACK_RESTART` 时调用 `timelineController?.onMpvPlaybackRestart()`；该方法只在 UI handler 中运行。

- [ ] **Step 4：运行测试、构建与真机验证。**

Run: `gradlew.bat :app:testDefaultDebugUnitTest :app:assembleDefaultDebug`

Expected: BUILD SUCCESSFUL。安装 `app-default-universal-debug.apk` 后，打开 NAS 原始 4K 视频并连续跨越多个 GOP 拖动；记录 `MPV_EVENT_PLAYBACK_RESTART` 与 `time-pos/full`，确认预览位置不再锁定在关键帧 5-8 秒间隔，并记录每帧实际完成延迟。

## Task 7：普通页稀疏刻度与缩放期缓存刷新延迟

**Files:**
- Modify: `app/src/main/java/is/xyz/mpv/timeline/TimelineStripView.kt`
- Modify: `app/src/main/java/is/xyz/mpv/timeline/TimelineController.kt`
- Modify: `app/src/test/java/is/xyz/mpv/timeline/TimelineControllerScrubTest.kt`

- [ ] **Step 1：写失败测试。**

```kotlin
@Test fun compactRuler_usesThreeMajorTicksAndNoMinorTicks() {
    assertEquals(TimelineStripView.RulerStyle(majorDivisor = 3, minorDivisor = 1),
        TimelineStripView.rulerStyle(compact = true))
}
```

- [ ] **Step 2：运行失败测试。**

Run: `gradlew.bat :app:testDefaultDebugUnitTest --tests is.xyz.mpv.timeline.TimelineControllerScrubTest.compactRuler_usesThreeMajorTicksAndNoMinorTicks`

Expected: FAIL；`RulerStyle` 与 `rulerStyle` 尚不存在。

- [ ] **Step 3：实施最小修改。**

1. 迷你时间线分配 16dp 标尺；使用 `RulerStyle(3, 1)`，只画主刻度与最多三个标签，不画次刻度。
2. `TimelineController.scheduleUiRefresh` 接受 `refreshSlots` 参数并合并同帧请求；缩放的 `onDensityChanged` 传 `false`，缩放结束传 `true`。
3. 缩放期间只保留已有 `bitmaps` 并重绘；不得调用 `TimelinePreviewProvider`、解码、SMB 或磁盘缓存。

- [ ] **Step 4：运行时间线测试、构建并真机验证。**

Run: `gradlew.bat :app:testDefaultDebugUnitTest :app:assembleDefaultDebug`

Expected: BUILD SUCCESSFUL。真机普通播放页可见稀疏时间刻度；详情页缩小与放大均保持暂停，缩放日志无 seek、无缩略图请求，松手后播放状态恢复。
