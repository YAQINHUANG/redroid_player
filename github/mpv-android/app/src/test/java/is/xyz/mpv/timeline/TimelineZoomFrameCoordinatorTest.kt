package `is`.xyz.mpv.timeline

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TimelineZoomFrameCoordinatorTest {

    @Test
    fun oneFrame_accumulatesAllGestureDeltas() {
        val coordinator = TimelineZoomFrameCoordinator()

        coordinator.record(-10f)
        coordinator.record(-20f)
        val delta = coordinator.consumeFrame()

        assertEquals(-30f, delta ?: 0f, 0f)
        assertNull(coordinator.consumeFrame())
    }

    @Test
    fun nextFrame_startsFromZeroAccumulation() {
        val coordinator = TimelineZoomFrameCoordinator()

        coordinator.record(-100f)
        coordinator.consumeFrame()
        coordinator.record(40f)
        val delta = coordinator.consumeFrame()

        assertEquals(40f, delta ?: 0f, 0f)
    }

    @Test
    fun reset_dropsPendingDelta() {
        val coordinator = TimelineZoomFrameCoordinator()
        coordinator.record(50f)
        coordinator.reset()
        assertNull(coordinator.consumeFrame())
    }
}
