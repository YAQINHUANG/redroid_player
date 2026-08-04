# 时间线缩略图 IdleCurrentFrameFill Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 在非缩放、非 Scrub 热路径下，用主播放器当前已解码帧（不 seek）把播放头所在可见槽写入 `ThumbnailMemoryCache`，使详情时间线可见窗出现部分真实缩略图，而非全灰空槽。

**Architecture:** 抽出可单测的 `IdleCurrentFrameFillScheduler`（是否允许抓取、节流、目标 bucket）；`TimelineController` 在安全窗口调度一次 `CurrentFrameThumbnailSource.grab()`（经 `MpvCommandGate`，无 seek），缩放位图到 `TimelineThumbnailKeys.OUT_W/OUT_H` 后 `memoryCache.put`，再 `refreshSlotsFromCacheOnly()`。缩放期 / Scrub / `operatingTimeline` 一律零调度。

**Tech Stack:** Kotlin + JUnit4 + Robolectric；现有 `ThumbnailMemoryCache` / `ThumbnailSlotPlanner` / `MpvCommandGate` / `MPVLib.grabThumbnail`

## Global Constraints

- 禁止复活 `MainGrabThumbnailProvider` 或 keyframes+grabThumbnail Scrub 预览
- 缩放期间：暂停；零 seek、零 grab、零填槽调度、零 SMB
- 缩放每帧只重绘当前详情时间线；松手后一次完整刷新
- 本切片不做可见空槽后台 seek+grab（记后续债）
- 本切片不修 Scrub 拖动卡顿、不主修 4× 播放卡顿
- `192.168.192.159:5555` 只读；安装仅 `5556`
- 主工作流：`feature-addition`；叠加 `performance-optimization`（热路径）+ TDD
- 勿改 `github/libmpv`、`github/libsmb2`、`github/mpvKt`
- 默认不 commit/push

---

## 1. 范围

### 包含

- **IdleCurrentFrameFill**：详情可见且非热路径时，对**当前播放头 bucket** 用当前帧 `grabThumbnail`（不 seek）填 memory cache
- 节流：播放中仅当 bucket 变化且距上次成功填槽 ≥ `PLAYING_MIN_INTERVAL_MS`；暂停时可立即填当前空桶（仍不 seek）
- 缩放 / Scrub / `exactInFlight` / `operatingTimeline`：取消挂起任务，禁止新调度
- RED 单测：缩放激活期间 `grab` 次数为 0；MainGrab 仍不在 classpath
- 单测 + Debug APK 绿；更新 `PROJECT-PROGRESS`
- 可选 5556 冒烟（人工目视）

### 不包含

- 可见窗全部空槽的后台 seek+grab / 磁盘预生成 / 第二解码实例
- Scrub 预览恢复、拖动热修、4× 性能主修
- 改胶片几何 / chrome Token / R0-7

## 2. 契约（钉死）

| 项 | 契约 |
| --- | --- |
| 触发 | 详情面板可见；`!densityGestureActive && !scrubbing && !exactInFlight && !operatingTimeline` |
| 抓取 | 仅当前已解码帧；**禁止** `seek` 命令进入填槽路径 |
| 写入 | `TimelineThumbnailKeys.forTime(model, planner, playheadT)` → memory；byteSize=`bitmap.byteCount` |
| 刷新 | 写入成功后主线程 `refreshSlotsFromCacheOnly()`（沿用现有路径） |
| 缩放期 | `beginDensityGesture` 取消 pending fill；期间 `maybeScheduleIdleFill` 直接 return |
| Scrub | `beginScrub` 后至 `operatingTimeline=false` 前零 fill |
| 失败 | `grab` 返回 null → 不写 cache、不刷槽；下次节流窗口可再试 |
| 日志 | `TimelinePerf` VERBOSE：`idleFill bucket=… ok=…`（便于 5556 证明缩放期无尖峰） |

## 3. 文件

| 文件 | 职责 |
| --- | --- |
| Create: `github/mpv-android/app/src/main/java/is/xyz/mpv/timeline/IdleCurrentFrameFillScheduler.kt` | 纯逻辑：可否调度、目标 bucket、是否因节流跳过 |
| Create: `github/mpv-android/app/src/main/java/is/xyz/mpv/timeline/CurrentFrameThumbnailSource.kt` | 接口 + 生产实现（Gate + `MPVLib.grabThumbnail`） |
| Modify: `github/mpv-android/app/src/main/java/is/xyz/mpv/timeline/TimelineController.kt` | 接线调度、缩放/Scrub 取消、缩放位图、写 cache、刷槽 |
| Create: `github/mpv-android/app/src/test/java/is/xyz/mpv/timeline/IdleCurrentFrameFillSchedulerTest.kt` | 调度器纯单测 |
| Create: `github/mpv-android/app/src/test/java/is/xyz/mpv/timeline/TimelineIdleThumbnailFillTest.kt` | Controller：缩放期零 grab；暂停填槽；MainGrab 回归仍绿 |
| Modify: `docs/PROJECT-PROGRESS.md` | 修订历史 + 阻断/阶段表 |

