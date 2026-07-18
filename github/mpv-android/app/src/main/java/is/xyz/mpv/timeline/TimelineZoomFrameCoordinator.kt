package `is`.xyz.mpv.timeline

/**
 * 将一帧内多次 Scale 事件的间距位移累加，显示帧只消费一次，避免丢中间样本。
 */
internal class TimelineZoomFrameCoordinator {
    private var pendingDeltaSpanPx = 0f
    private var hasPending = false

    fun record(deltaSpanPx: Float) {
        if (!deltaSpanPx.isFinite()) return
        pendingDeltaSpanPx += deltaSpanPx
        hasPending = true
    }

    fun consumeFrame(): Float? {
        if (!hasPending) return null
        val delta = pendingDeltaSpanPx
        pendingDeltaSpanPx = 0f
        hasPending = false
        return delta
    }

    fun reset() {
        pendingDeltaSpanPx = 0f
        hasPending = false
    }
}
