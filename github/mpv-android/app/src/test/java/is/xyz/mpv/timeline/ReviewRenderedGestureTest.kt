package `is`.xyz.mpv.timeline

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.MotionEvent
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34])
class ReviewRenderedGestureTest {
    private fun checkGesture(mini: Boolean, timing: String, cancel: Boolean) {
        val h = ReviewStageAcceptanceTest.Harness(ReviewStageAcceptanceTest.Host(true, 120.0))
        with(h) {
            val bitmap = Bitmap.createBitmap(800,100,Bitmap.Config.ARGB_8888)
            try {
                c.setPlaybackUri("file:///rendered.mkv")
                host.detailVisible = !mini
                val strip = if (mini) host.mini else host.strip
                strip.miniMode = mini
                c.model.setDensityPxPerSec(10f)
                report(12.0)
                strip.bindModel(c.model)
                strip.draw(Canvas(bitmap))
                if (timing != "after-down") report(75.0)
                if (timing == "repaint") strip.draw(Canvas(bitmap))
                val visible = if (timing == "repaint") 75.0 else 12.0
                val displacement = 200.0 / c.model.densityPxPerSec
                touch(MotionEvent.ACTION_DOWN,650f)
                if (timing == "after-down") report(75.0)
                touch(MotionEvent.ACTION_MOVE,450f)
                assertTrue(c.isScrubbingForTest)
                val firstMove = c.model.playheadT
                touch(if (cancel) MotionEvent.ACTION_CANCEL else MotionEvent.ACTION_UP,450f)
                settle()
                if (host.exact.isEmpty()) restart(firstMove, currentSeek=false)
                assertTrue("Terminal exact seek missing; previews="+host.previews,host.exact.isNotEmpty())
                val exact = host.exact.last().first
                println("RENDER_INPUT mini=$mini timing=$timing cancel=$cancel visible=$visible dxSec=$displacement firstMove=$firstMove exact=$exact")
                if (!cancel) assertEquals("first movement and submitted target="+listOf(firstMove,exact), visible+displacement, firstMove,.001)
                assertEquals("final target after moving from the painted cursor",if(cancel) visible else visible+displacement,exact,.001)
            } finally { c.release(); settle(); bitmap.recycle() }
        }
    }
    @Test fun detailCommitFromLastPaint() = checkGesture(false,"before-down",false)
    @Test fun miniCommitFromLastPaint() = checkGesture(true,"before-down",false)
    @Test fun detailCommitWhenObservationArrivesUnderStationaryFinger() = checkGesture(false,"after-down",false)
    @Test fun miniCommitWhenObservationArrivesUnderStationaryFinger() = checkGesture(true,"after-down",false)
    @Test fun detailCommitAfterRepaint() = checkGesture(false,"repaint",false)
    @Test fun miniCommitAfterRepaint() = checkGesture(true,"repaint",false)
    @Test fun detailCancelFromLastPaint() = checkGesture(false,"before-down",true)
    @Test fun miniCancelFromLastPaint() = checkGesture(true,"before-down",true)
}