---

## 4. 任务

### Task 1: IdleCurrentFrameFillScheduler（RED→GREEN）

**Files:**

- Create: `IdleCurrentFrameFillScheduler.kt`
- Test: `IdleCurrentFrameFillSchedulerTest.kt`

**Interfaces:**

- Produces:

```kotlin
data class IdleFillDecision(
    val shouldGrab: Boolean,
    val bucket: Long = -1L
)

class IdleCurrentFrameFillScheduler(
    private val playingMinIntervalMs: Long = 750L
) {
    fun decide(
        detailVisible: Boolean,
        densityGestureActive: Boolean,
        scrubbing: Boolean,
        exactInFlight: Boolean,
        operatingTimeline: Boolean,
        paused: Boolean,
        playheadT: Double,
        bucketForPlayhead: Long,
        cacheAlreadyHasBucket: Boolean,
        nowMs: Long
    ): IdleFillDecision

    fun onGrabFinished(bucket: Long, success: Boolean, nowMs: Long)
    fun cancel()
}
```

- [ ] **Step 1: Write failing tests**

```kotlin
@Test
fun decide_blocksDuringDensityGesture() {
    val s = IdleCurrentFrameFillScheduler()
    val d = s.decide(
        detailVisible = true,
        densityGestureActive = true,
        scrubbing = false,
        exactInFlight = false,
        operatingTimeline = false,
        paused = true,
        playheadT = 12.0,
        bucketForPlayhead = 3L,
        cacheAlreadyHasBucket = false,
        nowMs = 1000L
    )
    assertFalse(d.shouldGrab)
}

@Test
fun decide_blocksDuringScrubOrOperating() {
    val s = IdleCurrentFrameFillScheduler()
    assertFalse(
        s.decide(
            detailVisible = true, densityGestureActive = false, scrubbing = true,
            exactInFlight = false, operatingTimeline = false, paused = true,
            playheadT = 1.0, bucketForPlayhead = 0L, cacheAlreadyHasBucket = false, nowMs = 1L
        ).shouldGrab
    )
    assertFalse(
        s.decide(
            detailVisible = true, densityGestureActive = false, scrubbing = false,
            exactInFlight = false, operatingTimeline = true, paused = true,
            playheadT = 1.0, bucketForPlayhead = 0L, cacheAlreadyHasBucket = false, nowMs = 1L
        ).shouldGrab
    )
}

@Test
fun decide_pausedEmptyBucket_allowsImmediateGrab() {
    val s = IdleCurrentFrameFillScheduler()
    val d = s.decide(
        detailVisible = true, densityGestureActive = false, scrubbing = false,
        exactInFlight = false, operatingTimeline = false, paused = true,
        playheadT = 12.0, bucketForPlayhead = 5L, cacheAlreadyHasBucket = false, nowMs = 100L
    )
    assertTrue(d.shouldGrab)
    assertEquals(5L, d.bucket)
}

@Test
fun decide_playing_throttlesUntilIntervalAndBucketChange() {
    val s = IdleCurrentFrameFillScheduler(playingMinIntervalMs = 750L)
    assertTrue(
        s.decide(
            detailVisible = true, densityGestureActive = false, scrubbing = false,
            exactInFlight = false, operatingTimeline = false, paused = false,
            playheadT = 1.0, bucketForPlayhead = 1L, cacheAlreadyHasBucket = false, nowMs = 0L
        ).shouldGrab
    )
    s.onGrabFinished(1L, success = true, nowMs = 0L)
    // 同桶、间隔不足
    assertFalse(
        s.decide(
            detailVisible = true, densityGestureActive = false, scrubbing = false,
            exactInFlight = false, operatingTimeline = false, paused = false,
            playheadT = 1.2, bucketForPlayhead = 1L, cacheAlreadyHasBucket = true, nowMs = 100L
        ).shouldGrab
    )
    // 新桶但间隔不足
    assertFalse(
        s.decide(
            detailVisible = true, densityGestureActive = false, scrubbing = false,
            exactInFlight = false, operatingTimeline = false, paused = false,
            playheadT = 10.0, bucketForPlayhead = 2L, cacheAlreadyHasBucket = false, nowMs = 100L
        ).shouldGrab
    )
    // 新桶且间隔够
    assertTrue(
        s.decide(
            detailVisible = true, densityGestureActive = false, scrubbing = false,
            exactInFlight = false, operatingTimeline = false, paused = false,
            playheadT = 10.0, bucketForPlayhead = 2L, cacheAlreadyHasBucket = false, nowMs = 800L
        ).shouldGrab
    )
}

@Test
fun decide_skipsWhenCacheHit() {
    val s = IdleCurrentFrameFillScheduler()
    assertFalse(
        s.decide(
            detailVisible = true, densityGestureActive = false, scrubbing = false,
            exactInFlight = false, operatingTimeline = false, paused = true,
            playheadT = 5.0, bucketForPlayhead = 2L, cacheAlreadyHasBucket = true, nowMs = 1L
        ).shouldGrab
    )
}

@Test
fun cancel_clearsInFlightBookkeeping() {
    val s = IdleCurrentFrameFillScheduler()
    s.onGrabFinished(1L, true, 0L) // 建立 last success
    s.cancel()
    // cancel 后播放节流状态重置，允许再次对空桶调度（paused 路径）
    assertTrue(
        s.decide(
            detailVisible = true, densityGestureActive = false, scrubbing = false,
            exactInFlight = false, operatingTimeline = false, paused = true,
            playheadT = 1.0, bucketForPlayhead = 9L, cacheAlreadyHasBucket = false, nowMs = 10L
        ).shouldGrab
    )
}
```

