package `is`.xyz.mpv.timeline

import android.content.Intent
import android.net.Uri
import `is`.xyz.mpv.MPVLib.MpvEvent
import `is`.xyz.mpv.data.RecentPlaybackRecorder
import `is`.xyz.mpv.data.dao.ManualRecentDao
import `is`.xyz.mpv.data.entity.RecentEntity
import `is`.xyz.mpv.player.HomeLaunchActivityShadow
import `is`.xyz.mpv.player.HomeLaunchMpvShadow
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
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
class PhaseOneLaunchPositionTest {
    private val path = "/storage/emulated/0/Movies/from-intent.mkv"
    private val uri = "file://" + path

    private fun ReviewInputTransitionTest.Screen.bookmark(saved: Boolean) {
        val real = ManualRecentDao(h.activity.applicationContext)
        runBlocking {
            real.deleteByUri(uri)
            if (saved)
                real.insert(
                    RecentEntity(
                        uri = uri,
                        title = "intent file",
                        position = 45000,
                        duration = 120000,
                        lastPlayed = 1L,
                    )
                )
        }
        h.set("recentPlaybackRecorder\$delegate", lazyOf(RecentPlaybackRecorder(real)))
    }

    private fun ReviewInputTransitionTest.Screen.settleHistory() {
        runBlocking { h.value<Job?>("historyQueryJob")?.join() }
        drain()
    }

    private fun shadowID(id: Long) {
        runCatching {
            ReflectionHelpers.setStaticField(HomeLaunchMpvShadow::class.java, "currentEntryId", id)
        }
    }

    private fun openWithPosition(reuse: Boolean, requested: Int?, saved: Boolean) =
        ReviewInputTransitionTest().screen(
            paused = true,
            realVideo = true,
            synchronousThumbnails = true,
        ) {
            bookmark(saved)
            val surface = ReflectionHelpers.getField<Any>(h.binding.player, "surfaceLifecycle")
            ReflectionHelpers.setField(surface, "attached", true)
            h.set("hasSubmittedPlayback", reuse)
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(uri))
            if (requested != null) intent.putExtra("position", requested)
            h.call("onNewIntent", intent)
            h.executor.runAll()
            drain()
            val entry = HomeLaunchMpvShadow.loadReceipts.last()
            shadowID(entry)
            HomeLaunchMpvShadow.currentPath = path
            h.activity.eventStartFile(entry)
            h.activity.eventPlaybackEntry(entry, MpvEvent.MPV_EVENT_FILE_LOADED)
            settleHistory()
            val startAndSeek =
                events().mapNotNull {
                    when {
                        it.first() == "loadfile" && it.last().startsWith("start=") ->
                            "start" to it.last().substringAfter('=').toDouble()
                        it.take(2) == listOf("set", "file-local-options/start") ->
                            "start" to it.last().toDouble()
                        it.first() == "seek" && it.getOrNull(2)?.startsWith("absolute") == true ->
                            "seek" to it[1].toDouble()
                        else -> null
                    }
                }
            val wanted = requested?.let { it / 1000.0 } ?: if (saved) 45.0 else 0.0
            println(
                "LAUNCH reused=$reuse requested=$requested bookmark=$saved commands=$startAndSeek"
            )
            assertEquals(
                "effective ordered start/seek must honour the calling intent",
                wanted,
                startAndSeek.lastOrNull()?.second ?: 0.0,
                .001,
            )
        }

    @Test
    fun coldExplicitPositionTakesPrecedenceOverOlderBookmark() =
        openWithPosition(false, 75000, true)

    @Test
    fun coldExplicitEarlierPositionTakesPrecedenceOverBookmark() =
        openWithPosition(false, 15000, true)

    @Test
    fun reusedActivityHonorsExplicitPositionWithoutBookmark() = openWithPosition(true, 75000, false)

    @Test
    fun reusedActivityHonorsExplicitPositionOverBookmark() = openWithPosition(true, 75000, true)

    @Test fun coldExplicitStartWithoutBookmarkWorks() = openWithPosition(false, 75000, false)

    @Test fun coldLaunchWithoutExplicitTargetResumesBookmark() = openWithPosition(false, null, true)

    @Test
    fun reusedActivityWithoutExplicitTargetResumesBookmark() = openWithPosition(true, null, true)

    @Test fun firstOpenWithoutTargetStartsAtBeginning() = openWithPosition(false, null, false)

    private fun late(kind: String, available: String) =
        ReviewInputTransitionTest().screen(paused = true, synchronousThumbnails = true) {
            bookmark(true)
            request(2, true)
            fun availability(visible: Boolean) {
                HomeLaunchMpvShadow.currentPath = if (kind == "path" && !visible) null else path
                HomeLaunchMpvShadow.playingIndex = if (kind == "id" && !visible) -1 else 0
            }
            availability(available == "start")
            h.activity.eventStartFile(2)
            if (available == "loaded") availability(true)
            h.activity.eventPlaybackEntry(2, MpvEvent.MPV_EVENT_FILE_LOADED)
            settleHistory()
            if (available == "restart") availability(true)
            h.activity.eventPlaybackEntry(2, MpvEvent.MPV_EVENT_PLAYBACK_RESTART)
            h.activity.eventProperty("duration/full", 120.0)
            h.activity.eventProperty("time-pos/full", 0.0)
            settleHistory()
            val seeks = events().filter { it.first() == "seek" && it.getOrNull(1) == "45.0" }
            println(
                "ADMISSION missing=$kind available=$available admitted=" +
                    files.playing()?.admitted +
                    " seeks=$seeks"
            )
            assertEquals(
                "same entry with stable identity and path should recover and resume once",
                if (available == "never") 0 else 1,
                seeks.size,
            )
        }

    @Test fun identityPresentAtStartRestoresOnce() = late("id", "start")

    @Test fun identityRecoveredAtLoadedRestoresOnce() = late("id", "loaded")

    @Test fun identityRecoveredAtRestartRestoresOnce() = late("id", "restart")

    @Test fun unavailableIdentityCannotAuthorizeResume() = late("id", "never")

    @Test fun pathPresentAtStartRestoresOnce() = late("path", "start")

    @Test fun pathRecoveredAtLoadedRestoresOnce() = late("path", "loaded")

    @Test fun pathRecoveredAtRestartRestoresOnce() = late("path", "restart")

    @Test fun permanentlyUnavailablePathCannotAuthorizeResume() = late("path", "never")
}
