package `is`.xyz.mpv.player

// 当前媒体删除状态机：只产生动作，不直接触碰 Activity、View 或删除 API。
class CurrentMediaDeleteCoordinator {
    enum class State {
        IDLE,
        PREPARING,
        STOPPING,
        WAITING_FOR_RELEASE,
        DELETING,
        SUCCEEDED,
        RECOVERING,
        RESTORING,
        DESTROYED,
    }

    data class Snapshot(
        val uri: String,
        val positionMs: Long,
        val durationMs: Long,
        val wasPlaying: Boolean,
    )

    sealed class Effect {
        data class Prepare(val sessionId: Long) : Effect()
        data class Stop(val sessionId: Long) : Effect()
        data class Delete(val sessionId: Long, val snapshot: Snapshot) : Effect()
        data class Recover(val sessionId: Long, val snapshot: Snapshot) : Effect()
        data class Restore(val sessionId: Long, val snapshot: Snapshot) : Effect()
        data class Success(val sessionId: Long, val uri: String) : Effect()
    }

    @Volatile
    var state: State = State.IDLE
        private set

    private var nextSessionId = 0L
    private var activeSessionId = 0L
    private var activeSnapshot: Snapshot? = null
    private var activePathReleasedDuringPreparation = false

    val shouldSuppressHistoryWrite: Boolean
        @Synchronized get() = state != State.IDLE

    // mpv 在 stop 后可能先发 shutdown；删除会话未结束前不能让 Activity 提前退出。
    val shouldHoldShutdown: Boolean
        @Synchronized get() = state != State.IDLE && state != State.DESTROYED

    @Synchronized
    fun confirm(snapshot: Snapshot): Effect? {
        if (state != State.IDLE || snapshot.uri.isBlank()) return null
        activeSessionId = ++nextSessionId
        activeSnapshot = snapshot
        activePathReleasedDuringPreparation = false
        state = State.PREPARING
        return Effect.Prepare(activeSessionId)
    }

    @Synchronized
    fun onPreparationCompleted(sessionId: Long): Effect? {
        if (!isActiveSession(sessionId) || state != State.PREPARING) return null
        if (activePathReleasedDuringPreparation) return beginDelete(sessionId)
        state = State.STOPPING
        return Effect.Stop(sessionId)
    }

    @Synchronized
    fun onEndFile(sessionId: Long, activePathReleased: Boolean): Effect? {
        if (!isActiveSession(sessionId)) return null
        if (state == State.PREPARING) {
            activePathReleasedDuringPreparation =
                activePathReleasedDuringPreparation || activePathReleased
            return null
        }
        if (state != State.STOPPING && state != State.WAITING_FOR_RELEASE) return null
        if (!activePathReleased) {
            state = State.WAITING_FOR_RELEASE
            return null
        }
        return beginDelete(sessionId)
    }

    @Synchronized
    fun onActivePathReleased(sessionId: Long): Effect? {
        if (!isActiveSession(sessionId) || state != State.WAITING_FOR_RELEASE) return null
        return beginDelete(sessionId)
    }

    @Synchronized
    fun onStopTimeout(sessionId: Long): Effect? {
        if (!isActiveSession(sessionId)) return null
        if (state != State.STOPPING && state != State.WAITING_FOR_RELEASE) return null
        state = State.RECOVERING
        return activeSnapshot?.let { Effect.Recover(sessionId, it) }
    }

    @Synchronized
    fun onPreparationFailed(sessionId: Long): Boolean {
        if (!isActiveSession(sessionId) || state != State.PREPARING) return false
        state = State.IDLE
        activeSnapshot = null
        activePathReleasedDuringPreparation = false
        return true
    }

    @Synchronized
    fun onStopRejected(sessionId: Long): Snapshot? {
        if (!isActiveSession(sessionId) || (state != State.STOPPING && state != State.WAITING_FOR_RELEASE)) return null
        val snapshot = activeSnapshot
        activeSnapshot = null
        state = State.IDLE
        return snapshot
    }

    @Synchronized
    fun onDeleteFinished(sessionId: Long, success: Boolean): Effect? {
        if (!isActiveSession(sessionId) || state != State.DELETING) return null
        val snapshot = activeSnapshot ?: return null
        return if (success) {
            state = State.SUCCEEDED
            Effect.Success(sessionId, snapshot.uri)
        } else {
            state = State.RECOVERING
            Effect.Recover(sessionId, snapshot)
        }
    }

    @Synchronized
    fun onSuccessHandled(sessionId: Long): Boolean {
        if (!isActiveSession(sessionId) || state != State.SUCCEEDED) return false
        state = State.IDLE
        activeSnapshot = null
        activePathReleasedDuringPreparation = false
        return true
    }

    @Synchronized
    fun onRecoveryLoaded(sessionId: Long): Effect? {
        if (!isActiveSession(sessionId) || state != State.RECOVERING) return null
        val snapshot = activeSnapshot ?: return null
        // 精确定位和播放状态恢复尚未完成，必须继续拦截 SHUTDOWN。
        state = State.RESTORING
        return Effect.Restore(sessionId, snapshot)
    }

    @Synchronized
    fun onRecoveryRestored(sessionId: Long): Boolean {
        if (!isActiveSession(sessionId) || state != State.RESTORING) return false
        state = State.IDLE
        activeSnapshot = null
        return true
    }

    @Synchronized
    fun onRecoveryFailed(sessionId: Long): Boolean {
        if (!isActiveSession(sessionId) ||
            (state != State.RECOVERING && state != State.RESTORING)
        ) return false
        state = State.IDLE
        activeSnapshot = null
        return true
    }

    @Synchronized
    fun destroy() {
        state = State.DESTROYED
        activeSnapshot = null
        activePathReleasedDuringPreparation = false
    }

    private fun beginDelete(sessionId: Long): Effect? {
        val snapshot = activeSnapshot ?: return null
        activePathReleasedDuringPreparation = false
        state = State.DELETING
        return Effect.Delete(sessionId, snapshot)
    }

    private fun isActiveSession(sessionId: Long): Boolean =
        sessionId != 0L && sessionId == activeSessionId && state != State.DESTROYED
}
