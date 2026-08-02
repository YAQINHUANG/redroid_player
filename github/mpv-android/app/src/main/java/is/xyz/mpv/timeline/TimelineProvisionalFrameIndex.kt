package `is`.xyz.mpv.timeline

import java.lang.ref.WeakReference
import kotlin.math.abs

/** 按媒体时间保存手势临时显示帧；索引不拥有 Bitmap 的像素生命周期。 */
internal data class TimelineProvisionalFrame<T : Any>(
    val centerSec: Double,
    val value: T
)

/**
 * 双指缩放期间的只读时间近邻索引。
 *
 * replace 只在手势边界执行；nearest 只做二分和至多两个弱引用读取，不能在绘制热路径
 * 创建集合或复制 Bitmap。
 */
internal class TimelineProvisionalFrameIndex<T : Any> {
    private data class Entry<T : Any>(
        val centerSec: Double,
        val value: WeakReference<T>
    )

    private var sourceSlotDurationSec = 0.0
    private var entries: Array<Entry<T>> = emptyArray()

    fun replace(
        frames: List<TimelineProvisionalFrame<T>>,
        sourceSlotDurationSec: Double
    ) {
        require(sourceSlotDurationSec.isFinite() && sourceSlotDurationSec > 0.0)
        val ordered = frames.sortedBy { it.centerSec }
        this.sourceSlotDurationSec = sourceSlotDurationSec
        entries = Array(ordered.size) { index ->
            val frame = ordered[index]
            require(frame.centerSec.isFinite())
            Entry(frame.centerSec, WeakReference(frame.value))
        }
    }

    fun nearest(targetCenterSec: Double, targetSlotDurationSec: Double): T? {
        if (entries.isEmpty() ||
            !targetCenterSec.isFinite() ||
            !targetSlotDurationSec.isFinite() ||
            targetSlotDurationSec <= 0.0
        ) {
            return null
        }

        var low = 0
        var high = entries.lastIndex
        while (low <= high) {
            val middle = (low + high) ushr 1
            if (entries[middle].centerSec < targetCenterSec) {
                low = middle + 1
            } else {
                high = middle - 1
            }
        }

        val right = low.coerceAtMost(entries.lastIndex)
        val left = (low - 1).coerceAtLeast(0)
        val rightDistance = abs(entries[right].centerSec - targetCenterSec)
        val leftDistance = abs(entries[left].centerSec - targetCenterSec)
        val limit = (sourceSlotDurationSec + targetSlotDurationSec) / 2.0
        val first = if (leftDistance <= rightDistance) left else right
        val second = if (first == left) right else left

        if (abs(entries[first].centerSec - targetCenterSec) <= limit) {
            entries[first].value.get()?.let { return it }
        }
        if (second != first && abs(entries[second].centerSec - targetCenterSec) <= limit) {
            entries[second].value.get()?.let { return it }
        }
        return null
    }

    fun clear() {
        sourceSlotDurationSec = 0.0
        entries = emptyArray()
    }
}
