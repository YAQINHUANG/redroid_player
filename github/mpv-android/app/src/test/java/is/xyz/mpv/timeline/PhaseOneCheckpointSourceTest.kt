package `is`.xyz.mpv.timeline

import `is`.xyz.mpv.MPVLib.MpvEvent
import `is`.xyz.mpv.data.RecentPlaybackRecorder
import `is`.xyz.mpv.data.dao.ManualRecentDao
import `is`.xyz.mpv.data.dao.RecentDao
import `is`.xyz.mpv.data.entity.RecentEntity
import `is`.xyz.mpv.player.HomeLaunchActivityShadow
import `is`.xyz.mpv.player.HomeLaunchMpvShadow
import java.time.Duration
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [34],
    instrumentedPackages = ["is.xyz.mpv.home"],
    shadows = [HomeLaunchMpvShadow::class, HomeLaunchActivityShadow::class],
)
class PhaseOneCheckpointSourceTest {
    private val path = "/storage/emulated/0/Movies/return-and-reenter.mkv"
    private val uri = "file://" + path

    private class DelayedSave(val real: RecentDao, val hold: Boolean, val fail: Boolean) :
        RecentDao by real {
        val entered = CountDownLatch(1)
        val release = CompletableDeferred<Unit>()
        val first = AtomicBoolean(true)

        override suspend fun insert(item: RecentEntity): Long {
            if (first.compareAndSet(true, false)) {
                entered.countDown()
                if (hold) release.await()
                if (fail) return -1L
            }
            return real.insert(item)
        }
    }

    private fun ReviewInputTransitionTest.Screen.job(n: String) {
        runBlocking { h.value<Job?>(n)?.join() }
        drain()
    }

    private fun ReviewInputTransitionTest.Screen.begin(
        id: Long,
        pathName: String,
        reportedDuration: Double = 120.0,
    ) {
        HomeLaunchMpvShadow.currentPath = pathName
        HomeLaunchMpvShadow.position = 0.0
        HomeLaunchMpvShadow.duration = 120.0
        request(id, true)
        h.activity.eventStartFile(id)
        h.activity.eventProperty("duration/full", reportedDuration)
        h.activity.eventProperty("time-pos/full", 0.0)
        h.activity.eventPlaybackEntry(id, MpvEvent.MPV_EVENT_FILE_LOADED)
    }

    private fun ReviewInputTransitionTest.Screen.database() =
        ManualRecentDao(h.activity.applicationContext)

    private fun seed(dao: RecentDao, key: String, saved: Long) {
        runBlocking {
            dao.insert(
                RecentEntity(
                    uri = key,
                    title = "review",
                    position = saved,
                    duration = 120000,
                    lastPlayed = 1L,
                )
            )
        }
    }

    private fun ReviewInputTransitionTest.Screen.install(dao: RecentDao) {
        h.set("recentPlaybackRecorder\$delegate", lazyOf(RecentPlaybackRecorder(dao)))
    }

