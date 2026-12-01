package `is`.xyz.mpv.timeline

import android.content.Intent
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.widget.SeekBar
import android.support.v4.media.session.MediaSessionCompat
import `is`.xyz.mpv.MPVLib
import `is`.xyz.mpv.PropertyChange
import `is`.xyz.mpv.Utils
import `is`.xyz.mpv.player.HomeLaunchMpvShadow
import `is`.xyz.mpv.player.HomeLaunchActivityShadow
import `is`.xyz.mpv.player.PlaybackRequestLifecycle
import `is`.xyz.mpv.player.PlayerControlHarness
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], instrumentedPackages = ["is.xyz.mpv.home"], shadows = [HomeLaunchMpvShadow::class, HomeLaunchActivityShadow::class])
class ReviewCommandOwnershipTest {
    private class Screen(val h: PlayerControlHarness) {
        val media: MediaSessionCompat.Callback = h.value("mediaSessionCallback")
        val requests: PlaybackRequestLifecycle = h.value("playbackRequests")
        val listener get() = h.binding.timelineDetailStrip.listener!!
        fun bind(entry: Long) {
            val request = PlaybackRequestLifecycle.Request(Intent(Intent.ACTION_VIEW), null)
            assertTrue(requests.select(request))
            assertEquals(PlaybackRequestLifecycle.Submission.ACCEPTED, requests.submit(request, false) { entry })
            assertTrue(requests.admit(checkNotNull(requests.start(entry))))
        }
        fun drain() {
            repeat(3) {
                assertTrue(MpvCommandGate.awaitIdle(3_000))
                shadowOf(Looper.getMainLooper()).idle()
            }
        }
        fun stepsWhileQueueBusy(action: () -> Unit) {
            val entered=CountDownLatch(1)
            val release=CountDownLatch(1)
            MpvCommandGate.execute { entered.countDown(); release.await(15,TimeUnit.SECONDS) }
            try { assertTrue(entered.await(3, TimeUnit.SECONDS)); action() } finally { release.countDown() }
            drain()
        }
        fun skipForward() = h.activity.onPropertyChange(PropertyChange.SeekFixed,1f)
        fun moveSeekBarTo(seconds: Int) {
            val bar = h.binding.playbackSeekbar
            val input = h.value<SeekBar.OnSeekBarChangeListener>("seekBarChangeListener")
            bar.max = 240
            input.onStartTrackingTouch(bar)
            input.onProgressChanged(bar, seconds * 2, true)
            input.onStopTrackingTouch(bar)
        }
        fun positionAfterCommands(): Double {
            var position = 12.0
            for (cmd in nativeCommands()) {
                when {
                    cmd.first() == "time-pos" -> position = cmd[1].toDouble()
                    cmd.first() == "seek" && cmd.last() == "relative" -> position += cmd[1].toDouble()
                    cmd.first() == "seek" && cmd.last() == "absolute+exact" -> position = cmd[1].toDouble()
                }
            }
            return position
        }
        fun nativeCommands() = HomeLaunchMpvShadow.events.toList().filter { it.firstOrNull() in setOf("time-pos","seek","pause") }
        fun expected(action: List<String>) = assertTrue("Missing " + action + ", saw " + nativeCommands(), action in nativeCommands())
    }
    private fun screen(paused: Boolean = false, block: Screen.() -> Unit) {
        HomeLaunchMpvShadow.reset()
        PlayerControlHarness().use { harness ->
            harness.gate.onResume()
            harness.set("playerReady", true)
            harness.call("initTrackPreference")
            harness.paused=paused
            HomeLaunchMpvShadow.paused=paused
            val cache = harness.value<Utils.PlaybackStateCache>("psc")
            cache.update("pause", paused)
            cache.update("duration/full", 120.0)
            cache.update("time-pos/full", 12.0)
            val screen=Screen(harness)
            screen.bind(1)
            screen.drain()
            HomeLaunchMpvShadow.events.clear()
            screen.block()
        }
    }
    @Test fun ordinaryPauseAndSeekWorkWithIdleQueue() = screen {
        media.onPause(); drain(); media.onSeekTo(90_000); drain()
        expected(listOf("pause","true"));expected(listOf("time-pos","90.0"))
    }
    @Test fun pauseThenSeekPreservesBothUserIntents() = screen {
        stepsWhileQueueBusy { media.onPause(); media.onSeekTo(90_000) }
        expected(listOf("time-pos","90.0"));expected(listOf("pause","true"))
    }
    @Test fun playThenSeekPreservesBothUserIntents() = screen(paused=true) {
        stepsWhileQueueBusy { media.onPlay(); media.onSeekTo(90_000) }
        expected(listOf("time-pos","90.0"));expected(listOf("pause","false"))
    }
    @Test fun seekThenPausePreservesBothUserIntents() = screen {
        stepsWhileQueueBusy { media.onSeekTo(90_000);media.onPause() }
        expected(listOf("pause","true"));expected(listOf("time-pos","90.0"))
    }
    @Test fun repeatedRelativeStepsAreCumulative() = screen {
        stepsWhileQueueBusy { skipForward();skipForward() }
        val delta=nativeCommands().filter{it.first()=="seek" && it.last()=="relative"}.sumOf{it[1].toDouble()}
        assertEquals("Native commands="+nativeCommands(),20.0,delta,0.001)
    }
    @Test fun ordinaryRelativeStepsWithIdleQueueAccumulate() = screen {
        skipForward();drain();skipForward();drain()
        assertEquals(20.0,nativeCommands().filter{it.first()=="seek"}.sumOf{it[1].toDouble()},0.001)
    }
    @Test fun absoluteThenRelativeKeepsTheSelectedBasePosition() = screen {
        stepsWhileQueueBusy { media.onSeekTo(90_000);skipForward() }
        assertEquals("Native commands=" + nativeCommands(), 100.0, positionAfterCommands(), 0.001)
    }
    @Test fun seekBarCommitThenRelativeStepUsesNewBase() = screen {
        stepsWhileQueueBusy { moveSeekBarTo(90); skipForward() }
        assertEquals("Native commands=" + nativeCommands(), 100.0, positionAfterCommands(), 0.001)
    }
    @Test fun laterSeekBarCommitCanReplaceAPrecedingRelativeStep() = screen {
        stepsWhileQueueBusy { skipForward(); moveSeekBarTo(90) }
        assertEquals("Native commands=" + nativeCommands(), 90.0, positionAfterCommands(), 0.001)
    }
    @Test fun seekBarAndRelativeStepReachThePlayerWithIdleQueue() = screen {
        moveSeekBarTo(90); drain(); skipForward(); drain()
        assertEquals("Native commands=" + nativeCommands(), 100.0, positionAfterCommands(), 0.001)
    }
    @Test fun laterAbsoluteSeekCanReplaceAnEarlierOne() = screen {
        stepsWhileQueueBusy { media.onSeekTo(20_000);media.onSeekTo(90_000) }
        assertEquals(listOf("time-pos","90.0"),nativeCommands().last())
    }
    @Test fun seekDuringPinchIsRetainedWhenFingersAreLifted() = screen(paused=true) {
        listener.onDensityGestureStart();drain()
        assertTrue(listener.canApplyDensityGesture())
        stepsWhileQueueBusy { media.onSeekTo(90_000);listener.onDensityGestureEnd() }
        expected(listOf("time-pos","90.0"))
    }
    @Test fun pinchAndMediaSeekDoNotRunSimultaneously() = screen(paused=true) {
        listener.onDensityGestureStart();drain()
        assertTrue(listener.canApplyDensityGesture())
        media.onSeekTo(90_000);drain()
        val dispatchedBeforeLift=nativeCommands().contains(listOf("time-pos","90.0"))
        assertFalse("Both the media seek and density gesture are active",dispatchedBeforeLift && listener.canApplyDensityGesture())
        listener.onDensityGestureEnd();drain()
        expected(listOf("time-pos","90.0"))
    }
    @Test fun notificationSeekWhileHoldingTwoActualPointersRemainsEffective() = screen(paused = true) {
        val strip = h.binding.timelineDetailStrip
        strip.layout(0, 0, 800, 120)
        val start = SystemClock.uptimeMillis()
        fun touch(action: Int, count: Int, offset: Long) {
            val props = Array(count) { i -> MotionEvent.PointerProperties().apply {
                id = i
                toolType = MotionEvent.TOOL_TYPE_FINGER
            } }
            val coords = Array(count) { i -> MotionEvent.PointerCoords().apply {
                x = 200f + i * 200f
                y = 50f
                pressure = 1f
                size = 1f
            } }
            val e = MotionEvent.obtain(start, start + offset, action, count, props, coords,
                0, 0, 1f, 1f, 0, 0, android.view.InputDevice.SOURCE_TOUCHSCREEN, 0)
            try { assertTrue(strip.dispatchTouchEvent(e)) } finally { e.recycle() }
        }
        val second = 1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT
        touch(MotionEvent.ACTION_DOWN, 1, 0)
        touch(MotionEvent.ACTION_POINTER_DOWN or second, 2, 12)
        drain()
        assertTrue("Pinch started on the view", listener.canApplyDensityGesture())
        stepsWhileQueueBusy {
            media.onSeekTo(90_000)
            touch(MotionEvent.ACTION_POINTER_UP or second, 2, 50)
            touch(MotionEvent.ACTION_UP, 1, 60)
        }
        expected(listOf("time-pos", "90.0"))
        assertFalse(listener.canApplyDensityGesture())
    }
    @Test fun currentFileReplyAndEventsCommitOnce() = screen {
        h.controller.beginScrubForTest();h.controller.endScrubForTest(30.0);drain()
        val id=HomeLaunchMpvShadow.exactSeeks.last().second
        h.activity.eventCommandReply(id,0)
        h.activity.eventPlaybackEntry(1, MPVLib.MpvEvent.MPV_EVENT_SEEK)
        HomeLaunchMpvShadow.position=30.0
        h.activity.eventPlaybackEntry(1, MPVLib.MpvEvent.MPV_EVENT_PLAYBACK_RESTART)
        drain()
        assertFalse(h.controller.isScrubbingForTest)
    }
    @Test fun eventsFromOtherPlaylistEntryCannotCompleteCurrentSeek() = screen {
        h.controller.beginScrubForTest();h.controller.endScrubForTest(30.0);drain()
        h.activity.eventCommandReply(HomeLaunchMpvShadow.exactSeeks.last().second,0)
        h.activity.eventPlaybackEntry(2, MPVLib.MpvEvent.MPV_EVENT_SEEK)
        h.activity.eventPlaybackEntry(2, MPVLib.MpvEvent.MPV_EVENT_PLAYBACK_RESTART)
        drain()
        assertTrue(h.controller.isScrubbingForTest)
        h.activity.eventPlaybackEntry(1, MPVLib.MpvEvent.MPV_EVENT_SEEK)
        HomeLaunchMpvShadow.position=30.0
        h.activity.eventPlaybackEntry(1, MPVLib.MpvEvent.MPV_EVENT_PLAYBACK_RESTART)
        drain()
        assertFalse(h.controller.isScrubbingForTest)
    }
}
