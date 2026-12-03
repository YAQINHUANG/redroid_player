package `is`.xyz.mpv.timeline

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Bundle
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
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
class ReviewLifetimeEdgesTest {
    private val fixture = ReviewInputTransitionTest()
    private fun screen(paused: Boolean = false, body: ReviewInputTransitionTest.Screen.() -> Unit) =
        fixture.screen(paused = paused, realVideo = true, synchronousThumbnails = true, body = body)

    private fun rateAfterHold(replace: Boolean, cancel: Boolean) = screen {
        val down = SystemClock.uptimeMillis()
        touchVideo(down, 0, MotionEvent.ACTION_DOWN, 400f)
        main.idleFor(Duration.ofMillis(511))
        drain()
        fun effectiveSpeed(writes: List<List<String>>, starting: Double): Pair<Double,Double?> {
            var persistent = starting
            var local: Double? = null
            for (event in writes) {
                when (event.first()) {
                    "speed" -> { persistent = event[1].toDouble(); local = null }
                    "file-local-options/speed" -> local = event[1].toDouble()
                    "set" -> when (event.getOrNull(1)) {
                        "speed" -> { persistent = event[2].toDouble(); local = null }
                        "file-local-options/speed" -> local = event[2].toDouble()
                    }
                }
            }
            return persistent to local
        }
        val beforeSwitch = events()
        val held = effectiveSpeed(beforeSwitch, 1.0)
        assertEquals(2.0, held.second ?: held.first, .001)
        if (replace) switchFile()
        touchVideo(down, 550, if (cancel) MotionEvent.ACTION_CANCEL else MotionEvent.ACTION_UP, 400f)
        drain()
        // libmpv speed is instance-wide. The companion real-engine probe checks that loadfile preserves it.
        val final = if (replace) effectiveSpeed(events().drop(beforeSwitch.size), held.first) else effectiveSpeed(events(), 1.0)
        assertEquals("speed writes across transition: " + events(), 1.0, final.second ?: final.first, .001)
    }
    @Test fun activeSpeedOverrideEndsOnUpWithoutReplacement() = rateAfterHold(false, false)
    @Test fun activeSpeedOverrideEndsOnCancelWithoutReplacement() = rateAfterHold(false, true)
    @Test fun replacementDoesNotInheritHeldSpeedAfterUp() = rateAfterHold(true, false)
    @Test fun replacementDoesNotInheritHeldSpeedAfterCancel() = rateAfterHold(true, true)

    private fun interruptedNavigation(navigation: String?, smooth: Boolean, explicitPlay: Boolean) = screen {
        HomeLaunchMpvShadow.queue.add("only.mkv")
        HomeLaunchMpvShadow.playingIndex = 0
        swipeStart(smooth)
        swipeMove(8f)
        drain()
        if (smooth) pausedIs(true)
        if (navigation != null) {
            if (navigation == "next") media.onSkipToNext() else media.onSkipToPrevious()
            drain()
            assertTrue("A navigation command must reach mpv: " + events(), events().any { it.first().startsWith("playlist-") })
            assertEquals(1L, files.playing()!!.entryId)
        }
        swipeEnd()
        drain()
        if (explicitPlay) { media.onPlay(); drain() }
        pausedIs(false)
    }
    @Test fun normalSmoothSeekReleasesInterruption() = interruptedNavigation(null, true, false)
    @Test fun unsuccessfulNextDuringSmoothSeekDoesNotLatchPause() = interruptedNavigation("next", true, false)
    @Test fun unsuccessfulPreviousFollowedByExplicitPlayCanResume() = interruptedNavigation("previous", true, true)
    @Test fun unsuccessfulNextDuringKeyframeSeekLeavesPlaying() = interruptedNavigation("next", false, false)

    private fun touch(view: View, down: Long, offset: Long, action: Int, vararg xs: Float) {
        val props = Array(xs.size) { i -> MotionEvent.PointerProperties().apply { id=i; toolType=MotionEvent.TOOL_TYPE_FINGER } }
        val coords = Array(xs.size) { i -> MotionEvent.PointerCoords().apply { x=xs[i]; y=32f; pressure=1f; size=1f } }
        val event = MotionEvent.obtain(down, down+offset, action, xs.size, props, coords,
            0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0)
        try { assertTrue(view.dispatchTouchEvent(event)) } finally { event.recycle() }
    }

    private fun pinchExit(startPaused: Boolean, cancel: Boolean, explicitPause: Boolean) = screen(startPaused) {
        val view = h.binding.timelineDetailStrip
        view.layout(0, 0, 800, 120)
        view.bindModel(c.model)
        val down = SystemClock.uptimeMillis()
        val pointer = 1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT
        touch(view, down, 0, MotionEvent.ACTION_DOWN, 370f)
        touch(view, down, 12, MotionEvent.ACTION_POINTER_DOWN or pointer, 370f, 430f)
        drain()
        assertTrue(strip.canApplyDensityGesture())
        pausedIs(true)
        touch(view, down, 38, MotionEvent.ACTION_MOVE, 300f, 500f)
        if (explicitPause) { media.onPause(); drain() }
        if (cancel) touch(view, down, 55, MotionEvent.ACTION_CANCEL, 300f, 500f)
        else {
            touch(view, down, 55, MotionEvent.ACTION_POINTER_UP or pointer, 300f, 500f)
            touch(view, down, 68, MotionEvent.ACTION_UP, 300f)
        }
        drain()
        pausedIs(startPaused || explicitPause)
    }
    @Test fun foregroundPinchUpRestoresPlaying() = pinchExit(false, false, false)
    @Test fun foregroundPinchCancelRestoresPlaying() = pinchExit(false, true, false)
    @Test fun foregroundPinchCancelKeepsPriorPause() = pinchExit(true, true, false)
    @Test fun foregroundPinchCancelHonorsExplicitPause() = pinchExit(false, true, true)

