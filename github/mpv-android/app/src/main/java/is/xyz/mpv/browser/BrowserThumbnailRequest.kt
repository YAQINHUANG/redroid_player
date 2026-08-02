package `is`.xyz.mpv.browser

import `is`.xyz.mpv.smb.SmbEntry
import `is`.xyz.mpv.smb.SmbPathPolicy
import `is`.xyz.mpv.smb.SmbUriBuilder

// 文件夹缩略图请求的稳定身份；文件大小或修改时间变化后自动换键。
data class BrowserThumbnailKey(
    val rootId: Long,
    val path: String,
    val sizeBytes: Long,
    val mtimeSec: Long
)

// 当前 SMB 文件夹中一个视频项的缩略图请求。
data class BrowserThumbnailRequest(
    val rootId: Long,
    val path: String,
    val sizeBytes: Long,
    val mtimeSec: Long
) {
    val uri: String
        get() = SmbUriBuilder.build(rootId, path)

    val key: BrowserThumbnailKey
        get() = BrowserThumbnailKey(rootId, path, sizeBytes, mtimeSec)

    companion object {
        fun from(rootId: Long, directoryPath: String, entry: SmbEntry): BrowserThumbnailRequest? {
            if (!entry.isVideo()) return null
            val directory = directoryPath.trim('/')
            val path = if (directory.isEmpty()) entry.name else "$directory/${entry.name}"
            if (!SmbPathPolicy.isSafePath(path)) return null
            return BrowserThumbnailRequest(rootId, path, entry.size, entry.mtime)
        }
    }
}

// 传给适配器的当前 SMB 目录上下文；根列表页传 null。
data class BrowserThumbnailContext(
    val rootId: Long,
    val directoryPath: String
)
