package `is`.xyz.mpv.timeline

import kotlin.math.exp

/**
 * 固定中线坐标：播放头锁视口水平中心；拖动改 T；缩放改 d 且 T 不漂。
 */
class TimelineCoordinateModel(
    var durationSec: Double,
    var viewportWidthPx: Float,
    densityPxPerSec: Float
) {
    var densityPxPerSec: Float = densityPxPerSec
        private set

    init {
        val (minD, maxD) = clampDensityBounds()
        this.densityPxPerSec = densityPxPerSec.coerceIn(minD, maxD)
    }

    var playheadT: Double = 0.0
        set(value) {
            field = value.coerceIn(0.0, durationSec.coerceAtLeast(0.0))
        }

    private val x0: Float get() = viewportWidthPx / 2f

    fun timeToX(t: Double): Float = x0 + ((t - playheadT) * densityPxPerSec).toFloat()

    fun xToTime(x: Float): Double = playheadT + ((x - x0) / densityPxPerSec).toDouble()

    /** 内容右移 dx → T 减小 */
    fun panByDx(dxPx: Float) {
        if (densityPxPerSec <= 0f) return
        playheadT -= (dxPx / densityPxPerSec).toDouble()
    }

    fun clampDensityBounds(): Pair<Float, Float> {
        val dur = durationSec.coerceAtLeast(1e-3)
        val minD = viewportWidthPx / dur.toFloat()
        val maxD = viewportWidthPx / 10f
        return minD to maxOf(minD, maxD)
    }

    /** 按双指间距变化速度线性更新密度。 */
    fun zoomBySpanVelocity(spanVelocityPxPerSec: Float, elapsedMs: Long) {
        if (!spanVelocityPxPerSec.isFinite() || elapsedMs <= 0L) return
        val (minD, maxD) = clampDensityBounds()
        val logDensityDelta = spanVelocityPxPerSec * elapsedMs / 1_000f * 0.001f
        densityPxPerSec = (densityPxPerSec * exp(logDensityDelta)).coerceIn(minD, maxD)
    }

    fun zoomBy(factor: Float) {
        if (factor <= 0f || !factor.isFinite()) return
        val (minD, maxD) = clampDensityBounds()
        densityPxPerSec = (densityPxPerSec * factor).coerceIn(minD, maxD)
    }

    /** 直接设定密度（打开详视时给中等默认缩放，避免贴着 min 看不出捏合）。 */
    fun setDensityPxPerSec(d: Float) {
        val (minD, maxD) = clampDensityBounds()
        densityPxPerSec = d.coerceIn(minD, maxD)
    }

    fun visibleRange(): Pair<Double, Double> {
        if (densityPxPerSec <= 0f) return 0.0 to durationSec
        val half = (viewportWidthPx / (2f * densityPxPerSec)).toDouble()
        return (playheadT - half) to (playheadT + half)
    }

    fun contentPaddingSec(): Pair<Double, Double> {
        if (densityPxPerSec <= 0f) return 0.0 to 0.0
        val pad = (viewportWidthPx / (2f * densityPxPerSec)).toDouble()
        return pad to pad
    }
}
