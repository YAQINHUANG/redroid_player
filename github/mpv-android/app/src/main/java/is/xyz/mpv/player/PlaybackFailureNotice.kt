package `is`.xyz.mpv.player

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import java.util.UUID
import `is`.xyz.mpv.R

/** Main-thread delivery to the current playback request's player or its launching screen. */
internal object PlaybackFailureNotice {
    enum class Phase(val messageRes: Int) {
        OPENING(R.string.playback_open_failed),
        APPEND(R.string.playback_append_failed),
        PLAYING(R.string.playback_interrupted_error),
    }

    class Session internal constructor(val id: String, internal val origin: String?) {
        internal var pending: Phase? = null
    }

    class Inbox(state: Bundle?, browserReturn: Intent? = null) {
        private val id = state?.getString(STATE_INBOX)
            ?: current?.takeIf { it.id == browserReturn?.getStringExtra(EXTRA_BROWSER_SESSION) }?.origin
            ?: UUID.randomUUID().toString()

        fun tag(intent: Intent): Intent = intent.putExtra(EXTRA_ORIGIN, id)

        fun save(state: Bundle) {
            state.putString(STATE_INBOX, id)
        }

        fun resume(display: (Phase) -> Unit) {
            visible[id] = this to display
            current?.takeIf { it.origin == id }?.let { consume(it, display) }
        }

        fun pause() {
            if (visible[id]?.first === this) visible.remove(id)
        }
    }

    private const val EXTRA_ORIGIN = "is.xyz.mpv.playback_failure_origin"
    private const val EXTRA_BROWSER_SESSION = "is.xyz.mpv.browser_playback_failure_session"
    private const val STATE_INBOX = "playback_failure_inbox"
    private const val STATE_SESSION = "playback_failure_session"
    private val main = Handler(Looper.getMainLooper())
    private val visible = mutableMapOf<String, Pair<Inbox, (Phase) -> Unit>>()
    private var current: Session? = null

    fun fromLaunch(intent: Intent, state: Bundle? = null): Session? {
        val savedId = state?.getString(STATE_SESSION)
        if (state != null && current != null) return current?.takeIf { it.id == savedId }
        return Session(savedId ?: UUID.randomUUID().toString(), intent.getStringExtra(EXTRA_ORIGIN))
    }

    fun activate(session: Session?) {
        current = session
    }

    fun save(session: Session?, state: Bundle) {
        state.putString(STATE_SESSION, session?.id)
    }

    fun tagBrowserReturn(session: Session?, intent: Intent): Intent =
        if (session != null && session === current && session.origin != null) {
            intent.putExtra(EXTRA_BROWSER_SESSION, session.id)
        } else {
            intent
        }

    fun post(
        session: Session,
        phase: Phase,
        presentInPlayer: () -> Unit,
        isCurrent: () -> Boolean = { true },
    ) {
        // The Activity's UI callback queue may be cleared as it returns to its launcher.
        main.post {
            if (session !== current || !isCurrent()) return@post
            session.pending = phase
            presentInPlayer()
            visible[session.origin]?.second?.let { consume(session, it) }
        }
    }

    fun consume(session: Session, display: (Phase) -> Unit) {
        if (session !== current) return
        val phase = session.pending ?: return
        session.pending = null
        display(phase)
    }
}
