package `is`.xyz.mpv.smb

import `is`.xyz.mpv.archive.ArchiveTargetScope
import `is`.xyz.mpv.archive.ArchiveEntryPlan
import `is`.xyz.mpv.archive.ArchiveInspection

// 测试用 SmbNative 假实现，可配置各操作返回值
class FakeNative(
    var addRootResult: Int = SmbErrorCode.OK,
    var listDirResult: String? = "[]",
    var statResult: String? = null,
    var sha256Result: String? = null,
    var sha256ThrowsUle: Boolean = false,
    var sha256Calls: MutableList<Pair<Long, String>> = mutableListOf(),
    var renameResult: Int = SmbErrorCode.OK,
    var deleteResult: Int = SmbErrorCode.OK,
    var rmdirResult: Int = SmbErrorCode.OK,
    var mkdirResult: Int = SmbErrorCode.OK,
    var moveToTrashResult: Int = SmbErrorCode.OK,
    var restoreResult: Int = SmbErrorCode.OK,
    var purgeResult: Int = SmbErrorCode.OK,
    var moveToTrashCalls: MutableList<Triple<Long, String, String>> = mutableListOf(),
    var purgeCalls: MutableList<Triple<Long, String, Boolean>> = mutableListOf(),
    var statResults: MutableMap<String, String?> = mutableMapOf(),
    var verifyTrashResult: Int = SmbErrorCode.OK,
    var activePlayPath: String? = null,
    var lastError: String? = null,
    var addRootCalls: MutableList<String> = mutableListOf(),
    var addRootHosts: MutableList<String> = mutableListOf(),
    // V1.5 文件操作
    var copyFileResult: Int = SmbErrorCode.OK,
    var copyFileCommitted: Boolean = true,
    var copyResidualPaths: List<String> = emptyList(),
    var copyFileThrowsUle: Boolean = false,
    var copyFileCalls: MutableList<Triple<Long, String, Pair<Long, String>>> = mutableListOf(),
    var copyFileTokens: MutableList<Long> = mutableListOf(),
    var cancelCopyTokens: MutableList<Long> = mutableListOf(),
    var copyProgress: Long = 0L,
    var copyTotal: Long = 0L,
    var archiveInspectResult: String? = null,
    var archiveExtractResult: String? = null,
    var archiveInspectCalls: MutableList<Pair<Long, String>> = mutableListOf(),
    var archiveInspectVolumePaths: MutableList<List<String>> = mutableListOf(),
    var archiveExtractCalls: MutableList<ArchiveExtractCall> = mutableListOf(),
    var archiveProgress: Long = 0L,
    var archiveTotal: Long = 0L
) : SmbNative {
    data class ArchiveExtractCall(
        val inspection: ArchiveInspection,
        val plans: List<ArchiveEntryPlan>,
        val scope: ArchiveTargetScope,
        val token: Long
    )
    override fun smbAddRoot(rootId: Long, host: String, port: Int, user: String, pass: String, share: String, subpath: String): Int {
        addRootCalls.add(subpath)
        addRootHosts.add(host)
        return addRootResult
    }
    override fun smbRemoveRoot(rootId: Long) {}
    override fun smbListDir(rootId: Long, path: String): String? = listDirResult
    override fun smbStat(rootId: Long, path: String): String? = statResults[path] ?: statResult
    override fun smbSha256(rootId: Long, path: String): String? {
        if (sha256ThrowsUle) throw UnsatisfiedLinkError("stub smbSha256")
        sha256Calls.add(rootId to path)
        return sha256Result
    }
    override fun smbRename(rootId: Long, oldPath: String, newPath: String): Int = renameResult
    override fun smbUnlink(rootId: Long, path: String): Int = deleteResult
    override fun smbRmdir(rootId: Long, path: String): Int = rmdirResult
    override fun smbMkdir(rootId: Long, path: String): Int = mkdirResult
    override fun smbMoveToTrash(rootId: Long, path: String, trashPath: String): Int {
        moveToTrashCalls += Triple(rootId, path, trashPath)
        return moveToTrashResult
    }
    override fun smbRestoreFromTrash(rootId: Long, trashPath: String, origPath: String): Int = restoreResult
    override fun smbPurgeFromTrash(rootId: Long, trashPath: String, isDirectory: Boolean): Int {
        purgeCalls += Triple(rootId, trashPath, isDirectory)
        return purgeResult
    }
    override fun smbVerifyTrash(rootId: Long, trashRelPath: String): Int = verifyTrashResult
    override fun smbGetActivePlayPath(): String? = activePlayPath
    override fun smbGetLastError(): String? = lastError
    override fun smbCopyFileResult(
        srcRootId: Long,
        srcPath: String,
        dstRootId: Long,
        dstPath: String,
        overwrite: Int,
        copyToken: Long
    ): String? {
        if (copyFileThrowsUle) throw UnsatisfiedLinkError("stub smbCopyFile")
        copyFileCalls.add(Triple(srcRootId, srcPath, Pair(dstRootId, dstPath)))
        copyFileTokens.add(copyToken)
        val residualJson = copyResidualPaths.joinToString(",") { path ->
            "\"" + path
                .replace("\\", "\\\\")
                .replace("\"", "\\\"") + "\""
        }
        return """{"code":$copyFileResult,"committed":$copyFileCommitted,"residualPaths":[$residualJson]}"""
    }
    override fun smbCancelCopy(copyToken: Long) { cancelCopyTokens.add(copyToken) }
    override fun smbGetCopyProgress(): Long = copyProgress
    override fun smbGetCopyTotal(): Long = copyTotal
    override fun smbInspectArchive(rootId: Long, archivePath: String, volumePaths: Array<String>, password: CharArray?, token: Long): String? {
        archiveInspectCalls.add(rootId to archivePath)
        archiveInspectVolumePaths.add(volumePaths.toList())
        return archiveInspectResult
    }
    override fun smbExtractArchive(
        inspection: ArchiveInspection,
        plans: List<ArchiveEntryPlan>,
        scope: ArchiveTargetScope,
        password: CharArray?,
        token: Long
    ): String? {
        archiveExtractCalls.add(ArchiveExtractCall(inspection, plans.toList(), scope, token))
        return archiveExtractResult
    }
    override fun smbCancelArchive(token: Long) {}
    override fun smbGetArchiveProgress(): Long = archiveProgress
    override fun smbGetArchiveTotal(): Long = archiveTotal
}
