package `is`.xyz.mpv.timeline

import `is`.xyz.mpv.player.HomeLaunchActivityShadow
import `is`.xyz.mpv.player.HomeLaunchMpvShadow
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], instrumentedPackages = ["is.xyz.mpv.home"],
    shadows = [HomeLaunchMpvShadow::class, HomeLaunchActivityShadow::class])
class ReviewObserverOrderTest {
    private enum class Action { NOTIFY90, BAR60, ADD10, SUB10, PAUSE, PLAY, FRAME_PLUS8, SMOOTH_PLUS8, PINCH }
    private val fixture = ReviewInputTransitionTest()

    private fun checkSequences(initialPause: Boolean, syncPosition: Boolean, syncPause: Boolean, prefix: Action?) {
        val ops = Action.values()
        val sequences = ops.flatMap { first -> ops.map { second -> listOfNotNull(prefix, first, second) } }
        val length = if (prefix == null) 2 else 3
        var denied = 0
        var failed = 0
        val firstExamples = mutableListOf<String>()
        for (actions in sequences) {
            fixture.screen(paused = initialPause, position = 35.0, synchronousThumbnails = true) {
                var position = 35.0
                var paused = initialPause
                for (action in actions) {
                    when (action) {
                        Action.NOTIFY90 -> { media.onSeekTo(90_000); position = 90.0 }
                        Action.BAR60 -> { beginBar(60); endBar(); position = 60.0 }
                        Action.ADD10 -> { fixed(1); position += 10.0 }
                        Action.SUB10 -> { fixed(-1); position -= 10.0 }
                        Action.PAUSE -> { media.onPause(); paused = true }
                        Action.PLAY -> { media.onPlay(); paused = false }
                        Action.FRAME_PLUS8, Action.SMOOTH_PLUS8 -> {
                            swipeStart(action == Action.SMOOTH_PLUS8)
                            swipeMove(8f)
                            drain()
                            swipeEnd()
                            position += 8.0
                        }
                        Action.PINCH -> {
                            strip.onDensityGestureStart()
                            drain()
                            if (!strip.canApplyDensityGesture()) {
                                denied++
                                println("OBSERVER_DENIED initialPaused=$initialPause syncPosition=$syncPosition syncPause=$syncPause sequence=" +
                                    actions.joinToString(">") + " events=" + events())
                            }
                            strip.onDensityGestureEnd()
                        }
                    }
                    // Native command completed. The UI property observer can receive each update later.
                    drain()
                    if (syncPosition) {
                        cache.update("time-pos/full", HomeLaunchMpvShadow.position)
                        c.onPlaybackTime(HomeLaunchMpvShadow.position)
                    }
                    if (syncPause) cache.update("pause", HomeLaunchMpvShadow.paused)
                }
                val actual = HomeLaunchMpvShadow.position
                val actualPause = HomeLaunchMpvShadow.paused
                if (kotlin.math.abs(actual - position) > 0.001 || actualPause != paused) {
                    failed++
                    val message = actions.joinToString(">") + " expected=" + position + "/" + paused +
                        " actual=" + actual + "/" + actualPause + " commands=" + events()
                    println("OBSERVER_MISMATCH initialPaused=$initialPause syncPosition=$syncPosition syncPause=$syncPause " + message)
                    if (firstExamples.size < 3) firstExamples += message
                }
            }
        }
        println("OBSERVER_GROUP initialPaused=$initialPause syncPosition=$syncPosition syncPause=$syncPause length=$length checked=" +
            sequences.size + " failed=" + failed + " denied=" + denied + " prefix=" + (prefix?.name ?: "-"))
        assertEquals(firstExamples.joinToString("\n"), 0, failed + denied)
    }

