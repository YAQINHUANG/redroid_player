package `is`.xyz.mpv.security

import android.view.Window
import java.util.WeakHashMap

/** 对单个 Window 做可嵌套、可恢复的 FLAG_SECURE 生命周期管理。 */
class SecureWindowLease private constructor(private val window: Window) : AutoCloseable {
    private var closed = false

    override fun close() {
        synchronized(LOCK) {
            if (closed) return
            closed = true
            val state = STATES[window] ?: return
            state.count--
            if (state.count == 0) {
                if (!state.wasSecure) window.clearFlags(WindowManagerFlags.SECURE)
                STATES.remove(window)
            }
        }
    }

    companion object {
        private const val FLAG_SECURE = android.view.WindowManager.LayoutParams.FLAG_SECURE
        private object WindowManagerFlags {
            const val SECURE = FLAG_SECURE
        }

        private data class State(val wasSecure: Boolean, var count: Int)
        private val LOCK = Any()
        private val STATES = WeakHashMap<Window, State>()

        fun acquire(window: Window): SecureWindowLease {
            synchronized(LOCK) {
                val state = STATES[window]
                if (state == null) {
                    STATES[window] = State(
                        wasSecure = (window.attributes.flags and FLAG_SECURE) != 0,
                        count = 1
                    )
                } else {
                    state.count++
                }
                window.addFlags(FLAG_SECURE)
            }
            return SecureWindowLease(window)
        }
    }
}
