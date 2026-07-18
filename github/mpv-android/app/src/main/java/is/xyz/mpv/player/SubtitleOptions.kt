package `is`.xyz.mpv.player

object SubtitleOptions {
    enum class Size(val scale: Double) {
        SMALL(0.8), MEDIUM(1.0), LARGE(1.5)
    }

    fun msToSeconds(ms: Int): Double = ms / 1000.0
    fun secondsToMs(sec: Double): Int = (sec * 1000.0).toInt()
}
