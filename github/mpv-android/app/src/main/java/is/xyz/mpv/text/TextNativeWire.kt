package `is`.xyz.mpv.text

import `is`.xyz.mpv.smb.SmbErrorCode
import `is`.xyz.mpv.smb.SmbFileIdentity
import `is`.xyz.mpv.smb.SmbPathPolicy
import `is`.xyz.mpv.smb.SmbTimestamp
import `is`.xyz.mpv.smb.SmbWireFileType
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction

data class TextNativeReadResult(
    val code: Int,
    val bytes: ByteArray,
    val fingerprint: TextFileFingerprint?
)

data class TextNativeSaveResult(
    val code: Int,
    val committed: Boolean,
    val fingerprint: TextFileFingerprint?,
    val residualPaths: List<String> = emptyList(),
    val actualVersion: TextVersion? = null
)

object TextNativeWire {
    private const val FINGERPRINT_BYTES = 163
    private const val RESULT_HEADER_BYTES = 171
    private val MAGIC = byteArrayOf('T'.code.toByte(), 'X'.code.toByte(), 'T'.code.toByte(), '1'.code.toByte())

    fun encodeVersion(version: TextVersion): ByteArray {
        val result = ByteArray(FINGERPRINT_BYTES)
        val fingerprint = version.fingerprint
        result[0] = if (version.presence == TextPresence.PRESENT) 1 else 0
        if (fingerprint == null) return result
        require(version.presence == TextPresence.PRESENT)
        require(fingerprint.type == SmbWireFileType.REGULAR_FILE)
        result[1] = fingerprint.type.wireValue.toByte()
        var flags = 0
        if (fingerprint.mtime.available) flags = flags or 1
        if (fingerprint.changeTime.available) flags = flags or 2
        if (fingerprint.fileIdentity.available) flags = flags or 4
        if (fingerprint.storageIdentity != null) flags = flags or 8
        result[2] = flags.toByte()
        val buffer = ByteBuffer.wrap(result).order(ByteOrder.BIG_ENDIAN)
        buffer.position(3)
        buffer.putLong(fingerprint.size)
        buffer.putLong(if (fingerprint.mtime.available) fingerprint.mtime.ticksSince1601 else 0L)
        buffer.putLong(if (fingerprint.changeTime.available) fingerprint.changeTime.ticksSince1601 else 0L)
        buffer.putLong(if (fingerprint.fileIdentity.available) fingerprint.fileIdentity.indexHex.toULong(16).toLong() else 0L)
        val hash = fingerprint.sha256.lowercase()
        require(hash.length == 64 && hash.all { it in "0123456789abcdef" })
        hash.toByteArray(Charsets.US_ASCII).copyInto(result, 35)
        val storage = fingerprint.storageIdentity ?: "0".repeat(64)
        require(storage.length == 64 && storage.all { it in "0123456789abcdef" })
        storage.toByteArray(Charsets.US_ASCII).copyInto(result, 99)
        return result
    }

    fun decodeRead(raw: ByteArray?): TextNativeReadResult {
        if (raw == null || raw.size < RESULT_HEADER_BYTES || !raw.copyOfRange(0, 4).contentEquals(MAGIC)) {
            return TextNativeReadResult(SmbErrorCode.PROTOCOL, ByteArray(0), null)
        }
        val fingerprint = decodeFingerprint(raw, 9)
        val codeBuffer = ByteBuffer.wrap(raw).order(ByteOrder.BIG_ENDIAN)
        codeBuffer.position(4)
        val code = codeBuffer.getInt()
        if (code != SmbErrorCode.OK) return TextNativeReadResult(code, ByteArray(0), fingerprint)
        if (fingerprint == null) return TextNativeReadResult(SmbErrorCode.PROTOCOL, ByteArray(0), null)
        return TextNativeReadResult(code, raw.copyOfRange(RESULT_HEADER_BYTES, raw.size), fingerprint)
    }

    fun decodeSave(raw: ByteArray?): TextNativeSaveResult {
        if (raw == null || raw.size < RESULT_HEADER_BYTES || !raw.copyOfRange(0, 4).contentEquals(MAGIC)) {
            return TextNativeSaveResult(SmbErrorCode.PROTOCOL, false, null)
        }
        val buffer = ByteBuffer.wrap(raw).order(ByteOrder.BIG_ENDIAN)
        buffer.position(4)
        val code = buffer.int
        val committed = buffer.get().toInt() != 0
        val fingerprint = decodeFingerprint(raw, 9)
        val actualVersion = when {
            fingerprint != null -> TextVersion(TextPresence.PRESENT, fingerprint)
            code == SmbErrorCode.REMOTE_CHANGED && isAbsentFingerprint(raw, 9) ->
                TextVersion(TextPresence.ABSENT, null)
            else -> null
        }
        val residualPaths = decodeResidualPaths(raw)
        if (residualPaths == null) {
            return TextNativeSaveResult(SmbErrorCode.PROTOCOL, false, null)
        }
        return if (code == SmbErrorCode.OK && fingerprint == null) {
            TextNativeSaveResult(SmbErrorCode.PROTOCOL, committed, null, residualPaths)
        } else {
            TextNativeSaveResult(code, committed, fingerprint, residualPaths, actualVersion)
        }
    }

