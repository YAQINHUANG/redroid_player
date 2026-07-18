package `is`.xyz.mpv.smb

import `is`.xyz.mpv.data.entity.SmbRootEntity

// SMB 根 UI 层 DTO（不含加密密码，避免泄露到 UI 层）
// 由 SmbRootEntity 转换而来，供浏览器/侧栏使用
data class SmbRoot(
    val id: Long,
    val displayName: String,
    val host: String,
    val port: Int,
    val user: String,
    val share: String,
    val subpath: String,
    val trashRelativePath: String?,
    val trashVerified: Boolean,
    val sortOrder: Int
)

// Entity → DTO 转换（丢弃加密密码）
fun SmbRootEntity.toSmbRoot(): SmbRoot = SmbRoot(
    id = id,
    displayName = displayName,
    host = host,
    port = port,
    user = user,
    share = share,
    subpath = subpath,
    trashRelativePath = trashRelativePath,
    trashVerified = trashVerified,
    sortOrder = sortOrder
)
