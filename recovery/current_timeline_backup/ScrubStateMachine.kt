package `is`.xyz.mpv.timeline

enum class ScrubPhase {
    OFF, ENTERING, SCRUBBING, REQUESTING_PREVIEW, COMMITTING_SEEK, RESTORING
}

data class ScrubSnapshot(
    val wasPlaying: Boolean,
    val wasMuted: Boolean,
    val speed: Double,
    /** Scrub 开始前主实例 time-pos；CANCEL 必须 seek 回此处 */
    val timePosSec: Double
)

/**
 * Scrub 状态机：generation 防过期覆盖；CANCEL/失败必须经 RESTORING 回 OFF。
 */
class ScrubStateMachine {
    var phase: ScrubPhase = ScrubPhase.OFF
        private set
    var seekGeneration: Long = 0L
        private set
    var previewGeneration: Long = 0L
        private set
    var snapshot: ScrubSnapshot? = null
        private set

    fun onPointerDown(snapshot: ScrubSnapshot): Long {
        this.snapshot = snapshot
        seekGeneration += 1
        previewGeneration += 1
        phase = ScrubPhase.ENTERING
        return previewGeneration
    }

    fun onEnteredScrubbing() {
        if (phase == ScrubPhase.ENTERING) {
            phase = ScrubPhase.SCRUBBING
        }
    }

    fun onMoveRequest(): Long {
        if (phase == ScrubPhase.OFF || phase == ScrubPhase.COMMITTING_SEEK || phase == ScrubPhase.RESTORING) {
            return previewGeneration
        }
        previewGeneration += 1
        phase = ScrubPhase.REQUESTING_PREVIEW
        return previewGeneration
    }

    fun acceptPreview(gen: Long): Boolean {
        if (gen != previewGeneration) return false
        // COMMITTING/RESTORING/OFF 拒绝迟到帧；REQUESTING→SCRUBBING；已在 SCRUBBING 可刷新同代次
        when (phase) {
            ScrubPhase.REQUESTING_PREVIEW, ScrubPhase.ENTERING -> {
                phase = ScrubPhase.SCRUBBING
                return true
            }
            ScrubPhase.SCRUBBING -> return true
            else -> return false
        }
    }

    fun discardIfStalePreview(gen: Long): Boolean {
        val stale = gen != previewGeneration
        if (stale && phase == ScrubPhase.REQUESTING_PREVIEW) {
            phase = ScrubPhase.SCRUBBING
        }
        return stale
    }

    fun onPointerUp(): Long {
        if (phase == ScrubPhase.OFF) return seekGeneration
        seekGeneration += 1
        phase = ScrubPhase.COMMITTING_SEEK
        return seekGeneration
    }

    fun acceptSeekFrame(gen: Long): Boolean = gen == seekGeneration

    fun discardIfStaleSeek(gen: Long): Boolean = gen != seekGeneration

    fun onSeekFrameConfirmed() {
        if (phase == ScrubPhase.COMMITTING_SEEK) {
            phase = ScrubPhase.RESTORING
        }
    }

    fun onSeekFailed() {
        // 失败不留在 SCRUBBING 占锁：进入 RESTORING，由调用方恢复 snapshot 后 onRestored
        if (phase == ScrubPhase.COMMITTING_SEEK || phase == ScrubPhase.SCRUBBING ||
            phase == ScrubPhase.REQUESTING_PREVIEW || phase == ScrubPhase.ENTERING
        ) {
            phase = ScrubPhase.RESTORING
        }
    }

    fun onCancel() {
        // 进入 RESTORING；snapshot 保留至 onRestored，供调用方回 seek / mute / speed
        if (phase == ScrubPhase.OFF) return
        phase = ScrubPhase.RESTORING
    }

    fun onRestored() {
        phase = ScrubPhase.OFF
        snapshot = null
    }

    val scrubActive: Boolean
        get() = phase != ScrubPhase.OFF
}
