# 暂停相邻空槽 Seek 填满 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 在详情时间线**已暂停**且非缩放/非 Scrub 时，对播放头附近最多 N 个可见空槽做有界、可取消的主实例 `seek → grabThumbnail → 写 memory cache`，松手/取消后恢复原 `time-pos`，使可见窗两侧不再长期全灰。

**Architecture:** 纯逻辑 `PausedAdjacentFillPlanner` 选出相邻空槽；`PausedAdjacentFillSession` 串行状态机（Seeking→Grabbing→Next|Restoring）；生产经 `MpvCommandGate` 单线程发 `absolute+exact` + grab，用独立 `pausedFillSeekInFlight` 接 `PLAYBACK_RESTART`（不与 Scrub 的 `previewSeekInFlight` 混用）；Controller 接线并在缩放/Scrub/恢复播放/关详情时 cancel+restore。IdleCurrentFrameFill 保持不变并优先于本会话。

**Tech Stack:** Kotlin + JUnit4 + Robolectric；现有 `ThumbnailMemoryCache` / `ThumbnailSlotPlanner` / `MpvCommandGate` / `MPVLib.command`+`grabThumbnail` / `TimelineController.onMpvPlaybackRestart`

## Global Constraints

- 禁止复活 `MainGrabThumbnailProvider` 或 keyframes+grabThumbnail 做 **Scrub 预览**
- 缩放期间：零 seek、零截图、零解码、零 SMB、零本会话调度
- IdleCurrentFrameFill / 9:16 fitCenter 已验收，禁止回退拉伸或扁槽
- **本切片仅暂停时空闲填相邻 N 槽**；非目标：播放中后台 seek 填满、全可见窗填满、磁盘预生成、第二解码实例、Scrub 卡顿、4× 性能债、R0-7
- Gate 内禁止 `submit().get()` 嵌套；seek 与 grab 分步异步，同线程串行即可
- `192.168.192.159:5555` 只读；安装仅 `5556`
- 主工作流：`feature-addition`；叠加 `performance-optimization` + TDD
- 勿改 `github/libmpv`、`github/libsmb2`、`github/mpvKt`
- 默认不 commit/push

---

## 1. 选型说明（相对进度事实源）

`docs/PROJECT-PROGRESS.md` V27 下一切片含「可见空槽后台 seek 填满（高风险）」。按红线降级为更小切片：

| 项 | 本切片 | 非目标（后续债） |
| --- | --- | --- |
| 触发 | 详情可见 **且 paused** | 播放中后台 seek |
| 范围 | 播放头相邻最多 **N=3** 可见空槽 | 整窗/含 pad 全填 |
| 并发 | 全局串行 1 | 多槽并行 |
| 恢复 | 会话结束或 cancel 后一次 restore 到原 `restoreT` | — |

切片 ID：`R0-THUMB-FILL-SEEK-A`（PausedAdjacentSeekFill）。

---

## 2. 契约（钉死）

