package `is`.xyz.mpv.smb

import android.util.Log
import `is`.xyz.mpv.MpvApp
import `is`.xyz.mpv.data.Encryptor
import `is`.xyz.mpv.data.SmbSessionStore
import `is`.xyz.mpv.data.dao.SmbRootDao
import `is`.xyz.mpv.data.entity.SmbRootEntity
import `is`.xyz.mpv.archive.ArchiveContractResult
import `is`.xyz.mpv.archive.ArchiveErrorCode
import `is`.xyz.mpv.archive.ArchiveInspection
import `is`.xyz.mpv.archive.ArchiveEntryPlan
import `is`.xyz.mpv.archive.ArchiveExecutionPayload
import `is`.xyz.mpv.archive.ArchiveConflictMode
import `is`.xyz.mpv.archive.ArchivePathPresence
import `is`.xyz.mpv.archive.ArchivePathSnapshot
import `is`.xyz.mpv.archive.ArchiveTargetSnapshot
import `is`.xyz.mpv.archive.ArchiveTargetScope
import `is`.xyz.mpv.archive.ArchiveManifestParser
import `is`.xyz.mpv.archive.ArchiveVolume
import `is`.xyz.mpv.archive.ArchiveVolumeResolver
import `is`.xyz.mpv.archive.ArchiveOperationResult
import `is`.xyz.mpv.archive.ArchiveCompressionExecutor
import `is`.xyz.mpv.archive.ArchiveCompressionManifest
import `is`.xyz.mpv.archive.ArchiveCompressionManifestEntry
import `is`.xyz.mpv.archive.ArchiveCompressionListFailure
import `is`.xyz.mpv.archive.ArchiveCompressionPayload
import `is`.xyz.mpv.archive.ArchiveCompressionResult
import `is`.xyz.mpv.archive.ArchiveRecoveryHooks
import `is`.xyz.mpv.archive.ArchiveRecoveryLease
import `is`.xyz.mpv.archive.ArchiveRecoveryPrepareResult
import `is`.xyz.mpv.text.TextCodec
import `is`.xyz.mpv.text.TextEditorSession
import `is`.xyz.mpv.text.TextFilePolicy
import `is`.xyz.mpv.text.TextFileReadResult
import `is`.xyz.mpv.text.TextNativeWire
import `is`.xyz.mpv.text.TextNativeSaveResult
import `is`.xyz.mpv.text.TextPresence
import `is`.xyz.mpv.text.TextSaveGateway
import `is`.xyz.mpv.text.TextSaveOutcome
import `is`.xyz.mpv.text.TextVersion
import `is`.xyz.mpv.fileoperation.FileCopyResult
import `is`.xyz.mpv.fileoperation.FileOperationRepo
import `is`.xyz.mpv.fileoperation.FileStatResult
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener
import java.util.UUID

private const val ARCHIVE_INSPECT_TAG = "ArchiveInspect"
private const val ARCHIVE_EXTRACT_TAG = "ArchiveExtract"

private fun archiveRecoverySiblingPath(
    path: String,
    token: String,
    suffix: String,
    volumeIndex: Int,
    numbered: Boolean
): String {
    val slash = path.lastIndexOf('/')
    val parent = if (slash < 0) "" else path.substring(0, slash + 1)
    val name = if (slash < 0) path else path.substring(slash + 1)
    val base = if (suffix == ".bak") ".${token}.backup-$name" else ".${token}$suffix"
    return parent + base + if (numbered) ".%03d".format(java.util.Locale.ROOT, volumeIndex + 1) else ""
}

private fun textRecoverySiblingPath(path: String, token: String, suffix: String): String {
    val slash = path.lastIndexOf('/')
    val parent = if (slash < 0) "" else path.substring(0, slash + 1)
    val name = if (slash < 0) path else path.substring(slash + 1)
    return "$parent.$name.mpv-extract-$token$suffix"
}

data class SmbDirectoryIdentityResult(
    val code: Int,
    val index: SmbFileIdentity = SmbFileIdentity.unavailable(),
    val storageIdentity: String? = null
)

