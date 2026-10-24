package `is`.xyz.mpv.archive

import `is`.xyz.mpv.smb.SmbEntry
import `is`.xyz.mpv.smb.SmbErrorCode
import `is`.xyz.mpv.smb.SmbFileIdentity
import `is`.xyz.mpv.smb.SmbPathPolicy
import `is`.xyz.mpv.smb.SmbRecoveryMapping
import `is`.xyz.mpv.smb.SmbRecoveryRecord
import `is`.xyz.mpv.smb.SmbTimestamp
import `is`.xyz.mpv.smb.SmbWireFileType
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class ArchiveCompressionMethod(val nativeValue: Int) {
    COPY(0),
    LZMA2(1)
}

data class ArchiveCompressionOptions(
    val currentDirectory: String,
    val outputName: String,
    val method: ArchiveCompressionMethod,
    val volumeMiB: Int? = null,
    val encryptHeaders: Boolean = false,
    val overwrite: Boolean = false
) {
    fun outputPath(): String? = ArchiveCompressionPolicy.normalizeOutputName(outputName)?.let { name ->
        val directory = currentDirectory.trim('/').let { if (it.isEmpty()) "" else "/$it" }
        "$directory/$name".removePrefix("/").let { if (directory.isEmpty()) "/$it" else it }
    }

    fun validate(): Int? {
        if (!SmbPathPolicy.isSafePath(currentDirectory)) return SmbErrorCode.PROTOCOL
        if (ArchiveCompressionPolicy.normalizeOutputName(outputName) == null) return SmbErrorCode.PROTOCOL
        if (volumeMiB != null && ArchiveCompressionPolicy.volumeBytes(volumeMiB) == null) return SmbErrorCode.PROTOCOL
        return null
    }
}

data class ArchiveCompressionSource(
    val rootId: Long,
    val path: String,
    val entry: SmbEntry
)

data class ArchiveCompressionManifestEntry(
    val relativePath: String,
    val sourcePath: String,
    val wireType: SmbWireFileType,
    val size: Long,
    val mtime: Long,
    val mtimeTicks: SmbTimestamp,
    val changeTimeTicks: SmbTimestamp,
    val fileIdentity: SmbFileIdentity,
    val storageIdentity: String?
)

data class ArchiveCompressionManifest(
    val entries: List<ArchiveCompressionManifestEntry>,
    val totalBytes: Long,
    val serializedBytes: Int
)

/** 只在压缩队列内部持有的不可序列化执行载荷；密码不进入任务快照。 */
class ArchiveCompressionPayload(
    val options: ArchiveCompressionOptions,
    val rootId: Long,
    val sources: List<ArchiveCompressionSource>,
    password: CharArray?,
    val parentDirectoryIndex: SmbFileIdentity = SmbFileIdentity.unavailable(),
    val parentStorageIdentity: String? = null
) : AutoCloseable {
    private var passwordBuffer = password?.copyOf()

    fun copyPasswordForNative(): CharArray? = passwordBuffer?.copyOf()

    override fun close() {
        passwordBuffer?.fill('\u0000')
        passwordBuffer = null
    }

    override fun toString(): String =
        "ArchiveCompressionPayload(rootId=$rootId, sources=${sources.size}, closed=${passwordBuffer == null})"
}

data class ArchiveCompressionResult(
    val code: Int,
    val committed: Boolean,
    val bytesWritten: Long = 0L,
    val outputPaths: List<String> = emptyList(),
    val residualPaths: List<String> = emptyList()
)

data class ArchiveRecoveryLease(
    val token: String,
    val generation: Long,
    val rootId: Long,
    val directory: String,
    val parentDirectoryIndex: String,
    val parentStorageIdentity: String,
    val record: SmbRecoveryRecord,
    val mappings: List<SmbRecoveryMapping>
)

data class ArchiveRecoveryPrepareResult(
    val code: Int,
    val lease: ArchiveRecoveryLease? = null
)

interface ArchiveRecoveryHooks {
    suspend fun prepare(
        payload: ArchiveCompressionPayload,
        manifest: ArchiveCompressionManifest,
        outputPaths: List<String>
    ): ArchiveRecoveryPrepareResult

    suspend fun finish(
        lease: ArchiveRecoveryLease,
        result: ArchiveCompressionResult
    )
}

class ArchiveCompressionListFailure(val code: Int) : RuntimeException()

