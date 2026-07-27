package `is`.xyz.mpv.smb

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SmbPathPolicyTest {

    @Test
    fun `单级名称拒绝空白分隔符和父目录`() {
        assertTrue(SmbPathPolicy.isValidName("电影 01.mkv"))
        listOf("", " ", ".", "..", "a/b", "a\\b", "a\u0000b").forEach {
            assertFalse("应拒绝名称：$it", SmbPathPolicy.isValidName(it))
        }
        assertFalse(SmbPathPolicy.isValidName("界".repeat(86)))
    }

    @Test
    fun `相对路径拒绝目录穿越反斜杠和超长输入`() {
        assertTrue(SmbPathPolicy.isSafePath(""))
        assertTrue(SmbPathPolicy.isSafePath("/电影/第一集.mkv"))
        listOf("../a", "a/../b", "a/./b", "a\\b", "a\u0000b").forEach {
            assertFalse("应拒绝路径：$it", SmbPathPolicy.isSafePath(it))
        }
        assertFalse(SmbPathPolicy.isSafePath("a".repeat(4096)))
    }
}