    private fun reopen(newActivity: Boolean, releaseBeforeOpen: Boolean, otherFile: Boolean) =
        ReviewInputTransitionTest().screen(paused = true, synchronousThumbnails = true) {
            val db = database()
            val other = path + ".second"
            seed(db, uri, 45000)
            seed(db, "file://" + other, 30000)
            val delayed = DelayedSave(db, true, false)
            install(delayed)
            begin(2, path)
            job("historyQueryJob")
            media.onSeekTo(75000)
            drain()
            positionIs(75.0)
            h.activity.eventProperty("time-pos/full", 75.0)
            if (newActivity) h.call("onBackPressedImpl")
            else h.activity.eventProperty("pause", true)
            assertTrue(delayed.entered.await(3, TimeUnit.SECONDS))
            val write = h.value<Job>("historyWriteJob")
            try {
                if (releaseBeforeOpen) {
                    delayed.release.complete(Unit)
                    runBlocking { write.join() }
                }
                fun checkSecond(s: ReviewInputTransitionTest.Screen) =
                    with(s) {
                        val opened = CountDownLatch(1)
                        val reader =
                            object : RecentDao by db {
                                override suspend fun getByUri(uri: String): RecentEntity? {
                                    val found = db.getByUri(uri)
                                    opened.countDown()
                                    return found
                                }
                            }
                        install(reader)
                        HomeLaunchMpvShadow.events.clear()
                        begin(3, if (otherFile) other else path)
                        val early = opened.await(350, TimeUnit.MILLISECONDS)
                        delayed.release.complete(Unit)
                        runBlocking { write.join() }
                        job("historyQueryJob")
                        val seeks =
                            events()
                                .filter {
                                    it.first() == "seek" && it.getOrNull(2) == "absolute+exact"
                                }
                                .map { it[1].toDouble() }
                        println(
                            "SOURCE reopen newActivity=$newActivity releasedFirst=$releaseBeforeOpen other=$otherFile readEarly=$early latestSaved=" +
                                runBlocking {
                                    db.getByUri(this@PhaseOneCheckpointSourceTest.uri)?.position
                                } +
                                " seeks=$seeks"
                        )
                        assertEquals(
                            "reopened item must restore the preceding committed position",
                            if (otherFile) listOf(30.0) else listOf(75.0),
                            seeks,
                        )
                    }
                if (newActivity)
                    ReviewInputTransitionTest().screen(
                        paused = true,
                        synchronousThumbnails = true,
                    ) {
                        checkSecond(this)
                    }
                else checkSecond(this)
            } finally {
                delayed.release.complete(Unit)
            }
        }

    @Test fun reopeningSameMovieInNewActivityWaitsForOldCloseWrite() = reopen(true, false, false)

    @Test fun reopeningSameMovieInSameActivityWaitsForItsWrite() = reopen(false, false, false)

    @Test fun newActivityAfterCompletedWriteSeesLatestBookmark() = reopen(true, true, false)

    @Test fun distinctMovieKeepsItsOwnBookmarkWhilePriorActivityWrites() = reopen(true, false, true)

    private fun response(delivered: Boolean, compareDuration: Boolean) =
        ReviewInputTransitionTest().screen(paused = true, synchronousThumbnails = true) {
            val db = database()
            seed(db, uri, 45000)
            install(db)
            begin(2, path)
            job("historyQueryJob")
            h.activity.eventProperty("time-pos/full", 12.0)
            media.onSeekTo(75000)
            drain()
            positionIs(75.0)
            HomeLaunchMpvShadow.duration = 160.0
            if (delivered) {
                h.activity.eventProperty("time-pos/full", 75.0)
                h.activity.eventProperty("duration/full", 160.0)
            }
            h.call("onBackPressedImpl")
            job("historyWriteJob")
            val result = shadowOf(h.activity).resultIntent
            val row = runBlocking { db.getByUri(uri) }!!
            val position = result.getIntExtra("position", -1)
            val duration = result.getIntExtra("duration", -1)
            println(
                "SOURCE return delivered=$delivered checkedDuration=$compareDuration intent=$position/$duration stored=" +
                    row.position +
                    "/" +
                    row.duration
            )
            assertEquals(75000L, row.position)
            assertEquals(160000L, row.duration)
            if (compareDuration) assertEquals(160000, duration) else assertEquals(75000, position)
        }

    @Test fun backResultReturnsActualSeekPositionEvenIfObservationIsLate() = response(false, false)

    @Test fun backResultReturnsLiveDurationEvenIfObservationIsLate() = response(false, true)

    @Test fun deliveredPositionMatchesBackResultAndStorage() = response(true, false)

    @Test fun deliveredDurationMatchesBackResultAndStorage() = response(true, true)

