package `is`.xyz.mpv.text

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TextReadOnlyChunkerTest {
    @Test
    fun `chunks preserve text and do not split surrogate or crlf`() {
        val source = "a".repeat(3) + "\r\n" + "😀" + "b".repeat(4)
        val chunks = TextReadOnlyChunker.split(source, maxUnits = 4)
        assertEquals(source, chunks.joinToString("") { it.text })
        assertTrue(chunks.none { it.text.endsWith('\r') })
        assertTrue(chunks.none { it.text.startsWith('\n') })
        assertTrue(chunks.none { it.text.endsWith('\uD83D') })
        assertEquals((0 until chunks.size).toList(), chunks.map { it.index })
    }

    @Test
    fun `long line is split into bounded chunks`() {
        val chunks = TextReadOnlyChunker.split("x".repeat(131073))
        assertTrue(chunks.size >= 3)
        assertTrue(chunks.all { it.text.length <= TextReadOnlyChunker.MAX_UTF16_UNITS })
    }
}
