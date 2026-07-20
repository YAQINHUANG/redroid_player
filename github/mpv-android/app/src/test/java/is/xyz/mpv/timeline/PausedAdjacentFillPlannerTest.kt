package `is`.xyz.mpv.timeline

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PausedAdjacentFillPlannerTest {
    private fun slot(b: Long) = ThumbSlot(b, b + 0.5)

    @Test
    fun pick_skipsCachedAndCapsAtMax() {
        val visible = listOf(slot(0), slot(1), slot(2), slot(3), slot(4))
        val cached = setOf(2L)
        val p = PausedAdjacentFillPlanner(maxSlots = 3)
        val got = p.pickEmptyAdjacent(visible, playheadBucket = 2L) { cached.contains(it) }
        assertEquals(listOf(1L, 3L, 0L), got.map { it.timeBucketSec })
    }

    @Test
    fun pick_emptyWhenAllCached() {
        val visible = listOf(slot(1), slot(2), slot(3))
        val p = PausedAdjacentFillPlanner(3)
        val got = p.pickEmptyAdjacent(visible, 2L) { true }
        assertEquals(emptyList<ThumbSlot>(), got)
    }

    @Test
    fun pick_playheadEmptyFirst() {
        val visible = listOf(slot(5), slot(6), slot(7))
        val p = PausedAdjacentFillPlanner(2)
        val got = p.pickEmptyAdjacent(visible, 6L) { false }
        assertEquals(listOf(6L, 5L), got.map { it.timeBucketSec })
    }

    /** Idle 已填播放头后，maxSlots=3 时相邻会话最多 3 个邻槽（不含播放头）。 */
    @Test
    fun pick_whenPlayheadCached_capsThreeNeighbors() {
        val visible = listOf(slot(0), slot(1), slot(2), slot(3), slot(4), slot(5))
        val cached = setOf(2L)
        val p = PausedAdjacentFillPlanner(maxSlots = 3)
        val got = p.pickEmptyAdjacent(visible, playheadBucket = 2L) { cached.contains(it) }
        assertEquals(listOf(1L, 3L, 0L), got.map { it.timeBucketSec })
        assertEquals(3, got.size)
        assertTrue(got.none { it.timeBucketSec == 2L })
    }

    /** SEEK-B：高 maxSlots 时选满可见窗全部空槽（左右交替，跳过已缓存中心）。 */
    @Test
    fun pick_highMax_fillsAllEmptyVisibleAlternating() {
        val visible = listOf(slot(0), slot(1), slot(2), slot(3), slot(4), slot(5), slot(6))
        val cached = setOf(3L)
        val p = PausedAdjacentFillPlanner(maxSlots = 48)
        val got = p.pickEmptyAdjacent(visible, playheadBucket = 3L) { cached.contains(it) }
        assertEquals(listOf(2L, 4L, 1L, 5L, 0L, 6L), got.map { it.timeBucketSec })
        assertEquals(6, got.size)
        assertTrue(got.none { it.timeBucketSec == 3L })
    }
}
