package `is`.xyz.mpv.timeline

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.ln

class TimelineCoordinateModelTest {

    @Test
    fun timeToX_centerIsPlayhead() {
        val m = TimelineCoordinateModel(100.0, 1000f, 10f)
        m.playheadT = 50.0
        assertEquals(500f, m.timeToX(50.0), 0.01f)
        assertEquals(600f, m.timeToX(60.0), 0.01f)
    }

    @Test
    fun panByDx_changesT_notDensity() {
        val m = TimelineCoordinateModel(100.0, 1000f, 10f)
        m.playheadT = 50.0
        m.panByDx(20f)
        assertEquals(48.0, m.playheadT, 0.01)
        assertEquals(10f, m.densityPxPerSec, 0.01f)
    }

    @Test
    fun zoom_keepsPlayheadT() {
        val m = TimelineCoordinateModel(100.0, 1000f, 10f)
        m.playheadT = 40.0
        m.zoomBy(2f)
        assertEquals(40.0, m.playheadT, 0.01)
        assertEquals(20f, m.densityPxPerSec, 0.01f)
    }

    @Test
    fun densityBounds_fullFilmToTenSeconds() {
        val m = TimelineCoordinateModel(100.0, 1000f, 10f)
        val (minD, maxD) = m.clampDensityBounds()
        assertEquals(10f, minD, 0.01f)
        assertEquals(100f, maxD, 0.01f)
        m.zoomBy(100f)
        assertEquals(100f, m.densityPxPerSec, 0.01f)
        m.zoomBy(0.001f)
        assertEquals(10f, m.densityPxPerSec, 0.01f)
    }

    @Test
    fun padding_allowsBoundaryAtCenter() {
        val m = TimelineCoordinateModel(100.0, 1000f, 10f)
        val (left, right) = m.contentPaddingSec()
        assertEquals(50.0, left, 0.01)
        assertEquals(50.0, right, 0.01)
        m.playheadT = 0.0
        assertEquals(500f, m.timeToX(0.0), 0.01f)
    }

    @Test
    fun xToTime_roundTrip() {
        val m = TimelineCoordinateModel(100.0, 1000f, 10f)
        m.playheadT = 33.0
        val t = m.xToTime(600f)
        assertEquals(43.0, t, 0.01)
    }

    @Test
    fun repeatedModeratePinchesReachMinimumDensity() {
        val m = TimelineCoordinateModel(100.0, 1000f, 100f)

        repeat(24) { m.zoomBySpanVelocity(-1_000f, 100L) }

        assertEquals(10f, m.densityPxPerSec, 0.01f)
    }

    @Test
    fun spanVelocity_changesDensityLinearlyWithSpeed() {
        val slow = TimelineCoordinateModel(100.0, 1000f, 50f)
        val fast = TimelineCoordinateModel(100.0, 1000f, 50f)

        slow.zoomBySpanVelocity(-250f, 100L)
        fast.zoomBySpanVelocity(-1000f, 100L)

        val slowLogDelta = ln(slow.densityPxPerSec / 50f)
        val fastLogDelta = ln(fast.densityPxPerSec / 50f)
        assertEquals(4f, fastLogDelta / slowLogDelta, 0.01f)
    }

    @Test
    fun moderateSpanVelocity_reducesDensityByConstantRatio() {
        val m = TimelineCoordinateModel(100.0, 1000f, 100f)

        m.zoomBySpanVelocity(-1_000f, 100L)

        assertEquals(90.48f, m.densityPxPerSec, 0.01f)
    }

    @Test
    fun repeatedEqualShrinkVelocity_keepsZoomRatioStable() {
        val m = TimelineCoordinateModel(100.0, 1000f, 100f)

        m.zoomBySpanVelocity(-1_000f, 100L)
        val first = m.densityPxPerSec
        m.zoomBySpanVelocity(-1_000f, 100L)
        val second = m.densityPxPerSec

        assertEquals(first / 100f, second / first, 0.0001f)
    }
}
