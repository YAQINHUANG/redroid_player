package `is`.xyz.mpv.player

import android.content.Intent

/** Owns request results and the native playlist entries that can change them. */
internal class PlaybackRequestLifecycle {
    class Request(val source: Intent?, val notice: PlaybackFailureNotice.Session?) {
        internal var outcome = PlaybackOpenState.Outcome(played = false, endReason = null)
        internal var deleted = false
    }

    class Attempt internal constructor(val entryId: Long, val request: Request) {
        internal val state = PlaybackOpenState().apply { onStartFile() }
        internal var admitted = false
        internal var ended = false
    }

    data class Deletion(val operationId: Long, val attempt: Attempt)
    data class Terminal(val attempt: Attempt, val failure: PlaybackFailureNotice.Phase?)
    data class Result(val request: Request, val outcome: PlaybackOpenState.Outcome, val deleted: Boolean)
    data class Shutdown(val attempt: Attempt, val result: Result)

    private val entries = mutableMapOf<Long, Request>()
    private var selected: Request? = null
    private var attempt: Attempt? = null
    private var closed = false

    @Synchronized
    fun select(request: Request) {
        selected = request
        entries.clear()
        attempt = null
    }

    @Synchronized
    fun selected() = selected

    @Synchronized
    fun submit(request: Request, replacing: Boolean, load: () -> Long): Boolean {
        // START can already be queued when loadfile returns. Publish its receipt before handling it.
        if (closed || (replacing && selected !== request)) return false
        val entryId = load()
        if (entryId <= 0L) return false
        if (replacing) {
            entries.clear()
            attempt = null
            request.outcome = PlaybackOpenState.Outcome(played = false, endReason = null)
        }
        entries[entryId] = request
        return true
    }

    @Synchronized
    fun start(entryId: Long): Attempt? {
        val request = entries[entryId] ?: return null
        selected = request
        return Attempt(entryId, request).also {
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
        return true
    }

    @Synchronized
    fun fileLoaded(entryId: Long): Boolean {
        val now = playing()?.takeIf { it.entryId == entryId && it.admitted } ?: return false
        now.state.onFileLoaded()
        return true
    }

    @Synchronized
    fun playbackRestarted(entryId: Long): Boolean {
        val now = playing()?.takeIf { it.entryId == entryId && it.admitted } ?: return false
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
            repeat(insertedCount) { entries[insertedId + it] = now.request }
        }
        val failure = now.state.onEndFile(reason)
        now.request.outcome = now.state.outcome()
        return Terminal(now, failure)
    }

    @Synchronized
    fun recordDeletion(request: Request) {
        request.deleted = true
    }

    @Synchronized
    fun result(): Result? = selected?.let { Result(it, it.outcome, it.deleted) }

    @Synchronized
    fun resultOnShutdown(entryId: Long): Shutdown? {
        val last = attempt?.takeIf { it.entryId == entryId } ?: return null
        val result = result()?.takeIf { it.request === last.request } ?: return null
        return Shutdown(last, result)
    }

    @Synchronized
    fun claimClose(expected: Request?): Boolean {
        if (closed || selected !== expected) return false
        close()
        return true
    }

    @Synchronized
    fun close() {
        closed = true
        entries.clear()
        attempt = null
        // A notice already posted for this request can still reach its launcher during teardown.
    }
}
