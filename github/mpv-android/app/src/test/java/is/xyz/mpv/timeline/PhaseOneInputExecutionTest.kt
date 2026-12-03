package `is`.xyz.mpv.timeline

import `is`.xyz.mpv.MPVLib
import `is`.xyz.mpv.player.HomeLaunchActivityShadow
import `is`.xyz.mpv.player.HomeLaunchMpvShadow
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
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
class PhaseOneInputExecutionTest {
    private fun duration(input: String, whenShorter: String, notify: Boolean = false) =
        ReviewInputTransitionTest().screen(
            paused = true,
            realVideo = true,
            synchronousThumbnails = true,
        ) {
            val original = 120.0
            HomeLaunchMpvShadow.duration = original
            fun shrink() {
                HomeLaunchMpvShadow.duration = 40.0
                if (notify) {
                    h.activity.eventProperty("duration/full", 40.0)
                    c.onDurationOrViewport(40.0, 800f)
                }
            }
            if (whenShorter == "before") shrink()
            busy {
                when (input) {
                    "smooth",
                    "keyframe" -> {
                        swipeStart(input == "smooth")
                        swipeMove(88f)
                        swipeEnd()
                    }
                    "media" -> media.onSeekTo(100000)
                    "bar" -> {
                        beginBar(100)
                        endBar()
                    }
                    "timeline" -> {
                        assertTrue(c.beginScrubForTest())
                        c.endScrubForTest(100.0)
                    }
                }
                if (whenShorter == "queued") shrink()
            }
            val actual =
                if (input == "timeline") HomeLaunchMpvShadow.exactSeeks.last().first[1].toDouble()
                else
                    events().last { it.first() == "seek" || it.first() == "time-pos" }[1].toDouble()
            println(
                "INPUT duration input=$input change=$whenShorter notified=$notify limit=" +
                    HomeLaunchMpvShadow.duration +
                    " sent=$actual"
            )
            assertTrue(
                "submitted $actual after native duration became " + HomeLaunchMpvShadow.duration,
                actual in 0.0..requireNotNull(HomeLaunchMpvShadow.duration),
            )
            if (whenShorter == "never") assertEquals(100.0, actual, .001)
        }

    @Test fun smoothSwipeRechecksDurationAfterTheQueueDrains() = duration("smooth", "queued")

    @Test fun keyframeSwipeRechecksDurationAfterTheQueueDrains() = duration("keyframe", "queued")

    @Test fun mediaSeekRechecksDurationAfterTheQueueDrains() = duration("media", "queued")

    @Test fun timelineCommitRechecksDurationAfterTheQueueDrains() = duration("timeline", "queued")

    @Test fun progressBarRechecksDurationAfterTheQueueDrains() = duration("bar", "queued")

    @Test
    fun notifiedShrinkWhileSmoothSwipeIsQueuedBoundsTheWrite() = duration("smooth", "queued", true)

    @Test
    fun notifiedShrinkWhileTimelineSeekIsQueuedBoundsTheWrite() =
        duration("timeline", "queued", true)

    @Test fun earlierShrinkBoundsTheSmoothSwipe() = duration("smooth", "before")

    @Test fun earlierShrinkBoundsTheKeyframeSwipe() = duration("keyframe", "before")

    @Test fun earlierShrinkBoundsTheProgressBar() = duration("bar", "before")

    @Test fun normalSmoothSwipeLandsAtTheRequestedPosition() = duration("smooth", "never")

    @Test fun normalKeyframeSwipeLandsAtTheRequestedPosition() = duration("keyframe", "never")

    @Test fun normalMediaSeekLandsAtTheRequestedPosition() = duration("media", "never")

    @Test fun normalTimelineSendsTheRequestedPosition() = duration("timeline", "never")

    private fun simultaneousNav(exact: Boolean, previous: Boolean, overlap: Boolean) =
        ReviewInputTransitionTest().screen(paused = true, synchronousThumbnails = true) {
            val before = if (previous) 1 else 0
            val after = 1 - before
            HomeLaunchMpvShadow.queue.addAll(listOf("A", "B"))
            HomeLaunchMpvShadow.playingIndex = before
            // The old baseline has no native-ID shadow. The production guard on the current head
            // uses it.
            runCatching {
                val ids =
                    ReflectionHelpers.getStaticField<MutableMap<Int, Long>>(
                        HomeLaunchMpvShadow::class.java,
                        "playlistEntryIds",
                    )
                ids[before] = 1L
                ids[after] = 2L
            }
            val host = ReflectionHelpers.getField<TimelineController.Host>(c, "host")
            c.release()
            val entered = CountDownLatch(1)
            val allowNative = CountDownLatch(1)
            val sentTo = Collections.synchronizedList(mutableListOf<Int>())
            fun commit(command: Array<String>) {
                if (command.firstOrNull() != "seek") return
                entered.countDown()
                // If navigation waits for a running submission, let the old submission finish on A.
                if (overlap) allowNative.await(700, TimeUnit.MILLISECONDS)
                sentTo.add(HomeLaunchMpvShadow.playingIndex)
                MPVLib.command(command)
            }
            val active =
                TimelineController(
                    host,
                    idleGrabDispatcher = IdleGrabDispatcher {},
                    commandExecutor = ::commit,
                    exactSeekExecutor = { cmd, _ ->
                        commit(cmd)
                        0
                    },
                )
            try {
                h.set("timelineController", active)
                active.setPlaybackUri("file:///A.mkv")
                active.onDurationOrViewport(120.0, 800f)
                active.onPlaybackTime(12.0)
                assertTrue(active.beginScrubForTest())
                if (exact) active.endScrubForTest(75.0) else active.moveScrubForTest(75.0)
                assertTrue("native submission didn't start", entered.await(3, TimeUnit.SECONDS))
                if (!overlap) drain()
                if (previous) media.onSkipToPrevious() else media.onSkipToNext()
                allowNative.countDown()
                drain()
                println(
                    "INPUT crossing exact=$exact previous=$previous overlap=$overlap old=$before next=$after targets=$sentTo"
                )
                assertEquals("playlist should have moved", after, HomeLaunchMpvShadow.playingIndex)
                assertEquals(
                    "an already admitted seek for A must not be applied on B",
                    listOf(before),
                    sentTo.toList(),
                )
            } finally {
                allowNative.countDown()
                active.release()
                drain()
            }
        }

    @Test fun nextCannotCrossAnInFlightExactSubmission() = simultaneousNav(true, false, true)

    @Test fun previousCannotCrossAnInFlightExactSubmission() = simultaneousNav(true, true, true)

    @Test fun nextCannotCrossAnInFlightPreviewSubmission() = simultaneousNav(false, false, true)

    @Test fun previousCannotCrossAnInFlightPreviewSubmission() = simultaneousNav(false, true, true)

    @Test fun exactFinishingBeforeNextTargetsTheOldFile() = simultaneousNav(true, false, false)

    @Test
    fun previewFinishingBeforePreviousTargetsTheOldFile() = simultaneousNav(false, true, false)
}
