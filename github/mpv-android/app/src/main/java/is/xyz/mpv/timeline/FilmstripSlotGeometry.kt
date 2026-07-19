package `is`.xyz.mpv.timeline

/**
 * 胶片槽位屏幕几何：绘制宽必须等于 [ThumbnailSlotPlanner.slotWidthPx]，
 * 与槽中心 [ThumbSlot.tCenter] 对齐；槽内容区固定 **9:16（宽:高）**，
 * 由槽宽推导槽高，条带高度与布局 dimen 同源。
 */
object FilmstripSlotGeometry {
    /** 槽内容宽高比：宽:高 = 9:16（竖屏帧）。 */
    const val ASPECT_WIDTH = 9f
    const val ASPECT_HEIGHT = 16f

    /** 默认槽宽（dp）；Strip/Controller 转 px 后注入 planner。 */
    const val DEFAULT_SLOT_WIDTH_DP = 48f

    /** 默认槽高（dp）= 宽 × 16/9。 */
    val DEFAULT_SLOT_HEIGHT_DP: Float =
        DEFAULT_SLOT_WIDTH_DP * ASPECT_HEIGHT / ASPECT_WIDTH

    const val MINI_RULER_HEIGHT_DP = 16f
    const val DETAIL_RULER_HEIGHT_DP = 30f
    /** 胶片区上下内边距（dp）；与 [TimelineStripView] 绘制 pad 一致。 */
    const val FILM_VERTICAL_PAD_DP = 2f

    fun slotWidthPx(planner: ThumbnailSlotPlanner): Float = planner.slotWidthPx

    /** 由槽宽推导 9:16 槽高（px）。 */
    fun slotHeightPx(slotWidthPx: Float): Float =
        slotWidthPx * ASPECT_HEIGHT / ASPECT_WIDTH

    fun slotLeft(model: TimelineCoordinateModel, tCenter: Double, slotWidthPx: Float): Float =
        model.timeToX(tCenter) - slotWidthPx / 2f

    fun slotRight(model: TimelineCoordinateModel, tCenter: Double, slotWidthPx: Float): Float =
        slotLeft(model, tCenter, slotWidthPx) + slotWidthPx

    /**
     * 槽内容矩形：宽为 [slotWidthPx]-gap，高为 9:16 槽高；
     * 在胶片带内垂直居中，禁止把槽高拉满整条 film band（否则迷你条变扁长方形）。
     * 返回纯数据 [FilmstripBitmapFit.Rect]，避免单测依赖 android.graphics.RectF stub。
     */
    fun slotContentRect(
        left: Float,
        filmTop: Float,
        filmBottom: Float,
        slotWidthPx: Float,
        gapPx: Float,
        padPx: Float = 0f
    ): FilmstripBitmapFit.Rect {
        val slotH = slotHeightPx(slotWidthPx)
        val bandH = (filmBottom - filmTop).coerceAtLeast(0f)
        val top = if (bandH >= slotH) {
            filmTop + (bandH - slotH) / 2f
        } else {
            filmTop + padPx
        }
        return FilmstripBitmapFit.Rect(
            left = left,
            top = top,
            right = left + slotWidthPx - gapPx,
            bottom = top + slotH
        )
    }

    /** 迷你条总高 = 标尺 + 胶片 pad + 9:16 槽 + pad。 */
    fun miniStripHeightDp(): Float =
        MINI_RULER_HEIGHT_DP + FILM_VERTICAL_PAD_DP * 2f + DEFAULT_SLOT_HEIGHT_DP

    /** 详情条总高 = 标尺 + 胶片 pad + 9:16 槽 + pad。 */
    fun detailStripHeightDp(): Float =
        DETAIL_RULER_HEIGHT_DP + FILM_VERTICAL_PAD_DP * 2f + DEFAULT_SLOT_HEIGHT_DP
}
