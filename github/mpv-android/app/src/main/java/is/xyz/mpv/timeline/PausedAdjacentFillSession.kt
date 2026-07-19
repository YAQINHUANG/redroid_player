package `is`.xyz.mpv.timeline

enum class PausedFillPhase { Idle, Seeking, Grabbing, Restoring }

data class PausedFillStart(
    val accepted: Boolean,
    val first: ThumbSlot? = null,
    val restoreT: Double = 0.0
)

data class PausedFillAdvance(
    val nextSeek: ThumbSlot? = null,
    val restoreT: Double? = null,
    val finished: Boolean = false
)

/**
 * 暂停相邻填槽会话状态机（无 Android / 无 MPV 依赖）。
 * 并发：同时最多一个 Seeking/Grabbing/Restoring。
 */
class PausedAdjacentFillSession {
    var phase: PausedFillPhase = PausedFillPhase.Idle
        private set
    var generation: Int = 0
        private set

    val active: Boolean
        get() = phase != PausedFillPhase.Idle

    /** 会话进行中冻结的 UI 播放头；Idle 时为 null。 */
    val frozenPlayheadT: Double?
        get() = if (active) restoreT else null

    private val queue = ArrayDeque<ThumbSlot>()
    private var current: ThumbSlot? = null
    private var restoreT: Double = 0.0

    fun tryStart(
        allowed: Boolean,
        slots: List<ThumbSlot>,
        restoreT: Double
    ): PausedFillStart {
        if (!allowed || active || slots.isEmpty()) {
            return PausedFillStart(accepted = false)
        }
        this.restoreT = restoreT
        queue.clear()
        queue.addAll(slots)
        generation++
        val first = queue.removeFirst()
        current = first
        phase = PausedFillPhase.Seeking
        return PausedFillStart(accepted = true, first = first, restoreT = restoreT)
    }

    /**
     * seek 完成。true → 应 grab 当前槽；false → 视为失败，调用方再调 [onGrabFinished](false) 推进。
     */
    fun onSeekFinished(ok: Boolean): Boolean {
        if (phase != PausedFillPhase.Seeking) return false
        phase = PausedFillPhase.Grabbing
        return ok
    }

    fun onGrabFinished(@Suppress("UNUSED_PARAMETER") success: Boolean): PausedFillAdvance {
        if (phase != PausedFillPhase.Grabbing) {
            return PausedFillAdvance(finished = true)
        }
        return moveToNextOrRestore()
    }

    fun onRestoreFinished() {
        if (phase != PausedFillPhase.Restoring) return
        phase = PausedFillPhase.Idle
        current = null
        queue.clear()
    }

    /** cancel：若已离开 Idle 且尚未进入 Restoring，返回需要 restore 的 T。 */
    fun cancel(): Double? {
        when (phase) {
            PausedFillPhase.Idle -> return null
            PausedFillPhase.Restoring -> {
                generation++
                queue.clear()
                current = null
                return null
            }
            PausedFillPhase.Seeking, PausedFillPhase.Grabbing -> {
                generation++
                queue.clear()
                current = null
                phase = PausedFillPhase.Restoring
                return restoreT
            }
        }
    }

    /**
     * 放弃会话并回到 Idle（不进入 Restoring）。
     * 供 Scrub 接管：返回原锚点时间供 snapshot，由 Scrub 自行 seek。
     */
    fun abandon(): Double? {
        if (phase == PausedFillPhase.Idle) return null
        val t = restoreT
        generation++
        queue.clear()
        current = null
        phase = PausedFillPhase.Idle
        return t
    }

    private fun moveToNextOrRestore(): PausedFillAdvance {
        if (queue.isNotEmpty()) {
            val next = queue.removeFirst()
            current = next
            phase = PausedFillPhase.Seeking
            return PausedFillAdvance(nextSeek = next)
        }
        phase = PausedFillPhase.Restoring
        current = null
        return PausedFillAdvance(restoreT = restoreT)
    }
}
