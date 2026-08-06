package `is`.xyz.mpv.smb

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SmbPathPolicyTest {

    @Test
    fun `单级名称拒绝空白分隔符和父目录`() {
        assertTrue(SmbPathPolicy.isValidName("电影 01.mkv"))
        listOf(
            "", " ", ".", "..", "a/b", "a\\b", "a\u0000b", "a:b", "a.", "a ",
            "a\u0001b", "a\u007fb", "a\u0080b"
        ).forEach {
            assertFalse("应拒绝名称：$it", SmbPathPolicy.isValidName(it))
        }
        assertFalse(SmbPathPolicy.isValidName("界".repeat(86)))
    }

    @Test
    fun `相对路径拒绝目录穿越反斜杠和超长输入`() {
        assertTrue(SmbPathPolicy.isSafePath(""))
        assertTrue(SmbPathPolicy.isSafePath("/电影/第一集.mkv"))
        listOf(
            "../a", "a/../b", "a/./b", "a\\b", "a\u0000b", "a:b", "a./b", "a /b",
            "a/\u0001b", "a/\u007fb", "a/\u0080b"
        ).forEach {
            assertFalse("应拒绝路径：$it", SmbPathPolicy.isSafePath(it))
        }
        assertFalse(SmbPathPolicy.isSafePath("a".repeat(4096)))
    }

    @Test
    fun `根子路径规范化为不带首尾斜杠的相对路径`() {
        assertEquals(
            "v15_acceptance_1/rootB",
            SmbPathPolicy.normalizeSubpath("/v15_acceptance_1/rootB/")
        )
    }

    @Test
    fun `根子路径拒绝穿越和反斜杠`() {
        assertNull(SmbPathPolicy.normalizeSubpath("/v15_acceptance_1/../escape"))
        assertNull(SmbPathPolicy.normalizeSubpath("v15_acceptance_1\\rootB"))
    }

    @Test
    fun `空根子路径表示共享根`() {
        assertEquals("", SmbPathPolicy.normalizeSubpath(" / "))
    }

    @Test
    fun `破坏性操作路径必须拒绝空路径和共享根`() {
        assertTrue(SmbPathPolicy.isSafeMutationPath("/电影/第一集.mkv"))
        listOf("", "/", "//", "///", "/./", "/../逃逸").forEach {
            assertFalse("应拒绝破坏性路径：$it", SmbPathPolicy.isSafeMutationPath(it))
        }
    }

    @Test
    fun `不接受未配对 UTF-16 代理项`() {
        assertFalse(SmbPathPolicy.isValidName("bad\uD800"))
        assertFalse(SmbPathPolicy.isSafePath("/bad\uDC00"))
    }
}
