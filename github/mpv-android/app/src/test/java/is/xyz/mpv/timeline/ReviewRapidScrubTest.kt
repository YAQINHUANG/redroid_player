package `is`.xyz.mpv.timeline

import android.graphics.Bitmap
import android.view.MotionEvent
import android.os.SystemClock
import android.os.Looper
import `is`.xyz.mpv.R
import java.time.Duration
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ReviewRapidScrubTest {
    @Test fun newDragAfterFirstPreviewRestartCommitsLatestTarget() = twoDrags(true)
    @Test fun newDragBeforeFirstPreviewRestartCommitsLatestTarget() = twoDrags(false)

    private fun twoDrags(restartBeforeSecondDrag: Boolean) {
        val host = AppHost()
        val exacts = mutableListOf<Pair<String, Long>>()
        val controller = TimelineController(host, commandExecutor = {}, exactSeekExecutor = { args, id ->
            host.livePosition = args[1].toDouble()
            exacts += args[1] to id
            0
        })
        try {
            controller.onDurationOrViewport(120.0, 800f)
            controller.attachStripListeners()
            host.detail.layout(0, 0, 800, 100)
            controller.model.setDensityPxPerSec(10f)
            controller.onPlaybackTime(10.0)
            host.detail.bindModel(controller.model)
            fun queueDrained() { assertTrue(MpvCommandGate.awaitIdle(2_000)) }
            fun drag(target: Double) {
                val downAt = SystemClock.uptimeMillis()
                val startX = 700f
                val endX = startX - ((target - controller.model.playheadT) * controller.model.densityPxPerSec).toFloat()
                fun send(t: Long, action: Int, x: Float) {
                    val event = MotionEvent.obtain(downAt, downAt + t, action, x, 50f, 0)
                    try {
                        assertTrue(host.detail.dispatchTouchEvent(event))
                    } finally {
                        event.recycle()
                    }
                }
                send(0, MotionEvent.ACTION_DOWN, startX)
                send(15, MotionEvent.ACTION_MOVE, endX)
                send(30, MotionEvent.ACTION_UP, endX)
                assertEquals(target, controller.model.playheadT, 0.01)
                queueDrained()
            }
            drag(35.0)
            if (restartBeforeSecondDrag) {
                controller.onMpvPlaybackRestart()
                queueDrained()
            }
            drag(70.0)
            repeat(3) {
                exacts.toList().forEach { (_, id) -> controller.onMpvCommandReply(id, 0) }
                controller.onMpvSeekStarted()
                controller.onMpvPlaybackRestart()
                queueDrained()
                shadowOf(Looper.getMainLooper()).idle()
            }
            assertEquals("exact commands = " + exacts.map { it.first }, listOf(70.0), host.committedSeeks)
        } finally {
            controller.release()
        }
    }

    @Test fun successfulSeekResumesWhenTemporarilyBusyPlayerQueueDrains() {
        val host = AppHost(paused = false)
        var exactId = 0L
        val entered = CountDownLatch(1)
        val releaseQueue = CountDownLatch(1)
        val controller = TimelineController(host, commandExecutor = {}, exactSeekExecutor = { args, id ->
            host.livePosition = args[1].toDouble()
            exactId = id
            0
        })
        try {
            controller.onDurationOrViewport(120.0, 800f)
            controller.attachStripListeners()
            val strip = host.detail.listener!!
            assertTrue(strip.captureScrubStart(controller.model.playheadT).invoke())
            strip.onScrubEnd(35.0)
            assertTrue(MpvCommandGate.awaitIdle(2_000))
            assertTrue(exactId > 0)
            MpvCommandGate.execute {
                entered.countDown()
                releaseQueue.await(15, TimeUnit.SECONDS)
            }
            assertTrue(entered.await(2, TimeUnit.SECONDS))
            controller.onMpvCommandReply(exactId, 0)
            controller.onMpvSeekStarted()
            controller.onMpvPlaybackRestart()
            assertEquals(listOf(35.0), host.committedSeeks)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(3_001))
            releaseQueue.countDown()
            repeat(2) {
                assertTrue(MpvCommandGate.awaitIdle(2_000))
                shadowOf(Looper.getMainLooper()).idle()
            }
            assertFalse("seek committed and queue drained, player is still paused", host.isPaused())
        } finally {
            releaseQueue.countDown()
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
        var livePosition = 10.0
        override fun currentSeekPositionSec() = livePosition
        override fun timePosSec(): Double = 10.0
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
