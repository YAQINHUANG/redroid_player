package `is`.xyz.mpv.timeline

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
class Stage1PersistenceAuditTest {
    private fun shortened(
        actual: Double,
        oldDuration: Long,
        action: String,
        explicit: Boolean = false,
    ) = auditScreen {
        seed(75000, oldDuration)
        useDao()
        begin(actual)
        join("historyQueryJob")
        val resumes = events().filter { it.take(2) == listOf("seek", "75.0") }
        if (actual <= 75.0) assertTrue(resumes.isEmpty())
        if (explicit) {
            media.onSeekTo(20000)
            drain()
        }
        progress(20.0, action == "tick")
        when (action) {
            "back" -> exitAndRead()
            "pause" -> pauseSave()
            "tick" -> join("historyWriteJob")
        }
        assertSaved(
            20000,
            "shortened current=$actual previous=$oldDuration event=$action explicit=$explicit",
        )
        assertEquals((actual * 1000).toLong(), saved()?.second)
    }

    @Test
    fun permanentlyShortenedMovieWritesNaturalProgressOnExit() = shortened(60.0, 200000, "back")

    @Test
    fun permanentlyShortenedMovieWritesNaturalProgressOnPause() = shortened(60.0, 200000, "pause")

    @Test
    fun permanentlyShortenedMovieWritesNaturalProgressAtInterval() = shortened(60.0, 200000, "tick")

    @Test fun alreadyShortHistoryCanSaveNaturalProgress() = shortened(60.0, 60000, "back")

    @Test
    fun explicitChoiceWorksEvenAfterTheDurationShrinks() = shortened(60.0, 200000, "back", true)

    private fun playbackAfterTimeline(outcome: String, terminal: String) = auditScreen {
        seed(45000)
        useDao()
        begin()
        join("historyQueryJob")
        positionIs(45.0)
        progress(45.0)
        if (outcome != "none") {
            assertTrue(c.beginScrubForTest())
            if (outcome == "interrupt" || outcome == "commit" || outcome == "cancel") {
                c.moveScrubForTest(85.0)
                drain()
                positionIs(85.0)
            }
            if (outcome == "interrupt") {
                media.onPlay()
                drain()
            } else {
                if (outcome == "cancel") strip.onScrubCancel() else c.endScrubForTest(85.0)
                drain()
                if (HomeLaunchMpvShadow.exactSeeks.isEmpty()) {
                    c.onMpvPlaybackRestart()
                    drain()
                }
                val reply = HomeLaunchMpvShadow.exactSeeks.last().second
                when (outcome) {
                    "error" -> c.onMpvCommandReply(reply, -12)
                    "timeout" -> main.idleFor(Duration.ofMillis(5300))
                    else -> {
                        HomeLaunchMpvShadow.position = if (outcome == "cancel") 45.0 else 85.0
                        c.onMpvCommandReply(reply, 0)
                        c.onMpvSeekStarted()
                        c.onMpvPlaybackRestart()
                    }
                }
                drain()
            }
        }
        assertFalse("gesture ended", c.isScrubbingForTest)
        media.onPlay()
        drain()
        progress(89.0)
        progress(91.0, periodic = terminal == "tick")
        when (terminal) {
            "pause" -> pauseSave()
            "back" -> exitAndRead()
            "tick" -> join("historyWriteJob")
            "eof" -> {
                progress(119.75)
                end()
            }
        }
        assertSaved(
            if (terminal == "eof") 120000 else 91000,
            "naturalAfterTimeline outcome=$outcome checkpoint=$terminal",
        )
    }

    @Test
    fun playInterruptingPreviewAllowsLaterPauseCheckpoint() =
        playbackAfterTimeline("interrupt", "pause")

    @Test
    fun playInterruptingPreviewAllowsLaterExitCheckpoint() =
        playbackAfterTimeline("interrupt", "back")

    @Test
    fun playInterruptingPreviewAllowsLaterPeriodicCheckpoint() =
        playbackAfterTimeline("interrupt", "tick")

    @Test fun playInterruptingPreviewRetainsNaturalEof() = playbackAfterTimeline("interrupt", "eof")

    @Test
    fun failedExactSeekAllowsSubsequentNaturalProgress() = playbackAfterTimeline("error", "back")

    @Test fun failedExactSeekAllowsSubsequentNaturalEof() = playbackAfterTimeline("error", "eof")

    @Test
    fun timedOutExactSeekAllowsSubsequentNaturalProgress() =
        playbackAfterTimeline("timeout", "back")

    @Test
    fun timedOutExactSeekAllowsSubsequentNaturalEof() = playbackAfterTimeline("timeout", "eof")

    @Test
    fun committedScrubAllowsSubsequentNaturalProgress() = playbackAfterTimeline("commit", "back")

    @Test
    fun cancelledScrubAllowsSubsequentNaturalProgress() = playbackAfterTimeline("cancel", "back")

    @Test fun ordinaryPlaybackSavesProgress() = playbackAfterTimeline("none", "back")

    @Test fun ordinaryPlaybackRecordsNaturalEof() = playbackAfterTimeline("none", "eof")

    private fun sameKeyframe(start: Double, landing: Double, exact: Boolean, terminal: String) =
        auditScreen {
            seed(45000)
            useDao()
            begin()
            join("historyQueryJob")
            progress(start)
            pauseSave()
            HomeLaunchMpvShadow.trackSeekPosition = false
            if (exact) media.onSeekTo(75000)
            else {
                swipeStart(false)
                swipeMove((75.0 - start).toFloat())
                swipeEnd()
            }
            drain()
            if (!exact)
                assertEquals(
                    "requested keyframe sought",
                    75.0,
                    events().last { it.lastOrNull() == "absolute+keyframes" }[1].toDouble(),
                    0.01,
                )
            sendUserReply()
            HomeLaunchMpvShadow.position = landing
            fireSeekRestart()
            if (terminal == "eof") {
                progress(119.75)
                end()
            } else {
                progress(landing + 4)
                if (terminal == "back") exitAndRead() else pauseSave()
            }
            assertSaved(
                if (terminal == "eof") 120000 else ((landing + 4) * 1000).toLong(),
                "keyframe prior=$start landed=$landing exact=$exact terminal=$terminal",
            )
        }

    @Test
    fun sameKeyframeLandingDoesNotFreezeTheFollowingExit() = sameKeyframe(60.0, 60.0, false, "back")

    @Test
    fun sameKeyframeLandingDoesNotFreezeTheFollowingPause() =
        sameKeyframe(60.0, 60.0, false, "pause")

    @Test
    fun sameKeyframeLandingCannotSuppressLaterNaturalEof() = sameKeyframe(60.0, 60.0, false, "eof")

    @Test
    fun differentKeyframeLandingAllowsFurtherProgress() = sameKeyframe(45.0, 60.0, false, "back")

    @Test fun exactLandingAllowsFurtherProgress() = sameKeyframe(60.0, 75.0, true, "back")
}