| 项 | 契约 |
| --- | --- |
| 门禁 | `detailVisible && paused && !densityGestureActive && !scrubbing && !exactInFlight && !operatingTimeline && !pausedFillActive` |
| 选槽 | `planner.plan(model, visibleOnly=true)` 内，以播放头 bucket 为中心左右交替取空桶，最多 3；已 cache hit 跳过。Idle 先填播放头时，本会话通常只取 ≤3 邻槽；用户可见合计最多 Idle(1)+邻槽(3)=4 张，**非** SEEK off-by-one |
| Seek | `["seek", "${tCenter}", "absolute+exact"]`，经 Gate；**不**改 UI `model.playheadT`；`onPlaybackTime` 在会话 `frozenPlayheadT` 期间忽略临时 time-pos（游标钉在 restoreT） |
| 完成信号 | 独立 `pausedFillSeekInFlight`；`onMpvPlaybackRestart` **优先**完成本会话 seek，否则走既有 Scrub `completePreviewSeek` |
| 超时 | 单槽 seek 1.5s 无 restart → 当失败跳过该槽，继续下一槽或 restore |
| Grab | Gate 内 `grabThumbnail(IDLE_GRAB_DIMENSION)`（与 Idle 同源维度）；`operatingTimeline`/缩放/gen 失效 → null |
| 写入 | `scaleToSlot` → `memoryCache.put(TimelineThumbnailKeys.forBucket(...))` → `refreshSlotsFromCacheOnly()` |
| 恢复 | 队列空或 cancel：Gate seek 回 `restoreT`；仍不改播放状态（保持 paused） |
| Cancel | `beginDensityGesture` / `beginScrub` / `closeDetail` / `release` / 用户恢复播放（`!paused` 观察到）→ bump gen、清 inFlight、若曾 seek 则 restore |
| 互斥标志 | 会话使用独立 `pausedAdjacentFillActive`（**不**占用 Scrub 的 `operatingTimeline`，否则 `grabCurrentFrame` 自挡）；BackgroundPlaybackService 同时检查二者 |
| 与 Idle | IdleCurrentFrameFill 先填播放头当前帧；本会话**跳过**已有 cache 的桶；Idle inFlight 时本会话等待（不并行） |
| 失败 | grab null / seek 失败 → 不写 cache；不重试同桶本会话内 |
| 日志 | `TimelinePerf` VERBOSE：`pausedFill bucket=… ok=…` / `pausedFill cancel reason=…` |

---

## 3. 文件

| 文件 | 职责 |
| --- | --- |
| Create: `github/mpv-android/app/src/main/java/is/xyz/mpv/timeline/PausedAdjacentFillPlanner.kt` | 纯函数：从可见槽选出最多 N 个相邻空桶 |
| Create: `github/mpv-android/app/src/main/java/is/xyz/mpv/timeline/PausedAdjacentFillSession.kt` | 纯状态机：可否启动、推进、cancel、是否需 restore |
| Create: `github/mpv-android/app/src/test/java/is/xyz/mpv/timeline/PausedAdjacentFillPlannerTest.kt` | Planner 单测 |
| Create: `github/mpv-android/app/src/test/java/is/xyz/mpv/timeline/PausedAdjacentFillSessionTest.kt` | Session 单测 |
| Modify: `github/mpv-android/app/src/main/java/is/xyz/mpv/timeline/TimelineController.kt` | 接线、Gate seek/grab/restore、restart 分流、cancel 点 |
| Create: `github/mpv-android/app/src/test/java/is/xyz/mpv/timeline/TimelinePausedAdjacentFillTest.kt` | Controller：缩放/Scrub/播放中零 seek；暂停填槽；cancel restore；MainGrab 回归 |
| Modify: `docs/PROJECT-PROGRESS.md` | V28 + 阻断项/下一切片 |
| Create: `docs/superpowers/reviews/2026-07-19-paused-adjacent-seek-fill-plan-adversarial-review.md` | 计划对抗审核 |
| Create: `docs/superpowers/reviews/2026-07-19-paused-adjacent-seek-fill-adversarial-review.md` | 实现对抗审核（编码后） |

---

## 4. 任务

### Task 1: PausedAdjacentFillPlanner（RED→GREEN）

**Files:**

- Create: `PausedAdjacentFillPlanner.kt`
- Test: `PausedAdjacentFillPlannerTest.kt`

**Interfaces:**

- Produces:

```kotlin
package `is`.xyz.mpv.timeline

/**
 * 从可见槽中以播放头桶为中心左右交替挑选空槽，最多 [maxSlots]。
 */
class PausedAdjacentFillPlanner(private val maxSlots: Int = 3) {
    fun pickEmptyAdjacent(
        visibleSlots: List<ThumbSlot>,
        playheadBucket: Long,
        cacheHasBucket: (Long) -> Boolean
    ): List<ThumbSlot>
}
```

- [ ] **Step 1: Write failing tests**

