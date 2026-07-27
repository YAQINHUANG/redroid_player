package `is`.xyz.mpv.player

import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/** 跨 mpv 回调线程与主线程的播放会话代次门禁。 */
class TrackPreferenceSessionGate {
    private val generation = AtomicLong(0L)
    private val destroyed = AtomicBoolean(false)

    fun startNewSession(): Long {
        if (destroyed.get()) return generation.get()
        return generation.incrementAndGet()
    }

    fun currentGeneration(): Long = generation.get()

    fun isCurrent(candidate: Long): Boolean =
        !destroyed.get() && candidate == generation.get()

    fun destroy() {
        destroyed.set(true)
        generation.incrementAndGet()
    }

    fun isDestroyed(): Boolean = destroyed.get()
}
