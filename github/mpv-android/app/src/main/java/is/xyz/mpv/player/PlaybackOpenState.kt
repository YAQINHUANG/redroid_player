package `is`.xyz.mpv.player

import `is`.xyz.mpv.MPVLib.MpvEvent

/** Consumed in native event order. START_FILE alone only means the attempt began. */
internal class PlaybackOpenState {
    private var loading = false
    private var loaded = false
    private var ready = false
    private var endReason: Int? = null
    private var failed = false

    @Synchronized
    fun onStartFile() {
        loading = true
        loaded = false
        ready = false
        endReason = null
        failed = false
    }

    @Synchronized
    fun onFileLoaded() {
        if (loading) loaded = true
    }

    @Synchronized
    fun onPlaybackRestart() {
        if (loading && loaded) ready = true
    }

    @Synchronized
    fun onEndFile(reason: Int): PlaybackFailureNotice.Phase? {
        loading = false
        if (failed) return null
        endReason = reason
        if (reason != MpvEvent.MPV_END_FILE_REASON_ERROR) return null

        val phase = if (ready) PlaybackFailureNotice.Phase.PLAYING else PlaybackFailureNotice.Phase.OPENING
        ready = false
        failed = true
        return phase
    }

    @Synchronized
    fun outcome() = Outcome(ready, endReason)

    data class Outcome(val played: Boolean, val endReason: Int?)
}
