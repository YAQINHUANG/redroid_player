package `is`.xyz.mpv.timeline

import android.content.Intent
import android.net.Uri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import `is`.xyz.mpv.MPVActivity
import `is`.xyz.mpv.MPVLib.MpvEvent
import `is`.xyz.mpv.data.RecentPlaybackRecorder
import `is`.xyz.mpv.data.dao.RecentDao
import `is`.xyz.mpv.data.entity.RecentEntity
import `is`.xyz.mpv.player.HomeLaunchActivityShadow
import `is`.xyz.mpv.player.HomeLaunchMpvShadow
import java.time.Duration
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], instrumentedPackages = ["is.xyz.mpv.home"],
    shadows = [HomeLaunchMpvShadow::class, HomeLaunchActivityShadow::class])
class ReviewDeferredHistoryEffectsTest {
    @Test fun completionWritingInTheBackgroundSurvivesPlayerDestruction() = auditScreen {
        seed(45_000)
        val real = dao()
        val entered = CountDownLatch(1)
        val release = CompletableDeferred<Unit>()
        useDao(object : RecentDao by real {
            override suspend fun insert(item: RecentEntity): Long {
                entered.countDown()
                release.await()
                return real.insert(item)
            }
        })
        begin()
        join("historyQueryJob")
        progress(119.75)
        h.activity.eventEndFile(2, MpvEvent.MPV_END_FILE_REASON_EOF, 0, 0)
        val write = h.value<Job>("historyWriteJob")
        try {
            assertTrue(entered.await(3, TimeUnit.SECONDS))
            ReflectionHelpers.getField<androidx.savedstate.SavedStateRegistryController>(
                h.activity, "mSavedStateRegistryController",
            ).performRestore(null)
            ReflectionHelpers.getField<androidx.fragment.app.FragmentController>(h.activity, "mFragments")
                .attachHost(null)
            (h.activity.lifecycle as LifecycleRegistry).handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
            ReflectionHelpers.getField<LifecycleRegistry>(h.activity, "mFragmentLifecycleRegistry")
                .handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
            h.call("onDestroy")
        } finally {
            release.complete(Unit)
        }
        runBlocking { write.join() }
        assertEquals(120_000L to 120_000L, saved())
    }

    private val fixture = ReviewInputTransitionTest()
    private val path = "/storage/emulated/0/Movies/review-B.mkv"
    private val uri = "file://" + path
    private class Records : RecentDao {
        val rows = ConcurrentHashMap<String, RecentEntity>()
        override suspend fun insert(item: RecentEntity): Long { rows[item.uri] = item; return 1 }
        override suspend fun getRecent(limit: Int) = rows.values.toList().take(limit)
        override suspend fun getByUri(uri: String) = rows[uri]
        override suspend fun deleteByUri(uri: String) = if (rows.remove(uri) == null) 0 else 1
    }
    private fun ReviewInputTransitionTest.Screen.finishAdmission(fallback: Boolean) {
        if (!fallback) {
            HomeLaunchMpvShadow.queue.add("second.mkv")
            HomeLaunchMpvShadow.playingIndex = 1
        }
        repeat(if (fallback) 25 else 4) { main.idleFor(Duration.ofMillis(55)); drain() }
        assertTrue("entry should be admitted", files.playing()!!.admitted)
        runBlocking { h.value<Job>("historyQueryJob").join() }
        drain()
    }
    private fun ReviewInputTransitionTest.Screen.installRecords() : Records {
        val records = Records()
        records.rows[uri] = RecentEntity(uri=uri,title="review B",position=45_000,duration=120_000,lastPlayed=1)
        h.set("recentPlaybackRecorder\$delegate",lazyOf(RecentPlaybackRecorder(records)))
        return records
    }
    private fun resume(early: Boolean, fallback: Boolean, duplicate: Boolean = false, wrongEntry: Boolean = false) =
        fixture.screen(paused=true, synchronousThumbnails=true) {
            installRecords()
            HomeLaunchMpvShadow.currentPath = path
            playlistStartsWhileIncomplete()
            val entry = if (wrongEntry) 999L else 2L
            fun loaded() = h.activity.eventPlaybackEntry(entry, MpvEvent.MPV_EVENT_FILE_LOADED)
            if (early) { loaded(); drain() }
            finishAdmission(fallback)
            assertEquals("real history lookup must find the saved checkpoint", 45_000L, h.value<RecentEntity>("pendingHistory").position)
            if (!early || duplicate) loaded()
            drain()
            val seeks = events().filter { it.first() == "seek" }
            val expected = if (wrongEntry) emptyList() else listOf(listOf("seek","45.0","absolute+exact"))
            assertEquals("history seeks for entry B, early=" + early + " fallback=" + fallback, expected, seeks)
            if (!wrongEntry) positionIs(45.0)
        }
    @Test fun selectionRestoresHistoryWhenLoadedAfterAdmission() = resume(false,false)
    @Test fun fallbackRestoresHistoryWhenLoadedAfterAdmission() = resume(false,true)
    @Test fun earlyFileLoadedRestoresHistoryOnSelection() = resume(true,false)
    @Test fun earlyFileLoadedRestoresHistoryOnFallback() = resume(true,true)
    @Test fun repeatedFileLoadedResumesOnlyOnce() = resume(true,false,duplicate=true)
    @Test fun unrelatedFileLoadedCannotResumeSelection() = resume(true,false,wrongEntry=true)

