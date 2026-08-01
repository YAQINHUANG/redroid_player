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
    private var lastCheckpointAtMs = 0L
    private var lastCheckpointPositionMs: Long? = null
    private var resumeEmitted = false

    init {
        require(checkpointIntervalMs > 0L)
    }

    @Synchronized
    fun startMedia(uri: String, startedAtMs: Long): Long {
        generation += 1L
        currentUri = uri
        state = State.ACTIVE
        lastCheckpointAtMs = startedAtMs
        lastCheckpointPositionMs = null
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
        resumeEmitted = true
        return when (val decision = PlaybackResumePolicy.decide(savedPositionMs, durationMs)) {
            PlaybackResumePolicy.Decision.StartFromBeginning -> null
            is PlaybackResumePolicy.Decision.ResumeAt ->
                Action.ResumeAt(forGeneration, decision.positionMs)
        }
    }

    @Synchronized
    fun onPosition(
        forGeneration: Long,
        nowMs: Long,
        positionMs: Long,
        durationMs: Long,
    ): Action? {
        if (!isActive(forGeneration)) return null
        val position = positionMs.coerceAtLeast(0L)
        if (lastCheckpointPositionMs == position) return null
        if (nowMs - lastCheckpointAtMs < checkpointIntervalMs) return null
        return write(forGeneration, nowMs, position, durationMs)
    }

    @Synchronized
    fun onPaused(
        forGeneration: Long,
        nowMs: Long,
        positionMs: Long,
        durationMs: Long,
    ): Action? {
        if (!isActive(forGeneration)) return null
        val position = positionMs.coerceAtLeast(0L)
        if (lastCheckpointPositionMs == position) return null
        return write(forGeneration, nowMs, position, durationMs)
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
            lastCheckpointAtMs = nowMs
            lastCheckpointPositionMs = positionMs.coerceAtLeast(0L)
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
    fun destroy() {
        state = State.DESTROYED
    }

    private fun write(
        forGeneration: Long,
        nowMs: Long,
        positionMs: Long,
        durationMs: Long,
    ): Action.Write {
        lastCheckpointAtMs = nowMs
        lastCheckpointPositionMs = positionMs
        return Action.Write(
            generation = forGeneration,
            positionMs = positionMs,
            durationMs = durationMs.coerceAtLeast(0L),
        )
    }

    private fun isActive(forGeneration: Long): Boolean {
        return forGeneration == generation && state == State.ACTIVE
    }

    companion object {
        const val DEFAULT_CHECKPOINT_INTERVAL_MS = 5_000L
    }
}
