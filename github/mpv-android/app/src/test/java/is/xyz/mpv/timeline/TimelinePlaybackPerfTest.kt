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
        // pausedAt4x_schedulesAdjacentFillAfterIdle 依赖 SEEK-B seek 列表
        TimelineController.useMainSeekFill = true
    }

    @Test
    fun playingIdleFill_doesNotGrabOrRefreshSlots() {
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
        controller.onDurationOrViewport(120.0, 800f)
        shadowOf(Looper.getMainLooper()).idle()
        val baseline = controller.slotRefreshCountForTest

        controller.onPlaybackTime(12.0)
        controller.maybeScheduleIdleFillForTest()
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals("正常播放禁止 Idle grab", 0, source.grabCount)
        assertEquals(
            "播放中不得完整 refreshSlotsFromCacheOnly",
            baseline,
            controller.slotRefreshCountForTest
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
    fun playing1x_extrapolatedBucketChange_doesNotGrab() {
        // R0-TL-PLAY-ZERO：外推换桶只推进游标/观察桶，禁止 Idle grab。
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
        assertFalse(host.isPaused())
        val gen0 = controller.idleFillGenerationForTest
        val t0 = controller.model.playheadT

        nowMs += 3_500L
        ShadowSystemClock.advanceBy(Duration.ofMillis(500))
        controller.tickPlayheadFrameForTest()
        shadowOf(Looper.getMainLooper()).idle()

        assertTrue("外推游标应前进", controller.model.playheadT > t0)
        assertEquals("播放中不得 Idle grab", 0, source.grabCount)
        assertEquals(
            "播放中不得推进 idleFillGeneration",
            gen0,
            controller.idleFillGenerationForTest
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
