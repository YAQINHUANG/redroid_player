package `is`.xyz.mpv.timeline

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TimelineGestureLockTest {

    @Test
    fun videoDown_locksUntilUp() {
        val lock = TimelineGestureLock()
        assertTrue(lock.tryAcquire(GestureLockOwner.VIDEO))
        assertFalse(lock.tryAcquire(GestureLockOwner.TIMELINE))
        lock.release(GestureLockOwner.VIDEO)
        assertTrue(lock.tryAcquire(GestureLockOwner.TIMELINE))
    }

    @Test
    fun scrubActive_blocksSeekBar() {
        val lock = TimelineGestureLock()
        lock.tryAcquire(GestureLockOwner.TIMELINE)
        assertFalse(lock.allowsSeekBar())
        assertFalse(lock.allowsVideoGestures())
        lock.release(GestureLockOwner.TIMELINE)
        assertTrue(lock.allowsSeekBar())
    }

    @Test
    fun seekBar_blocksTimeline() {
        val lock = TimelineGestureLock()
        lock.tryAcquire(GestureLockOwner.SEEKBAR)
        assertFalse(lock.tryAcquire(GestureLockOwner.TIMELINE))
        assertEquals(GestureLockOwner.SEEKBAR, lock.owner)
    }
}
