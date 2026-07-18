package `is`.xyz.mpv.timeline

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 胶片槽位绘制几何：像素宽必须与 [ThumbnailSlotPlanner.slotWidthPx] 一致，
 * 密度变化只改槽时长，不改槽像素宽。
 */
class FilmstripSlotGeometryTest {

    @Test
    fun slotLeft_centersOnTimeToX() {
        val model = TimelineCoordinateModel(1000.0, 1000f, 10f)
        model.playheadT = 500.0
        val slotW = 80f
        val tCenter = 500.0
        val left = FilmstripSlotGeometry.slotLeft(model, tCenter, slotW)
        assertEquals(model.timeToX(tCenter) - slotW / 2f, left, 0.01f)
    }

    @Test
    fun slotWidth_matchesPlannerConstant() {
        val planner = ThumbnailSlotPlanner(slotWidthPx = 72f)
        assertEquals(72f, FilmstripSlotGeometry.slotWidthPx(planner), 0.001f)
    }

    @Test
    fun densityChange_keepsPixelWidth_halvesSlotDuration() {
        val slotW = 100f
        val planner = ThumbnailSlotPlanner(slotWidthPx = slotW)
        val low = TimelineCoordinateModel(1000.0, 1000f, 10f)
        val high = TimelineCoordinateModel(1000.0, 1000f, 20f)
        assertEquals(slotW, FilmstripSlotGeometry.slotWidthPx(planner), 0.001f)
        assertEquals(planner.slotDurationSec(low), 10.0, 0.001)
        assertEquals(planner.slotDurationSec(high), 5.0, 0.001)
    }

    @Test
    fun adjacentBuckets_abutWithoutOverlap() {
        val model = TimelineCoordinateModel(1000.0, 1000f, 10f)
        model.playheadT = 500.0
        val slotW = 100f
        val planner = ThumbnailSlotPlanner(slotWidthPx = slotW)
        val slots = planner.plan(model, visibleOnly = true).toList()
        require(slots.size >= 2)
        val a = slots[0]
        val b = slots[1]
        val aRight = FilmstripSlotGeometry.slotRight(model, a.tCenter, slotW)
        val bLeft = FilmstripSlotGeometry.slotLeft(model, b.tCenter, slotW)
        // 槽中心间距 = slotDuration*density = slotW → 相邻外框贴合不重叠
        assertEquals(aRight, bLeft, 0.5f)
    }
}