- [ ] **Step 2: Run tests — expect FAIL**（类不存在）

```powershell
Set-Location E:\Qin\ai\redroid_player\github\mpv-android
$env:JAVA_HOME='D:\Dev\Tools\MicrosoftOpenJDK21\jdk-21.0.11+10'
$env:ANDROID_HOME='D:\Dev\Android\sdk'
$env:ANDROID_SDK_ROOT='D:\Dev\Android\sdk'
.\gradlew.bat :app:testDefaultDebugUnitTest --tests is.xyz.mpv.timeline.IdleCurrentFrameFillSchedulerTest
```

- [ ] **Step 3: Minimal implementation**

```kotlin
package `is`.xyz.mpv.timeline

data class IdleFillDecision(
    val shouldGrab: Boolean,
    val bucket: Long = -1L
)

/**
 * 非热路径 Idle 填槽决策：仅当前播放头 bucket；无 seek。
 * 缩放 / Scrub / operating 一律拒绝。
 */
class IdleCurrentFrameFillScheduler(
    private val playingMinIntervalMs: Long = 750L
) {
    private var lastSuccessBucket: Long = Long.MIN_VALUE
    private var lastSuccessAtMs: Long = Long.MIN_VALUE / 4
    private var inFlight: Boolean = false

    fun decide(
        detailVisible: Boolean,
        densityGestureActive: Boolean,
        scrubbing: Boolean,
        exactInFlight: Boolean,
        operatingTimeline: Boolean,
        paused: Boolean,
        playheadT: Double,
        bucketForPlayhead: Long,
        cacheAlreadyHasBucket: Boolean,
        nowMs: Long
    ): IdleFillDecision {
        if (!detailVisible || densityGestureActive || scrubbing || exactInFlight ||
            operatingTimeline || cacheAlreadyHasBucket || inFlight
        ) {
            return IdleFillDecision(false)
        }
        if (!paused) {
            if (bucketForPlayhead == lastSuccessBucket) {
                return IdleFillDecision(false)
            }
            if (lastSuccessAtMs != Long.MIN_VALUE / 4 &&
                nowMs - lastSuccessAtMs < playingMinIntervalMs
            ) {
                return IdleFillDecision(false)
            }
        }
        inFlight = true
        return IdleFillDecision(true, bucketForPlayhead)
    }

    fun onGrabFinished(bucket: Long, success: Boolean, nowMs: Long) {
        inFlight = false
        if (success) {
            lastSuccessBucket = bucket
            lastSuccessAtMs = nowMs
        }
    }

    fun cancel() {
        inFlight = false
        // 保留 lastSuccess* 以免缩放松手后立刻对同桶狂刷；仅清 inFlight
    }
}
```

注意：`decide` 在 `shouldGrab=true`（播放路径）时置 `inFlight`；暂停路径同样应在 Controller 发起 grab 前调用一个 `markInFlight()` 或在 decide 内统一置位——实现时统一：`shouldGrab` 时一律 `inFlight=true`。上列暂停分支补上 `inFlight = true`。

