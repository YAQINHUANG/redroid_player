package `is`.xyz.mpv.timeline

import org.junit.Assert.assertTrue
import org.junit.Test

class ThumbnailSlotPlannerTest {

    @Test
    fun plan_coversVisiblePlusOneScreenEachSide() {
        val m = TimelineCoordinateModel(1000.0, 1000f, 10f) // 可见 100s
        m.playheadT = 500.0
        val planner = ThumbnailSlotPlanner(slotWidthPx = 100f)
        val slots = planner.plan(m)
        val times = slots.map { it.tCenter }
        // 可见 [450,550]，左右各一屏 100s → [350,650]
        assertTrue(times.minOrNull()!! <= 360.0)
        assertTrue(times.maxOrNull()!! >= 640.0)
        assertTrue(slots.map { it.timeBucketSec }.toSet().size == slots.size)
    }
}
