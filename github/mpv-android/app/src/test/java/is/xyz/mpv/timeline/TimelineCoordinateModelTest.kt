package `is`.xyz.mpv.timeline

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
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

    /** R0-TL-ZOOM-VELOCITY：Δlog(density) ∝ spanVelocity；快约为慢的 4 倍。 */
    @Test
    fun zoom_spanVelocity_linear_slowVsFast() {
        val d0 = 50f
        val slow = TimelineCoordinateModel(100.0, 1000f, d0)
        val fast = TimelineCoordinateModel(100.0, 1000f, d0)

        slow.zoomBySpanVelocity(200f)
        fast.zoomBySpanVelocity(800f)

        val dSlow = abs(ln(slow.densityPxPerSec / d0))
        val dFast = abs(ln(fast.densityPxPerSec / d0))
        assertTrue("快速应对应明显更大的密度变化", dFast > dSlow * 3.0f)
        assertEquals(4f, dFast / dSlow, 0.01f)
    }

    /**
     * 真机反馈：慢速不灵敏≈死区。200px/s×100ms 须 |Δlog d|≥0.1（约≥10%），
     * 禁止 SPAN_VELOCITY_LOG_GAIN 过低把「慢细」做成「不动」。
     */
    @Test
    fun zoom_slowSpanVelocity_isPerceptible_notDeadZone() {
        val d0 = 50f
        val m = TimelineCoordinateModel(100.0, 1000f, d0)
        m.zoomBySpanVelocity(200f, 100L)
        val rel = abs(ln(m.densityPxPerSec / d0))
        assertTrue("慢速须可感知，当前 |Δlog|=$rel", rel >= 0.1f)
    }

    /** 增益与旧 deltaSpan 旁路在参考视口上同阶：GAIN ≈ ZOOM_SENSITIVITY / 1000。 */
    @Test
    fun zoom_spanVelocity_gainMatchesDeltaSpanOrderAtReferenceViewport() {
        assertEquals(
            TimelineCoordinateModel.ZOOM_SENSITIVITY / 1000f,
            TimelineCoordinateModel.SPAN_VELOCITY_LOG_GAIN,
            1e-6f,
        )
    }

    @Test
    fun pinchIn_and_pinchOut_spanVelocity_useSameGainMagnitude() {
        val out = TimelineCoordinateModel(100.0, 1000f, 50f)
        val inn = TimelineCoordinateModel(100.0, 1000f, 50f)

        out.zoomBySpanVelocity(800f, 100L)
        inn.zoomBySpanVelocity(-800f, 100L)

        val outLog = ln(out.densityPxPerSec / 50f)
        val inLog = ln(inn.densityPxPerSec / 50f)
        assertEquals(outLog, -inLog, 0.0001f)
    }

    @Test
    fun repeatedModerateSpanVelocityReachMinimumDensity() {
        val m = TimelineCoordinateModel(100.0, 1000f, 100f)

        repeat(8) { m.zoomBySpanVelocity(-1_000f, 100L) }

        assertEquals(10f, m.densityPxPerSec, 0.01f)
    }

    @Test
    fun moderateSpanVelocity_reducesDensityByConstantRatio() {
        val m = TimelineCoordinateModel(100.0, 1000f, 100f)

        m.zoomBySpanVelocity(-1_000f, 100L)

        // GAIN=0.006：exp(-1000×0.1×0.006)=exp(-0.6)≈0.5488
        assertEquals(54.88f, m.densityPxPerSec, 0.01f)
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

    /** 低于典型 ScaleGestureDetector spanSlop（~16–32px）的位移仍须产生非零速度。 */
    @Test
    fun spanVelocity_fromSmallDeltaBelowSpanSlop_isNonZero() {
        val v = TimelinePinchSpanMath.spanVelocityPxPerSec(deltaSpanPx = 8f, elapsedMs = 16L)
        assertEquals(500f, v, 0.01f)
    }

    /** deltaSpan 仅作单测对比旁路，不得用于生产热路径。 */
    @Test
    fun deltaSpan_bypass_stillLinearForComparison() {
        val slow = TimelineCoordinateModel(100.0, 1000f, 50f)
        val fast = TimelineCoordinateModel(100.0, 1000f, 50f)

        slow.zoomByDeltaSpan(50f)
        fast.zoomByDeltaSpan(100f)

        val slowRel = slow.densityPxPerSec / 50f - 1f
        val fastRel = fast.densityPxPerSec / 50f - 1f
        assertEquals(2f, fastRel / slowRel, 0.01f)
    }
}