- [ ] **Step 4: Run tests — expect PASS**

- [ ] **Step 5: Commit** — 仅当用户明确要求；本切片默认跳过

---

### Task 2: CurrentFrameThumbnailSource + Controller 接线（RED→GREEN）

**Files:**

- Create: `CurrentFrameThumbnailSource.kt`
- Modify: `TimelineController.kt`
- Test: `TimelineIdleThumbnailFillTest.kt`

**Interfaces:**

- Consumes: `IdleCurrentFrameFillScheduler`、`ThumbnailSlotPlanner.bucketFor`、`TimelineThumbnailKeys`、`ThumbnailMemoryCache`
- Produces:

```kotlin
fun interface CurrentFrameThumbnailSource {
    /** 抓取当前已解码帧；禁止 seek。返回 null 表示不可用。 */
    fun grabCurrentFrame(dimension: Int): android.graphics.Bitmap?
}
```

生产实现（可放同文件底部）：

```kotlin
object MpvCurrentFrameThumbnailSource : CurrentFrameThumbnailSource {
    private const val DIM = 384
    override fun grabCurrentFrame(dimension: Int): android.graphics.Bitmap? {
        if (TimelineController.operatingTimeline) return null
        return try {
            MpvCommandGate.submit {
                if (TimelineController.operatingTimeline) null
                else {
                    val fmt = MPVLib.getPropertyString("video-format")
                    if (fmt.isNullOrEmpty()) null else MPVLib.grabThumbnail(dimension)
                }
            }.get()
        } catch (_: Throwable) {
            null
        }
    }
}
```

Controller 改动要点：

1. 构造参数增加 `frameSource: CurrentFrameThumbnailSource = MpvCurrentFrameThumbnailSource`（单测注入 Fake）
2. 持有 `IdleCurrentFrameFillScheduler`
3. `maybeScheduleIdleFill()`：在 `onPlaybackTime`（仅详情可见时可节流调用）、`openDetail`、`endDensityGesture` 后（松手完整刷新之后）、`confirmExactSeek`/`failExactSeek` 后、以及 Host 从播放→暂停时可调用
4. 实现：

```kotlin
private fun maybeScheduleIdleFill() {
    if (densityGestureActive) {
        fillScheduler.cancel()
        return
    }
    val bucket = planner.bucketFor(model, model.playheadT)
    val key = TimelineThumbnailKeys.forBucket(model, bucket)
    val decision = fillScheduler.decide(
        detailVisible = host.isDetailVisible(),
        densityGestureActive = densityGestureActive,
        scrubbing = coordinator.scrubbingActive,
        exactInFlight = exactInFlight,
        operatingTimeline = operatingTimeline,
        paused = host.isPaused(),
        playheadT = model.playheadT,
        bucketForPlayhead = bucket,
        cacheAlreadyHasBucket = memoryCache.get(key) != null,
        nowMs = SystemClock.elapsedRealtime()
    )
    if (!decision.shouldGrab) return
    val captureBucket = decision.bucket
    // 后台 Gate 抓取；回到主线程写 cache + refresh
    MpvCommandGate.execute {
        val raw = if (operatingTimeline || densityGestureActive) null
            else frameSource.grabCurrentFrame(384)
        main.post {
            val ok = raw != null && !densityGestureActive && !operatingTimeline &&
                !coordinator.scrubbingActive
            if (ok) {
                val bmp = scaleToSlot(raw!!)
                memoryCache.put(key, bmp, bmp.byteCount)
                refreshSlotsFromCacheOnly()
            }
            fillScheduler.onGrabFinished(captureBucket, ok, SystemClock.elapsedRealtime())
        }
    }
}
```

<!-- markdownlint-disable MD029 -->

5. `beginDensityGesture` / `beginScrub`：`fillScheduler.cancel()`；勿发起新 fill
6. **禁止**在 `onDensityChanged` / `schedulePlayheadPaint` 热路径逐帧调用 decide（播放路径：仅当 bucket 相对 `lastObservedFillBucket` 变化时调用 `maybeScheduleIdleFill`，避免每帧 SHA/decide）
7. `scaleToSlot`：`Bitmap.createScaledBitmap(src, OUT_W, OUT_H, true)`；若尺寸已匹配可直接用

<!-- markdownlint-enable MD029 -->

- [ ] **Step 1: Write failing Controller tests**

