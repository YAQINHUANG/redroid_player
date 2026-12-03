package `is`.xyz.mpv.archive

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.CodingErrorAction
import java.security.MessageDigest
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** SMK1/v2 的受限只读解析器；实际采样和 Host 执行同一实现。 */
object R1RetainedMarkerParser {
    data class Record(val rootId: Long, val storage: String, val directory: String, val token: String,
        val epoch: Long, val generation: Long, val phase: Int, val kind: Int, val digest: String,
        val targetIndex: String, val mappingCount: Int)

    data class Mapping(val temporaryPath: String, val finalPath: String, val backupPath: String,
        val complete: Boolean, val size: Long, val mtime: Long, val change: Long, val fileIndex: Long,
        val sha256: String, val hadOriginal: Boolean, val originalSize: Long, val originalMtime: Long,
        val originalChange: Long, val originalIndex: Long, val originalSha256: String)

    private const val MAX_BYTES = 2097152
    private val HEX = "0123456789abcdef"
    private fun isHex(value: String, count: Int) = value.length == count && value.all { it in HEX }
    private fun hex(raw: ByteArray, start: Int, count: Int): String = buildString(count * 2) {
        for (i in start until start + count) { val n = raw[i].toInt() and 255; append(HEX[n ushr 4]); append(HEX[n and 15]) }
    }
    private fun safePath(path: String, allowEmpty: Boolean): Boolean {
        if (!allowEmpty && path.isEmpty()) return false
        if (path.startsWith('/') || path.endsWith('/') || path.contains("//")) return false
        if (path.any { it == '\\' || it == ':' || it.code in 0..31 || it.code in 127..159 }) return false
        val parts = if (path.isEmpty()) emptyList() else path.split('/')
        return parts.size <= 64 && parts.all {
            it.isNotBlank() && it != "." && it != ".." && !it.endsWith('.') && !it.endsWith(' ') &&
                it.toByteArray(Charsets.UTF_8).size <= 255
        } && path.toByteArray(Charsets.UTF_8).size <= 4095
    }

    /** 接管 raw 并在所有退出路径清零；key 的所有权留给调用方。 */
    fun parse(raw: ByteArray, key: ByteArray, record: Record): Mapping? {
        var digest = ByteArray(0)
        var mac = ByteArray(0)
        var expectedMac = ByteArray(0)
        try {
            check(raw.size in 44..MAX_BYTES && key.size == 32 && key.any { it != 0.toByte() })
            check(record.rootId >= 0 && record.epoch > 0 && record.generation > 0 && record.kind == 1 && record.phase == 1)
            check(record.mappingCount == 1 && isHex(record.storage, 64) && isHex(record.token, 32) &&
                isHex(record.digest, 64) && isHex(record.targetIndex, 16) && record.targetIndex.any { it != '0' })
            check(safePath(record.directory, true))
            digest = MessageDigest.getInstance("SHA-256").digest(raw)
            check(hex(digest, 0, digest.size) == record.digest)
            val b = ByteBuffer.wrap(raw).order(ByteOrder.BIG_ENDIAN)
            check(b.int == 0x534d4b31 && b.get().toInt() == 2 && b.get().toInt() == record.kind &&
                b.get().toInt() == record.phase && b.get().toInt() == 0)
            val length = b.int
            check(length >= 0 && length <= MAX_BYTES - 44 && raw.size == length + 44)
            val payloadEnd = 12 + length
            val hmac = Mac.getInstance("HmacSHA256")
            hmac.init(SecretKeySpec(key, "HmacSHA256")); hmac.update(raw, 0, payloadEnd)
            mac = hmac.doFinal()
            expectedMac = raw.copyOfRange(payloadEnd, raw.size)
            check(MessageDigest.isEqual(mac, expectedMac))
            b.limit(payloadEnd)
            fun text(): String {
                val size = b.short.toInt() and 65535
                check(size <= 4095 && b.remaining() >= size)
                val slice = b.slice(); slice.limit(size)
                val value = Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(slice).toString()
                b.position(b.position() + size)
                return value
            }
            fun readHex(count: Int): String {
                check(b.remaining() >= count)
                return hex(raw, b.position(), count).also { b.position(b.position() + count) }
            }
            check(b.long == record.rootId && b.long == record.epoch && b.long == record.generation)
            check(readHex(16) == record.token && text() == record.directory && readHex(32) == record.storage)
            check((b.short.toInt() and 65535) == record.mappingCount)
            val temporary = text(); val final = text(); val backup = text()
            check(safePath(temporary, false) && safePath(final, false) && safePath(backup, false))
            check(b.get().toInt() == 1)
            val flags = b.get().toInt() and 255
            check(flags and 252 == 0)
            val size = b.long; val mtime = b.long; val change = b.long; val index = b.long
            val sha = readHex(32)
            val originalSize = b.long; val originalMtime = b.long; val originalChange = b.long
            val originalIndex = b.long; val originalSha = readHex(32)
            check(!b.hasRemaining())
            check(size >= 0 && mtime >= 0 && change >= 0 && originalSize >= 0 && originalMtime >= 0 && originalChange >= 0)
            val complete = flags and 1 != 0; val hadOriginal = flags and 2 != 0
            check(if (complete) index != 0L && sha.any { it != '0' } else sha.all { it == '0' })
            check(if (hadOriginal) originalIndex != 0L && originalSha.any { it != '0' }
                else originalSize == 0L && originalMtime == 0L && originalChange == 0L && originalIndex == 0L && originalSha.all { it == '0' })
            val parent = record.directory.takeIf { it.isNotEmpty() }?.plus("/") ?: ""
            check(final.substringBeforeLast('/', "") == record.directory)
            val name = final.substringAfterLast('/')
            check(final != temporary && final != backup && temporary != backup)
            check(!name.startsWith(".${record.token}"))
            val ordinary = temporary == "$parent.${record.token}.tmp.7z" && backup == "$parent.${record.token}.backup-$name"
            val numbered = final.endsWith(".001") && temporary == "$parent.${record.token}.tmp.7z.001" &&
                backup == "$parent.${record.token}.backup-$name.001"
            check(ordinary || numbered)
            return Mapping(temporary, final, backup, complete, size, mtime, change, index, sha,
                hadOriginal, originalSize, originalMtime, originalChange, originalIndex, originalSha)
        } catch (_: Exception) {
            return null
        } finally { raw.fill(0); digest.fill(0); mac.fill(0); expectedMac.fill(0) }
    }
}

