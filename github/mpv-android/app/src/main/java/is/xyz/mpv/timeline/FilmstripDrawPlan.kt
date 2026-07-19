package `is`.xyz.mpv.timeline

/**
 * 胶片条带绘制期的 plan 契约：始终只规划可见窗。
 * 左右 pad 仅用于 Controller [TimelineController] 的 cache 预取刷新，不得进入每帧 onDraw。
 */
object FilmstripDrawPlan {
    /**
     * @param densityGestureActive 保留参数以兼容调用点；缩放与否均 visibleOnly。
     */
    fun visibleOnlyForDraw(
        @Suppress("UNUSED_PARAMETER") densityGestureActive: Boolean
    ): Boolean = true
}
