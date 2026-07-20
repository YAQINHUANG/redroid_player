package `is`.xyz.mpv.timeline

data class IdleFillDecision(
    val shouldGrab: Boolean,
    val bucket: Long = -1L
)

/**
 * 非热路径 Idle 填槽决策：仅当前播放头 bucket；无 seek。
 * 缩放 / Scrub / operatingTimeline / 正常播放（!paused）一律拒绝。
 */
class IdleCurrentFrameFillScheduler(
    /** 暂停路径同桶失败重试最小间隔。 */
    private val retryMinIntervalMs: Long = 750L
) {
    private var lastSuccessBucket: Long = Long.MIN_VALUE
    private var lastAttemptBucket: Long = Long.MIN_VALUE
    private var lastAttemptAtMs: Long = UNSET_MS
    private var inFlight: Boolean = false

    internal val isInFlight: Boolean
        get() = inFlight

    fun decide(
        /** 详情打开或迷你胶片条可见时为 true。 */
        filmstripVisible: Boolean,
        densityGestureActive: Boolean,
        scrubbing: Boolean,
        exactInFlight: Boolean,
        operatingTimeline: Boolean,
        paused: Boolean,
        @Suppress("UNUSED_PARAMETER") playheadT: Double,
        bucketForPlayhead: Long,
        cacheAlreadyHasBucket: Boolean,
        nowMs: Long
    ): IdleFillDecision {
        // R0-TL-PLAY-ZERO：正常播放禁止 grabThumbnail。
        if (!paused) {
            return IdleFillDecision(false)
        }
        if (!filmstripVisible || densityGestureActive || scrubbing || exactInFlight ||
            operatingTimeline || cacheAlreadyHasBucket || inFlight
        ) {
            return IdleFillDecision(false)
        }
        // 暂停同桶失败重试节流。
        if (bucketForPlayhead == lastAttemptBucket &&
            bucketForPlayhead != lastSuccessBucket &&
            lastAttemptAtMs != UNSET_MS &&
            nowMs - lastAttemptAtMs < retryMinIntervalMs
        ) {
            return IdleFillDecision(false)
        }
        inFlight = true
        lastAttemptBucket = bucketForPlayhead
        lastAttemptAtMs = nowMs
        return IdleFillDecision(true, bucketForPlayhead)
    }

    fun onGrabFinished(bucket: Long, success: Boolean, nowMs: Long) {
        inFlight = false
        if (success) {
            lastSuccessBucket = bucket
            lastAttemptAtMs = nowMs
        }
    }

    /** 清除 inFlight，丢弃晚到回调前由 Controller 作废；保留 lastSuccess 避免缩放松手狂刷同桶。 */
    fun cancel() {
        inFlight = false
    }

    companion object {
        private const val UNSET_MS = Long.MIN_VALUE / 4
    }
}
