package `is`.xyz.mpv.player

// 播放检查点调度器：只产生动作，不直接访问历史存储或播放器。
class PlaybackCheckpointController(
    private val checkpointIntervalMs: Long = DEFAULT_CHECKPOINT_INTERVAL_MS,
) {
    sealed class Action {
        data class Write(
            val generation: Long,
            val positionMs: Long,
            val durationMs: Long,
        ) : Action()

        data class ResumeAt(
            val generation: Long,
            val positionMs: Long,
        ) : Action()

        data class Completed(
            val generation: Long,
            val durationMs: Long,
        ) : Action()
    }

    enum class EndReason { EOF, STOP, DELETE, SWITCH }

    private enum class State { ACTIVE, DELETING, ENDED, DESTROYED }

    private var generation = 0L
    private var currentUri: String? = null
    private var state: State = State.ENDED
    private data class ScheduledWrite(val action: Action.Write, val atMs: Long)
    private var startedAtMs = 0L
    private var lastSaved: ScheduledWrite? = null
    private val pendingWrites = mutableListOf<ScheduledWrite>()
    private var resumeEmitted = false

    init {
        require(checkpointIntervalMs > 0L)
    }

    @Synchronized
    fun startMedia(uri: String, startedAtMs: Long): Long {
        generation += 1L
        currentUri = uri
        state = State.ACTIVE
        this.startedAtMs = startedAtMs
        lastSaved = null
        pendingWrites.clear()
        resumeEmitted = false
        return generation
    }

    @Synchronized
    fun currentUri(forGeneration: Long): String? {
        return if (forGeneration == generation) currentUri else null
    }

    @Synchronized
    fun isCurrent(forGeneration: Long): Boolean = forGeneration == generation

    @Synchronized
    fun onLoaded(
        forGeneration: Long,
        savedPositionMs: Long,
        durationMs: Long,
    ): Action? {
        if (!isActive(forGeneration) || resumeEmitted) return null
        return when (val decision = PlaybackResumePolicy.decide(savedPositionMs, durationMs)) {
            PlaybackResumePolicy.Decision.StartFromBeginning -> null
            is PlaybackResumePolicy.Decision.ResumeAt -> {
                resumeEmitted = true
                Action.ResumeAt(forGeneration, decision.positionMs)
            }
        }
    }

    @Synchronized
    fun onResumeRejected(forGeneration: Long) {
        if (isActive(forGeneration)) resumeEmitted = false
    }

    @Synchronized
    fun isPeriodicWriteDue(forGeneration: Long, nowMs: Long): Boolean {
        val last = pendingWrites.lastOrNull() ?: lastSaved
        return isActive(forGeneration) && nowMs - (last?.atMs ?: startedAtMs) >= checkpointIntervalMs
    }

    @Synchronized
    fun onPosition(
        forGeneration: Long,
        nowMs: Long,
        positionMs: Long,
        durationMs: Long,
    ): Action? {
        if (!isPeriodicWriteDue(forGeneration, nowMs)) return null
        return write(forGeneration, nowMs, positionMs, durationMs)
    }

    @Synchronized
    fun onPaused(
        forGeneration: Long,
        nowMs: Long,
        positionMs: Long,
        durationMs: Long,
    ): Action? {
        if (!isActive(forGeneration)) return null
        return write(forGeneration, nowMs, positionMs, durationMs)
    }

    @Synchronized
    fun onExit(
        forGeneration: Long,
        nowMs: Long,
        positionMs: Long,
        durationMs: Long,
    ): Action? {
        return onPaused(forGeneration, nowMs, positionMs, durationMs)
    }

    @Synchronized
    fun onEnded(
        forGeneration: Long,
        reason: EndReason,
        positionMs: Long,
        durationMs: Long,
        nowMs: Long,
    ): Action? {
        if (!isActive(forGeneration)) return null
        state = State.ENDED
        return if (reason == EndReason.EOF && durationMs > 0L) {
            Action.Completed(forGeneration, durationMs)
        } else {
            null
        }
    }

    @Synchronized
    fun onDeleteStarted(forGeneration: Long) {
        if (isActive(forGeneration)) state = State.DELETING
    }

    @Synchronized
    fun onDeleteAborted(forGeneration: Long) {
        if (forGeneration == generation && state == State.DELETING) state = State.ACTIVE
    }

    @Synchronized
    fun destroy() {
        state = State.DESTROYED
    }

    @Synchronized
    fun onWriteFinished(action: Action.Write, saved: Boolean) {
        if (action.generation != generation) return
        val pending = pendingWrites.firstOrNull { it.action === action } ?: return
        pendingWrites.remove(pending)
        if (saved) lastSaved = pending
    }

    private fun write(
        forGeneration: Long,
        nowMs: Long,
        positionMs: Long,
        durationMs: Long,
    ): Action.Write? {
        if (positionMs < 0L || (positionMs == 0L && durationMs <= 0L)) return null
        val action = Action.Write(
            generation = forGeneration,
            positionMs = positionMs,
            durationMs = durationMs.coerceAtLeast(0L),
        )
        if ((pendingWrites.lastOrNull() ?: lastSaved)?.action == action) return null
        pendingWrites.add(ScheduledWrite(action, nowMs))
        return action
    }

    private fun isActive(forGeneration: Long): Boolean {
        return forGeneration == generation && state == State.ACTIVE
    }

    companion object {
        const val DEFAULT_CHECKPOINT_INTERVAL_MS = 5_000L
    }
}
