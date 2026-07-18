package `is`.xyz.mpv.trash

import `is`.xyz.mpv.data.entity.RecycleBinEntity
import `is`.xyz.mpv.smb.SmbRepository
import `is`.xyz.mpv.smb.SmbRoot

// 删除模式：永久删除 / 可回收
enum class DeleteMode { PERMANENT, RECYCLABLE }

// 回收站管理器：
// - resolveDeleteMode: 根据 trashRelativePath + trashVerified 决定删除模式
// - restore/purge: 调用 SmbRepository 对应方法（B7 防护由 repo 内部处理）
// - cleanExpired: 清理 30 天前删除的回收站项
// 仅 trashVerified=true 时才提供回收删除，否则走永久删除（PRD、Native V9）
class RecycleBinManager(private val repo: SmbRepository) {

    // 根据根配置决定删除模式
    fun resolveDeleteMode(root: SmbRoot): DeleteMode {
        return if (root.trashRelativePath != null && root.trashVerified) DeleteMode.RECYCLABLE
               else DeleteMode.PERMANENT
    }

    // 从回收站恢复（B7 由 repo.restoreFromTrash 内部检查 FILE_IN_USE）
    suspend fun restore(rootId: Long, trashPath: String, origPath: String): Int {
        return repo.restoreFromTrash(rootId, trashPath, origPath)
    }

    // 从回收站彻底删除
    suspend fun purge(rootId: Long, trashPath: String): Int {
        return repo.purgeFromTrash(rootId, trashPath)
    }

    // 清理过期项（30 天前删除的），逐项调 purge
    suspend fun cleanExpired(items: List<RecycleBinEntity>, now: Long) {
        val threshold = now - 30L * 24 * 3600 * 1000
        items.filter { it.deletedAt < threshold }.forEach { item ->
            repo.purgeFromTrash(item.rootId, item.trashPath)
        }
    }
}
