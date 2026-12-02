package `is`.xyz.mpv.player

import kotlin.math.abs

/** Owns the last stable position of one native playback attempt. */
internal class PlaybackPositionLedger {
    data class Sample(val positionMs: Long, val durationMs: Long)
    data class Snapshot(val sample: Sample, val userConfirmed: Boolean)

    private enum class SeekPhase { AWAITING_REPLY, AWAITING_SEEK, SEEKING, RESTARTED }
    private enum class TransientSeek { ACTIVE, ABANDONED }

    private data class PendingSeek(
        val targetMs: Long?,
        val priorMs: Long?,
        val replyId: Long?,
        val previousTransientSeek: TransientSeek?,
        var phase: SeekPhase,
        val keyboardDeadlineMs: Long? = null,
    )

    private var settled: Sample? = null
    private var userConfirmed = false
    private var pending: PendingSeek? = null
    private var transient: TransientSeek? = null
    private var firstPlayingPositionMs: Long? = null

    @Synchronized
    fun mayResume() = transient == null && pending == null && !userConfirmed

    @Synchronized
    fun mayComplete() = transient == null && pending == null

    @Synchronized
    fun isAwaitingSeek() = pending != null

    @Synchronized
    fun beforeTransientSeek(live: Sample?, seeking: Boolean) {
        snapshot(live, seeking)
        transient = TransientSeek.ACTIVE
        firstPlayingPositionMs = null
    }

    @Synchronized
    fun abandonTransientSeek() {
        if (transient == TransientSeek.ACTIVE) transient = TransientSeek.ABANDONED
    }

    @Synchronized
    fun awaitsPlaybackProgress() = transient == TransientSeek.ABANDONED

    @Synchronized
    fun observePlaybackProgress(live: Sample?, seeking: Boolean, playing: Boolean) {
        if (!awaitsPlaybackProgress()) return
        if (!playing || seeking) {
            firstPlayingPositionMs = null
            return
        }
        if (live == null) return
        val previous = firstPlayingPositionMs
        // A single update can still be the frame produced by the abandoned seek.
        if (previous != null && live.positionMs > previous) {
            transient = null
            firstPlayingPositionMs = null
            settled = live
        } else {
            firstPlayingPositionMs = live.positionMs
        }
    }

    @Synchronized
    fun seekAccepted(targetMs: Long, priorMs: Long?, replyId: Long? = null) {
        pending = PendingSeek(
            targetMs, priorMs, replyId, transient,
            if (replyId == null) SeekPhase.SEEKING else SeekPhase.AWAITING_REPLY,
        )
        transient = null
    }

    @Synchronized
    fun expectKeyboardSeek(live: Sample?, seeking: Boolean, deadlineMs: Long) {
        snapshot(live, seeking)
        pending = PendingSeek(null, live?.positionMs, null, transient, SeekPhase.AWAITING_SEEK, deadlineMs)
    }

    @Synchronized
    fun expireKeyboardSeek(nowMs: Long): Boolean {
        val deadline = pending?.keyboardDeadlineMs ?: return false
        if (nowMs < deadline) return false
        pending = null
        return true
    }

    @Synchronized
    fun commandReplied(replyId: Long, error: Int): Boolean {
        val seek = pending?.takeIf { it.replyId == replyId && it.phase == SeekPhase.AWAITING_REPLY }
            ?: return false
        if (error < 0) {
            transient = seek.previousTransientSeek
            pending = null
            return true
        }
        seek.phase = SeekPhase.AWAITING_SEEK
        return false
    }

    @Synchronized
    fun seekStarted() {
        firstPlayingPositionMs = null
        pending?.takeIf { it.phase == SeekPhase.AWAITING_SEEK }?.let {
            it.phase = SeekPhase.SEEKING
            if (it.keyboardDeadlineMs != null) transient = null
        }
    }

    @Synchronized
    fun transientSeekSettled(sample: Sample, committed: Boolean) {
        transient = null
        firstPlayingPositionMs = null
        pending = null
        settled = sample
        userConfirmed = userConfirmed || committed
    }

    @Synchronized
    fun snapshot(live: Sample?, seeking: Boolean, restarted: Boolean = false): Snapshot? {
        val seek = pending
        if (restarted && seek?.phase == SeekPhase.SEEKING) seek.phase = SeekPhase.RESTARTED
        if (live != null && !seeking && transient == null) {
            if (seek == null || hasLanded(seek, live.positionMs)) {
                if (seek != null) userConfirmed = true
                pending = null
                settled = live
            }
        }
        return settled?.let { Snapshot(it, userConfirmed) }
    }

    private fun hasLanded(seek: PendingSeek, positionMs: Long): Boolean {
        if (seek.phase == SeekPhase.AWAITING_REPLY) return false
        val target = seek.targetMs
        val moved = positionMs != seek.priorMs
        // An acknowledged seek may restart on the same keyframe it started from.
        if (seek.phase == SeekPhase.RESTARTED) return target != null || moved
        return target != null && abs(positionMs - target) <= LANDING_TOLERANCE_MS &&
            (moved || target == seek.priorMs)
    }

    companion object {
        const val USER_SEEK_REPLY_BASE = 0x4000000000000000L
        private const val LANDING_TOLERANCE_MS = 500L
    }
}
