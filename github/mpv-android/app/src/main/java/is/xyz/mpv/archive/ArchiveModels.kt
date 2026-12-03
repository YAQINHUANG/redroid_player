package `is`.xyz.mpv.archive

import `is`.xyz.mpv.smb.SmbFileIdentity
import `is`.xyz.mpv.smb.SmbEntry
import `is`.xyz.mpv.smb.SmbTimestamp
import `is`.xyz.mpv.smb.SmbWireFileType

enum class ArchiveFormat {
    ZIP,
    SEVEN_Z,
    RAR
}

data class ArchiveVolume(
    val rootId: Long,
    val path: String
)

data class ArchiveVolumeSet(
    val format: ArchiveFormat,
    val canonicalArchivePath: String,
    val volumePaths: List<String>
)

/** 预检时同一分卷句柄取得的身份；路径顺序与 volumePaths 完全一致。 */
data class ArchiveVolumeSnapshot(
    val path: String,
    val wireType: SmbWireFileType,
    val size: Long,
    val fileIdentity: SmbFileIdentity,
    val storageIdentity: String,
    val mtime: SmbTimestamp,
    val changeTime: SmbTimestamp
) {
    init {
        require(wireType == SmbWireFileType.REGULAR_FILE && size >= 0L)
        require(fileIdentity.available && storageIdentity.matches(Regex("[0-9a-f]{64}")))
    }
}

data class ArchiveEntryInfo(
    val nativeIndex: Int,
    val relativePath: String,
    val isDirectory: Boolean,
    val unpackedBytes: Long,
    val packedBytes: Long,
    val encrypted: Boolean,
    val rawPath: String
)

data class ArchiveInspection(
    val format: ArchiveFormat,
    val canonicalArchivePath: String,
    val volumePaths: List<String>,
    val entries: List<ArchiveEntryInfo>,
    val packedBytes: Long,
    val totalUnpackedBytes: Long,
    val volumeSnapshots: List<ArchiveVolumeSnapshot>
) {
    init {
        require(volumePaths.isNotEmpty() && volumePaths.distinct().size == volumePaths.size)
        require(volumeSnapshots.map { it.path } == volumePaths)
    }
}

/** 归档条目的冲突处理方式；数值由 JNI 请求契约固定。 */
enum class ArchiveConflictMode(val nativeValue: Int) {
    CREATE(0),
    OVERWRITE(1),
    SKIP(2)
}

data class ArchiveEntryPlan(
    val nativeIndex: Int,
    val outputPath: String,
    val conflictMode: ArchiveConflictMode,
    val isDirectory: Boolean = false
)

/** 预检明确观察到的路径状态；缺失不等同于查询失败。 */
enum class ArchivePathPresence(val nativeValue: Int) {
    ABSENT(0),
    PRESENT(1)
}

data class ArchivePathSnapshot(
    val path: String,
    val presence: ArchivePathPresence,
    val entry: SmbEntry?
) {
    init {
        when (presence) {
            ArchivePathPresence.ABSENT -> require(entry == null)
            ArchivePathPresence.PRESENT -> {
                val presentEntry = requireNotNull(entry)
                require(presentEntry.wireType == SmbWireFileType.REGULAR_FILE ||
                    presentEntry.wireType == SmbWireFileType.DIRECTORY)
                require(presentEntry.fileIdentity.available &&
                    presentEntry.storageIdentity?.matches(Regex("[0-9a-f]{64}")) == true)
                if (presentEntry.wireType == SmbWireFileType.REGULAR_FILE) {
                    require(presentEntry.size >= 0L)
                }
            }
        }
    }
}

data class ArchiveTargetSnapshot(
    val nativeIndex: Int,
    val outputPath: String,
    val expected: ArchivePathSnapshot
) {
    init {
        require(nativeIndex >= 0 && outputPath == expected.path)
    }
}

/** 目标授权只包含非 SKIP 计划；根和父路径使用 root-relative 路径。 */
data class ArchiveTargetScope(
    val rootId: Long,
    val destinationDirectory: String,
    val root: ArchivePathSnapshot,
    val parents: List<ArchivePathSnapshot>,
    val targets: List<ArchiveTargetSnapshot>
) {
    init {
        val rootEntry = requireNotNull(root.entry)
        require(root.path == "/" && root.presence == ArchivePathPresence.PRESENT &&
            rootEntry.wireType == SmbWireFileType.DIRECTORY)
        val parentsByPath = parents.associateBy { it.path }
        require(parentsByPath.size == parents.size)
        require(targets.map { it.nativeIndex }.toSet().size == targets.size)
        require(targets.map { it.outputPath }.toSet().size == targets.size)
        for (parent in parents) {
            if (parent.presence == ArchivePathPresence.PRESENT) {
                val entry = requireNotNull(parent.entry)
                require(entry.wireType == SmbWireFileType.DIRECTORY &&
                    entry.storageIdentity == rootEntry.storageIdentity)
            }
        }
        for (target in targets) {
            val expected = target.expected
            if (expected.presence == ArchivePathPresence.PRESENT) {
                require(expected.entry?.storageIdentity == rootEntry.storageIdentity)
            }
            val parent = parentsByPath[expected.path] ?: continue
            require(parent.presence == expected.presence)
            if (expected.presence == ArchivePathPresence.PRESENT) {
                val parentEntry = requireNotNull(parent.entry)
                val targetEntry = requireNotNull(expected.entry)
                require(parentEntry.wireType == targetEntry.wireType &&
                    parentEntry.fileIdentity == targetEntry.fileIdentity &&
                    parentEntry.storageIdentity == targetEntry.storageIdentity)
            }
        }
    }
}

data class ArchiveOperationResult(
    val code: Int,
    val committedItems: Int = 0,
    val committedBytes: Long = 0L,
    val residualPaths: List<String> = emptyList()
)

sealed class ArchiveContractResult<out T> {
    data class Success<T>(val value: T) : ArchiveContractResult<T>()
    data class Failure(val code: ArchiveErrorCode) : ArchiveContractResult<Nothing>()
}
