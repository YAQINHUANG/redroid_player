package `is`.xyz.mpv.timeline

/** Preserve the previous test listener call on an admitted press. */
internal operator fun TimelineStripView.ScrubPress.invoke(): Boolean = isCurrent() && start()
