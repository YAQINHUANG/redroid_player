package `is`.xyz.mpv.timeline

import android.graphics.Bitmap
import android.os.Looper
import java.time.Duration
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
import org.robolectric.shadows.ShadowSystemClock

/**
 * R0-TIMELINE-PERF-4X：播放倍速热路径不得完整 refreshSlots；≥2× 跳过播放中 Idle。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TimelinePlaybackPerfTest {

    @Before
    fun resetOperatingFlag() {
        TimelineController.setOperatingFlag(false)
    }

    @Test
    fun playingIdleFill_doesNotIncrementSlotRefreshCount_butUpsertsStrip() {
        val bmp = Bitmap.createBitmap(32, 18, Bitmap.Config.ARGB_8888)
        val source = CountingFrameSource(bmp)
        val host = PlayingDetailStripHost(speed = 1.0)
        // play lookahead 会复用 pause-fill seek；单测注入完成回调，避免默认 MPV Gate 异步卡住 paused。
        lateinit var controller: TimelineController
        controller = TimelineController(
            host = host,
            memoryCache = ThumbnailMemoryCache(),
            enabled = true,
            frameSource = source,
            idleGrabDispatcher = IdleGrabDispatcher { it() },
            seekDispatcher = PausedFillSeekDispatcher { controller.onMpvPlaybackRestart() }
        )
        controller.onDurationOrViewport(120.0, 800f)
        shadowOf(Looper.getMainLooper()).idle()
        val baseline = controller.slotRefreshCountForTest

        controller.onPlaybackTime(12.0)
        controller.maybeScheduleIdleFillForTest()
        shadowOf(Looper.getMainLooper()).idle()

        assertTrue("播放中详情空桶仍应 grab", source.grabCount >= 1)
        assertEquals(
            "播放中 Idle 成功不得走完整 refreshSlotsFromCacheOnly",
            baseline,
            controller.slotRefreshCountForTest
        )
        assertTrue(
            "应单槽 upsert 到详情条带",
            host.detail.slotBitmapCountForTest() >= 1
        )
    }

    @Test
    fun playbackSpeed4x_doesNotScheduleIdleFillOnBucketChange() {
        val source = CountingFrameSource()
        val host = PlayingDetailStripHost(speed = 4.0)
        val controller = TimelineController(
            host = host,
            memoryCache = ThumbnailMemoryCache(),
            enabled = true,
            frameSource = source,
            idleGrabDispatcher = IdleGrabDispatcher { it() }
        )
        controller.onDurationOrViewport(120.0, 800f)
        val gen0 = controller.idleFillGenerationForTest

        controller.onPlaybackTime(10.0)
        shadowOf(Looper.getMainLooper()).idle()
        controller.onPlaybackTime(40.0)
        shadowOf(Looper.getMainLooper()).idle()
        controller.maybeScheduleIdleFillForTest()
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(0, source.grabCount)
        assertEquals(gen0, controller.idleFillGenerationForTest)
    }

    @Test
    fun pausedAt4x_stillSchedulesIdleFill() {
        // 真实路径：4× 播放跳过 Idle → 暂停后必须补调度（不得因 speed 仍 ≥2 继续跳过）。
        val source = CountingFrameSource()
        val host = PlayingDetailStripHost(speed = 4.0)
        val controller = TimelineController(
            host = host,
            memoryCache = ThumbnailMemoryCache(),
            enabled = true,
            frameSource = source,
            idleGrabDispatcher = IdleGrabDispatcher { it() }
        )
        controller.onDurationOrViewport(120.0, 800f)
        controller.onPlaybackTime(10.0)
        controller.onPlaybackTime(40.0)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("播放中 4× 不应 Idle", 0, source.grabCount)
        val gen0 = controller.idleFillGenerationForTest

        host.setPaused(true)
        controller.onHostPauseChanged(true)
        shadowOf(Looper.getMainLooper()).idle()

        assertTrue("speed=4 且已暂停时仍应调度 Idle 当前帧", source.grabCount >= 1)
        assertTrue(controller.idleFillGenerationForTest > gen0)
    }

    @Test
    fun onHostPauseChanged_at4x_schedulesIdleEvenIfHostPausedLagging() {
        // 模拟 pause 事件已到但 host.isPaused() 仍短暂读到 false（仍带 speed≥2）。
        val source = CountingFrameSource()
        val host = PlayingDetailStripHost(speed = 4.0, forceIsPaused = false)
        val controller = TimelineController(
            host = host,
            memoryCache = ThumbnailMemoryCache(),
            enabled = true,
            frameSource = source,
            idleGrabDispatcher = IdleGrabDispatcher { it() }
        )
        controller.onDurationOrViewport(120.0, 800f)
        controller.onPlaybackTime(10.0)
        controller.onPlaybackTime(40.0)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(0, source.grabCount)
        val gen0 = controller.idleFillGenerationForTest

        controller.onHostPauseChanged(true)
        shadowOf(Looper.getMainLooper()).idle()

        assertTrue(
            "pause 事件为权威：不得因 host.isPaused() 滞后 + speed≥2 跳过 Idle",
            source.grabCount >= 1
        )
        assertTrue(controller.idleFillGenerationForTest > gen0)
    }

    @Test
    fun pausedAt4x_schedulesAdjacentFillAfterIdle() {
        val seeks = mutableListOf<Double>()
        val bmp = Bitmap.createBitmap(32, 18, Bitmap.Config.ARGB_8888)
        val source = CountingFrameSource(bmp)
        val cache = ThumbnailMemoryCache()
        val host = PlayingDetailStripHost(speed = 4.0)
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
        // 4× 播放推进桶且不填槽
        controller.onPlaybackTime(10.0)
        controller.onPlaybackTime(40.0)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(0, source.grabCount)

        host.setPaused(true)
        controller.onHostPauseChanged(true)
        shadowOf(Looper.getMainLooper()).idle()

        assertTrue("4× 暂停后应启动邻槽 seek 填图", seeks.isNotEmpty())
    }

    @Test
    fun playhead_extrapolatesWithPlaybackSpeed() {
        var nowMs = 1_000L
        val host = PlayingDetailStripHost(speed = 4.0)
        val controller = TimelineController(host, enabled = true)
        controller.installPlayheadClockForTest { nowMs }
        controller.onDurationOrViewport(120.0, 800f)
        controller.onPlaybackTime(10.0)

        nowMs += 250L
        controller.tickPlayheadFrameForTest()

        assertEquals(11.0, controller.model.playheadT, 0.001)
    }

    @Test
    fun playing1x_extrapolatedBucketChange_schedulesIdleWithoutWaitingTimePos() {
        // 回归：外推游标已换桶时必须 Idle；不得只等整秒 onPlaybackTime，否则播放头下空槽。
        val bmp = Bitmap.createBitmap(32, 18, Bitmap.Config.ARGB_8888)
        val source = CountingFrameSource(bmp)
        val host = PlayingDetailStripHost(speed = 1.0)
        lateinit var controller: TimelineController
        controller = TimelineController(
            host = host,
            memoryCache = ThumbnailMemoryCache(),
            enabled = true,
            frameSource = source,
            idleGrabDispatcher = IdleGrabDispatcher { it() },
            seekDispatcher = PausedFillSeekDispatcher { controller.onMpvPlaybackRestart() }
        )
        var nowMs = 10_000L
        controller.installPlayheadClockForTest { nowMs }
        controller.onDurationOrViewport(120.0, 800f)
        controller.onPlaybackTime(10.0)
        shadowOf(Looper.getMainLooper()).idle()
        assertFalse("play lookahead 结束后不得卡住暂停", host.isPaused())
        val gen0 = controller.idleFillGenerationForTest
        val grabs0 = source.grabCount

        // 不调用 onPlaybackTime；仅靠外推跨过多个桶（密度默认约 1s/槽量级）。
        // 换桶 Idle 不再吃墙钟节流；仍推进时钟以贴近真机外推。
        nowMs += 3_500L
        ShadowSystemClock.advanceBy(Duration.ofMillis(500))
        controller.tickPlayheadFrameForTest()
        shadowOf(Looper.getMainLooper()).idle()

        assertTrue(
            "1× 播放外推换桶应调度 Idle（gen 前进）",
            controller.idleFillGenerationForTest > gen0
        )
        assertTrue("应实际 grab 当前帧", source.grabCount > grabs0)
        assertTrue("播放中详情条带应出现缩略图", host.detail.slotBitmapCountForTest() >= 1)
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

    private class PlayingDetailStripHost(
        private val speed: Double,
        private val forceIsPaused: Boolean? = null
    ) : TimelineController.Host {
        private var pausedState = false
        private var mutedState = false
        private val lock = TimelineGestureLock()
        val detail = TimelineStripView(RuntimeEnvironment.getApplication())

        override fun context(): android.content.Context =
            RuntimeEnvironment.getApplication()
        override fun isPaused(): Boolean = forceIsPaused ?: pausedState
        override fun setPaused(paused: Boolean) { pausedState = paused }
        override fun isMuted(): Boolean = mutedState
        override fun setMuted(muted: Boolean) { mutedState = muted }
        override fun playbackSpeed(): Double = speed
        override fun setPlaybackSpeed(speed: Double) {}
        override fun durationSec(): Double = 120.0
        override fun timePosSec(): Double = 0.0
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
