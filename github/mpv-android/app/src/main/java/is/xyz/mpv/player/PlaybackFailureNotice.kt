package `is`.xyz.mpv.player

import android.os.Handler
import android.os.Looper
import `is`.xyz.mpv.R

/** A failure can arrive between visible screens. Only the first visible consumer takes it. */
internal object PlaybackFailureNotice {
    enum class Phase(val messageRes: Int) {
        OPENING(R.string.playback_open_failed),
        PLAYING(R.string.playback_interrupted_error),
    }

    private val main = Handler(Looper.getMainLooper())
    private var pending: Phase? = null
    private var visibleHome: Pair<Any, (Phase) -> Unit>? = null

    fun post(phase: Phase, isCurrent: () -> Boolean, presentInPlayer: () -> Unit) {
        // The Activity's callback queue may be cleared as it returns to Home.
        main.post {
            if (isCurrent()) {
                pending = phase
                visibleHome?.second?.let { consume(it) }
                presentInPlayer()
            }
        }
    }

    fun homeResumed(owner: Any, display: (Phase) -> Unit) {
        visibleHome = owner to display
        consume(display)
    }

    fun homePaused(owner: Any) {
        if (visibleHome?.first === owner) visibleHome = null
    }

    fun consume(display: (Phase) -> Unit) {
        val phase = pending ?: return
        pending = null
        display(phase)
    }
}
