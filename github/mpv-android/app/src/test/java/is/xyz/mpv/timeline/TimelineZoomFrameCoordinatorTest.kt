package `is`.xyz.mpv.timeline

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TimelineZoomFrameCoordinatorTest {

    @Test
    fun oneFrame_consumesOnlyLatestGestureVelocity() {
        val coordinator = TimelineZoomFrameCoordinator()

        coordinator.record(-500f, 0L)
        coordinator.record(-1_000f, 8L)
        val sample = coordinator.consumeFrame(16L)

        assertEquals(-1_000f, sample?.velocityPxPerSec ?: 0f, 0f)
        assertEquals(16L, sample?.elapsedMs)
        assertNull(coordinator.consumeFrame(32L))
    }

    @Test
    fun nextFrame_usesItsOwnElapsedTime() {
        val coordinator = TimelineZoomFrameCoordinator()

        coordinator.record(-1_000f, 0L)
        coordinator.consumeFrame(16L)
        coordinator.record(-250f, 20L)
        val sample = coordinator.consumeFrame(32L)

        assertEquals(-250f, sample?.velocityPxPerSec ?: 0f, 0f)
        assertEquals(16L, sample?.elapsedMs)
    }

    @Test
    fun reset_dropsPendingVelocity() {
        val coordinator = TimelineZoomFrameCoordinator()
        coordinator.record(50f, 0L)
        coordinator.reset()
        assertNull(coordinator.consumeFrame(16L))
    }
}
