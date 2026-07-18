package `is`.xyz.mpv.browser

import `is`.xyz.mpv.smb.SmbEntry
import org.junit.Test
import org.junit.Assert.*

// SearchFilter 单元测试：当前已加载目录的名称/类型过滤
// 切换目录清空结果由 FileBrowserFragment 层保证（onDirectoryChanged 时 query=""),
// 此处只验证过滤逻辑本身
class SearchFilterTest {
    private val entries = listOf(
        SmbEntry("X-Men.2011.mkv", false, 0, 0),
        SmbEntry("Movies", true, 0, 0),
        SmbEntry("gravity.mp4", false, 0, 0))

    @Test
    fun `名称过滤`() {
        val r = SearchFilter.filter(entries, "2011", type = null)
        assertEquals(1, r.size)
        assertEquals("X-Men.2011.mkv", r[0].name)
    }

    @Test
    fun `类型过滤仅视频`() {
        val r = SearchFilter.filter(entries, "", type = EntryType.VIDEO)
        assertEquals(2, r.size)
        assertTrue(r.all { !it.isDirectory })
    }

    @Test
    fun `名称与类型组合`() {
        val r = SearchFilter.filter(entries, "x-men", type = EntryType.VIDEO)
        assertEquals(1, r.size)
        assertEquals("X-Men.2011.mkv", r[0].name)
    }

    @Test
    fun `大小写不敏感`() {
        val r = SearchFilter.filter(entries, "GRAVITY", type = null)
        assertEquals(1, r.size)
        assertEquals("gravity.mp4", r[0].name)
    }

    @Test
    fun `空查询且无类型返回全部`() {
        val r = SearchFilter.filter(entries, "", type = null)
        assertEquals(3, r.size)
    }
}
