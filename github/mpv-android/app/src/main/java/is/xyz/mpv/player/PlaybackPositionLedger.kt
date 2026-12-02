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
        var seekDeadlineMs: Long? = null,
    )

    private data class NavigationKey(val priorMs: Long?, val deadlineMs: Long)

    private var settled: Sample? = null
    private var userConfirmed = false
    private var pending: PendingSeek? = null
    private var navigationKey: NavigationKey? = null
    private var transient: TransientSeek? = null
    private var firstPlayingPositionMs: Long? = null
    private var resumedAfterPreview = false
    private var nativeDurationMs: Long? = null

    @Synchronized
    fun mayResume() = transient == null && pending == null && navigationKey == null && !userConfirmed

    @Synchronized
    fun mayComplete(): Boolean {
        val previewFinished = transient == null || (transient == TransientSeek.ABANDONED && resumedAfterPreview)
        val phase = pending?.phase
        return previewFinished && phase != SeekPhase.AWAITING_REPLY && phase != SeekPhase.SEEKING
    }

    @Synchronized
    fun hasUserPosition() = userConfirmed

    @Synchronized
    fun isAwaitingSeek() = pending != null

    @Synchronized
    fun beforeTransientSeek(live: Sample?, seeking: Boolean) {
        snapshot(live, seeking)
        transient = TransientSeek.ACTIVE
        resumedAfterPreview = false
        firstPlayingPositionMs = null
    }

    @Synchronized
    fun abandonTransientSeek() {
        if (transient == TransientSeek.ACTIVE) transient = TransientSeek.ABANDONED
    }

    @Synchronized
    fun playbackResumed() {
        if (transient == TransientSeek.ABANDONED) resumedAfterPreview = true
    }

    @Synchronized
    fun rememberNativeDuration(durationMs: Long) {
        nativeDurationMs = durationMs
    }

    @Synchronized
    fun knownDurationMs(): Long? = nativeDurationMs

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
    fun seekAccepted(targetMs: Long, priorMs: Long?, replyId: Long? = null, seekDeadlineMs: Long? = null) {
        pending = PendingSeek(
            targetMs, priorMs, replyId, transient,
            when {
                replyId != null -> SeekPhase.AWAITING_REPLY
                seekDeadlineMs != null -> SeekPhase.AWAITING_SEEK
                else -> SeekPhase.SEEKING
            },
            seekDeadlineMs,
        )
        navigationKey = null
        transient = null
    }

    @Synchronized
    fun expectKeyboardSeek(live: Sample?, seeking: Boolean, deadlineMs: Long) {
        snapshot(live, seeking)
        navigationKey = NavigationKey(live?.positionMs ?: settled?.positionMs, deadlineMs)
    }

    @Synchronized
    fun expireUnstartedInput(nowMs: Long): Boolean {
        val key = navigationKey?.takeIf { nowMs >= it.deadlineMs }
        if (key != null) navigationKey = null
        val seek = pending?.takeIf { it.phase == SeekPhase.AWAITING_SEEK && nowMs >= (it.seekDeadlineMs ?: Long.MAX_VALUE) }
        if (seek != null) {
            transient = seek.previousTransientSeek
            pending = null
        }
        return key != null || seek != null
    }

    @Synchronized
    fun commandReplied(replyId: Long, error: Int, seekDeadlineMs: Long): Boolean {
        val seek = pending?.takeIf { it.replyId == replyId && it.phase == SeekPhase.AWAITING_REPLY }
            ?: return false
        if (error < 0) {
            transient = seek.previousTransientSeek
            pending = null
        } else {
            seek.phase = SeekPhase.AWAITING_SEEK
            seek.seekDeadlineMs = seekDeadlineMs
        }
        return true
    }

    @Synchronized
    fun seekStarted() {
        firstPlayingPositionMs = null
        val seek = pending
        if (seek?.phase == SeekPhase.AWAITING_SEEK) {
            seek.phase = SeekPhase.SEEKING
            return
        }
        navigationKey?.let { key ->
            navigationKey = null
            pending = PendingSeek(null, key.priorMs, null, transient, SeekPhase.SEEKING)
            transient = null
        }
    }

    @Synchronized
    fun transientSeekSettled(sample: Sample, committed: Boolean) {
        transient = null
        firstPlayingPositionMs = null
        pending = null
        navigationKey = null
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
