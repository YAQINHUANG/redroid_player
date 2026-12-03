package `is`.xyz.mpv.timeline

import `is`.xyz.mpv.MPVLib.MpvEvent
import `is`.xyz.mpv.data.dao.RecentDao
import `is`.xyz.mpv.data.entity.RecentEntity
import `is`.xyz.mpv.player.HomeLaunchActivityShadow
import `is`.xyz.mpv.player.HomeLaunchMpvShadow
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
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
class Stage1ResumeTimingAuditTest {
    private class HoldFirst(val real: RecentDao) : RecentDao by real {
        val entered = CountDownLatch(1)
        val allow = CompletableDeferred<Unit>()
        private val calls = AtomicInteger()

        override suspend fun getByUri(uri: String): RecentEntity? {
            if (calls.incrementAndGet() == 1) {
                entered.countDown()
                allow.await()
            }
            return real.getByUri(uri)
        }
    }

    private fun lateResume(
        why: String,
        at: Double,
        wrote: Boolean,
        seekExplicitly: Boolean = false,
    ) = auditScreen {
        seed(45000)
        val held = HoldFirst(dao())
        useDao(held)
        try {
            begin(observedDuration = if (why == "duration") 40.0 else 120.0)
            assertTrue(held.entered.await(3, TimeUnit.SECONDS))
            if (why == "duration") {
                held.allow.complete(Unit)
                join("historyQueryJob")
            }
            media.onPlay()
            drain()
            if (seekExplicitly) {
                media.onSeekTo((at * 1000).toLong())
                drain()
                sendUserReply()
                fireSeekRestart()
            }
            progress(at, wrote)
            if (wrote) {
                join("historyWriteJob")
                assertSaved((at * 1000).toLong(), "precondition before metadata correction")
            }
            if (why == "duration") h.activity.eventProperty("duration/full", 120.0)
            else held.allow.complete(Unit)
            join("historyQueryJob")
            val expected = if (seekExplicitly) at else maxOf(at, 45.0)
            println(
                "AUDIT lateResume when=$why before=$at wrote=$wrote explicit=$seekExplicitly actual=" +
                    HomeLaunchMpvShadow.position
            )
            positionIs(expected)
        } finally {
            held.allow.complete(Unit)
        }
    }

    @Test fun delayedHistoryCannotRewindPastTheSavedPoint() = lateResume("lookup", 70.0, false)

    @Test fun correctedDurationCannotRewindNaturalPlayback() = lateResume("duration", 70.0, false)

    @Test
    fun correctedDurationCannotRewindPastAnAlreadySavedCheckpoint() =
        lateResume("duration", 70.0, true)

    @Test
    fun delayedLookupCanResumeWhenMovieHasNotReachedTheBookmark() =
        lateResume("lookup", 12.0, false)

    @Test
    fun correctedLengthCanResumeWhenMovieHasNotReachedTheBookmark() =
        lateResume("duration", 12.0, false)

    @Test
    fun explicitChoiceAheadOfTheBookmarkSurvivesLateCorrection() =
        lateResume("duration", 70.0, false, true)

    private fun readOutage(failures: Int, explicit: Boolean, hasSaved: Boolean) = auditScreen {
        seed(if (hasSaved) 45000 else null)
        val real = dao()
        val calls = AtomicInteger()
        useDao(
            object : RecentDao by real {
                override suspend fun getByUri(uri: String): RecentEntity? {
                    if (calls.incrementAndGet() <= failures)
                        throw IOException("brief unavailable storage")
                    return real.getByUri(uri)
                }
            }
        )
        begin()
        join("historyQueryJob")
        if (explicit) {
            media.onSeekTo(65000)
            drain()
            sendUserReply()
            fireSeekRestart()
        } else {
            media.onPlay()
            drain()
        }
        progress(65.0, true)
        h.activity.eventProperty("duration/full", 120.0)
        h.activity.eventPlaybackEntry(2, MpvEvent.MPV_EVENT_PLAYBACK_RESTART)
        join("historyQueryJob")
        pauseSave()
        exitAndRead()
        assertSaved(
            65000,
            "readOutage failures=$failures explicit=$explicit previouslySaved=$hasSaved calls=" +
                calls.get(),
        )
    }

    @Test fun temporarilyUnavailableLookupRecoversForNaturalPlayback() = readOutage(2, false, true)

    @Test
    fun temporarilyUnavailableLookupRecoversForFirstTimePlayback() = readOutage(2, false, false)

    @Test fun ordinaryProgressSurvivesOneLookupError() = readOutage(1, false, true)

    @Test fun explicitPositionCanRecoverAfterTwoLookupErrors() = readOutage(2, true, true)

    @Test fun normalLookupAllowsNaturalPlayback() = readOutage(0, false, true)

    private fun rejectedInput(near: Boolean, earlySnapshot: Boolean, accept: Boolean) =
        auditScreen {
            seed(75000)
            val held = HoldFirst(dao())
            useDao(held)
            try {
                begin(position = 20.0)
                assertTrue(held.entered.await(3, TimeUnit.SECONDS))
                HomeLaunchMpvShadow.trackSeekPosition = false
                media.onSeekTo(if (near) 20300 else 35000)
                drain()
                if (earlySnapshot) {
                    progress(if (accept) 20.3 else 20.2)
                    pauseSave()
                }
                sendUserReply(if (accept) 0 else -12)
                if (accept) fireSeekRestart()
                held.allow.complete(Unit)
                HomeLaunchMpvShadow.trackSeekPosition = true
                join("historyQueryJob")
                val received = events().count { it.take(2) == listOf("seek", "75.0") }
                println(
                    "AUDIT reply near=$near sampledBeforeReply=$earlySnapshot accepted=$accept historyCommands=$received row=" +
                        saved()
                )
                assertEquals(
                    "the rejected input must not consume the bookmark",
                    if (accept) 0 else 1,
                    received,
                )
            } finally {
                held.allow.complete(Unit)
            }
        }

    @Test
    fun observationNearRejectedTargetCannotSuppressPendingBookmark() =
        rejectedInput(true, true, false)

    @Test fun rejectionBeforeTheObservationPreservesBookmark() = rejectedInput(true, false, false)

    @Test
    fun observationFarFromRejectedTargetPreservesBookmark() = rejectedInput(false, true, false)

    @Test fun successfulNearbySeekSupersedesBookmark() = rejectedInput(true, true, true)
}
