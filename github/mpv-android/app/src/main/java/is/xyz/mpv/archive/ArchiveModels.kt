package `is`.xyz.mpv.archive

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

data class ArchiveEntryInfo(
    val nativeIndex: Int,
    val relativePath: String,
    val isDirectory: Boolean,
    val unpackedBytes: Long,
    val packedBytes: Long,
    val encrypted: Boolean
)

data class ArchiveInspection(
    val format: ArchiveFormat,
    val canonicalArchivePath: String,
    val volumePaths: List<String>,
    val entries: List<ArchiveEntryInfo>,
    val packedBytes: Long,
    val totalUnpackedBytes: Long
)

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
