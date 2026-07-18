package `is`.xyz.mpv.timeline

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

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

    /** 相对密度变化 ∝ 指尖间距位移，快滑约为慢滑的两倍。 */
    @Test
    fun deltaSpan_changesDensityLinearlyWithFingerTravel() {
        val slow = TimelineCoordinateModel(100.0, 1000f, 50f)
        val fast = TimelineCoordinateModel(100.0, 1000f, 50f)

        slow.zoomByDeltaSpan(50f)
        fast.zoomByDeltaSpan(100f)

        val slowRel = slow.densityPxPerSec / 50f - 1f
        val fastRel = fast.densityPxPerSec / 50f - 1f
        assertEquals(2f, fastRel / slowRel, 0.01f)
        assertTrue("灵敏度应让 100px 张开有明显放大", fastRel >= 0.5f)
    }

    @Test
    fun pinchIn_and_pinchOut_useSameGainMagnitude() {
        val out = TimelineCoordinateModel(100.0, 1000f, 50f)
        val inn = TimelineCoordinateModel(100.0, 1000f, 50f)

        out.zoomByDeltaSpan(80f)
        inn.zoomByDeltaSpan(-80f)

        val outRel = out.densityPxPerSec / 50f - 1f
        val inRel = inn.densityPxPerSec / 50f - 1f
        assertEquals(outRel, -inRel, 0.01f)
    }

    @Test
    fun repeatedModeratePinchesReachMinimumDensity() {
        val m = TimelineCoordinateModel(100.0, 1000f, 100f)

        repeat(12) { m.zoomByDeltaSpan(-100f) }

        assertEquals(10f, m.densityPxPerSec, 0.01f)
    }

    @Test
    fun moderatePinchIn_reducesDensityByExpectedFactor() {
        val m = TimelineCoordinateModel(100.0, 1000f, 100f)

        // factor = 1 + 6 * (-100) / 1000 = 0.4
        m.zoomByDeltaSpan(-100f)

        assertEquals(40f, m.densityPxPerSec, 0.01f)
    }
}
