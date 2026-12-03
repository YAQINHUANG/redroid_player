package `is`.xyz.mpv.smb

import `is`.xyz.mpv.MPVLib
import `is`.xyz.mpv.MpvApp
import `is`.xyz.mpv.archive.ArchiveInspection
import `is`.xyz.mpv.archive.ArchiveEntryPlan
import `is`.xyz.mpv.archive.ArchiveExecutionPayload
import `is`.xyz.mpv.archive.ArchiveTargetScope

// SMB Native 调用抽象层，便于单元测试注入 FakeNative
interface SmbNative {
    fun smbAddRoot(rootId: Long, host: String, port: Int, user: String, pass: String, share: String, subpath: String): Int
    fun smbRemoveRoot(rootId: Long)
    fun smbListDir(rootId: Long, path: String): String?
    fun smbStat(rootId: Long, path: String): String?
    // 对已配置 SMB 根中的单个文件计算 SHA-256；只读，失败返回 null。
    fun smbSha256(rootId: Long, path: String): String?
    fun smbRename(rootId: Long, oldPath: String, newPath: String): Int
    fun smbUnlink(rootId: Long, path: String): Int
    fun smbRmdir(rootId: Long, path: String): Int
    fun smbMkdir(rootId: Long, path: String): Int
    /** 第三个参数是回收站内的精确唯一目标路径，不是目录。 */
    fun smbMoveToTrash(rootId: Long, path: String, trashPath: String): Int
    fun smbRestoreFromTrash(rootId: Long, trashPath: String, origPath: String): Int
    fun smbPurgeFromTrash(rootId: Long, trashPath: String, isDirectory: Boolean): Int
    fun smbVerifyTrash(rootId: Long, trashRelPath: String): Int
    fun smbGetActivePlayPath(): String?
    fun smbGetLastError(): String?
    // V1.5 文件复制：一次返回结构化结果；copyToken 与取消请求绑定，覆盖 JNI 启动前窗口。
    fun smbCopyFileResult(srcRootId: Long, srcPath: String, dstRootId: Long, dstPath: String, overwrite: Int, copyToken: Long): String?
    // V1.5 取消指定复制；仅传输态关闭 socket，提交态保持事务完整。
    fun smbCancelCopy(copyToken: Long) {}
    // V1.5 当前拷贝进度查询（同步，读 native 全局原子量，无 IO）
    fun smbGetCopyProgress(): Long
    fun smbGetCopyTotal(): Long

    /** V1.8 归档预检；默认实现返回 null，兼容未编入归档 JNI 的旧 APK。 */
    fun smbInspectArchive(rootId: Long, archivePath: String, volumePaths: Array<String>, password: CharArray?, token: Long): String? = null

    fun smbVerifyArchivePassword(
        rootId: Long, archivePath: String, volumePaths: Array<String>, indices: IntArray,
        password: CharArray, token: Long
    ): String? = null

    fun smbClearArchivePasswordCancellation(token: Long) {}

    /** 解压只接纳冻结身份；Default 到 JNI 的边界才展开数组。 */
    fun smbExtractArchive(
        inspection: ArchiveInspection,
        plans: List<ArchiveEntryPlan>,
        scope: ArchiveTargetScope,
        password: CharArray?,
        token: Long
    ): String? = null

    fun smbCancelArchive(token: Long) {}
    fun smbGetArchiveProgress(): Long = 0L
    fun smbGetArchiveTotal(): Long = 0L

    /** TXT 读取结果为固定二进制 DTO：头部后才是原始正文，禁止 JSON/Base64。 */
    fun smbReadText(
        rootId: Long,
        path: String,
        parentDirectoryIndex: String,
        parentStorageIdentity: String?
    ): ByteArray? = null

