package `is`.xyz.mpv.timeline

/** Stage 1 的最小来源分类；准入、owner 和 settled 语义属于后续 Slice。 */
enum class TimelineOperationOrigin {
    PLAYER,
    USER_SCRUB,
    TIMELINE_RENDER,
    TIMELINE_THUMBNAIL,
    DIAGNOSTICS,
    UNKNOWN,
}
