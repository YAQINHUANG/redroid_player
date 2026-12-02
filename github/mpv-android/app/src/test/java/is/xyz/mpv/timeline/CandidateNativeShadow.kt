package `is`.xyz.mpv.timeline

import `is`.xyz.mpv.MPVLib
import `is`.xyz.mpv.player.HomeLaunchMpvShadow
import java.util.Collections
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements

/**
 * Retains the repository JNI fixture and records the actual item selected when the native call
 * runs.
 */
@Implements(MPVLib::class)
class CandidateNativeShadow {
    private val native = HomeLaunchMpvShadow()

    private fun pick(index: Int) {
        selected.add(HomeLaunchMpvShadow.queue.getOrNull(index))
    }

    @Implementation
    fun command(command: Array<out String>) {
        if (command.firstOrNull() == "playlist-play-index") pick(command[1].toInt())
        native.command(command)
    }

    @Implementation
    fun commandWithStatus(command: Array<out String>): Int {
        if (command.firstOrNull() == "playlist-play-index") pick(command[1].toInt())
        return native.commandWithStatus(command)
    }

    @Implementation
    fun commandAsync(command: Array<out String>, replyId: Long) =
        native.commandAsync(command, replyId)

    @Implementation
    fun loadFileWithEntryId(args: Array<out String>) = native.loadFileWithEntryId(args)

    @Implementation
    fun seekForEntry(entry: Long, epoch: Long, command: Array<out String>, reply: Long): Int {
        if (rejectNextSynchronousSeek && reply == 0L) {
            rejectNextSynchronousSeek = false
            return -12
        }
        return native.seekForEntry(entry, epoch, command, reply)
    }

    @Implementation fun playbackEntryEpoch() = native.playbackEntryEpoch()

    @Implementation
    fun getPropertyBoolean(key: String): Boolean? =
        if (key == "seeking") isSeeking else native.getPropertyBoolean(key)

    @Implementation fun getPropertyInt(key: String) = native.getPropertyInt(key)

    @Implementation fun getPropertyString(key: String) = native.getPropertyString(key)

    @Implementation fun getPropertyDouble(key: String) = native.getPropertyDouble(key)

    @Implementation
    fun setPropertyDouble(key: String, value: Double) = native.setPropertyDouble(key, value)

    @Implementation
    fun setPropertyInt(key: String, value: Int) {
        if (key == "playlist-pos") {
            pick(value)
            HomeLaunchMpvShadow.playingIndex = value
        }
    }

    @Implementation
    fun setPropertyString(key: String, value: String) = native.setPropertyString(key, value)

    @Implementation
    fun setPropertyBoolean(key: String, value: Boolean) = native.setPropertyBoolean(key, value)

    @Implementation
    fun smbSetActivePlayPath(owner: Long, uri: String?) = native.smbSetActivePlayPath(owner, uri)

    companion object {
        val selected = Collections.synchronizedList(mutableListOf<String?>())
        var isSeeking = false
        var rejectNextSynchronousSeek = false

        private var priorSingleton: MPVLib? = null

        fun reset() {
            priorSingleton = MPVLib
            __staticInitializer__()
            selected.clear()
            isSeeking = false
            rejectNextSynchronousSeek = false
        }

        fun restore() {
            priorSingleton?.let {
                org.robolectric.util.ReflectionHelpers.setStaticField(
                    MPVLib::class.java,
                    "INSTANCE",
                    it,
                )
            }
            priorSingleton = null
        }

        @JvmStatic
        @Implementation
        fun __staticInitializer__() = HomeLaunchMpvShadow.__staticInitializer__()
    }
}
