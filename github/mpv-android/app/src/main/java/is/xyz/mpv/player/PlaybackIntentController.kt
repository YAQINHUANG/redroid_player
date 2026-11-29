package `is`.xyz.mpv.player

/** Main-thread authority for user playback intent, temporary interruptions, and resume commands. */
internal class PlaybackIntentController {
    enum class Interruption { DIALOG, AUDIO_FOCUS }

    data class Token internal constructor(val id: Long, val kind: Interruption)
    data class Command(val media: Long, val revision: Long, val paused: Boolean)
    data class Interrupted(val token: Token, val command: Command?)

    @Volatile
    var revision = 0L
        private set
    private var media: Long? = null
    private var userPaused: Boolean? = null
    private var pauseBeforeInterruption: Boolean? = null
    private var pauseBeforeBackground: Boolean? = null
    private var backgroundPlaybackBlocked = false
    private var pending: Command? = null
    private var nextTokenId = 0L
    private val interruptions = mutableSetOf<Token>()

    fun request(media: Long, observedPaused: Boolean, paused: Boolean?): Command? {
        bind(media)
        val desired = paused ?: !(if (interruptions.isNotEmpty()) {
            userPaused ?: pauseBeforeInterruption ?: observedPaused
        } else {
            pending?.paused ?: observedPaused
        })
        userPaused = desired
        if (backgroundPlaybackBlocked) return null
        if (interruptions.isNotEmpty() && !desired) return null
        return issue(media, desired)
    }

    fun interrupt(media: Long, observedPaused: Boolean, kind: Interruption): Interrupted {
        bind(media)
        val first = interruptions.isEmpty()
        if (first) {
            pauseBeforeInterruption = userPaused ?: pending?.paused ?: observedPaused
        }
        val token = Token(++nextTokenId, kind)
        interruptions.add(token)
        return Interrupted(token, if (first) issue(media, true) else null)
    }

    fun release(media: Long, token: Token): Command? {
        bind(media)
        if (!interruptions.remove(token) || interruptions.isNotEmpty()) return null
        val shouldResume = (userPaused ?: pauseBeforeInterruption) == false
        pauseBeforeInterruption = null
        return if (shouldResume && !backgroundPlaybackBlocked) issue(media, false) else null
    }

    fun enterBackground(media: Long, observedPaused: Boolean, mayPlay: Boolean): Command? {
        bind(media)
        pauseBeforeBackground = pausedForSave(media, observedPaused)
        invalidateCommand()
        backgroundPlaybackBlocked = !mayPlay
        interruptions.removeAll { it.kind == Interruption.DIALOG }
        if (interruptions.isEmpty()) pauseBeforeInterruption = null
        return if (mayPlay && !observedPaused &&
            (userPaused == true || interruptions.isNotEmpty())
        ) issue(media, true) else null
    }

    fun enterForeground() {
        pauseBeforeBackground = null
        backgroundPlaybackBlocked = false
    }

    fun pausedForSave(media: Long, observedPaused: Boolean): Boolean =
        if (this.media != media) observedPaused
        else userPaused ?: pauseBeforeBackground ?: pauseBeforeInterruption ?: observedPaused

    fun allowsGestureResume(media: Long): Boolean {
        bind(media)
        return !backgroundPlaybackBlocked && interruptions.isEmpty() && userPaused != true
    }

    fun observePause(media: Long, observedRevision: Long, paused: Boolean): Boolean {
        if (observedRevision != revision) return false
        bind(media)
        val command = pending
        if (command != null && command.paused != paused) return false
        pending = null
        return true
    }

    fun commandUnavailable(command: Command) {
        if (command.revision == revision) pending = null
    }

    private fun bind(media: Long) {
        if (this.media == media) return
        this.media = media
        invalidateCommand()
        userPaused = null
        pauseBeforeInterruption = null
        pauseBeforeBackground = null
        // A dialog belongs to the item it opened for. A focus loss still applies to the player.
        interruptions.removeAll { it.kind == Interruption.DIALOG }
    }

    private fun invalidateCommand() {
        revision++
        pending = null
    }

    private fun issue(media: Long, paused: Boolean): Command =
        Command(media, ++revision, paused).also { pending = it }
}
