package `is`.xyz.mpv.smb

import org.junit.Test
import org.junit.Assert.*

class SmbUriBuilderTest {
    @Test
    fun `rootId和路径组装为r前缀nassmb URI`() {
        assertEquals("nassmb://smb/r1/Movies/test.mkv",
            SmbUriBuilder.build(1, "Movies/test.mkv"))
    }

    @Test
    fun `rootId为多位数字时正确组装`() {
        assertEquals("nassmb://smb/r12/TV/ep01.mkv",
            SmbUriBuilder.build(12, "TV/ep01.mkv"))
    }

    @Test
    fun `路径以斜杠开头时规范化`() {
        assertEquals("nassmb://smb/r2/Movies/test.mkv",
            SmbUriBuilder.build(2, "/Movies/test.mkv"))
    }

    @Test
    fun `从r前缀URI解析rootId和路径`() {
        val (rootId, path) = SmbUriBuilder.parse("nassmb://smb/r3/TV/ep01.mkv")
        assertEquals(3L, rootId)
        assertEquals("TV/ep01.mkv", path)
    }

    @Test
    fun `无r前缀回退默认根`() {
        val (rootId, path) = SmbUriBuilder.parse("nassmb://smb/Movies/test.mkv")
        assertNull(rootId)  // 无 r 前缀，由 native 降级处理
        assertEquals("Movies/test.mkv", path)
    }

    @Test
    fun `含数字文件夹名不误判为rootId`() {
        val (rootId, path) = SmbUriBuilder.parse("nassmb://smb/r1/2026/backup.mkv")
        assertEquals(1L, rootId)
        assertEquals("2026/backup.mkv", path)
    }

    @Test
    fun `r后非数字时视为无rootId降级`() {
        val (rootId, path) = SmbUriBuilder.parse("nassmb://smb/rMovies/test.mkv")
        assertNull(rootId)  // r 后非数字，降级
        assertEquals("rMovies/test.mkv", path)
    }

    @Test
    fun `严格入口拒绝无root malformed和空路径`() {
        listOf(
            "nassmb://smb/Movies/test.mkv",
            "nassmb://smb/rMovies/test.mkv",
            "nassmb://smb/r1",
            "nassmb://smb/r1/",
        ).forEach { uri ->
            assertNull("应拒绝 $uri", SmbUriBuilder.parseStrict(uri))
        }
    }

    @Test
    fun `严格入口只接受数字root和非空路径`() {
        assertEquals(7L to "Movies/a.mkv", SmbUriBuilder.parseStrict("nassmb://smb/r7/Movies/a.mkv"))
        assertEquals(1L to "%2e%2e/a.mkv", SmbUriBuilder.parseStrict("nassmb://smb/r1/%2e%2e/a.mkv"))
        assertNull(SmbUriBuilder.parseStrict("nassmb://smb/r-1/a.mkv"))
        assertNull(SmbUriBuilder.parseStrict("nassmb://smb/r9223372036854775808/a.mkv"))
    }
}
