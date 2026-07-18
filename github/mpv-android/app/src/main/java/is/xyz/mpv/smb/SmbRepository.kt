package `is`.xyz.mpv.smb

import `is`.xyz.mpv.data.Encryptor
import `is`.xyz.mpv.data.SmbSessionStore
import `is`.xyz.mpv.data.dao.SmbRootDao
import `is`.xyz.mpv.data.entity.SmbRootEntity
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
) {
    // 列目录，成功返回条目列表，失败返回错误码
    suspend fun listDir(rootId: Long, path: String): ListResult {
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
            val entries = parseEntryArray(json)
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
    suspend fun stat(rootId: Long, path: String): SmbEntry? {
        return withContext(Dispatchers.IO) {
            val root = smbRootDao.getById(rootId) ?: return@withContext null
            when (val inject = ensureNativeRoot(root)) {
                SmbErrorCode.OK -> Unit
                else -> return@withContext null
            }
            val json = try {
                native.smbStat(rootId, path)
            } catch (_: UnsatisfiedLinkError) {
                return@withContext null
            } ?: return@withContext null
            parseEntry(JSONObject(json))
        }
    }

    // 删除文件或目录（B7: 文件正在播放时返回 FILE_IN_USE）
    suspend fun delete(rootId: Long, path: String, isDir: Boolean): Int {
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
    suspend fun rename(rootId: Long, oldPath: String, newPath: String): Int {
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
    suspend fun mkdir(rootId: Long, path: String): Int {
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
        return withContext(Dispatchers.IO) {
            val root = smbRootDao.getById(rootId) ?: return@withContext SmbErrorCode.NOT_FOUND
            when (val inject = ensureNativeRoot(root)) {
                SmbErrorCode.OK -> Unit
                else -> return@withContext inject
            }
            native.smbVerifyTrash(rootId, trashRelPath)
        }
    }

    // 确保 Native 映射表已包含该 rootId（解密密码后注入）；缺 JNI 时返回错误码而非崩溃
    private fun ensureNativeRoot(root: SmbRootEntity): Int {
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

    // B7 防护：检查文件是否正在播放（URI 比对）
    private fun isFileInUse(rootId: Long, path: String): Boolean {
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
        return code ?: SmbErrorCode.UNKNOWN
    }

    sealed class ListResult {
        data class Success(val entries: List<SmbEntry>) : ListResult()
        data class Error(val code: Int) : ListResult()
    }
}
