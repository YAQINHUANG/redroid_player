package `is`.xyz.mpv.player

/** Main-thread authority for user playback intent, temporary interruptions, and resume commands. */
internal class PlaybackIntentController {
    enum class Interruption { DIALOG, AUDIO_FOCUS }

    data class Token internal constructor(val id: Long, val kind: Interruption)
    data class Command(
        val media: Long,
        val revision: Long,
        val paused: Boolean,
        val userRequested: Boolean,
    )
    data class Interrupted(val token: Token, val command: Command?)

    @Volatile
    var revision = 0L
        private set
    private var media: Long? = null
    private var userPaused: Boolean? = null
    private var pauseBeforeInterruption: Boolean? = null
    private var pauseBeforeBackground: Boolean? = null
    // Visibility governs command admission. Interruptions belong to the dialog/media or focus
    // owner and survive visibility changes. Background playback only carries queued user intent.
    private enum class Presentation(val canPlay: Boolean) {
        FOREGROUND(true), BACKGROUND_PLAYABLE(true), BACKGROUND_PAUSED(false), DESTROYED(false),
    }

    private var presentation = Presentation.FOREGROUND
    private var mediaEnded = false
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
        if (!presentation.canPlay || mediaEnded) return null
        if (interruptions.isNotEmpty() && !desired) return null
        return issue(media, desired, userRequested = true)
    }

    fun interrupt(media: Long, observedPaused: Boolean, kind: Interruption): Interrupted {
        bind(media)
        val first = interruptions.isEmpty()
        if (first) {
            pauseBeforeInterruption = userPaused ?: pending?.paused ?: observedPaused
        }
        val token = Token(++nextTokenId, kind)
        interruptions.add(token)
        val command = if (first && presentation.canPlay && !mediaEnded) issue(media, true) else null
        return Interrupted(token, command)
    }

    fun release(media: Long, token: Token): Command? {
        bind(media)
        if (!interruptions.remove(token) || interruptions.isNotEmpty()) return null
        val shouldResume = (userPaused ?: pauseBeforeInterruption) == false
        pauseBeforeInterruption = null
        return if (shouldResume && presentation.canPlay && !mediaEnded) issue(media, false) else null
    }

    fun enterBackground(media: Long, observedPaused: Boolean, mayPlay: Boolean): Command? {
        bind(media)
        if (presentation == Presentation.DESTROYED) return null
        val queuedUserIntent = pending?.takeIf { it.userRequested }
        pauseBeforeBackground = pausedForSave(media, observedPaused)
        invalidateCommand()
        presentation = if (mayPlay) Presentation.BACKGROUND_PLAYABLE else Presentation.BACKGROUND_PAUSED
        if (!presentation.canPlay || mediaEnded) return null
        if (interruptions.isNotEmpty()) return if (observedPaused) null else issue(media, true)
        if (queuedUserIntent != null && queuedUserIntent.paused != observedPaused) {
            return issue(media, queuedUserIntent.paused, userRequested = true)
        }
        return if (!observedPaused && userPaused == true) issue(media, true) else null
    }

    fun enterForeground() {
        if (presentation == Presentation.DESTROYED) return
        pauseBeforeBackground = null
        presentation = Presentation.FOREGROUND
    }

    fun startMedia(media: Long) = bind(media)

    fun endMedia(media: Long) {
        if (this.media != media) return
        mediaEnded = true
        invalidateCommand()
        interruptions.removeAll { it.kind == Interruption.DIALOG }
        pauseBeforeInterruption = null
    }

    fun destroy() {
        presentation = Presentation.DESTROYED
        invalidateCommand()
        interruptions.clear()
    }

    fun pausedForSave(media: Long, observedPaused: Boolean): Boolean =
        if (this.media != media) observedPaused
        else userPaused ?: pauseBeforeBackground ?: pauseBeforeInterruption ?: observedPaused

    fun allowsGestureResume(media: Long): Boolean {
        bind(media)
        return presentation == Presentation.FOREGROUND && !mediaEnded &&
            interruptions.isEmpty() && userPaused != true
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
        mediaEnded = false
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

    private fun issue(media: Long, paused: Boolean, userRequested: Boolean = false): Command =
        Command(media, ++revision, paused, userRequested).also { pending = it }
}