/** 固定进程诊断的共用准入；Instrumentation 和 Host 执行同一判定。 */
internal object R1RetainedAdmission {
    data class Identity(val pid: String, val startTicks: String, val uid: String, val user: String,
        val bootId: String, val cmdline: List<String>)
    data class Deadline(val elapsedMs: Long, val uptimeMs: Long)

    fun arguments(names: Set<String>): Boolean = names == setOf("nonce", "manifestHash", "expectedPid",
        "expectedStartTicks", "expectedUid", "expectedUser", "expectedBootId", "expectedCmdline",
        "deadlineElapsedRealtimeMs", "nativeBudgetMs", "expectedKeySha256", "expectedLockSha256",
        "expectedKeyIdentity", "expectedLockIdentity", "expectedApkPath", "expectedNativeIdentity")

    fun process(actual: Identity, expected: Identity): Boolean {
        val frozen = Identity("5361", "13219078", "10100", "0", "4c69afd1-16e1-4c18-8509-8c1903427cde",
            listOf("is.xyz.mpv"))
        return actual == frozen && expected == frozen
    }

    fun deadline(elapsedDeadlineMs: Long, nativeBudgetMs: Long, elapsedNowMs: Long,
        uptimeNowMs: Long): Deadline? {
        if (elapsedNowMs < 0 || uptimeNowMs < 0 || elapsedDeadlineMs <= elapsedNowMs ||
            nativeBudgetMs !in 1..120000) return null
        val remaining = elapsedDeadlineMs - elapsedNowMs
        if (remaining > nativeBudgetMs || uptimeNowMs > Long.MAX_VALUE - remaining) return null
        return Deadline(elapsedDeadlineMs, uptimeNowMs + remaining)
    }

    fun withinDeadline(deadline: Deadline, elapsedNowMs: Long, uptimeNowMs: Long): Boolean =
        elapsedNowMs >= 0 && uptimeNowMs >= 0 && elapsedNowMs < deadline.elapsedMs && uptimeNowMs < deadline.uptimeMs

    fun business(managerPresent: Boolean, instanceStable: Boolean, activeBefore: String?, activeAfter: String?,
        states: List<String>?, readSucceeded: Boolean = true): Boolean {
        if (!readSucceeded || !instanceStable || activeBefore != null || activeAfter != null) return false
        return if (!managerPresent) states == null
            else states != null && states.all { it in setOf("COMPLETED", "FAILED", "CANCELED") }
    }
}
