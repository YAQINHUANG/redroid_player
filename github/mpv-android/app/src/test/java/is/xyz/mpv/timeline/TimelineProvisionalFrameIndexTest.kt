package `is`.xyz.mpv.timeline

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TimelineProvisionalFrameIndexTest {

    @Test
    fun nearestFrame_usesClosestCenterWithinOverlappingSlotIntervals() {
        val index = TimelineProvisionalFrameIndex<String>()
        index.replace(
            frames = listOf(
                TimelineProvisionalFrame(centerSec = 10.0, value = "ten"),
                TimelineProvisionalFrame(centerSec = 20.0, value = "twenty")
            ),
            sourceSlotDurationSec = 4.0
        )

        assertEquals("ten", index.nearest(targetCenterSec = 11.0, targetSlotDurationSec = 2.0))
        assertEquals(
            "twenty",
            index.nearest(targetCenterSec = 18.5, targetSlotDurationSec = 2.0)
        )
    }

    @Test
    fun nearestFrame_rejectsNonOverlappingSlotIntervals() {
        val index = TimelineProvisionalFrameIndex<String>()
        index.replace(
            frames = listOf(TimelineProvisionalFrame(centerSec = 10.0, value = "ten")),
            sourceSlotDurationSec = 4.0
        )

        assertNull(index.nearest(targetCenterSec = 15.0, targetSlotDurationSec = 2.0))
    }

    @Test
    fun clear_removesProvisionalFrames() {
        val index = TimelineProvisionalFrameIndex<String>()
        index.replace(
            frames = listOf(TimelineProvisionalFrame(centerSec = 10.0, value = "ten")),
            sourceSlotDurationSec = 4.0
        )

        index.clear()

        assertNull(index.nearest(targetCenterSec = 10.0, targetSlotDurationSec = 2.0))
    }
}
