package `is`.xyz.mpv.timeline

import android.content.Context
import android.view.View
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.junit.runner.RunWith

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TimelineControllerRenderModeTest {

    @Test
    fun fixedOff_disablesContinuousPlayheadCallback_butCanvasRemainsDefault() {
        val host = TestHost()
        val controller = TimelineController(host)
        controller.attachStripListeners()

        assertEquals(TimelineRenderMode.CANVAS_A, controller.renderModeForTest)
        controller.setTimelineRenderMode(TimelineRenderMode.RENDER_OFF_FIXED_LAYOUT)
        controller.ensurePlayheadFramesForTest()
        assertFalse(controller.playheadFramePostedForTest)

        controller.setTimelineRenderMode(TimelineRenderMode.CANVAS_A)
        controller.ensurePlayheadFramesForTest()
        assertTrue(controller.playheadFramePostedForTest)
    }

    @Test
    fun productOffGone_appliesToBothStrips() {
        val host = TestHost()
        val controller = TimelineController(host)
        controller.attachStripListeners()

        controller.setTimelineRenderMode(TimelineRenderMode.PRODUCT_OFF_GONE)

        assertEquals(View.GONE, host.detail.visibility)
        assertEquals(View.GONE, host.mini.visibility)
    }

    @Test
    fun productOffGone_remainsApplied_whenControllerChangesDetailVisibility() {
        val host = TestHost()
        val controller = TimelineController(host)
        controller.attachStripListeners()
        controller.setTimelineRenderMode(TimelineRenderMode.PRODUCT_OFF_GONE)

        controller.closeDetail()
        assertEquals(View.GONE, host.mini.visibility)

        controller.setTimelineRenderMode(TimelineRenderMode.CANVAS_A)
        assertEquals(View.VISIBLE, host.mini.visibility)

        controller.setTimelineRenderMode(TimelineRenderMode.PRODUCT_OFF_GONE)
        controller.openDetail()
        assertEquals(View.GONE, host.mini.visibility)
        assertEquals(View.GONE, host.detail.visibility)

        controller.setTimelineRenderMode(TimelineRenderMode.CANVAS_A)
        assertEquals(View.GONE, host.mini.visibility)
    }

    private class TestHost : TimelineController.Host {
        private val app = ApplicationProvider.getApplicationContext<Context>()
        val mini = TimelineStripView(app)
        val detail = TimelineStripView(app)
        private val lock = TimelineGestureLock()
        private var detailVisible = false

        override fun context(): Context = app
        override fun isPaused(): Boolean = false
        override fun setPaused(paused: Boolean) {}
        override fun isMuted(): Boolean = false
        override fun setMuted(muted: Boolean) {}
        override fun playbackSpeed(): Double = 1.0
        override fun setPlaybackSpeed(speed: Double) {}
        override fun durationSec(): Double = 120.0
        override fun timePosSec(): Double = 0.0
        override fun showDetail(show: Boolean) {
            detailVisible = show
            mini.visibility = if (show) View.GONE else View.VISIBLE
        }
        override fun isDetailVisible(): Boolean = detailVisible
        override fun miniStrip(): TimelineStripView = mini
        override fun detailStrip(): TimelineStripView = detail
        override fun onTimelineSeekCommitted(t: Double) {}
        override fun gestureLock(): TimelineGestureLock = lock
        override fun setUserOperatingTimeline(active: Boolean) {}
        override fun setDetailHud(text: String) {}
    }
}
