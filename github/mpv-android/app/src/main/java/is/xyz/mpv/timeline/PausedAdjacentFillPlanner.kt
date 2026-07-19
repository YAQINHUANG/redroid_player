package `is`.xyz.mpv.timeline

/**
 * 从可见槽中以播放头桶为中心左右交替挑选空槽，最多 [maxSlots]。
 */
class PausedAdjacentFillPlanner(private val maxSlots: Int = 3) {
    fun pickEmptyAdjacent(
        visibleSlots: List<ThumbSlot>,
        playheadBucket: Long,
        cacheHasBucket: (Long) -> Boolean
    ): List<ThumbSlot> {
        if (maxSlots <= 0 || visibleSlots.isEmpty()) return emptyList()
        val byBucket = LinkedHashMap<Long, ThumbSlot>()
        for (s in visibleSlots) byBucket[s.timeBucketSec] = s
        val orderedBuckets = byBucket.keys.toList()
        val centerIdx = orderedBuckets.indexOf(playheadBucket).let { idx ->
            if (idx >= 0) {
                idx
            } else {
                orderedBuckets.indices.minByOrNull { i ->
                    kotlin.math.abs(orderedBuckets[i] - playheadBucket)
                } ?: return emptyList()
            }
        }
        val out = ArrayList<ThumbSlot>(maxSlots)
        fun tryAdd(idx: Int) {
            if (out.size >= maxSlots) return
            if (idx !in orderedBuckets.indices) return
            val b = orderedBuckets[idx]
            if (cacheHasBucket(b)) return
            val slot = byBucket[b] ?: return
            if (out.any { it.timeBucketSec == b }) return
            out.add(slot)
        }
        tryAdd(centerIdx)
        var delta = 1
        while (out.size < maxSlots && delta <= orderedBuckets.size) {
            tryAdd(centerIdx - delta)
            tryAdd(centerIdx + delta)
            delta++
        }
        return out
    }
}
