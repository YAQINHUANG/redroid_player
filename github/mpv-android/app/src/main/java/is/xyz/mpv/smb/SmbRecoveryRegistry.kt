package `is`.xyz.mpv.smb

import java.io.File
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.channels.OverlappingFileLockException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

private fun ByteArray.smbToHex(): String = joinToString("") { "%02x".format(it.toInt() and 0xff) }

/** 恢复日志阶段；数值显式固定，禁止依赖 enum ordinal。 */
enum class SmbRecoveryPhase(val wireValue: Int) {
    WRITING(1),
    PREPARED(2),
    COMMITTED(3);

    companion object {
        fun fromWire(value: Int): SmbRecoveryPhase? = values().firstOrNull { it.wireValue == value }
    }
}

enum class SmbRecoveryKind(val wireValue: Int, val maxMappings: Int) {
    COMPRESSION(1, 999),
    TEXT(2, 3);

    companion object {
        fun fromWire(value: Int): SmbRecoveryKind? = values().firstOrNull { it.wireValue == value }
    }
}

data class SmbRecoveryRecord(
    val rootId: Long,
    val storageIdentity: String,
    val directory: String,
    val token: String,
    val sessionEpoch: Long,
    val generation: Long,
    val phase: SmbRecoveryPhase,
    val kind: SmbRecoveryKind,
    val markerSha256: String,
    val targetIndexHex: String,
    val mappingCount: Int
) {
    init {
        require(rootId >= 0L) { "rootId 无效" }
        require(storageIdentity.matches(HEX_64)) { "storageIdentity 无效" }
        require(directory.toByteArray(Charsets.UTF_8).size <= MAX_DIRECTORY_BYTES)
        require(SmbPathPolicy.isSafePath(directory)) { "恢复目录无效" }
        require(token.matches(HEX_32)) { "token 无效" }
        require(sessionEpoch > 0L && generation > 0L) { "代次无效" }
        require(markerSha256.matches(HEX_64)) { "marker SHA-256 无效" }
        require(targetIndexHex.matches(HEX_16) && targetIndexHex != ZERO_16) {
            "目录 IndexNumber 无效"
        }
        require(mappingCount in 0..kind.maxMappings) { "映射数量超限" }
    }

    companion object {
        private val HEX_16 = Regex("[0-9a-f]{16}")
        private val HEX_32 = Regex("[0-9a-f]{32}")
        private val HEX_64 = Regex("[0-9a-f]{64}")
        private const val ZERO_16 = "0000000000000000"
        private const val MAX_DIRECTORY_BYTES = 4095
        private const val MAX_MARKER_SHA_BYTES = 32

        fun newToken(random: SecureRandom = SecureRandom()): String {
            val bytes = ByteArray(16)
            random.nextBytes(bytes)
            return bytes.smbToHex()
        }

        fun zeroMarkerSha256() = "0".repeat(MAX_MARKER_SHA_BYTES * 2)
    }
}

data class SmbRecoveryRegistryRead(
    val code: Int,
    val records: List<SmbRecoveryRecord> = emptyList()
)

data class SmbRecoveryBegin(
    val code: Int,
    val record: SmbRecoveryRecord? = null
)

/** marker 中不允许出现正文、密码或凭据，只记录可恢复对象的稳定身份。 */
data class SmbRecoveryMapping(
    /** 本任务隐藏临时文件。 */
    val temporaryPath: String,
    /** 本任务最终文件。 */
    val finalPath: String,
    /** 本任务短 token 备份文件。 */
    val backupPath: String,
    val wireType: Int,
    /** 完整写出后携带哈希；写入中至少携带已创建临时文件的稳定身份才允许自动清理。 */
    val complete: Boolean,
    val size: Long,
    val mtimeTicks: Long,
    val changeTimeTicks: Long,
    val fileIdentity: String,
    val sha256: String,
    val hadOriginal: Boolean,
    val originalSize: Long,
    val originalMtimeTicks: Long,
    val originalChangeTimeTicks: Long,
    val originalFileIdentity: String,
    val originalSha256: String
)

