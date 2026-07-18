package `is`.xyz.mpv.browser

import `is`.xyz.mpv.smb.SmbEntry
import org.junit.Test
import org.junit.Assert.*

class SortManagerTest {
    private val entries = listOf(
        SmbEntry("gravity.mp4", false, 9_700_000_000, 1630000000),
        SmbEntry("Movie Folder", true, 0, 1640000000),
        SmbEntry("X-Men.mkv", false, 9_700_000_000, 1620000000),
        SmbEntry("2026", true, 0, 1650000000))

    @Test
    fun `文件夹恒在文件前`() {
        val sorted = SortManager.sort(entries, SortField.NAME, SortDir.ASC, naturalSort = false)
        assertTrue(sorted[0].isDirectory)
        assertTrue(sorted[1].isDirectory)
        assertFalse(sorted[2].isDirectory)
    }

    @Test
    fun `自然数字排序`() {
        val list = listOf(
            SmbEntry("file10.mkv", false, 0, 0),
            SmbEntry("file2.mkv", false, 0, 0),
            SmbEntry("file1.mkv", false, 0, 0))
        val sorted = SortManager.sort(list, SortField.NAME, SortDir.ASC, naturalSort = true)
        assertEquals(listOf("file1.mkv", "file2.mkv", "file10.mkv"), sorted.map { it.name })
    }

    @Test
    fun `DESC时目录仍在前`() {
        val sorted = SortManager.sort(entries, SortField.NAME, SortDir.DESC, naturalSort = false)
        // 目录组在前（DESC 后内部降序），文件组在后
        assertTrue(sorted[0].isDirectory)
        assertTrue(sorted[1].isDirectory)
        assertFalse(sorted[2].isDirectory)
        // 目录组 ASC：2026 < Movie Folder（数字字符 < 字母），DESC 反转
        assertEquals("Movie Folder", sorted[0].name)
        assertEquals("2026", sorted[1].name)
        // 文件组 ASC：gravity.mp4 < X-Men.mkv（g < x），DESC 反转
        assertEquals("X-Men.mkv", sorted[2].name)
        assertEquals("gravity.mp4", sorted[3].name)
    }

    @Test
    fun `按大小升序`() {
        val list = listOf(
            SmbEntry("big.mkv", false, 10_000, 0),
            SmbEntry("small.mkv", false, 1_000, 0),
            SmbEntry("mid.mkv", false, 5_000, 0))
        val sorted = SortManager.sort(list, SortField.SIZE, SortDir.ASC, naturalSort = false)
        assertEquals(listOf("small.mkv", "mid.mkv", "big.mkv"), sorted.map { it.name })
    }

    @Test
    fun `按修改时间降序`() {
        val list = listOf(
            SmbEntry("old.mkv", false, 0, 1000),
            SmbEntry("new.mkv", false, 0, 3000),
            SmbEntry("mid.mkv", false, 0, 2000))
        val sorted = SortManager.sort(list, SortField.MODIFIED, SortDir.DESC, naturalSort = false)
        assertEquals(listOf("new.mkv", "mid.mkv", "old.mkv"), sorted.map { it.name })
    }
}
