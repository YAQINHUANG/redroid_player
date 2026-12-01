package `is`.xyz.mpv.timeline

import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ReviewFingerDownAnchorTest {
    @Test fun cancelUsesDisplayedTimeWhenPositionArrivesBeforeDown() = cancelSecondDrag(false)
    @Test fun cancelUsesDisplayedTimeWhenPositionArrivesAfterDown() = cancelSecondDrag(true)

    private fun cancelSecondDrag(updateWhileTouchIsStationary: Boolean) {
        val host = AppHost()
        val commands = mutableListOf<Pair<Double, Long>>()
        val controller = TimelineController(host, commandExecutor = {}, exactSeekExecutor = { args, id ->
            host.livePosition = args[1].toDouble()
            commands += args[1].toDouble() to id
            0
        })
        fun drain() { assertTrue(MpvCommandGate.awaitIdle(2_000)) }
        fun send(downAt: Long, action: Int, x: Float) {
            val event = MotionEvent.obtain(downAt, SystemClock.uptimeMillis(), action, x, 50f, 0)
            try { assertTrue(host.detail.dispatchTouchEvent(event)) } finally { event.recycle() }
        }
        fun acknowledge() {
            controller.onMpvPlaybackRestart()
            drain()
            controller.onMpvCommandReply(commands.last().second, 0)
            controller.onMpvSeekStarted()
            controller.onMpvPlaybackRestart()
            drain()
            shadowOf(Looper.getMainLooper()).idle()
        }
        try {
            controller.attachStripListeners()
            controller.onDurationOrViewport(120.0, 800f)
            host.detail.layout(0, 0, 800, 100)
            controller.model.setDensityPxPerSec(10f)
            controller.onPlaybackTime(host.timePosSec())
            host.detail.bindModel(controller.model)

            val firstDown = SystemClock.uptimeMillis()
            send(firstDown, MotionEvent.ACTION_DOWN, 700f)
            send(firstDown, MotionEvent.ACTION_MOVE, 450f)
            send(firstDown, MotionEvent.ACTION_UP, 450f)
            drain()
            acknowledge()
            assertEquals(listOf(35.0), host.committedSeeks)
            assertTrue(!host.isPaused())
            host.playerPosition = 35.0
            controller.onPlaybackTime(host.playerPosition)

            fun nextPosition() {
                host.playerPosition = 36.0
                controller.onPlaybackTime(host.playerPosition)
            }
            if (!updateWhileTouchIsStationary) {
                shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(1))
                nextPosition()
            }
            val displayedAtDown = controller.model.playheadT
            val secondDown = SystemClock.uptimeMillis()
            send(secondDown, MotionEvent.ACTION_DOWN, 700f)
            if (updateWhileTouchIsStationary) {
                shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(1))
                nextPosition()
            }
            val endX = 700f - ((70.0 - controller.model.playheadT) * 10.0).toFloat()
            send(secondDown, MotionEvent.ACTION_MOVE, endX)
            assertEquals(70.0, controller.model.playheadT, 0.01)
            send(secondDown, MotionEvent.ACTION_CANCEL, endX)
            drain()
            acknowledge()
            assertEquals("visible on DOWN = " + displayedAtDown + ", exact seeks = " + commands.map { it.first },
                displayedAtDown, host.committedSeeks.last(), 0.01)
        } finally {
            controller.release()
        }
    }

    private class AppHost(paused: Boolean = false) : TimelineController.Host {
        private var pausedState = paused
        private var mutedState = false
        private val lock = TimelineGestureLock()
        val detail = TimelineStripView(RuntimeEnvironment.getApplication())
        val committedSeeks = mutableListOf<Double>()
        override fun context(): android.content.Context = RuntimeEnvironment.getApplication()
        override fun isPaused(): Boolean = pausedState
        override fun setPaused(paused: Boolean) { pausedState = paused }
        override fun isMuted(): Boolean = mutedState
        override fun setMuted(muted: Boolean) { mutedState = muted }
        override fun playbackSpeed(): Double = 1.0
        override fun setPlaybackSpeed(speed: Double) {}
        override fun durationSec(): Double = 120.0
        var playerPosition = 10.0
        var livePosition = 10.0
        override fun currentSeekPositionSec() = livePosition
        override fun timePosSec(): Double = playerPosition
        override fun showDetail(show: Boolean) {}
        override fun isDetailVisible(): Boolean = true
        override fun miniStrip(): TimelineStripView? = null
        override fun detailStrip(): TimelineStripView = detail
        override fun onTimelineSeekCommitted(t: Double) { committedSeeks += t }
        override fun gestureLock(): TimelineGestureLock = lock
        override fun setUserOperatingTimeline(active: Boolean) {}
        override fun setDetailHud(text: String) {}
    }

}
