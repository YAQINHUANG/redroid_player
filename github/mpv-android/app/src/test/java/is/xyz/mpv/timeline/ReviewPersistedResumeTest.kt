package `is`.xyz.mpv.timeline

import `is`.xyz.mpv.MPVLib.MpvEvent
import `is`.xyz.mpv.data.RecentPlaybackRecorder
import `is`.xyz.mpv.data.dao.ManualRecentDao
import `is`.xyz.mpv.data.dao.RecentDao
import `is`.xyz.mpv.data.entity.RecentEntity
import `is`.xyz.mpv.player.HomeLaunchActivityShadow
import `is`.xyz.mpv.player.HomeLaunchMpvShadow
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import java.time.Duration
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], instrumentedPackages = ["is.xyz.mpv.home"],
    shadows = [HomeLaunchMpvShadow::class, HomeLaunchActivityShadow::class])
class ReviewPersistedResumeTest {
    private fun check(first: String) = ReviewInputTransitionTest().screen(paused=true, synchronousThumbnails=true) {
        val path = "/storage/emulated/0/Movies/held-read.mkv"
        val uri = "file://"+path
        val db = ManualRecentDao(h.activity.applicationContext)
        runBlocking { db.insert(RecentEntity(uri=uri,title="test item",position=45_000,duration=120_000,lastPlayed=1L)) }
        val release = CompletableDeferred<Unit>()
        val entered = CountDownLatch(1)
        val firstRead = AtomicBoolean(true)
        // Suspend only the scheduling of the first read, before entering the real DAO's lock.
        val scheduled = object : RecentDao by db {
            override suspend fun getByUri(uri: String): RecentEntity? {
                if (firstRead.compareAndSet(true, false)) {
                    entered.countDown()
                    release.await()
                }
                return db.getByUri(uri)
            }
        }
        h.set("recentPlaybackRecorder\$delegate", lazyOf(RecentPlaybackRecorder(scheduled)))
        try {
            HomeLaunchMpvShadow.currentPath = path
            request(2, true)
            h.activity.eventStartFile(2)
            assertTrue(entered.await(3, TimeUnit.SECONDS))
            h.activity.eventPlaybackEntry(2, MpvEvent.MPV_EVENT_FILE_LOADED)
            h.activity.eventProperty("duration/full", 120.0)
            when (first) {
                "pause" -> {
                    h.activity.eventProperty("time-pos/full", 0.0)
                    h.activity.eventProperty("pause", true)
                }
                "timer" -> {
                    main.idleFor(Duration.ofMillis(5100))
                    h.activity.eventProperty("time-pos/full", 6.0)
                }
            }
            runBlocking { h.value<Job?>("historyWriteJob")?.join() }
            release.complete(Unit)
            runBlocking { h.value<Job?>("historyQueryJob")?.join() }
            drain()
            val row = runBlocking { ManualRecentDao(h.activity.applicationContext).getByUri(uri) }
            val seeks = events().filter { it.first() == "seek" }
            println("PERSISTED_READ first=$first reopenedPosition="+row?.position+" seeks=$seeks")
            assertEquals("the next DAO instance should still see the saved 45 s", 45_000L, row?.position)
            assertEquals(listOf(listOf("seek", "45.0", "absolute+exact")), seeks)
        } finally {
            release.complete(Unit)
        }
    }

    @Test fun persistedHistorySurvivesAPauseBeforeLookupRuns() = check("pause")
    @Test fun persistedHistorySurvivesTheFirstPeriodicWriteBeforeLookupRuns() = check("timer")
    @Test fun persistedHistoryWithoutAnInterveningWriteResumes() = check("none")
}
