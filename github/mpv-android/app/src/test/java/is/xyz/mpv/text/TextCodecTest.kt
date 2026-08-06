package `is`.xyz.mpv.text

import `is`.xyz.mpv.smb.SmbErrorCode
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TextCodecTest {
    @Test
    fun `utf8 bom is removed once and restored once`() {
        val bytes = byteArrayOf(0xef.toByte(), 0xbb.toByte(), 0xbf.toByte()) + "一\r\n二\r\n".toByteArray()
        val decoded = (TextCodec.decode(bytes) as TextDecodeResult.Success).value
        assertEquals(TextEncoding.UTF8, decoded.encoding)
        assertTrue(decoded.utf8Bom)
        assertEquals(TextLineEnding.CRLF, decoded.lineEnding)
        assertEquals("一\n二\n", decoded.text)
        assertArrayEquals(bytes, TextCodec.encode(decoded, decoded.text))
    }

    @Test
    fun `edited text restores original crlf and cr line endings`() {
        val crlfBytes = "一\r\n二\r\n".toByteArray()
        val crlf = (TextCodec.decode(crlfBytes) as TextDecodeResult.Success).value
        assertEquals("一\n二\n", crlf.text)
        assertArrayEquals("一\r\n二\r\n三\r\n".toByteArray(), TextCodec.encode(crlf, crlf.text + "三\n"))

        val crBytes = "一\r二\r".toByteArray()
        val cr = (TextCodec.decode(crBytes) as TextDecodeResult.Success).value
        assertEquals("一\n二\n", cr.text)
        assertArrayEquals("一\r二\r三\r".toByteArray(), TextCodec.encode(cr, cr.text + "三\n"))
    }

    @Test
    fun `invalid utf8 with bom never falls back to another encoding`() {
        val bytes = byteArrayOf(0xef.toByte(), 0xbb.toByte(), 0xbf.toByte(), 0xff.toByte())
        val result = TextCodec.decode(bytes) as TextDecodeResult.Failure
        assertEquals(SmbErrorCode.UNSUPPORTED_ENCODING, result.code)
    }

    @Test
    fun `invalid utf8 falls back to strict gb18030`() {
        val bytes = byteArrayOf(0xd6.toByte(), 0xd0.toByte(), 0xce.toByte(), 0xc4.toByte())
        val decoded = (TextCodec.decode(bytes) as TextDecodeResult.Success).value
        assertEquals(TextEncoding.GB18030, decoded.encoding)
        assertEquals("中文", decoded.text)
        assertArrayEquals(bytes, TextCodec.encode(decoded, decoded.text))
    }

    @Test
    fun `utf16 and binary controls are rejected without replacement`() {
        val utf16 = byteArrayOf(0xff.toByte(), 0xfe.toByte(), 0x41, 0x00)
        assertEquals(SmbErrorCode.UNSUPPORTED_ENCODING, (TextCodec.decode(utf16) as TextDecodeResult.Failure).code)
        assertEquals(SmbErrorCode.BINARY_CONTENT, (TextCodec.decode(byteArrayOf(0x41, 0x00)) as TextDecodeResult.Failure).code)
        assertEquals(SmbErrorCode.BINARY_CONTENT, TextCodec.validateText("a\u0080b"))
    }

    @Test
    fun `mixed line endings are readable but not editable`() {
        val decoded = (TextCodec.decode("a\n b\r\n".replace(" ", "").toByteArray()) as TextDecodeResult.Success).value
        assertEquals(TextLineEnding.MIXED, decoded.lineEnding)
        assertTrue(!decoded.editable)
        assertEquals(null, TextCodec.encode(decoded, decoded.text))
    }

    @Test
    fun `encoded bom and edit growth cannot cross the 2 mib save limit`() {
        val payload = "a".repeat((2 * 1024 * 1024) - 3).toByteArray()
        val bytes = byteArrayOf(0xef.toByte(), 0xbb.toByte(), 0xbf.toByte()) + payload
        val decoded = (TextCodec.decode(bytes) as TextDecodeResult.Success).value
        assertTrue(decoded.editable)
        assertEquals(null, TextCodec.encode(decoded, decoded.text + "x"))
    }
}
