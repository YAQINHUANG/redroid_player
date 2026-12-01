package `is`.xyz.mpv.timeline

import android.content.Intent
import android.net.Uri
import `is`.xyz.mpv.MPVLib.MpvEvent
import `is`.xyz.mpv.data.RecentPlaybackRecorder
import `is`.xyz.mpv.data.dao.RecentDao
import `is`.xyz.mpv.data.entity.RecentEntity
import `is`.xyz.mpv.player.HomeLaunchActivityShadow
import `is`.xyz.mpv.player.HomeLaunchMpvShadow
import `is`.xyz.mpv.player.PlaybackRequestLifecycle
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.CopyOnWriteArrayList

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], instrumentedPackages = ["is.xyz.mpv.home"],
    shadows = [HomeLaunchMpvShadow::class, HomeLaunchActivityShadow::class])
class ReviewEntryPathTest {
    private val first = "/storage/emulated/0/Movies/short-first.mkv"
    private val second = "/storage/emulated/0/Movies/switch-second.mkv"
    private val firstUri = "file://"+first
    private val secondUri = "file://"+second
    private class Records(private val secondUri: String) : RecentDao {
        val reads = CopyOnWriteArrayList<String>()
        override suspend fun getByUri(uri: String): RecentEntity? {
            reads.add(uri)
            return if (uri == secondUri) RecentEntity(uri=uri,title="B",position=45_000,duration=121_000,lastPlayed=1) else null
        }
        override suspend fun getRecent(limit: Int): List<RecentEntity> = emptyList()
        override suspend fun deleteByUri(uri: String) = 0
        override suspend fun insert(item: RecentEntity) = 1L
    }
    private fun ReviewInputTransitionTest.Screen.setupPlaylist(): Records {
        val records = Records(secondUri)
        h.set("recentPlaybackRecorder\$delegate", lazyOf(RecentPlaybackRecorder(records)))
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(firstUri))
        h.activity.intent = intent
        val owner = PlaybackRequestLifecycle.Request(intent, null)
        assertTrue(files.select(owner))
        for (id in listOf(2L, 3L)) {
            assertEquals(PlaybackRequestLifecycle.Submission.ACCEPTED, files.submit(owner, false) { id })
        }
        HomeLaunchMpvShadow.queue.addAll(listOf(first, second))
        HomeLaunchMpvShadow.playlistEntryIds.putAll(mapOf(0 to 2L, 1 to 3L))
        return records
    }
    private fun ReviewInputTransitionTest.Screen.waitForHistory() {
        runBlocking { h.value<Job?>("historyQueryJob")?.join() }
        drain()
    }
    private fun starts(backlogged: Boolean, assertQueries: Boolean) =
        ReviewInputTransitionTest().screen(paused=true,synchronousThumbnails=true) {
            val records = setupPlaylist()
            HomeLaunchMpvShadow.playingIndex = if (backlogged) 1 else 0
            HomeLaunchMpvShadow.currentPath = if (backlogged) second else first
            h.activity.eventStartFile(2)
            h.activity.eventPlaybackEntry(2, MpvEvent.MPV_EVENT_FILE_LOADED)
            waitForHistory()
            val earlyReads = records.reads.toList()
            val earlySeeks = events().filter { it.first() == "seek" }
            h.activity.eventPlaybackEntry(2, MpvEvent.MPV_EVENT_PLAYBACK_RESTART)
            h.activity.eventEndFile(2, MpvEvent.MPV_END_FILE_REASON_EOF, 0, 0)
            HomeLaunchMpvShadow.playingIndex = 1
            HomeLaunchMpvShadow.currentPath = second
            h.activity.eventStartFile(3)
            h.activity.eventPlaybackEntry(3, MpvEvent.MPV_EVENT_FILE_LOADED)
            waitForHistory()
            val seeks = events().filter { it.first() == "seek" }
            println("ENTRY_PATH delayed=$backlogged readsBeforeEnd=$earlyReads seeksBeforeEnd=$earlySeeks allSeeks=$seeks")
            assertTrue("B still gets its legitimate resume", secondUri in records.reads && seeks.lastOrNull()?.get(1) == "45.0")
            if (assertQueries) assertFalse("A receipt read B's resume record: $earlyReads", secondUri in earlyReads)
            else assertTrue("A receipt submitted B's 45 s resume before B START: $earlySeeks", earlySeeks.isEmpty())
        }

    @Test fun timelyFirstStartReadsOnlyItsOwnHistory() = starts(false, true)
    @Test fun queuedFirstStartCannotReadLaterEntryHistory() = starts(true, true)
    @Test fun timelyFirstLoadedDoesNotEmitSecondEntryResume() = starts(false, false)
    @Test fun queuedFirstLoadedCannotEmitSecondEntryResume() = starts(true, false)

    private fun latePath(initiallyAvailable: Boolean, repeatLoaded: Boolean) =
        ReviewInputTransitionTest().screen(paused=true,synchronousThumbnails=true) {
            val records = setupPlaylist()
            HomeLaunchMpvShadow.playingIndex = 1
            HomeLaunchMpvShadow.currentPath = if (initiallyAvailable) second else null
            h.activity.eventStartFile(3)
            HomeLaunchMpvShadow.currentPath = second
            h.activity.eventPlaybackEntry(3, MpvEvent.MPV_EVENT_FILE_LOADED)
            waitForHistory()
            if (repeatLoaded) {
                h.activity.eventPlaybackEntry(3, MpvEvent.MPV_EVENT_FILE_LOADED)
                waitForHistory()
            }
            val seeks = events().filter { it.first() == "seek" }
            println("LATE_PATH atStart=$initiallyAvailable duplicateLoaded=$repeatLoaded reads="+records.reads+" seeks=$seeks")
            assertEquals("restore current B when its path is available at FILE_LOADED",
                listOf(listOf("seek", "45.0", "absolute+exact")), seeks)
        }
    @Test fun pathAvailableAtStartRestoresOnLoaded() = latePath(true, false)
    @Test fun pathAppearingBeforeLoadedCanStillRestore() = latePath(false, false)
    @Test fun aSecondLoadedDoesNotDuplicateNormalResume() = latePath(true, true)
    @Test fun latePathCanRecoverWithRepeatedLoaded() = latePath(false, true)
}
