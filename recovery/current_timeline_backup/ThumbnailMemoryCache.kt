package `is`.xyz.mpv.timeline

/**
 * 内存 LRU：先到条目数或字节上限即淘汰最旧。
 */
class ThumbnailMemoryCache(
    private val maxEntries: Int = 48,
    private val maxBytes: Long = 24L * 1024 * 1024
) {
    private data class Entry(val value: Any, val bytes: Int)

    private val map = LinkedHashMap<String, Entry>(16, 0.75f, true)
    private var totalBytes: Long = 0L

    fun get(key: ThumbnailCacheKey): Any? = map[key.fingerprint()]?.value

    fun put(key: ThumbnailCacheKey, value: Any, byteSize: Int) {
        val fp = key.fingerprint()
        map.remove(fp)?.let { totalBytes -= it.bytes }
        map[fp] = Entry(value, byteSize.coerceAtLeast(0))
        totalBytes += byteSize.coerceAtLeast(0)
        trim()
    }

    fun size(): Int = map.size

    fun clear() {
        map.clear()
        totalBytes = 0L
    }

    private fun trim() {
        val it = map.entries.iterator()
        while (it.hasNext() && (map.size > maxEntries || totalBytes > maxBytes)) {
            val e = it.next()
            totalBytes -= e.value.bytes
            it.remove()
        }
    }
}
