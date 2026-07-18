package `is`.xyz.mpv.timeline

data class ThumbSlot(val timeBucketSec: Long, val tCenter: Double)

/**
 * 可见窗 + 左右各一屏的槽位列表（非 Scrub 时仅用于查缓存/占位，禁止 seek 主实例填槽）。
 */
class ThumbnailSlotPlanner(
    private val slotWidthPx: Float = 80f
) {
    fun slotDurationSec(model: TimelineCoordinateModel): Double {
        val d = model.densityPxPerSec
        if (d <= 0f || slotWidthPx <= 0f) return 1.0
        return (slotWidthPx / d).toDouble().coerceAtLeast(0.25)
    }

    /** 与 [plan] 同一套桶算法，供 Scrub 写入缓存时对齐。 */
    fun bucketFor(model: TimelineCoordinateModel, t: Double): Long {
        val slotSec = slotDurationSec(model)
        return kotlin.math.floor(t / slotSec).toLong()
    }

    fun plan(model: TimelineCoordinateModel): List<ThumbSlot> {
        val d = model.densityPxPerSec
        if (d <= 0f || slotWidthPx <= 0f) return emptyList()
        val (v0, v1) = model.visibleRange()
        val screenSec = (model.viewportWidthPx / d).toDouble()
        val start = v0 - screenSec
        val end = v1 + screenSec
        val slotSec = slotDurationSec(model)
        val out = LinkedHashMap<Long, ThumbSlot>()
        var t = start
        while (t <= end) {
            val bucket = kotlin.math.floor(t / slotSec).toLong()
            val center = (bucket + 0.5) * slotSec
            out.putIfAbsent(bucket, ThumbSlot(bucket, center))
            t += slotSec
        }
        return out.values.toList()
    }
}
