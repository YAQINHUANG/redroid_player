package `is`.xyz.mpv.timeline

/**
 * 决定播放属性回调是否驱动时间线游标。
 * 有 time-pos/full 时忽略整秒 time-pos，避免用过期小数秒反复重锚导致时快时慢。
 */
object TimelinePlaybackSync {
    fun shouldUpdateTimeline(property: String, hasPositionFullSec: Boolean): Boolean {
        return when (property) {
            "time-pos/full" -> true
            "time-pos" -> !hasPositionFullSec
            else -> false
        }
    }
}