data class SmbRecoveryMarkerPreparation(
    val markerPath: String,
    val markerSha256: String,
    val rawBytes: Int
)

/**
 * noBackupFilesDir 中的可信恢复注册表。
 *
 * 文件锁固定在独立 recovery-registry.lock 上；registry 替换不会替换锁 inode。
 * 该类只操作本地文件，调用者必须在外层目录协调锁内完成 SMB 事务，不能反向调用 SMB。
 */
class SmbRecoveryRegistry(private val noBackupFilesDir: File) {
    private val monitor = Any()
    private val random = SecureRandom()
    private val sessionEpochValue = synchronized(random) {
        var value = random.nextLong() and Long.MAX_VALUE
        if (value == 0L) value = 1L
        value
    }
    private val keyPath = noBackupFilesDir.toPath().resolve(KEY_FILE)
    private val registryPath = noBackupFilesDir.toPath().resolve(REGISTRY_FILE)
    private val lockPath = noBackupFilesDir.toPath().resolve(LOCK_FILE)

    val sessionEpoch: Long
        get() = sessionEpochValue

    fun isCurrentSession(record: SmbRecoveryRecord): Boolean =
        record.sessionEpoch == sessionEpochValue

    fun load(): SmbRecoveryRegistryRead = synchronized(monitor) {
        withFileLock { readUnlocked() } ?: SmbRecoveryRegistryRead(SmbErrorCode.FILE_IN_USE)
    }

    fun register(record: SmbRecoveryRecord): Int = synchronized(monitor) {
        withFileLock {
            val current = readUnlocked()
            if (current.code != SmbErrorCode.OK) return@withFileLock current.code
            if (current.records.any { it.token == record.token }) return@withFileLock SmbErrorCode.RECOVERY_UNTRUSTED
            if (current.records.size >= MAX_RECORDS) return@withFileLock SmbErrorCode.TOO_LARGE
            val merged = current.records + record
            writeUnlocked(merged)
        } ?: SmbErrorCode.FILE_IN_USE
    }

    /** 在一次 registry 锁临界区内分配 generation 并登记未授权 WRITING 记录。 */
    fun begin(
        rootId: Long,
        storageIdentity: String,
        directory: String,
        targetIndexHex: String,
        kind: SmbRecoveryKind,
        mappingCount: Int
    ): SmbRecoveryBegin = synchronized(monitor) {
        withFileLock {
            val current = readUnlocked()
            if (current.code != SmbErrorCode.OK) return@withFileLock SmbRecoveryBegin(current.code)
            if (current.records.size >= MAX_RECORDS) {
                return@withFileLock SmbRecoveryBegin(SmbErrorCode.TOO_LARGE)
            }
            val maximum = current.records
                .filter { it.rootId == rootId && it.directory == directory && it.kind == kind }
                .maxOfOrNull { it.generation } ?: 0L
            if (maximum == Long.MAX_VALUE) return@withFileLock SmbRecoveryBegin(SmbErrorCode.TOO_LARGE)
            val record = try {
                SmbRecoveryRecord(
                    rootId = rootId,
                    storageIdentity = storageIdentity,
                    directory = directory,
                    token = newUniqueToken(current.records),
                    sessionEpoch = sessionEpochValue,
                    generation = maximum + 1L,
                    phase = SmbRecoveryPhase.WRITING,
                    kind = kind,
                    markerSha256 = SmbRecoveryRecord.zeroMarkerSha256(),
                    targetIndexHex = targetIndexHex,
                    mappingCount = mappingCount
                )
            } catch (_: IllegalArgumentException) {
                return@withFileLock SmbRecoveryBegin(SmbErrorCode.RECOVERY_UNTRUSTED)
            }
            val code = writeUnlocked(current.records + record)
            if (code == SmbErrorCode.OK) SmbRecoveryBegin(code, record)
            else SmbRecoveryBegin(code)
        } ?: SmbRecoveryBegin(SmbErrorCode.FILE_IN_USE)
    }

