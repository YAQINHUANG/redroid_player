package `is`.xyz.mpv.timeline

import android.graphics.Bitmap
import android.os.Looper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TimelinePausedAdjacentFillTest {

    @Before
    fun resetOperatingFlag() {
        TimelineController.setOperatingFlag(false)
        TimelineController.setPausedAdjacentFillActive(false)
        // 本文件钉死 SEEK-B 旧契约；生产默认 cache-fill（useMainSeekFill=false）
        TimelineController.useMainSeekFill = true
    }

    @Test
    fun playing_doesNotDispatchPausedFillSeek() {
        val seeks = mutableListOf<Double>()
        val host = DetailHost(paused = false)
        val controller = TimelineController(
            host = host,
            memoryCache = ThumbnailMemoryCache(),
            enabled = true,
            frameSource = CountingFrameSource(),
            idleGrabDispatcher = IdleGrabDispatcher { it() },
            seekDispatcher = PausedFillSeekDispatcher { seeks.add(it) }
        )
        controller.onDurationOrViewport(120.0, 800f)
        controller.onPlaybackTime(12.0)
        shadowOf(Looper.getMainLooper()).idle()
        // R0-TL-PLAY-ZERO：播放中不得调度 SEEK-B；本断言钉死入口为零。
        seeks.clear()
        controller.maybeSchedulePausedAdjacentFillForTest()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(0, seeks.size)
    }

    @Test
    fun densityGesture_doesNotDispatchPausedFillSeek() {
        val seeks = mutableListOf<Double>()
        val host = DetailHost(paused = true)
        val controller = TimelineController(
            host = host,
            memoryCache = ThumbnailMemoryCache(),
            enabled = true,
            frameSource = CountingFrameSource(),
            idleGrabDispatcher = IdleGrabDispatcher { it() },
            seekDispatcher = PausedFillSeekDispatcher { seeks.add(it) }
        )
        controller.onDurationOrViewport(120.0, 800f)
        controller.beginDensityGestureForTest()
        controller.maybeSchedulePausedAdjacentFillForTest()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(0, seeks.size)
    }

    @Test
    fun pausedDetail_emptyNeighbors_dispatchesSeekGrabCachesAndRestores() {
        val seeks = mutableListOf<Double>()
        val bmp = Bitmap.createBitmap(32, 18, Bitmap.Config.ARGB_8888)
        val source = CountingFrameSource(bmp)
        val cache = ThumbnailMemoryCache()
        val host = DetailHost(paused = true)
        lateinit var controller: TimelineController
        controller = TimelineController(
            host = host,
            memoryCache = cache,
            enabled = true,
            frameSource = source,
            idleGrabDispatcher = IdleGrabDispatcher { it() },
            seekDispatcher = PausedFillSeekDispatcher { t ->
                seeks.add(t)
                controller.onMpvPlaybackRestart()
            }
        )
        controller.onDurationOrViewport(120.0, 800f)
        // 播放头约 12s；先填满当前帧桶避免 Idle 抢，再测相邻 seek
        controller.onPlaybackTime(12.0)
        shadowOf(Looper.getMainLooper()).idle()
        // 清空 Idle 可能写入的当前桶后，强制相邻填槽
        cache.clear()
        controller.maybeSchedulePausedAdjacentFillForTest()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue("应至少 seek 邻槽", seeks.size >= 1)
        assertTrue("应 grab", source.grabCount >= 1)
        assertTrue("应写入 cache", cache.size() >= 1)
        // 最后一次 seek 应为 restore 到播放头附近
        assertTrue(seeks.last() in 11.0..13.0)
    }

    @Test
    fun scrub_abandonsPausedFillWithoutExtraRestoreSeek() {
        val seeks = mutableListOf<Double>()
        val host = DetailHost(paused = true)
        lateinit var controller: TimelineController
        controller = TimelineController(
            host = host,
            memoryCache = ThumbnailMemoryCache(),
            enabled = true,
            frameSource = CountingFrameSource(),
            idleGrabDispatcher = IdleGrabDispatcher { it() },
            seekDispatcher = PausedFillSeekDispatcher { t ->
                seeks.add(t)
                // 不自动 restart，保持 Seeking 中
            }
        )
        controller.onDurationOrViewport(120.0, 800f)
        controller.onPlaybackTime(12.0)
        shadowOf(Looper.getMainLooper()).idle()
        controller.maybeSchedulePausedAdjacentFillForTest()
        val seeksBeforeScrub = seeks.size
        assertTrue(seeksBeforeScrub >= 1)
        controller.beginScrubForTest()
        shadowOf(Looper.getMainLooper()).idle()
        // abandon：不应因 cancel 再追加 restore seek
        assertEquals(seeksBeforeScrub, seeks.size)
        controller.endScrubForTest(12.0)
        TimelineController.setOperatingFlag(false)
    }

    @Test
    fun pausedFill_ignoresTimePos_keepsFrozenPlayheadUntilRestore() {
        val seeks = mutableListOf<Double>()
        val host = DetailHost(paused = true)
        lateinit var controller: TimelineController
        controller = TimelineController(
            host = host,
            memoryCache = ThumbnailMemoryCache(),
            enabled = true,
            frameSource = CountingFrameSource(),
            idleGrabDispatcher = IdleGrabDispatcher { it() },
            seekDispatcher = PausedFillSeekDispatcher { t ->
                seeks.add(t)
                // 保持 Seeking：模拟 in-flight，不自动 restart
            }
        )
        controller.onDurationOrViewport(120.0, 800f)
        controller.onPlaybackTime(12.0)
        shadowOf(Looper.getMainLooper()).idle()
        val anchor = controller.model.playheadT
        controller.maybeSchedulePausedAdjacentFillForTest()
        assertTrue(controller.pausedFillActiveForTest)
        assertTrue(seeks.isNotEmpty())
        // 填槽 seek 期间 mpv time-pos 跳到邻槽：UI 游标不得跟随
        controller.onPlaybackTime(seeks.first())
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(anchor, controller.model.playheadT, 0.0)
        // 完成一槽后仍冻结
        controller.onMpvPlaybackRestart()
        shadowOf(Looper.getMainLooper()).idle()
        if (controller.pausedFillActiveForTest && seeks.size >= 2) {
            controller.onPlaybackTime(seeks[1])
            assertEquals(anchor, controller.model.playheadT, 0.0)
        }
        // 推进至 restore 完成
        var guard = 0
        while (controller.pausedFillActiveForTest && guard++ < 20) {
            controller.onMpvPlaybackRestart()
            shadowOf(Looper.getMainLooper()).idle()
        }
        assertFalse(controller.pausedFillActiveForTest)
        assertEquals(anchor, controller.model.playheadT, 0.0)
        assertTrue("restore 后 playhead 仍为会话锚点", controller.model.playheadT in 11.0..13.0)
    }

    @Test
    fun pausedFill_seekTargetsAllEmptyVisiblePlusRestore_whenPlayheadCached() {
        val seeks = mutableListOf<Double>()
        val bmp = Bitmap.createBitmap(32, 18, Bitmap.Config.ARGB_8888)
        val cache = ThumbnailMemoryCache()
        val host = DetailHost(paused = true)
        lateinit var controller: TimelineController
        controller = TimelineController(
            host = host,
            memoryCache = cache,
            enabled = true,
            frameSource = CountingFrameSource(bmp),
            idleGrabDispatcher = IdleGrabDispatcher { it() },
            seekDispatcher = PausedFillSeekDispatcher { t ->
                seeks.add(t)
                controller.onMpvPlaybackRestart()
            }
        )
        controller.onDurationOrViewport(120.0, 800f)
        // 拉高密度，保证可见窗空槽数 > SEEK-A 的 3，以钉死全窗契约
        controller.model.setDensityPxPerSec(40f)
        controller.onPlaybackTime(12.0)
        shadowOf(Looper.getMainLooper()).idle()
        // 预填播放头桶（模拟 Idle 已完成）；SEEK-B 应填满可见窗全部空槽 + 1 restore
        val slotPlanner = ThumbnailSlotPlanner()
        val playheadBucket = slotPlanner.bucketFor(controller.model, 12.0)
        cache.clear()
        cache.put(
            TimelineThumbnailKeys.forBucket(controller.model, playheadBucket),
            bmp,
            bmp.byteCount
        )
        val visible = slotPlanner.plan(controller.model, visibleOnly = true).toList()
        val expectedEmpty = PausedAdjacentFillPlanner(maxSlots = 48).pickEmptyAdjacent(
            visible,
            playheadBucket
        ) { b ->
            cache.get(TimelineThumbnailKeys.forBucket(controller.model, b)) != null
        }
        assertTrue(
            "夹具须有足够可见空槽以覆盖全窗契约: visible=${visible.size} empty=${expectedEmpty.size}",
            expectedEmpty.size > 3
        )
        seeks.clear()
        controller.maybeSchedulePausedAdjacentFillForTest()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(seeks.isNotEmpty())
        val restoreT = seeks.last()
        assertTrue(restoreT in 11.0..13.0)
        val fillSeeks = seeks.dropLast(1)
        assertEquals(
            "可见空槽应全部 seek，实际=${fillSeeks.size} expected=${expectedEmpty.size}",
            expectedEmpty.size,
            fillSeeks.size
        )
        assertTrue(fillSeeks.none { it in 11.5..12.5 })
    }

    @Test
    fun pausedMini_emptyNeighbors_dispatchesSeekGrabCachesAndRestores() {
        val seeks = mutableListOf<Double>()
        val bmp = Bitmap.createBitmap(32, 18, Bitmap.Config.ARGB_8888)
        val source = CountingFrameSource(bmp)
        val cache = ThumbnailMemoryCache()
        val host = MiniHost(paused = true)
        lateinit var controller: TimelineController
        controller = TimelineController(
            host = host,
            memoryCache = cache,
            enabled = true,
            frameSource = source,
            idleGrabDispatcher = IdleGrabDispatcher { it() },
            seekDispatcher = PausedFillSeekDispatcher { t ->
                seeks.add(t)
                controller.onMpvPlaybackRestart()
            }
        )
        controller.onDurationOrViewport(120.0, 800f)
        controller.onPlaybackTime(12.0)
        shadowOf(Looper.getMainLooper()).idle()
        cache.clear()
        controller.maybeSchedulePausedAdjacentFillForTest()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue("迷你条暂停应至少 seek 邻槽", seeks.size >= 1)
        assertTrue("应 grab", source.grabCount >= 1)
        assertTrue("应写入 cache", cache.size() >= 1)
        assertTrue(seeks.last() in 11.0..13.0)
    }

    @Test
    fun onHostPauseChanged_mini_schedulesPausedFill() {
        val seeks = mutableListOf<Double>()
        val bmp = Bitmap.createBitmap(32, 18, Bitmap.Config.ARGB_8888)
        val cache = ThumbnailMemoryCache()
        val host = MiniHost(paused = false)
        lateinit var controller: TimelineController
        controller = TimelineController(
            host = host,
            memoryCache = cache,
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
        cache.clear()
        host.setPaused(true)
        controller.onHostPauseChanged(true)
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue("迷你条 pause 事件应启动 pausedFill", seeks.isNotEmpty() || cache.size() >= 1)
    }

    @Test
    fun quiesceMediaAccess_blocksQueuedPausedFillFreezeGrab() {
        val queuedGrabs = mutableListOf<() -> Unit>()
        val source = CountingFrameSource()
        val host = DetailHost(paused = true)
        val seeks = mutableListOf<Double>()
        val controller = TimelineController(
            host = host,
            memoryCache = ThumbnailMemoryCache(),
            enabled = true,
            frameSource = source,
            idleGrabDispatcher = IdleGrabDispatcher { queuedGrabs.add(it) },
            seekDispatcher = PausedFillSeekDispatcher { seeks.add(it) },
        )

        controller.onDurationOrViewport(120.0, 800f)
        controller.maybeSchedulePausedAdjacentFillForTest()
        assertEquals("暂停填槽应先排队冻结帧", 1, queuedGrabs.size)

        controller.quiesceMediaAccess()
        queuedGrabs.single().invoke()
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals("删除准备后不得抓取主播放器帧", 0, source.grabCount)
        assertTrue("删除准备后不得继续暂停填槽 seek", seeks.isEmpty())
    }

    @Test
    fun mainGrabStillAbsentFromClasspath() {
        val exists = runCatching {
            Class.forName("is.xyz.mpv.timeline.MainGrabThumbnailProvider")
        }.isSuccess
        assertFalse(exists)
    }

    private class CountingFrameSource(
        private val bitmap: Bitmap? = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
    ) : CurrentFrameThumbnailSource {
        var grabCount = 0
        override fun grabCurrentFrame(dimension: Int): Bitmap? {
            grabCount++
            return bitmap
        }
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

    private class MiniHost(paused: Boolean) : DetailHost(paused) {
        override fun isDetailVisible(): Boolean = false
    }
}
