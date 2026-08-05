package `is`.xyz.mpv.browser

import `is`.xyz.mpv.smb.SmbEntry
import java.util.LinkedHashMap

data class BrowserLocationKey(
    val rootId: Long,
    val normalizedPath: String,
) {
    companion object {
        fun of(rootId: Long, path: String): BrowserLocationKey {
            val segments = path.split('/').filter { it.isNotEmpty() && it != "." }
            require(segments.none { it == ".." }) { "parent path is not allowed" }
            return BrowserLocationKey(rootId, segments.joinToString("/"))
        }
    }
}

data class BrowserScrollAnchor(
    val entryName: String?,
    val isDirectory: Boolean?,
    val fallbackPosition: Int,
    val topOffsetPx: Int,
)

class BrowserScrollMemory(private val capacity: Int = DEFAULT_CAPACITY) {
    private val anchors = object : LinkedHashMap<BrowserLocationKey, BrowserScrollAnchor>(
        capacity,
        0.75f,
        true
    ) {
        override fun removeEldestEntry(
            eldest: MutableMap.MutableEntry<BrowserLocationKey, BrowserScrollAnchor>?
        ): Boolean = size > capacity
    }

    init {
        require(capacity > 0) { "capacity must be positive" }
    }

    fun save(key: BrowserLocationKey, anchor: BrowserScrollAnchor) {
        anchors[key] = anchor
    }

    fun get(key: BrowserLocationKey): BrowserScrollAnchor? = anchors[key]

    fun resolvePosition(anchor: BrowserScrollAnchor, entries: List<SmbEntry>): Int {
        if (entries.isEmpty()) return 0
        if (anchor.entryName != null && anchor.isDirectory != null) {
            val identityPosition = entries.indexOfFirst {
                it.name == anchor.entryName && it.isDirectory == anchor.isDirectory
            }
            if (identityPosition >= 0) return identityPosition
        }
        return anchor.fallbackPosition.coerceIn(0, entries.lastIndex)
    }

    private companion object {
        const val DEFAULT_CAPACITY = 128
    }
}

object BrowserScrollMemorySession {
    val memory = BrowserScrollMemory()
}