    /** TXT 保存只接受固定 fingerprint DTO，正文以 ByteArray 直传 Native。 */
    fun smbSaveText(
        rootId: Long,
        path: String,
        bytes: ByteArray,
        expectedVersion: ByteArray,
        forceVersion: ByteArray?,
        recoverySessionEpoch: Long,
        recoveryGeneration: Long,
        recoveryToken: String,
        parentDirectoryIndex: String,
        parentStorageIdentity: String?
    ): ByteArray? = null

    /** 创建并回读校验远端恢复 marker；结果只包含稳定码和 marker SHA-256。 */
    fun smbWriteRecoveryMarker(
        rootId: Long,
        directory: String,
        token: String,
        sessionEpoch: Long,
        generation: Long,
        kind: Int,
        phase: Int,
        storageIdentity: String,
        temporaryPaths: Array<String>,
        finalPaths: Array<String>,
        backupPaths: Array<String>,
        typeValues: IntArray,
        completeFlags: IntArray,
        hadOriginalFlags: IntArray,
        sizes: LongArray,
        mtimeTicks: LongArray,
        changeTimeTicks: LongArray,
        fileIdentities: Array<String>,
        sha256s: Array<String>,
        originalSizes: LongArray,
        originalMtimeTicks: LongArray,
        originalChangeTimeTicks: LongArray,
        originalFileIdentities: Array<String>,
        originalSha256s: Array<String>,
        storageIdentities: Array<String>,
        parentDirectoryIndex: String,
        parentStorageIdentity: String
    ): String? = null

    fun smbRemoveRecoveryMarker(
        rootId: Long,
        directory: String,
        token: String,
        parentDirectoryIndex: String,
        parentStorageIdentity: String
    ): Int = SmbErrorCode.NATIVE_UNAVAILABLE

    /** 启动恢复只接受本地 registry 已授权的精确 marker 摘要。 */
    fun smbRecoverRecovery(
        rootId: Long,
        directory: String,
        token: String,
        sessionEpoch: Long,
        generation: Long,
        kind: Int,
        phase: Int,
        storageIdentity: String,
        markerSha256: String,
        parentDirectoryIndex: String,
        parentStorageIdentity: String
    ): String? = null

    /** V1.9 原地 7z 创建；正文不经 JSON，密码只作为临时 CharArray 传入。 */
    fun smbCreateArchive(
        rootId: Long,
        sourcePaths: Array<String>,
        archivePaths: Array<String>,
        typeValues: IntArray,
        sizes: LongArray,
        mtimeTicks: LongArray,
        changeTimeTicks: LongArray,
        fileIdentities: Array<String>,
        storageIdentities: Array<String>,
        parentDirectoryIndex: String,
        parentStorageIdentity: String?,
        outputPaths: Array<String>,
        method: Int,
        volumeSize: Long,
        encryptHeaders: Boolean,
        overwrite: Boolean,
        password: CharArray?,
        recoverySessionEpoch: Long,
        recoveryGeneration: Long,
        recoveryToken: String,
        token: Long
    ): String? = null

    // 默认实现：委托 MPVLib JNI 调用
    object Default : SmbNative {
        private fun ensureRecoveryDirectory(): Boolean {
            val context = MpvApp.recoveryContextOrNull() ?: return false
            try {
                return MPVLib.smbSetRecoveryDirectory(context) == SmbErrorCode.OK
            } catch (_: UnsatisfiedLinkError) {
                // 旧 APK 缺少该 JNI 时保持恢复 fail-closed。
                return false
            }
        }

