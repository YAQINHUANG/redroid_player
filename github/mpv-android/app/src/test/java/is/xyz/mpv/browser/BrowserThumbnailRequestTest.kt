package `is`.xyz.mpv.browser

import `is`.xyz.mpv.smb.SmbEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotEquals
import org.junit.Test

class BrowserThumbnailRequestTest {

    @Test
    fun `视频项生成带当前目录的 SMB 缩略图请求`() {
        val request = BrowserThumbnailRequest.from(
            rootId = 7L,
            directoryPath = "Movies/2026",
            entry = SmbEntry("clip.MKV", isDirectory = false, size = 123L, mtime = 456L)
        )

        assertNotNull(request)
        assertEquals("Movies/2026/clip.MKV", request!!.path)
        assertEquals("nassmb://smb/r7/Movies/2026/clip.MKV", request.uri)
        assertEquals(7L, request.key.rootId)
        assertEquals(123L, request.key.sizeBytes)
        assertEquals(456L, request.key.mtimeSec)
    }

    @Test
    fun `统一视频白名单覆盖常见容器扩展名`() {
        assertNotNull(
            BrowserThumbnailRequest.from(
                7L,
                "Movies",
                SmbEntry("capture.MXF", isDirectory = false, size = 123L, mtime = 456L)
            )
        )
        assertNotNull(
            BrowserThumbnailRequest.from(
                7L,
                "Movies",
                SmbEntry("legacy.RMVB", isDirectory = false, size = 123L, mtime = 456L)
            )
        )
    }

    @Test
    fun `目录和非视频项不生成缩略图请求`() {
        assertNull(
            BrowserThumbnailRequest.from(
                7L,
                "Movies",
                SmbEntry("Season 1", isDirectory = true, size = 0L, mtime = 0L)
            )
        )
        assertNull(
            BrowserThumbnailRequest.from(
                7L,
                "Movies",
                SmbEntry("cover.jpg", isDirectory = false, size = 123L, mtime = 456L)
            )
        )
    }

    @Test
    fun `文件大小或修改时间变化会使缓存键失效`() {
        val base = SmbEntry("clip.mp4", isDirectory = false, size = 123L, mtime = 456L)
        val same = BrowserThumbnailRequest.from(7L, "Movies", base)!!
        val changedSize = BrowserThumbnailRequest.from(
            7L,
            "Movies",
            base.copy(size = 124L)
        )!!
        val changedMtime = BrowserThumbnailRequest.from(
            7L,
            "Movies",
            base.copy(mtime = 457L)
        )!!

        assertEquals(same.key, BrowserThumbnailRequest.from(7L, "Movies", base)!!.key)
        assertNotEquals(same.key, changedSize.key)
        assertNotEquals(same.key, changedMtime.key)
    }
}
