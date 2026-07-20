package `is`.xyz.mpv.timeline

import kotlin.math.hypot

/**
 * 双指间距速度纯函数：供 StripView 热路径与单测共用。
 * 生产路径自算 span，绕过 [android.view.ScaleGestureDetector] 的 spanSlop 起手死区。
 */
internal object TimelinePinchSpanMath {
    fun fingerSpanPx(x0: Float, y0: Float, x1: Float, y1: Float): Float =
        hypot(x1 - x0, y1 - y0)

    fun spanVelocityPxPerSec(deltaSpanPx: Float, elapsedMs: Long): Float {
        if (!deltaSpanPx.isFinite() || elapsedMs <= 0L) return 0f
        return deltaSpanPx * 1_000f / elapsedMs
    }
}
