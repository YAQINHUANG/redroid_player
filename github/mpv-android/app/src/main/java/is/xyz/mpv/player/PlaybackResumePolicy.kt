package `is`.xyz.mpv.player

// 断点续播门槛：位置、时长均使用毫秒，策略不依赖 Android 或 mpv 状态。
object PlaybackResumePolicy {
    private const val MIN_RESUME_POSITION_MS = 10_000L
    private const val MAX_REMAINING_MS = 30_000L
    private const val COMPLETED_PERCENT = 0.95

    sealed class Decision {
        data object StartFromBeginning : Decision()
        data class ResumeAt(val positionMs: Long) : Decision()
    }

    fun decide(savedPositionMs: Long, durationMs: Long): Decision {
        val position = savedPositionMs.coerceAtLeast(0L)
        if (position < MIN_RESUME_POSITION_MS || durationMs <= 0L) {
            return Decision.StartFromBeginning
        }

        val remaining = durationMs - position
        val completed = position.toDouble() / durationMs.toDouble() >= COMPLETED_PERCENT
        return if (remaining <= MAX_REMAINING_MS || completed) {
            Decision.StartFromBeginning
        } else {
            Decision.ResumeAt(position)
        }
    }
}
