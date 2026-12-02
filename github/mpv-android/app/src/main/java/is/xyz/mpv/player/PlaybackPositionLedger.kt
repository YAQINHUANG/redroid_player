package `is`.xyz.mpv.player

import kotlin.math.abs

/** Owns the last stable position of one native playback attempt. */
internal class PlaybackPositionLedger {
    data class Sample(val positionMs: Long, val durationMs: Long)
    data class Snapshot(val sample: Sample, val userConfirmed: Boolean)

    private enum class SeekPhase { AWAITING_REPLY, AWAITING_SEEK, SEEKING }
    private data class PendingSeek(
        val targetMs: Long,
        val priorMs: Long?,
        val replyId: Long?,
        val hadTransientPosition: Boolean,
        var phase: SeekPhase,
    )

    private var settled: Sample? = null
    private var userConfirmed = false
    private var pending: PendingSeek? = null
    private var transient = false

    @Synchronized
    fun mayResume() = !transient && pending == null && !userConfirmed

    @Synchronized
    fun mayComplete() = !transient && pending == null

    @Synchronized
    fun isAwaitingSeek() = pending != null

    @Synchronized
    fun beforeTransientSeek(live: Sample?, seeking: Boolean) {
        snapshot(live, seeking)
        transient = true
    }

    @Synchronized
    fun seekAccepted(targetMs: Long, priorMs: Long?, replyId: Long? = null) {
        pending = PendingSeek(
            targetMs, priorMs, replyId, transient,
            if (replyId == null) SeekPhase.SEEKING else SeekPhase.AWAITING_REPLY,
        )
        transient = false
    }

    @Synchronized
    fun commandReplied(replyId: Long, error: Int): Boolean {
        val seek = pending?.takeIf { it.replyId == replyId && it.phase == SeekPhase.AWAITING_REPLY }
            ?: return false
        if (error < 0) {
            transient = seek.hadTransientPosition
            pending = null
            return true
        }
        seek.phase = SeekPhase.AWAITING_SEEK
        return false
    }

    @Synchronized
    fun seekStarted() {
        pending?.takeIf { it.phase == SeekPhase.AWAITING_SEEK }?.phase = SeekPhase.SEEKING
    }

    @Synchronized
    fun transientSeekSettled(sample: Sample, committed: Boolean) {
        transient = false
        pending = null
        settled = sample
        userConfirmed = userConfirmed || committed
    }

    @Synchronized
    fun snapshot(live: Sample?, seeking: Boolean, restarted: Boolean = false): Snapshot? {
        if (live != null && !seeking && !transient) {
            val seek = pending
            if (seek == null || hasLanded(seek, live.positionMs, restarted)) {
                if (seek != null) userConfirmed = true
                pending = null
                settled = live
            }
        }
        return settled?.let { Snapshot(it, userConfirmed) }
    }

    private fun hasLanded(seek: PendingSeek, positionMs: Long, restarted: Boolean): Boolean {
        val nearTarget = abs(positionMs - seek.targetMs) <= LANDING_TOLERANCE_MS
        val moved = positionMs != seek.priorMs
        if (restarted && seek.phase == SeekPhase.SEEKING) return moved || nearTarget
        return nearTarget && (moved || seek.targetMs == seek.priorMs)
    }

    companion object {
        const val USER_SEEK_REPLY_BASE = 0x4000000000000000L
        private const val LANDING_TOLERANCE_MS = 500L
    }
}
