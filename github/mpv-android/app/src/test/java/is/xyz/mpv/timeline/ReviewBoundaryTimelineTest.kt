package `is`.xyz.mpv.timeline

import android.os.SystemClock
import android.view.MotionEvent
import `is`.xyz.mpv.player.HomeLaunchActivityShadow
import `is`.xyz.mpv.player.HomeLaunchMpvShadow
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34], instrumentedPackages=["is.xyz.mpv.home"],
    shadows=[HomeLaunchMpvShadow::class, HomeLaunchActivityShadow::class])
class ReviewBoundaryTimelineTest {
    private fun nextScrub(skip: String?, replace: Boolean, mini: Boolean) =
        ReviewInputTransitionTest().screen(paused=true, realVideo=true, synchronousThumbnails=true) {
            HomeLaunchMpvShadow.queue.add("only.mkv")
            if (skip == "next") media.onSkipToNext()
            if (skip == "prev") media.onSkipToPrevious()
            drain()
            if (skip != null) assertTrue("navigation must reach mpv", events().any { it.first().startsWith("playlist-") })
            if (replace) {
                switchFile()
                h.activity.eventProperty("duration/full",120.0)
                h.activity.eventProperty("time-pos/full",5.0)
                drain()
            }
            assertEquals(if (replace) 2L else 1L, files.playing()!!.entryId)
            val view = if (mini) h.binding.timelineMiniStrip else h.binding.timelineDetailStrip
            view.layout(0,0,800,100)
            view.bindModel(c.model)
            val down = SystemClock.uptimeMillis()
            fun send(action: Int, dt: Long, x: Float) {
                val e = MotionEvent.obtain(down, down+dt, action, x,50f,0)
                try { assertTrue(view.dispatchTouchEvent(e)) } finally { e.recycle() }
            }
            val original = c.model.playheadT
            send(MotionEvent.ACTION_DOWN,0,630f)
            send(MotionEvent.ACTION_MOVE,18,445f)
            assertTrue("fresh drag on the still-playing item was ignored; native commands=" + events(), c.isScrubbingForTest)
            assertTrue("drag must move the cursor", c.model.playheadT > original)
            send(MotionEvent.ACTION_UP,45,445f)
            drain()
            // The next native preview restart / exact reply is covered by the original regression suite.
        }
    @Test fun detailScrubWorksWithoutSwitch() = nextScrub(null,false,false)
    @Test fun miniScrubWorksWithoutSwitch() = nextScrub(null,false,true)
    @Test fun detailScrubSurvivesUnsuccessfulNextAtBoundary() = nextScrub("next",false,false)
    @Test fun miniScrubSurvivesUnsuccessfulPreviousAtBoundary() = nextScrub("prev",false,true)
    @Test fun newItemAfterActualSwitchAcceptsDetailScrub() = nextScrub("next",true,false)
    @Test fun newItemAfterActualSwitchAcceptsMiniScrub() = nextScrub("next",true,true)
}
