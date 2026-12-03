package `is`.xyz.mpv.timeline

import android.view.MotionEvent
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ReviewMediaAnchorBoundaryTest {
    private fun session(body: ReviewStageAcceptanceTest.Harness.() -> Unit) {
        val h = ReviewStageAcceptanceTest.Harness(ReviewStageAcceptanceTest.Host(true, 120.0))
        try { h.body() } finally { h.c.release(); h.settle() }
    }

    private fun cancelOnNewMovie(progressDelivered: Boolean, withDurationEvent: Boolean = true) = session {
        c.setPlaybackUri("file:///movie-A.mkv")
        report(90.0)
        c.setPlaybackUri("file:///movie-B.mkv")
        host.live = 5.0
        host.reported = 5.0
        if (withDurationEvent) c.onDurationOrViewport(120.0, 800f)
        host.strip.bindModel(c.model)
        if (progressDelivered) report(5.0)
        // A new physical press belongs entirely to B, including any cancellation seek.
        touch(MotionEvent.ACTION_DOWN)
        moveTo(55.0)
        touch(MotionEvent.ACTION_CANCEL)
        drain()
        restart(55.0, currentSeek = false)
        if (host.exact.isNotEmpty()) {
            val target = host.exact.last().first
            reply()
            restart(target)
            assertFalse("B position=5, retired A position=90, cancellation commands=" + host.exact, target == 90.0)
            if (progressDelivered) assertEquals(5.0, target, 0.001)
        }
    }

    @Test fun firstCancelledDragOnNewMovieCannotSeekToOldMovieCursor() = cancelOnNewMovie(false)
    @Test fun firstCancelledDragBeforeAnyTimelinePropertyOfTheNewFilm() = cancelOnNewMovie(false, withDurationEvent = false)
    @Test fun firstCancelledDragAfterNewMovieProgressReturnsToNewPosition() = cancelOnNewMovie(true)

    @Test fun actualLandingSurvivesMultipleIntermediateDurationCorrections() = session {
        host.length = 17.0
        c.onDurationOrViewport(17.0, 800f)
        endDirect(16.5); reply(); restart(32.0)
        for (duration in listOf(20.0, 22.0, 44.0)) {
            host.length = duration
            c.onDurationOrViewport(duration, 800f)
        }
        assertEquals(listOf(32.0), host.commits)
        assertEquals(32.0, c.model.playheadT, 0.001)
    }
    @Test fun unknownDurationRecoveryOnNewMovieUsesItsOwnPosition() = session {
        c.setPlaybackUri("file:///movie-A.mkv")
        report(90.0)
        c.setPlaybackUri("file:///movie-B.mkv")
        host.length = 0.0
        c.onDurationOrViewport(0.0, 800f)
        report(5.0)
        host.length = 120.0
        c.onDurationOrViewport(120.0, 800f)
        assertEquals(5.0, c.model.playheadT, 0.001)
    }
}
