package `is`.xyz.mpv.timeline

import android.os.SystemClock
import android.preference.PreferenceManager
import android.view.MotionEvent
import `is`.xyz.mpv.TouchGestures
import `is`.xyz.mpv.player.HomeLaunchActivityShadow
import `is`.xyz.mpv.player.HomeLaunchMpvShadow
import java.time.Duration
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], instrumentedPackages = ["is.xyz.mpv.home"],
    shadows = [HomeLaunchMpvShadow::class, HomeLaunchActivityShadow::class])
class ReviewHandoffTest {
    private val fixture = ReviewInputTransitionTest()

    private fun screen(paused: Boolean = true, body: ReviewInputTransitionTest.Screen.() -> Unit) =
        fixture.screen(paused = paused, realVideo = true, body = body)

    private fun ReviewInputTransitionTest.Screen.tapPrefs(right: String, center: String = "playpause") {
        val prefs = PreferenceManager.getDefaultSharedPreferences(h.activity)
        prefs.edit().putString("gesture_horiz", "seek").putString("gesture_tap_right", right)
            .putString("gesture_tap_center", center).commit()
        h.value<TouchGestures>("gestures").syncSettings(prefs, h.activity.resources)
        main.idleFor(Duration.ofMillis(400))
    }

    private fun ReviewInputTransitionTest.Screen.tap(x: Float, up: Boolean = true) {
        val down = SystemClock.uptimeMillis()
        touchVideo(down, 0, MotionEvent.ACTION_DOWN, x)
        main.idleFor(Duration.ofMillis(20))
        touchVideo(down, 20, if (up) MotionEvent.ACTION_UP else MotionEvent.ACTION_CANCEL, x)
        drain()
    }

    private fun tapPair(right: Boolean, switchAfterFirst: Boolean, switchDuringSecond: Boolean,
                        finalCancel: Boolean) = screen {
        tapPrefs("seek")
        val x = if (right) 685f else 400f
        tap(x)
        if (switchAfterFirst) switchFile()
        main.idleFor(Duration.ofMillis(35))
        val down = SystemClock.uptimeMillis()
        touchVideo(down, 0, MotionEvent.ACTION_DOWN, x)
        if (switchDuringSecond) switchFile()
        main.idleFor(Duration.ofMillis(20))
        touchVideo(down, 20, if (finalCancel) MotionEvent.ACTION_CANCEL else MotionEvent.ACTION_UP, x)
        drain()
        val replaced = switchAfterFirst || switchDuringSecond
        val completes = !replaced && !finalCancel
        positionIs(if (completes && right) 22.0 else if (replaced) 5.0 else 12.0)
        pausedIs(!(completes && !right))
    }

    @Test fun twoRightTapsOnOneMovieSeekTenSeconds() = tapPair(true, false, false, false)
    @Test fun twoCenterTapsOnOneMovieTogglePlayback() = tapPair(false, false, false, false)
    @Test fun tapsOnTwoDifferentMoviesCannotCombineIntoARelativeSeek() = tapPair(true, true, false, false)
    @Test fun tapsOnTwoDifferentMoviesCannotCombineIntoPlay() = tapPair(false, true, false, false)
    @Test fun rightTapHeldAcrossReplacementCannotSeekNewMovie() = tapPair(true, false, true, false)
    @Test fun centerTapHeldAcrossReplacementCannotPlayNewMovie() = tapPair(false, false, true, false)
    @Test fun cancellingTheSecondRightTapCannotSeek() = tapPair(true, false, false, true)
    @Test fun cancellingTheSecondCenterTapCannotPlay() = tapPair(false, false, false, true)

    private fun longPress(replace: Boolean, replaceAfterActivation: Boolean = false) = screen {
        val down = SystemClock.uptimeMillis()
        touchVideo(down, 0, MotionEvent.ACTION_DOWN, 400f)
        if (replace && !replaceAfterActivation) switchFile()
        main.idleFor(Duration.ofMillis(511))
        drain()
        val speedProperties = setOf("speed", "file-local-options/speed")
        fun speedWrites() = events().mapNotNull { event ->
            val property = if (event.first() == "set") event.getOrNull(1) else event.first()
            if (property in speedProperties) event.last().toDouble() else null
        }
        val expectedSpeed = if (replace && !replaceAfterActivation) emptyList() else listOf(2.0)
        assertEquals("Speed writes while held: " + events(), expectedSpeed, speedWrites())
        if (replaceAfterActivation) {
            switchFile()
            HomeLaunchMpvShadow.events.clear()
        }
        touchVideo(down, 530, MotionEvent.ACTION_UP, 400f)
        drain()
        if (replaceAfterActivation) assertTrue("Old release wrote a speed in the new movie: " + events(),
            speedWrites().isEmpty())
        else if (!replace) assertEquals(1.0, speedWrites().last(), .001)
    }
    @Test fun longPressCanChangeAndRestoreSpeedOnOneMovie() = longPress(false)
    @Test fun timerForAnOldFingerCannotAccelerateTheReplacementMovie() = longPress(true)
    @Test fun liftingAnOldSpeedGestureCannotWriteOnReplacementMovie() = longPress(true, true)