    private fun cancelBar(deliverPosition: Boolean) = screen(true) {
        bar.layout(0, 0, 800, 64)
        media.onSeekTo(75_000)
        drain()
        positionIs(75.0)
        if (deliverPosition) { h.activity.eventProperty("time-pos/full",75.0); drain() }
        val down = SystemClock.uptimeMillis()
        touch(bar, down, 0, MotionEvent.ACTION_DOWN, 135f)
        touch(bar, down, 28, MotionEvent.ACTION_MOVE, 610f)
        touch(bar, down, 48, MotionEvent.ACTION_CANCEL, 610f)
        drain()
        positionIs(75.0)
        assertEquals("thumb in half-seconds after cancel; cache(ms)=" + cache.position, 150, bar.progress)
        assertEquals(View.GONE, h.binding.seekBubble.visibility)
    }
    @Test fun cancelBarRestoresThumbWithCurrentObservation() = cancelBar(true)
    @Test fun cancelBarRestoresThumbBeforeObservation() = cancelBar(false)

    private fun adjustBar(accessibility: Boolean) = screen(true) {
        bar.layout(0, 0, 800, 64)
        bar.max = 240
        bar.progress = 24
        if (accessibility) {
            val args = Bundle().apply { putFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE,120f) }
            assertTrue(bar.performAccessibilityAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS.id, args))
        } else {
            assertTrue(bar.onKeyDown(KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT)))
        }
        drain()
        assertTrue("The widget must accept the requested change", bar.progress > 24)
        assertEquals("new thumb=" + bar.progress + " events=" + events(), bar.progress / 2.0, HomeLaunchMpvShadow.position,.001)
        assertEquals(View.GONE, h.binding.seekBubble.visibility)
    }
    @Test fun accessibilitySetProgressSeeksToTheNewThumb() = adjustBar(true)
    @Test fun directionalKeySeeksToTheNewThumb() = adjustBar(false)

    private fun durationChange(newDuration: Int, cancel: Boolean) = screen(true) {
        bar.layout(0, 0, 800, 64)
        bar.max = 240
        val down = SystemClock.uptimeMillis()
        touch(bar, down, 0, MotionEvent.ACTION_DOWN, 145f)
        touch(bar, down, 15, MotionEvent.ACTION_MOVE, 500f)
        HomeLaunchMpvShadow.duration = newDuration.toDouble()
        h.activity.eventProperty("duration/full", newDuration.toDouble())
        drain()
        touch(bar, down, 40, if (cancel) MotionEvent.ACTION_CANCEL else MotionEvent.ACTION_UP, 720f)
        drain()
        if (cancel) positionIs(12.0)
        else assertTrue("requested=" + HomeLaunchMpvShadow.position + " new duration=" + newDuration,
            HomeLaunchMpvShadow.position in 0.0..newDuration.toDouble())
        assertEquals("new duration must reach the visible progress bar after release", 2 * newDuration, bar.max)
    }
    @Test fun shorterDurationBoundsFinalSeek() = durationChange(40, false)
    @Test fun longerDurationUpdatesThumbRangeAfterLift() = durationChange(240, false)
    @Test fun shorterDurationUpdatesRangeOnCancel() = durationChange(40, true)

    private fun paintThenPress(mini: Boolean, repaint: Boolean) {
        val harness = ReviewStageAcceptanceTest.Harness(ReviewStageAcceptanceTest.Host(true,120.0))
        with(harness) {
            try {
                c.setPlaybackUri("file:///same.mkv")
                host.detailVisible = !mini
                report(12.0)
                val view = if (mini) host.mini else host.strip
                view.bindModel(c.model)
                val bitmap = Bitmap.createBitmap(800,100, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bitmap)
                view.draw(canvas)
                report(75.0)
                if (repaint) view.draw(canvas)
                touch(MotionEvent.ACTION_DOWN, 650f)
                touch(MotionEvent.ACTION_MOVE, 455f)
                touch(MotionEvent.ACTION_CANCEL, 455f)
                drain()
                restart(50.0, currentSeek = false)
                assertTrue("cancel must reach the exact seek", host.exact.isNotEmpty())
                assertEquals("last painted=" + (if (repaint) 75 else 12) + " cancel=" + host.exact,
                    if (repaint) 75.0 else 12.0, host.exact.last().first, .001)
                bitmap.recycle()
            } finally { c.release(); settle() }
        }
    }
    @Test fun detailCancelUsesLastPaintBeforeNextFrame() = paintThenPress(false, false)
    @Test fun miniCancelUsesLastPaintBeforeNextFrame() = paintThenPress(true, false)
    @Test fun detailCancelUsesRepaintedPosition() = paintThenPress(false, true)
    @Test fun miniCancelUsesRepaintedPosition() = paintThenPress(true, true)
}
