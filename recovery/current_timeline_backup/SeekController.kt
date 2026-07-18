package `is`.xyz.mpv.player

/** 进度条拖动态：气泡目标时间；松手才 commit */
data class SeekUiState(
    val dragging: Boolean,
    val targetSeconds: Double,
    val bubbleText: String
)

class SeekController(private val precision: Int = 2) {
    var state: SeekUiState = SeekUiState(false, 0.0, formatTime(0.0))
        private set

    /**
     * 开始拖动时必须同步当前 progress，避免松手时仍提交上一次拖动的目标时间（C-I3）。
     */
    fun onStart(progress: Int, durationSec: Double): SeekUiState {
        return onProgress(progress, durationSec)
    }

    fun onProgress(progress: Int, durationSec: Double): SeekUiState {
        val raw = progress.toDouble() / precision
        val t = raw.coerceIn(0.0, durationSec.coerceAtLeast(0.0))
        state = SeekUiState(dragging = true, targetSeconds = t, bubbleText = formatTime(t))
        return state
    }

    /** 拖动中不暴露 commit */
    fun pendingCommitOrNull(): Double? = null

    fun onStop(): Double? {
        if (!state.dragging) return null
        val t = state.targetSeconds
        state = state.copy(dragging = false)
        return t
    }

    companion object {
        fun formatTime(seconds: Double): String {
            val total = seconds.toInt().coerceAtLeast(0)
            val h = total / 3600
            val m = (total % 3600) / 60
            val s = total % 60
            return String.format("%02d:%02d:%02d", h, m, s)
        }
    }
}