    fun authorize(
        token: String,
        markerSha256: String,
        phase: SmbRecoveryPhase,
        generation: Long = -1L
    ): Int =
        synchronized(monitor) {
            if (!token.matches(Regex("[0-9a-f]{32}")) || !markerSha256.matches(Regex("[0-9a-f]{64}"))) {
                return@synchronized SmbErrorCode.RECOVERY_UNTRUSTED
            }
            if (markerSha256 == SmbRecoveryRecord.zeroMarkerSha256()) {
                return@synchronized SmbErrorCode.RECOVERY_UNTRUSTED
            }
            withFileLock {
                val current = readUnlocked()
                if (current.code != SmbErrorCode.OK) return@withFileLock current.code
                val index = current.records.indexOfFirst { it.token == token }
                if (index < 0) return@withFileLock SmbErrorCode.RECOVERY_UNTRUSTED
                val previous = current.records[index]
                if (phase.wireValue < previous.phase.wireValue ||
                    phase.wireValue > previous.phase.wireValue + 1
                ) return@withFileLock SmbErrorCode.RECOVERY_UNTRUSTED
                if (generation != -1L && generation != previous.generation) {
                    return@withFileLock SmbErrorCode.RECOVERY_UNTRUSTED
                }
                val replacement = previous.copy(phase = phase, markerSha256 = markerSha256)
                val merged = current.records.toMutableList()
                merged[index] = replacement
                writeUnlocked(merged)
            } ?: SmbErrorCode.FILE_IN_USE
        }

    /** 返回当前目录/事务类型下一个严格递增的 generation。 */
    fun nextGeneration(rootId: Long, directory: String, kind: SmbRecoveryKind): Long =
        synchronized(monitor) {
            withFileLock {
                val current = readUnlocked()
                if (current.code != SmbErrorCode.OK) return@withFileLock 0L
                val maximum = current.records
                    .filter { it.rootId == rootId && it.directory == directory && it.kind == kind }
                    .maxOfOrNull { it.generation } ?: 0L
                if (maximum == Long.MAX_VALUE) 0L else maximum + 1L
            } ?: 0L
        }

    /**
     * 在独立 registry 锁内生成与 Native 统一的 marker 摘要。
     * 只返回路径和摘要，不把 marker 原文、HMAC key 或任何正文交给调用方。
     */
    fun prepareMarker(
        record: SmbRecoveryRecord,
        mappings: List<SmbRecoveryMapping>,
        phase: SmbRecoveryPhase = SmbRecoveryPhase.WRITING
    ): SmbRecoveryMarkerPreparation? = synchronized(monitor) {
        if (mappings.size > record.kind.maxMappings || mappings.size != record.mappingCount) {
            return@synchronized null
        }
        if (mappings.any { !validMarkerMapping(it) }) return@synchronized null
        withFileLock {
            val current = readUnlocked()
            val registered = current.records.firstOrNull { it.token == record.token }
                ?: return@withFileLock null
            if (registered.rootId != record.rootId || registered.directory != record.directory ||
                registered.storageIdentity != record.storageIdentity ||
                registered.generation != record.generation || registered.kind != record.kind ||
                phase.wireValue < registered.phase.wireValue ||
                phase.wireValue > registered.phase.wireValue + 1) {
                return@withFileLock null
            }
            val key = readKey() ?: return@withFileLock null
            try {
                val raw = encodeMarker(record, mappings, phase, key)
                val digest = MessageDigest.getInstance("SHA-256").digest(raw)
                SmbRecoveryMarkerPreparation(
                    markerPath = markerPath(record.directory, record.token, phase),
                    markerSha256 = digest.smbToHex(),
                    rawBytes = raw.size
                )
            } finally {
                key.fill(0)
            }
        }
    }