/** 对话框只负责校验和密码缓冲生命周期，不把密码放入 options。 */
class ArchiveCompressionDialogController {
    fun validate(options: ArchiveCompressionOptions, sources: List<ArchiveCompressionSource>): Int? {
        if (sources.isEmpty()) return SmbErrorCode.PROTOCOL
        options.validate()?.let { return it }
        if (sources.any { it.rootId < 0L || !SmbPathPolicy.isSafeMutationPath(it.path) }) {
            return SmbErrorCode.PROTOCOL
        }
        val output = options.outputPath() ?: return SmbErrorCode.PROTOCOL
        return if (ArchiveCompressionPolicy.isOutputIsolated(output, sources)) null else SmbErrorCode.ALREADY_EXISTS
    }

    fun clearPassword(password: CharArray?) {
        password?.fill('\u0000')
    }
}

sealed class ArchiveCompressionManifestResult {
    data class Success(val manifest: ArchiveCompressionManifest) : ArchiveCompressionManifestResult()
    data class Failure(val code: ArchiveErrorCode) : ArchiveCompressionManifestResult()
}

object ArchiveCompressionPolicy {
    const val MAX_VOLUME_MIB = 102400
    const val MAX_VOLUMES = 999
    const val MAX_ENTRY_BYTES = 1024
    const val MAX_ENTRY_SEGMENTS = 64
    private const val OUTPUT_OVERHEAD_FIXED_BYTES = 8L * 1024L * 1024L

    private val timestampFormatter = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")
        .withLocale(Locale.ROOT).withZone(ZoneOffset.UTC)

    fun normalizeOutputName(raw: String): String? {
        if (raw.isEmpty()) return null
        if (raw.endsWith('.') || raw.endsWith(' ')) return null
        val name = if (raw.endsWith(".7z", ignoreCase = true)) {
            raw.dropLast(3) + ".7z"
        } else {
            "$raw.7z"
        }
        return name.takeIf { SmbPathPolicy.isValidName(it) && it.endsWith(".7z") }
    }

    fun volumeBytes(volumeMiB: Int?): Long? {
        if (volumeMiB == null) return null
        if (volumeMiB !in 1..MAX_VOLUME_MIB) return null
        return volumeMiB.toLong() * 1024L * 1024L
    }

    fun parseVolumeMiB(raw: String): Int? = raw.trim()
        .takeIf { it.isNotEmpty() }
        ?.toIntOrNull()
        ?.takeIf { volumeBytes(it) != null }

    /** 返回 null 表示估算会产生第 1000 卷或发生溢出。 */
    fun volumeCount(estimatedBytes: Long, volumeMiB: Int): Int? {
        val bytes = volumeBytes(volumeMiB) ?: return null
        if (estimatedBytes < 0L) return null
        val count = if (estimatedBytes == 0L) 1L else (estimatedBytes - 1L) / bytes + 1L
        return count.toInt().takeIf { count <= MAX_VOLUMES }
    }

    /**
     * 输入大小只用于预授权路径，不作为实际卷数上限。固定余量、清单两倍空间和
     * 8% 编码余量覆盖 7z 容器头及不可压缩数据扩张；最终 999 卷门禁由 Native
     * 按实际写出位置执行。超大但可压缩输入仍授权到 999 卷，不在 Kotlin 提前拒绝。
     */
    fun plannedVolumeCount(
        estimatedBytes: Long,
        volumeMiB: Int,
        manifestBytes: Int,
        entryCount: Int
    ): Int? {
        val bytesPerVolume = volumeBytes(volumeMiB) ?: return null
        if (estimatedBytes < 0L || manifestBytes < 0 || entryCount < 0) return null
        val proportional = estimatedBytes / 12L
        val metadata = manifestBytes.toLong().coerceAtMost(Long.MAX_VALUE / 2L) * 2L
        val entryReserve = entryCount.toLong().coerceAtMost(Long.MAX_VALUE / 256L) * 256L
        val reserve = safeAdd(OUTPUT_OVERHEAD_FIXED_BYTES, proportional)
            ?.let { safeAdd(it, metadata) }
            ?.let { safeAdd(it, entryReserve) }
            ?: return MAX_VOLUMES
        val plannedBytes = safeAdd(estimatedBytes, reserve) ?: return MAX_VOLUMES
        val count = if (plannedBytes == 0L) 1L else (plannedBytes - 1L) / bytesPerVolume + 1L
        return count.coerceIn(1L, MAX_VOLUMES.toLong()).toInt()
    }

    fun volumePaths(outputPath: String, volumeMiB: Int?, count: Int? = null): List<String>? {
        if (!SmbPathPolicy.isSafeMutationPath(outputPath)) return null
        if (volumeMiB == null) return listOf(outputPath)
        val volumeCount = count ?: return null
        if (volumeCount !in 1..MAX_VOLUMES) return null
        return (1..volumeCount).map { "$outputPath.%03d".format(Locale.ROOT, it) }
    }

