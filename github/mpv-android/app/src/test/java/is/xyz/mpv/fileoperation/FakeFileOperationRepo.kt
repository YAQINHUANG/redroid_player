package `is`.xyz.mpv.fileoperation

import `is`.xyz.mpv.smb.SmbEntry
import `is`.xyz.mpv.smb.SmbErrorCode
import `is`.xyz.mpv.smb.SmbRepository
import `is`.xyz.mpv.archive.ArchiveContractResult
import `is`.xyz.mpv.archive.ArchiveInspection
import `is`.xyz.mpv.archive.ArchiveOperationResult
import `is`.xyz.mpv.archive.ArchiveCompressionPayload
import `is`.xyz.mpv.archive.ArchiveCompressionResult
import `is`.xyz.mpv.archive.ArchiveEntryPlan
import `is`.xyz.mpv.archive.ArchiveErrorCode
import `is`.xyz.mpv.archive.ArchiveTargetScope
import `is`.xyz.mpv.archive.ArchiveTargetSnapshot

/**
 * 测试用 FileOperationRepo 假实现，可配置各操作返回值并记录调用。
 *
 * 设计：
 * - per-path 配置（statEntries/listDirEntries）控制存在性
 * - 全局默认返回值 + per-call 覆盖（copyFileResults/renameResults）
 * - 调用记录便于断言
 */
class FakeFileOperationRepo : FileOperationRepo {
    // per-path 存在性
    val statEntries: MutableMap<String, SmbEntry> = mutableMapOf()
    val listDirEntries: MutableMap<String, List<SmbEntry>> = mutableMapOf()
    var statError: Int = SmbErrorCode.NOT_FOUND

    // 全局默认返回
    var mkdirResult: Int = SmbErrorCode.OK
    var renameResult: Int = SmbErrorCode.OK
    var deleteResult: Int = SmbErrorCode.OK
    var copyFileResult: FileCopyResult = FileCopyResult(
        code = SmbErrorCode.OK,
        committed = true
    )
    var isFileInUseResult: Boolean = false
    var isFileInDirPlayedResult: Boolean = false
    var copyFileHook: (suspend (CopyCall) -> Unit)? = null
    var copyFileAfterHook: (suspend (CopyCall) -> Unit)? = null
    var copyFileResultHook: (suspend (CopyCall) -> Unit)? = null
    var deleteHook: (suspend (DeleteCall) -> Unit)? = null
    var renameAfterHook: (suspend (Triple<Long, String, String>) -> Unit)? = null
    var cancelCopyCalls: Int = 0
    val cancelCopyTokens = mutableListOf<Long>()
    var archiveResult: ArchiveOperationResult = ArchiveOperationResult(SmbErrorCode.OK)
    var archiveInspectResult: ArchiveContractResult<ArchiveInspection>? = null
    var archiveTargetScopeResult: ArchiveContractResult<ArchiveTargetScope> =
        ArchiveContractResult.Failure(ArchiveErrorCode.INVALID_REQUEST)
    data class CaptureArchiveTargetScopeCall(
        val rootId: Long,
        val destinationDirectory: String,
        val plans: List<ArchiveEntryPlan>,
        val targets: List<ArchiveTargetSnapshot>
    )
    val captureArchiveTargetScopeCalls = mutableListOf<CaptureArchiveTargetScopeCall>()
    var archiveExtractCalls = mutableListOf<Long>()
    data class ArchiveExtractInput(
        val inspection: ArchiveInspection,
        val plans: List<ArchiveEntryPlan>,
        val scope: ArchiveTargetScope,
        val token: Long
    )
    val archiveExtractInputs = mutableListOf<ArchiveExtractInput>()
    var cancelArchiveCalls = mutableListOf<Long>()
    var compressionResult: ArchiveCompressionResult = ArchiveCompressionResult(SmbErrorCode.OK, true)
    var compressionCalls = mutableListOf<Long>()
    var cancelCompressionCalls = mutableListOf<Long>()
    var compressionHook: (suspend () -> Unit)? = null
    var currentArchiveProgress: Long = 0L
    var currentArchiveTotal: Long = 0L

    // per-call 覆盖（key 格式："srcPath->dstPath"）
    val copyFileResults: MutableMap<String, FileCopyResult> = mutableMapOf()
    val renameResults: MutableMap<String, Int> = mutableMapOf()
    val deleteResults: MutableMap<String, Int> = mutableMapOf()

    // 调用记录
    data class CopyCall(
        val srcRootId: Long,
        val srcPath: String,
        val dstRootId: Long,
        val dstPath: String,
        val overwrite: Boolean,
        val copyToken: Long
    )
    data class DeleteCall(val rootId: Long, val path: String, val isDir: Boolean)