```kotlin
package `is`.xyz.mpv.timeline

import org.junit.Assert.assertEquals
import org.junit.Test

class PausedAdjacentFillPlannerTest {
    private fun slot(b: Long) = ThumbSlot(b, b + 0.5)

    @Test
    fun pick_skipsCachedAndCapsAtMax() {
        val visible = listOf(slot(0), slot(1), slot(2), slot(3), slot(4))
        val cached = setOf(2L)
        val p = PausedAdjacentFillPlanner(maxSlots = 3)
        val got = p.pickEmptyAdjacent(visible, playheadBucket = 2L) { cached.contains(it) }
        assertEquals(listOf(1L, 3L, 0L), got.map { it.timeBucketSec })
    }

    @Test
    fun pick_emptyWhenAllCached() {
        val visible = listOf(slot(1), slot(2), slot(3))
        val p = PausedAdjacentFillPlanner(3)
        val got = p.pickEmptyAdjacent(visible, 2L) { true }
        assertEquals(emptyList<ThumbSlot>(), got)
    }

    @Test
    fun pick_playheadEmptyFirst() {
        val visible = listOf(slot(5), slot(6), slot(7))
        val p = PausedAdjacentFillPlanner(2)
        val got = p.pickEmptyAdjacent(visible, 6L) { false }
        assertEquals(listOf(6L, 5L), got.map { it.timeBucketSec })
    }
}
```

- [ ] **Step 2: Run tests — expect FAIL**（类不存在）

```powershell
Set-Location E:\Qin\ai\redroid_player\github\mpv-android
$env:JAVA_HOME='D:\Dev\Tools\MicrosoftOpenJDK21\jdk-21.0.11+10'
$env:ANDROID_HOME='D:\Dev\Android\sdk'
$env:ANDROID_SDK_ROOT='D:\Dev\Android\sdk'
.\gradlew.bat :app:testDefaultDebugUnitTest --tests is.xyz.mpv.timeline.PausedAdjacentFillPlannerTest
```

- [ ] **Step 3: Minimal implementation**

```kotlin
package `is`.xyz.mpv.timeline

class PausedAdjacentFillPlanner(private val maxSlots: Int = 3) {
    fun pickEmptyAdjacent(
        visibleSlots: List<ThumbSlot>,
        playheadBucket: Long,
        cacheHasBucket: (Long) -> Boolean
    ): List<ThumbSlot> {
        if (maxSlots <= 0 || visibleSlots.isEmpty()) return emptyList()
        val byBucket = LinkedHashMap<Long, ThumbSlot>()
        for (s in visibleSlots) byBucket[s.timeBucketSec] = s
        val orderedBuckets = byBucket.keys.toList()
        val centerIdx = orderedBuckets.indexOf(playheadBucket).let { idx ->
            if (idx >= 0) idx else {
                // 播放头不在可见列表：取最接近的下标
                orderedBuckets.indices.minByOrNull { i ->
                    kotlin.math.abs(orderedBuckets[i] - playheadBucket)
                } ?: return emptyList()
            }
        }
        val out = ArrayList<ThumbSlot>(maxSlots)
        fun tryAdd(idx: Int) {
            if (out.size >= maxSlots) return
            if (idx !in orderedBuckets.indices) return
            val b = orderedBuckets[idx]
            if (cacheHasBucket(b)) return
            val slot = byBucket[b] ?: return
            if (out.any { it.timeBucketSec == b }) return
            out.add(slot)
        }
        tryAdd(centerIdx)
        var delta = 1
        while (out.size < maxSlots && delta <= orderedBuckets.size) {
            tryAdd(centerIdx - delta)
            tryAdd(centerIdx + delta)
            delta++
        }
        return out
    }
}
```

- [ ] **Step 4: Run tests — expect PASS**

- [ ] **Step 5: Commit** — 本轮用户未要求，跳过

---

### Task 2: PausedAdjacentFillSession（RED→GREEN）

**Files:**

- Create: `PausedAdjacentFillSession.kt`
- Test: `PausedAdjacentFillSessionTest.kt`

**Interfaces:**

- Produces:

