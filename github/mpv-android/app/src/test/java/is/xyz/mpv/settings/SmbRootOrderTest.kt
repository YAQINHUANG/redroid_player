package `is`.xyz.mpv.settings

import org.junit.Assert.*
import org.junit.Test

class SmbRootOrderTest {
    @Test
    fun swapUpDown() {
        val ids = mutableListOf(1L, 2L, 3L)
        assertTrue(SmbRootOrder.move(ids, 1, -1))
        assertEquals(listOf(2L, 1L, 3L), ids)
        assertTrue(SmbRootOrder.move(ids, 0, 1))
        assertEquals(listOf(1L, 2L, 3L), ids)
        assertFalse(SmbRootOrder.move(ids, 0, -1))
        assertFalse(SmbRootOrder.move(ids, 2, 1))
    }
}
