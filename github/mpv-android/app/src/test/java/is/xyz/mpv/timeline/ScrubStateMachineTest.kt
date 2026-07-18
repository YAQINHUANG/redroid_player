package `is`.xyz.mpv.timeline

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScrubStateMachineTest {

    private val snap = ScrubSnapshot(
        wasPlaying = true,
        wasMuted = false,
        speed = 1.5,
        timePosSec = 42.0
    )

    @Test
    fun fullPath_offToOff() {
        val sm = ScrubStateMachine()
        sm.onPointerDown(snap)
        assertEquals(ScrubPhase.ENTERING, sm.phase)
        sm.onEnteredScrubbing()
        assertEquals(ScrubPhase.SCRUBBING, sm.phase)
        val pGen = sm.onMoveRequest()
        assertEquals(ScrubPhase.REQUESTING_PREVIEW, sm.phase)
        assertTrue(sm.acceptPreview(pGen))
        assertEquals(ScrubPhase.SCRUBBING, sm.phase)
        val sGen = sm.onPointerUp()
        assertEquals(ScrubPhase.COMMITTING_SEEK, sm.phase)
        assertTrue(sm.acceptSeekFrame(sGen))
        sm.onSeekFrameConfirmed()
        assertEquals(ScrubPhase.RESTORING, sm.phase)
        sm.onRestored()
        assertEquals(ScrubPhase.OFF, sm.phase)
    }

    @Test
    fun stalePreview_discarded() {
        val sm = ScrubStateMachine()
        sm.onPointerDown(snap)
        sm.onEnteredScrubbing()
        val old = sm.onMoveRequest()
        val newer = sm.onMoveRequest()
        assertTrue(sm.discardIfStalePreview(old))
        assertFalse(sm.acceptPreview(old))
        assertTrue(sm.acceptPreview(newer))
        assertEquals(ScrubPhase.SCRUBBING, sm.phase)
    }

    @Test
    fun staleSeek_discarded() {
        val sm = ScrubStateMachine()
        sm.onPointerDown(snap)
        sm.onEnteredScrubbing()
        val g1 = sm.onPointerUp()
        sm.onCancel()
        assertEquals(ScrubPhase.RESTORING, sm.phase)
        assertNotNull(sm.snapshot)
        sm.onRestored()
        sm.onPointerDown(snap)
        sm.onEnteredScrubbing()
        val g2 = sm.onPointerUp()
        assertTrue(sm.discardIfStaleSeek(g1))
        assertFalse(sm.acceptSeekFrame(g1))
        assertTrue(sm.acceptSeekFrame(g2))
    }

    @Test
    fun onCancel_goesThroughRestoring_keepsSnapshot() {
        val sm = ScrubStateMachine()
        sm.onPointerDown(snap)
        sm.onEnteredScrubbing()
        sm.onCancel()
        assertEquals(ScrubPhase.RESTORING, sm.phase)
        assertEquals(42.0, sm.snapshot!!.timePosSec, 0.001)
        sm.onRestored()
        assertEquals(ScrubPhase.OFF, sm.phase)
    }

    @Test
    fun onSeekFailed_goesToRestoring() {
        val sm = ScrubStateMachine()
        sm.onPointerDown(snap)
        sm.onEnteredScrubbing()
        sm.onPointerUp()
        sm.onSeekFailed()
        assertEquals(ScrubPhase.RESTORING, sm.phase)
        assertNotNull(sm.snapshot)
        sm.onRestored()
        assertEquals(ScrubPhase.OFF, sm.phase)
    }
}