        override fun smbAddRoot(rootId: Long, host: String, port: Int, user: String, pass: String, share: String, subpath: String): Int {
            if (!ensureRecoveryDirectory()) return SmbErrorCode.PROTOCOL
            return MPVLib.smbAddRoot(rootId, host, port, user, pass, share, subpath)
        }
        override fun smbRemoveRoot(rootId: Long) = MPVLib.smbRemoveRoot(rootId)
        override fun smbListDir(rootId: Long, path: String): String? = MPVLib.smbListDir(rootId, path)
        override fun smbStat(rootId: Long, path: String): String? = MPVLib.smbStat(rootId, path)
        override fun smbSha256(rootId: Long, path: String): String? = MPVLib.smbSha256(rootId, path)
        override fun smbRename(rootId: Long, oldPath: String, newPath: String): Int = MPVLib.smbRename(rootId, oldPath, newPath)
        override fun smbUnlink(rootId: Long, path: String): Int = MPVLib.smbUnlink(rootId, path)
        override fun smbRmdir(rootId: Long, path: String): Int = MPVLib.smbRmdir(rootId, path)
        override fun smbMkdir(rootId: Long, path: String): Int = MPVLib.smbMkdir(rootId, path)
        override fun smbMoveToTrash(rootId: Long, path: String, trashPath: String): Int = MPVLib.smbMoveToTrash(rootId, path, trashPath)
        override fun smbRestoreFromTrash(rootId: Long, trashPath: String, origPath: String): Int = MPVLib.smbRestoreFromTrash(rootId, trashPath, origPath)
        override fun smbPurgeFromTrash(rootId: Long, trashPath: String, isDirectory: Boolean): Int = MPVLib.smbPurgeFromTrash(rootId, trashPath, isDirectory)
        override fun smbVerifyTrash(rootId: Long, trashRelPath: String): Int = MPVLib.smbVerifyTrash(rootId, trashRelPath)
        override fun smbGetActivePlayPath(): String? = MPVLib.smbGetActivePlayPath()
        override fun smbGetLastError(): String? = MPVLib.smbGetLastError()
        override fun smbCopyFileResult(srcRootId: Long, srcPath: String, dstRootId: Long, dstPath: String, overwrite: Int, copyToken: Long): String? =
            MPVLib.smbCopyFileResult(srcRootId, srcPath, dstRootId, dstPath, overwrite, copyToken)
        override fun smbCancelCopy(copyToken: Long) = MPVLib.smbCancelCopy(copyToken)
        override fun smbGetCopyProgress(): Long = MPVLib.smbGetCopyProgress()
        override fun smbGetCopyTotal(): Long = MPVLib.smbGetCopyTotal()
        override fun smbInspectArchive(rootId: Long, archivePath: String, volumePaths: Array<String>, password: CharArray?, token: Long): String? =
            MPVLib.smbInspectArchive(rootId, archivePath, volumePaths, password, token)
        override fun smbVerifyArchivePassword(
            rootId: Long, archivePath: String, volumePaths: Array<String>, indices: IntArray,
            password: CharArray, token: Long
        ): String? = MPVLib.smbVerifyArchivePassword(rootId, archivePath, volumePaths, indices, password, token)

        override fun smbClearArchivePasswordCancellation(token: Long) =
            MPVLib.smbClearArchivePasswordCancellation(token)

