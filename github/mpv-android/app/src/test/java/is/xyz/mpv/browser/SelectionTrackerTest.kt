package `is`.xyz.mpv.browser

import org.junit.Test
import org.junit.Assert.*

class SelectionTrackerTest {
    @Test
    fun `选中项计数正确`() {
        val tracker = SelectionTracker()
        tracker.toggle(1L); tracker.toggle(2L)
        assertEquals(2, tracker.selectedCount())
    }

    @Test
    fun `toggle已选项取消选中`() {
        val tracker = SelectionTracker()
        tracker.toggle(1L)
        tracker.toggle(1L)
        assertEquals(0, tracker.selectedCount())
        assertFalse(tracker.isSelected(1L))
    }

    @Test
    fun `全选后所有项选中`() {
        val tracker = SelectionTracker()
        tracker.selectAll(listOf(1L, 2L, 3L))
        assertEquals(3, tracker.selectedCount())
        assertTrue(tracker.isSelected(1L))
    }

    @Test
    fun `反选后仅未选项选中`() {
        val tracker = SelectionTracker()
        tracker.toggle(1L)
        tracker.invertSelection(listOf(1L, 2L, 3L))
        assertEquals(2, tracker.selectedCount())
        assertFalse(tracker.isSelected(1L))
        assertTrue(tracker.isSelected(2L))
        assertTrue(tracker.isSelected(3L))
    }

    @Test
    fun `退出选择模式清除所有选中`() {
        val tracker = SelectionTracker()
        tracker.toggle(1L)
        tracker.exitSelectionMode()
        assertEquals(0, tracker.selectedCount())
        assertFalse(tracker.isSelected(1L))
    }

    @Test
    fun `getSelectedIds返回所有选中项`() {
        val tracker = SelectionTracker()
        tracker.toggle(1L); tracker.toggle(3L)
        assertEquals(setOf(1L, 3L), tracker.getSelectedIds().toSet())
    }
}
