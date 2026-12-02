package `is`.xyz.mpv.timeline

import android.content.Intent
import android.net.Uri
import `is`.xyz.mpv.MPVLib.MpvEvent
import `is`.xyz.mpv.data.RecentPlaybackRecorder
import `is`.xyz.mpv.data.dao.ManualRecentDao
import `is`.xyz.mpv.data.dao.RecentDao
import `is`.xyz.mpv.data.entity.RecentEntity
import `is`.xyz.mpv.player.HomeLaunchActivityShadow
import `is`.xyz.mpv.player.HomeLaunchMpvShadow
import java.io.IOException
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
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [34],
    instrumentedPackages = ["is.xyz.mpv.home"],
    shadows = [HomeLaunchMpvShadow::class, HomeLaunchActivityShadow::class],
)
class PhaseOneHistoryDecisionTest {
    private val path = "/storage/emulated/0/Movies/decision.mkv"
    private val uri = "file://" + path

    private class Lookup(val real: ManualRecentDao, val hold: Boolean, val fail: Boolean) :
        RecentDao by real {
        val entered = CountDownLatch(1)
        val resume = CompletableDeferred<Unit>()
        private val first = AtomicBoolean(true)

        override suspend fun getByUri(uri: String): RecentEntity? {
            if (first.compareAndSet(true, false)) {
                entered.countDown()
                if (hold) resume.await()
                if (fail) throw IOException("one unavailable read")
            }
            return real.getByUri(uri)
        }
    }

    private fun ReviewInputTransitionTest.Screen.store(
        saved: Long?,
        hold: Boolean = false,
        fail: Boolean = false,
    ): Lookup {
        val real = ManualRecentDao(h.activity.applicationContext)
        runBlocking {
            real.deleteByUri(uri)
            if (saved != null)
                real.insert(
                    RecentEntity(
                        uri = uri,
                        title = "decision",
                        position = saved,
                        duration = 120000,
                        lastPlayed = 1L,
                    )
                )
        }
        val lookup = Lookup(real, hold, fail)
        h.set("recentPlaybackRecorder\$delegate", lazyOf(RecentPlaybackRecorder(lookup)))
        return lookup
    }

    private fun ReviewInputTransitionTest.Screen.start() {
        HomeLaunchMpvShadow.currentPath = path
        HomeLaunchMpvShadow.position = 0.0
        HomeLaunchMpvShadow.duration = 120.0
        request(2, true)
        h.activity.eventStartFile(2)
        h.activity.eventProperty("duration/full", 120.0)
        h.activity.eventProperty("time-pos/full", 0.0)
        h.activity.eventPlaybackEntry(2, MpvEvent.MPV_EVENT_FILE_LOADED)
    }

    private fun ReviewInputTransitionTest.Screen.join(name: String) {
        runBlocking { h.value<Job?>(name)?.join() }
        drain()
    }

    private fun ReviewInputTransitionTest.Screen.leave(action: String) {
        when (action) {
            "close" -> h.call("onBackPressedImpl")
            "replace" -> {
                h.set("hasSubmittedPlayback", true)
                h.call(
                    "onNewIntent",
                    Intent(
                        Intent.ACTION_VIEW,
                        Uri.parse("file:///storage/emulated/0/Movies/replacement.mkv"),
                    ),
                )
            }
            "next" -> {
                HomeLaunchMpvShadow.queue.addAll(listOf(path, "/next.mkv"))
                media.onSkipToNext()
            }
        }
    }

    private fun ReviewInputTransitionTest.Screen.persisted() = runBlocking {
        ManualRecentDao(h.activity.applicationContext).getByUri(uri)?.position
    }

    private fun explicitBeforeLookup(action: String, fast: Boolean, target: Long, saved: Long?) =
        ReviewInputTransitionTest().screen(paused = true, synchronousThumbnails = true) {
            val lookup = store(saved, hold = true)
            try {
                start()
                assertTrue(lookup.entered.await(3, TimeUnit.SECONDS))
                if (fast) {
                    lookup.resume.complete(Unit)
                    join("historyQueryJob")
                }
                media.onSeekTo(target)
                drain()
                positionIs(target / 1000.0)
                h.activity.eventProperty("time-pos/full", target / 1000.0)
                leave(action)
                lookup.resume.complete(Unit)
                join("historyQueryJob")
                join("historyWriteJob")
                val row = persisted()
                println(
                    "DECISION explicit target=$target fast=$fast action=$action old=$saved stored=$row"
                )
                assertEquals(
                    "the confirmed user position must survive leaving this item",
                    target,
                    row,
                )
            } finally {
                lookup.resume.complete(Unit)
            }
        }

