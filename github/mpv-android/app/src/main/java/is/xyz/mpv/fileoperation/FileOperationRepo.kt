package `is`.xyz.mpv.fileoperation

import `is`.xyz.mpv.smb.SmbEntry
import `is`.xyz.mpv.smb.SmbErrorCode
import `is`.xyz.mpv.smb.SmbRepository
import `is`.xyz.mpv.archive.ArchiveOperationResult
import `is`.xyz.mpv.archive.ArchiveContractResult
import `is`.xyz.mpv.archive.ArchiveInspection
import `is`.xyz.mpv.archive.ArchiveEntryPlan
import `is`.xyz.mpv.archive.ArchiveTargetSnapshot
import `is`.xyz.mpv.archive.ArchiveTargetScope
import `is`.xyz.mpv.archive.ArchiveCompressionPayload
import `is`.xyz.mpv.archive.ArchiveCompressionResult

/** Native 单次复制结果；残留路径由 Native 按根 subpath 后的真实路径直接返回。 */
data class FileCopyResult(
    val code: Int,
    val committed: Boolean = false,
    val residualPaths: List<String> = emptyList()
) {
    companion object {
        private const val CODE_PREFIX = "{\"code\":"
        private const val COMMITTED_PREFIX = ",\"committed\":"
        private const val RESIDUAL_PREFIX = ",\"residualPaths\":["
        private const val RESULT_SUFFIX = "]}"

        fun parseNative(value: String?): FileCopyResult? {
            if (value == null) return null
            if (!value.startsWith(CODE_PREFIX) || !value.endsWith(RESULT_SUFFIX)) return null
            val committedIndex = value.indexOf(COMMITTED_PREFIX, CODE_PREFIX.length)
            if (committedIndex < 0) return null
            val code = value.substring(CODE_PREFIX.length, committedIndex).toIntOrNull() ?: return null
            val residualIndex = value.indexOf(RESIDUAL_PREFIX, committedIndex + COMMITTED_PREFIX.length)
            if (residualIndex < 0) return null
            val committed = when (value.substring(
                committedIndex + COMMITTED_PREFIX.length,
                residualIndex
            )) {
                "true" -> true
                "false" -> false
                else -> return null
            }
            val residualPaths = parseJsonStringArray(
                value.substring(residualIndex + RESIDUAL_PREFIX.length, value.length - RESULT_SUFFIX.length)
            )
                ?: return null
            return FileCopyResult(code, committed, residualPaths)
        }

        private fun parseJsonStringArray(value: String): List<String>? {
            if (value.isEmpty()) return emptyList()
            val result = mutableListOf<String>()
            var index = 0
            while (index < value.length) {
                if (value[index] != '"') return null
                index += 1
                val item = StringBuilder()
                var closed = false
                while (index < value.length) {
                    val char = value[index++]
                    if (char == '"') {
                        closed = true
                        break
                    }
                    if (char != '\\') {
                        item.append(char)
                        continue
                    }
                    if (index >= value.length) return null
                    when (val escaped = value[index++]) {
                        '"', '\\', '/' -> item.append(escaped)
                        'n' -> item.append('\n')
                        'r' -> item.append('\r')
                        't' -> item.append('\t')
                        'b' -> item.append('\b')
                        'f' -> item.append('\u000C')
                        'u' -> {
                            if (index + 4 > value.length) return null
                            val decoded = value.substring(index, index + 4)
                                .toIntOrNull(16)
                                ?: return null
                            item.append(decoded.toChar())
                            index += 4
                        }
                        else -> return null
                    }
                }
                if (!closed) return null
                result.add(item.toString())
                if (index == value.length) break
                if (value[index] != ',') return null
                index += 1
                if (index == value.length) return null
            }
            return result
        }
    }
}

/** 单项属性查询结果；entry 为空时保留 Native 的明确错误码。 */
data class FileStatResult(
    val entry: SmbEntry?,
    val code: Int
)

/**
 * 文件操作仓库抽象（供 [FileOperationManager] 依赖，便于单测注入 fake）。
 *
 * 生产实现：[SmbRepository]。
 * 所有 IO 方法为 suspend；B7 防护方法为同步（仅读 native 全局量）。
 */