```kotlin
package `is`.xyz.mpv.timeline

enum class PausedFillPhase { Idle, Seeking, Grabbing, Restoring }

data class PausedFillStart(
    val accepted: Boolean,
    val first: ThumbSlot? = null,
    val restoreT: Double = 0.0
)

data class PausedFillAdvance(
    val nextSeek: ThumbSlot? = null,
    val restoreT: Double? = null, // non-null → 应 restore
    val finished: Boolean = false
)

/**
 * 暂停相邻填槽会话状态机（无 Android / 无 MPV 依赖）。
 * 并发：同时最多一个 Seeking/Grabbing/Restoring。
 */
class PausedAdjacentFillSession {
    val phase: PausedFillPhase
    val active: Boolean
    val generation: Int

    fun tryStart(
        allowed: Boolean,
        slots: List<ThumbSlot>,
        restoreT: Double
    ): PausedFillStart

    /** seek 完成（ok 或超时失败）后进入 Grabbing；调用方随即 grab。 */
    fun onSeekFinished(ok: Boolean): Boolean // true → 应 grab 当前槽

    fun onGrabFinished(success: Boolean): PausedFillAdvance

    /** cancel：若已离开 Idle 且尚未 Restoring 完成，返回需要 restore 的 T。 */
    fun cancel(): Double?
}
```

- [ ] **Step 1: Write failing tests**

```kotlin
@Test
fun tryStart_rejectsWhenNotAllowedOrEmpty() {
    val s = PausedAdjacentFillSession()
    assertFalse(s.tryStart(false, listOf(ThumbSlot(1, 1.5)), 10.0).accepted)
    assertFalse(s.tryStart(true, emptyList(), 10.0).accepted)
}

@Test
fun happyPath_threeSlots_thenRestore() {
    val s = PausedAdjacentFillSession()
    val slots = listOf(ThumbSlot(1, 1.5), ThumbSlot(2, 2.5), ThumbSlot(3, 3.5))
    val start = s.tryStart(true, slots, restoreT = 9.0)
    assertTrue(start.accepted)
    assertEquals(1L, start.first!!.timeBucketSec)
    assertTrue(s.onSeekFinished(true))
    var adv = s.onGrabFinished(true)
    assertEquals(2L, adv.nextSeek!!.timeBucketSec)
    assertTrue(s.onSeekFinished(true))
    adv = s.onGrabFinished(true)
    assertEquals(3L, adv.nextSeek!!.timeBucketSec)
    assertTrue(s.onSeekFinished(true))
    adv = s.onGrabFinished(true)
    assertNull(adv.nextSeek)
    assertEquals(9.0, adv.restoreT!!, 0.0)
    // 模拟 restore 完成
    assertEquals(PausedFillPhase.Idle, /* after session marks restore done */ 
        run {
            // 实现应提供 onRestoreFinished()
            s.onRestoreFinished()
            s.phase
        })
}

@Test
fun cancel_midSeek_requestsRestore() {
    val s = PausedAdjacentFillSession()
    s.tryStart(true, listOf(ThumbSlot(1, 1.5)), 4.0)
    val restore = s.cancel()
    assertEquals(4.0, restore!!, 0.0)
}
```

实现时补充 `onRestoreFinished()` 使 phase 回 Idle；`cancel()` 在 Idle 返回 null；已在 Restoring 时返回 null（避免双重 restore）。

- [ ] **Step 2–4:** RED → 实现 → GREEN（同 Task1 环境变量 + `--tests …PausedAdjacentFillSessionTest`）

- [ ] **Step 5:** 跳过 commit

---

### Task 3: TimelineController 接线 + RED Controller 测

**Files:**

- Modify: `TimelineController.kt`
- Create: `TimelinePausedAdjacentFillTest.kt`

**Interfaces:**

- Consumes: Planner + Session；复用 `idleGrabDispatcher` / `frameSource` / `scaleToSlot` / `refreshSlotsFromCacheOnly`
- 新增注入（便于单测，默认生产实现）：

```kotlin
fun interface PausedFillSeekDispatcher {
    /** 在 Gate 线程发 seek；完成后由 Controller.onMpvPlaybackRestart / 超时调用 complete。 */
    fun dispatchSeek(tSec: Double)
}
```

