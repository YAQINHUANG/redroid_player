package `is`.xyz.mpv.timeline

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * 胶片槽位绘制几何：像素宽必须与 [ThumbnailSlotPlanner.slotWidthPx] 一致，
 * 密度变化只改槽时长，不改槽像素宽；槽内容区固定 9:16。
 */
class FilmstripSlotGeometryTest {

    @Test
    fun slotAspect_is9to16_andHeightDerivedFromWidth() {
        assertEquals(9f, FilmstripSlotGeometry.ASPECT_WIDTH, 0.001f)
        assertEquals(16f, FilmstripSlotGeometry.ASPECT_HEIGHT, 0.001f)
        val w = FilmstripSlotGeometry.DEFAULT_SLOT_WIDTH_DP
        val h = FilmstripSlotGeometry.DEFAULT_SLOT_HEIGHT_DP
        assertEquals(w * 16f / 9f, h, 0.001f)
        assertEquals(48f * 16f / 9f, FilmstripSlotGeometry.slotHeightPx(48f), 0.001f)
    }

    @Test
    fun slotContentRect_keeps9x16_evenWhenFilmBandIsFlat() {
        // 旧迷你条胶片带约 28px 高、槽宽 48 → 若拉满带高会成扁长方形；契约要求仍画 9:16。
        val slotW = 48f
        val rect = FilmstripSlotGeometry.slotContentRect(
            left = 10f,
            filmTop = 16f,
            filmBottom = 44f, // 仅 28px 高（旧 44dp 迷你条）
            slotWidthPx = slotW,
            gapPx = 1f,
            padPx = 2f
        )
        val contentW = rect.width
        val contentH = rect.height
        assertEquals(slotW - 1f, contentW, 0.01f)
        assertEquals(FilmstripSlotGeometry.slotHeightPx(slotW), contentH, 0.01f)
        assertAspectClose(9f, 16f, contentW + 1f, contentH) // 含 gap 的名义槽宽:高 = 9:16
    }

    @Test
    fun slotContentRect_centersInTallFilmBand() {
        val slotW = 48f
        val slotH = FilmstripSlotGeometry.slotHeightPx(slotW)
        val rect = FilmstripSlotGeometry.slotContentRect(
            left = 0f,
            filmTop = 0f,
            filmBottom = 200f,
            slotWidthPx = slotW,
            gapPx = 0f
        )
        assertEquals(slotH, rect.height, 0.01f)
        assertEquals((200f - slotH) / 2f, rect.top, 0.01f)
    }

    @Test
    fun stripHeights_coverRulerPadAndNineSixteenSlot() {
        val slotH = FilmstripSlotGeometry.DEFAULT_SLOT_HEIGHT_DP
        val pad = FilmstripSlotGeometry.FILM_VERTICAL_PAD_DP
        assertEquals(
            FilmstripSlotGeometry.MINI_RULER_HEIGHT_DP + pad * 2f + slotH,
            FilmstripSlotGeometry.miniStripHeightDp(),
            0.001f
        )
        assertEquals(
            FilmstripSlotGeometry.DETAIL_RULER_HEIGHT_DP + pad * 2f + slotH,
            FilmstripSlotGeometry.detailStripHeightDp(),
            0.001f
        )
        // 相对旧迷你 44dp / 详情 168dp：迷你应变高，详情可随 9:16 收紧
        assertTrue(FilmstripSlotGeometry.miniStripHeightDp() > 44f)
        assertTrue(FilmstripSlotGeometry.detailStripHeightDp() < 168f)
    }

    @Test
    fun defaultSlotWidthDp_is48_narrowerThanLegacy72() {
        assertEquals(48f, FilmstripSlotGeometry.DEFAULT_SLOT_WIDTH_DP, 0.001f)
        assertTrue(FilmstripSlotGeometry.DEFAULT_SLOT_WIDTH_DP < 72f)
        // @1x 回退 px 与 dp 数值对齐，保证 Strip/Controller/Planner 同源
        assertEquals(
            FilmstripSlotGeometry.DEFAULT_SLOT_WIDTH_DP,
            ThumbnailSlotPlanner.DEFAULT_SLOT_WIDTH_PX,
            0.001f
        )
    }

    private fun assertAspectClose(aw: Float, ah: Float, w: Float, h: Float, tol: Float = 0.02f) {
        val target = aw / ah
        val actual = w / h
        assertTrue("aspect $actual !~ $target", abs(target - actual) <= tol)
    }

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
        val planner = ThumbnailSlotPlanner(slotWidthPx = 48f)
        assertEquals(48f, FilmstripSlotGeometry.slotWidthPx(planner), 0.001f)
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
