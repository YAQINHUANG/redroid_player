package `is`.xyz.mpv.timeline

import android.content.Intent
import android.net.Uri
import `is`.xyz.mpv.MPVLib.MpvEvent
import `is`.xyz.mpv.player.HomeLaunchActivityShadow
import `is`.xyz.mpv.player.HomeLaunchMpvShadow
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [34],
    instrumentedPackages = ["is.xyz.mpv.home"],
    shadows = [HomeLaunchMpvShadow::class, HomeLaunchActivityShadow::class],
)
class Stage1PlaylistStartAuditTest {
    private fun runLaunch(
        playlist: Boolean,
        index: Int,
        reused: Boolean,
        specified: Int?,
        previous: Long?,
        later: Boolean = false,
    ) = auditScreen {
        val paths = listOf(auditPath, auditPath.replace(".mkv", "-second.mkv"))
        val uri = "file://" + paths[index]
        seed(previous, key = uri)
        useDao()
        val surface = ReflectionHelpers.getField<Any>(h.binding.player, "surfaceLifecycle")
        ReflectionHelpers.setField(surface, "attached", true)
        h.set("hasSubmittedPlayback", reused)
        val view =
            Intent(
                Intent.ACTION_VIEW,
                Uri.parse(if (playlist) "file:///storage/emulated/0/Movies/audit.m3u" else uri),
            )
        if (specified != null) view.putExtra("position", specified)
        h.call("onNewIntent", view)
        h.executor.runAll()
        drain()
        val parent = HomeLaunchMpvShadow.loadReceipts.last()
        val load = events().last { it.first() == "loadfile" }
        val nativeStart =
            load.last().takeIf { it.startsWith("start=") }?.substringAfter('=')?.toDouble()
        fun start(id: Long, path: String, pos: Double) {
            HomeLaunchMpvShadow.currentEntryId = id
            HomeLaunchMpvShadow.currentPath = path
            HomeLaunchMpvShadow.position = pos
            HomeLaunchMpvShadow.duration = 120.0
            h.activity.eventStartFile(id)
        }
        var selected = parent
        if (playlist) {
            start(parent, "/storage/emulated/0/Movies/audit.m3u", 0.0)
            h.activity.eventEndFile(parent, MpvEvent.MPV_END_FILE_REASON_REDIRECT, 900, 2)
            selected = 900L + index
        }
        // The desktop probe records native START, REDIRECT, FILE_LOADED and the first decoded
        // frame.
        val startAt = if (playlist) 0.0 else nativeStart ?: 0.0
        start(selected, paths[index], startAt)
        h.activity.eventProperty("duration/full", 120.0)
        h.activity.eventPlaybackEntry(selected, MpvEvent.MPV_EVENT_FILE_LOADED)
        join("historyQueryJob")
        h.activity.eventPlaybackEntry(selected, MpvEvent.MPV_EVENT_PLAYBACK_RESTART)
        drain()
        val applied =
            events().filter {
                it.take(2) == listOf("set", "file-local-options/start") || it.first() == "seek"
            }
        if (
            !playlist &&
                nativeStart == null &&
                applied.lastOrNull()?.take(2) == listOf("set", "file-local-options/start")
        ) {
            HomeLaunchMpvShadow.position = applied.last().last().toDouble()
        }
        if (later) {
            h.activity.eventEndFile(selected, MpvEvent.MPV_END_FILE_REASON_EOF, 0, 0)
            val other = 1 - index
            seed(30000, key = "file://" + paths[other])
            start(900L + other, paths[other], 0.0)
            h.activity.eventProperty("duration/full", 120.0)
            h.activity.eventPlaybackEntry(900L + other, MpvEvent.MPV_EVENT_FILE_LOADED)
            join("historyQueryJob")
        }
        val wanted =
            if (later) 30.0
            else specified?.takeIf { it >= 0 }?.div(1000.0) ?: previous?.div(1000.0) ?: 0.0
        println(
            "AUDIT launch playlist=$playlist index=$index reused=$reused caller=$specified old=$previous later=$later entry=$selected load=$load applied=$applied landed=" +
                HomeLaunchMpvShadow.position
        )
        positionIs(wanted)
    }

    @Test
    fun coldPlaylistHonoursExplicitStartWithSavedChild() = runLaunch(true, 0, false, 75000, 45000)

    @Test
    fun reusedPlaylistHonoursExplicitStartWithSavedChild() = runLaunch(true, 0, true, 75000, 45000)

    @Test
    fun redirectedChildWithNoHistoryHonoursExplicitStart() = runLaunch(true, 0, false, 75000, null)

    @Test
    fun secondChildSelectedOnLoadHonoursExplicitStart() = runLaunch(true, 1, false, 75000, 45000)

    @Test
    fun explicitZeroSuppressesTheSelectedChildsBookmark() = runLaunch(true, 0, false, 0, 45000)

    @Test
    fun playlistWithoutPositionRestoresChildBookmark() = runLaunch(true, 1, false, null, 45000)

    @Test
    fun aLaterChildRetainsItsOwnHistory() = runLaunch(true, 0, false, 75000, 45000, later = true)

    @Test fun directMovieKeepsPositiveCallerPosition() = runLaunch(false, 0, false, 75000, 45000)

    @Test
    fun reusedDirectMovieKeepsPositiveCallerPosition() = runLaunch(false, 0, true, 75000, 45000)

    @Test fun directMovieExplicitZeroStartsAtZero() = runLaunch(false, 0, false, 0, 45000)

    @Test fun directMovieNegativeSentinelResumesHistory() = runLaunch(false, 0, false, -1, 45000)
}
