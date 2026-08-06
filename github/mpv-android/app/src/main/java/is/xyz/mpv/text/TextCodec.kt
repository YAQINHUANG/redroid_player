package `is`.xyz.mpv.text

import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

enum class TextEncoding(val charsetName: String) {
    UTF8("UTF-8"),
    GB18030("GB18030")
}

enum class TextLineEnding {
    LF, CRLF, CR, NONE, MIXED
}

data class DecodedText(
    val text: String,
    val encoding: TextEncoding,
    val utf8Bom: Boolean,
    val lineEnding: TextLineEnding,
    val editable: Boolean
)

sealed class TextDecodeResult {
    data class Success(val value: DecodedText) : TextDecodeResult()
    data class Failure(val code: Int) : TextDecodeResult()
}

object TextCodec {
    fun decode(bytes: ByteArray): TextDecodeResult {
        if (bytes.size > TextFilePolicy.READ_ONLY_LIMIT_BYTES) {
            return TextDecodeResult.Failure(`is`.xyz.mpv.smb.SmbErrorCode.TOO_LARGE)
        }
        val utf8Bom = bytes.startsWith(byteArrayOf(0xef.toByte(), 0xbb.toByte(), 0xbf.toByte()))
        if (hasUtf16Or32Bom(bytes)) {
            return TextDecodeResult.Failure(`is`.xyz.mpv.smb.SmbErrorCode.UNSUPPORTED_ENCODING)
        }
        val payload = if (utf8Bom) bytes.copyOfRange(3, bytes.size) else bytes
        val utf8 = decodeStrict(payload, TextEncoding.UTF8)
        val pair = (if (utf8Bom && utf8 == null) {
            null
        } else if (utf8 != null) {
            TextEncoding.UTF8 to utf8
        } else {
            decodeStrict(payload, TextEncoding.GB18030)?.let { TextEncoding.GB18030 to it }
        }) ?: return TextDecodeResult.Failure(`is`.xyz.mpv.smb.SmbErrorCode.UNSUPPORTED_ENCODING)
        val text = pair.second.toString()
        validateText(text)?.let { return TextDecodeResult.Failure(it) }
        val lineEnding = detectLineEnding(text)
        val editable = lineEnding != TextLineEnding.MIXED &&
            TextFilePolicy.isEditable(bytes.size.toLong())
        return TextDecodeResult.Success(
            DecodedText(
                text = if (editable) normalizeLineEndings(text) else text,
                encoding = pair.first,
                utf8Bom = utf8Bom && pair.first == TextEncoding.UTF8,
                lineEnding = lineEnding,
                editable = editable
            )
        )
    }

    fun encode(value: DecodedText, text: String): ByteArray? {
        if (value.lineEnding == TextLineEnding.MIXED) return null
        validateText(text)?.let { return null }
        val normalized = normalizeLineEndings(text)
        val serialized = when (value.lineEnding) {
            TextLineEnding.CRLF -> normalized.replace("\n", "\r\n")
            TextLineEnding.CR -> normalized.replace("\n", "\r")
            else -> normalized
        }
        val charset = Charset.forName(value.encoding.charsetName)
        val encoder = charset.newEncoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        val encoded = try {
            encoder.encode(CharBuffer.wrap(serialized)).let { buffer ->
                ByteArray(buffer.remaining()).also { buffer.get(it) }
            }
        } catch (_: CharacterCodingException) {
            return null
        }
        val result = if (value.encoding == TextEncoding.UTF8 && value.utf8Bom) {
            byteArrayOf(0xef.toByte(), 0xbb.toByte(), 0xbf.toByte()) + encoded
        } else encoded
        return result.takeIf { it.size.toLong() <= TextFilePolicy.EDITABLE_LIMIT_BYTES }
    }

    fun validateText(text: String): Int? {
        var index = 0
        while (index < text.length) {
            val value = text[index]
            if (value == '\u0000' || (value < ' ' && value != '\t' && value != '\n' && value != '\r') ||
                value in '\u0080'..'\u009f'
            ) return `is`.xyz.mpv.smb.SmbErrorCode.BINARY_CONTENT
            if (value.isHighSurrogate()) {
                if (index + 1 >= text.length || !text[index + 1].isLowSurrogate()) {
                    return `is`.xyz.mpv.smb.SmbErrorCode.UNSUPPORTED_ENCODING
                }
                index++
            } else if (value.isLowSurrogate()) {
                return `is`.xyz.mpv.smb.SmbErrorCode.UNSUPPORTED_ENCODING
            }
            index++
        }
        return null
    }

    fun detectLineEnding(text: String): TextLineEnding {
        var lf = 0
        var crlf = 0
        var cr = 0
        var index = 0
        while (index < text.length) {
            when (text[index]) {
                '\r' -> if (index + 1 < text.length && text[index + 1] == '\n') {
                    crlf++
                    index++
                } else cr++
                '\n' -> lf++
            }
            index++
        }
        val kinds = listOf(lf > 0, crlf > 0, cr > 0).count { it }
        return when {
            kinds == 0 -> TextLineEnding.NONE
            kinds > 1 -> TextLineEnding.MIXED
            crlf > 0 -> TextLineEnding.CRLF
            cr > 0 -> TextLineEnding.CR
            else -> TextLineEnding.LF
        }
    }

    private fun normalizeLineEndings(text: String): String =
        text.replace("\r\n", "\n").replace('\r', '\n')

    private fun decodeStrict(bytes: ByteArray, encoding: TextEncoding): CharBuffer? = try {
        Charset.forName(encoding.charsetName).newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes))
    } catch (_: CharacterCodingException) {
        null
    }

    private fun hasUtf16Or32Bom(bytes: ByteArray): Boolean =
        bytes.startsWith(byteArrayOf(0xff.toByte(), 0xfe.toByte())) ||
            bytes.startsWith(byteArrayOf(0xfe.toByte(), 0xff.toByte())) ||
            bytes.startsWith(byteArrayOf(0xff.toByte(), 0xfe.toByte(), 0x00, 0x00)) ||
            bytes.startsWith(byteArrayOf(0x00, 0x00, 0xfe.toByte(), 0xff.toByte()))

    private fun ByteArray.startsWith(prefix: ByteArray): Boolean =
        size >= prefix.size && prefix.indices.all { this[it] == prefix[it] }
}
