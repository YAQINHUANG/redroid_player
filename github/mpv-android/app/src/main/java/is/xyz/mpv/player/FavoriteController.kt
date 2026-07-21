package `is`.xyz.mpv.player

import `is`.xyz.mpv.data.dao.QuickAccessDao
import `is`.xyz.mpv.data.entity.QuickAccessEntity
import `is`.xyz.mpv.smb.SmbUriBuilder

// 收藏添加结果
sealed class AddFavoriteResult {
    object Added : AddFavoriteResult()
    object Updated : AddFavoriteResult()
    object RejectedRootMissing : AddFavoriteResult()
}

// 解析后的收藏字段：rootId=null 表示本地
// pathInShare：SMB 视频为共享内相对路径（与 FileBrowserFragment.addBookmark 一致）；
//              本地视频为完整 file:///content:// URI
data class ParsedFavorite(val rootId: Long?, val displayName: String, val type: String, val pathInShare: String)

// 收藏控制器：纯逻辑层，从路径解析 rootId 并按 path+rootId 去重
object FavoriteController {

    // 解析 path → ParsedFavorite；nassmb:// 但 rootId 解析失败时返回 null
    internal fun parsePath(path: String): ParsedFavorite? {
        val displayName = path.substringAfterLast('/')
        return when {
            path.startsWith("nassmb://") -> {
                val (rootId, pathInShare) = SmbUriBuilder.parse(path)
                if (rootId == null) null
                else ParsedFavorite(rootId, displayName, "smb_video", pathInShare)
            }
            path.startsWith("file://") || path.startsWith("content://") -> {
                ParsedFavorite(null, displayName, "local_video", path)
            }
            else -> null
        }
    }

    suspend fun addFavorite(dao: QuickAccessDao, path: String): AddFavoriteResult {
        val parsed = parsePath(path) ?: return AddFavoriteResult.RejectedRootMissing
        val exist = dao.getAll().firstOrNull { it.path == parsed.pathInShare && it.rootId == parsed.rootId }
        return if (exist != null) {
            dao.update(exist.copy(displayName = parsed.displayName))
            AddFavoriteResult.Updated
        } else {
            dao.insert(QuickAccessEntity(
                rootId = parsed.rootId,
                path = parsed.pathInShare,
                displayName = parsed.displayName,
                type = parsed.type,
                sortOrder = 0
            ))
            AddFavoriteResult.Added
        }
    }
}
