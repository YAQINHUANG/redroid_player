package `is`.xyz.mpv.timeline

/**
 * 同一显示帧内多次 Scale 事件只保留最新速度样本，帧消费时带上帧间隔。
 * 生产热路径：速度 API；禁止再累加 deltaSpan。
 */
internal class TimelineZoomFrameCoordinator {
    data class Sample(val velocityPxPerSec: Float, val elapsedMs: Long)

    private var latestVelocityPxPerSec: Float? = null
    private var lastFrameTimeMs: Long? = null

    fun record(velocityPxPerSec: Float, eventTimeMs: Long) {
        if (!velocityPxPerSec.isFinite()) return
        latestVelocityPxPerSec = velocityPxPerSec
        if (lastFrameTimeMs == null) lastFrameTimeMs = eventTimeMs
    }

    fun consumeFrame(frameTimeMs: Long): Sample? {
        val velocity = latestVelocityPxPerSec ?: return null
        latestVelocityPxPerSec = null
        val previous = lastFrameTimeMs ?: frameTimeMs
        val elapsed = (frameTimeMs - previous).coerceIn(1L, MAX_FRAME_INTERVAL_MS)
        lastFrameTimeMs = frameTimeMs
        return Sample(velocity, elapsed)
    }

    fun reset() {
        latestVelocityPxPerSec = null
        lastFrameTimeMs = null
    }

    private companion object {
        const val MAX_FRAME_INTERVAL_MS = 33L
    }
}
