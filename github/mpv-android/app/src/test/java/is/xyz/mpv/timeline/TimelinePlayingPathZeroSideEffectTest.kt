package `is`.xyz.mpv.timeline

import android.graphics.Bitmap
import android.os.Looper
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock

/**
 * R0-TL-PLAY-ZERO：IdlePlaying 下 playingPath* 零 pause/seek/grab（计划 §5.1）。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TimelinePlayingPathZeroSideEffectTest {

    @Before
    fun resetFlags() {
        TimelineController.setOperatingFlag(false)
        TimelineController.setPausedAdjacentFillActive(false)
    }

    @Test
    fun playing1x_neverSetPausedSeekOrGrab() {
        val seeks = mutableListOf<Double>()
        val bmp = Bitmap.createBitmap(32, 18, Bitmap.Config.ARGB_8888)
        val source = CountingFrameSource(bmp)
        val host = CountingHost()
        lateinit var controller: TimelineController
        controller = TimelineController(
            host = host,
            memoryCache = ThumbnailMemoryCache(),
            enabled = true,
            frameSource = source,
            idleGrabDispatcher = IdleGrabDispatcher { it() },
            seekDispatcher = PausedFillSeekDispatcher { t ->
                seeks.add(t)
                host.playingPathSeekCount++
                controller.onMpvPlaybackRestart()
            }
        )
        var nowMs = 10_000L
        controller.installPlayheadClockForTest { nowMs }
        controller.onDurationOrViewport(120.0, 800f)
        controller.onPlaybackTime(10.0)
        shadowOf(Looper.getMainLooper()).idle()

        // 外推换桶：基线会 Idle grab / PLAY-A；目标均为 0。
        nowMs += 3_500L
        ShadowSystemClock.advanceBy(Duration.ofMillis(500))
        controller.tickPlayheadFrameForTest()
        shadowOf(Looper.getMainLooper()).idle()
        controller.maybeScheduleIdleFillForTest()
        controller.maybeSchedulePlayingLookaheadFillForTest()
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(0, host.playingPathSetPausedCount)
        assertEquals(0, host.playingPathSeekCount)
        assertEquals(0, source.grabCount)
        assertEquals(0, seeks.size)
        assertFalse(host.isPaused())
        assertEquals(TimelineInteractionPhase.IdlePlaying, controller.interactionPhaseForTest())
        assertFalse(controller.interactionPhaseForTest().allows(TimelinePhaseOp.GrabThumbnail))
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

    private class CountingHost : TimelineController.Host {
        private var pausedState = false
        private var mutedState = false
        private val lock = TimelineGestureLock()
        var playingPathSetPausedCount = 0
        var playingPathSeekCount = 0
        val detail = TimelineStripView(RuntimeEnvironment.getApplication())

        override fun context(): android.content.Context =
            RuntimeEnvironment.getApplication()
        override fun isPaused(): Boolean = pausedState
        override fun setPaused(paused: Boolean) {
            // IdlePlaying 下 Controller 主动 pause 计入 playingPath（排除用户路径：本夹具无用户按键）。
            if (paused && !pausedState) {
                playingPathSetPausedCount++
            }
            pausedState = paused
        }
        override fun isMuted(): Boolean = mutedState
        override fun setMuted(muted: Boolean) { mutedState = muted }
        override fun playbackSpeed(): Double = 1.0
        override fun setPlaybackSpeed(speed: Double) {}
        override fun durationSec(): Double = 120.0
        override fun timePosSec(): Double = 10.0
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
