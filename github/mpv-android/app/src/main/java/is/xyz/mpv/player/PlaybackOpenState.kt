package `is`.xyz.mpv.player

import `is`.xyz.mpv.MPVLib.MpvEvent

/** Consumed in native event order. START_FILE alone only means the attempt began. */
internal class PlaybackOpenState {
    private var loading = false
    private var loaded = false
    private var ready = false
    private var endReason: Int? = null

    @Synchronized
    fun onStartFile() {
        loading = true
        loaded = false
        ready = false
        endReason = null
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
    fun onEndFile(reason: Int) {
        loading = false
        if (reason == MpvEvent.MPV_END_FILE_REASON_ERROR) ready = false
        endReason = reason
    }

    @Synchronized
    fun outcome() = Outcome(ready, endReason)

    data class Outcome(val played: Boolean, val endReason: Int?)
}
