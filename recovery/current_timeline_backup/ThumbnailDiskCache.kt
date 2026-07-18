package `is`.xyz.mpv.timeline

data class DiskEntry(val path: String, val bytes: Long, val lastAccessMs: Long)

interface FileOps {
    fun listFiles(): List<DiskEntry>
    fun delete(path: String)
}

/**
 * 磁盘配额：按 lastAccess 升序删除至配额内；文件名用指纹（无凭据）。
 */
class ThumbnailDiskCache(
    private val ops: FileOps,
    private val quotaBytes: Long = 80L * 1024 * 1024
) {
    fun fileNameFor(key: ThumbnailCacheKey): String = key.fingerprint() + ".bin"

    fun enforceQuota() {
        var entries = ops.listFiles().sortedBy { it.lastAccessMs }
        var total = entries.sumOf { it.bytes }
        var i = 0
        while (total > quotaBytes && i < entries.size) {
            ops.delete(entries[i].path)
            total -= entries[i].bytes
            i++
        }
    }
}