    @Test
    fun closeWhileInitialReadPendingKeepsConfirmedForwardSeek() =
        explicitBeforeLookup("close", false, 75000, 45000)

    @Test
    fun replaceWhileInitialReadPendingKeepsConfirmedBackwardSeek() =
        explicitBeforeLookup("replace", false, 15000, 45000)

    @Test
    fun nextWhileInitialReadPendingKeepsConfirmedSeek() =
        explicitBeforeLookup("next", false, 75000, 45000)

    @Test
    fun firstOpenWithSlowReadSavesConfirmedUserPosition() =
        explicitBeforeLookup("close", false, 75000, null)

    @Test
    fun fastLookupThenClosePersistsUserSeek() = explicitBeforeLookup("close", true, 75000, 45000)

    @Test
    fun fastLookupThenReplacePersistsUserSeek() =
        explicitBeforeLookup("replace", true, 15000, 45000)

    @Test
    fun fastLookupThenNextPersistsUserSeek() = explicitBeforeLookup("next", true, 75000, 45000)

    private fun actionDuringLookup(direction: String) =
        ReviewInputTransitionTest().screen(paused = true, synchronousThumbnails = true) {
            val lookup = store(45000, hold = true)
            try {
                start()
                assertTrue(lookup.entered.await(3, TimeUnit.SECONDS))
                HomeLaunchMpvShadow.queue.add(path)
                when (direction) {
                    "next" -> media.onSkipToNext()
                    "prev" -> media.onSkipToPrevious()
                    "play" -> media.onPlay()
                    "pause" -> media.onPause()
                    "seek" -> {
                        media.onSeekTo(15000)
                        drain()
                    }
                }
                assertEquals(0, HomeLaunchMpvShadow.playingIndex)
                lookup.resume.complete(Unit)
                join("historyQueryJob")
                val seeks = events().filter { it.first() == "seek" && it.getOrNull(1) == "45.0" }
                println(
                    "DECISION boundary=$direction oldEntry=" +
                        files.playing()?.entryId +
                        " restore=$seeks native=" +
                        HomeLaunchMpvShadow.position
                )
                assertEquals(
                    "only a new position on this item should supersede its bookmark",
                    if (direction == "seek") 0 else 1,
                    seeks.size,
                )
                positionIs(if (direction == "seek") 15.0 else 45.0)
            } finally {
                lookup.resume.complete(Unit)
            }
        }

    @Test fun lastItemKeepsPendingResumeAfterRejectedNext() = actionDuringLookup("next")

    @Test fun firstItemKeepsPendingResumeAfterRejectedPrevious() = actionDuringLookup("prev")

    @Test fun explicitPlayWithoutSeekingPreservesPendingResume() = actionDuringLookup("play")

    @Test fun explicitPauseWithoutSeekingPreservesPendingResume() = actionDuringLookup("pause")

    @Test fun pendingResumeAppliesWithoutNavigation() = actionDuringLookup("none")

    @Test fun successfulExplicitSeekSupersedesPendingResume() = actionDuringLookup("seek")

    private fun acceptedSeek(action: String, landed: Boolean, control: String) =
        ReviewInputTransitionTest().screen(paused = true, synchronousThumbnails = true) {
            store(45000)
            HomeLaunchMpvShadow.trackSeekPosition = false
            start()
            join("historyQueryJob")
            assertTrue(
                "the cold-start resume was issued",
                events().any { it.first() == "seek" && it[1] == "45.0" },
            )
            HomeLaunchMpvShadow.position = 0.0
            if (control == "bar") {
                beginBar(75)
                endBar()
            } else media.onSeekTo(75000)
            drain()
            sendUserReply()
            if (landed) {
                HomeLaunchMpvShadow.position = 75.0
                h.activity.eventProperty("time-pos/full", 75.0)
            }
            leave(action)
            join("historyWriteJob")
            val row = persisted()
            println("DECISION accepted input=$control action=$action landed=$landed row=$row")
            if (landed) assertEquals(75000L, row)
            else
                assertTrue(
                    "keep the old bookmark or the verified new position; received $row",
                    row == 45000L || row == 75000L,
                )
        }