```kotlin
@Test
fun densityGesture_active_doesNotInvokeFrameSource() {
    val source = CountingFrameSource()
    val host = FakeHost(detailVisible = true, paused = true)
    val controller = TimelineController(host, frameSource = source, enabled = true)
    controller.onDurationOrViewport(120.0, 800f)
    controller.beginDensityGestureForTest()
    controller.maybeScheduleIdleFillForTest()
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals(0, source.grabCount)
}

@Test
fun pausedDetail_emptyBucket_invokesFrameSourceOnceAndCaches() {
    val bmp = Bitmap.createBitmap(32, 18, Bitmap.Config.ARGB_8888)
    val source = CountingFrameSource(bmp)
    val cache = ThumbnailMemoryCache()
    val host = FakeHost(detailVisible = true, paused = true)
    val controller = TimelineController(
        host, memoryCache = cache, frameSource = source, enabled = true
    )
    controller.onDurationOrViewport(120.0, 800f)
    controller.onPlaybackTime(12.0)
    controller.maybeScheduleIdleFillForTest()
    // 冲刷 Gate：单测 Fake source 同步；若走 Gate 则 await / idle
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals(1, source.grabCount)
    assertTrue(cache.size() >= 1)
}

@Test
fun mainGrabStillAbsentFromClasspath() {
    // 复用或直接调用 MainGrabThumbnailProviderRemovedTest 断言
    val exists = runCatching {
        Class.forName("is.xyz.mpv.timeline.MainGrabThumbnailProvider")
    }.isSuccess
    assertFalse(exists)
}
```

构造函数签名调整须保持现有测试可编译：为 `frameSource` / 显式 `memoryCache` 提供默认参数，位于 `preview` 之后。

- [ ] **Step 2: Run — expect FAIL**

```powershell
.\gradlew.bat :app:testDefaultDebugUnitTest --tests is.xyz.mpv.timeline.TimelineIdleThumbnailFillTest
```

- [ ] **Step 3: Implement wiring**（按上列要点；`maybeScheduleIdleFillForTest` 暴露 internal）

- [ ] **Step 4: Run full unit tests + assemble**

```powershell
.\gradlew.bat :app:testDefaultDebugUnitTest :app:assembleDefaultDebug
```

Expected: BUILD SUCCESSFUL

- [ ] **Step 5: Commit** — 默认跳过，待用户确认

---

### Task 3: 文档 + 对抗审核 + 5556 冒烟

- [ ] **Step 1:** 更新 `docs/PROJECT-PROGRESS.md`（新修订 V24）：本切片状态、验收、残留债（空槽 seek 填满、4×、Scrub 卡顿）
- [ ] **Step 2:** 写实现对抗审核 `docs/superpowers/reviews/2026-07-19-timeline-thumbnail-fill-idle-adversarial-review.md`
- [ ] **Step 3:** 可选装 5556：

```powershell
adb connect 192.168.192.159:5556
adb -s 192.168.192.159:5556 install -r app\build\outputs\apk\default\debug\app-default-universal-debug.apk
adb -s 192.168.192.159:5556 shell am start -n is.xyz.mpv/.home.HomeActivity
```

验收：打开详情时间线，播放或暂停后可见窗至少部分真实缩略图；缩放过程日志无 `idleFill` / 无解码尖峰。人工未验则写「待人工」。

---

## 5. 验收清单

1. RED 单测：缩放激活期间不触发填槽/解码调度；MainGrab 仍不在 classpath  
2. `:app:testDefaultDebugUnitTest` + `:app:assembleDefaultDebug` 绿  
3. 5556：详情时间线部分真实缩略图；缩放期零 grab（日志或行为）— 人工  
4. `PROJECT-PROGRESS` 已更新  
5. 计划与计划对抗审核、实现对抗审核已落盘  

## 6. 回滚

删除/回退 `IdleCurrentFrameFillScheduler`、`CurrentFrameThumbnailSource` 及 `TimelineController` 接线；槽位恢复为空缓存只读行为。无 DB/设置迁移。

## 7. 已知限制（本切片接受）

- 仅填**播放头经过的 bucket**，可见窗两侧仍可能灰槽  
- 当前帧代表「此刻画面」而非桶中心时刻（无 seek 的代价）  
- 磁盘缓存本切片不接入  
- 后台 seek+grab 填满可见窗 → 后续债，接近 MainGrab 风险，本切片不做  

## Self-Review

1. **Spec coverage:** IdleCurrentFrameFill / 缩放零调度 / 禁 MainGrab / 禁 seek 填槽 / 进度文档 / 单测+APK → 均有 Task  
2. **Placeholder scan:** 无 TBD；代码块完整  
3. **Type consistency:** `IdleFillDecision` / `CurrentFrameThumbnailSource` / `maybeScheduleIdleFill` 命名前后一致  