    fun remove(token: String): Int = synchronized(monitor) {
        if (!token.matches(Regex("[0-9a-f]{32}"))) return@synchronized SmbErrorCode.RECOVERY_UNTRUSTED
        withFileLock {
            val current = readUnlocked()
            if (current.code != SmbErrorCode.OK) return@withFileLock current.code
            val merged = current.records.filterNot { it.token == token }
            if (merged.size == current.records.size) return@withFileLock SmbErrorCode.NOT_FOUND
            writeUnlocked(merged)
        } ?: SmbErrorCode.FILE_IN_USE
    }

    private fun <T> withFileLock(block: () -> T): T? {
        return try {
            noBackupFilesDir.mkdirs()
            FileChannel.open(
                lockPath,
                StandardOpenOption.CREATE,
                StandardOpenOption.READ,
                StandardOpenOption.WRITE
            ).use { channel ->
                channel.lock().use { _: FileLock -> block() }
            }
        } catch (_: OverlappingFileLockException) {
            null
        } catch (_: java.nio.channels.NonReadableChannelException) {
            null
        } catch (_: java.io.IOException) {
            null
        }
    }

    private fun readUnlocked(): SmbRecoveryRegistryRead {
        if (!Files.exists(registryPath)) return SmbRecoveryRegistryRead(SmbErrorCode.OK)
        val raw = try {
            if (Files.size(registryPath) > MAX_REGISTRY_BYTES) {
                return SmbRecoveryRegistryRead(SmbErrorCode.RECOVERY_UNTRUSTED)
            }
            Files.readAllBytes(registryPath)
        } catch (_: java.io.IOException) {
            return SmbRecoveryRegistryRead(SmbErrorCode.RECOVERY_UNTRUSTED)
        }
        return try {
            parse(raw)
        } finally {
            raw.fill(0)
        }
    }

    private fun parse(raw: ByteArray): SmbRecoveryRegistryRead {
        if (raw.size < HEADER_BYTES + HMAC_BYTES) return SmbRecoveryRegistryRead(SmbErrorCode.RECOVERY_UNTRUSTED)
        val header = raw.copyOfRange(0, HEADER_BYTES)
        if (!header.copyOfRange(0, MAGIC.size).contentEquals(MAGIC) ||
            header[MAGIC.size].toInt() != VERSION.toInt()
        ) return SmbRecoveryRegistryRead(SmbErrorCode.RECOVERY_UNTRUSTED)
        val payloadLength = readInt(header, MAGIC.size + 1)
        if (payloadLength < 2 || payloadLength > MAX_REGISTRY_BYTES ||
            HEADER_BYTES.toLong() + payloadLength.toLong() + HMAC_BYTES != raw.size.toLong()
        ) return SmbRecoveryRegistryRead(SmbErrorCode.RECOVERY_UNTRUSTED)
        val key = readKey() ?: return SmbRecoveryRegistryRead(SmbErrorCode.RECOVERY_UNTRUSTED)
        val expected = hmac(key, raw.copyOfRange(0, HEADER_BYTES + payloadLength))
        val actual = raw.copyOfRange(HEADER_BYTES + payloadLength, raw.size)
        val trusted = MessageDigest.isEqual(expected, actual)
        key.fill(0)
        expected.fill(0)
        actual.fill(0)
        if (!trusted) return SmbRecoveryRegistryRead(SmbErrorCode.RECOVERY_UNTRUSTED)
        return parsePayload(raw.copyOfRange(HEADER_BYTES, HEADER_BYTES + payloadLength))
    }

    private fun parsePayload(payload: ByteArray): SmbRecoveryRegistryRead = try {
        parsePayloadInternal(payload)
    } catch (_: RuntimeException) {
        SmbRecoveryRegistryRead(SmbErrorCode.RECOVERY_UNTRUSTED)
    }