    @Test
    fun closingBeforeAcceptedMediaSeekLandsCannotEraseBookmark() =
        acceptedSeek("close", false, "media")

    @Test
    fun replacingBeforeAcceptedBarSeekLandsCannotEraseBookmark() =
        acceptedSeek("replace", false, "bar")

    @Test
    fun nextBeforeAcceptedMediaSeekLandsCannotEraseBookmark() = acceptedSeek("next", false, "media")

    @Test fun closingAfterNativeLandingUpdatesMediaHistory() = acceptedSeek("close", true, "media")

    @Test fun replacingAfterBarLandingUpdatesHistory() = acceptedSeek("replace", true, "bar")

    @Test fun restartWithoutTheNewSeekReplyCannotCommitAnOlderLanding() =
        ReviewInputTransitionTest().screen(paused = true, synchronousThumbnails = true) {
            store(45000)
            start()
            join("historyQueryJob")
            positionIs(45.0)
            HomeLaunchMpvShadow.trackSeekPosition = false
            media.onSeekTo(75000)
            drain()
            HomeLaunchMpvShadow.position = 12.0
            h.activity.eventPlaybackEntry(2L, MpvEvent.MPV_EVENT_SEEK)
            h.activity.eventPlaybackEntry(2L, MpvEvent.MPV_EVENT_PLAYBACK_RESTART)
            leave("close")
            join("historyWriteJob")
            assertEquals(45000L, persisted())
        }

    private fun failedRead(fail: Boolean) =
        ReviewInputTransitionTest().screen(paused = true, synchronousThumbnails = true) {
            store(45000, fail = fail)
            start()
            join("historyQueryJob")
            media.onSeekTo(75000)
            drain()
            positionIs(75.0)
            h.activity.eventProperty("time-pos/full", 75.0)
            leave("close")
            join("historyWriteJob")
            val row = persisted()
            println("DECISION transientReadFailure=$fail confirmed=75000 stored=$row")
            assertEquals(75000L, row)
        }

    @Test fun oneFailedReadDoesNotDisableConfirmedWritesForTheEntireMovie() = failedRead(true)

    @Test fun healthyReadAllowsConfirmedWritesForTheMovie() = failedRead(false)

    private fun preview(action: String, commit: Boolean) =
        ReviewInputTransitionTest().screen(paused = true, synchronousThumbnails = true) {
            store(45000)
            start()
            join("historyQueryJob")
            positionIs(45.0)
            h.activity.eventProperty("time-pos/full", 45.0)
            assertTrue(c.beginScrubForTest())
            c.moveScrubForTest(85.0)
            drain()
            assertTrue(
                "actual preview",
                events().any { it.first() == "seek" && it[1].toDouble() == 85.0 },
            )
            positionIs(85.0)
            if (commit) {
                c.endScrubForTest(85.0)
                drain()
                if (HomeLaunchMpvShadow.exactSeeks.isEmpty()) {
                    c.onMpvPlaybackRestart()
                    drain()
                }
                val reply = HomeLaunchMpvShadow.exactSeeks.last().second
                c.onMpvCommandReply(reply, 0)
                c.onMpvSeekStarted()
                c.onMpvPlaybackRestart()
                drain()
                assertFalse("exact seek completed", c.isScrubbingForTest)
            }
            if (action == "tick") {
                main.idleFor(Duration.ofMillis(5100))
                h.activity.eventProperty("time-pos/full", 85.0)
            } else leave(action)
            join("historyWriteJob")
            val row = persisted()
            println(
                "DECISION preview action=$action committed=$commit native=" +
                    HomeLaunchMpvShadow.position +
                    " row=$row"
            )
            assertEquals(
                "preview should only become a saved bookmark after commitment",
                if (commit) 85000L else 45000L,
                row,
            )
        }

    @Test fun backDuringTimelinePreviewPreservesLastCommittedBookmark() = preview("close", false)

    @Test
    fun replacementDuringTimelinePreviewPreservesLastCommittedBookmark() = preview("replace", false)

    @Test fun skipDuringTimelinePreviewPreservesLastCommittedBookmark() = preview("next", false)

    @Test
    fun periodicTickDuringTimelinePreviewPreservesLastCommittedBookmark() = preview("tick", false)

    @Test fun backAfterConfirmedTimelineCommitSavesTheLanding() = preview("close", true)

    @Test fun periodicTickAfterConfirmedCommitSavesTheLanding() = preview("tick", true)
}
