package `is`.xyz.mpv.timeline

data class IdleFillDecision(
    val shouldGrab: Boolean,
    val bucket: Long = -1L
)

/**
 * 非热路径 Idle 填槽决策：仅当前播放头 bucket；无 seek。
 * 缩放 / Scrub / operatingTimeline 一律拒绝。
 */
class IdleCurrentFrameFillScheduler(
    private val playingMinIntervalMs: Long = 750L
) {
    private var lastSuccessBucket: Long = Long.MIN_VALUE
    private var lastSuccessAtMs: Long = UNSET_MS
    private var inFlight: Boolean = false

    internal val isInFlight: Boolean
        get() = inFlight

    fun decide(
        detailVisible: Boolean,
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
        if (!detailVisible || densityGestureActive || scrubbing || exactInFlight ||
            operatingTimeline || cacheAlreadyHasBucket || inFlight
        ) {
            return IdleFillDecision(false)
        }
        if (!paused) {
            if (bucketForPlayhead == lastSuccessBucket) {
                return IdleFillDecision(false)
            }
            if (lastSuccessAtMs != UNSET_MS && nowMs - lastSuccessAtMs < playingMinIntervalMs) {
                return IdleFillDecision(false)
            }
        }
        inFlight = true
        return IdleFillDecision(true, bucketForPlayhead)
    }

    fun onGrabFinished(bucket: Long, success: Boolean, nowMs: Long) {
        inFlight = false
        if (success) {
            lastSuccessBucket = bucket
            lastSuccessAtMs = nowMs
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
