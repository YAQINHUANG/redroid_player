package `is`.xyz.mpv.text

import `is`.xyz.mpv.smb.SmbErrorCode
import `is`.xyz.mpv.smb.SmbFileIdentity
import `is`.xyz.mpv.smb.SmbTimestamp
import `is`.xyz.mpv.smb.SmbWireFileType
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class TextNativeWireTest {
    @Test
    fun absentVersionEncodingIsExactlyTheEmpty163ByteAuthorization() {
        org.junit.Assert.assertArrayEquals(
            ByteArray(163), TextNativeWire.encodeVersion(TextVersion(TextPresence.ABSENT, null))
        )
        val present = TextNativeWire.encodeVersion(TextVersion(TextPresence.PRESENT, fingerprint()))
        assertEquals(163, present.size)
        assertEquals(1.toByte(), present[0])
        assertEquals(SmbWireFileType.REGULAR_FILE.wireValue.toByte(), present[1])
    }

    @Test(expected = IllegalArgumentException::class)
    fun absentAuthorizationCannotCarryAnOldPresentFingerprint() {
        TextNativeWire.encodeVersion(TextVersion(TextPresence.ABSENT, fingerprint()))
    }

    @Test
    fun `valid read wire preserves stable fingerprint and bytes`() {
        val version = TextVersion(TextPresence.PRESENT, fingerprint())
        val raw = ByteArray(171 + 3)
        raw[0] = 'T'.code.toByte()
        raw[1] = 'X'.code.toByte()
        raw[2] = 'T'.code.toByte()
        raw[3] = '1'.code.toByte()
        ByteBuffer.wrap(raw).order(ByteOrder.BIG_ENDIAN).putInt(4, SmbErrorCode.OK)
        writeResponseFingerprint(raw)
        raw[171] = 1
        raw[172] = 2
        raw[173] = 3

        val decoded = TextNativeWire.decodeRead(raw)
        assertEquals(SmbErrorCode.OK, decoded.code)
        assertArrayEquals(byteArrayOf(1, 2, 3), decoded.bytes)
        assertEquals(fingerprint(), decoded.fingerprint)
    }

    @Test
    fun `save wire requires fingerprint for success and keeps committed flag`() {
        val raw = ByteArray(171)
        raw[0] = 'T'.code.toByte()
        raw[1] = 'X'.code.toByte()
        raw[2] = 'T'.code.toByte()
        raw[3] = '1'.code.toByte()
        val buffer = ByteBuffer.wrap(raw).order(ByteOrder.BIG_ENDIAN)
        buffer.putInt(4, SmbErrorCode.OK)
        raw[8] = 1
        writeResponseFingerprint(raw)

        val decoded = TextNativeWire.decodeSave(raw)
        assertEquals(SmbErrorCode.OK, decoded.code)
        assertTrue(decoded.committed)
        assertEquals(fingerprint(), decoded.fingerprint)
    }

    @Test
    fun `malformed wire fails closed without exposing payload`() {
        val short = TextNativeWire.decodeRead(byteArrayOf('T'.code.toByte(), 'X'.code.toByte()))
        assertEquals(SmbErrorCode.PROTOCOL, short.code)
        assertTrue(short.bytes.isEmpty())
        assertNull(short.fingerprint)

        val raw = ByteArray(171 + 4)
        raw[0] = 'T'.code.toByte()
        raw[1] = 'X'.code.toByte()
        raw[2] = 'T'.code.toByte()
        raw[3] = '1'.code.toByte()
        ByteBuffer.wrap(raw).order(ByteOrder.BIG_ENDIAN).putInt(4, SmbErrorCode.OK)
        writeResponseFingerprint(raw)
        raw[9 + 1] = 0x80.toByte()
        raw[171] = 9
        raw[172] = 8
        raw[173] = 7
        raw[174] = 6

        val decoded = TextNativeWire.decodeRead(raw)
        assertEquals(SmbErrorCode.PROTOCOL, decoded.code)
        assertTrue(decoded.bytes.isEmpty())
        assertNull(decoded.fingerprint)
    }

    @Test
    fun `non success code remains stable and does not return body`() {
        val raw = ByteArray(171 + 2)
        raw[0] = 'T'.code.toByte()
        raw[1] = 'X'.code.toByte()
        raw[2] = 'T'.code.toByte()
        raw[3] = '1'.code.toByte()
        ByteBuffer.wrap(raw).order(ByteOrder.BIG_ENDIAN).putInt(4, SmbErrorCode.REMOTE_CHANGED)
        writeResponseFingerprint(raw)
        raw[171] = 5
        raw[172] = 4

        val decoded = TextNativeWire.decodeRead(raw)
        assertEquals(SmbErrorCode.REMOTE_CHANGED, decoded.code)
        assertTrue(decoded.bytes.isEmpty())
        assertFalse(decoded.fingerprint == null)
    }

    @Test
    fun `wire preserves file identities whose unsigned high bit is set`() {
        val highBitIdentity = "fedcba9876543210"
        val value = fingerprint().copy(fileIdentity = SmbFileIdentity(true, highBitIdentity))
        val raw = ByteArray(171)
        raw[0] = 'T'.code.toByte()
        raw[1] = 'X'.code.toByte()
        raw[2] = 'T'.code.toByte()
        raw[3] = '1'.code.toByte()
        ByteBuffer.wrap(raw).order(ByteOrder.BIG_ENDIAN).putInt(4, SmbErrorCode.OK)
        TextNativeWire.encodeVersion(TextVersion(TextPresence.PRESENT, value))
            .copyOfRange(1, 163)
            .copyInto(raw, 9)

        assertEquals(highBitIdentity, TextNativeWire.decodeSave(raw).fingerprint?.fileIdentity?.indexHex)
    }

    @Test
    fun `remote deletion conflict preserves absent actual version`() {
        val raw = ByteArray(171)
        raw[0] = 'T'.code.toByte()
        raw[1] = 'X'.code.toByte()
        raw[2] = 'T'.code.toByte()
        raw[3] = '1'.code.toByte()
        ByteBuffer.wrap(raw).order(ByteOrder.BIG_ENDIAN)
            .putInt(4, SmbErrorCode.REMOTE_CHANGED)
        // Native 用 OTHER、零 flags 和零字段表达冲突时远端已不存在。
        raw[9] = SmbWireFileType.OTHER.wireValue.toByte()
        raw.fill('0'.code.toByte(), 43, 171)

        val decoded = TextNativeWire.decodeSave(raw)

        assertEquals(SmbErrorCode.REMOTE_CHANGED, decoded.code)
        assertEquals(TextVersion(TextPresence.ABSENT, null), decoded.actualVersion)
    }

    @Test
    fun `committed flag survives missing post commit fingerprint`() {
        val raw = ByteArray(171)
        raw[0] = 'T'.code.toByte()
        raw[1] = 'X'.code.toByte()
        raw[2] = 'T'.code.toByte()
        raw[3] = '1'.code.toByte()
        ByteBuffer.wrap(raw).order(ByteOrder.BIG_ENDIAN).putInt(4, SmbErrorCode.OK)
        raw[8] = 1
        raw.fill('0'.code.toByte(), 43, 171)

        val decoded = TextNativeWire.decodeSave(raw)

        assertEquals(SmbErrorCode.PROTOCOL, decoded.code)
        assertTrue(decoded.committed)
        assertNull(decoded.fingerprint)
    }

    @Test
    fun `residual paths reject malformed utf8 unsafe paths and trailing bytes`() {
        val malformed = residualWire(byteArrayOf(0xc3.toByte(), 0x28))
        assertEquals(SmbErrorCode.PROTOCOL, TextNativeWire.decodeSave(malformed).code)

        val unsafe = residualWire("/dir/../file.txt".toByteArray(Charsets.UTF_8))
        assertEquals(SmbErrorCode.PROTOCOL, TextNativeWire.decodeSave(unsafe).code)

        val trailing = residualWire("/dir/file.txt".toByteArray(Charsets.UTF_8)) + byteArrayOf(1)
        assertEquals(SmbErrorCode.PROTOCOL, TextNativeWire.decodeSave(trailing).code)
    }

    private fun fingerprint() = TextFileFingerprint(
        type = SmbWireFileType.REGULAR_FILE,
        size = 42L,
        mtime = SmbTimestamp(true, 123L),
        changeTime = SmbTimestamp(true, 456L),
        fileIdentity = SmbFileIdentity(true, "0000000000000042"),
        storageIdentity = "b".repeat(64),
        sha256 = "a".repeat(64)
    )

    private fun writeResponseFingerprint(raw: ByteArray) {
        val request = TextNativeWire.encodeVersion(TextVersion(TextPresence.PRESENT, fingerprint()))
        request.copyOfRange(1, request.size).copyInto(raw, 9)
    }

    private fun residualWire(path: ByteArray): ByteArray {
        val raw = ByteArray(171 + 4 + 4 + path.size)
        raw[0] = 'T'.code.toByte()
        raw[1] = 'X'.code.toByte()
        raw[2] = 'T'.code.toByte()
        raw[3] = '1'.code.toByte()
        ByteBuffer.wrap(raw).order(ByteOrder.BIG_ENDIAN)
            .putInt(4, SmbErrorCode.REMOTE_CHANGED)
            .putInt(171, 1)
            .putInt(175, path.size)
        path.copyInto(raw, 179)
        return raw
    }
}
