package `is`.xyz.mpv.timeline

import android.graphics.Bitmap
import android.os.Looper
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Task D `R0-TL-THUMB-SAFE`：`canFillThumbnails()` 独占门禁 + §3.0 松手补图条件。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TimelineThumbSafeFillGateTest {

    @Before
    fun resetFlags() {
        TimelineController.setOperatingFlag(false)
        TimelineController.setPausedAdjacentFillActive(false)
    }

    @Test
    fun fill_blocked_whilePlayingScrubbingOrPinching() {
        val source = CountingFrameSource()
        val host = DetailHost(paused = false)
        val controller = TimelineController(
            host = host,
            memoryCache = ThumbnailMemoryCache(),
            enabled = true,
            frameSource = source,
            idleGrabDispatcher = IdleGrabDispatcher { it() }
        )
        controller.onDurationOrViewport(120.0, 800f)
        controller.onPlaybackTime(12.0)
        shadowOf(Looper.getMainLooper()).idle()

        assertFalse("播放中禁止补图", controller.canFillThumbnailsForTest())
        source.grabCount = 0
        controller.maybeScheduleIdleFillForTest()
        controller.maybeSchedulePausedAdjacentFillForTest()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(0, source.grabCount)

        host.setPaused(true)
        controller.beginScrubForTest()
        assertFalse("Scrub 期禁止补图", controller.canFillThumbnailsForTest())
        assertFalse(
            "treatAsPaused 不得绕过 Scrub 门禁",
            controller.canFillThumbnailsForTest(treatAsPaused = true)
        )
        source.grabCount = 0
        controller.maybeScheduleIdleFillForTest()
        controller.maybeSchedulePausedAdjacentFillForTest()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(0, source.grabCount)
        controller.endScrubForTest(12.0)
        TimelineController.setOperatingFlag(false)

        host.setPaused(false)
        controller.beginDensityGestureForTest()
        assertTrue(MpvCommandGate.awaitIdle(3_000L))
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(host.isPaused())
        assertFalse("捏合期禁止补图", controller.canFillThumbnailsForTest())
        assertFalse(
            "treatAsPaused 不得绕过 Pinch 门禁",
            controller.canFillThumbnailsForTest(treatAsPaused = true)
        )
        source.grabCount = 0
        controller.maybeScheduleIdleFillForTest()
        controller.maybeSchedulePausedAdjacentFillForTest()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(0, source.grabCount)
        controller.endDensityGestureForTest()
    }

    @Test
    fun fill_blocked_afterGesture_whenRestoredToPlaying() {
        val source = CountingFrameSource()
        val host = DetailHost(paused = false)
        val controller = TimelineController(
            host = host,
            memoryCache = ThumbnailMemoryCache(),
            enabled = true,
            frameSource = source,
            idleGrabDispatcher = IdleGrabDispatcher { it() }
        )
        controller.onDurationOrViewport(120.0, 800f)
        controller.onPlaybackTime(12.0)
        shadowOf(Looper.getMainLooper()).idle()

        controller.beginDensityGestureForTest()
        source.grabCount = 0
        controller.endDensityGestureForTest()
        shadowOf(Looper.getMainLooper()).idle()

        assertFalse("§3.0：原播放松手后应恢复播放", host.isPaused())
        assertFalse(controller.canFillThumbnailsForTest())
        assertEquals("松手恢复播放后不得 Idle grab", 0, source.grabCount)
        assertFalse(controller.pausedFillActiveForTest)
    }

    @Test
    fun fill_allowed_whenUserPaused_detailOrMiniVisible() {
        val bmp = Bitmap.createBitmap(32, 18, Bitmap.Config.ARGB_8888)
        val detailSource = CountingFrameSource(bmp)
        val detailCache = ThumbnailMemoryCache()
        val detailHost = DetailHost(paused = true)
        val detailController = TimelineController(
            host = detailHost,
            memoryCache = detailCache,
            enabled = true,
            frameSource = detailSource,
            idleGrabDispatcher = IdleGrabDispatcher { it() }
        )
        detailController.onDurationOrViewport(120.0, 800f)
        detailController.onPlaybackTime(12.0)
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(detailController.canFillThumbnailsForTest())
        detailController.maybeScheduleIdleFillForTest()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue("暂停详情应允许 Idle grab", detailSource.grabCount >= 1)
        assertTrue(detailCache.size() >= 1)

        val miniSource = CountingFrameSource(bmp)
        val miniCache = ThumbnailMemoryCache()
        val miniHost = MiniHost(paused = true)
        val miniController = TimelineController(
            host = miniHost,
            memoryCache = miniCache,
            enabled = true,
            frameSource = miniSource,
            idleGrabDispatcher = IdleGrabDispatcher { it() }
        )
        miniController.onDurationOrViewport(120.0, 800f)
        miniController.onPlaybackTime(12.0)
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(miniController.canFillThumbnailsForTest())
        miniController.maybeScheduleIdleFillForTest()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue("暂停迷你条应允许 Idle grab", miniSource.grabCount >= 1)
        assertTrue(miniCache.size() >= 1)
    }

    @Test
    fun fill_allowed_afterScrubCommit_whenStillPaused() {
        val bmp = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
        val source = CountingFrameSource(bmp)
        val cache = ThumbnailMemoryCache()
        val host = AppHost(paused = true)
        var replyId = 0L
        val controller = TimelineController(
            host = host,
            memoryCache = cache,
            enabled = true,
            frameSource = source,
            idleGrabDispatcher = IdleGrabDispatcher { it() },
            exactSeekExecutor = { _, id ->
                replyId = id
                0
            },
        )
        controller.onDurationOrViewport(120.0, 800f)
        controller.onPlaybackTime(10.0)
        shadowOf(Looper.getMainLooper()).idle()
        cache.clear()
        source.grabCount = 0

        controller.beginScrubForTest()
        assertFalse(controller.canFillThumbnailsForTest())
        controller.endScrubForTest(50.0)
        controller.onPlaybackTime(50.0)
        shadowOf(Looper.getMainLooper()).idle()
        MpvCommandGate.submit { null }.get(2, TimeUnit.SECONDS)
        shadowOf(Looper.getMainLooper()).idle()

        controller.onMpvCommandReply(replyId, 0)
        controller.onMpvSeekStarted()
        controller.onMpvPlaybackRestart()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue("原暂停松手后仍应暂停", host.isPaused())
        assertTrue(
            "§3.0：恢复后仍暂停应允许补图",
            controller.canFillThumbnailsForTest()
        )
        assertTrue("松手后仍暂停应调度 Idle grab", source.grabCount >= 1)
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

    private class AppHost(paused: Boolean) : TimelineController.Host {
        private var pausedState = paused
        private var mutedState = false
        private val lock = TimelineGestureLock()
        private val detail = TimelineStripView(RuntimeEnvironment.getApplication())
        override fun context(): android.content.Context = RuntimeEnvironment.getApplication()
        override fun isPaused(): Boolean = pausedState
        override fun setPaused(paused: Boolean) { pausedState = paused }
        override fun isMuted(): Boolean = mutedState
        override fun setMuted(muted: Boolean) { mutedState = muted }
        override fun playbackSpeed(): Double = 1.0
        override fun setPlaybackSpeed(speed: Double) {}
        override fun durationSec(): Double = 120.0
        override fun timePosSec(): Double = 50.0
        override fun showDetail(show: Boolean) {}
        override fun isDetailVisible(): Boolean = true
        override fun miniStrip(): TimelineStripView? = null
        override fun detailStrip(): TimelineStripView = detail
        override fun onTimelineSeekCommitted(t: Double) {}
        override fun gestureLock(): TimelineGestureLock = lock
        override fun setUserOperatingTimeline(active: Boolean) {}
        override fun setDetailHud(text: String) {}
    }
}
