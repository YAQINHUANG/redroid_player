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

    /**
     * R0-TL-ZOOM-VELOCITY：生产热路径。Δlog(density) ∝ spanVelocity × Δt。
     * 正速度张开放大，负速度捏合缩小；等比变化避免低密度时跳变。
     */
    fun zoomBySpanVelocity(
        spanVelocityPxPerSec: Float,
        elapsedMs: Long = DEFAULT_VELOCITY_ELAPSED_MS
    ) {
        if (!spanVelocityPxPerSec.isFinite() || elapsedMs <= 0L) return
        val (minD, maxD) = clampDensityBounds()
        val logDensityDelta =
            spanVelocityPxPerSec * elapsedMs / 1_000f * SPAN_VELOCITY_LOG_GAIN
        densityPxPerSec = (densityPxPerSec * exp(logDensityDelta)).coerceIn(minD, maxD)
    }

    /**
     * 单测对比旁路：按双指间距位移线性更新密度。
     * **不得**用于生产 `onScale` 热路径（见计划 §3.1 / Task C R4）。
     */
    @Deprecated(
        message = "生产热路径请用 zoomBySpanVelocity；本方法仅保留单测对比",
        replaceWith = ReplaceWith("zoomBySpanVelocity(spanVelocityPxPerSec, elapsedMs)"),
    )
    fun zoomByDeltaSpan(deltaSpanPx: Float) {
        if (!deltaSpanPx.isFinite() || deltaSpanPx == 0f) return
        val (minD, maxD) = clampDensityBounds()
        val vw = viewportWidthPx.coerceAtLeast(1f)
        val factor = (1f + ZOOM_SENSITIVITY * deltaSpanPx / vw).coerceAtLeast(MIN_ZOOM_FACTOR)
        densityPxPerSec = (densityPxPerSec * factor).coerceIn(minD, maxD)
    }

    companion object {
        /** 指尖每滑过约 1/6 视口宽，密度相对变化约 100%（deltaSpan 旁路）。 */
        const val ZOOM_SENSITIVITY = 6f
        private const val MIN_ZOOM_FACTOR = 1f / 16f
        /**
         * 速度→对数密度增益。
         * 与旧 deltaSpan 旁路在参考视口 1000px 上同阶：GAIN = ZOOM_SENSITIVITY / 1000，
         * 使 Δlog(d) ≈ 6·Δspan/vw（Δt_frame≈Δt_event 时），慢速可感知、快速更大。
         */
        internal const val SPAN_VELOCITY_LOG_GAIN = ZOOM_SENSITIVITY / 1000f
        private const val DEFAULT_VELOCITY_ELAPSED_MS = 16L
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