    private fun outgoingHistory(closeFirst: Boolean) = fixture.screen(paused=true, synchronousThumbnails=true) {
        val records = installRecords()
        val oldPath = "/storage/emulated/0/Movies/review-A.mkv"
        val oldUri = "file://" + oldPath
        records.rows[oldUri] = RecentEntity(uri=oldUri,title="review A",position=12_000,duration=120_000,lastPlayed=1)
        h.call("beginHistorySession", oldPath)
        runBlocking { h.value<Job>("historyQueryJob").join() }
        drain()
        if (closeFirst) h.activity.eventEndFile(1,2,0,0)
        HomeLaunchMpvShadow.currentPath = path
        HomeLaunchMpvShadow.queue.add("first.mkv")
        h.call("beginPendingPlaylistStart", 1)
        request(2, true)
        // Native emits END(A) before START(B). Selecting B can precede both callbacks.
        if (!closeFirst) h.activity.eventEndFile(1,2,0,0)
        h.activity.eventStartFile(2)
        assertFalse(files.playing()!!.admitted)
        h.activity.eventProperty("duration/full",240.0)
        h.activity.eventProperty("time-pos/full",81.0)
        h.activity.eventProperty("pause",true)
        runBlocking { h.value<Job?>("historyWriteJob")?.join() }
        drain()
        assertEquals("A must not receive B's first checkpoint; rows=" + records.rows,12_000L,records.rows[oldUri]!!.position)
    }
    @Test fun pendingEntryCannotOverwriteOutgoingHistoryAfterEndFile() = outgoingHistory(true)
    @Test fun outgoingEndAfterNewSelectionCannotPutNewPositionInOldHistory() = outgoingHistory(false)

    private fun browserReplacement(redirectBeforeProperties: Boolean) = fixture.screen(paused=true,realVideo=true,synchronousThumbnails=true) {
        val records = installRecords()
        val oldPath = "/storage/emulated/0/Movies/review-A.mkv"
        val oldUri = "file://" + oldPath
        records.rows[oldUri] = RecentEntity(uri=oldUri,title="review A",position=12_000,duration=120_000,lastPlayed=1)
        h.activity.intent = Intent(Intent.ACTION_VIEW,Uri.parse(oldUri))
        h.set("hasSubmittedPlayback", true)
        h.call("beginHistorySession", oldPath)
        runBlocking { h.value<Job>("historyQueryJob").join() }
        drain()
        val surface = ReflectionHelpers.getField<Any>(h.binding.player, "surfaceLifecycle")
        ReflectionHelpers.setField(surface,"attached",true)
        val replacement = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "video/*"
            putParcelableArrayListExtra(Intent.EXTRA_STREAM,arrayListOf(Uri.parse("file:///storage/emulated/0/Movies/first.mkv"),Uri.parse(uri)))
            putExtra(MPVActivity.EXTRA_PLAYLIST_START_INDEX,1)
            putExtra(MPVActivity.EXTRA_FOREGROUND_PLAYBACK_REQUEST,true)
        }
        h.call("onNewIntent",replacement)
        h.executor.runAll(); drain()
        assertTrue("browser intent must submit a memory playlist: " + events(),events().any { it.first()=="loadfile" && it[1].startsWith("memory://") })
        val receipt = HomeLaunchMpvShadow.loadReceipts.last()
        h.activity.eventEndFile(1,MpvEvent.MPV_END_FILE_REASON_STOP,0,0)
        HomeLaunchMpvShadow.queue.add("first.mkv")
        HomeLaunchMpvShadow.currentPath = path
        HomeLaunchMpvShadow.currentEntryId = receipt
        h.activity.eventStartFile(receipt)
        if (redirectBeforeProperties) {
            h.activity.eventEndFile(receipt,MpvEvent.MPV_END_FILE_REASON_REDIRECT,900L,2)
            HomeLaunchMpvShadow.currentEntryId = 900L
            h.activity.eventStartFile(900L)
        }
        assertFalse(files.playing()!!.admitted)
        h.activity.eventProperty("duration/full",240.0)
        h.activity.eventProperty("time-pos/full",81.0)
        h.activity.eventProperty("pause",true)
        runBlocking { h.value<Job?>("historyWriteJob")?.join() }
        drain()
        assertEquals("outgoing checkpoint after native callbacks: "+records.rows[oldUri],12_000L,records.rows[oldUri]!!.position)
    }
    @Test fun browserPlaylistRedirectKeepsOutgoingCheckpoint() = browserReplacement(true)
    @Test fun browserPlaylistPropertiesBeforeRedirectCannotOverwriteOutgoingCheckpoint() = browserReplacement(false)
}
