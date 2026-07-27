package `is`.xyz.mpv.timeline

/**
 * 将多次 UI 刷新请求合并到下一次主线程回调（等价于一帧最多一次）。
 * 用于时间线 rebind / 槽位刷新 / 缩放密度通知，避免同一输入风暴反复重建视图。
 */
class TimelineUiFrameCoalescer(
    private val post: (Runnable) -> Unit
) {
    private var scheduled = false
    private var action: (() -> Unit)? = null

    fun schedule(block: () -> Unit) {
        action = block
        if (scheduled) return
        scheduled = true
        post {
            scheduled = false
            val run = action
            action = null
            run?.invoke()
        }
    }

    fun cancel() {
        action = null
    }
}
