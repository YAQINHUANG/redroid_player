package `is`.xyz.mpv.timeline

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Overlay 退出「降级回退」相关纯逻辑：cancel 世代可复用、Seek 失败经 RESTORING。
 */
class TimelineDegradeTest {

    @Test
    fun mainGrabCancel_usesEpoch_notPermanentMax() {
        var epoch = 0L
        fun cancelAll() { epoch += 1 }
        fun isAlive(e: Long) = e == epoch
        val e0 = epoch
        assertTrue(isAlive(e0))
        cancelAll()
        assertTrue(!isAlive(e0))
        val e1 = epoch
        assertTrue(isAlive(e1))
        cancelAll()
        assertTrue(isAlive(epoch))
        assertTrue(epoch < Long.MAX_VALUE / 4)
    }

    @Test
    fun seekFailed_stateLeavesRestoringReadyForOff() {
        val sm = ScrubStateMachine()
        sm.onPointerDown(ScrubSnapshot(true, false, 1.0, 5.0))
        sm.onEnteredScrubbing()
        sm.onPointerUp()
        sm.onSeekFailed()
        assertEquals(ScrubPhase.RESTORING, sm.phase)
        sm.onRestored()
        assertEquals(ScrubPhase.OFF, sm.phase)
    }

    @Test
    fun disabledPreviewSemantics_nullDoesNotClearLastFrame() {
        var lastFrame: String? = "frame-A"
        val incoming: String? = null
        if (incoming != null) lastFrame = incoming
        assertEquals("frame-A", lastFrame)
    }
}
