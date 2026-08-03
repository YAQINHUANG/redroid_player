package `is`.xyz.mpv.player

/** Activity 前台 UI 与手势的单一状态门；播放器、历史和 MediaSession 不使用此门。 */
class ActivityUiGate {

    enum class State {
        FOREGROUND,
        BACKGROUND,
        DESTROYED,
    }

    class UiToken internal constructor(internal val generation: Long)
    class CommandToken internal constructor(internal val generation: Long)

    private var state = State.FOREGROUND
    private var generation = 0L
    private var commandGeneration = 0L

    @Synchronized
    fun onPause() {
        if (state == State.FOREGROUND) {
            state = State.BACKGROUND
            generation++
        }
    }

    @Synchronized
    fun onResume() {
        if (state == State.BACKGROUND) {
            state = State.FOREGROUND
            generation++
        }
    }

    @Synchronized
    fun onDestroy() {
        if (state != State.DESTROYED) {
            state = State.DESTROYED
            generation++
            commandGeneration++
        }
    }

    @Synchronized
    fun isForeground(): Boolean = state == State.FOREGROUND

    @Synchronized
    fun isBackground(): Boolean = state == State.BACKGROUND

    @Synchronized
    fun isDestroyed(): Boolean = state == State.DESTROYED

    @Synchronized
    fun allowsUi(): Boolean = state == State.FOREGROUND

    @Synchronized
    fun allowsGestures(): Boolean = state == State.FOREGROUND

    @Synchronized
    fun captureUiToken(): UiToken? =
        if (state == State.FOREGROUND) UiToken(generation) else null

    @Synchronized
    fun isCurrent(token: UiToken?): Boolean =
        token != null && state == State.FOREGROUND && token.generation == generation

    /** 播放器命令允许跨暂停继续，但 Activity 销毁后已排队命令必须失效。 */
    @Synchronized
    fun captureCommandToken(): CommandToken? =
        if (state == State.DESTROYED) null else CommandToken(commandGeneration)

    @Synchronized
    fun isCommandCurrent(token: CommandToken?): Boolean =
        token != null && state != State.DESTROYED && token.generation == commandGeneration
}