    @Test fun pairsPlayingLatePositionLatePause() = checkSequences(false, false, false, null)
    @Test fun triplesFromNotify90PlayingLatePositionLatePause() = checkSequences(false, false, false, Action.NOTIFY90)
    @Test fun triplesFromBar60PlayingLatePositionLatePause() = checkSequences(false, false, false, Action.BAR60)
    @Test fun triplesFromAdd10PlayingLatePositionLatePause() = checkSequences(false, false, false, Action.ADD10)
    @Test fun triplesFromSub10PlayingLatePositionLatePause() = checkSequences(false, false, false, Action.SUB10)
    @Test fun triplesFromPausePlayingLatePositionLatePause() = checkSequences(false, false, false, Action.PAUSE)
    @Test fun triplesFromPlayPlayingLatePositionLatePause() = checkSequences(false, false, false, Action.PLAY)
    @Test fun triplesFromFramePlus8PlayingLatePositionLatePause() = checkSequences(false, false, false, Action.FRAME_PLUS8)
    @Test fun triplesFromSmoothPlus8PlayingLatePositionLatePause() = checkSequences(false, false, false, Action.SMOOTH_PLUS8)
    @Test fun triplesFromPinchPlayingLatePositionLatePause() = checkSequences(false, false, false, Action.PINCH)
    @Test fun pairsPlayingLatePositionFreshPause() = checkSequences(false, false, true, null)
    @Test fun triplesFromNotify90PlayingLatePositionFreshPause() = checkSequences(false, false, true, Action.NOTIFY90)
    @Test fun triplesFromBar60PlayingLatePositionFreshPause() = checkSequences(false, false, true, Action.BAR60)
    @Test fun triplesFromAdd10PlayingLatePositionFreshPause() = checkSequences(false, false, true, Action.ADD10)
    @Test fun triplesFromSub10PlayingLatePositionFreshPause() = checkSequences(false, false, true, Action.SUB10)
    @Test fun triplesFromPausePlayingLatePositionFreshPause() = checkSequences(false, false, true, Action.PAUSE)
    @Test fun triplesFromPlayPlayingLatePositionFreshPause() = checkSequences(false, false, true, Action.PLAY)
    @Test fun triplesFromFramePlus8PlayingLatePositionFreshPause() = checkSequences(false, false, true, Action.FRAME_PLUS8)
    @Test fun triplesFromSmoothPlus8PlayingLatePositionFreshPause() = checkSequences(false, false, true, Action.SMOOTH_PLUS8)
    @Test fun triplesFromPinchPlayingLatePositionFreshPause() = checkSequences(false, false, true, Action.PINCH)
    @Test fun pairsPlayingFreshPositionLatePause() = checkSequences(false, true, false, null)
    @Test fun triplesFromNotify90PlayingFreshPositionLatePause() = checkSequences(false, true, false, Action.NOTIFY90)
    @Test fun triplesFromBar60PlayingFreshPositionLatePause() = checkSequences(false, true, false, Action.BAR60)
    @Test fun triplesFromAdd10PlayingFreshPositionLatePause() = checkSequences(false, true, false, Action.ADD10)
    @Test fun triplesFromSub10PlayingFreshPositionLatePause() = checkSequences(false, true, false, Action.SUB10)
    @Test fun triplesFromPausePlayingFreshPositionLatePause() = checkSequences(false, true, false, Action.PAUSE)
    @Test fun triplesFromPlayPlayingFreshPositionLatePause() = checkSequences(false, true, false, Action.PLAY)
    @Test fun triplesFromFramePlus8PlayingFreshPositionLatePause() = checkSequences(false, true, false, Action.FRAME_PLUS8)
    @Test fun triplesFromSmoothPlus8PlayingFreshPositionLatePause() = checkSequences(false, true, false, Action.SMOOTH_PLUS8)
    @Test fun triplesFromPinchPlayingFreshPositionLatePause() = checkSequences(false, true, false, Action.PINCH)
    @Test fun pairsPlayingFreshPositionFreshPause() = checkSequences(false, true, true, null)
    @Test fun triplesFromNotify90PlayingFreshPositionFreshPause() = checkSequences(false, true, true, Action.NOTIFY90)
    @Test fun triplesFromBar60PlayingFreshPositionFreshPause() = checkSequences(false, true, true, Action.BAR60)
    @Test fun triplesFromAdd10PlayingFreshPositionFreshPause() = checkSequences(false, true, true, Action.ADD10)
    @Test fun triplesFromSub10PlayingFreshPositionFreshPause() = checkSequences(false, true, true, Action.SUB10)
    @Test fun triplesFromPausePlayingFreshPositionFreshPause() = checkSequences(false, true, true, Action.PAUSE)
    @Test fun triplesFromPlayPlayingFreshPositionFreshPause() = checkSequences(false, true, true, Action.PLAY)
    @Test fun triplesFromFramePlus8PlayingFreshPositionFreshPause() = checkSequences(false, true, true, Action.FRAME_PLUS8)
    @Test fun triplesFromSmoothPlus8PlayingFreshPositionFreshPause() = checkSequences(false, true, true, Action.SMOOTH_PLUS8)
    @Test fun triplesFromPinchPlayingFreshPositionFreshPause() = checkSequences(false, true, true, Action.PINCH)
    @Test fun pairsPausedLatePositionLatePause() = checkSequences(true, false, false, null)
    @Test fun triplesFromNotify90PausedLatePositionLatePause() = checkSequences(true, false, false, Action.NOTIFY90)
    @Test fun triplesFromBar60PausedLatePositionLatePause() = checkSequences(true, false, false, Action.BAR60)
    @Test fun triplesFromAdd10PausedLatePositionLatePause() = checkSequences(true, false, false, Action.ADD10)
    @Test fun triplesFromSub10PausedLatePositionLatePause() = checkSequences(true, false, false, Action.SUB10)
    @Test fun triplesFromPausePausedLatePositionLatePause() = checkSequences(true, false, false, Action.PAUSE)
    @Test fun triplesFromPlayPausedLatePositionLatePause() = checkSequences(true, false, false, Action.PLAY)
    @Test fun triplesFromFramePlus8PausedLatePositionLatePause() = checkSequences(true, false, false, Action.FRAME_PLUS8)
    @Test fun triplesFromSmoothPlus8PausedLatePositionLatePause() = checkSequences(true, false, false, Action.SMOOTH_PLUS8)
    @Test fun triplesFromPinchPausedLatePositionLatePause() = checkSequences(true, false, false, Action.PINCH)
    @Test fun pairsPausedLatePositionFreshPause() = checkSequences(true, false, true, null)
    @Test fun triplesFromNotify90PausedLatePositionFreshPause() = checkSequences(true, false, true, Action.NOTIFY90)
    @Test fun triplesFromBar60PausedLatePositionFreshPause() = checkSequences(true, false, true, Action.BAR60)
    @Test fun triplesFromAdd10PausedLatePositionFreshPause() = checkSequences(true, false, true, Action.ADD10)
    @Test fun triplesFromSub10PausedLatePositionFreshPause() = checkSequences(true, false, true, Action.SUB10)
    @Test fun triplesFromPausePausedLatePositionFreshPause() = checkSequences(true, false, true, Action.PAUSE)
    @Test fun triplesFromPlayPausedLatePositionFreshPause() = checkSequences(true, false, true, Action.PLAY)
    @Test fun triplesFromFramePlus8PausedLatePositionFreshPause() = checkSequences(true, false, true, Action.FRAME_PLUS8)
    @Test fun triplesFromSmoothPlus8PausedLatePositionFreshPause() = checkSequences(true, false, true, Action.SMOOTH_PLUS8)
    @Test fun triplesFromPinchPausedLatePositionFreshPause() = checkSequences(true, false, true, Action.PINCH)
    @Test fun pairsPausedFreshPositionLatePause() = checkSequences(true, true, false, null)
    @Test fun triplesFromNotify90PausedFreshPositionLatePause() = checkSequences(true, true, false, Action.NOTIFY90)
    @Test fun triplesFromBar60PausedFreshPositionLatePause() = checkSequences(true, true, false, Action.BAR60)
    @Test fun triplesFromAdd10PausedFreshPositionLatePause() = checkSequences(true, true, false, Action.ADD10)
    @Test fun triplesFromSub10PausedFreshPositionLatePause() = checkSequences(true, true, false, Action.SUB10)
    @Test fun triplesFromPausePausedFreshPositionLatePause() = checkSequences(true, true, false, Action.PAUSE)
    @Test fun triplesFromPlayPausedFreshPositionLatePause() = checkSequences(true, true, false, Action.PLAY)
    @Test fun triplesFromFramePlus8PausedFreshPositionLatePause() = checkSequences(true, true, false, Action.FRAME_PLUS8)
    @Test fun triplesFromSmoothPlus8PausedFreshPositionLatePause() = checkSequences(true, true, false, Action.SMOOTH_PLUS8)
    @Test fun triplesFromPinchPausedFreshPositionLatePause() = checkSequences(true, true, false, Action.PINCH)
    @Test fun pairsPausedFreshPositionFreshPause() = checkSequences(true, true, true, null)
    @Test fun triplesFromNotify90PausedFreshPositionFreshPause() = checkSequences(true, true, true, Action.NOTIFY90)
    @Test fun triplesFromBar60PausedFreshPositionFreshPause() = checkSequences(true, true, true, Action.BAR60)
    @Test fun triplesFromAdd10PausedFreshPositionFreshPause() = checkSequences(true, true, true, Action.ADD10)
    @Test fun triplesFromSub10PausedFreshPositionFreshPause() = checkSequences(true, true, true, Action.SUB10)
    @Test fun triplesFromPausePausedFreshPositionFreshPause() = checkSequences(true, true, true, Action.PAUSE)
    @Test fun triplesFromPlayPausedFreshPositionFreshPause() = checkSequences(true, true, true, Action.PLAY)
    @Test fun triplesFromFramePlus8PausedFreshPositionFreshPause() = checkSequences(true, true, true, Action.FRAME_PLUS8)
    @Test fun triplesFromSmoothPlus8PausedFreshPositionFreshPause() = checkSequences(true, true, true, Action.SMOOTH_PLUS8)
    @Test fun triplesFromPinchPausedFreshPositionFreshPause() = checkSequences(true, true, true, Action.PINCH)
}
