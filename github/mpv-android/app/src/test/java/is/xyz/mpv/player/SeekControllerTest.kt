package `is`.xyz.mpv.player

import org.junit.Assert.*
import org.junit.Test

class SeekControllerTest {
    private val c = SeekController(precision = 2)

    @Test
    fun formatTime_hoursAndMinutes() {
        assertEquals("00:42:18", SeekController.formatTime(2538.0))
        assertEquals("01:05:30", SeekController.formatTime(3930.0))
        assertEquals("00:00:05", SeekController.formatTime(5.0))
    }

    @Test
    fun drag_updatesBubble_withoutCommitUntilStop() {
        val mid = c.onStart(progress = 100, durationSec = 100.0)
        assertTrue(mid.dragging)
        assertEquals(50.0, mid.targetSeconds, 0.01)
        assertEquals("00:00:50", mid.bubbleText)
        assertNull(c.pendingCommitOrNull())

        val committed = c.onStop()
        assertEquals(50.0, committed!!, 0.01)
        assertFalse(c.state.dragging)
    }

    @Test
    fun progress_clampedToDuration() {
        val s = c.onStart(progress = 99999, durationSec = 10.0)
        assertEquals(10.0, s.targetSeconds, 0.01)
    }

    @Test
    fun onStart_syncsProgress_soStopWithoutMoveCommitsCurrentNotPrevious() {
        c.onStart(progress = 100, durationSec = 100.0) // 50s
        c.onStop()
        // 新一轮拖动：仅 onStart，无后续 onProgressChanged
        c.onStart(progress = 40, durationSec = 100.0) // 20s
        assertEquals(20.0, c.onStop()!!, 0.01)
    }
}
