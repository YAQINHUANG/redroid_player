package `is`.xyz.mpv.player

/** 无音轨高倍速播放使用显示端丢帧同步，避免 audio 同步模式拖住视频时钟。 */
internal object PlaybackTimingPolicy {
    private const val DISPLAY_DROP_SYNC = "display-vdrop"
    private const val FAST_SPEED_THRESHOLD = 2.0
    private const val VERY_FAST_SPEED_THRESHOLD = 3.0

    fun videoSyncFor(speed: Double, hasAudio: Boolean, configured: String): String =
        if (!hasAudio && speed >= FAST_SPEED_THRESHOLD) DISPLAY_DROP_SYNC else configured

    fun frameDropFor(speed: Double): String =
        if (speed >= FAST_SPEED_THRESHOLD) "decoder+vo" else "vo"

    fun decoderSkipFrameFor(speed: Double, hasAudio: Boolean): String =
        when {
            hasAudio -> "default"
            speed >= VERY_FAST_SPEED_THRESHOLD -> "nonkey"
            speed >= FAST_SPEED_THRESHOLD -> "nonref"
            else -> "default"
        }

    fun hasSelectedAudio(selected: Boolean?, aid: Int?, hasAudioTrack: Boolean? = null): Boolean =
        selected ?: aid?.let { it >= 0 } ?: hasAudioTrack ?: true
}
