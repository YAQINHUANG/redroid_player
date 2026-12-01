package `is`.xyz.mpv.timeline

import android.os.SystemClock
import android.view.MotionEvent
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
@Config(sdk = [34], instrumentedPackages = ["is.xyz.mpv.home"],
    shadows = [HomeLaunchMpvShadow::class, HomeLaunchActivityShadow::class])
class ReviewAdmissionTest {
    private val fixture = ReviewInputTransitionTest()

    private fun readySignals(loadedEarly: Boolean, restartEarly: Boolean, fallback: Boolean,
                             reportWrongEntry: Boolean = false) = fixture.screen(paused = true) {
        playlistStartsWhileIncomplete()
        val eventEntry = if (reportWrongEntry) 999L else 2L
        fun loaded() { h.activity.eventPlaybackEntry(eventEntry, MpvEvent.MPV_EVENT_FILE_LOADED); drain() }
        fun restarted() { h.activity.eventPlaybackEntry(eventEntry, MpvEvent.MPV_EVENT_PLAYBACK_RESTART); drain() }
        if (loadedEarly) loaded()
        if (restartEarly) restarted()
        if (fallback) repeat(25) { main.idleFor(Duration.ofMillis(55)); drain() }
        else {
            HomeLaunchMpvShadow.queue.add("second.mkv")
            HomeLaunchMpvShadow.playingIndex = 1
            repeat(3) { main.idleFor(Duration.ofMillis(55)); drain() }
        }
        assertTrue(checkNotNull(files.playing()).admitted)
        if (!loadedEarly) loaded()
        if (!restartEarly) restarted()
        assertEquals("After admission, loaded and restarted for entry=" + eventEntry +
            ", current=" + files.playing()?.entryId, !reportWrongEntry,
            checkNotNull(files.result()).outcome.played)
    }
    @Test fun selectedEntryLoadedAndRestartedWhileWaitingIsReportedAsPlayed() = readySignals(true, true, false)
    @Test fun selectedEntryLoadedEarlyAndRestartedAfterAdmissionIsReportedAsPlayed() = readySignals(true, false, false)
    @Test fun selectedEntryLoadedAfterAdmissionIsReportedAsPlayed() = readySignals(false, false, false)
    @Test fun fallbackRetainsReadyEventsForTheUnchangedPlayingEntry() = readySignals(true, true, true)
    @Test fun fallbackReadyEventsAfterAdmissionAreHandledNormally() = readySignals(false, false, true)
    @Test fun pendingEventsFromAnUnrelatedEntryCannotMarkTheNewEntryPlayed() = readySignals(true, true, false, true)

    private fun realBarAcrossEndAndStart(endAfterNewSelection: Boolean, newDuration: Boolean) =
        fixture.screen(paused = true, realVideo = true) {
        bar.layout(0, 0, 800, 64)
        h.activity.eventProperty("duration/full", 120.0)
        drain()
        assertEquals("A's actual UI duration", 240, bar.max)
        if (endAfterNewSelection) {
            request(2, true)
            h.activity.eventEndFile(1, MpvEvent.MPV_END_FILE_REASON_STOP, 0, 0)
        } else {
            h.activity.eventEndFile(1, MpvEvent.MPV_END_FILE_REASON_STOP, 0, 0)
            request(2, true)
        }
        h.activity.eventStartFile(2)
        main.idle()
        assertTrue(checkNotNull(files.playing()).admitted)
        c.setPlaybackUri("file:///B.mkv")
        HomeLaunchMpvShadow.position = 5.0
        h.activity.eventProperty("time-pos/full", 5.0)
        if (newDuration) h.activity.eventProperty("duration/full", 120.0)
        drain()
        val hasRange = bar.isEnabled && bar.max > 0
        if (newDuration) assertTrue("B ready must expose a working seekbar", hasRange)
        if (hasRange) {
            val t = SystemClock.uptimeMillis()
            for ((dt, action, x) in listOf(Triple(0L, MotionEvent.ACTION_DOWN, 150f),
                    Triple(20L, MotionEvent.ACTION_MOVE, 600f), Triple(40L, MotionEvent.ACTION_UP, 600f))) {
                val e = MotionEvent.obtain(t, t + dt, action, x, 30f, 0)
                try { assertTrue(bar.dispatchTouchEvent(e)) } finally { e.recycle() }
            }
            drain()
        }
        val zero = events().any { it.first() == "seek" && it[1].toDouble() == 0.0 }
        assertFalse("B started at 5, visible range=" + bar.max + ", cached duration=" + cache.duration +
            ", native events=" + events(), zero)
        if (newDuration) assertTrue(HomeLaunchMpvShadow.position > 60.0)
    }
    @Test fun newSelectionBeforeRetiredEndCannotConvertPhysicalDragIntoZero() = realBarAcrossEndAndStart(true, false)
    @Test fun retiredEndBeforeNewSelectionCannotConvertPhysicalDragIntoZero() = realBarAcrossEndAndStart(false, false)
    @Test fun physicalDragWorksAfterNewSelectedFileReportsItsDuration() = realBarAcrossEndAndStart(true, true)
}
