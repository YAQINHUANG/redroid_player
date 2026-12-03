package `is`.xyz.mpv.timeline

import android.view.MotionEvent
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ReviewDisplayedModelTest {
    private fun cancelBeforeNextRender(replacedModelInA: Boolean, rebindB: Boolean, mini: Boolean) {
        val h = ReviewStageAcceptanceTest.Harness(ReviewStageAcceptanceTest.Host(true, 120.0))
        with(h) {
            try {
                c.setPlaybackUri("file:///A.mkv")
                report(90.0)
                host.detailVisible = !mini
                host.strip.bindModel(c.model)
                host.mini.bindModel(c.model)
                if (replacedModelInA) c.onDurationOrViewport(121.0, 800f)
                c.setPlaybackUri("file:///B.mkv")
                host.length = 123.0
                c.onDurationOrViewport(123.0, 800f)
                host.live = 5.0
                host.reported = 5.0
                c.onPlaybackTime(5.0)
                assertEquals(5.0, c.model.playheadT, .001)
                if (rebindB) { host.strip.bindModel(c.model); host.mini.bindModel(c.model) }
                // Input can precede the next frame that installs the new coordinate model.
                touch(MotionEvent.ACTION_DOWN, 650f)
                touch(MotionEvent.ACTION_MOVE, 445f)
                touch(MotionEvent.ACTION_CANCEL, 445f)
                drain()
                restart(25.0, currentSeek = false)
                if (host.exact.isNotEmpty()) {
                    val target = host.exact.last().first
                    assertEquals("B native=5, prior A=90, cancellation seeks=" + host.exact, 5.0, target, .001)
                } else {
                    assertTrue("An ignored press must not send a preview seek", host.previews.isEmpty())
                }
            } finally { c.release(); settle() }
        }
    }
    @Test fun detailedStripWithRetiredCoordinateModelCannotUseOldFilmPosition() = cancelBeforeNextRender(true, false, false)
    @Test fun miniStripWithRetiredCoordinateModelCannotUseOldFilmPosition() = cancelBeforeNextRender(true, false, true)
    @Test fun resetPlaceholderCannotOverrideNewFilmsObservedPosition() = cancelBeforeNextRender(false, false, false)
    @Test fun reboundDetailedStripUsesBPosition() = cancelBeforeNextRender(true, true, false)
    @Test fun reboundMiniStripUsesBPosition() = cancelBeforeNextRender(true, true, true)
}
