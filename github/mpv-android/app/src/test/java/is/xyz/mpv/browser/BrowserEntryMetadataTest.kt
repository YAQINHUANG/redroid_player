package `is`.xyz.mpv.browser

import org.junit.Assert.assertEquals
import org.junit.Test

class BrowserEntryMetadataTest {

    @Test
    fun `文件大小使用文件管理器可读格式`() {
        assertEquals("0 B", BrowserEntryMetadata.formatSize(0L))
        assertEquals("1.5 KB", BrowserEntryMetadata.formatSize(1536L))
        assertEquals("2.0 GB", BrowserEntryMetadata.formatSize(2L * 1024 * 1024 * 1024))
    }

    @Test
    fun `文件夹数量显示项数并区分加载和失败`() {
        assertEquals("0 项", BrowserEntryMetadata.formatFolderCount(0, loading = false))
        assertEquals("3 项", BrowserEntryMetadata.formatFolderCount(3, loading = false))
        assertEquals("…", BrowserEntryMetadata.formatFolderCount(null, loading = true))
        assertEquals("—", BrowserEntryMetadata.formatFolderCount(null, loading = false))
    }

    @Test
    fun `无效更新时间为空有效更新时间显示中文日期`() {
        assertEquals("", BrowserEntryMetadata.formatModified(0L))
        assertEquals("2026年1月2日", BrowserEntryMetadata.formatModified(1_767_355_200L))
    }
}
