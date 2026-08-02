package `is`.xyz.mpv.browser

import `is`.xyz.mpv.smb.SmbEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class BrowserFolderCountRequestTest {

    @Test
    fun `目录项生成当前目录下的直接子目录请求`() {
        val request = BrowserFolderCountRequest.from(
            rootId = 7L,
            directoryPath = "Movies/2026",
            entry = SmbEntry("Season 1", isDirectory = true, size = 0L, mtime = 456L)
        )

        assertNotNull(request)
        assertEquals(7L, request!!.rootId)
        assertEquals("Movies/2026/Season 1", request.path)
        assertEquals(456L, request.mtimeSec)
        assertEquals(request.key, BrowserFolderCountRequest.from(
            7L,
            "Movies/2026",
            SmbEntry("Season 1", isDirectory = true, size = 0L, mtime = 456L)
        )!!.key)
    }

    @Test
    fun `文件项和不安全目录不生成计数请求`() {
        assertNull(
            BrowserFolderCountRequest.from(
                7L,
                "Movies",
                SmbEntry("clip.mp4", isDirectory = false, size = 123L, mtime = 456L)
            )
        )
        assertNull(
            BrowserFolderCountRequest.from(
                7L,
                "Movies",
                SmbEntry("..", isDirectory = true, size = 0L, mtime = 456L)
            )
        )
    }

    @Test
    fun `目录修改时间变化会使计数缓存键失效`() {
        val same = BrowserFolderCountRequest.from(
            7L,
            "Movies",
            SmbEntry("Season 1", isDirectory = true, size = 0L, mtime = 456L)
        )!!
        val changed = BrowserFolderCountRequest.from(
            7L,
            "Movies",
            SmbEntry("Season 1", isDirectory = true, size = 0L, mtime = 457L)
        )!!

        assertNotEquals(same.key, changed.key)
    }
}
