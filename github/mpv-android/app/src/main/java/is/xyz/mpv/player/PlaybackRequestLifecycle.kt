package `is`.xyz.mpv.player

import android.content.Intent

/** Owns request results and the native playlist entries that can change them. */
internal class PlaybackRequestLifecycle {
    class Request(val source: Intent?, val notice: PlaybackFailureNotice.Session?) {
        internal var outcome = PlaybackOpenState.Outcome(played = false, endReason = null)
        internal var deleted = false
        internal var explicitStart: ExplicitStart? = null
        internal val redirectedStartEntries = mutableSetOf<Long>()
    }

    data class ExplicitStart(val entryId: Long, val positionMs: Long, val requiresSeek: Boolean = false)

    class Attempt internal constructor(val entryId: Long, val entryEpoch: Long, val request: Request) {
        internal val state = PlaybackOpenState().apply { onStartFile() }
        internal val position = PlaybackPositionLedger()
        internal val explicitStart = request.explicitStart?.let {
            when {
                it.entryId == entryId -> it
                entryId in request.redirectedStartEntries -> ExplicitStart(entryId, it.positionMs, requiresSeek = true)
                else -> null
            }
        }
        internal var admitted = false
        internal var ended = false
        @Volatile internal var fileLoaded = false
        internal var restartedBeforeAdmission = false
    }

    data class Deletion(val operationId: Long, val attempt: Attempt)
    data class Terminal(val attempt: Attempt, val failure: PlaybackFailureNotice.Phase?)
    data class Result(val request: Request, val outcome: PlaybackOpenState.Outcome, val deleted: Boolean)
    enum class Submission { ACCEPTED, REJECTED, SKIPPED }

    private enum class InstanceState { RUNNING, SHUT_DOWN, CLOSED }

    private val entries = mutableMapOf<Long, Request>()
    private var selected: Request? = null
    private var attempt: Attempt? = null
    private var instanceState = InstanceState.RUNNING

    @Synchronized
    fun select(request: Request): Boolean {
        if (!acceptsPlayback()) return false
        selected = request
        entries.clear()
        attempt = null
        return true
    }

    @Synchronized
    fun selected() = selected

    @Synchronized
    fun submit(request: Request, replacing: Boolean, load: () -> Long): Submission {
        // START can already be queued when loadfile returns. Publish its receipt before handling it.
        if (!acceptsPlayback() || (replacing && selected !== request)) return Submission.SKIPPED
        val entryId = load()
        if (entryId <= 0L) return Submission.REJECTED
        if (replacing) {
            entries.clear()
            attempt = null
            request.outcome = PlaybackOpenState.Outcome(played = false, endReason = null)
        }
        entries[entryId] = request
        return Submission.ACCEPTED
    }

    @Synchronized
    fun start(entryId: Long, entryEpoch: Long = 0L): Attempt? {
        val request = entries[entryId] ?: return null
        selected = request
        return Attempt(entryId, entryEpoch, request).also {
            attempt = it
            request.outcome = it.state.outcome()
        }
    }

    @Synchronized
    fun playing() = attempt?.takeUnless { it.ended }

    @Synchronized
    fun isCurrent(expected: Attempt) = attempt === expected

    @Synchronized
    fun admit(expected: Attempt): Boolean {
        if (playing() !== expected || expected.admitted) return false
        expected.admitted = true
        if (expected.fileLoaded) expected.state.onFileLoaded()
        if (expected.restartedBeforeAdmission) expected.state.onPlaybackRestart()
        expected.request.outcome = expected.state.outcome()
        return true
    }

    @Synchronized
    fun fileLoaded(entryId: Long): Boolean {
        val now = playing()?.takeIf { it.entryId == entryId } ?: return false
        now.fileLoaded = true
        if (!now.admitted) return false
        now.state.onFileLoaded()
        return true
    }

    @Synchronized
    fun playbackRestarted(entryId: Long): Boolean {
        val now = playing()?.takeIf { it.entryId == entryId } ?: return false
        if (!now.admitted) {
            now.restartedBeforeAdmission = now.fileLoaded
            return false
        }
        now.state.onPlaybackRestart()
        now.request.outcome = now.state.outcome()
        return true
    }

    @Synchronized
    fun end(entryId: Long, reason: Int, insertedId: Long, insertedCount: Int): Terminal? {
        val now = playing()?.takeIf { it.entryId == entryId } ?: return null
        now.ended = true
        if (insertedId > 0 && insertedCount > 0) {
            entries.remove(entryId)
            val eligibleForStart = now.explicitStart?.requiresSeek == false ||
                now.request.redirectedStartEntries.remove(entryId)
            repeat(insertedCount) {
                val childId = insertedId + it
                entries[childId] = now.request
                if (eligibleForStart) now.request.redirectedStartEntries.add(childId)
            }
        }
        val failure = now.state.onEndFile(reason)
        now.request.outcome = now.state.outcome()
        return Terminal(now, failure)
    }

    @Synchronized
    fun redirectedStartFor(expected: Attempt): ExplicitStart? {
        if (playing() !== expected || !expected.admitted || !expected.fileLoaded) return null
        return expected.explicitStart?.takeIf {
            it.requiresSeek && expected.entryId in expected.request.redirectedStartEntries
        }
    }

    @Synchronized
    fun consumeRedirectedStart(expected: Attempt) {
        if (redirectedStartFor(expected) != null) expected.request.redirectedStartEntries.clear()
    }

    @Synchronized
    fun recordDeletion(request: Request) {
        request.deleted = true
    }

    @Synchronized
    fun result(): Result? = selected?.let { Result(it, it.outcome, it.deleted) }

    @Synchronized
    fun acceptsPlayback() = instanceState == InstanceState.RUNNING

    @Synchronized
    fun isInstanceShutDown() = instanceState == InstanceState.SHUT_DOWN

    /** Closes admission immediately, while the selected request remains available for the result. */
    @Synchronized
    fun onInstanceShutdown(): Boolean {
        if (!acceptsPlayback()) return false
        instanceState = InstanceState.SHUT_DOWN
        retireEntries()
        return true
    }

    @Synchronized
    fun claimClose(expected: Request?, beforeClose: () -> Unit = {}): Boolean {
        if (instanceState == InstanceState.CLOSED || selected !== expected) return false
        beforeClose()
        close()
        return true
    }

    @Synchronized
    fun close() {
        instanceState = InstanceState.CLOSED
        retireEntries()
        // A notice already posted for this request can still reach its launcher during teardown.
    }

    private fun retireEntries() {
        entries.clear()
        attempt = null
    }
}
