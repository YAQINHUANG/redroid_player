package `is`.xyz.mpv.timeline

/** 时间线实验模式；默认使用当前 Canvas A，不向普通用户暴露切换入口。 */
enum class TimelineRenderMode(
    private val actualRenderer: TimelineActualRenderer,
    private val drawContent: Boolean,
    private val keepLayout: Boolean,
    private val continuousFrameCallbackAllowed: Boolean,
) {
    RENDER_OFF_FIXED_LAYOUT(
        TimelineActualRenderer.OFF_FIXED_LAYOUT,
        drawContent = false,
        keepLayout = true,
        continuousFrameCallbackAllowed = false,
    ),
    PRODUCT_OFF_GONE(
        TimelineActualRenderer.OFF_GONE,
        drawContent = false,
        keepLayout = false,
        continuousFrameCallbackAllowed = false,
    ),
    CANVAS_A(
        TimelineActualRenderer.CANVAS_A,
        drawContent = true,
        keepLayout = true,
        continuousFrameCallbackAllowed = true,
    ),
    RENDERNODE_B(
        TimelineActualRenderer.RENDERNODE_B_UNAVAILABLE,
        drawContent = true,
        keepLayout = true,
        continuousFrameCallbackAllowed = true,
    ),
    ;

    private val resolution = TimelineRenderModeResolution(
        requestedMode = this,
        actualRenderer = actualRenderer,
        drawContent = drawContent,
        keepLayout = keepLayout,
        continuousFrameCallbackAllowed = continuousFrameCallbackAllowed,
    )

    fun resolve(): TimelineRenderModeResolution = resolution
}

enum class TimelineActualRenderer {
    OFF_FIXED_LAYOUT,
    OFF_GONE,
    CANVAS_A,
    RENDERNODE_B_UNAVAILABLE,
}

data class TimelineRenderModeResolution(
    val requestedMode: TimelineRenderMode,
    val actualRenderer: TimelineActualRenderer,
    val drawContent: Boolean,
    val keepLayout: Boolean,
    val continuousFrameCallbackAllowed: Boolean,
)

/** View 层可复算的布局身份；不伪造 Surface 或父级 composition 证据。 */
data class TimelineLayoutFingerprint(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
    val measuredWidth: Int,
    val measuredHeight: Int,
    val visibility: Int,
    val translationX: Float,
    val translationY: Float,
    val z: Float,
)
