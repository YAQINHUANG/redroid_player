package `is`.xyz.mpv.timeline

import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import `is`.xyz.mpv.player.HomeLaunchActivityShadow
import `is`.xyz.mpv.player.HomeLaunchMpvShadow
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], instrumentedPackages = ["is.xyz.mpv.home"],
    shadows = [HomeLaunchMpvShadow::class, HomeLaunchActivityShadow::class])
class ReviewActivityPropertyTest {
    private val fixture = ReviewInputTransitionTest()

    private fun replaySwipe(smooth: Boolean, reported: Boolean) =
        fixture.screen(paused = true, realVideo = true, synchronousThumbnails = true) {
            h.set("smoothSeekGesture", smooth)
            media.onSeekTo(75_000)
            drain()
            positionIs(75.0)
            if (reported) {
                h.activity.eventProperty("time-pos/full", 75.0)
                drain()
            }
            val start = SystemClock.uptimeMillis()
            touchVideo(start, 0, MotionEvent.ACTION_DOWN, 140f)
            touchVideo(start, 16, MotionEvent.ACTION_MOVE, 220f)
            touchVideo(start, 32, MotionEvent.ACTION_MOVE, 300f)
            touchVideo(start, 48, MotionEvent.ACTION_UP, 300f)
            drain()
            positionIs(105.0)
        }

    private fun stripTouch(view: View, down: Long, deltaMs: Long, action: Int, vararg xs: Float) {
        val fingers = Array(xs.size) { index ->
            MotionEvent.PointerProperties().apply { id = index; toolType = MotionEvent.TOOL_TYPE_FINGER }
        }
        val coords = Array(xs.size) { index ->
            MotionEvent.PointerCoords().apply { x = xs[index]; y = 60f; pressure = 1f; size = 1f }
        }
        val e = MotionEvent.obtain(down, down + deltaMs, action, xs.size, fingers, coords,
            0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0)
        try { assertTrue(view.dispatchTouchEvent(e)) } finally { e.recycle() }
    }

    private fun replayPinch(startPlaying: Boolean, reported: Boolean) =
        fixture.screen(paused = true, synchronousThumbnails = true) {
            if (startPlaying) {
                media.onPlay()
                drain()
                pausedIs(false)
                if (reported) {
                    h.activity.eventProperty("pause", false)
                    drain()
                }
            }
            val view = h.binding.timelineDetailStrip
            view.measure(View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(120, View.MeasureSpec.EXACTLY))
            view.layout(0, 0, 800, 120)
            view.bindModel(c.model)
            val start = SystemClock.uptimeMillis()
            val secondPointer = 1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT
            stripTouch(view, start, 0, MotionEvent.ACTION_DOWN, 370f)
            stripTouch(view, start, 12, MotionEvent.ACTION_POINTER_DOWN or secondPointer, 370f, 430f)
            drain()
            assertTrue("Pinch must have acquired the player", strip.canApplyDensityGesture())
            pausedIs(true)
            stripTouch(view, start, 36, MotionEvent.ACTION_MOVE, 300f, 500f)
            view.flushZoomFrameForTest(start + 52)
            stripTouch(view, start, 68, MotionEvent.ACTION_POINTER_UP or secondPointer, 300f, 500f)
            stripTouch(view, start, 84, MotionEvent.ACTION_UP, 300f)
            drain()
            pausedIs(!startPlaying)
        }

    @Test fun keyframeSwipeBeforeActivityReceivesPosition() = replaySwipe(false, false)
    @Test fun keyframeSwipeAfterActivityReceivesPosition() = replaySwipe(false, true)
    @Test fun smoothSwipeBeforeActivityReceivesPosition() = replaySwipe(true, false)
    @Test fun smoothSwipeAfterActivityReceivesPosition() = replaySwipe(true, true)
    @Test fun physicalPinchBeforeActivityReceivesPlaying() = replayPinch(true, false)
    @Test fun physicalPinchAfterActivityReceivesPlaying() = replayPinch(true, true)
    @Test fun physicalPinchPreservesPausedPlayback() = replayPinch(false, true)
}
