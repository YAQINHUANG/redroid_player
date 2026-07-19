package `is`.xyz.mpv.timeline

data class ThumbSlot(val timeBucketSec: Long, val tCenter: Double)

/**
 * 可见窗 + 左右各一屏的槽位列表（非 Scrub 时仅用于查缓存/占位，禁止 seek 主实例填槽）。
 * 缩放热路径可 [visibleOnly] 只规划当前可见窗，并复用内部缓冲避免每帧新分配。
 */
class ThumbnailSlotPlanner(
    val slotWidthPx: Float = DEFAULT_SLOT_WIDTH_PX
) {
    private val reusableSlots = ArrayList<ThumbSlot>(64)

    fun slotDurationSec(model: TimelineCoordinateModel): Double {
        val d = model.densityPxPerSec
        if (d <= 0f || slotWidthPx <= 0f) return 1.0
        return (slotWidthPx / d).toDouble().coerceAtLeast(0.25)
    }

    companion object {
        /** 无 Context 时的回退（约 48dp@1x）；UI 路径应注入 density*DEFAULT_SLOT_WIDTH_DP。 */
        const val DEFAULT_SLOT_WIDTH_PX = 48f
    }

    /** 与 [plan] 同一套桶算法，供 Scrub 写入缓存时对齐。 */
    fun bucketFor(model: TimelineCoordinateModel, t: Double): Long {
        val slotSec = slotDurationSec(model)
        return kotlin.math.floor(t / slotSec).toLong()
    }

    fun plan(model: TimelineCoordinateModel, visibleOnly: Boolean = false): List<ThumbSlot> {
        val d = model.densityPxPerSec
        if (d <= 0f || slotWidthPx <= 0f) {
            reusableSlots.clear()
            return reusableSlots
        }
        val (v0, v1) = model.visibleRange()
        val screenSec = (model.viewportWidthPx / d).toDouble()
        val pad = if (visibleOnly) 0.0 else screenSec
        val start = v0 - pad
        val end = v1 + pad
        val slotSec = slotDurationSec(model)
        reusableSlots.clear()
        var t = start
        var lastBucket = Long.MIN_VALUE
        while (t <= end) {
            val bucket = kotlin.math.floor(t / slotSec).toLong()
            if (bucket != lastBucket) {
                val center = (bucket + 0.5) * slotSec
                reusableSlots.add(ThumbSlot(bucket, center))
                lastBucket = bucket
            }
            t += slotSec
        }
        return reusableSlots
    }
}
