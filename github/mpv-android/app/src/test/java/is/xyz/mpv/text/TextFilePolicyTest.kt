package `is`.xyz.mpv.text

import `is`.xyz.mpv.smb.SmbErrorCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TextFilePolicyTest {
    @Test
    fun `only txt suffix is eligible regardless of case`() {
        assertTrue(TextFilePolicy.isTextFileName("README.TXT"))
        assertTrue(TextFilePolicy.isEligiblePath("/docs/README.TXT"))
        listOf("README", "README.md", "README.json").forEach {
            assertFalse(TextFilePolicy.isTextFileName(it.substringAfterLast('/')))
            assertFalse(TextFilePolicy.isEligiblePath("/docs/$it".replace("/docs//", "/docs/")))
        }
        assertTrue(TextFilePolicy.isTextFileName(".txt"))
    }

    @Test
    fun `read and edit limits are byte limits`() {
        val editable = TextFilePolicy.EDITABLE_LIMIT_BYTES
        val readable = TextFilePolicy.READ_ONLY_LIMIT_BYTES
        assertTrue(TextFilePolicy.isEditable(editable - 1))
        assertTrue(TextFilePolicy.isEditable(editable))
        assertFalse(TextFilePolicy.isEditable(editable + 1))
        assertTrue(TextFilePolicy.isReadOnly(editable + 1))
        assertTrue(TextFilePolicy.isReadOnly(readable))
        assertFalse(TextFilePolicy.isReadOnly(readable + 1))
        assertEquals(null, TextFilePolicy.validateRead("/a.txt", readable))
        assertEquals(SmbErrorCode.TOO_LARGE, TextFilePolicy.validateRead("/a.txt", readable + 1))
    }

    @Test
    fun `mutation depth stops at sixty four path components`() {
        val accepted = "/" + List(63) { "d$it" }.joinToString("/") + "/a.txt"
        val rejected = "/" + List(64) { "d$it" }.joinToString("/") + "/a.txt"
        assertTrue(TextFilePolicy.validateDirectoryDepth(accepted))
        assertFalse(TextFilePolicy.validateDirectoryDepth(rejected))
    }
}
