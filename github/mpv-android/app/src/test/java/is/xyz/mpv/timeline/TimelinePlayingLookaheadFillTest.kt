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
class TimelinePlayingLookaheadFillTest {

    @Before
    fun resetFlags() {
        TimelineController.setOperatingFlag(false)
        TimelineController.setPausedAdjacentFillActive(false)
    }

    @Test
    fun playing_1x_dispatchesOneNeighborSeekThenResumes() {
        val seeks = mutableListOf<Double>()
        val bmp = Bitmap.createBitmap(32, 18, Bitmap.Config.ARGB_8888)
        val cache = ThumbnailMemoryCache()
        val host = PlayingHost(paused = false, speed = 1.0)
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
        val slotPlanner = ThumbnailSlotPlanner()
        val playheadBucket = slotPlanner.bucketFor(controller.model, 12.0)
        cache.clear()
        cache.put(
            TimelineThumbnailKeys.forBucket(controller.model, playheadBucket),
            bmp,
            bmp.byteCount
        )
        seeks.clear()
        controller.clearPlayLookaheadCooldownForTest()
        controller.maybeSchedulePlayingLookaheadFillForTest()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue("1× 播放应 seek 邻槽", seeks.size >= 1)
        assertTrue("应写入邻槽 cache", cache.size() >= 1)
        assertFalse("restore 后应恢复播放", host.isPaused())
        assertTrue(seeks.last() in 11.0..13.0)
        assertTrue(
            "单槽+restore：seek 次数应 ≤2，实际=${seeks.size}",
            seeks.size <= 2
        )
    }

    @Test
    fun playing_speed2_doesNotDispatchPlayLookahead() {
        val seeks = mutableListOf<Double>()
        val host = PlayingHost(paused = false, speed = 2.0)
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
        controller.maybeSchedulePlayingLookaheadFillForTest()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(0, seeks.size)
        assertFalse(host.isPaused())
    }

    @Test
    fun ownedPause_doesNotCascadeFullSeekB() {
        val seeks = mutableListOf<Double>()
        val bmp = Bitmap.createBitmap(32, 18, Bitmap.Config.ARGB_8888)
        val cache = ThumbnailMemoryCache()
        lateinit var controller: TimelineController
        val host = object : PlayingHost(paused = false, speed = 1.0) {
            override fun setPaused(paused: Boolean) {
                super.setPaused(paused)
                // 模拟 Activity：pause 属性变化回调
                controller.onHostPauseChanged(paused)
            }
        }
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
        controller.model.setDensityPxPerSec(40f)
        controller.onPlaybackTime(12.0)
        shadowOf(Looper.getMainLooper()).idle()
        val slotPlanner = ThumbnailSlotPlanner()
        val playheadBucket = slotPlanner.bucketFor(controller.model, 12.0)
        cache.clear()
        cache.put(
            TimelineThumbnailKeys.forBucket(controller.model, playheadBucket),
            bmp,
            bmp.byteCount
        )
        val visible = slotPlanner.plan(controller.model, visibleOnly = true).toList()
        val emptyIfSeekB = PausedAdjacentFillPlanner(maxSlots = 48).pickEmptyAdjacent(
            visible,
            playheadBucket
        ) { b ->
            cache.get(TimelineThumbnailKeys.forBucket(controller.model, b)) != null
        }
        assertTrue("夹具可见空槽应 >1 以区分 SEEK-B", emptyIfSeekB.size > 1)
        seeks.clear()
        controller.clearPlayLookaheadCooldownForTest()
        controller.maybeSchedulePlayingLookaheadFillForTest()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue("应产生 playFill seek", seeks.isNotEmpty())
        assertTrue(
            "owned pause 不得级联 SEEK-B 全窗：seeks=${seeks.size} empty=${emptyIfSeekB.size}",
            seeks.size <= 2
        )
        assertFalse(host.isPaused())
    }

    @Test
    fun densityGesture_doesNotDispatchPlayLookahead() {
        val seeks = mutableListOf<Double>()
        val host = PlayingHost(paused = false, speed = 1.0)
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
        controller.maybeSchedulePlayingLookaheadFillForTest()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(0, seeks.size)
    }

    private class CountingFrameSource(
        private val bitmap: Bitmap? = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
    ) : CurrentFrameThumbnailSource {
        override fun grabCurrentFrame(dimension: Int): Bitmap? = bitmap
    }

    private open class PlayingHost(
        paused: Boolean,
        private var speed: Double
    ) : TimelineController.Host {
        private var pausedState = paused
        private var mutedState = false
        private val lock = TimelineGestureLock()
        override fun context(): android.content.Context =
            throw UnsupportedOperationException()
        override fun isPaused(): Boolean = pausedState
        override fun setPaused(paused: Boolean) { pausedState = paused }
        override fun isMuted(): Boolean = mutedState
        override fun setMuted(muted: Boolean) { mutedState = muted }
        override fun playbackSpeed(): Double = speed
        override fun setPlaybackSpeed(speed: Double) { this.speed = speed }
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