    private fun parsePayloadInternal(payload: ByteArray): SmbRecoveryRegistryRead {
        val buffer = ByteBuffer.wrap(payload).order(ByteOrder.BIG_ENDIAN)
        if (buffer.remaining() < 2) return SmbRecoveryRegistryRead(SmbErrorCode.RECOVERY_UNTRUSTED)
        val count = buffer.short.toInt() and 0xffff
        if (count > MAX_RECORDS) return SmbRecoveryRegistryRead(SmbErrorCode.RECOVERY_UNTRUSTED)
        val result = ArrayList<SmbRecoveryRecord>(count)
        val tokens = HashSet<String>(count)
        repeat(count) {
            if (buffer.remaining() < FIXED_RECORD_BYTES) return SmbRecoveryRegistryRead(SmbErrorCode.RECOVERY_UNTRUSTED)
            val rootId = buffer.long
            val kind = SmbRecoveryKind.fromWire(buffer.get().toInt() and 0xff)
                ?: return SmbRecoveryRegistryRead(SmbErrorCode.RECOVERY_UNTRUSTED)
            val phase = SmbRecoveryPhase.fromWire(buffer.get().toInt() and 0xff)
                ?: return SmbRecoveryRegistryRead(SmbErrorCode.RECOVERY_UNTRUSTED)
            val epoch = buffer.long
            val generation = buffer.long
            val mappings = buffer.short.toInt() and 0xffff
            val storageIdentity = buffer.readHex(32) ?: return SmbRecoveryRegistryRead(SmbErrorCode.RECOVERY_UNTRUSTED)
            val targetIndex = buffer.readHex(8) ?: return SmbRecoveryRegistryRead(SmbErrorCode.RECOVERY_UNTRUSTED)
            val token = buffer.readHex(16) ?: return SmbRecoveryRegistryRead(SmbErrorCode.RECOVERY_UNTRUSTED)
            val markerSha = buffer.readHex(32) ?: return SmbRecoveryRegistryRead(SmbErrorCode.RECOVERY_UNTRUSTED)
            val directoryLength = buffer.short.toInt() and 0xffff
            if (directoryLength > 4095 || directoryLength > buffer.remaining()) {
                return SmbRecoveryRegistryRead(SmbErrorCode.RECOVERY_UNTRUSTED)
            }
            val directoryBytes = ByteArray(directoryLength)
            buffer.get(directoryBytes)
            val directory = decodeUtf8Strict(directoryBytes)
                ?: return SmbRecoveryRegistryRead(SmbErrorCode.RECOVERY_UNTRUSTED)
            directoryBytes.fill(0)
            val record = try {
                SmbRecoveryRecord(
                    rootId, storageIdentity, directory, token, epoch, generation,
                    phase, kind, markerSha, targetIndex, mappings
                )
            } catch (_: IllegalArgumentException) {
                return SmbRecoveryRegistryRead(SmbErrorCode.RECOVERY_UNTRUSTED)
            }
            if (!tokens.add(token)) return SmbRecoveryRegistryRead(SmbErrorCode.RECOVERY_UNTRUSTED)
            result += record
        }
        return if (buffer.remaining() == 0) {
            SmbRecoveryRegistryRead(SmbErrorCode.OK, result)
        } else {
            SmbRecoveryRegistryRead(SmbErrorCode.RECOVERY_UNTRUSTED)
        }
    }

