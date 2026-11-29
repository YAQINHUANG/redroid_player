package `is`.xyz.mpv.player

import `is`.xyz.mpv.MPVLib.MpvEvent

/** Consumed in native event order. START_FILE alone only means the attempt began. */
internal class PlaybackOpenState {
    private var loading = false
    private var loaded = false
    private var ready = false
    private var endReason: Int? = null

    fun onStartFile() {
        loading = true
        loaded = false
        ready = false
        endReason = null
    }

    fun onFileLoaded() {
        if (loading) loaded = true
    }

    fun onPlaybackRestart() {
        if (loading && loaded) ready = true
    }

    fun onEndFile(reason: Int) {
        loading = false
        if (reason == MpvEvent.MPV_END_FILE_REASON_ERROR) ready = false
        endReason = reason
    }

    fun outcome() = Outcome(ready, endReason)

    data class Outcome(val played: Boolean, val endReason: Int?)
}
