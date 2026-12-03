package `is`.xyz.mpv.timeline

import android.app.Activity
import android.graphics.Color
import android.widget.LinearLayout
import android.graphics.Bitmap
import android.os.Looper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.Executors
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TimelinePausedCacheFillTest {

    @Before
    fun resetFlags() {
        TimelineController.setOperatingFlag(false)
        TimelineController.setPausedAdjacentFillActive(false)
        TimelineController.useMainSeekFill = false
    }

    @Test
    fun sameController_AFill_switchB_realRefresh_noA_andBRefills() {
        val activityController = Robolectric.buildActivity(Activity::class.java).setup()
        val activity = activityController.get()
        val mini = TimelineStripView(activity)
        val detail = TimelineStripView(activity)
        activity.setContentView(LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            addView(mini, LinearLayout.LayoutParams(800, 100))
            addView(detail, LinearLayout.LayoutParams(800, 200))
        })
        val host = object : DetailHost(paused = true) {
            override fun context(): android.content.Context = activity
            override fun miniStrip(): TimelineStripView = mini
            override fun detailStrip(): TimelineStripView = detail
        }
        val executor = ControlledExecutor()
        val requests = mutableListOf<Pair<String, Double>>()
        val seeks = mutableListOf<Double>()
        val uriA = "file:///tmp/media-a.mkv"
        val uriB = "file:///tmp/media-b.mkv"
        val bitmapA = Bitmap.createBitmap(160, 90, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.RED)
        }
        val bitmapB = Bitmap.createBitmap(160, 90, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.BLUE)
        }
        val cache = ThumbnailMemoryCache()
        val controller = TimelineController(
            host = host,
            memoryCache = cache,
            frameSource = CountingFrameSource(null),
            idleGrabDispatcher = IdleGrabDispatcher { it() },
            seekDispatcher = PausedFillSeekDispatcher { seeks.add(it) },
            filmstripFrameSource = object : FilmstripFrameSource {
                override fun decode(uri: String, tSec: Double, maxWidth: Int, maxHeight: Int): Bitmap {
                    requests.add(uri to tSec)
                    return if (uri == uriA) bitmapA else bitmapB
                }
            },
            filmstripWorkerExecutor = executor
        )
        fun flushMain() = shadowOf(Looper.getMainLooper()).idleFor(32, TimeUnit.MILLISECONDS)
        fun assertColor(slots: List<ThumbSlot>, color: Int) {
            for (view in listOf(mini, detail)) {
                for (slot in slots) {
                    val bitmap = view.bitmapForSlotForTest(slot.timeBucketSec, slot.tCenter)
                    assertTrue("真实填图后每个目标槽应有图：${slot.timeBucketSec}", bitmap != null)
                    assertEquals("目标槽必须属于当前媒体：${slot.timeBucketSec}", color, bitmap!!.getPixel(0, 0))
                }
            }
        }
        try {
            MpvCommandGate.invalidateMediaGeneration()
            controller.setPlaybackUri(uriA)
            controller.onDurationOrViewport(120.0, 800f)
            // 完整刷新先消费；同帧 time-pos 的 paint 会覆盖共用 coalescer 的待执行 action。
            flushMain()
            assertTrue("真实条带必须挂载到窗口", mini.isAttachedToWindow && detail.isAttachedToWindow)
            assertTrue("公开刷新必须绑定实际模型", mini.model === controller.model && detail.model === controller.model)
            assertEquals("A 初始化必须实际执行一次槽刷新", 1, controller.slotRefreshCountForTest)
            controller.model.setDensityPxPerSec(40f)
            controller.onPlaybackTime(12.0)
            flushMain()
            val planner = ThumbnailSlotPlanner(
                activity.resources.displayMetrics.density * FilmstripSlotGeometry.DEFAULT_SLOT_WIDTH_DP
            )
            val expected = PausedAdjacentFillPlanner(maxSlots = 48).pickEmptyAdjacent(
                planner.plan(controller.model, visibleOnly = true).toList(),
                planner.bucketFor(controller.model, controller.model.playheadT)
            ) { false }
            assertTrue("夹具必须有实际可填槽", expected.isNotEmpty())
            controller.maybeSchedulePausedAdjacentFillForTest()
            executor.runAll()
            flushMain()
            assertEquals("A 必须实际完成全部目标槽抽帧", expected.map { uriA to it.tCenter }, requests)
            assertColor(expected, Color.RED)

            MpvCommandGate.invalidateMediaGeneration()
            controller.setPlaybackUri(uriB)
            controller.onPlaybackTime(12.0)
            flushMain()
            // 再次走真实公开刷新入口，捕获清空 View 后旧缓存重新上屏的问题。
            val beforeRefresh = controller.slotRefreshCountForTest
            controller.onDurationOrViewport(120.0, 800f)
            flushMain()
            assertEquals("必须实际执行换片后的缓存刷新", beforeRefresh + 1, controller.slotRefreshCountForTest)
            for (view in listOf(mini, detail)) {
                for (slot in expected) {
                    val bitmap = view.bitmapForSlotForTest(slot.timeBucketSec, slot.tCenter)
                    assertFalse("切 B 后真实刷新不得读回 A：${slot.timeBucketSec}",
                        bitmap != null && bitmap.getPixel(0, 0) == Color.RED)
                }
            }
            val beforeB = requests.size
            controller.maybeSchedulePausedAdjacentFillForTest()
            executor.runAll()
            flushMain()
            assertEquals("B 必须重新抽取同一目标集合", expected.map { uriB to it.tCenter }, requests.drop(beforeB))
            assertColor(expected, Color.BLUE)
            val afterB = requests.size
            controller.onDurationOrViewport(120.0, 800f)
            flushMain()
            assertEquals("重复刷新应复用 B 缓存", afterB, requests.size)
            assertColor(expected, Color.BLUE)
            assertEquals("默认 worker 路由不得主 seek", 0, seeks.size)
        } finally {
            controller.release()
            executor.runAll()
            flushMain()
            activityController.pause().stop().destroy()
        }
    }

    private class ControlledExecutor : Executor {
        private val tasks = java.util.ArrayDeque<Runnable>()
        override fun execute(command: Runnable) { tasks.addLast(command) }
        fun runAll() {
            var count = 0
            while (tasks.isNotEmpty()) {
                check(++count <= 100) { "受控任务队列未收敛" }
                tasks.removeFirst().run()
            }
        }
    }

    @Test
    fun sameUri_reloadInvalidates_butRepeatedSetterPreservesFilledSlots() {
        IsolationFixture().use { f ->
            f.bind("file:///tmp/repeat.mkv")
            f.fillWorker()
            val oldKeys = f.slots.map { f.controller.thumbnailKeyForTest(it.timeBucketSec) }
            val before = f.requests.size
            val cancels = f.cancelCount
            f.controller.setPlaybackUri(f.uri)
            f.refresh()
            f.fillWorker()
            assertEquals(before, f.requests.size)
            assertEquals(cancels, f.cancelCount)
            assertEquals(oldKeys, f.slots.map { f.controller.thumbnailKeyForTest(it.timeBucketSec) })
            f.assertColor(Color.RED)

            f.color = Color.BLUE
            MpvCommandGate.invalidateMediaGeneration()
            f.controller.setPlaybackUri(f.uri)
            f.refresh()
            f.assertEmpty()
            oldKeys.forEach { assertEquals(null, f.cache.get(it)) }
            f.fillWorker()
            assertEquals(f.slots.map { f.uri to it.tCenter }, f.requests.drop(before))
            f.assertColor(Color.BLUE)
        }
    }

    @Test
    fun uriChangeWithoutGateChange_retiresOldNamespace() {
        IsolationFixture().use { f ->
            f.bind("file:///tmp/a.mkv")
            f.fillWorker()
            val oldKey = f.controller.thumbnailKeyForTest(f.slots.first().timeBucketSec)
            f.color = Color.BLUE
            f.bind("file:///tmp/b.mkv", invalidate = false)
            f.assertEmpty()
            assertEquals(null, f.cache.get(oldKey))
            val before = f.requests.size
            f.fillWorker()
            assertEquals(f.slots.map { f.uri to it.tCenter }, f.requests.drop(before))
            f.assertColor(Color.BLUE)
        }
    }

    @Test
    fun oldWorkerDone_doesNotClearNewBatchOrDuplicateItsRequests() {
        IsolationFixture().use { f ->
            f.bind("file:///tmp/a.mkv")
            f.controller.maybeSchedulePausedAdjacentFillForTest()
            // A 尚未开始 decode；cancel 会把 A onDone 排入主队列。
            MpvCommandGate.invalidateMediaGeneration()
            f.uri = "file:///tmp/b.mkv"
            f.controller.setPlaybackUri(f.uri)
            f.color = Color.BLUE
            f.controller.maybeSchedulePausedAdjacentFillForTest()
            f.flushMain()
            assertTrue("旧 onDone 不得清除 B active", f.controller.pausedFillActiveForTest)
            f.controller.maybeSchedulePausedAdjacentFillForTest()
            f.executor.runAll()
            f.flushMain()
            assertEquals(f.slots.map { f.uri to it.tCenter }, f.requests)
            assertFalse(f.controller.pausedFillActiveForTest)
            f.assertColor(Color.BLUE)
        }
    }

    @Test
    fun postedWorkerFrames_globalGateGap_rejectsWritesAndDoneSideEffects() {
        IsolationFixture().use { f ->
            f.bind("file:///tmp/a.mkv")
            f.controller.maybeSchedulePausedAdjacentFillForTest()
            f.executor.runAll()
            assertEquals(f.slots.map { f.uri to it.tCenter }, f.requests)
            assertEquals(0, f.cache.size())
            MpvCommandGate.invalidateMediaGeneration()
            f.flushMain()
            assertEquals("迟到 worker frame 不得写缓存", 0, f.cache.size())
            assertTrue("全局代次已变时旧 onDone 不得修改 active", f.controller.pausedFillActiveForTest)
            f.assertEmpty()
            f.color = Color.BLUE
            f.bind("file:///tmp/b.mkv", invalidate = false)
            val before = f.requests.size
            f.fillWorker()
            assertEquals(f.slots.map { f.uri to it.tCenter }, f.requests.drop(before))
            f.assertColor(Color.BLUE)
        }
    }

    @Test
    fun hundredMediaSwitches_retireOwnedReferences_preserveForeignNamespace() {
        IsolationFixture().use { f ->
            val sentinelKey = TimelineThumbnailKeys.forBucket(f.controller.model, -1L, "foreign-owner")
            val sentinel = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888)
            f.cache.put(sentinelKey, sentinel, sentinel.byteCount)
            var oldKeys = emptyList<ThumbnailCacheKey>()
            repeat(100) { cycle ->
                // 两轮相同 URI，仍有真实新 load；交替颜色使旧图可观察。
                f.color = if (cycle % 2 == 0) Color.RED else Color.BLUE
                f.bind("file:///tmp/cycle-${cycle / 2}.mkv")
                f.assertEmpty()
                oldKeys.forEach { assertEquals(null, f.cache.get(it)) }
                assertTrue(f.cache.get(sentinelKey) === sentinel)
                val before = f.requests.size
                f.fillWorker()
                assertEquals(f.slots.map { f.uri to it.tCenter }, f.requests.drop(before))
                f.assertColor(f.color)
                oldKeys = f.slots.map { f.controller.thumbnailKeyForTest(it.timeBucketSec) }
                assertEquals(f.slots.size + 1, f.cache.size())
                assertTrue(f.cache.size() <= 48)
                assertEquals(0, f.executor.pending)
                assertEquals(cycle + 1, f.sessionsAcquired)
                assertEquals(f.sessionsAcquired, f.sessionsReleased)
            }
            f.controller.release()
            f.controller.release()
            f.executor.runAll()
            f.flushMain()
            f.assertEmpty()
            oldKeys.forEach { assertEquals(null, f.cache.get(it)) }
            assertTrue(f.cache.get(sentinelKey) === sentinel)
            assertEquals(1, f.destroyCount)
            assertEquals(f.sessionsAcquired, f.sessionsReleased)
            assertFalse(sentinel.isRecycled)
        }
    }

    /** 所有场景使用真实双 View、Controller、Gate 和主队列，只控制外部抽帧任务。 */
    internal class IsolationFixture(
        worker: Boolean = true,
        deferredIdle: Boolean = false,
        mainSeek: Boolean = false
    ) : AutoCloseable {
        private val activityController = Robolectric.buildActivity(Activity::class.java).setup()
        private val activity = activityController.get()
        val mini = TimelineStripView(activity)
        val detail = TimelineStripView(activity)
        val cache = ThumbnailMemoryCache()
        val executor = TaskQueue()
        val idle = java.util.ArrayDeque<() -> Unit>()
        val requests = mutableListOf<Pair<String, Double>>()
        val seeks = mutableListOf<Double>()
        val heldRaw = mutableListOf<Bitmap>()
        var color = Color.RED
        var rawWidth = 160
        var rawHeight = 90
        var uri = ""
        var grabCount = 0
        var cancelCount = 0
        var destroyCount = 0
        var sessionsAcquired = 0
        var sessionsReleased = 0
        private var sessionOpen = false
        var freeze: Bitmap? = null
        val controller: TimelineController
        val slots: List<ThumbSlot>
            get() = PausedAdjacentFillPlanner(maxSlots = 48).pickEmptyAdjacent(
                ThumbnailSlotPlanner(activity.resources.displayMetrics.density * FilmstripSlotGeometry.DEFAULT_SLOT_WIDTH_DP)
                    .plan(controller.model, visibleOnly = true).toList(),
                ThumbnailSlotPlanner(activity.resources.displayMetrics.density * FilmstripSlotGeometry.DEFAULT_SLOT_WIDTH_DP)
                    .bucketFor(controller.model, controller.model.playheadT)
            ) { false }
        init {
            activity.setContentView(LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                addView(mini, LinearLayout.LayoutParams(800, 100))
                addView(detail, LinearLayout.LayoutParams(800, 200))
            })
            val host = object : DetailHost(paused = true) {
                override fun context(): android.content.Context = activity
                override fun miniStrip(): TimelineStripView = mini
                override fun detailStrip(): TimelineStripView = detail
                override fun showPlayerFillFreeze(bitmap: Bitmap?) { freeze = bitmap }
                override fun hidePlayerFillFreeze() { freeze = null }
            }
            TimelineController.useMainSeekFill = mainSeek
            controller = TimelineController(
                host = host, memoryCache = cache,
                frameSource = object : CurrentFrameThumbnailSource {
                    override fun grabCurrentFrame(dimension: Int): Bitmap {
                        grabCount++
                        return raw()
                    }
                },
                idleGrabDispatcher = IdleGrabDispatcher { block -> if (deferredIdle) idle.addLast(block) else block() },
                seekDispatcher = PausedFillSeekDispatcher { seeks.add(it) },
                filmstripFrameSource = if (!worker) null else object : FilmstripFrameSource {
                    override fun decode(uri: String, tSec: Double, maxWidth: Int, maxHeight: Int): Bitmap {
                        if (!sessionOpen) { sessionOpen = true; sessionsAcquired++ }
                        requests.add(uri to tSec)
                        return raw()
                    }
                    override fun cancelPending() { cancelCount++ }
                    override fun releaseSession() {
                        if (sessionOpen) { sessionOpen = false; sessionsReleased++ }
                    }
                    override fun destroy() { destroyCount++ }
                },
                filmstripWorkerExecutor = executor
            )
        }
        private fun raw(): Bitmap = Bitmap.createBitmap(rawWidth, rawHeight, Bitmap.Config.ARGB_8888).apply {
            eraseColor(color)
            heldRaw.add(this)
        }
        fun bind(value: String, invalidate: Boolean = true) {
            if (invalidate) MpvCommandGate.invalidateMediaGeneration()
            uri = value
            controller.setPlaybackUri(uri)
            controller.onDurationOrViewport(120.0, 800f)
            flushMain()
            controller.model.setDensityPxPerSec(40f)
            controller.model.playheadT = 12.0
            refresh()
        }
        fun refresh() { controller.onDurationOrViewport(120.0, 800f); flushMain() }
        fun bucketFor(t: Double): Long = ThumbnailSlotPlanner(
            activity.resources.displayMetrics.density * FilmstripSlotGeometry.DEFAULT_SLOT_WIDTH_DP
        ).bucketFor(controller.model, t)
        fun flushMain() { shadowOf(Looper.getMainLooper()).idleFor(32, TimeUnit.MILLISECONDS) }
        fun fillWorker() { controller.maybeSchedulePausedAdjacentFillForTest(); executor.runAll(); flushMain() }
        fun assertEmpty() {
            assertEquals(0, mini.slotBitmapCountForTest())
            assertEquals(0, detail.slotBitmapCountForTest())
            for (view in listOf(mini, detail)) for (slot in slots) {
                assertEquals("精确槽与临时回退图均不得留下旧引用", null,
                    view.bitmapForSlotForTest(slot.timeBucketSec, slot.tCenter))
            }
            assertEquals(null, freeze)
        }
        fun assertColor(expected: Int) {
            for (view in listOf(mini, detail)) for (slot in slots) {
                val bitmap = view.bitmapForSlotForTest(slot.timeBucketSec, slot.tCenter)
                assertTrue("真实槽 ${slot.timeBucketSec} 应有当前媒体图", bitmap != null)
                assertEquals(expected, bitmap!!.getPixel(0, 0))
            }
        }
        override fun close() {
            controller.release()
            executor.runAll()
            idle.clear()
            flushMain()
            heldRaw.forEach { assertFalse("借出的原图不得被回收", it.isRecycled) }
            heldRaw.clear()
            TimelineController.useMainSeekFill = false
            TimelineController.setPausedAdjacentFillActive(false)
            TimelineController.setOperatingFlag(false)
            activityController.pause().stop().destroy()
        }
    }

    internal class TaskQueue : Executor {
        private val tasks = java.util.ArrayDeque<Runnable>()
        val pending: Int get() = tasks.size
        override fun execute(command: Runnable) { tasks.addLast(command) }
        fun runAll() {
            var count = 0
            while (tasks.isNotEmpty()) {
                check(++count <= 100) { "受控任务队列未收敛" }
                tasks.removeFirst().run()
            }
        }
    }

    @Test
    fun pausedFill_usesCacheWorker_zeroMainSeek() {
        val seeks = mutableListOf<Double>()
        val bmp = Bitmap.createBitmap(32, 18, Bitmap.Config.ARGB_8888)
        val cache = ThumbnailMemoryCache()
        val host = DetailHost(paused = true)
        val syncExec = Executors.newSingleThreadExecutor()
        val filmSource = object : FilmstripFrameSource {
            override fun decode(uri: String, tSec: Double, maxWidth: Int, maxHeight: Int): Bitmap? = bmp
        }
        val controller = TimelineController(
            host = host,
            memoryCache = cache,
            enabled = true,
            frameSource = CountingFrameSource(bmp),
            idleGrabDispatcher = IdleGrabDispatcher { it() },
            seekDispatcher = PausedFillSeekDispatcher { seeks.add(it) },
            filmstripFrameSource = filmSource,
            filmstripWorkerExecutor = syncExec
        )
        controller.setPlaybackUri("file:///tmp/test.mkv")
        controller.onDurationOrViewport(120.0, 800f)
        controller.model.setDensityPxPerSec(40f)
        controller.onPlaybackTime(12.0)
        shadowOf(Looper.getMainLooper()).idle()
        cache.clear()
        seeks.clear()
        controller.maybeSchedulePausedAdjacentFillForTest()
        // 抽帧在 worker 线程；回调回主线程
        val deadline = System.currentTimeMillis() + 3000
        while (System.currentTimeMillis() < deadline && cache.size() < 1) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("cache-fill 不得主 seek", 0, seeks.size)
        assertTrue("应写入 cache", cache.size() >= 1)
        controller.release()
        syncExec.shutdownNow()
    }

    @Test
    fun pauseEvent_publishesCachedWindowBeforeStartingFill() {
        val bmp = Bitmap.createBitmap(32, 18, Bitmap.Config.ARGB_8888)
        val cache = ThumbnailMemoryCache()
        val host = DetailHost(paused = true)
        val controller = TimelineController(
            host = host,
            memoryCache = cache,
            enabled = true,
            frameSource = CountingFrameSource(bmp),
            idleGrabDispatcher = IdleGrabDispatcher { it() }
        )
        controller.onDurationOrViewport(120.0, 800f)
        shadowOf(Looper.getMainLooper()).idle()
        cache.put(
            TimelineThumbnailKeys.forBucket(
                controller.model,
                controller.model.let { ThumbnailSlotPlanner().bucketFor(it, it.playheadT) }
            ),
            bmp,
            bmp.byteCount
        )
        val baseline = controller.slotRefreshCountForTest

        controller.onHostPauseChanged(true)
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals("暂停事件应先发布一次当前缓存窗口", baseline + 1, controller.slotRefreshCountForTest)
        controller.release()
    }

    @Test
    fun repeatedPauseEvents_publishCachedWindowOnce() {
        val bmp = Bitmap.createBitmap(32, 18, Bitmap.Config.ARGB_8888)
        val cache = ThumbnailMemoryCache()
        val host = DetailHost(paused = true)
        val controller = TimelineController(
            host = host,
            memoryCache = cache,
            enabled = true,
            frameSource = CountingFrameSource(bmp),
            idleGrabDispatcher = IdleGrabDispatcher { it() }
        )
        controller.onDurationOrViewport(120.0, 800f)
        shadowOf(Looper.getMainLooper()).idle()
        val bucket = ThumbnailSlotPlanner().bucketFor(controller.model, controller.model.playheadT)
        cache.put(
            TimelineThumbnailKeys.forBucket(controller.model, bucket),
            bmp,
            bmp.byteCount
        )

        controller.onHostPauseChanged(true)
        shadowOf(Looper.getMainLooper()).idle()
        val afterFirstPause = controller.slotRefreshCountForTest
        controller.onHostPauseChanged(true)
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals("同一暂停状态的重复事件不得重复完整刷新", afterFirstPause, controller.slotRefreshCountForTest)
        controller.release()
    }

    @Test
    fun pausedCacheFill_publishesEachFrameWithoutFullRefresh() {
        val bmp = Bitmap.createBitmap(32, 18, Bitmap.Config.ARGB_8888)
        val cache = ThumbnailMemoryCache()
        val syncExec = Executors.newSingleThreadExecutor()
        val filmSource = object : FilmstripFrameSource {
            override fun decode(uri: String, tSec: Double, maxWidth: Int, maxHeight: Int): Bitmap? = bmp
        }
        val controller = TimelineController(
            host = DetailHost(paused = true),
            memoryCache = cache,
            enabled = true,
            frameSource = CountingFrameSource(bmp),
            idleGrabDispatcher = IdleGrabDispatcher { it() },
            filmstripFrameSource = filmSource,
            filmstripWorkerExecutor = syncExec
        )
        controller.setPlaybackUri("file:///tmp/test.mkv")
        controller.onDurationOrViewport(120.0, 800f)
        controller.model.setDensityPxPerSec(40f)
        controller.onPlaybackTime(12.0)
        shadowOf(Looper.getMainLooper()).idle()
        cache.clear()
        val baseline = controller.slotRefreshCountForTest

        controller.maybeSchedulePausedAdjacentFillForTest()
        val deadline = System.currentTimeMillis() + 3000
        while (System.currentTimeMillis() < deadline && cache.size() < 1) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
        while (System.currentTimeMillis() < deadline && cache.size() < 3) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
        shadowOf(Looper.getMainLooper()).idle()

        assertTrue("应完成至少三个精确槽", cache.size() >= 3)
        assertEquals("逐槽填充不得重复完整刷新", baseline, controller.slotRefreshCountForTest)
        controller.release()
        syncExec.shutdownNow()
    }

    @Test
    fun densityGesture_cancelsCacheFill_zeroDecodeAfter() {
        val decodeCount = intArrayOf(0)
        val bmp = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
        val filmSource = object : FilmstripFrameSource {
            override fun decode(uri: String, tSec: Double, maxWidth: Int, maxHeight: Int): Bitmap? {
                decodeCount[0]++
                return bmp
            }
        }
        val syncExec = Executors.newSingleThreadExecutor()
        val host = DetailHost(paused = true)
        val controller = TimelineController(
            host = host,
            memoryCache = ThumbnailMemoryCache(),
            enabled = true,
            frameSource = CountingFrameSource(bmp),
            idleGrabDispatcher = IdleGrabDispatcher { it() },
            seekDispatcher = PausedFillSeekDispatcher { },
            filmstripFrameSource = filmSource,
            filmstripWorkerExecutor = syncExec
        )
        controller.setPlaybackUri("file:///tmp/test.mkv")
        controller.onDurationOrViewport(120.0, 800f)
        controller.beginDensityGestureForTest()
        controller.maybeSchedulePausedAdjacentFillForTest()
        shadowOf(Looper.getMainLooper()).idle()
        Thread.sleep(50)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(0, decodeCount[0])
        controller.release()
        syncExec.shutdownNow()
    }

    @Test
    fun killSwitch_useMainSeekFill_stillSeeks() {
        TimelineController.useMainSeekFill = true
        val seeks = mutableListOf<Double>()
        val bmp = Bitmap.createBitmap(32, 18, Bitmap.Config.ARGB_8888)
        lateinit var controller: TimelineController
        controller = TimelineController(
            host = DetailHost(paused = true),
            memoryCache = ThumbnailMemoryCache(),
            enabled = true,
            frameSource = CountingFrameSource(bmp),
            idleGrabDispatcher = IdleGrabDispatcher { it() },
            seekDispatcher = PausedFillSeekDispatcher { t ->
                seeks.add(t)
                controller.onMpvPlaybackRestart()
            }
        )
        controller.onDurationOrViewport(120.0, 800f)
        controller.onPlaybackTime(12.0)
        shadowOf(Looper.getMainLooper()).idle()
        controller.maybeSchedulePausedAdjacentFillForTest()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(seeks.isNotEmpty())
        TimelineController.useMainSeekFill = false
        controller.release()
    }

    @Test
    fun nassmbUri_withSource_usesCacheFillNotSeek() {
        TimelineController.useMainSeekFill = false
        val seeks = mutableListOf<Double>()
        val bmp = Bitmap.createBitmap(32, 18, Bitmap.Config.ARGB_8888)
        val cache = ThumbnailMemoryCache()
        val syncExec = Executors.newSingleThreadExecutor()
        val filmSource = object : FilmstripFrameSource {
            override fun decode(uri: String, tSec: Double, maxWidth: Int, maxHeight: Int): Bitmap? = bmp
        }
        val controller = TimelineController(
            host = DetailHost(paused = true),
            memoryCache = cache,
            enabled = true,
            frameSource = CountingFrameSource(bmp),
            idleGrabDispatcher = IdleGrabDispatcher { it() },
            seekDispatcher = PausedFillSeekDispatcher { seeks.add(it) },
            filmstripFrameSource = filmSource,
            filmstripWorkerExecutor = syncExec
        )
        controller.setPlaybackUri("nassmb://smb/r1/Movies/test.mkv")
        controller.onDurationOrViewport(120.0, 800f)
        controller.onPlaybackTime(12.0)
        shadowOf(Looper.getMainLooper()).idle()
        cache.clear()
        seeks.clear()
        controller.maybeSchedulePausedAdjacentFillForTest()
        // 抽帧在 worker 线程；回调回主线程
        val deadline = System.currentTimeMillis() + 3000
        while (System.currentTimeMillis() < deadline && cache.size() < 1) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("nassmb 有源时不得主 seek", 0, seeks.size)
        assertTrue("应写入 cache", cache.size() >= 1)
        controller.release()
        syncExec.shutdownNow()
    }

    @Test
    fun nassmbUri_noSource_fallsBackToSeekFill() {
        TimelineController.useMainSeekFill = false
        val seeks = mutableListOf<Double>()
        val bmp = Bitmap.createBitmap(32, 18, Bitmap.Config.ARGB_8888)
        val cache = ThumbnailMemoryCache()
        lateinit var controller: TimelineController
        controller = TimelineController(
            host = DetailHost(paused = true),
            memoryCache = cache,
            enabled = true,
            frameSource = CountingFrameSource(bmp),
            idleGrabDispatcher = IdleGrabDispatcher { it() },
            seekDispatcher = PausedFillSeekDispatcher { t ->
                seeks.add(t)
                controller.onMpvPlaybackRestart()
            }
            // filmstripFrameSource = null → nassmb 回退 SEEK-B
        )
        controller.setPlaybackUri("nassmb://smb/r1/Movies/test.mkv")
        controller.onDurationOrViewport(120.0, 800f)
        controller.onPlaybackTime(12.0)
        shadowOf(Looper.getMainLooper()).idle()
        cache.clear()
        seeks.clear()
        controller.maybeSchedulePausedAdjacentFillForTest()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue("nassmb 无源时应走主 seek 填槽", seeks.isNotEmpty())
        controller.release()
    }

    private class CountingFrameSource(
        private val bitmap: Bitmap? = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
    ) : CurrentFrameThumbnailSource {
        override fun grabCurrentFrame(dimension: Int): Bitmap? = bitmap
    }

    private open class DetailHost(paused: Boolean) : TimelineController.Host {
        private var pausedState = paused
        private var mutedState = false
        private val lock = TimelineGestureLock()
        override fun context(): android.content.Context =
            throw UnsupportedOperationException()
        override fun isPaused(): Boolean = pausedState
        override fun setPaused(paused: Boolean) { pausedState = paused }
        override fun isMuted(): Boolean = mutedState
        override fun setMuted(muted: Boolean) { mutedState = muted }
        override fun playbackSpeed(): Double = 1.0
        override fun setPlaybackSpeed(speed: Double) {}
        override fun durationSec(): Double = 120.0
        override fun timePosSec(): Double = 12.0
        override fun showDetail(show: Boolean) {}
        override fun isDetailVisible(): Boolean = true
        override fun miniStrip(): TimelineStripView? = null
        override fun detailStrip(): TimelineStripView? = null
        override fun onTimelineSeekCommitted(t: Double) {}
        override fun gestureLock(): TimelineGestureLock = lock
        override fun setUserOperatingTimeline(active: Boolean) {}
        override fun setDetailHud(text: String) {}
    }
}