    /** Native 的默认 fingerprint 全零且类型为 OTHER，表示远端对象已不存在。 */
    private fun isAbsentFingerprint(raw: ByteArray, offset: Int): Boolean {
        if ((raw[offset].toInt() and 0xff) != SmbWireFileType.OTHER.wireValue) return false
        if (raw[offset + 1].toInt() != 0) return false
        val numericFieldsAreZero = raw.copyOfRange(offset + 2, offset + 34)
            .all { value -> value == 0.toByte() }
        val hashesAreZero = raw.copyOfRange(offset + 34, offset + FINGERPRINT_BYTES - 1)
            .all { value -> value == '0'.code.toByte() }
        return numericFieldsAreZero && hashesAreZero
    }

    private fun decodeResidualPaths(raw: ByteArray): List<String>? {
        if (raw.size == RESULT_HEADER_BYTES) return emptyList()
        if (raw.size < RESULT_HEADER_BYTES + 4) return null
        val buffer = ByteBuffer.wrap(raw).order(ByteOrder.BIG_ENDIAN)
        buffer.position(RESULT_HEADER_BYTES)
        val count = buffer.int
        if (count < 0 || count > 3) return null
        val paths = ArrayList<String>(count)
        repeat(count) {
            if (buffer.remaining() < 4) return null
            val length = buffer.int
            if (length <= 0 || length > 4095 || buffer.remaining() < length) return null
            val bytes = ByteArray(length)
            buffer.get(bytes)
            val path = try {
                Charsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes))
                    .toString()
            } catch (_: CharacterCodingException) {
                return null
            }
            if (!SmbPathPolicy.isSafeMutationPath(path)) {
                return null
            }
            paths += path
        }
        return if (!buffer.hasRemaining()) paths else null
    }

    private fun decodeFingerprint(raw: ByteArray, offset: Int): TextFileFingerprint? {
        val type = SmbWireFileType.fromWire(raw[offset].toInt() and 0xff) ?: return null
        val flags = raw[offset + 1].toInt() and 0xff
        if (flags and 0xf0 != 0) return null
        val buffer = ByteBuffer.wrap(raw).order(ByteOrder.BIG_ENDIAN)
        buffer.position(offset + 2)
        val size = buffer.getLong()
        val mtime = buffer.getLong()
        val change = buffer.getLong()
        val index = buffer.getLong()
        // size/time 是有符号 Long 的非负字段；IndexNumber 是完整 64 位无符号 hex，
        // 高位为 1 时在 ByteBuffer 中表现为负 Long，不能因此拒绝合法身份。
        if (size < 0L || mtime < 0L || change < 0L) return null
        if (type != SmbWireFileType.REGULAR_FILE) return null
        if (flags and 1 == 0 && mtime != 0L) return null
        if (flags and 2 == 0 && change != 0L) return null
        if (flags and 4 == 0 && index != 0L) return null
        val hash = raw.copyOfRange(offset + 34, offset + 98).toString(Charsets.US_ASCII)
        if (hash.length != 64 || hash.any { it !in "0123456789abcdef" }) return null
        val storage = raw.copyOfRange(offset + 98, offset + 162).toString(Charsets.US_ASCII)
        val storageIdentity = if (flags and 8 != 0) {
            storage.takeIf { it.length == 64 && it.all { value -> value in "0123456789abcdef" } }
                ?: return null
        } else {
            if (storage.any { it != '0' }) return null
            null
        }
        if ((flags and 4) != 0 && index == 0L) return null
        return TextFileFingerprint(
            type = type,
            size = size,
            mtime = SmbTimestamp(flags and 1 != 0, mtime),
            changeTime = SmbTimestamp(flags and 2 != 0, change),
            fileIdentity = if (flags and 4 != 0) SmbFileIdentity(
                true,
                java.lang.Long.toUnsignedString(index, 16).padStart(16, '0')
            )
                else SmbFileIdentity.unavailable(),
            storageIdentity = storageIdentity,
            sha256 = hash
        )
    }
}