    val copyFileCalls = mutableListOf<CopyCall>()
    val renameCalls = mutableListOf<Triple<Long, String, String>>()
    val deleteCalls = mutableListOf<DeleteCall>()
    val mkdirCalls = mutableListOf<Pair<Long, String>>()
    val listDirCalls = mutableListOf<Pair<Long, String>>()
    val statCalls = mutableListOf<Pair<Long, String>>()

    override suspend fun listDir(rootId: Long, path: String): SmbRepository.ListResult {
        listDirCalls.add(rootId to path)
        val entries = listDirEntries[path] ?: return SmbRepository.ListResult.Error(SmbErrorCode.NOT_FOUND)
        return SmbRepository.ListResult.Success(entries)
    }

    override suspend fun stat(rootId: Long, path: String): SmbEntry? {
        return statWithResult(rootId, path).entry
    }

    override suspend fun statWithResult(rootId: Long, path: String): FileStatResult {
        statCalls.add(rootId to path)
        val entry = statEntries[path]
        return FileStatResult(
            entry = entry,
            code = if (entry == null) statError else SmbErrorCode.OK
        )
    }

    override suspend fun mkdir(rootId: Long, path: String): Int {
        mkdirCalls.add(rootId to path)
        return mkdirResult
    }

    override suspend fun rename(rootId: Long, oldPath: String, newPath: String): Int {
        val call = Triple(rootId, oldPath, newPath)
        renameCalls.add(call)
        renameAfterHook?.invoke(call)
        return renameResults["$oldPath->$newPath"] ?: renameResult
    }

    override suspend fun delete(rootId: Long, path: String, isDir: Boolean): Int {
        val call = DeleteCall(rootId, path, isDir)
        deleteCalls.add(call)
        deleteHook?.invoke(call)
        return deleteResults[path] ?: deleteResult
    }

    override suspend fun copyFile(
        srcRootId: Long,
        srcPath: String,
        dstRootId: Long,
        dstPath: String,
        overwrite: Boolean,
        copyToken: Long
    ): FileCopyResult {
        val call = CopyCall(srcRootId, srcPath, dstRootId, dstPath, overwrite, copyToken)
        copyFileCalls.add(call)
        copyFileHook?.invoke(call)
        copyFileAfterHook?.invoke(call)
        val result = copyFileResults["$srcPath->$dstPath"] ?: copyFileResult
        copyFileResultHook?.invoke(call)
        return result
    }

    override fun cancelCopy(copyToken: Long) {
        cancelCopyCalls += 1
        cancelCopyTokens.add(copyToken)
    }

    override suspend fun inspectArchive(
        rootId: Long,
        archivePath: String,
        volumePaths: List<String>,
        password: CharArray?,
        token: Long
    ): ArchiveContractResult<ArchiveInspection>? = archiveInspectResult

    override suspend fun captureArchiveTargetScope(
        rootId: Long,
        destinationDirectory: String,
        plans: List<ArchiveEntryPlan>,
        targets: List<ArchiveTargetSnapshot>
    ): ArchiveContractResult<ArchiveTargetScope> {
        captureArchiveTargetScopeCalls.add(CaptureArchiveTargetScopeCall(
            rootId, destinationDirectory, plans.toList(), targets.toList()
        ))
        return archiveTargetScopeResult
    }

    override suspend fun extractArchive(
        inspection: ArchiveInspection,
        plans: List<ArchiveEntryPlan>,
        scope: ArchiveTargetScope,
        password: CharArray?,
        token: Long
    ): ArchiveOperationResult {
        archiveExtractCalls.add(token)
        archiveExtractInputs.add(ArchiveExtractInput(inspection, plans.toList(), scope, token))
        return archiveResult
    }

    override fun cancelArchive(token: Long) {
        cancelArchiveCalls.add(token)
    }

    override suspend fun compressArchive(
        payload: ArchiveCompressionPayload,
        token: Long,
        isCanceled: () -> Boolean
    ): ArchiveCompressionResult {
        compressionCalls.add(token)
        compressionHook?.invoke()
        return compressionResult
    }

    override fun cancelCompression(token: Long) {
        cancelCompressionCalls.add(token)
    }

    override fun getArchiveProgress(): Long = currentArchiveProgress

    override fun getArchiveTotal(): Long = currentArchiveTotal

    override fun isFileInUse(rootId: Long, path: String): Boolean = isFileInUseResult

    override fun isFileInDirPlayed(rootId: Long, dirPath: String): Boolean = isFileInDirPlayedResult

    /** 辅助：配置某路径存在（带 size） */
    fun statExists(path: String, size: Long = 100L, isDir: Boolean = false) {
        statEntries[path] = SmbEntry(name = path.substringAfterLast('/'), isDirectory = isDir, size = size, mtime = 0L)
    }
}