默认：`MpvCommandGate.execute { MPVLib.command(arrayOf("seek", "$tSec", "absolute+exact")) }`

**Controller 关键字段/行为（钉死）：**

```kotlin
private val adjacentPlanner = PausedAdjacentFillPlanner(maxSlots = 3)
private val pausedFillSession = PausedAdjacentFillSession()
private var pausedFillSeekInFlight = false
private var pausedFillSeekTimeout: Runnable? = null
private var pausedFillCurrentSlot: ThumbSlot? = null
// 构造参数可选：
// pausedFillSeekDispatcher: PausedFillSeekDispatcher = default
```

```kotlin
private fun maybeSchedulePausedAdjacentFill() {
    if (densityGestureActive || !host.isPaused() || !host.isDetailVisible()) return
    if (coordinator.scrubbingActive || exactInFlight || operatingTimeline) return
    if (pausedFillSession.active) return
    // Idle 当前帧 in-flight：让 Idle 先完成（fillScheduler 无公开 inFlight 时可先 maybeScheduleIdleFill，成功后再调本方法）
    val visible = planner.plan(model, visibleOnly = true).toList() // 拷贝，避免 reusable 被刷
    val playheadBucket = planner.bucketFor(model, model.playheadT)
    val slots = adjacentPlanner.pickEmptyAdjacent(visible, playheadBucket) { b ->
        memoryCache.get(TimelineThumbnailKeys.forBucket(model, b)) != null
    }
    val start = pausedFillSession.tryStart(
        allowed = true,
        slots = slots,
        restoreT = model.playheadT
    )
    if (!start.accepted) return
    setOperatingFlag(true)
    beginPausedFillSeek(start.first!!)
}

private fun beginPausedFillSeek(slot: ThumbSlot) {
    pausedFillCurrentSlot = slot
    pausedFillSeekInFlight = true
    armPausedFillSeekTimeout()
    pausedFillSeekDispatcher.dispatchSeek(slot.tCenter)
}

fun onMpvPlaybackRestart() {
    if (pausedFillSeekInFlight) {
        completePausedFillSeek(ok = true)
        return
    }
    completePreviewSeek("restart")
}
```

Grab 路径：`completePausedFillSeek` → `onSeekFinished` → Gate/`idleGrabDispatcher` 内 `frameSource.grabCurrentFrame` → main `applyPausedFillGrab` → `onGrabFinished` → nextSeek 或 restore。

**Cancel 点（必须调用 `cancelPausedAdjacentFill(reason)`）：**

- `beginDensityGesture`
- `beginScrub`（已有 `cancelIdleFill` 旁）
- `closeDetail`
- `release`
- 播放恢复：在 `onPlaybackTime` 或单独 `onPauseChanged(paused: Boolean)`——若无现成钩子，于 `maybeSchedulePausedAdjacentFill` 入口与 `openDetail` 后检查 `!host.isPaused()` 时 cancel；并在 MPVActivity pause 属性变化处调 `timelineController?.onHostPauseChanged(paused)`（最小一行接线）

Restore：`cancel()` 或 advance.restoreT → `beginPausedFillSeek` 风格但标记 Restoring，完成后 `onRestoreFinished` + 若非 scrubbing 则 `setOperatingFlag(false)`。

**重要：** restore/seek 过程中 **禁止** 更新 `model.playheadT` 到填槽目标。

- [ ] **Step 1: RED tests**（`TimelinePausedAdjacentFillTest.kt`）

