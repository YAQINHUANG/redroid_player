package `is`.xyz.mpv.timeline

/**
 * 胶片缩略图缩放几何：在目标框内保持源宽高比（fitInside / fitCenter），
 * 等价 ImageView.ScaleType.FIT_CENTER，禁止 stretch 填满。
 */
object FilmstripBitmapFit {
    data class Size(val width: Int, val height: Int)

    data class Rect(
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float
    ) {
        val width: Float get() = right - left
        val height: Float get() = bottom - top
    }

    /**
     * 将源尺寸等比缩放到不超过 [maxW]×[maxH] 的最大内接矩形。
     * 未知比例时调用方应传入 bitmap 自身宽高。
     */
    fun fitInsideSize(srcW: Int, srcH: Int, maxW: Int, maxH: Int): Size {
        require(srcW > 0 && srcH > 0 && maxW > 0 && maxH > 0)
        val scale = minOf(maxW.toFloat() / srcW, maxH.toFloat() / srcH)
        val w = (srcW * scale).toInt().coerceAtLeast(1)
        val h = (srcH * scale).toInt().coerceAtLeast(1)
        return Size(w, h)
    }

    /** 在目标矩形内居中放置保持宽高比的目标区（letterbox / pillarbox）。 */
    fun fitCenter(
        srcW: Int,
        srcH: Int,
        dstLeft: Float,
        dstTop: Float,
        dstRight: Float,
        dstBottom: Float
    ): Rect {
        require(srcW > 0 && srcH > 0)
        val dstW = (dstRight - dstLeft).coerceAtLeast(1f)
        val dstH = (dstBottom - dstTop).coerceAtLeast(1f)
        val scale = minOf(dstW / srcW, dstH / srcH)
        val outW = srcW * scale
        val outH = srcH * scale
        val left = dstLeft + (dstW - outW) / 2f
        val top = dstTop + (dstH - outH) / 2f
        return Rect(left, top, left + outW, top + outH)
    }
}
