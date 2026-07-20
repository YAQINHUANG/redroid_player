package `is`.xyz.mpv.timeline

/**
 * 胶片槽位屏幕几何：绘制宽必须等于 [ThumbnailSlotPlanner.slotWidthPx]，
 * 与槽中心 [ThumbSlot.tCenter] 对齐；槽内容区固定 **1:1 正方形**，
 * 由槽宽推导槽高，条带高度与布局同源（XML dimen 为冷启动默认）。
 *
 * 缩略图绘制 fitCenter：正方形槽内完整可见（可 letterbox/pillarbox）；禁止中心裁切有效画面。
 */
object FilmstripSlotGeometry {
    /** 槽内容固定宽高比：宽:高 = 1:1。 */
    const val ASPECT_WIDTH = 1f
    const val ASPECT_HEIGHT = 1f

    /** 固定 aspect = w/h = 1.0。 */
    const val DEFAULT_CONTENT_ASPECT: Float = 1f

    /** 默认槽宽（dp）；Strip/Controller 转 px 后注入 planner。 */
    const val DEFAULT_SLOT_WIDTH_DP = 48f

    /** 1:1 槽高（dp）= 宽 / DEFAULT_CONTENT_ASPECT；与 dimens inflate 同源。 */
    val DEFAULT_SLOT_HEIGHT_DP: Float =
        DEFAULT_SLOT_WIDTH_DP / DEFAULT_CONTENT_ASPECT

    const val MINI_RULER_HEIGHT_DP = 16f
    const val DETAIL_RULER_HEIGHT_DP = 30f
    /** 胶片区上下内边距（dp）；与 [TimelineStripView] 绘制 pad 一致。 */
    const val FILM_VERTICAL_PAD_DP = 2f

    data class BadgeLayout(val topDp: Float, val heightDp: Float)

    /** 槽内容宽高比（w/h）：始终 1.0。 */
    fun contentAspect(): Float = DEFAULT_CONTENT_ASPECT

    fun slotWidthPx(planner: ThumbnailSlotPlanner): Float = planner.slotWidthPx

    /** 由槽宽与固定 1:1 推导槽高（px）：高 = 宽 / (w/h)。 */
    fun slotHeightPx(slotWidthPx: Float): Float =
        slotWidthPx / DEFAULT_CONTENT_ASPECT

    /** 默认槽宽下的槽高（dp）。 */
    fun slotHeightDp(slotWidthDp: Float = DEFAULT_SLOT_WIDTH_DP): Float =
        slotWidthDp / DEFAULT_CONTENT_ASPECT

    fun slotLeft(model: TimelineCoordinateModel, tCenter: Double, slotWidthPx: Float): Float =
        model.timeToX(tCenter) - slotWidthPx / 2f

    fun slotRight(model: TimelineCoordinateModel, tCenter: Double, slotWidthPx: Float): Float =
        slotLeft(model, tCenter, slotWidthPx) + slotWidthPx

    /**
     * 槽内容矩形：宽为 [slotWidthPx]-gap，高为 1:1 槽高；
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
            // 带宽不足时仍保持名义槽高，但钳在胶片带内，避免画出 View 被系统裁切。
            val clampedH = (bandH - padPx * 2f).coerceAtLeast(1f).coerceAtMost(slotH)
            val t = filmTop + padPx
            return FilmstripBitmapFit.Rect(
                left = left,
                top = t,
                right = left + slotWidthPx - gapPx,
                bottom = t + clampedH
            )
        }
        return FilmstripBitmapFit.Rect(
            left = left,
            top = top,
            right = left + slotWidthPx - gapPx,
            bottom = top + slotH
        )
    }

    /** 迷你条总高 = 标尺 + 胶片 pad + 1:1 槽高 + pad。 */
    fun miniStripHeightDp(): Float =
        MINI_RULER_HEIGHT_DP + FILM_VERTICAL_PAD_DP * 2f + slotHeightDp()

    /** 详情条总高 = 标尺 + 胶片 pad + 1:1 槽高 + pad。 */
    fun detailStripHeightDp(): Float =
        DETAIL_RULER_HEIGHT_DP + FILM_VERTICAL_PAD_DP * 2f + slotHeightDp()

    /**
     * 播放头时间徽章布局：必须完全落在标尺带内，禁止压住下方胶片有效画面。
     */
    fun playheadBadgeLayout(miniMode: Boolean, preferredHeightDp: Float = 18f): BadgeLayout {
        val ruler = if (miniMode) MINI_RULER_HEIGHT_DP else DETAIL_RULER_HEIGHT_DP
        val pad = 2f
        val height = preferredHeightDp.coerceAtMost((ruler - pad * 2f).coerceAtLeast(10f))
        val top = ((ruler - height) / 2f).coerceAtLeast(pad)
        return BadgeLayout(topDp = top, heightDp = height)
    }
}
