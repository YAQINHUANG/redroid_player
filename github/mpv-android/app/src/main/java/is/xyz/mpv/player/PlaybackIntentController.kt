package `is`.xyz.mpv.player

/** Main-thread authority for user playback intent, temporary interruptions, and resume commands. */
internal class PlaybackIntentController {
    enum class Interruption { DIALOG, AUDIO_FOCUS, VIDEO_SEEK }

    data class Token internal constructor(val id: Long, val kind: Interruption)
    data class Command(
        val media: Long,
        val revision: Long,
        val paused: Boolean,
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
    // owner and survive visibility changes. An explicit intent belongs to the media and survives
    // both constraints. Automatic interruption recovery only acts on release.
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
        val desired = paused ?: !(userPaused ?: pauseBeforeInterruption ?: pending?.paused ?: observedPaused)
        userPaused = desired
        if (!presentation.canPlay || mediaEnded) return null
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
        pauseBeforeBackground = pausedForSave(media, observedPaused)
        invalidateCommand()
        presentation = if (mayPlay) Presentation.BACKGROUND_PLAYABLE else Presentation.BACKGROUND_PAUSED
        return reconcileExplicitIntent(media, observedPaused)
    }

    fun enterForeground(media: Long, observedPaused: Boolean): Command? {
        bind(media)
        if (presentation == Presentation.DESTROYED) return null
        val wasBlocked = presentation == Presentation.BACKGROUND_PAUSED
        pauseBeforeBackground = null
        presentation = Presentation.FOREGROUND
        return if (wasBlocked) reconcileExplicitIntent(media, observedPaused) else null
    }

    private fun reconcileExplicitIntent(media: Long, observedPaused: Boolean): Command? {
        if (!presentation.canPlay || mediaEnded) return null
        val desired = if (interruptions.isNotEmpty()) true else userPaused
        return if (desired != null && desired != observedPaused) issue(media, desired) else null
    }

    fun startMedia(media: Long) = bind(media)

    fun endMedia(media: Long) {
        if (this.media != media) return
        mediaEnded = true
        invalidateCommand()
        interruptions.removeAll { it.kind != Interruption.AUDIO_FOCUS }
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
        // Dialogs and seek gestures belong to one item. Focus belongs to the player.
        interruptions.removeAll { it.kind != Interruption.AUDIO_FOCUS }
    }

    private fun invalidateCommand() {
        revision++
        pending = null
    }

    private fun issue(media: Long, paused: Boolean): Command =
        Command(media, ++revision, paused).also { pending = it }
}
