package `is`.xyz.mpv.timeline

import org.junit.Assert.assertEquals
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

    // H5：缩放期只规划可见窗，避免左右各一屏的额外槽位与分配。
    @Test
    fun plan_visibleOnly_isNarrowerThanPaddedPlan() {
        val m = TimelineCoordinateModel(1000.0, 1000f, 10f)
        m.playheadT = 500.0
        val planner = ThumbnailSlotPlanner(slotWidthPx = 100f)
        // plan 复用缓冲，必须先记下 size，不能同时持有两次返回值再比较。
        val paddedSize = planner.plan(m, visibleOnly = false).size
        val visible = planner.plan(m, visibleOnly = true).toList()
        assertTrue(
            "visibleOnly 槽位数应明显少于含预取边距的 plan",
            visible.size < paddedSize
        )
        val times = visible.map { it.tCenter }
        assertTrue(times.minOrNull()!! >= 440.0)
        assertTrue(times.maxOrNull()!! <= 560.0)
    }

    @Test
    fun plan_reusesBufferIdentityAcrossCalls() {
        val m = TimelineCoordinateModel(1000.0, 1000f, 10f)
        m.playheadT = 500.0
        val planner = ThumbnailSlotPlanner(slotWidthPx = 100f)
        val first = planner.plan(m, visibleOnly = true)
        val second = planner.plan(m, visibleOnly = true)
        assertEquals(
            "连续 plan 应复用同一缓冲实例，避免每帧新 List",
            System.identityHashCode(first),
            System.identityHashCode(second)
        )
    }
}