// SMB 仓库层：调用 SmbNative 获取目录/属性/文件操作，返回 DTO 或错误码
// 线程安全：所有 Native 调用在工作线程（Dispatchers.IO）
// 注：依赖 SmbRootDao 接口，生产用 Room 实现（Room compiler 恢复后）或 ManualSmbRootDao
class SmbRepository(
    private val smbRootDao: SmbRootDao,
    private val encryptor: Encryptor,
    private val native: SmbNative = SmbNative.Default,
    private val recoveryRegistry: SmbRecoveryRegistry? = MpvApp.recoveryRegistryOrNull()
) : FileOperationRepo {
    private val mutationCoordinator = SmbMutationCoordinator.global

    sealed class RecoveryResult {
        data class PreparationFailed(val code: Int) : RecoveryResult()
        data class NativeCallFailed(val code: Int) : RecoveryResult()
        data class Response(val raw: String) : RecoveryResult()
    }

    /** 调用方已持目录锁；同一配置 Gate 内准备根并恢复，避免配置快照在两步间被替换。 */
    suspend fun recoverRecord(record: SmbRecoveryRecord): RecoveryResult = withContext(Dispatchers.IO) {
        SmbConfigRuntimeGate.withExclusive {
            currentCoroutineContext().ensureActive()
            val preparationCode = try {
                mapMissingRootJni {
                    val prepared = loadNativeRootLocked(record.rootId)
                    // Loading can suspend. Observe cancellation before handing the result to Native.
                    currentCoroutineContext().ensureActive()
                    registerNativeRoot(prepared)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                SmbErrorCode.UNKNOWN
            }
            Log.i("SmbRecovery", "phase=preparation code=$preparationCode count=1")
            // addRoot 是同步调用；返回后重新观察取消，不能继续进入恢复 JNI。
            currentCoroutineContext().ensureActive()
            if (preparationCode != SmbErrorCode.OK) {
                return@withExclusive RecoveryResult.PreparationFailed(preparationCode)
            }
            currentCoroutineContext().ensureActive()
            Log.i("SmbRecovery", "phase=native_call code=0 count=1")
            val result = try {
                val raw = native.smbRecoverRecovery(
                    rootId = record.rootId,
                    directory = record.directory,
                    token = record.token,
                    sessionEpoch = record.sessionEpoch,
                    generation = record.generation,
                    kind = record.kind.wireValue,
                    phase = record.phase.wireValue,
                    storageIdentity = record.storageIdentity,
                    markerSha256 = record.markerSha256,
                    parentDirectoryIndex = record.targetIndexHex,
                    parentStorageIdentity = record.storageIdentity
                )
                if (raw == null) RecoveryResult.NativeCallFailed(SmbErrorCode.PROTOCOL)
                else RecoveryResult.Response(raw)
            } catch (e: CancellationException) {
                throw e
            } catch (_: UnsatisfiedLinkError) {
                RecoveryResult.NativeCallFailed(SmbErrorCode.NATIVE_UNAVAILABLE)
            } catch (_: Exception) {
                RecoveryResult.NativeCallFailed(SmbErrorCode.UNKNOWN)
            }
            val callCode = when (result) {
                is RecoveryResult.NativeCallFailed -> result.code
                else -> SmbErrorCode.OK
            }
            Log.i("SmbRecovery", "phase=native_return code=$callCode count=1")
            // 同步 JNI 返回不等于协程仍有效，也不保证已进入的远端操作能被取消。
            currentCoroutineContext().ensureActive()
            result
        }
    }
    // 列目录，成功返回条目列表，失败返回错误码
    override suspend fun listDir(rootId: Long, path: String): ListResult {
        if (!SmbPathPolicy.isSafePath(path)) return ListResult.Error(SmbErrorCode.PROTOCOL)
        return withContext(Dispatchers.IO) {
            val root = smbRootDao.getById(rootId)
                ?: return@withContext ListResult.Error(SmbErrorCode.NOT_FOUND)
            when (val inject = ensureNativeRoot(root)) {
                SmbErrorCode.OK -> Unit
                else -> return@withContext ListResult.Error(inject)
            }
            val json = try {
                native.smbListDir(rootId, path)
            } catch (_: UnsatisfiedLinkError) {
                return@withContext ListResult.Error(SmbErrorCode.NATIVE_UNAVAILABLE)
            }
            if (json == null) {
                val code = parseErrorCode(native.smbGetLastError())
                return@withContext ListResult.Error(code)
            }
            parseJsonErrorCode(json)?.let { code ->
                return@withContext ListResult.Error(code)
            }
            val entries = try {
                parseEntryArray(json)
            } catch (_: Exception) {
                return@withContext ListResult.Error(SmbErrorCode.PROTOCOL)
            }
            ListResult.Success(entries)
        }
    }

    // 列出所有 SMB 根（用于侧栏/根选择）
    suspend fun listRoots(): List<SmbRoot> {
        return withContext(Dispatchers.IO) {
            smbRootDao.getAll().map { it.toSmbRoot() }
        }
    }

    // 查询单个条目属性
    override suspend fun stat(rootId: Long, path: String): SmbEntry? =
        statWithResult(rootId, path).entry

    override suspend fun statWithResult(rootId: Long, path: String): FileStatResult {
        if (!SmbPathPolicy.isSafePath(path)) {
            return FileStatResult(entry = null, code = SmbErrorCode.PROTOCOL)
        }
        return withContext(Dispatchers.IO) {
            val root = smbRootDao.getById(rootId)
                ?: return@withContext FileStatResult(null, SmbErrorCode.NOT_FOUND)
            when (val inject = ensureNativeRoot(root)) {
                SmbErrorCode.OK -> Unit
                else -> return@withContext FileStatResult(null, inject)
            }
            val json = try {
                native.smbStat(rootId, path)
            } catch (_: UnsatisfiedLinkError) {
                return@withContext FileStatResult(null, SmbErrorCode.NATIVE_UNAVAILABLE)
            }
            if (json == null) {
                return@withContext FileStatResult(null, parseErrorCode(native.smbGetLastError()))
            }
            parseJsonErrorCode(json)?.let { code ->
                return@withContext FileStatResult(null, code)
            }
            val entry = try {
                parseEntry(JSONObject(json), rootStat = path.isEmpty() || path == "/")
            } catch (_: Exception) {
                return@withContext FileStatResult(null, SmbErrorCode.PROTOCOL)
            }
            FileStatResult(entry, SmbErrorCode.OK)
        }
    }

    suspend fun captureDirectoryIdentity(rootId: Long, path: String): SmbDirectoryIdentityResult {
        if (!SmbPathPolicy.isSafePath(path)) return SmbDirectoryIdentityResult(SmbErrorCode.PROTOCOL)
        val result = statWithResult(rootId, path)
        val entry = result.entry ?: return SmbDirectoryIdentityResult(result.code)
        if (entry.wireType != SmbWireFileType.DIRECTORY || !entry.fileIdentity.available ||
            entry.storageIdentity.isNullOrEmpty()) {
            return SmbDirectoryIdentityResult(SmbErrorCode.RECOVERY_UNTRUSTED)
        }
        return SmbDirectoryIdentityResult(
            code = SmbErrorCode.OK,
            index = entry.fileIdentity,
            storageIdentity = entry.storageIdentity
        )
    }

    /** 计算待删除文件或文件夹包含的文件总大小；无法完整读取时返回 null。 */
    suspend fun calculateTotalSize(rootId: Long, path: String, isDir: Boolean): Long? {
        return SmbTotalSizeCalculator(
            listDir = { childPath ->
                when (val result = listDir(rootId, childPath)) {
                    is ListResult.Success -> result.entries
                    is ListResult.Error -> null
                }
            },
            stat = { childPath -> stat(rootId, childPath) }
        ).calculate(path, isDir)
    }

    // 删除文件或目录（B7: 文件正在播放时返回 FILE_IN_USE）
    // 计算单个 SMB 文件的 SHA-256；仅使用已配置根的只读 Native 通道。
    suspend fun sha256(rootId: Long, path: String): String? {
        if (!SmbPathPolicy.isSafePath(path)) return null
        return withContext(Dispatchers.IO) {
            val root = smbRootDao.getById(rootId) ?: return@withContext null
            if (ensureNativeRoot(root) != SmbErrorCode.OK) return@withContext null
            try {
                native.smbSha256(rootId, path)
            } catch (_: UnsatisfiedLinkError) {
                null
            }
        }
    }

    override suspend fun delete(rootId: Long, path: String, isDir: Boolean): Int {
        if (!SmbPathPolicy.isSafeMutationPath(path)) return SmbErrorCode.PROTOCOL
        return withContext(Dispatchers.IO) {
            val root = smbRootDao.getById(rootId) ?: return@withContext SmbErrorCode.NOT_FOUND
            when (val inject = ensureNativeRoot(root)) {
                SmbErrorCode.OK -> Unit
                else -> return@withContext inject
            }
            // B7 防护：文件正在播放时禁止删除
            if (!isDir && isFileInUse(rootId, path)) {
                return@withContext SmbErrorCode.FILE_IN_USE
            }
            if (isDir) native.smbRmdir(rootId, path) else native.smbUnlink(rootId, path)
        }
    }

    // 重命名
    override suspend fun rename(rootId: Long, oldPath: String, newPath: String): Int {
        if (!SmbPathPolicy.isSafeMutationPath(oldPath) ||
            !SmbPathPolicy.isSafeMutationPath(newPath)
        ) {
            return SmbErrorCode.PROTOCOL
        }
        return withContext(Dispatchers.IO) {
            val root = smbRootDao.getById(rootId) ?: return@withContext SmbErrorCode.NOT_FOUND
            when (val inject = ensureNativeRoot(root)) {
                SmbErrorCode.OK -> Unit
                else -> return@withContext inject
            }
            native.smbRename(rootId, oldPath, newPath)
        }
    }

    // 新建文件夹
    override suspend fun mkdir(rootId: Long, path: String): Int {
        if (!SmbPathPolicy.isSafeMutationPath(path)) return SmbErrorCode.PROTOCOL
        return withContext(Dispatchers.IO) {
            val root = smbRootDao.getById(rootId) ?: return@withContext SmbErrorCode.NOT_FOUND
            when (val inject = ensureNativeRoot(root)) {
                SmbErrorCode.OK -> Unit
                else -> return@withContext inject
            }
            native.smbMkdir(rootId, path)
        }
    }

    // 移动到回收站；旧调用保留，但 Native 也接收精确唯一目标路径。
    suspend fun moveToTrash(rootId: Long, path: String, trashRelPath: String): Int {
        if (!SmbPathPolicy.isSafeMutationPath(path) ||
            !SmbPathPolicy.isSafeMutationPath(trashRelPath)
        ) {
            return SmbErrorCode.PROTOCOL
        }
        val basename = path.substringAfterLast('/')
        val trashPath = "${trashRelPath.trimEnd('/')}/.${UUID.randomUUID()}-$basename"
        return moveToTrashExact(rootId, path, trashPath)
    }

    // 事务协调器使用此方法，确保 registry 中保存的就是 Native 实际 rename 目标。
    suspend fun moveToTrashExact(rootId: Long, path: String, trashPath: String): Int {
        if (!SmbPathPolicy.isSafeMutationPath(path) ||
            !SmbPathPolicy.isSafeMutationPath(trashPath)
        ) {
            return SmbErrorCode.PROTOCOL
        }
        return withContext(Dispatchers.IO) {
            val root = smbRootDao.getById(rootId) ?: return@withContext SmbErrorCode.NOT_FOUND
            when (val inject = ensureNativeRoot(root)) {
                SmbErrorCode.OK -> Unit
                else -> return@withContext inject
            }
            // B7 防护：文件正在播放时禁止移动到回收站
            if (isFileInUse(rootId, path)) {
                return@withContext SmbErrorCode.FILE_IN_USE
            }
            native.smbMoveToTrash(rootId, path, trashPath)
        }
    }

    // 从回收站恢复（B7: 原路径文件正在播放时返回 FILE_IN_USE）
    suspend fun restoreFromTrash(rootId: Long, trashPath: String, origPath: String): Int {
        if (!SmbPathPolicy.isSafeMutationPath(trashPath) ||
            !SmbPathPolicy.isSafeMutationPath(origPath)
        ) {
            return SmbErrorCode.PROTOCOL
        }
        return withContext(Dispatchers.IO) {
            val root = smbRootDao.getById(rootId) ?: return@withContext SmbErrorCode.NOT_FOUND
            when (val inject = ensureNativeRoot(root)) {
                SmbErrorCode.OK -> Unit
                else -> return@withContext inject
            }
            // B7 防护：原路径文件正在播放时禁止恢复（避免覆盖正在播放的文件）
            if (isFileInUse(rootId, origPath)) {
                return@withContext SmbErrorCode.FILE_IN_USE
            }
            native.smbRestoreFromTrash(rootId, trashPath, origPath)
        }
    }

    // 从回收站彻底删除
    suspend fun purgeFromTrash(rootId: Long, trashPath: String, isDirectory: Boolean): Int {
        if (!SmbPathPolicy.isSafeMutationPath(trashPath)) return SmbErrorCode.PROTOCOL
        return withContext(Dispatchers.IO) {
            val root = smbRootDao.getById(rootId) ?: return@withContext SmbErrorCode.NOT_FOUND
            when (val inject = ensureNativeRoot(root)) {
                SmbErrorCode.OK -> Unit
                else -> return@withContext inject
            }
            native.smbPurgeFromTrash(rootId, trashPath, isDirectory)
        }
    }

    // 验证回收站能力（同共享回收路径 + 权限 + 原子重命名）
    suspend fun verifyTrash(rootId: Long, trashRelPath: String): Int {
        if (!SmbPathPolicy.isSafeMutationPath(trashRelPath)) return SmbErrorCode.PROTOCOL
        return withContext(Dispatchers.IO) {
            val root = smbRootDao.getById(rootId) ?: return@withContext SmbErrorCode.NOT_FOUND
            when (val inject = ensureNativeRoot(root)) {
                SmbErrorCode.OK -> Unit
                else -> return@withContext inject
            }
            native.smbVerifyTrash(rootId, trashRelPath)
        }
    }

    // V1.5 复制文件（同根或跨根），返回单次 Native 结构化结果。
    // 跨根时按锁顺序 ensure 两个 rootId；native smbCopyFile 内部分块拷贝 + 临时文件 + 原子改名
    // overwrite=true 先备份旧目标再原子替换，落位失败回滚；false 不覆盖（竞态 EEXIST 返回 ALREADY_EXISTS=4）
    suspend fun copyFile(
        srcRootId: Long,
        srcPath: String,
        dstRootId: Long,
        dstPath: String,
        overwrite: Boolean
    ): FileCopyResult = copyFile(
        srcRootId, srcPath, dstRootId, dstPath, overwrite, copyToken = 0L
    )

    override suspend fun copyFile(
        srcRootId: Long,
        srcPath: String,
        dstRootId: Long,
        dstPath: String,
        overwrite: Boolean,
        copyToken: Long
    ): FileCopyResult {
        if (!SmbPathPolicy.isSafeMutationPath(srcPath) ||
            !SmbPathPolicy.isSafeMutationPath(dstPath)
        ) {
            return FileCopyResult(SmbErrorCode.PROTOCOL)
        }
        return withContext(Dispatchers.IO) {
            val srcRoot = smbRootDao.getById(srcRootId)
                ?: return@withContext FileCopyResult(SmbErrorCode.NOT_FOUND)
            val dstRoot = smbRootDao.getById(dstRootId)
                ?: return@withContext FileCopyResult(SmbErrorCode.NOT_FOUND)
            when (val injectSrc = ensureNativeRoot(srcRoot)) {
                SmbErrorCode.OK -> Unit
                else -> return@withContext FileCopyResult(injectSrc)
            }
            // 跨根时还需 ensure 目标根（同根已 ensure）
            if (dstRootId != srcRootId) {
                when (val injectDst = ensureNativeRoot(dstRoot)) {
                    SmbErrorCode.OK -> Unit
                    else -> return@withContext FileCopyResult(injectDst)
                }
            }
            try {
                FileCopyResult.parseNative(
                    native.smbCopyFileResult(
                        srcRootId,
                        srcPath,
                        dstRootId,
                        dstPath,
                        if (overwrite) 1 else 0,
                        copyToken
                    )
                ) ?: FileCopyResult(SmbErrorCode.PROTOCOL)
            } catch (_: UnsatisfiedLinkError) {
                FileCopyResult(SmbErrorCode.NATIVE_UNAVAILABLE)
            }
        }
    }

    // V1.5 取消指定复制；令牌可在 Repository 做根注入时提前抵达 Native。
    override fun cancelCopy(copyToken: Long) {
        try {
            native.smbCancelCopy(copyToken)
        } catch (_: UnsatisfiedLinkError) {
            // JNI 未编入时无正在执行的 native 拷贝，无需处理
        }
    }

    // V1.5 当前拷贝进度查询（同步，读 native 全局原子量，无 IO；H-3 速度/ETA 轮询用）
    override fun getCopyProgress(): Long = try {
        native.smbGetCopyProgress()
    } catch (_: UnsatisfiedLinkError) { 0L }

    override fun getCopyTotal(): Long = try {
        native.smbGetCopyTotal()
    } catch (_: UnsatisfiedLinkError) { 0L }

    /**
     * 归档预检。Native 返回的 manifest 只进入严格 [ArchiveManifestParser]，不信任其路径、大小或索引。
     * passwordCopy 在 JNI 返回后立即清零；调用者持有的 CharArray 由其 Secret 生命周期负责。
     */
    override suspend fun inspectArchive(
        rootId: Long,
        archivePath: String,
        volumePaths: List<String>,
        password: CharArray?,
        token: Long
    ): ArchiveContractResult<ArchiveInspection> = inspectArchiveInternal(rootId, archivePath, volumePaths, password, token)

    suspend fun verifyArchivePassword(
        rootId: Long,
        inspection: ArchiveInspection,
        encryptedIndices: IntArray,
        password: CharArray,
        token: Long
    ): ArchiveContractResult<ArchiveInspection> = coroutineScope {
        suspendCancellableCoroutine { continuation ->
            val lock = Any()
            var finished = false
            launch(start = CoroutineStart.UNDISPATCHED) {
                continuation.invokeOnCancellation {
                    synchronized(lock) {
                        if (!finished) cancelArchive(token)
                    }
                }
                try {
                    if (continuation.isActive) {
                        val result = inspectArchiveInternal(
                            rootId, inspection.canonicalArchivePath, inspection.volumePaths, password,
                            token, encryptedIndices
                        )
                        continuation.resume(result)
                    }
                } catch (e: CancellationException) {
                    continuation.cancel(e)
                    throw e
                } finally {
                    synchronized(lock) {
                        finished = true
                        // A cancellation can arrive before registration or after native has returned.
                        try {
                            native.smbClearArchivePasswordCancellation(token)
                        } catch (_: UnsatisfiedLinkError) {
                            // This native version cannot start a password verification.
                        }
                    }
                }
            }
        }
    }

    private suspend fun inspectArchiveInternal(
        rootId: Long,
        archivePath: String,
        volumePaths: List<String>,
        password: CharArray?,
        token: Long,
        encryptedIndices: IntArray? = null
    ): ArchiveContractResult<ArchiveInspection> {
        val operationId = java.lang.Long.toHexString(System.nanoTime())
        Log.i(
            ARCHIVE_INSPECT_TAG,
            "event=archive_inspect_start op=$operationId rootId=$rootId " +
                "pathChars=${archivePath.length} tokenPresent=${token != 0L}"
        )
        val volumeSet = ArchiveVolumeResolver.resolve(
            ArchiveVolume(rootId, archivePath),
            volumePaths.map { ArchiveVolume(rootId, it) }
        )
        if (!SmbPathPolicy.isSafeMutationPath(archivePath) ||
            volumePaths.isEmpty() || volumePaths.distinct().size != volumePaths.size ||
            archivePath !in volumePaths ||
            volumePaths.any { !SmbPathPolicy.isSafeMutationPath(it) } ||
            volumeSet !is ArchiveContractResult.Success ||
            volumeSet.value.canonicalArchivePath != archivePath ||
            volumeSet.value.volumePaths != volumePaths
        ) {
            Log.w(
                ARCHIVE_INSPECT_TAG,
                "event=archive_inspect_complete op=$operationId result=INVALID_PATH"
            )
            return ArchiveContractResult.Failure(ArchiveErrorCode.INVALID_PATH)
        }
        return withContext(Dispatchers.IO) {
            val root = smbRootDao.getById(rootId)
                ?: return@withContext ArchiveContractResult.Failure(
                    ArchiveErrorCode.NOT_FOUND
                ).also {
                    Log.e(
                        ARCHIVE_INSPECT_TAG,
                        "event=archive_inspect_complete op=$operationId result=NOT_FOUND"
                    )
                }
            when (val inject = ensureNativeRoot(root)) {
                SmbErrorCode.OK -> Unit
                SmbErrorCode.NATIVE_UNAVAILABLE ->
                    return@withContext ArchiveContractResult.Failure(
                        ArchiveErrorCode.NATIVE_UNAVAILABLE
                    ).also {
                        Log.e(
                            ARCHIVE_INSPECT_TAG,
                            "event=archive_inspect_complete op=$operationId result=NATIVE_UNAVAILABLE"
                        )
                    }
                else -> return@withContext ArchiveContractResult.Failure(
                    mapArchiveError(inject)
                ).also {
                    Log.e(
                        ARCHIVE_INSPECT_TAG,
                        "event=archive_inspect_complete op=$operationId result=${it.code.name} stage=ensure_root"
                    )
                }
            }
            val passwordCopy = password?.copyOf()
            try {
                val json = try {
                    if (encryptedIndices == null) {
                        native.smbInspectArchive(rootId, archivePath, volumePaths.toTypedArray(), passwordCopy, token)
                    } else {
                        native.smbVerifyArchivePassword(
                            rootId, archivePath, volumePaths.toTypedArray(), encryptedIndices,
                            checkNotNull(passwordCopy), token
                        )
                    }
                } catch (_: UnsatisfiedLinkError) {
                    return@withContext ArchiveContractResult.Failure(
                        ArchiveErrorCode.NATIVE_UNAVAILABLE
                    ).also {
                        Log.e(
                            ARCHIVE_INSPECT_TAG,
                            "event=archive_inspect_complete op=$operationId result=NATIVE_UNAVAILABLE stage=native_call"
                        )
                    }
                }
                Log.i(
                    ARCHIVE_INSPECT_TAG,
                    "event=archive_inspect_native_return op=$operationId jsonChars=${json?.length ?: -1}"
                )
                if (json == null) {
                    val nativeCode = parseErrorCode(native.smbGetLastError())
                    val archiveCode = mapArchiveError(nativeCode)
                    Log.e(
                        ARCHIVE_INSPECT_TAG,
                        "event=archive_inspect_complete op=$operationId result=${archiveCode.name} " +
                            "stage=native_error nativeCode=$nativeCode"
                    )
                    return@withContext ArchiveContractResult.Failure(
                        archiveCode
                    )
                }
                parseArchiveError(json)?.let {
                    Log.e(
                        ARCHIVE_INSPECT_TAG,
                        "event=archive_inspect_complete op=$operationId result=${it.name} stage=native_error"
                    )
                    return@withContext ArchiveContractResult.Failure(it)
                }
                val result = ArchiveManifestParser.parse(
                    json,
                    archivePath.substringBeforeLast('/', "")
                ) { diagnostic ->
                    Log.w(
                        ARCHIVE_INSPECT_TAG,
                        "event=archive_inspect_diagnostic op=$operationId $diagnostic"
                    )
                }
                if (result is ArchiveContractResult.Success &&
                    (result.value.canonicalArchivePath != archivePath ||
                        result.value.volumePaths != volumePaths)) {
                    return@withContext ArchiveContractResult.Failure(
                        ArchiveErrorCode.INVALID_MANIFEST_FIELD
                    )
                }
                when (result) {
                    is ArchiveContractResult.Success -> Log.i(
                        ARCHIVE_INSPECT_TAG,
                        "event=archive_inspect_complete op=$operationId result=OK"
                    )
                    is ArchiveContractResult.Failure -> Log.e(
                        ARCHIVE_INSPECT_TAG,
                        "event=archive_inspect_complete op=$operationId result=${result.code.name} stage=manifest_parse"
                    )
                }
                result
            } finally {
                passwordCopy?.fill('\u0000')
            }
        }
    }

    /** 压缩清单只在 FileOperationManager 已取得串行队列后执行。 */
    override suspend fun compressArchive(
        payload: ArchiveCompressionPayload,
        token: Long,
        isCanceled: () -> Boolean
    ): ArchiveCompressionResult {
        val root = smbRootDao.getById(payload.rootId)
            ?: return ArchiveCompressionResult(SmbErrorCode.NOT_FOUND, false)
        val inject = ensureNativeRoot(root)
        if (inject != SmbErrorCode.OK) return ArchiveCompressionResult(inject, false)
        val executor = ArchiveCompressionExecutor(
            listDirectory = { rootId, path ->
                when (val listed = listDir(rootId, path)) {
                    is ListResult.Success -> listed.entries
                    is ListResult.Error -> throw ArchiveCompressionListFailure(listed.code)
                }
            },
            native = native,
            recoveryHooks = recoveryRegistry?.let { registry ->
                object : ArchiveRecoveryHooks {
                    override suspend fun prepare(
                        payload: ArchiveCompressionPayload,
                        manifest: ArchiveCompressionManifest,
                        outputPaths: List<String>
                    ): ArchiveRecoveryPrepareResult =
                        prepareCompressionRecovery(registry, payload, manifest, outputPaths)

                    override suspend fun finish(
                        lease: ArchiveRecoveryLease,
                        result: ArchiveCompressionResult
                    ) {
                        finishRecovery(registry, lease, result)
                    }
                }
            }
        )
        return mutationCoordinator.withDirectory(payload.rootId, payload.options.currentDirectory) {
            executor.execute(payload, token, isCanceled)
        }
    }

    private suspend fun prepareCompressionRecovery(
        registry: SmbRecoveryRegistry,
        payload: ArchiveCompressionPayload,
        manifest: ArchiveCompressionManifest,
        outputPaths: List<String>
    ): ArchiveRecoveryPrepareResult = withContext(Dispatchers.IO) {
        if (manifest.entries.isEmpty() || outputPaths.isEmpty() ||
            outputPaths.size > SmbRecoveryKind.COMPRESSION.maxMappings ||
            !payload.parentDirectoryIndex.available || payload.parentStorageIdentity.isNullOrEmpty() ||
            manifest.entries.any {
                !it.fileIdentity.available || it.storageIdentity != payload.parentStorageIdentity
            }
        ) {
            return@withContext ArchiveRecoveryPrepareResult(SmbErrorCode.RECOVERY_UNTRUSTED)
        }
        val directory = payload.options.currentDirectory.trim('/').ifEmpty { "/" }
        val begin = registry.begin(
            rootId = payload.rootId,
            storageIdentity = payload.parentStorageIdentity,
            directory = directory,
            targetIndexHex = payload.parentDirectoryIndex.indexHex,
            kind = SmbRecoveryKind.COMPRESSION,
            mappingCount = outputPaths.size
        )
        val record = begin.record ?: return@withContext ArchiveRecoveryPrepareResult(begin.code)
        val numbered = outputPaths.size > 1
        val mappings = ArrayList<SmbRecoveryMapping>(outputPaths.size)
        for ((index, finalPath) in outputPaths.withIndex()) {
            val original = statWithResult(payload.rootId, finalPath)
            val originalEntry = when {
                original.code == SmbErrorCode.NOT_FOUND && original.entry == null -> null
                original.code != SmbErrorCode.OK || original.entry == null -> {
                    registry.remove(record.token)
                    return@withContext ArchiveRecoveryPrepareResult(
                        if (original.code == SmbErrorCode.OK) SmbErrorCode.RECOVERY_UNTRUSTED else original.code
                    )
                }
                else -> original.entry
            }
            if (originalEntry != null &&
                (originalEntry.wireType != SmbWireFileType.REGULAR_FILE ||
                    !originalEntry.fileIdentity.available || originalEntry.storageIdentity.isNullOrEmpty() ||
                    originalEntry.storageIdentity != record.storageIdentity)
            ) {
                registry.remove(record.token)
                return@withContext ArchiveRecoveryPrepareResult(SmbErrorCode.UNSUPPORTED_TYPE)
            }
            val originalSha = if (originalEntry == null) {
                SmbRecoveryRecord.zeroMarkerSha256()
            } else {
                try {
                    native.smbSha256(payload.rootId, finalPath)
                } catch (_: UnsatisfiedLinkError) {
                    null
                } ?: run {
                    registry.remove(record.token)
                    return@withContext ArchiveRecoveryPrepareResult(SmbErrorCode.NATIVE_UNAVAILABLE)
                }
            }
            if (originalEntry != null &&
                !originalSha.matches(Regex("[0-9a-f]{64}")) ||
                originalEntry != null && originalSha == SmbRecoveryRecord.zeroMarkerSha256()
            ) {
                registry.remove(record.token)
                return@withContext ArchiveRecoveryPrepareResult(SmbErrorCode.RECOVERY_UNTRUSTED)
            }
            val originalSize = originalEntry?.size ?: 0L
            val originalMtime = originalEntry?.mtimeTicks?.takeIf { it.available }?.ticksSince1601 ?: 0L
            val originalChange = originalEntry?.changeTimeTicks?.takeIf { it.available }?.ticksSince1601 ?: 0L
            val originalIndex = originalEntry?.fileIdentity?.indexHex ?: "0000000000000000"
            mappings += SmbRecoveryMapping(
                temporaryPath = archiveRecoverySiblingPath(finalPath, record.token, ".tmp.7z", index, numbered),
                finalPath = finalPath,
                backupPath = archiveRecoverySiblingPath(finalPath, record.token, ".bak", index, numbered),
                wireType = SmbWireFileType.REGULAR_FILE.wireValue,
                complete = false,
                size = 0L,
                mtimeTicks = 0L,
                changeTimeTicks = 0L,
                fileIdentity = "0000000000000000",
                sha256 = SmbRecoveryRecord.zeroMarkerSha256(),
                hadOriginal = originalEntry != null,
                originalSize = originalSize,
                originalMtimeTicks = originalMtime,
                originalChangeTimeTicks = originalChange,
                originalFileIdentity = originalIndex,
                originalSha256 = originalSha
            )
        }
        val markerJson = try {
            native.smbWriteRecoveryMarker(
                rootId = payload.rootId,
                directory = directory,
                token = record.token,
                sessionEpoch = record.sessionEpoch,
                generation = record.generation,
                kind = record.kind.wireValue,
                phase = SmbRecoveryPhase.WRITING.wireValue,
                storageIdentity = record.storageIdentity,
                temporaryPaths = mappings.map { it.temporaryPath }.toTypedArray(),
                finalPaths = mappings.map { it.finalPath }.toTypedArray(),
                backupPaths = mappings.map { it.backupPath }.toTypedArray(),
                typeValues = mappings.map { it.wireType }.toIntArray(),
                completeFlags = mappings.map { if (it.complete) 1 else 0 }.toIntArray(),
                hadOriginalFlags = mappings.map { if (it.hadOriginal) 1 else 0 }.toIntArray(),
                sizes = mappings.map { it.size }.toLongArray(),
                mtimeTicks = mappings.map { it.mtimeTicks }.toLongArray(),
                changeTimeTicks = mappings.map { it.changeTimeTicks }.toLongArray(),
                fileIdentities = mappings.map { it.fileIdentity }.toTypedArray(),
                sha256s = mappings.map { it.sha256 }.toTypedArray(),
                originalSizes = mappings.map { it.originalSize }.toLongArray(),
                originalMtimeTicks = mappings.map { it.originalMtimeTicks }.toLongArray(),
                originalChangeTimeTicks = mappings.map { it.originalChangeTimeTicks }.toLongArray(),
                originalFileIdentities = mappings.map { it.originalFileIdentity }.toTypedArray(),
                originalSha256s = mappings.map { it.originalSha256 }.toTypedArray(),
                storageIdentities = Array(mappings.size) { record.storageIdentity },
                parentDirectoryIndex = payload.parentDirectoryIndex.indexHex,
                parentStorageIdentity = record.storageIdentity
            )
        } catch (_: UnsatisfiedLinkError) {
            null
        }
        val response = parseRecoveryMarkerResponse(markerJson)
        if (response == null || response.first != SmbErrorCode.OK ||
            !response.second.matches(Regex("[0-9a-f]{64}"))) {
            registry.remove(record.token)
            return@withContext ArchiveRecoveryPrepareResult(response?.first ?: SmbErrorCode.NATIVE_UNAVAILABLE)
        }
        val localPreparation = registry.prepareMarker(record, mappings, SmbRecoveryPhase.WRITING)
        if (localPreparation == null || localPreparation.markerSha256 != response.second) {
            removeRecoveryMarker(record)
            registry.remove(record.token)
            return@withContext ArchiveRecoveryPrepareResult(SmbErrorCode.RECOVERY_UNTRUSTED)
        }
        val authorized = registry.authorize(
            record.token, response.second, SmbRecoveryPhase.WRITING, record.generation
        )
        if (authorized != SmbErrorCode.OK) {
            removeRecoveryMarker(record)
            registry.remove(record.token)
            return@withContext ArchiveRecoveryPrepareResult(authorized)
        }
        ArchiveRecoveryPrepareResult(
            SmbErrorCode.OK,
            ArchiveRecoveryLease(
                token = record.token,
                generation = record.generation,
                rootId = payload.rootId,
                directory = directory,
                parentDirectoryIndex = payload.parentDirectoryIndex.indexHex,
                parentStorageIdentity = record.storageIdentity,
                record = record,
                mappings = mappings
            )
        )
    }

    private suspend fun finishRecovery(
        registry: SmbRecoveryRegistry,
        lease: ArchiveRecoveryLease,
        result: ArchiveCompressionResult
    ) = withContext(Dispatchers.IO) {
        if (result.residualPaths.isNotEmpty()) return@withContext
        val code = try {
            native.smbRemoveRecoveryMarker(
                lease.rootId,
                lease.directory,
                lease.token,
                lease.parentDirectoryIndex,
                lease.parentStorageIdentity
            )
        } catch (_: UnsatisfiedLinkError) {
            SmbErrorCode.NATIVE_UNAVAILABLE
        }
        if (code == SmbErrorCode.OK || code == SmbErrorCode.NOT_FOUND) {
            registry.remove(lease.token)
        }
    }

    private fun parseRecoveryMarkerResponse(raw: String?): Pair<Int, String>? {
        if (raw == null) return null
        return try {
            val objectValue = JSONObject(raw)
            objectValue.optInt("code", SmbErrorCode.PROTOCOL) to
                objectValue.optString("markerSha256", "")
        } catch (_: Exception) {
            null
        }
    }

    private fun removeRecoveryMarker(record: SmbRecoveryRecord) {
        try {
            native.smbRemoveRecoveryMarker(
                record.rootId,
                record.directory,
                record.token,
                record.targetIndexHex,
                record.storageIdentity
            )
        } catch (_: UnsatisfiedLinkError) {
            // JNI 缺失时保留本地记录，等待后续可信恢复。
        }
    }

    suspend fun readTextFile(rootId: Long, path: String): TextFileReadResult = withContext(Dispatchers.IO) {
        if (!SmbPathPolicy.isSafeMutationPath(path) || !TextFilePolicy.isEligiblePath(path)) {
            return@withContext TextFileReadResult(SmbErrorCode.PROTOCOL)
        }
        val stat = statWithResult(rootId, path)
        val entry = stat.entry ?: return@withContext TextFileReadResult(stat.code)
        TextFilePolicy.validateRead(path, entry.size)?.let { return@withContext TextFileReadResult(it) }
        val parentPath = path.substringBeforeLast('/', "")
        val parentStat = statWithResult(rootId, parentPath)
        val parentEntry = parentStat.entry ?: return@withContext TextFileReadResult(parentStat.code)
        if (parentEntry.wireType != SmbWireFileType.DIRECTORY ||
            !parentEntry.fileIdentity.available || parentEntry.storageIdentity.isNullOrEmpty()) {
            return@withContext TextFileReadResult(SmbErrorCode.RECOVERY_UNTRUSTED)
        }
        val raw = try {
            native.smbReadText(
                rootId,
                path,
                parentEntry.fileIdentity.indexHex,
                parentEntry.storageIdentity
            )
        } catch (_: UnsatisfiedLinkError) {
            return@withContext TextFileReadResult(SmbErrorCode.NATIVE_UNAVAILABLE)
        } ?: return@withContext TextFileReadResult(SmbErrorCode.PROTOCOL)
        val nativeResult = TextNativeWire.decodeRead(raw)
        raw.fill(0)
        if (nativeResult.code != SmbErrorCode.OK) return@withContext TextFileReadResult(nativeResult.code)
        val decoded = try { TextCodec.decode(nativeResult.bytes) } finally { nativeResult.bytes.fill(0) }
        when (decoded) {
            is `is`.xyz.mpv.text.TextDecodeResult.Success -> {
                TextFileReadResult(
                    code = SmbErrorCode.OK,
                    decoded = decoded.value,
                    fingerprint = nativeResult.fingerprint,
                    parentDirectoryIndex = parentEntry.fileIdentity,
                    parentStorageIdentity = parentEntry.storageIdentity,
                )
            }
            is `is`.xyz.mpv.text.TextDecodeResult.Failure -> TextFileReadResult(decoded.code)
        }
    }

    fun textSaveGateway(): TextSaveGateway = object : TextSaveGateway {
        override suspend fun save(
            rootId: Long,
            path: String,
            bytes: ByteArray,
            expected: TextVersion,
            forceVersion: TextVersion?,
            parentDirectoryIndex: SmbFileIdentity,
            parentStorageIdentity: String?
        ): TextSaveOutcome = mutationCoordinator.withDirectory(
            rootId,
            path.substringBeforeLast('/', "")
        ) {
            withContext(Dispatchers.IO) {
                val authorizedVersion = forceVersion ?: expected
                val parentStorage = parentStorageIdentity
                    ?: return@withContext TextSaveOutcome.Failed(SmbErrorCode.RECOVERY_UNTRUSTED)
                if (!validTextSaveAuthorization(authorizedVersion, parentDirectoryIndex, parentStorage)) {
                    return@withContext TextSaveOutcome.Failed(SmbErrorCode.RECOVERY_UNTRUSTED)
                }
                val recovery = recoveryRegistry?.let {
                    prepareTextRecovery(
                        it, rootId, path, authorizedVersion, parentDirectoryIndex, parentStorage
                    )
                }
                if (recovery != null && recovery.second == null) {
                    return@withContext TextSaveOutcome.Failed(recovery.first)
                }
                val recoveryLease = recovery?.second
                val response = try {
                    native.smbSaveText(
                        rootId,
                        path,
                        bytes,
                        TextNativeWire.encodeVersion(authorizedVersion),
                        null,
                        recoveryLease?.record?.sessionEpoch ?: 0L,
                        recoveryLease?.record?.generation ?: 0L,
                        recoveryLease?.record?.token.orEmpty(),
                        parentDirectoryIndex.indexHex,
                        parentStorage
                    )
                } catch (_: UnsatisfiedLinkError) {
                    return@withContext TextSaveOutcome.Failed(SmbErrorCode.NATIVE_UNAVAILABLE)
                }
                val nativeResult = TextNativeWire.decodeSave(response)
                val result = recoveryLease?.let { finishTextRecovery(it, nativeResult) } ?: nativeResult
                val outcome = `is`.xyz.mpv.text.TextSaveOutcomeMapper.fromNative(
                    result,
                    `is`.xyz.mpv.text.TextEncoding.UTF8,
                    false
                )
                outcome
            }
        }
    }

    private data class TextRecoveryLease(
        val record: SmbRecoveryRecord,
        val parentDirectoryIndex: String,
        val parentStorageIdentity: String,
        val mapping: SmbRecoveryMapping
    )

    private fun validTextSaveAuthorization(
        version: TextVersion,
        parentDirectoryIndex: SmbFileIdentity,
        parentStorageIdentity: String
    ): Boolean {
        val zeroSha = SmbRecoveryRecord.zeroMarkerSha256()
        if (!parentDirectoryIndex.available ||
            !parentStorageIdentity.matches(Regex("[0-9a-f]{64}")) || parentStorageIdentity == zeroSha) return false
        val fingerprint = version.fingerprint
        if (version.presence == TextPresence.ABSENT) return fingerprint == null
        return fingerprint != null && fingerprint.type == SmbWireFileType.REGULAR_FILE &&
            fingerprint.size >= 0L && fingerprint.fileIdentity.available &&
            fingerprint.storageIdentity == parentStorageIdentity &&
            fingerprint.sha256.matches(Regex("[0-9a-f]{64}")) && fingerprint.sha256 != zeroSha
    }

    private suspend fun prepareTextRecovery(
        registry: SmbRecoveryRegistry,
        rootId: Long,
        path: String,
        expected: TextVersion,
        parentDirectoryIndex: SmbFileIdentity,
        parentStorageIdentity: String
    ): Pair<Int, TextRecoveryLease?> = withContext(Dispatchers.IO) {
        val fingerprint = expected.fingerprint
        val directory = path.substringBeforeLast('/', "").trim('/').ifEmpty { "/" }
        val begin = registry.begin(
            rootId = rootId,
            storageIdentity = parentStorageIdentity,
            directory = directory,
            targetIndexHex = parentDirectoryIndex.indexHex,
            kind = SmbRecoveryKind.TEXT,
            mappingCount = 1
        )
        val record = begin.record ?: return@withContext begin.code to null
        val mapping = SmbRecoveryMapping(
            temporaryPath = textRecoverySiblingPath(path, record.token, ".tmp"),
            finalPath = path,
            backupPath = textRecoverySiblingPath(path, record.token, ".bak"),
            wireType = SmbWireFileType.REGULAR_FILE.wireValue,
            complete = false,
            size = 0L,
            mtimeTicks = 0L,
            changeTimeTicks = 0L,
            fileIdentity = "0000000000000000",
            sha256 = SmbRecoveryRecord.zeroMarkerSha256(),
            hadOriginal = expected.presence == TextPresence.PRESENT,
            originalSize = fingerprint?.size ?: 0L,
            originalMtimeTicks = fingerprint?.mtime?.let { if (it.available) it.ticksSince1601 else 0L } ?: 0L,
            originalChangeTimeTicks = fingerprint?.changeTime?.let { if (it.available) it.ticksSince1601 else 0L } ?: 0L,
            originalFileIdentity = fingerprint?.fileIdentity?.indexHex ?: "0000000000000000",
            originalSha256 = fingerprint?.sha256 ?: SmbRecoveryRecord.zeroMarkerSha256()
        )
        val markerJson = try {
            native.smbWriteRecoveryMarker(
                rootId = rootId,
                directory = directory,
                token = record.token,
                sessionEpoch = record.sessionEpoch,
                generation = record.generation,
                kind = record.kind.wireValue,
                phase = SmbRecoveryPhase.WRITING.wireValue,
                storageIdentity = record.storageIdentity,
                temporaryPaths = arrayOf(mapping.temporaryPath),
                finalPaths = arrayOf(mapping.finalPath),
                backupPaths = arrayOf(mapping.backupPath),
                typeValues = intArrayOf(mapping.wireType),
                completeFlags = intArrayOf(0),
                hadOriginalFlags = intArrayOf(if (mapping.hadOriginal) 1 else 0),
                sizes = longArrayOf(mapping.size),
                mtimeTicks = longArrayOf(mapping.mtimeTicks),
                changeTimeTicks = longArrayOf(mapping.changeTimeTicks),
                fileIdentities = arrayOf(mapping.fileIdentity),
                sha256s = arrayOf(mapping.sha256),
                originalSizes = longArrayOf(mapping.originalSize),
                originalMtimeTicks = longArrayOf(mapping.originalMtimeTicks),
                originalChangeTimeTicks = longArrayOf(mapping.originalChangeTimeTicks),
                originalFileIdentities = arrayOf(mapping.originalFileIdentity),
                originalSha256s = arrayOf(mapping.originalSha256),
                storageIdentities = arrayOf(record.storageIdentity),
                parentDirectoryIndex = parentDirectoryIndex.indexHex,
                parentStorageIdentity = parentStorageIdentity
            )
        } catch (_: UnsatisfiedLinkError) {
            null
        }
        val response = parseRecoveryMarkerResponse(markerJson)
        if (response == null || response.first != SmbErrorCode.OK ||
            !response.second.matches(Regex("[0-9a-f]{64}"))) {
            registry.remove(record.token)
            return@withContext (response?.first ?: SmbErrorCode.NATIVE_UNAVAILABLE) to null
        }
        val local = registry.prepareMarker(record, listOf(mapping), SmbRecoveryPhase.WRITING)
        if (local == null || local.markerSha256 != response.second) {
            removeRecoveryMarker(record)
            registry.remove(record.token)
            return@withContext SmbErrorCode.RECOVERY_UNTRUSTED to null
        }
        val authorized = registry.authorize(
            record.token, response.second, SmbRecoveryPhase.WRITING, record.generation
        )
        if (authorized != SmbErrorCode.OK) {
            removeRecoveryMarker(record)
            registry.remove(record.token)
            return@withContext authorized to null
        }
        SmbErrorCode.OK to TextRecoveryLease(
            record, parentDirectoryIndex.indexHex, parentStorageIdentity, mapping
        )
    }

    private suspend fun finishTextRecovery(
        lease: TextRecoveryLease,
        result: TextNativeSaveResult
    ): TextNativeSaveResult = withContext(Dispatchers.IO) {
        val registry = recoveryRegistry
        if (result.code != SmbErrorCode.OK || !result.committed || result.residualPaths.isNotEmpty()) {
            return@withContext result
        }
        val code = try {
            native.smbRemoveRecoveryMarker(
                lease.record.rootId,
                lease.record.directory,
                lease.record.token,
                lease.parentDirectoryIndex,
                lease.parentStorageIdentity
            )
        } catch (_: UnsatisfiedLinkError) {
            SmbErrorCode.NATIVE_UNAVAILABLE
        }
        if (code != SmbErrorCode.OK && code != SmbErrorCode.NOT_FOUND) {
            return@withContext result.copy(code = code)
        }
        val localCode = registry?.remove(lease.record.token) ?: SmbErrorCode.RECOVERY_UNTRUSTED
        if (localCode == SmbErrorCode.OK || localCode == SmbErrorCode.NOT_FOUND) result
        else result.copy(code = localCode)
    }

    /** 在同一配置 Gate 内捕获根和全部父路径，文件目标沿用用户固定的版本。 */
    override suspend fun captureArchiveTargetScope(
        rootId: Long,
        destinationDirectory: String,
        plans: List<ArchiveEntryPlan>,
        targets: List<ArchiveTargetSnapshot>
    ): ArchiveContractResult<ArchiveTargetScope> {
        val activePlans = plans.filter { it.conflictMode != ArchiveConflictMode.SKIP }
        if (!SmbPathPolicy.isSafePath(destinationDirectory) || activePlans.any {
                !SmbPathPolicy.isSafeMutationPath(it.outputPath) ||
                    !isWithinDirectory(destinationDirectory, it.outputPath)
            }) {
            return ArchiveContractResult.Failure(ArchiveErrorCode.INVALID_PATH)
        }
        val parentPaths = linkedSetOf<String>()
        fun addDirectoryPrefixes(path: String) {
            var slash = path.indexOf('/', if (path.startsWith('/')) 1 else 0)
            while (slash >= 0) {
                parentPaths += path.substring(0, slash)
                slash = path.indexOf('/', slash + 1)
            }
            if (path.isNotEmpty() && path != "/") parentPaths += path
        }
        addDirectoryPrefixes(destinationDirectory)
        for (plan in activePlans) {
            addDirectoryPrefixes(if (plan.isDirectory) plan.outputPath else plan.outputPath.substringBeforeLast('/', ""))
        }
        return withContext(Dispatchers.IO) {
            SmbConfigRuntimeGate.withExclusive {
                val inject = ensureNativeRootLocked(rootId)
                if (inject != SmbErrorCode.OK) {
                    return@withExclusive ArchiveContractResult.Failure(mapArchiveError(inject))
                }
                val root = when (val result = captureArchiveDirectoryLocked(rootId, "/")) {
                    is ArchiveContractResult.Success -> result.value
                    is ArchiveContractResult.Failure -> return@withExclusive result
                }
                if (root.presence != ArchivePathPresence.PRESENT) {
                    return@withExclusive ArchiveContractResult.Failure(ArchiveErrorCode.NOT_FOUND)
                }
                val parents = ArrayList<ArchivePathSnapshot>(parentPaths.size)
                for (path in parentPaths) {
                    when (val result = captureArchiveDirectoryLocked(rootId, path)) {
                        is ArchiveContractResult.Success -> parents += result.value
                        is ArchiveContractResult.Failure -> return@withExclusive result
                    }
                }
                try {
                    ArchiveContractResult.Success(ArchiveTargetScope(rootId, destinationDirectory, root, parents, targets))
                } catch (_: IllegalArgumentException) {
                    ArchiveContractResult.Failure(ArchiveErrorCode.INVALID_REQUEST)
                }
            }
        }
    }

    // 调用方持有配置 Gate；只接纳同次完整响应，绝不从全局 last-error 推导缺失。
    private suspend fun captureArchiveDirectoryLocked(
        rootId: Long,
        path: String
    ): ArchiveContractResult<ArchivePathSnapshot> {
        currentCoroutineContext().ensureActive()
        val json = try {
            native.smbStat(rootId, path)
        } catch (_: UnsatisfiedLinkError) {
            return ArchiveContractResult.Failure(ArchiveErrorCode.NATIVE_UNAVAILABLE)
        }
        currentCoroutineContext().ensureActive()
        if (json == null || '\u0000' in json) return ArchiveContractResult.Failure(ArchiveErrorCode.INVALID_REQUEST)
        return try {
            val tokener = JSONTokener(json)
            val obj = tokener.nextValue() as? JSONObject
                ?: return ArchiveContractResult.Failure(ArchiveErrorCode.INVALID_REQUEST)
            require(tokener.nextClean() == '\u0000')
            if (obj.has("errorCode")) {
                val rawCode = obj.opt("errorCode")
                val code = when (rawCode) {
                    is Int -> rawCode
                    is Long -> rawCode.takeIf { it in Int.MIN_VALUE..Int.MAX_VALUE }?.toInt()
                    else -> null
                }
                require(code != null)
                val normalized = normalizeErrorCode(code)
                return if (normalized == SmbErrorCode.NOT_FOUND) {
                    ArchiveContractResult.Success(ArchivePathSnapshot(path, ArchivePathPresence.ABSENT, null))
                } else {
                    ArchiveContractResult.Failure(mapArchiveError(normalized))
                }
            }
            val type = obj.opt("type")
            require(type is Int && type == SmbWireFileType.DIRECTORY.wireValue)
            require(obj.opt("fileIdentity") is String && obj.opt("storageIdentity") is String)
            val name = obj.opt("name") as? String
                ?: return ArchiveContractResult.Failure(ArchiveErrorCode.INVALID_REQUEST)
            val rootEmptyName = path == "/" && name.isEmpty()
            val entryObject = if (rootEmptyName) JSONObject(obj.toString()).put("name", "根目录") else obj
            val parsed = parseEntry(entryObject)
            val entry = if (rootEmptyName) parsed.copy(name = name) else parsed
            ArchiveContractResult.Success(ArchivePathSnapshot(path, ArchivePathPresence.PRESENT, entry))
        } catch (_: JSONException) {
            ArchiveContractResult.Failure(ArchiveErrorCode.INVALID_REQUEST)
        } catch (_: IllegalArgumentException) {
            ArchiveContractResult.Failure(ArchiveErrorCode.INVALID_REQUEST)
        }
    }

    /** 单次批量解压入口；冻结完整身份，数组只在 Default Native 边界展开。 */
    override suspend fun extractArchive(
        inspection: ArchiveInspection,
        plans: List<ArchiveEntryPlan>,
        scope: ArchiveTargetScope,
        password: CharArray?,
        token: Long
    ): ArchiveOperationResult {
        val frozen = try {
            ArchiveExecutionPayload(inspection, plans, scope, null)
        } catch (_: IllegalArgumentException) {
            return ArchiveOperationResult(SmbErrorCode.PROTOCOL)
        }
        val rootId = frozen.targetScope.rootId
        val archivePath = frozen.inspection.canonicalArchivePath
        val dstDirectory = frozen.targetScope.destinationDirectory
        val operationId = token.toString(16)
        Log.i(
            ARCHIVE_EXTRACT_TAG,
            "event=archive_extract_start op=$operationId rootId=$rootId " +
                "sourceChars=${archivePath.length} destinationChars=${dstDirectory.length} " +
                "entryCount=${frozen.plans.size} passwordPresent=${password?.isNotEmpty() == true}"
        )
        if (!SmbPathPolicy.isSafeMutationPath(archivePath) ||
            !SmbPathPolicy.isSafePath(dstDirectory)
        ) {
            Log.e(
                ARCHIVE_EXTRACT_TAG,
                "event=archive_extract_complete op=$operationId code=${SmbErrorCode.PROTOCOL} " +
                    "stage=client_validation"
            )
            return ArchiveOperationResult(SmbErrorCode.PROTOCOL)
        }
        return withContext(Dispatchers.IO) {
            val root = smbRootDao.getById(rootId)
                ?: return@withContext ArchiveOperationResult(SmbErrorCode.NOT_FOUND).also {
                    Log.e(
                        ARCHIVE_EXTRACT_TAG,
                        "event=archive_extract_complete op=$operationId code=${SmbErrorCode.NOT_FOUND} " +
                            "stage=root_lookup"
                    )
                }
            SmbConfigRuntimeGate.withExclusive {
                val inject = if (SmbPathPolicy.isSafePath(root.subpath)) {
                    ensureNativeRootLocked(rootId)
                } else {
                    SmbErrorCode.PROTOCOL
                }
                if (inject != SmbErrorCode.OK) {
                    return@withExclusive ArchiveOperationResult(inject).also {
                        Log.e(
                            ARCHIVE_EXTRACT_TAG,
                            "event=archive_extract_complete op=$operationId code=$inject stage=ensure_root"
                        )
                    }
                }
                currentCoroutineContext().ensureActive()
                val passwordCopy = password?.copyOf()
                try {
                    val json = try {
                        native.smbExtractArchive(
                            frozen.inspection,
                            frozen.plans,
                            frozen.targetScope,
                            passwordCopy,
                            token
                        )
                    } catch (_: UnsatisfiedLinkError) {
                        return@withExclusive ArchiveOperationResult(SmbErrorCode.NATIVE_UNAVAILABLE).also {
                            Log.e(
                                ARCHIVE_EXTRACT_TAG,
                                "event=archive_extract_complete op=$operationId " +
                                    "code=${SmbErrorCode.NATIVE_UNAVAILABLE} stage=native_call"
                            )
                        }
                    }
                    Log.i(
                        ARCHIVE_EXTRACT_TAG,
                        "event=archive_extract_native_return op=$operationId jsonChars=${json?.length ?: -1}"
                    )
                    parseArchiveOperationResult(json).also { result ->
                        val level = if (result.code == SmbErrorCode.OK) Log.INFO else Log.ERROR
                        Log.println(
                            level,
                            ARCHIVE_EXTRACT_TAG,
                            "event=archive_extract_complete op=$operationId code=${result.code} " +
                                "committedItems=${result.committedItems} " +
                                "committedBytes=${result.committedBytes} " +
                                "residualCount=${result.residualPaths.size} stage=native_result"
                        )
                    }
                } finally {
                    passwordCopy?.fill('\u0000')
                }
            }
        }
    }

    override fun cancelArchive(token: Long) {
        try {
            native.smbCancelArchive(token)
        } catch (_: UnsatisfiedLinkError) {
            // JNI 未编入时没有正在执行的归档任务。
        }
    }

    /** 压缩与解压共用 Native 取消通道，但令牌仍由各自任务独立分配。 */
    override fun cancelCompression(token: Long) {
        try {
            native.smbCancelArchive(token)
        } catch (_: UnsatisfiedLinkError) {
            // JNI 未编入时没有正在执行的压缩任务。
        }
    }

    override fun getArchiveProgress(): Long = try {
        native.smbGetArchiveProgress()
    } catch (_: UnsatisfiedLinkError) { 0L }

    override fun getArchiveTotal(): Long = try {
        native.smbGetArchiveTotal()
    } catch (_: UnsatisfiedLinkError) { 0L }

    private fun isWithinDirectory(directory: String, path: String): Boolean {
        if (!SmbPathPolicy.isSafeMutationPath(path)) return false
        val base = directory.trim('/').let { if (it.isEmpty()) "" else "/$it" }
        val candidate = path.trim('/').let { if (it.isEmpty()) "" else "/$it" }
        return base.isEmpty() || candidate == base || candidate.startsWith("$base/")
    }

    private fun parseArchiveOperationResult(json: String?): ArchiveOperationResult {
        if (json == null) return ArchiveOperationResult(SmbErrorCode.PROTOCOL)
        return try {
            val obj = JSONObject(json)
            if (obj.has("errorCode")) {
                ArchiveOperationResult(obj.optInt("errorCode", SmbErrorCode.UNKNOWN))
            } else {
                val code = obj.getInt("code")
                val items = obj.optInt("committedItems", 0)
                val bytes = obj.optLong("committedBytes", 0L)
                val residual = obj.optJSONArray("residualPaths")?.let { array ->
                    List(array.length()) { index -> array.getString(index) }
                } ?: emptyList()
                if (items < 0 || bytes < 0L) ArchiveOperationResult(SmbErrorCode.PROTOCOL)
                else ArchiveOperationResult(code, items, bytes, residual)
            }
        } catch (_: Exception) {
            ArchiveOperationResult(SmbErrorCode.PROTOCOL)
        }
    }

    private fun parseArchiveError(json: String): ArchiveErrorCode? {
        return try {
            val obj = JSONObject(json)
            if (!obj.has("errorCode")) null
            else mapArchiveError(obj.optInt("errorCode", SmbErrorCode.UNKNOWN))
        } catch (_: Exception) {
            null
        }
    }

    private fun mapArchiveError(code: Int): ArchiveErrorCode = when (code) {
        100 -> ArchiveErrorCode.PASSWORD_REQUIRED
        101 -> ArchiveErrorCode.WRONG_PASSWORD
        102 -> ArchiveErrorCode.MISSING_VOLUME
        103 -> ArchiveErrorCode.UNSUPPORTED_FORMAT
        104 -> ArchiveErrorCode.BACKEND_UNAVAILABLE
        105 -> ArchiveErrorCode.INVALID_VOLUME_NAME
        106 -> ArchiveErrorCode.INVALID_REQUEST
        107 -> ArchiveErrorCode.CRC_FAILED
        SmbErrorCode.NOT_FOUND -> ArchiveErrorCode.NOT_FOUND
        SmbErrorCode.AUTH_FAILED -> ArchiveErrorCode.WRONG_PASSWORD
        SmbErrorCode.PERMISSION_DENIED -> ArchiveErrorCode.PERMISSION_DENIED
        SmbErrorCode.TIMEOUT -> ArchiveErrorCode.TIMEOUT
        SmbErrorCode.NETWORK -> ArchiveErrorCode.NETWORK
        SmbErrorCode.CANCELED -> ArchiveErrorCode.CANCELED
        SmbErrorCode.NATIVE_UNAVAILABLE -> ArchiveErrorCode.NATIVE_UNAVAILABLE
        else -> ArchiveErrorCode.UNKNOWN
    }

    // V1.5 B7 目录防护（H-2）：检查目录内是否包含正在播放的文件
    // 通过 URI 前缀比对：活跃播放 URI 以 "nassmb://smb/r<rootId>/<dirPath>/" 开头即命中
    // 非挂起函数：仅读 native 全局量，无网络 IO
    override fun isFileInDirPlayed(rootId: Long, dirPath: String): Boolean {
        val normalizedDir = dirPath.trim('/')
        val policyPath = if (normalizedDir.isEmpty()) "/" else "/$normalizedDir"
        if (!SmbPathPolicy.isSafePath(policyPath)) return false
        val activePath = native.smbGetActivePlayPath() ?: return false
        val prefix = SmbUriBuilder.build(rootId, normalizedDir)
        val prefixWithSlash = if (prefix.endsWith("/")) prefix else "$prefix/"
        // 前缀必须含 / 分隔，避免 r1/Movies2 误命中 r1/Movies
        return activePath.startsWith(prefixWithSlash) || activePath == prefix
    }

    // 确保 Native 映射表已包含该 rootId（解密密码后注入）；缺 JNI 时返回错误码而非崩溃
    private suspend fun ensureNativeRoot(root: SmbRootEntity): Int {
        if (!SmbPathPolicy.isSafePath(root.subpath)) {
            return SmbErrorCode.PROTOCOL
        }
        return SmbConfigRuntimeGate.withExclusive {
            ensureNativeRootLocked(root.id)
        }
    }

    // 普通调用方沿用原有准备与登记顺序。调用期间须持有配置 Gate。
    private suspend fun ensureNativeRootLocked(rootId: Long): Int = mapMissingRootJni {
        registerNativeRoot(loadNativeRootLocked(rootId))
    }

    private sealed interface NativeRootPreparation {
        class Ready(val root: SmbRootEntity, val password: String) : NativeRootPreparation
        class Rejected(val code: Int) : NativeRootPreparation
    }

    // 从同一份配置读取解析参数，不改变 Native 根映射。
    private suspend fun loadNativeRootLocked(rootId: Long): NativeRootPreparation {
        val root = smbRootDao.getById(rootId)
            ?: return NativeRootPreparation.Rejected(SmbErrorCode.NOT_FOUND)
        if (!SmbPathPolicy.isSafePath(root.subpath)) {
            return NativeRootPreparation.Rejected(SmbErrorCode.PROTOCOL)
        }
        val password = try {
            encryptor.decrypt(root.encryptedPass)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Keystore 不可用时从会话内存储取明文凭证
            SmbSessionStore.get(root.host) ?: return NativeRootPreparation.Rejected(SmbErrorCode.AUTH_FAILED)
        }
        return NativeRootPreparation.Ready(root, password)
    }

    private fun registerNativeRoot(prepared: NativeRootPreparation): Int = when (prepared) {
        is NativeRootPreparation.Rejected -> prepared.code
        is NativeRootPreparation.Ready -> {
            val root = prepared.root
            native.smbAddRoot(root.id, root.host, root.port, root.user, prepared.password, root.share, root.subpath)
        }
    }

    private inline fun mapMissingRootJni(action: () -> Int): Int = try {
        action()
    } catch (e: UnsatisfiedLinkError) {
        android.util.Log.w("SmbRepository", "smbAddRoot JNI missing in this APK")
        SmbErrorCode.NATIVE_UNAVAILABLE
    }

    // V1.5 B7 文件防护：检查文件是否正在播放（URI 全等比对），供 FileOperationManager MOVE 时调用
    override fun isFileInUse(rootId: Long, path: String): Boolean {
        if (!SmbPathPolicy.isSafePath(path)) return false
        val activePath = native.smbGetActivePlayPath() ?: return false
        // 构建被删文件的 URI 用于比对
        val targetUri = SmbUriBuilder.build(rootId, path.trimStart('/'))
        return activePath == targetUri
    }

    // 解析 Native 返回的 JSON 数组为 SmbEntry 列表
    private fun parseEntryArray(json: String): List<SmbEntry> {
        val arr = JSONArray(json)
        val result = ArrayList<SmbEntry>(arr.length())
        for (i in 0 until arr.length()) {
            result.add(parseEntry(arr.getJSONObject(i)))
        }
        return result
    }

    // 解析单个 JSON 对象为 SmbEntry
    private fun parseEntry(obj: JSONObject, rootStat: Boolean = false): SmbEntry {
        val name = obj.getString("name")
        val rawType = obj.opt("type")
        // 配置根 stat 的真实空名目录保留原名，其他入口仍严格校验名称。
        val rootEmptyName = rootStat && obj.opt("name") is String && name.isEmpty() &&
            rawType is Int && rawType == SmbWireFileType.DIRECTORY.wireValue
        if (!rootEmptyName && !SmbPathPolicy.isValidName(name)) throw IllegalArgumentException("文件名无效")
        val wireType = if (obj.has("type")) {
            SmbWireFileType.fromWire(obj.getInt("type"))
                ?: throw IllegalArgumentException("未知文件类型")
        } else if (obj.optInt("isDirectory", 0) != 0) {
            SmbWireFileType.DIRECTORY
        } else {
            // 兼容旧 Native 返回；新协议必须带 type。
            SmbWireFileType.REGULAR_FILE
        }
        val fileIdentity = if (obj.has("fileIdentity") && !obj.isNull("fileIdentity")) {
            SmbFileIdentity.fromWire(obj.getString("fileIdentity"))
        } else {
            SmbFileIdentity.unavailable()
        }
        val size = obj.optLong("size", 0L)
        if (size < 0L) throw IllegalArgumentException("负文件大小")
        val storageIdentity = if (obj.has("storageIdentity") && !obj.isNull("storageIdentity")) {
            obj.getString("storageIdentity").also {
                if (!it.matches(Regex("[0-9a-f]{64}"))) {
                    throw IllegalArgumentException("存储身份格式无效")
                }
            }
        } else {
            null
        }
        val mtimeTicksAvailable = obj.optBoolean("mtimeTicksAvailable", false)
        val changeTimeTicksAvailable = obj.optBoolean("changeTimeTicksAvailable", false)
        return SmbEntry(
            name = name,
            isDirectory = wireType == SmbWireFileType.DIRECTORY,
            size = size,
            mtime = obj.optLong("mtime", 0L),
            wireType = wireType,
            mtimeTicks = SmbTimestamp(
                available = mtimeTicksAvailable,
                ticksSince1601 = obj.optLong("mtimeTicks", 0L)
            ),
            changeTimeTicks = SmbTimestamp(
                available = changeTimeTicksAvailable,
                ticksSince1601 = obj.optLong("changeTimeTicks", 0L)
            ),
            fileIdentity = fileIdentity,
            storageIdentity = storageIdentity
        )
    }

    // 从 Native 错误消息解析错误码（格式: "CODE:消息"）
    private fun parseErrorCode(msg: String?): Int {
        if (msg == null) return SmbErrorCode.UNKNOWN
        val code = msg.substringBefore(':', "").trim().toIntOrNull()
        return normalizeErrorCode(code)
    }

    // Native list/stat 在同一次 JNI 调用内返回的错误对象，避免二次读取全局 last-error 串码。
    private fun parseJsonErrorCode(json: String): Int? {
        if (!json.trimStart().startsWith("{")) return null
        val parsed = try {
            val obj = JSONObject(json)
            if (!obj.has("errorCode")) null
            else normalizeErrorCode(obj.optInt("errorCode", Int.MIN_VALUE))
        } catch (_: Exception) {
            null
        }
        if (parsed != null) return parsed
        val match = Regex("""(?:^|[,{]\s*)"errorCode"\s*:\s*(-?\d+)""").find(json)
        return match?.groupValues?.getOrNull(1)?.toIntOrNull()?.let(::normalizeErrorCode)
    }

    private fun normalizeErrorCode(code: Int?): Int = when (code) {
        SmbErrorCode.OK,
        SmbErrorCode.AUTH_FAILED,
        SmbErrorCode.PERMISSION_DENIED,
        SmbErrorCode.NOT_FOUND,
        SmbErrorCode.ALREADY_EXISTS,
        SmbErrorCode.NOT_EMPTY,
        SmbErrorCode.TIMEOUT,
        SmbErrorCode.NETWORK,
        SmbErrorCode.PROTOCOL,
        SmbErrorCode.TRASH_VERIFY_FAILED,
        SmbErrorCode.FILE_IN_USE,
        SmbErrorCode.NATIVE_UNAVAILABLE,
        SmbErrorCode.CANCELED,
        SmbErrorCode.NO_SPACE,
        SmbErrorCode.TOO_LARGE,
        SmbErrorCode.REMOTE_CHANGED,
        SmbErrorCode.UNSUPPORTED_TYPE,
        SmbErrorCode.UNSUPPORTED_ENCODING,
        SmbErrorCode.BINARY_CONTENT,
        SmbErrorCode.TOO_MANY_VOLUMES,
        SmbErrorCode.RECOVERY_UNTRUSTED,
        SmbErrorCode.UNKNOWN -> code
        else -> SmbErrorCode.UNKNOWN
    }

    sealed class ListResult {
        data class Success(val entries: List<SmbEntry>) : ListResult()
        data class Error(val code: Int) : ListResult()
    }
}
