package `is`.xyz.mpv.browser

import `is`.xyz.mpv.smb.SmbEntry
import `is`.xyz.mpv.smb.SmbPathPolicy

// 文件夹直接子项计数的稳定请求身份。
data class BrowserFolderCountKey(
    val rootId: Long,
    val path: String,
    val mtimeSec: Long
)

// 当前列表中一个文件夹的直接子项计数请求。
data class BrowserFolderCountRequest(
    val rootId: Long,
    val path: String,
    val mtimeSec: Long
) {
    val key: BrowserFolderCountKey
        get() = BrowserFolderCountKey(rootId, path, mtimeSec)

    companion object {
        fun from(rootId: Long, directoryPath: String, entry: SmbEntry): BrowserFolderCountRequest? {
            if (!entry.isDirectory || !SmbPathPolicy.isValidName(entry.name)) return null
            val directory = directoryPath.trim('/')
            val path = if (directory.isEmpty()) entry.name else "$directory/${entry.name}"
            if (!SmbPathPolicy.isSafePath(path)) return null
            return BrowserFolderCountRequest(rootId, path, entry.mtime)
        }
    }
}
