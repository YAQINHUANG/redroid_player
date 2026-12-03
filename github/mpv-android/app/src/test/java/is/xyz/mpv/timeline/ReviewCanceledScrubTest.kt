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
class ReviewCanceledScrubTest {
    @Test fun cancelSecondTouchAfterPositionCaughtUp() = cancelSecondTouch(true)
    @Test fun cancelSecondTouchBeforePositionCaughtUp() = cancelSecondTouch(false)

    @Test fun cancelAfterFirstSeekConfirmedBeforePositionUpdate() =
        cancelSecondTouch(positionCaughtUp = false, firstConfirmed = true)

    private fun cancelSecondTouch(positionCaughtUp: Boolean, firstConfirmed: Boolean = false) {
        val host = AppHost()
        val exacts = mutableListOf<Pair<String, Long>>()
        val controller = TimelineController(host, commandExecutor = {}, exactSeekExecutor = { args, id ->
            host.livePosition = args[1].toDouble()
            exacts += args[1] to id
            0
        })
        fun drain() { assertTrue(MpvCommandGate.awaitIdle(2_000)) }
        try {
            controller.onDurationOrViewport(120.0, 800f)
            controller.attachStripListeners()
            host.detail.layout(0, 0, 800, 100)
            controller.model.setDensityPxPerSec(10f)
            controller.onPlaybackTime(host.timePosSec())
            host.detail.bindModel(controller.model)
            fun touchDrag(endTime: Double, terminalEvent: Int) {
                val downAt = SystemClock.uptimeMillis()
                val startX = 700f
                val endX = startX - ((endTime - controller.model.playheadT) * controller.model.densityPxPerSec).toFloat()
                fun send(t: Long, action: Int, x: Float) {
                    val event = MotionEvent.obtain(downAt, downAt + t, action, x, 50f, 0)
                    try { assertTrue(host.detail.dispatchTouchEvent(event)) } finally { event.recycle() }
                }
                send(0, MotionEvent.ACTION_DOWN, startX)
                send(15, MotionEvent.ACTION_MOVE, endX)
                assertEquals(endTime, controller.model.playheadT, 0.01)
                send(30, terminalEvent, endX)
                drain()
            }

            touchDrag(35.0, MotionEvent.ACTION_UP)
            assertTrue(exacts.isEmpty())
            assertEquals(35.0, controller.model.playheadT, 0.01)
            if (firstConfirmed) {
                controller.onMpvPlaybackRestart()
                drain()
                controller.onMpvCommandReply(exacts.single().second, 0)
                controller.onMpvSeekStarted()
                controller.onMpvPlaybackRestart()
                drain()
                shadowOf(Looper.getMainLooper()).idle()
                assertEquals(listOf(35.0), host.committedSeeks)
            }
            if (positionCaughtUp) {
                host.playerPosition = 35.0
                controller.onPlaybackTime(host.timePosSec())
            }
            val positionWhenSecondFingerWentDown = controller.model.playheadT
            touchDrag(70.0, MotionEvent.ACTION_CANCEL)
            repeat(3) {
                exacts.toList().forEach { (_, id) -> controller.onMpvCommandReply(id, 0) }
                controller.onMpvSeekStarted()
                controller.onMpvPlaybackRestart()
                drain()
                shadowOf(Looper.getMainLooper()).idle()
            }
            assertEquals("exact commands = " + exacts.map { it.first },
                positionWhenSecondFingerWentDown, host.committedSeeks.last(), 0.01)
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