```kotlin
@Test
fun playing_doesNotDispatchPausedFillSeek() { /* host paused=false；计数 seekDispatcher=0 */ }

@Test
fun densityGesture_cancelsAndNoSeek() { /* beginDensity；seek=0 */ }

@Test
fun scrub_cancelsPausedFill() { /* 启动会话后 beginScrub；session 非 active；有 restore 调度 */ }

@Test
fun pausedDetail_emptyNeighbors_dispatchesSeekThenGrabAndCaches() {
    // Fake seekDispatcher 立即回调 onMpvPlaybackRestart
    // Fake frameSource 返回 bitmap
    // 断言 cache 含邻桶、seek 次数 <= 3+1(restore)
}

@Test
fun mainGrabProvider_stillAbsentFromClasspath() {
    assertFalse(
        runCatching {
            Class.forName("is.xyz.mpv.timeline.MainGrabThumbnailProvider")
            true
        }.getOrDefault(false)
    )
}
```

- [ ] **Step 2:** Run — FAIL  
- [ ] **Step 3:** Implement Controller wiring（最小改动；复用 `IDLE_GRAB_DIMENSION` / `scaleToSlot`）  
- [ ] **Step 4:** GREEN + 全量单测  
- [ ] **Step 5:** 跳过 commit

**触发时机：**

1. `openDetail` 且 paused：Idle 调度后 `main.post { maybeSchedulePausedAdjacentFill() }`（让 Idle 先抢播放头桶）
2. Idle `applyIdleGrabResult` success 后调用 `maybeSchedulePausedAdjacentFill()`
3. `endDensityGesture` 松手且 paused：现有 `maybeScheduleIdleFill` 之后再 adjacent

---

### Task 4: 构建、安装、文档

- [ ] **Step 1: 全量测试 + Debug APK**

```powershell
Set-Location E:\Qin\ai\redroid_player\github\mpv-android
$env:JAVA_HOME='D:\Dev\Tools\MicrosoftOpenJDK21\jdk-21.0.11+10'
$env:ANDROID_HOME='D:\Dev\Android\sdk'
$env:ANDROID_SDK_ROOT='D:\Dev\Android\sdk'
.\gradlew.bat :app:testDefaultDebugUnitTest :app:assembleDefaultDebug
```

Expected: `BUILD SUCCESSFUL`

- [ ] **Step 2: 安装 5556（禁止 5555）**

```powershell
adb connect 192.168.192.159:5556
adb -s 192.168.192.159:5556 install -r app\build\outputs\apk\default\debug\app-default-universal-debug.apk
```

- [ ] **Step 3: 更新 `docs/PROJECT-PROGRESS.md`**
  - 修订历史 V28：PausedAdjacentSeekFill 落地状态、门禁、非目标
  - `R0-THUMB-FILL`：Idle+几何 Closed（若用户已验）；SEEK-A Partial/落地说明
  - 下一切片：播放中可见窗 seek 填满仍高风险债；或 4× / R0-5 收口

- [ ] **Step 4: 实现对抗审核文档**落盘  
- [ ] **Step 5:** 不 commit（除非用户本轮要求）

---

## 5. 风险与回滚

| 风险 | 缓解 |
| --- | --- |
| 暂停 seek 造成画面闪到邻帧 | 仅 paused；恢复 restoreT；UI 游标不动 |
| 与 Scrub restart 竞态 | 独立 inFlight；restart 优先 paused fill；beginScrub cancel fill |
| Gate 死锁 | 无嵌套 get；dispatcher 只 execute |
| 拖垮播放 | **播放中零调度**（本切片硬门禁） |
| 复活 MainGrab | classpath 回归测 + 无该类引用 |

**回滚：** 删除 Planner/Session；Controller 去掉 `maybeSchedulePausedAdjacentFill` 与 restart 分流；恢复仅 IdleCurrentFrameFill。

---

## 6. Self-Review

1. **Spec coverage:** 暂停相邻 N 槽 / 门禁 / Gate / cancel+restore / 禁 MainGrab / 禁播放中 seek / 文档 / 单测+APK → 均有 Task  
2. **Placeholder scan:** 无 TBD；测试含可编译骨架  
3. **Type consistency:** `ThumbSlot` / `PausedFillPhase` / `onRestoreFinished` 前后一致  
4. **降级声明：** 明确非目标=播放中全窗填满  

---

## Execution Handoff

计划落盘后须先过计划对抗审核（见 companion review）。通过后方可 Task1 起编码。
