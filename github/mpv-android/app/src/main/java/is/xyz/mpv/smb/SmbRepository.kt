package `is`.xyz.mpv.smb

import `is`.xyz.mpv.data.Encryptor
import `is`.xyz.mpv.data.SmbSessionStore
import `is`.xyz.mpv.data.dao.SmbRootDao
import `is`.xyz.mpv.data.entity.SmbRootEntity
import `is`.xyz.mpv.fileoperation.FileCopyResult
import `is`.xyz.mpv.fileoperation.FileOperationRepo
import `is`.xyz.mpv.fileoperation.FileStatResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

// SMB 仓库层：调用 SmbNative 获取目录/属性/文件操作，返回 DTO 或错误码
// 线程安全：所有 Native 调用在工作线程（Dispatchers.IO）
// 注：依赖 SmbRootDao 接口，生产用 Room 实现（Room compiler 恢复后）或 ManualSmbRootDao
class SmbRepository(
    private val smbRootDao: SmbRootDao,
    private val encryptor: Encryptor,
    private val native: SmbNative = SmbNative.Default
) : FileOperationRepo {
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
                parseEntry(JSONObject(json))
            } catch (_: Exception) {
                return@withContext FileStatResult(null, SmbErrorCode.PROTOCOL)
            }
            FileStatResult(entry, SmbErrorCode.OK)
        }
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

    // 移动到回收站（B7: 文件正在播放时返回 FILE_IN_USE）
    suspend fun moveToTrash(rootId: Long, path: String, trashRelPath: String): Int {
        if (!SmbPathPolicy.isSafeMutationPath(path) ||
            !SmbPathPolicy.isSafeMutationPath(trashRelPath)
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
            native.smbMoveToTrash(rootId, path, trashRelPath)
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
    suspend fun purgeFromTrash(rootId: Long, trashPath: String): Int {
        if (!SmbPathPolicy.isSafeMutationPath(trashPath)) return SmbErrorCode.PROTOCOL
        return withContext(Dispatchers.IO) {
            val root = smbRootDao.getById(rootId) ?: return@withContext SmbErrorCode.NOT_FOUND
            when (val inject = ensureNativeRoot(root)) {
                SmbErrorCode.OK -> Unit
                else -> return@withContext inject
            }
            native.smbPurgeFromTrash(rootId, trashPath)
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

    // V1.5 B7 目录防护（H-2）：检查目录内是否包含正在播放的文件
    // 通过 URI 前缀比对：活跃播放 URI 以 "nassmb://smb/r<rootId>/<dirPath>/" 开头即命中
    // 非挂起函数：仅读 native 全局量，无网络 IO
    override fun isFileInDirPlayed(rootId: Long, dirPath: String): Boolean {
        if (!SmbPathPolicy.isSafePath(dirPath)) return false
        val activePath = native.smbGetActivePlayPath() ?: return false
        val normalizedDir = dirPath.trim('/')
        val prefix = SmbUriBuilder.build(rootId, normalizedDir)
        val prefixWithSlash = if (prefix.endsWith("/")) prefix else "$prefix/"
        // 前缀必须含 / 分隔，避免 r1/Movies2 误命中 r1/Movies
        return activePath.startsWith(prefixWithSlash) || activePath == prefix
    }

    // 确保 Native 映射表已包含该 rootId（解密密码后注入）；缺 JNI 时返回错误码而非崩溃
    private fun ensureNativeRoot(root: SmbRootEntity): Int {
        if (!SmbPathPolicy.isSafePath(root.subpath)) {
            return SmbErrorCode.PROTOCOL
        }
        val pass = try {
            encryptor.decrypt(root.encryptedPass)
        } catch (e: Exception) {
            // Keystore 不可用时从会话内存储取明文凭证
            SmbSessionStore.get(root.host) ?: return SmbErrorCode.AUTH_FAILED
        }
        return try {
            native.smbAddRoot(root.id, root.host, root.port, root.user, pass, root.share, root.subpath)
        } catch (e: UnsatisfiedLinkError) {
            android.util.Log.w("SmbRepository", "smbAddRoot JNI missing in this APK")
            SmbErrorCode.NATIVE_UNAVAILABLE
        }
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
    private fun parseEntry(obj: JSONObject): SmbEntry {
        return SmbEntry(
            name = obj.getString("name"),
            isDirectory = obj.optInt("isDirectory", 0) != 0,
            size = obj.optLong("size", 0L),
            mtime = obj.optLong("mtime", 0L)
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
        SmbErrorCode.UNKNOWN -> code
        else -> SmbErrorCode.UNKNOWN
    }

    sealed class ListResult {
        data class Success(val entries: List<SmbEntry>) : ListResult()
        data class Error(val code: Int) : ListResult()
    }
}
