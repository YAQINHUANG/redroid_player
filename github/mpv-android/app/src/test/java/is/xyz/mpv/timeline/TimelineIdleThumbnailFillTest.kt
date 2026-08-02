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

/**
 * IdleCurrentFrameFill：缩放期零 grab；暂停详情可填当前帧进 memory cache；MainGrab 不回潮。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TimelineIdleThumbnailFillTest {

    @Before
    fun resetOperatingFlag() {
        TimelineController.setOperatingFlag(false)
    }

    @Test
    fun densityGesture_active_doesNotInvokeFrameSource() {
        val source = CountingFrameSource()
        val host = DetailPausedHost()
        val controller = TimelineController(
            host = host,
            memoryCache = ThumbnailMemoryCache(),
            enabled = true,
            frameSource = source,
            idleGrabDispatcher = IdleGrabDispatcher { it() }
        )
        controller.onDurationOrViewport(120.0, 800f)
        controller.beginDensityGestureForTest()
        controller.maybeScheduleIdleFillForTest()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(0, source.grabCount)
    }

    @Test
    fun scrub_active_doesNotInvokeFrameSource() {
        val source = CountingFrameSource()
        val host = DetailPausedHost()
        val controller = TimelineController(
            host = host,
            memoryCache = ThumbnailMemoryCache(),
            enabled = true,
            frameSource = source,
            idleGrabDispatcher = IdleGrabDispatcher { it() }
        )
        controller.onDurationOrViewport(120.0, 800f)
        controller.beginScrubForTest()
        controller.maybeScheduleIdleFillForTest()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(0, source.grabCount)
        controller.endScrubForTest(0.0)
        TimelineController.setOperatingFlag(false)
    }

    @Test
    fun pausedDetail_emptyBucket_invokesFrameSourceOnceAndCaches() {
        val bmp = Bitmap.createBitmap(32, 18, Bitmap.Config.ARGB_8888)
        val source = CountingFrameSource(bmp)
        val cache = ThumbnailMemoryCache()
        val host = DetailPausedHost()
        val controller = TimelineController(
            host = host,
            memoryCache = cache,
            enabled = true,
            frameSource = source,
            idleGrabDispatcher = IdleGrabDispatcher { it() }
        )
        controller.onDurationOrViewport(120.0, 800f)
        controller.onPlaybackTime(12.0)
        shadowOf(Looper.getMainLooper()).idle()
        // onPlaybackTime 在详情可见且 bucket 变化时会调度；再显式调用确保覆盖
        controller.maybeScheduleIdleFillForTest()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue("暂停详情空桶应至少 grab 一次", source.grabCount >= 1)
        assertTrue("应写入 memory cache", cache.size() >= 1)
        assertEquals("Idle 当前帧写槽不得触发完整刷新", 0, controller.slotRefreshCountForTest)
    }

    @Test
    fun cancelDuringDensityGesture_discardsLateGrab() {
        val bmp = Bitmap.createBitmap(16, 9, Bitmap.Config.ARGB_8888)
        val source = CountingFrameSource(bmp)
        val cache = ThumbnailMemoryCache()
        val host = DetailPausedHost()
        var deferred: (() -> Unit)? = null
        val controller = TimelineController(
            host = host,
            memoryCache = cache,
            enabled = true,
            frameSource = source,
            idleGrabDispatcher = IdleGrabDispatcher { block -> deferred = block }
        )
        controller.onDurationOrViewport(120.0, 800f)
        controller.onPlaybackTime(5.0)
        controller.maybeScheduleIdleFillForTest()
        assertTrue(deferred != null)
        controller.beginDensityGestureForTest()
        deferred!!.invoke()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("缩放激活后晚到结果不得入缓存", 0, cache.size())
    }

    @Test
    fun pausedMini_emptyBucket_invokesFrameSourceOnceAndCaches() {
        val bmp = Bitmap.createBitmap(32, 18, Bitmap.Config.ARGB_8888)
        val source = CountingFrameSource(bmp)
        val cache = ThumbnailMemoryCache()
        val host = MiniPausedHost()
        val controller = TimelineController(
            host = host,
            memoryCache = cache,
            enabled = true,
            frameSource = source,
            idleGrabDispatcher = IdleGrabDispatcher { it() }
        )
        controller.onDurationOrViewport(120.0, 800f)
        controller.onPlaybackTime(12.0)
        shadowOf(Looper.getMainLooper()).idle()
        controller.maybeScheduleIdleFillForTest()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue("迷你条暂停空桶应至少 grab 一次", source.grabCount >= 1)
        assertTrue("应写入 memory cache", cache.size() >= 1)
        assertEquals("Idle 当前帧写槽不得触发完整刷新", 0, controller.slotRefreshCountForTest)
    }

    @Test
    fun mainGrabStillAbsentFromClasspath() {
        val exists = runCatching {
            Class.forName("is.xyz.mpv.timeline.MainGrabThumbnailProvider")
        }.isSuccess
        assertFalse(
            "MainGrabThumbnailProvider 必须从生产代码删除，禁止再接线为 Scrub 预览",
            exists
        )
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

    private class DetailPausedHost : TimelineController.Host {
        private var pausedState = true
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
        override fun timePosSec(): Double = 0.0
        override fun showDetail(show: Boolean) {}
        override fun isDetailVisible(): Boolean = true
        override fun miniStrip(): TimelineStripView? = null
        override fun detailStrip(): TimelineStripView? = null
        override fun onTimelineSeekCommitted(t: Double) {}
        override fun gestureLock(): TimelineGestureLock = lock
        override fun setUserOperatingTimeline(active: Boolean) {}
        override fun setDetailHud(text: String) {}
    }

    /** 详情关闭：按迷你条契约（无 View 夹具仍应放行 filmstripVisible）。 */
    private class MiniPausedHost : TimelineController.Host {
        private var pausedState = true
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
        override fun timePosSec(): Double = 0.0
        override fun showDetail(show: Boolean) {}
        override fun isDetailVisible(): Boolean = false
        override fun miniStrip(): TimelineStripView? = null
        override fun detailStrip(): TimelineStripView? = null
        override fun onTimelineSeekCommitted(t: Double) {}
        override fun gestureLock(): TimelineGestureLock = lock
        override fun setUserOperatingTimeline(active: Boolean) {}
        override fun setDetailHud(text: String) {}
    }
}
