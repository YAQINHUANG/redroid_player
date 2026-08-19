package `is`.xyz.mpv

internal enum class PlayerBackAction {
    BLOCK,
    SHOW_UNLOCK,
    CLOSE_TIMELINE,
    EXIT,
}

internal fun resolvePlayerBackAction(
    deleteBusy: Boolean,
    lockedUi: Boolean,
    timelineDetailVisible: Boolean,
): PlayerBackAction = when {
    deleteBusy -> PlayerBackAction.BLOCK
    lockedUi -> PlayerBackAction.SHOW_UNLOCK
    timelineDetailVisible -> PlayerBackAction.CLOSE_TIMELINE
    else -> PlayerBackAction.EXIT
}