interface FileOperationRepo {
    /** 列目录，返回成功条目列表或错误码 */
    suspend fun listDir(rootId: Long, path: String): SmbRepository.ListResult

    /** 查询单个条目属性，不存在返回 null */
    suspend fun stat(rootId: Long, path: String): SmbEntry?

    /** 查询单个条目属性，并保留不存在以外的失败原因。 */
    suspend fun statWithResult(rootId: Long, path: String): FileStatResult {
        val entry = stat(rootId, path)
        return FileStatResult(
            entry = entry,
            code = if (entry == null) SmbErrorCode.NOT_FOUND else SmbErrorCode.OK
        )
    }

    /** 新建文件夹，返回 SmbErrorCode */
    suspend fun mkdir(rootId: Long, path: String): Int

    /** 重命名，返回 SmbErrorCode */
    suspend fun rename(rootId: Long, oldPath: String, newPath: String): Int

    /** 删除文件或目录（isDir=true 走 rmdir，false 走 unlink；含 B7 文件防护），返回 SmbErrorCode */
    suspend fun delete(rootId: Long, path: String, isDir: Boolean): Int

    /**
     * 复制文件（同根或跨根），返回一次性 [FileCopyResult]。
     *
     * @param overwrite true=备份旧目标后原子替换；false=不覆盖（竞态 EEXIST 返回 ALREADY_EXISTS=4）
     * @param copyToken 本次复制的唯一令牌；取消请求须携带同一令牌，覆盖 JNI 启动前窗口。
     */
    suspend fun copyFile(
        srcRootId: Long,
        srcPath: String,
        dstRootId: Long,
        dstPath: String,
        overwrite: Boolean,
        copyToken: Long
    ): FileCopyResult

    /** 取消指定复制；传输态会立即中断，提交态保持原子事务完成。 */
    fun cancelCopy(copyToken: Long) {}

    /** 当前拷贝已传输字节（同步，读 native 全局量；H-3 速度/ETA 轮询用，默认 0） */
    fun getCopyProgress(): Long = 0L

    /** 当前拷贝总字节（同步，读 native 全局量；默认 0） */
    fun getCopyTotal(): Long = 0L

    /** V1.8 归档预检/批量解压；旧 FakeRepo 默认返回稳定的未实现码。 */
    suspend fun inspectArchive(
        rootId: Long,
        archivePath: String,
        volumePaths: List<String>,
        password: CharArray?,
        token: Long
    ): ArchiveContractResult<ArchiveInspection>? = null

    /** 捕获解压根和父目录身份，保留调用方固定的目标授权。 */
    suspend fun captureArchiveTargetScope(
        rootId: Long,
        destinationDirectory: String,
        plans: List<ArchiveEntryPlan>,
        targets: List<ArchiveTargetSnapshot>
    ): ArchiveContractResult<ArchiveTargetScope>

    suspend fun extractArchive(
        inspection: ArchiveInspection,
        plans: List<ArchiveEntryPlan>,
        scope: ArchiveTargetScope,
        password: CharArray?,
        token: Long
    ): ArchiveOperationResult = ArchiveOperationResult(SmbErrorCode.NATIVE_UNAVAILABLE)

    fun cancelArchive(token: Long) {}
    fun getArchiveProgress(): Long = 0L
    fun getArchiveTotal(): Long = 0L

    /** V1.9 归档创建；清单只能在统一队列取得执行权后枚举。 */
    suspend fun compressArchive(
        payload: ArchiveCompressionPayload,
        token: Long,
        isCanceled: () -> Boolean = { false }
    ): ArchiveCompressionResult = ArchiveCompressionResult(SmbErrorCode.NATIVE_UNAVAILABLE, false)

    fun cancelCompression(token: Long) {}

    /** B7 文件防护：文件是否正在播放（URI 全等） */
    fun isFileInUse(rootId: Long, path: String): Boolean

    /** B7 目录防护（H-2）：目录内是否含正在播放的文件（URI 前缀） */
    fun isFileInDirPlayed(rootId: Long, dirPath: String): Boolean
}
