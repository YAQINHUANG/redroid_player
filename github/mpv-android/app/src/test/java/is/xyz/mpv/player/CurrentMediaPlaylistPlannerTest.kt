package `is`.xyz.mpv.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CurrentMediaPlaylistPlannerTest {

    @Test
    fun `删除中间项后选择原后继项并保留剩余顺序`() {
        val plan = CurrentMediaPlaylistPlanner.plan(
            playlistUris = listOf("a", "b", "c"),
            currentIndex = 1,
            currentUri = "b",
        )

        assertEquals(listOf("a", "c"), plan.remainingUris)
        assertEquals("c", plan.nextUri)
        assertEquals(1, plan.nextIndex)
    }

    @Test
    fun `删除末项后没有后继项且禁止循环`() {
        val plan = CurrentMediaPlaylistPlanner.plan(
            playlistUris = listOf("a", "b"),
            currentIndex = 1,
            currentUri = "b",
        )

        assertEquals(listOf("a"), plan.remainingUris)
        assertNull(plan.nextUri)
        assertNull(plan.nextIndex)
    }

    @Test
    fun `过渡期索引不匹配时按当前URI定位`() {
        val plan = CurrentMediaPlaylistPlanner.plan(
            playlistUris = listOf("a", "b", "c"),
            currentIndex = 0,
            currentUri = "b",
        )

        assertEquals(listOf("a", "c"), plan.remainingUris)
        assertEquals("c", plan.nextUri)
        assertEquals(1, plan.nextIndex)
    }
}
