package `is`.xyz.mpv.timeline

import android.content.Intent
import android.net.Uri
import `is`.xyz.mpv.MPVLib.MpvEvent
import `is`.xyz.mpv.player.HomeLaunchActivityShadow
import `is`.xyz.mpv.player.HomeLaunchMpvShadow
import java.time.Duration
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
class CandidateCheckpointBoundaryTest {
    private fun delayed(
        previous: Long?,
        at: Double,
        leave: String,
        early: Boolean,
        failures: Int = 0,
    ) = auditScreen {
        seed(previous)
        val gate = CandidateReadGate(dao(), failures)
        useDao(gate)
        try {
            begin()
            if (failures > 0) {
                join("historyQueryJob")
                main.idleFor(Duration.ofMillis(1200))
                h.activity.eventProperty("pause", true)
            }
            gate.awaitRead()
            if (early) {
                gate.released.complete(Unit)
                join("historyQueryJob")
            }
            media.onPlay()
            drain()
            progress(at)
            when (leave) {
                "pause" -> {
                    HomeLaunchMpvShadow.paused = true
                    pauseSave()
                }
                "exit" -> exitAndRead()
                "replace" -> {
                    h.set("hasSubmittedPlayback", true)
                    h.call(
                        "onNewIntent",
                        Intent(
                            Intent.ACTION_VIEW,
                            Uri.parse("file:///storage/emulated/0/Movies/followup.mkv"),
                        ),
                    )
                    drain()
                }
            }
            gate.released.complete(Unit)
            join("historyQueryJob")
            join("historyWriteJob")
            val expected =
                if (!early && previous != null && at * 1000 < previous) previous
                else (at * 1000).toLong()
            println(
                "BOUNDARY checkpoint existing=$previous early=$early observed=$at leave=$leave initialErrors=$failures actual=" +
                    saved()
            )
            assertEquals(
                "retain the later stable progress once the read resolves",
                expected,
                saved()?.first,
            )
        } finally {
            gate.released.complete(Unit)
        }
    }

    @Test
    fun firstPlayExitBeforeLookupFinishesRetainsProgress() = delayed(null, 24.0, "exit", false)

    @Test
    fun firstPlayReplacementBeforeLookupFinishesRetainsProgress() =
        delayed(null, 24.0, "replace", false)

    @Test
    fun pausingBeforeLookupFinishesRetainsProgressWhenReadSettles() =
        delayed(null, 24.0, "pause", false)

    @Test
    fun exitWhileOlderBookmarkIsBeingReadPreservesLaterProgress() =
        delayed(45000, 70.0, "exit", false)

    @Test
    fun exitDuringTheSuccessfulRetryPreservesLaterProgress() =
        delayed(45000, 70.0, "exit", false, 2)

    @Test
    fun closingBeforeReachingAPendingBookmarkPreservesIt() = delayed(75000, 20.0, "exit", false)

    @Test
    fun finishingWithAnAlreadyReadHistorySavesTheNewPosition() = delayed(45000, 70.0, "exit", true)

    @Test fun firstPlayAfterSuccessfulReadSavesTheNewPosition() = delayed(null, 24.0, "exit", true)

    @Test
    fun pausingAfterRetryCompletedSavesTheNewPosition() = delayed(45000, 70.0, "pause", true, 2)

    private fun finishNearPreview(notifications: Int, leave: String, preview: Boolean = true) =
        auditScreen {
            seed(45000)
            useDao()
            begin()
            join("historyQueryJob")
            positionIs(45.0)
            if (preview) {
                assertTrue(c.beginScrubForTest())
                c.moveScrubForTest(119.0)
                drain()
                positionIs(119.0)
            }
            media.onPlay()
            drain()
            if (notifications >= 2) progress(119.25)
            if (notifications >= 1) progress(119.75)
            end(
                reason =
                    if (leave == "eof") MpvEvent.MPV_END_FILE_REASON_EOF
                    else MpvEvent.MPV_END_FILE_REASON_STOP
            )
            val expected = if (leave == "eof") 120000L else 45000L
            println(
                "BOUNDARY nearEnd preview=$preview notifications=$notifications reason=$leave actual=" +
                    saved()
            )
            assertEquals(expected, saved()?.first)
        }

    @Test fun naturalEofFollowingASinglePlayableFrameMarksCompletion() = finishNearPreview(1, "eof")

    @Test fun naturalEofBeforeAnotherTimeNotificationMarksCompletion() = finishNearPreview(0, "eof")

    @Test fun naturalEofAfterTwoDistinctFramesMarksCompletion() = finishNearPreview(2, "eof")

    @Test
    fun ordinaryEofWithoutFreshTimeNotificationMarksCompletion() =
        finishNearPreview(0, "eof", false)

    @Test fun anExplicitStopDuringPreviewDoesNotMarkCompletion() = finishNearPreview(1, "stop")

    private fun finishDuration(observed: Double, actual: Double, reason: Int) = auditScreen {
        seed(45000)
        useDao()
        begin(duration = actual, observedDuration = observed)
        join("historyQueryJob")
        progress(actual - .25)
        pauseSave()
        val stable = saved()
        println("BOUNDARY duration beforeEnd=$stable cached=$observed native=$actual")
        end(reason = reason)
        val expected =
            if (reason == MpvEvent.MPV_END_FILE_REASON_EOF)
                (actual * 1000).toLong() to (actual * 1000).toLong()
            else stable
        println("BOUNDARY duration afterEnd=" + saved())
        assertEquals(
            "the completed duration should agree with the current movie",
            expected,
            saved(),
        )
    }

    @Test
    fun eofUsesTheKnownLengthWhenDurationObserverIsLate() =
        finishDuration(40.0, 120.0, MpvEvent.MPV_END_FILE_REASON_EOF)

    @Test
    fun eofUsesTheKnownLengthWhenDurationObserverIsUnavailable() =
        finishDuration(0.0, 120.0, MpvEvent.MPV_END_FILE_REASON_EOF)

    @Test
    fun eofUsesTheKnownLengthWhenOldDurationWasLonger() =
        finishDuration(200.0, 120.0, MpvEvent.MPV_END_FILE_REASON_EOF)

    @Test
    fun matchingEofDurationWritesCompletion() =
        finishDuration(120.0, 120.0, MpvEvent.MPV_END_FILE_REASON_EOF)

    @Test
    fun stoppingDoesNotRecomputeThePreviouslySavedDuration() =
        finishDuration(40.0, 120.0, MpvEvent.MPV_END_FILE_REASON_STOP)
}
