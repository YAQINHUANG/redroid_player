package `is`.xyz.mpv.fileoperation

import `is`.xyz.mpv.smb.SmbEntry
import `is`.xyz.mpv.smb.SmbRepository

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

    /** 新建文件夹，返回 SmbErrorCode */
    suspend fun mkdir(rootId: Long, path: String): Int

    /** 重命名，返回 SmbErrorCode */
    suspend fun rename(rootId: Long, oldPath: String, newPath: String): Int

    /** 删除文件或目录（isDir=true 走 rmdir，false 走 unlink；含 B7 文件防护），返回 SmbErrorCode */
    suspend fun delete(rootId: Long, path: String, isDir: Boolean): Int

    /** 复制文件（同根或跨根），返回 SmbErrorCode
     * @param overwrite true=覆盖（先 unlink dst）；false=不覆盖（竞态 EEXIST 返回 ALREADY_EXISTS=4） */
    suspend fun copyFile(srcRootId: Long, srcPath: String, dstRootId: Long, dstPath: String, overwrite: Boolean): Int

    /** 取消当前正在执行的复制（native 分块边界中断；默认空实现，测试 fake 不必覆盖） */
    fun cancelCopy() {}

    /** 当前拷贝已传输字节（同步，读 native 全局量；H-3 速度/ETA 轮询用，默认 0） */
    fun getCopyProgress(): Long = 0L

    /** 当前拷贝总字节（同步，读 native 全局量；默认 0） */
    fun getCopyTotal(): Long = 0L

    /** B7 文件防护：文件是否正在播放（URI 全等） */
    fun isFileInUse(rootId: Long, path: String): Boolean

    /** B7 目录防护（H-2）：目录内是否含正在播放的文件（URI 前缀） */
    fun isFileInDirPlayed(rootId: Long, dirPath: String): Boolean
}