    private fun safeAdd(left: Long, right: Long): Long? =
        if (left < 0L || right < 0L || left > Long.MAX_VALUE - right) null else left + right

    fun defaultOutputName(
        currentDirectory: String,
        sources: List<ArchiveCompressionSource>,
        now: Instant
    ): String {
        require(sources.isNotEmpty())
        if (sources.size == 1) {
            val sourceName = sources.single().path.trim('/').substringAfterLast('/')
            val archiveFamily = Regex("(?i)^(.*)\\.7z(?:\\.\\d{3})?$").matchEntire(sourceName)
            if (archiveFamily != null) return "${archiveFamily.groupValues[1]}-archive.7z"
            if (sources.single().entry.wireType == SmbWireFileType.DIRECTORY) return "$sourceName.7z"
            val base = sourceName.substringBeforeLast('.', sourceName)
            return "$base.7z"
        }
        return "archive-${timestampFormatter.format(now)}.7z"
    }

    fun isOutputIsolated(outputPath: String, sources: List<ArchiveCompressionSource>): Boolean {
        if (!SmbPathPolicy.isSafeMutationPath(outputPath)) return false
        val output = normalizePath(outputPath)
        return sources.all { source ->
            val sourcePath = normalizePath(source.path)
            if (samePath(sourcePath, output)) return@all false
            source.entry.wireType != SmbWireFileType.DIRECTORY ||
                !output.startsWith("$sourcePath/")
        }
    }

    fun sourceAndOutputPathsAreDisjoint(outputPaths: List<String>, sources: List<ArchiveCompressionSource>): Boolean {
        if (outputPaths.isEmpty() || outputPaths.any { !SmbPathPolicy.isSafeMutationPath(it) }) return false
        return outputPaths.all { isOutputIsolated(it, sources) }
    }

    private fun normalizePath(path: String): String = "/${path.trim('/')}".removeSuffix("/").ifEmpty { "/" }

    private fun samePath(left: String, right: String): Boolean =
        left.equals(right, ignoreCase = true)
}

/**
 * 在压缩任务已经取得统一队列执行权后使用的目录枚举器。
 * Native create 只允许在该方法返回 Success 后调用。
 */
