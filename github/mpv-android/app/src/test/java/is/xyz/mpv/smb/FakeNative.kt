package `is`.xyz.mpv.smb

// 测试用 SmbNative 假实现，可配置各操作返回值
class FakeNative(
    var addRootResult: Int = SmbErrorCode.OK,
    var listDirResult: String? = "[]",
    var statResult: String? = null,
    var renameResult: Int = SmbErrorCode.OK,
    var deleteResult: Int = SmbErrorCode.OK,
    var rmdirResult: Int = SmbErrorCode.OK,
    var mkdirResult: Int = SmbErrorCode.OK,
    var moveToTrashResult: Int = SmbErrorCode.OK,
    var restoreResult: Int = SmbErrorCode.OK,
    var purgeResult: Int = SmbErrorCode.OK,
    var verifyTrashResult: Int = SmbErrorCode.OK,
    var activePlayPath: String? = null,
    var lastError: String? = null,
    var addRootCalls: MutableList<String> = mutableListOf(),
    // V1.5 文件操作
    var copyFileResult: Int = SmbErrorCode.OK,
    var copyFileThrowsUle: Boolean = false,
    var copyFileCalls: MutableList<Triple<Long, String, Pair<Long, String>>> = mutableListOf(),
    var copyProgress: Long = 0L,
    var copyTotal: Long = 0L
) : SmbNative {
    override fun smbAddRoot(rootId: Long, host: String, port: Int, user: String, pass: String, share: String, subpath: String): Int {
        addRootCalls.add(subpath)
        return addRootResult
    }
    override fun smbRemoveRoot(rootId: Long) {}
    override fun smbListDir(rootId: Long, path: String): String? = listDirResult
    override fun smbStat(rootId: Long, path: String): String? = statResult
    override fun smbRename(rootId: Long, oldPath: String, newPath: String): Int = renameResult
    override fun smbUnlink(rootId: Long, path: String): Int = deleteResult
    override fun smbRmdir(rootId: Long, path: String): Int = rmdirResult
    override fun smbMkdir(rootId: Long, path: String): Int = mkdirResult
    override fun smbMoveToTrash(rootId: Long, path: String, trashRelPath: String): Int = moveToTrashResult
    override fun smbRestoreFromTrash(rootId: Long, trashPath: String, origPath: String): Int = restoreResult
    override fun smbPurgeFromTrash(rootId: Long, trashPath: String): Int = purgeResult
    override fun smbVerifyTrash(rootId: Long, trashRelPath: String): Int = verifyTrashResult
    override fun smbGetActivePlayPath(): String? = activePlayPath
    override fun smbGetLastError(): String? = lastError
    override fun smbCopyFile(srcRootId: Long, srcPath: String, dstRootId: Long, dstPath: String, overwrite: Int): Int {
        if (copyFileThrowsUle) throw UnsatisfiedLinkError("stub smbCopyFile")
        copyFileCalls.add(Triple(srcRootId, srcPath, Pair(dstRootId, dstPath)))
        return copyFileResult
    }
    override fun smbGetCopyProgress(): Long = copyProgress
    override fun smbGetCopyTotal(): Long = copyTotal
}
