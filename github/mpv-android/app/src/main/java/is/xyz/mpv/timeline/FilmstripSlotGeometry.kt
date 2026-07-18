package `is`.xyz.mpv.timeline

/**
 * 胶片槽位屏幕几何：绘制宽必须等于 [ThumbnailSlotPlanner.slotWidthPx]，
 * 与槽中心 [ThumbSlot.tCenter] 对齐，避免规划桶与 Canvas 矩形错位。
 */
object FilmstripSlotGeometry {
    /** 默认槽宽（dp）；Strip/Controller 转 px 后注入 planner。 */
    const val DEFAULT_SLOT_WIDTH_DP = 72f

    fun slotWidthPx(planner: ThumbnailSlotPlanner): Float = planner.slotWidthPx

    fun slotLeft(model: TimelineCoordinateModel, tCenter: Double, slotWidthPx: Float): Float =
        model.timeToX(tCenter) - slotWidthPx / 2f

    fun slotRight(model: TimelineCoordinateModel, tCenter: Double, slotWidthPx: Float): Float =
        slotLeft(model, tCenter, slotWidthPx) + slotWidthPx
}