    private fun decodeUtf8Strict(value: ByteArray): String? = try {
        Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(value))
            .toString()
    } catch (_: CharacterCodingException) {
        null
    }

    private fun writeUnlocked(records: List<SmbRecoveryRecord>): Int {
        if (records.size > MAX_RECORDS || records.map { it.token }.toSet().size != records.size) {
            return SmbErrorCode.RECOVERY_UNTRUSTED
        }
        val payload = try {
            encodePayload(records)
        } catch (_: IllegalArgumentException) {
            return SmbErrorCode.RECOVERY_UNTRUSTED
        }
        if (payload.size + HEADER_BYTES + HMAC_BYTES > MAX_REGISTRY_BYTES) {
            payload.fill(0)
            return SmbErrorCode.TOO_LARGE
        }
        val key = readOrCreateKey() ?: run {
            payload.fill(0)
            return SmbErrorCode.RECOVERY_UNTRUSTED
        }
        val header = ByteBuffer.allocate(HEADER_BYTES).order(ByteOrder.BIG_ENDIAN)
            .put(MAGIC).put(VERSION).putInt(payload.size).array()
        val signed = header + payload
        val mac = hmac(key, signed)
        val raw = signed + mac
        val temp = noBackupFilesDir.toPath().resolve(REGISTRY_TEMP_FILE)
        try {
            Files.write(temp, raw, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE)
            FileChannel.open(temp, StandardOpenOption.WRITE).use { it.force(true) }
            try {
                Files.move(temp, registryPath, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(temp, registryPath, StandardCopyOption.REPLACE_EXISTING)
            }
            forceParentDirectory()
            return SmbErrorCode.OK
        } catch (_: java.io.IOException) {
            return SmbErrorCode.UNKNOWN
        } finally {
            try { Files.deleteIfExists(temp) } catch (_: java.io.IOException) { }
            key.fill(0)
            payload.fill(0)
            signed.fill(0)
            mac.fill(0)
            raw.fill(0)
        }
    }

    private fun readOrCreateKey(): ByteArray? {
        if (Files.exists(keyPath)) return readKey()
        val key = ByteArray(KEY_BYTES)
        random.nextBytes(key)
        val temp = noBackupFilesDir.toPath().resolve(KEY_TEMP_FILE)
        return try {
            Files.write(temp, key, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE)
            FileChannel.open(temp, StandardOpenOption.WRITE).use { it.force(true) }
            try {
                Files.move(temp, keyPath, StandardCopyOption.ATOMIC_MOVE)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(temp, keyPath)
            }
            forceParentDirectory()
            key.copyOf()
        } catch (_: java.io.IOException) {
            null
        } finally {
            try { Files.deleteIfExists(temp) } catch (_: java.io.IOException) { }
            key.fill(0)
        }
    }

    private fun newUniqueToken(records: List<SmbRecoveryRecord>): String {
        while (true) {
            val token = SmbRecoveryRecord.newToken(random)
            if (records.none { it.token == token }) return token
        }
    }

    private fun readKey(): ByteArray? {
        val key = try { Files.readAllBytes(keyPath) } catch (_: java.io.IOException) { return null }
        if (key.size != KEY_BYTES || key.all { it == 0.toByte() }) {
            key.fill(0)
            return null
        }
        return key
    }

    private fun encodePayload(records: List<SmbRecoveryRecord>): ByteArray {
        val dirs = records.map { it.directory.toByteArray(Charsets.UTF_8) }
        val bytes = 2 + records.size * FIXED_RECORD_BYTES + dirs.sumOf { it.size }
        require(bytes <= MAX_REGISTRY_BYTES)
        val buffer = ByteBuffer.allocate(bytes).order(ByteOrder.BIG_ENDIAN)
        buffer.putShort(records.size.toShort())
        records.forEachIndexed { index, record ->
            val directory = dirs[index]
            buffer.putLong(record.rootId)
            buffer.put(record.kind.wireValue.toByte())
            buffer.put(record.phase.wireValue.toByte())
            buffer.putLong(record.sessionEpoch)
            buffer.putLong(record.generation)
            buffer.putShort(record.mappingCount.toShort())
            buffer.put(record.storageIdentity.hexToBytes(32))
            buffer.put(record.targetIndexHex.hexToBytes(8))
            buffer.put(record.token.hexToBytes(16))
            buffer.put(record.markerSha256.hexToBytes(32))
            buffer.putShort(directory.size.toShort())
            buffer.put(directory)
        }
        dirs.forEach { it.fill(0) }
        return buffer.array()
    }

    private fun validMarkerMapping(mapping: SmbRecoveryMapping): Boolean {
        val zeroIndex = "0000000000000000"
        val zeroSha = SmbRecoveryRecord.zeroMarkerSha256()
        if (!SmbPathPolicy.isSafeMutationPath(mapping.temporaryPath) ||
            !SmbPathPolicy.isSafeMutationPath(mapping.finalPath) ||
            !SmbPathPolicy.isSafeMutationPath(mapping.backupPath) ||
            mapping.wireType != SmbWireFileType.REGULAR_FILE.wireValue ||
            mapping.size < 0L || mapping.mtimeTicks < 0L ||
            mapping.changeTimeTicks < 0L || mapping.originalSize < 0L ||
            mapping.originalMtimeTicks < 0L || mapping.originalChangeTimeTicks < 0L ||
            !mapping.fileIdentity.matches(Regex("[0-9a-f]{16}")) ||
            !mapping.sha256.matches(Regex("[0-9a-f]{64}")) ||
            !mapping.originalFileIdentity.matches(Regex("[0-9a-f]{16}")) ||
            !mapping.originalSha256.matches(Regex("[0-9a-f]{64}"))) return false
        if (mapping.complete != (mapping.fileIdentity != zeroIndex && mapping.sha256 != zeroSha)) {
            return false
        }
        if (mapping.complete && (mapping.fileIdentity == zeroIndex || mapping.sha256 == zeroSha)) {
            return false
        }
        if (!mapping.complete && (mapping.fileIdentity != zeroIndex || mapping.sha256 != zeroSha)) {
            return false
        }
        if (!mapping.hadOriginal &&
            (mapping.originalSize != 0L || mapping.originalMtimeTicks != 0L ||
                mapping.originalChangeTimeTicks != 0L || mapping.originalFileIdentity != zeroIndex ||
                mapping.originalSha256 != zeroSha)) return false
        if (mapping.hadOriginal &&
            (mapping.originalFileIdentity == zeroIndex || mapping.originalSha256 == zeroSha)) return false
        return mapping.temporaryPath.toByteArray(Charsets.UTF_8).size <= 4095 &&
            mapping.finalPath.toByteArray(Charsets.UTF_8).size <= 4095 &&
            mapping.backupPath.toByteArray(Charsets.UTF_8).size <= 4095
    }

    private fun encodeMarker(
        record: SmbRecoveryRecord,
        mappings: List<SmbRecoveryMapping>,
        phase: SmbRecoveryPhase,
        key: ByteArray
    ): ByteArray {
        val payloadStream = ByteArrayOutputStream()
        DataOutputStream(payloadStream).use { output ->
            output.writeLong(record.rootId)
            output.writeLong(record.sessionEpoch)
            output.writeLong(record.generation)
            output.write(record.token.hexToBytes(16))
            writeUtf8(output, record.directory)
            output.write(record.storageIdentity.hexToBytes(32))
            output.writeShort(mappings.size)
            mappings.forEach { mapping ->
                writeUtf8(output, mapping.temporaryPath)
                writeUtf8(output, mapping.finalPath)
                writeUtf8(output, mapping.backupPath)
                output.writeByte(mapping.wireType)
                var flags = 0
                if (mapping.complete) flags = flags or 1
                if (mapping.hadOriginal) flags = flags or 2
                output.writeByte(flags)
                output.writeLong(mapping.size)
                output.writeLong(mapping.mtimeTicks)
                output.writeLong(mapping.changeTimeTicks)
                output.write(mapping.fileIdentity.hexToBytes(8))
                output.write(mapping.sha256.hexToBytes(32))
                output.writeLong(mapping.originalSize)
                output.writeLong(mapping.originalMtimeTicks)
                output.writeLong(mapping.originalChangeTimeTicks)
                output.write(mapping.originalFileIdentity.hexToBytes(8))
                output.write(mapping.originalSha256.hexToBytes(32))
            }
        }
        val payload = payloadStream.toByteArray()
        require(payload.size <= MAX_MARKER_BYTES - MARKER_HEADER_BYTES - HMAC_BYTES)
        val header = ByteBuffer.allocate(MARKER_HEADER_BYTES).order(ByteOrder.BIG_ENDIAN)
            .put(MARKER_MAGIC)
            .put(MARKER_VERSION)
            .put(record.kind.wireValue.toByte())
            .put(phase.wireValue.toByte())
            .put(0)
            .putInt(payload.size)
            .array()
        val signed = header + payload
        val mac = hmac(key, signed)
        return signed + mac
    }

    private fun writeUtf8(output: DataOutputStream, value: String) {
        val bytes = value.toByteArray(Charsets.UTF_8)
        require(bytes.size <= 4095)
        output.writeShort(bytes.size)
        output.write(bytes)
        bytes.fill(0)
    }

    private fun markerPath(directory: String, token: String, phase: SmbRecoveryPhase): String {
        val base = directory.trim('/')
        val suffix = if (phase == SmbRecoveryPhase.WRITING) "" else ".p${phase.wireValue}"
        return if (base.isEmpty()) ".${token}.mpv-recovery$suffix"
        else "$base/.$token.mpv-recovery$suffix"
    }

    private fun forceParentDirectory() {
        try {
            FileChannel.open(noBackupFilesDir.toPath(), StandardOpenOption.READ).use { it.force(true) }
        } catch (_: java.io.IOException) {
            // Android/Linux 支持目录 fsync；Windows Host 不支持时不伪造异常结果。
        }
    }

    private fun hmac(key: ByteArray, data: ByteArray): ByteArray =
        Mac.getInstance("HmacSHA256").run {
            init(SecretKeySpec(key, "HmacSHA256"))
            doFinal(data)
        }

    private fun ByteBuffer.readHex(bytes: Int): String? {
        if (remaining() < bytes) return null
        val value = ByteArray(bytes)
        get(value)
        val result = value.smbToHex()
        value.fill(0)
        return result
    }

    private fun readInt(data: ByteArray, offset: Int): Int =
        ByteBuffer.wrap(data, offset, 4).order(ByteOrder.BIG_ENDIAN).int

    private fun String.hexToBytes(expectedBytes: Int): ByteArray {
        require(length == expectedBytes * 2)
        return ByteArray(expectedBytes) { index ->
            ((digit(this[index * 2]) shl 4) or digit(this[index * 2 + 1])).toByte()
        }
    }

    private fun digit(value: Char): Int = when (value) {
        in '0'..'9' -> value - '0'
        in 'a'..'f' -> value - 'a' + 10
        else -> throw IllegalArgumentException("hex 无效")
    }

    companion object {
        private val MAGIC = byteArrayOf('S'.code.toByte(), 'M'.code.toByte(), 'R'.code.toByte(), '1'.code.toByte())
        private const val VERSION: Byte = 1
        private const val KEY_BYTES = 32
        private const val HMAC_BYTES = 32
        private const val HEADER_BYTES = 9
        private const val FIXED_RECORD_BYTES = 118
        private const val MAX_RECORDS = 256
        private const val MAX_REGISTRY_BYTES = 2 * 1024 * 1024
        private const val KEY_FILE = "recovery-registry.key"
        private const val REGISTRY_FILE = "recovery-registry.bin"
        private const val LOCK_FILE = "recovery-registry.lock"
        private const val KEY_TEMP_FILE = ".recovery-registry.key.tmp"
        private const val REGISTRY_TEMP_FILE = ".recovery-registry.tmp"
        private val MARKER_MAGIC = byteArrayOf('S'.code.toByte(), 'M'.code.toByte(), 'K'.code.toByte(), '1'.code.toByte())
        private const val MARKER_VERSION: Byte = 2
        private const val MARKER_HEADER_BYTES = 12
        private const val MAX_MARKER_BYTES = 2 * 1024 * 1024
    }
}