    private fun staleTick(late: Boolean) =
        ReviewInputTransitionTest().screen(paused = true, synchronousThumbnails = true) {
            val db = database()
            seed(db, uri, 45000)
            install(db)
            begin(2, path)
            job("historyQueryJob")
            h.activity.eventProperty("time-pos/full", 12.0)
            media.onSeekTo(75000)
            drain()
            positionIs(75.0)
            // Pause reads the native landing before the position observer has delivered it.
            h.activity.eventProperty("pause", true)
            job("historyWriteJob")
            assertEquals(75000L, runBlocking { db.getByUri(uri)?.position })
            main.idleFor(Duration.ofMillis(5100))
            h.activity.eventProperty("time-pos/full", if (late) 12.0 else 75.0)
            job("historyWriteJob")
            val stored = runBlocking { db.getByUri(uri)?.position }
            println(
                "SOURCE delayedTick=$late native=" +
                    HomeLaunchMpvShadow.position +
                    " stored=$stored"
            )
            assertEquals(75000L, stored)
        }

    @Test fun delayedPeriodicObservationCannotUndoPersistedLanding() = staleTick(true)

    @Test fun matchingPeriodicObservationKeepsPersistedLanding() = staleTick(false)

    private fun failedWrite(fail: Boolean, movedAgain: Boolean) =
        ReviewInputTransitionTest().screen(paused = true, synchronousThumbnails = true) {
            val db = database()
            seed(db, uri, 45000)
            val monitor = DelayedSave(db, false, fail)
            install(monitor)
            begin(2, path)
            job("historyQueryJob")
            media.onSeekTo(75000)
            drain()
            h.activity.eventProperty("time-pos/full", 75.0)
            h.activity.eventProperty("pause", true)
            job("historyWriteJob")
            assertTrue(monitor.entered.await(3, TimeUnit.SECONDS))
            if (movedAgain) {
                media.onSeekTo(76000)
                drain()
                h.activity.eventProperty("time-pos/full", 76.0)
            }
            h.call("onBackPressedImpl")
            job("historyWriteJob")
            val stored = runBlocking { db.getByUri(uri)?.position }
            println("SOURCE failedFirstWrite=$fail movedAgain=$movedAgain stored=$stored")
            assertEquals(if (movedAgain) 76000L else 75000L, stored)
        }

    @Test fun aSingleRejectedInsertIsRetriedOnExitAtTheSamePosition() = failedWrite(true, false)

    @Test fun successfulInsertAtTheSamePositionSurvivesExit() = failedWrite(false, false)

    @Test fun changedPositionCanBeWrittenAfterTransientInsertFailure() = failedWrite(true, true)

    private fun durationEstimate(firstDuration: Double, lastDuration: Double) =
        ReviewInputTransitionTest().screen(paused = true, synchronousThumbnails = true) {
            val db = database()
            seed(db, uri, 45000)
            install(db)
            begin(2, path, firstDuration)
            job("historyQueryJob")
            HomeLaunchMpvShadow.duration = lastDuration
            h.activity.eventProperty("duration/full", lastDuration)
            h.activity.eventPlaybackEntry(2, MpvEvent.MPV_EVENT_PLAYBACK_RESTART)
            h.activity.eventProperty("pause", true)
            job("historyWriteJob")
            val seeks = events().filter { it.first() == "seek" && it[1] == "45.0" }
            val row = runBlocking { db.getByUri(uri)?.position }
            println(
                "SOURCE duration initial=$firstDuration final=$lastDuration resume=" +
                    seeks.size +
                    " stored=$row"
            )
            assertEquals(if (lastDuration == 120.0) 1 else 0, seeks.size)
            if (lastDuration == 120.0) assertEquals(45000L, row)
        }

    @Test
    fun provisionalShortDurationCannotPermanentlySuppressValidResume() =
        durationEstimate(40.0, 120.0)

    @Test fun correctInitialDurationRestoresStoredPosition() = durationEstimate(120.0, 120.0)

    @Test fun genuinelyShortMediaSkipsOutOfRangeResume() = durationEstimate(40.0, 40.0)
}
