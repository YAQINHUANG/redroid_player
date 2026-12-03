package `is`.xyz.mpv.timeline

import android.view.MotionEvent
import java.time.Duration
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ReviewBoundaryConsistencyTest {
    private fun session(paused: Boolean = false, duration: Double = 30.0,
                        body: ReviewStageAcceptanceTest.Harness.() -> Unit) {
        val h = ReviewStageAcceptanceTest.Harness(ReviewStageAcceptanceTest.Host(paused, duration))
        try { h.body() } finally { h.c.release(); h.settle() }
    }

    private fun cancelFromRenderedPosition(live: Double?) = session {
        var now = 1_000L
        c.installPlayheadClockForTest { now }
        host.reported = 10.0
        c.onPlaybackTime(10.0)
        now += 900
        c.tickPlayheadFrameForTest()
        val displayed = c.model.playheadT
        assertEquals(10.9, displayed, 0.001)
        host.live = live
        touch(MotionEvent.ACTION_DOWN)
        moveTo(20.0)
        touch(MotionEvent.ACTION_CANCEL)
        drain()
        restart(20.0, currentSeek = false)
        reply()
        restart(host.exact.last().first)
        assertEquals("Visible at DOWN, exact request and commit: " + listOf(displayed, host.exact, host.commits),
            displayed, host.commits.single(), 0.001)
    }

    @Test fun cancelWhenPlayerIsStillOnPreviousFrame() = cancelFromRenderedPosition(10.0)
    @Test fun cancelWhenDirectPropertyIsTemporarilyUnavailable() = cancelFromRenderedPosition(null)
    @Test fun cancelWhenPlayerAndScreenAgree() = cancelFromRenderedPosition(10.9)

    @Test fun reportedLandingSurvivesAnOlderPositiveDurationEstimate() = session(paused = true, duration = 3.5) {
        endDirect(2.8)
        reply()
        restart(4.0)
        host.length = 10.0
        c.onDurationOrViewport(10.0, 800f)
        settle()
        assertEquals("Actual landing, published commitment and display after new duration: " +
            listOf(4.0, host.commits, c.model.playheadT), listOf(4.0), host.commits)
        assertEquals(4.0, c.model.playheadT, 0.001)
    }

    @Test fun actualSparseLandingSurvivesDelayedDurationFromTheNativeTrace() = session(paused = true, duration = 17.0) {
        endDirect(16.5)
        reply()
        restart(32.0)
        host.length = 44.0
        c.onDurationOrViewport(44.0, 800f)
        settle()
        assertEquals("At restart mpv reports 32s before the duration event", listOf(32.0), host.commits)
        assertEquals(32.0, c.model.playheadT, 0.001)
    }

    @Test fun durationUpdateBeforeRestartUsesTheNewDuration() = session(paused = true, duration = 3.5) {
        endDirect(2.8)
        reply()
        host.length = 10.0
        c.onDurationOrViewport(10.0, 800f)
        restart(4.0)
        assertEquals(listOf(4.0), host.commits)
    }

    @Test fun duplicateCallbacksCannotCommitTwice() = session {
        endDirect(15.0)
        reply()
        restart(15.0)
        reply()
        restart(15.0)
        assertEquals(listOf(15.0), host.commits)
    }

    @Test fun earlySeekStartCannotAdmitAnOldRestartAfterReply() = session {
        endDirect(15.0)
        c.onMpvSeekStarted()
        reply()
        restart(3.0, currentSeek = false)
        assertTrue(host.commits.isEmpty())
        restart(15.0)
        assertEquals(listOf(15.0), host.commits)
    }

    @Test fun timedOutRequestIgnoresLateEvents() = session {
        endDirect(15.0)
        reply()
        main.idleFor(Duration.ofMillis(5001))
        settle()
        restart(15.0)
        assertTrue(host.commits.isEmpty())
        assertFalse(c.isScrubbingForTest)
        assertFalse(host.pausedState)
    }

    @Test fun missingPositionCanBeReplacedByALaterValidObservation() = session {
        endDirect(15.0)
        reply()
        restart(Double.NaN)
        assertTrue(host.commits.isEmpty())
        c.onPlaybackTime(-1.0)
        assertTrue(host.commits.isEmpty())
        host.live = null
        c.onPlaybackTime(15.0)
        assertEquals(listOf(15.0), host.commits)
    }

    @Test fun switchingMediaWhileAwaitingPositionDiscardsTheResult() = session {
        endDirect(15.0)
        reply()
        restart(null)
        c.setPlaybackUri("file:///new-file.mp4")
        report(2.0)
        assertTrue(host.commits.isEmpty())
        assertEquals(2.0, c.model.playheadT, 0.001)
    }
}
