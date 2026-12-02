package `is`.xyz.mpv.timeline

import `is`.xyz.mpv.player.HomeLaunchActivityShadow
import `is`.xyz.mpv.player.HomeLaunchMpvShadow
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [34],
    instrumentedPackages = ["is.xyz.mpv.home"],
    shadows = [HomeLaunchMpvShadow::class, HomeLaunchActivityShadow::class],
)
class CandidateUnseekableBoundaryTest {
    /** A nonseekable desktop libmpv stream replies success without issuing SEEK or RESTART. */
    private fun continuePlaying(route: String, result: String, checkpoint: String) = auditScreen {
        seed(null)
        useDao()
        begin(position = 40.0)
        join("historyQueryJob")
        pauseSave()
        assertSaved(40000L, "stable starting position")
        HomeLaunchMpvShadow.trackSeekPosition = false
        when (route) {
            "session" -> media.onSeekTo(10000L)
            "bar" -> {
                beginBar(10)
                endBar()
            }
        }
        drain()
        if (route != "none") {
            assertTrue(
                "backward user seek must be dispatched: " + events(),
                events().any {
                    it.take(2) == listOf("seek", "10.0") || it.take(2) == listOf("time-pos", "10.0")
                },
            )
            sendUserReply(if (result == "reject") -12 else 0)
            if (result == "land") signalPosition(10.0)
        }
        media.onPlay()
        drain()
        progress(if (checkpoint == "eof") 119.75 else 65.0, periodic = true)
        when (checkpoint) {
            "pause" -> pauseSave()
            "exit" -> exitAndRead()
            "eof" -> end()
            else -> join("historyWriteJob")
        }
        assertSaved(
            if (checkpoint == "eof") 120000L else 65000L,
            "route=$route nativeReply=$result checkpoint=$checkpoint",
        )
    }

    @Test
    fun aNonseekableMediaSeekAllowsSubsequentPauseCheckpoint() =
        continuePlaying("session", "no-event", "pause")

    @Test
    fun aNonseekableMediaSeekAllowsSubsequentPeriodicCheckpoint() =
        continuePlaying("session", "no-event", "tick")

    @Test
    fun aNonseekableMediaSeekAllowsSubsequentExitCheckpoint() =
        continuePlaying("session", "no-event", "exit")

    @Test
    fun aNonseekableMediaSeekAllowsNaturalCompletion() =
        continuePlaying("session", "no-event", "eof")

    @Test
    fun aNonseekableSeekbarCommitAllowsSubsequentPauseCheckpoint() =
        continuePlaying("bar", "no-event", "pause")

    @Test
    fun aRejectedMediaSeekAllowsSubsequentPauseCheckpoint() =
        continuePlaying("session", "reject", "pause")

    @Test
    fun aLandedMediaSeekAllowsSubsequentPauseCheckpoint() =
        continuePlaying("session", "land", "pause")

    @Test fun aLandedSeekbarCommitAllowsNaturalCompletion() = continuePlaying("bar", "land", "eof")

    @Test
    fun ordinaryPlaybackWithoutASeekRecordsThePeriodicCheckpoint() =
        continuePlaying("none", "no-event", "tick")
}