        override fun smbExtractArchive(
            inspection: ArchiveInspection,
            plans: List<ArchiveEntryPlan>,
            scope: ArchiveTargetScope,
            password: CharArray?,
            token: Long
        ): String? {
            val frozen = ArchiveExecutionPayload(inspection, plans, scope, null)
            val source = frozen.inspection.entries
            val volumes = frozen.inspection.volumeSnapshots
            val directories = listOf(frozen.targetScope.root) + frozen.targetScope.parents
            val targets = frozen.targetScope.targets
            val plansByIndex = frozen.plans.associateBy { it.nativeIndex }
            return MPVLib.smbExtractArchive(
                rootId = frozen.targetScope.rootId,
                archivePath = frozen.inspection.canonicalArchivePath,
                dstDirectory = frozen.targetScope.destinationDirectory,
                sourceIndices = source.map { it.nativeIndex }.toIntArray(),
                sourceRawPaths = source.map { it.rawPath }.toTypedArray(),
                sourceRelativePaths = source.map { it.relativePath }.toTypedArray(),
                sourceTypes = source.map { if (it.isDirectory) 2 else 1 }.toIntArray(),
                sourceEncryptedFlags = source.map { if (it.encrypted) 1 else 0 }.toIntArray(),
                sourceUnpackedSizes = source.map { it.unpackedBytes }.toLongArray(),
                sourcePackedSizes = source.map { it.packedBytes }.toLongArray(),
                volumePaths = volumes.map { it.path }.toTypedArray(),
                volumeTypes = volumes.map { it.wireType.wireValue }.toIntArray(),
                volumeSizes = volumes.map { it.size }.toLongArray(),
                volumeFileIdentities = volumes.map { it.fileIdentity.indexHex }.toTypedArray(),
                volumeStorageIdentities = volumes.map { it.storageIdentity }.toTypedArray(),
                volumeMtimeFlags = volumes.map { if (it.mtime.available) 1 else 0 }.toIntArray(),
                volumeMtimeTicks = volumes.map { it.mtime.ticksSince1601 }.toLongArray(),
                volumeChangeTimeFlags = volumes.map { if (it.changeTime.available) 1 else 0 }.toIntArray(),
                volumeChangeTimeTicks = volumes.map { it.changeTime.ticksSince1601 }.toLongArray(),
                directoryPaths = directories.map { it.path }.toTypedArray(),
                directoryPresences = directories.map { it.presence.nativeValue }.toIntArray(),
                directoryTypes = directories.map { it.entry?.wireType?.wireValue ?: 0 }.toIntArray(),
                directoryFileIdentities = directories.map { it.entry?.fileIdentity?.indexHex.orEmpty() }.toTypedArray(),
                directoryStorageIdentities = directories.map { it.entry?.storageIdentity.orEmpty() }.toTypedArray(),
                targetIndices = targets.map { it.nativeIndex }.toIntArray(),
                targetPaths = targets.map { it.outputPath }.toTypedArray(),
                targetModes = targets.map { plansByIndex.getValue(it.nativeIndex).conflictMode.nativeValue }.toIntArray(),
                targetPresences = targets.map { it.expected.presence.nativeValue }.toIntArray(),
                targetTypes = targets.map { it.expected.entry?.wireType?.wireValue ?: 0 }.toIntArray(),
                targetSizes = targets.map { it.expected.entry?.size ?: 0L }.toLongArray(),
                targetFileIdentities = targets.map { it.expected.entry?.fileIdentity?.indexHex.orEmpty() }.toTypedArray(),
                targetStorageIdentities = targets.map { it.expected.entry?.storageIdentity.orEmpty() }.toTypedArray(),
                targetMtimeFlags = targets.map { if (it.expected.entry?.mtimeTicks?.available == true) 1 else 0 }.toIntArray(),
                targetMtimeTicks = targets.map { it.expected.entry?.mtimeTicks?.ticksSince1601 ?: 0L }.toLongArray(),
                targetChangeTimeFlags = targets.map { if (it.expected.entry?.changeTimeTicks?.available == true) 1 else 0 }.toIntArray(),
                targetChangeTimeTicks = targets.map { it.expected.entry?.changeTimeTicks?.ticksSince1601 ?: 0L }.toLongArray(),
                password = password,
                token = token
            )
        }
        override fun smbCancelArchive(token: Long) = MPVLib.smbCancelArchive(token)
        override fun smbGetArchiveProgress(): Long = MPVLib.smbGetArchiveProgress()
        override fun smbGetArchiveTotal(): Long = MPVLib.smbGetArchiveTotal()
        override fun smbReadText(
            rootId: Long,
            path: String,
            parentDirectoryIndex: String,
            parentStorageIdentity: String?
        ): ByteArray? = MPVLib.smbReadText(rootId, path, parentDirectoryIndex, parentStorageIdentity)
        override fun smbSaveText(
            rootId: Long,
            path: String,
            bytes: ByteArray,
            expectedVersion: ByteArray,
            forceVersion: ByteArray?,
            recoverySessionEpoch: Long,
            recoveryGeneration: Long,
            recoveryToken: String,
            parentDirectoryIndex: String,
            parentStorageIdentity: String?
        ): ByteArray? = MPVLib.smbSaveText(
            rootId, path, bytes, expectedVersion, forceVersion,
            recoverySessionEpoch, recoveryGeneration, recoveryToken,
            parentDirectoryIndex, parentStorageIdentity
        )
        override fun smbWriteRecoveryMarker(
            rootId: Long,
            directory: String,
            token: String,
            sessionEpoch: Long,
            generation: Long,
            kind: Int,
            phase: Int,
            storageIdentity: String,
            temporaryPaths: Array<String>,
            finalPaths: Array<String>,
            backupPaths: Array<String>,
            typeValues: IntArray,
            completeFlags: IntArray,
            hadOriginalFlags: IntArray,
            sizes: LongArray,
            mtimeTicks: LongArray,
            changeTimeTicks: LongArray,
            fileIdentities: Array<String>,
            sha256s: Array<String>,
            originalSizes: LongArray,
            originalMtimeTicks: LongArray,
            originalChangeTimeTicks: LongArray,
            originalFileIdentities: Array<String>,
            originalSha256s: Array<String>,
            storageIdentities: Array<String>,
            parentDirectoryIndex: String,
            parentStorageIdentity: String
        ): String? = MPVLib.smbWriteRecoveryMarker(
            rootId, directory, token, sessionEpoch, generation, kind, phase, storageIdentity,
            temporaryPaths, finalPaths, backupPaths, typeValues, completeFlags, hadOriginalFlags,
            sizes, mtimeTicks, changeTimeTicks, fileIdentities, sha256s, originalSizes,
            originalMtimeTicks, originalChangeTimeTicks, originalFileIdentities, originalSha256s,
            storageIdentities, parentDirectoryIndex, parentStorageIdentity
        )
        override fun smbRemoveRecoveryMarker(
            rootId: Long,
            directory: String,
            token: String,
            parentDirectoryIndex: String,
            parentStorageIdentity: String
        ): Int = MPVLib.smbRemoveRecoveryMarker(
            rootId, directory, token, parentDirectoryIndex, parentStorageIdentity
        )
        override fun smbRecoverRecovery(
            rootId: Long,
            directory: String,
            token: String,
            sessionEpoch: Long,
            generation: Long,
            kind: Int,
            phase: Int,
            storageIdentity: String,
            markerSha256: String,
            parentDirectoryIndex: String,
            parentStorageIdentity: String
        ): String? = MPVLib.smbRecoverRecovery(
            rootId, directory, token, sessionEpoch, generation, kind, phase, storageIdentity,
            markerSha256, parentDirectoryIndex, parentStorageIdentity
        )
        override fun smbCreateArchive(
            rootId: Long,
            sourcePaths: Array<String>,
            archivePaths: Array<String>,
            typeValues: IntArray,
            sizes: LongArray,
            mtimeTicks: LongArray,
            changeTimeTicks: LongArray,
            fileIdentities: Array<String>,
            storageIdentities: Array<String>,
            parentDirectoryIndex: String,
            parentStorageIdentity: String?,
            outputPaths: Array<String>,
            method: Int,
            volumeSize: Long,
            encryptHeaders: Boolean,
            overwrite: Boolean,
            password: CharArray?,
            recoverySessionEpoch: Long,
            recoveryGeneration: Long,
            recoveryToken: String,
            token: Long
        ): String? = MPVLib.smbCreateArchive(
            rootId, sourcePaths, archivePaths, typeValues, sizes, mtimeTicks, changeTimeTicks,
            fileIdentities, storageIdentities, parentDirectoryIndex, parentStorageIdentity,
            outputPaths, method, volumeSize, encryptHeaders, overwrite,
            password, recoverySessionEpoch, recoveryGeneration, recoveryToken, token
        )
    }
}