class ArchiveCompressionManifestBuilder(
    private val listDirectory: suspend (String) -> List<SmbEntry>
) {
    private val entries = ArrayList<ArchiveCompressionManifestEntry>()
    private val exactPaths = HashSet<String>()
    private val foldedPaths = HashSet<String>()
    private var totalBytes = 0L

    suspend fun build(
        rootId: Long,
        currentDirectory: String,
        sources: List<ArchiveCompressionSource>,
        isCanceled: () -> Boolean = { false }
    ): ArchiveCompressionManifestResult {
        if (rootId < 0L || !SmbPathPolicy.isSafePath(currentDirectory) || sources.isEmpty()) {
            return ArchiveCompressionManifestResult.Failure(ArchiveErrorCode.INVALID_PATH)
        }
        if (sources.any { it.rootId != rootId || !SmbPathPolicy.isSafeMutationPath(it.path) }) {
            return ArchiveCompressionManifestResult.Failure(ArchiveErrorCode.CROSS_ROOT)
        }
        entries.clear()
        exactPaths.clear()
        foldedPaths.clear()
        totalBytes = 0L
        for (source in sources) {
            if (isCanceled()) return ArchiveCompressionManifestResult.Failure(ArchiveErrorCode.CANCELED)
            val relative = relativePath(currentDirectory, source.path)
                ?: return ArchiveCompressionManifestResult.Failure(ArchiveErrorCode.CROSS_DIRECTORY)
            if (source.entry.wireType == SmbWireFileType.DIRECTORY &&
                normalize(source.path) == normalize(currentDirectory)
            ) {
                val children = try {
                    listDirectory(source.path)
                } catch (failure: ArchiveCompressionListFailure) {
                    throw failure
                } catch (_: Throwable) {
                    return ArchiveCompressionManifestResult.Failure(ArchiveErrorCode.NETWORK)
                }
                for (child in children) {
                    if (!SmbPathPolicy.isValidName(child.name)) {
                        return ArchiveCompressionManifestResult.Failure(ArchiveErrorCode.INVALID_PATH)
                    }
                    val childPath = "${source.path.trimEnd('/')}/${child.name}"
                    visit(childPath, child.name, child, isCanceled)?.let {
                        return ArchiveCompressionManifestResult.Failure(it)
                    }
                }
                continue
            }
            val result = visit(source.path, relative, source.entry, isCanceled)
            if (result != null) return ArchiveCompressionManifestResult.Failure(result)
        }
        entries.sortWith(Comparator { left, right ->
            val leftBytes = left.relativePath.toByteArray(Charsets.UTF_8)
            val rightBytes = right.relativePath.toByteArray(Charsets.UTF_8)
            val common = minOf(leftBytes.size, rightBytes.size)
            var comparison = 0
            for (index in 0 until common) {
                comparison = (leftBytes[index].toInt() and 0xff) - (rightBytes[index].toInt() and 0xff)
                if (comparison != 0) break
            }
            if (comparison != 0) comparison else leftBytes.size - rightBytes.size
        })
        val serializedBytes = entries.fold(0L) { sum, entry ->
            val size = entry.relativePath.toByteArray(Charsets.UTF_8).size.toLong() + 48L
            val next = sum + size
            if (next < sum) Long.MAX_VALUE else next
        }
        if (serializedBytes > ArchiveSafetyLimits.MAX_MANIFEST_BYTES) {
            return ArchiveCompressionManifestResult.Failure(ArchiveErrorCode.MANIFEST_TOO_LARGE)
        }
        return ArchiveCompressionManifestResult.Success(
            ArchiveCompressionManifest(entries.toList(), totalBytes, serializedBytes.toInt())
        )
    }

    private suspend fun visit(
        sourcePath: String,
        relativePath: String,
        entry: SmbEntry,
        isCanceled: () -> Boolean
    ): ArchiveErrorCode? {
        if (isCanceled()) return ArchiveErrorCode.CANCELED
        if (!SmbPathPolicy.isSafeArchiveEntryPath(relativePath)) return ArchiveErrorCode.PATH_TOO_LONG
        if (entry.wireType != SmbWireFileType.REGULAR_FILE && entry.wireType != SmbWireFileType.DIRECTORY) {
            return ArchiveErrorCode.INVALID_MANIFEST_FIELD
        }
        if (entry.isDirectory != (entry.wireType == SmbWireFileType.DIRECTORY) || entry.size < 0L) {
            return ArchiveErrorCode.INVALID_MANIFEST_FIELD
        }
        val exactKey = relativePath
        val foldedKey = relativePath.lowercase(Locale.ROOT)
        if (!exactPaths.add(exactKey) || !foldedPaths.add(foldedKey)) {
            return ArchiveErrorCode.INVALID_MANIFEST_FIELD
        }
        if (entries.size >= ArchiveSafetyLimits.MAX_ENTRY_COUNT) return ArchiveErrorCode.TOO_MANY_ENTRIES
        val added = ArchiveSafetyLimits.checkedAdd(totalBytes, if (entry.isDirectory) 0L else entry.size)
        added.second?.let { return it }
        totalBytes = added.first!!
        ArchiveSafetyLimits.validateTotalUnpackedBytes(totalBytes)?.let { return it }
        ArchiveSafetyLimits.validateEntrySizes(if (entry.isDirectory) 0L else entry.size, if (entry.isDirectory) 0L else entry.size)
            ?.takeIf { it != ArchiveErrorCode.EXPANSION_RATIO_TOO_HIGH }
            ?.let { return it }
        entries += ArchiveCompressionManifestEntry(
            relativePath = relativePath,
            sourcePath = sourcePath,
            wireType = entry.wireType,
            size = entry.size,
            mtime = entry.mtime,
            mtimeTicks = entry.mtimeTicks,
            changeTimeTicks = entry.changeTimeTicks,
            fileIdentity = entry.fileIdentity,
            storageIdentity = entry.storageIdentity
        )
        if (entry.wireType == SmbWireFileType.DIRECTORY) {
            val children = try {
                listDirectory(sourcePath)
            } catch (failure: ArchiveCompressionListFailure) {
                throw failure
            } catch (_: Throwable) {
                return ArchiveErrorCode.NETWORK
            }
            for (child in children) {
                if (!SmbPathPolicy.isValidName(child.name)) return ArchiveErrorCode.INVALID_PATH
                val childPath = "${sourcePath.trimEnd('/')}/${child.name}"
                val childRelative = "$relativePath/${child.name}"
                visit(childPath, childRelative, child, isCanceled)?.let { return it }
            }
        }
        return null
    }

    private fun relativePath(currentDirectory: String, path: String): String? {
        val current = normalize(currentDirectory)
        val candidate = normalize(path)
        if (current == "/") return candidate.trim('/')
        if (candidate == current) return candidate.substringAfterLast('/')
        if (!candidate.startsWith("$current/")) return null
        return candidate.removePrefix("$current/")
    }

    private fun normalize(path: String): String =
        "/${path.trim('/')}".removeSuffix("/").ifEmpty { "/" }
}