    private fun barCancel(cancel: Boolean) = screen {
        bar.layout(0, 0, 800, 64)
        bar.max = 240
        val down = SystemClock.uptimeMillis()
        fun touch(action: Int, dt: Long, x: Float) {
            val event = MotionEvent.obtain(down, down + dt, action, x, 32f, 0)
            try { assertTrue(bar.dispatchTouchEvent(event)) } finally { event.recycle() }
        }
        touch(MotionEvent.ACTION_DOWN, 0, 150f)
        touch(MotionEvent.ACTION_MOVE, 30, 600f)
        assertEquals(GestureLockOwner.SEEKBAR, h.value<TimelineGestureLock>("timelineGestureLock").owner)
        assertTrue(events().none { it.first() == "seek" })
        touch(if (cancel) MotionEvent.ACTION_CANCEL else MotionEvent.ACTION_UP, 55, 600f)
        drain()
        if (cancel) positionIs(12.0) else assertTrue(HomeLaunchMpvShadow.position > 60.0)
        assertEquals(GestureLockOwner.NONE, h.value<TimelineGestureLock>("timelineGestureLock").owner)
    }
    @Test fun interruptedProgressBarDragDoesNotCommitItsPreview() = barCancel(true)
    @Test fun releasedProgressBarDragCommitsItsPreview() = barCancel(false)

    private fun relativeAfterNativeMoved(deliverPosition: Boolean, smooth: Boolean) = screen {
        media.onSeekTo(75_000)
        drain()
        positionIs(75.0)
        if (deliverPosition) cache.update("time-pos/full", 75.0)
        h.set("smoothSeekGesture", smooth)
        val down = SystemClock.uptimeMillis()
        touchVideo(down, 0, MotionEvent.ACTION_DOWN, 140f)
        touchVideo(down, 16, MotionEvent.ACTION_MOVE, 220f)
        touchVideo(down, 32, MotionEvent.ACTION_MOVE, 300f)
        touchVideo(down, 48, MotionEvent.ACTION_UP, 300f)
        drain()
        positionIs(105.0)
    }
    @Test fun keyframeSwipeUsesTheAlreadyDisplayedMovieAfterASeek() = relativeAfterNativeMoved(false, false)
    @Test fun smoothSwipeUsesTheAlreadyDisplayedMovieAfterASeek() = relativeAfterNativeMoved(false, true)
    @Test fun keyframeSwipeAfterPositionDeliveryUsesTheNewPosition() = relativeAfterNativeMoved(true, false)
    @Test fun smoothSwipeAfterPositionDeliveryUsesTheNewPosition() = relativeAfterNativeMoved(true, true)

    private fun freshSwipeEarly(early: Boolean) = screen {
        cache.eof()
        request(2, true)
        h.activity.eventStartFile(2)
        main.idle()
        assertTrue(checkNotNull(files.playing()).admitted)
        c.setPlaybackUri("file:///new-film.mkv")
        HomeLaunchMpvShadow.position = 5.0
        cache.update("duration/full", 120.0)
        fun positionArrived() { cache.update("time-pos/full", 5.0); c.onPlaybackTime(5.0) }
        if (!early) positionArrived()
        val down = SystemClock.uptimeMillis()
        touchVideo(down, 0, MotionEvent.ACTION_DOWN, 140f)
        touchVideo(down, 16, MotionEvent.ACTION_MOVE, 220f)
        if (early) positionArrived()
        touchVideo(down, 32, MotionEvent.ACTION_MOVE, 300f)
        touchVideo(down, 48, MotionEvent.ACTION_UP, 300f)
        drain()
        positionIs(35.0)
    }
    @Test fun newMovieSwipeRecoversWhenItsFirstPositionArrivesWhileHeld() = freshSwipeEarly(true)
    @Test fun newMovieSwipeWorksWhenFirstPositionArrivesBeforeMovement() = freshSwipeEarly(false)

    private fun pinchAfterStartingPlay(deliverPause: Boolean) = screen {
        media.onPlay()
        drain()
        pausedIs(false)
        if (deliverPause) cache.update("pause", false)
        strip.onDensityGestureStart()
        drain()
        assertTrue(strip.canApplyDensityGesture())
        pausedIs(true)
        strip.onDensityGestureEnd()
        drain()
        pausedIs(false)
    }
    @Test fun zoomAfterAppliedPlayRestoresPlaybackBeforePauseObserverCatchesUp() = pinchAfterStartingPlay(false)
    @Test fun zoomAfterAppliedPlayRestoresPlaybackAfterPauseObserverCatchesUp() = pinchAfterStartingPlay(true)

