package `is`.xyz.mpv.fileoperation

/** 传输列表数值进度的刷新节奏。 */
internal object TransferRefreshPolicy {
    /**
     * 为无障碍服务留出完整空闲窗口，避免连续的进度重绘阻塞控件发现。
     * 状态和任务集合变化由 [TransferRefreshGate] 立即放行。
     */
    const val VALUE_REFRESH_INTERVAL_MS = 2_000L
}

/** 刷新门控签名：终态错误和精确残留变化也必须立即展示。 */
internal data class TransferRefreshSignature(
    val id: String,
    val state: TaskState,
    val error: String?,
    val residualPaths: List<String>
)

/**
 * 合并传输列表的纯进度刷新。
 *
 * 任务集合或状态变化必须立即可见；仅数值进度在短时间内合并，避免每次 Native
 * 轮询都重绘 RecyclerView。
 */
internal class TransferRefreshGate(
    private val minIntervalMs: Long
) {
    private var lastRefreshAtMs: Long? = null
    private var lastSignature: List<TransferRefreshSignature> = emptyList()

    fun shouldRefresh(
        signature: List<TransferRefreshSignature>,
        nowMs: Long
    ): Boolean {
        val stateChanged = signature != lastSignature
        val intervalElapsed = lastRefreshAtMs?.let { nowMs - it >= minIntervalMs } ?: true
        if (!stateChanged && !intervalElapsed) return false

        lastSignature = signature
        lastRefreshAtMs = nowMs
        return true
    }
}
