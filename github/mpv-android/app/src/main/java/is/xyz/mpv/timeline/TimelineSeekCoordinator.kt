package `is`.xyz.mpv.timeline

import kotlin.math.abs

sealed interface TimelineSeekAction {
    data class Fast(val timeSec: Double) : TimelineSeekAction

    data class Exact(
        val timeSec: Double,
        val restorePlayback: Boolean,
        val cancelled: Boolean = false,
    ) : TimelineSeekAction
}

class TimelineSeekCoordinator(
    private val previewIntervalMs: Long = 0L,
    private val nowMs: () -> Long = { System.nanoTime() / 1_000_000L }
) {
    private enum class Phase { IDLE, SCRUBBING, ENDING, CANCELLING, AWAITING_EXACT }

    private var phase: Phase = Phase.IDLE
    private var startTarget: Double = 0.0
    private var pendingFastTarget: Double? = null
    private var finalTarget: Double? = null
    private var lastFastTarget: Double? = null
    private var fastInFlight: Boolean = false
    private var nextFastAllowedAtMs: Long = 0L
    private var previewSuspended: Boolean = false

    val scrubbingActive: Boolean
        get() = phase != Phase.IDLE

    val canBegin: Boolean
        get() = phase != Phase.SCRUBBING && phase != Phase.AWAITING_EXACT

    internal val previewSuspendedForTest: Boolean
        get() = previewSuspended

    fun cancellationAnchor(position: Double): Double = finalTarget ?: position

    fun begin(startTimeSec: Double, pressedTarget: Double? = null) {
        if (!canBegin) return
        phase = Phase.SCRUBBING
        // Cancellation restores the last released target even while the player position lags.
        startTarget = pressedTarget ?: cancellationAnchor(startTimeSec)
        pendingFastTarget = null
        finalTarget = null
        // A new gesture replaces the pending exact target. Let the outstanding preview
        // finish before sending another command so its restart keeps the same meaning.
        if (!fastInFlight) {
            lastFastTarget = null
            nextFastAllowedAtMs = 0L
        }
        previewSuspended = false
    }

    fun move(timeSec: Double): TimelineSeekAction? {
        if (phase != Phase.SCRUBBING || previewSuspended) return null
        val now = nowMs()
        return if (!fastInFlight) {
            if (sameTarget(timeSec, lastFastTarget)) {
                pendingFastTarget = null
                null
            } else if (now < nextFastAllowedAtMs) {
                pendingFastTarget = timeSec
                null
            } else {
                startFastSeek(timeSec, now)
            }
        } else {
            pendingFastTarget = if (sameTarget(timeSec, lastFastTarget)) null else timeSec
            null
        }
    }

    fun onFastSeekFinished(): TimelineSeekAction? {
        if (!fastInFlight) return null
        fastInFlight = false
        if (previewSuspended) return null
        return when (phase) {
            Phase.SCRUBBING -> {
                val pending = pendingFastTarget
                if (pending != null && nowMs() >= nextFastAllowedAtMs) {
                    pendingFastTarget = null
                    startFastSeek(pending, nowMs())
                } else {
                    null
                }
            }
            Phase.ENDING -> {
                phase = Phase.AWAITING_EXACT
                TimelineSeekAction.Exact(finalTarget ?: startTarget, restorePlayback = true)
            }
            Phase.CANCELLING -> {
                phase = Phase.AWAITING_EXACT
                TimelineSeekAction.Exact(startTarget, restorePlayback = true, cancelled = true)
            }
            Phase.AWAITING_EXACT, Phase.IDLE -> null
        }
    }

    fun onPreviewIntervalElapsed(): TimelineSeekAction? {
        if (phase != Phase.SCRUBBING || fastInFlight || previewSuspended || nowMs() < nextFastAllowedAtMs) return null
        val pending = pendingFastTarget ?: return null
        pendingFastTarget = null
        return if (sameTarget(pending, lastFastTarget)) null else startFastSeek(pending, nowMs())
    }

    fun previewIntervalDelayMs(): Long? {
        if (phase != Phase.SCRUBBING || fastInFlight || pendingFastTarget == null || previewSuspended) return null
        return (nextFastAllowedAtMs - nowMs()).coerceAtLeast(0L)
    }

    fun end(timeSec: Double): TimelineSeekAction? {
        if (phase != Phase.SCRUBBING) return null
        finalTarget = timeSec
        pendingFastTarget = null
        previewSuspended = false
        return if (fastInFlight) {
            phase = Phase.ENDING
            null
        } else {
            phase = Phase.AWAITING_EXACT
            TimelineSeekAction.Exact(timeSec, restorePlayback = true)
        }
    }

    fun cancel(): TimelineSeekAction? {
        if (phase != Phase.SCRUBBING) return null
        finalTarget = startTarget
        pendingFastTarget = null
        previewSuspended = false
        return if (fastInFlight) {
            phase = Phase.CANCELLING
            null
        } else {
            phase = Phase.AWAITING_EXACT
            TimelineSeekAction.Exact(startTarget, restorePlayback = true, cancelled = true)
        }
    }

    fun onExactSeekFinished(keepTarget: Boolean, landedPosition: Double? = null) {
        phase = Phase.IDLE
        finalTarget = if (keepTarget) landedPosition ?: finalTarget else null
        pendingFastTarget = null
        lastFastTarget = null
        fastInFlight = false
        nextFastAllowedAtMs = 0L
        previewSuspended = false
    }

    fun onPlaybackPositionObserved() {
        if (phase == Phase.IDLE) finalTarget = null
    }

    fun suspendPreview() {
        previewSuspended = true
    }

    fun resumePreview() {
        previewSuspended = false
    }

    /**
     * 双指接管时无条件结束 Scrub；不能走 cancel，因为 cancel 会生成恢复 seek。
     */
    fun abortForDensityGesture() {
        finalTarget = null
        if (phase == Phase.IDLE) return
        phase = Phase.IDLE
        startTarget = 0.0
        pendingFastTarget = null
        lastFastTarget = null
        fastInFlight = false
        nextFastAllowedAtMs = 0L
        previewSuspended = false
    }

    private fun startFastSeek(timeSec: Double, now: Long): TimelineSeekAction.Fast {
        fastInFlight = true
        lastFastTarget = timeSec
        nextFastAllowedAtMs = now + previewIntervalMs
        return TimelineSeekAction.Fast(timeSec)
    }

    private fun sameTarget(first: Double, second: Double?): Boolean =
        second != null && abs(first - second) < 0.001
}