    private fun delayedPlaylistAdmission(readyEarly: Boolean, fallback: Boolean) = screen {
        playlistStartsWhileIncomplete()
        fun metadata() {
            h.activity.eventProperty("duration/full", 120.0)
            h.activity.eventProperty("time-pos/full", 28.0)
            drain()
            assertEquals(120_000L, cache.duration)
            assertEquals(28.0, cache.positionFullSec!!, 0.001)
        }
        if (readyEarly) metadata()
        if (fallback) {
            repeat(25) { main.idleFor(Duration.ofMillis(55)); drain() }
        } else {
            HomeLaunchMpvShadow.queue.add("second.mkv")
            HomeLaunchMpvShadow.playingIndex = 1
            repeat(3) { main.idleFor(Duration.ofMillis(55)); drain() }
        }
        assertTrue("startup must admit the selected or documented fallback entry", checkNotNull(files.playing()).admitted)
        if (!readyEarly) metadata()
        beginBar(60); endBar(); drain()
        assertEquals("admitted item lost an observed duration", 120_000L, cache.duration)
        positionIs(60.0)
    }
    @Test fun playlistRetryKeepsPositionAndDurationAlreadyObservedForAcceptedItem() = delayedPlaylistAdmission(true, false)
    @Test fun playlistFallbackKeepsMetadataAlreadyObservedForTheSameItem() = delayedPlaylistAdmission(true, true)
    @Test fun playlistRetryHandlesMetadataDeliveredAfterAcceptance() = delayedPlaylistAdmission(false, false)

    private fun relativeAfterPlayQueue(cancelByPause: Boolean) = screen {
        busy {
            media.onPlay()
            beginScrub()
            assertTrue(c.isScrubbingForTest)
            if (cancelByPause) media.onPause()
        }
        if (cancelByPause) pausedIs(true) else {
            pausedIs(true)
            finishScrub(48.0)
            pausedIs(false)
        }
    }
    @Test fun explicitPauseSupersedesPlayWaitingForTheScrub() = relativeAfterPlayQueue(true)
    @Test fun waitingPlaySurvivesACompletedScrub() = relativeAfterPlayQueue(false)

    private fun seekBarBeforeDuration(deliverDuration: Boolean) = screen {
        bar.layout(0, 0, 800, 64)
        bar.max = 240
        switchFile()
        if (deliverDuration) cache.update("duration/full", 120.0)
        val t = SystemClock.uptimeMillis()
        for ((dt, action, x) in listOf(Triple(0L, MotionEvent.ACTION_DOWN, 150f),
                Triple(20L, MotionEvent.ACTION_MOVE, 600f), Triple(40L, MotionEvent.ACTION_UP, 600f))) {
            val e = MotionEvent.obtain(t, t + dt, action, x, 30f, 0)
            try { assertTrue(bar.dispatchTouchEvent(e)) } finally { e.recycle() }
        }
        drain()
        if (deliverDuration) assertTrue(HomeLaunchMpvShadow.position > 60.0)
        else assertTrue("Film began at 5; a drag to the right must not submit zero: " + events(),
            events().none { it.first() == "seek" && it[1].toDouble() == 0.0 })
    }
    @Test fun newMovieSeekBarCannotTurnAPositiveDragIntoSeekZero() = seekBarBeforeDuration(false)
    @Test fun newMovieSeekBarAfterDurationCanSeekForward() = seekBarBeforeDuration(true)

    private fun nestedDialog(dialogFirst: Boolean, explicitPause: Boolean) = screen(paused = false) {
        val kind = `is`.xyz.mpv.player.PlaybackIntentController.Interruption.DIALOG
        var dialog: Any? = null
        if (dialogFirst) { dialog = h.call("beginPlaybackInterruption", kind); drain() }
        swipeStart(true); swipeMove(10f); drain()
        if (!dialogFirst) { dialog = h.call("beginPlaybackInterruption", kind); drain() }
        if (explicitPause) { media.onPause(); drain() }
        swipeEnd(); drain(); pausedIs(true)
        h.call("endPlaybackInterruption", dialog); drain()
        pausedIs(explicitPause)
    }
    @Test fun dialogKeepsPausedAfterEarlierSwipeIsReleased() = nestedDialog(false, false)
    @Test fun swipeCannotResumeWhileAnEarlierDialogIsOpen() = nestedDialog(true, false)
    @Test fun dialogAndSwipeCannotLoseLaterUserPause() = nestedDialog(false, true)

    @Test fun backgroundPlayablePolicyCanReleaseTemporaryVideoPause() = screen(paused = false) {
        swipeStart(true); swipeMove(10f); drain(); pausedIs(true)
        h.call("leavePlaybackPresentation", true); drain()
        pausedIs(false)
    }
    @Test fun backgroundPausedPolicyDoesNotReleaseTemporaryPauseIntoBackground() = screen(paused = false) {
        swipeStart(true); swipeMove(10f); drain(); pausedIs(true)
        h.call("leavePlaybackPresentation", false); drain()
        pausedIs(true)
    }
}
