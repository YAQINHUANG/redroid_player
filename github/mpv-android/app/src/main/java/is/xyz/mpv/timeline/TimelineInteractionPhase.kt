package `is`.xyz.mpv.timeline

/**
 * 时间线交互相位骨架（R0-TL-PLAY-ZERO / R0-TL-THUMB-SAFE）。
 * 补图门禁权威为 TimelineController.canFillThumbnails()（≡ §3.0）。
 */
enum class TimelineInteractionPhase {
    IdlePlaying,
    IdlePaused,
    Scrubbing,
    PinchZooming,
    CommittingExact,
    PostGestureSafeIdleFill
}

/** IdlePlaying 下禁止的 Controller 主动副作用（口径见计划 §5.1）。 */
enum class TimelinePhaseOp {
    SetPaused,
    Seek,
    GrabThumbnail
}

fun TimelineInteractionPhase.allows(op: TimelinePhaseOp): Boolean = when (this) {
    TimelineInteractionPhase.IdlePlaying -> false
    TimelineInteractionPhase.Scrubbing -> when (op) {
        TimelinePhaseOp.SetPaused, TimelinePhaseOp.Seek -> true
        TimelinePhaseOp.GrabThumbnail -> false
    }
    TimelineInteractionPhase.PinchZooming -> when (op) {
        TimelinePhaseOp.SetPaused -> true
        TimelinePhaseOp.Seek, TimelinePhaseOp.GrabThumbnail -> false
    }
    TimelineInteractionPhase.CommittingExact -> when (op) {
        TimelinePhaseOp.Seek, TimelinePhaseOp.SetPaused -> true
        TimelinePhaseOp.GrabThumbnail -> false
    }
    TimelineInteractionPhase.IdlePaused,
    TimelineInteractionPhase.PostGestureSafeIdleFill -> true
}
