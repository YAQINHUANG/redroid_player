package `is`.xyz.mpv.timeline

internal class TimelineZoomFrameCoordinator {
    data class Sample(val velocityPxPerSec: Float, val elapsedMs: Long)

    private var latestVelocityPxPerSec: Float? = null
    private var lastFrameTimeMs: Long? = null

    fun record(velocityPxPerSec: Float, eventTimeMs: Long) {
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
