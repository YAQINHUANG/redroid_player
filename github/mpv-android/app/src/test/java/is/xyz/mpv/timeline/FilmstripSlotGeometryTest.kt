package `is`.xyz.mpv.timeline

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * 胶片槽位绘制几何：像素宽必须与 [ThumbnailSlotPlanner.slotWidthPx] 一致；
 * 槽内容区固定 1:1，迷你/详情条高与槽高同源。
 */
class FilmstripSlotGeometryTest {

    @Test
    fun contentAspect_isFixedOneToOne_andHeightEqualsWidth() {
        assertEquals(1f, FilmstripSlotGeometry.ASPECT_WIDTH, 0.001f)
        assertEquals(1f, FilmstripSlotGeometry.ASPECT_HEIGHT, 0.001f)
        assertEquals(1f, FilmstripSlotGeometry.DEFAULT_CONTENT_ASPECT, 0.001f)
        assertEquals(1f, FilmstripSlotGeometry.contentAspect(), 0.001f)
        val w = FilmstripSlotGeometry.DEFAULT_SLOT_WIDTH_DP
        val h = FilmstripSlotGeometry.DEFAULT_SLOT_HEIGHT_DP
        assertEquals(w, h, 0.001f)
        assertEquals(48f, FilmstripSlotGeometry.slotHeightPx(48f), 0.001f)
    }

    @Test
    fun slotContentRect_keepsOneToOne_evenWhenFilmBandIsFlat() {
        val slotW = 48f
        val rect = FilmstripSlotGeometry.slotContentRect(
            left = 10f,
            filmTop = 16f,
            filmBottom = 44f,
            slotWidthPx = slotW,
            gapPx = 1f,
            padPx = 2f
        )
        val contentW = rect.width
        val contentH = rect.height
        assertEquals(slotW - 1f, contentW, 0.01f)
        // 带宽不足时钳高，但名义槽高仍为 1:1
        assertTrue(contentH <= FilmstripSlotGeometry.slotHeightPx(slotW) + 0.01f)
        assertEquals(48f, FilmstripSlotGeometry.slotHeightPx(slotW), 0.01f)
    }

    @Test
    fun playheadBadge_staysInsideRuler_doesNotCoverFilm() {
        val mini = FilmstripSlotGeometry.playheadBadgeLayout(miniMode = true)
        val detail = FilmstripSlotGeometry.playheadBadgeLayout(miniMode = false)
        assertTrue(mini.topDp + mini.heightDp <= FilmstripSlotGeometry.MINI_RULER_HEIGHT_DP + 0.01f)
        assertTrue(detail.topDp + detail.heightDp <= FilmstripSlotGeometry.DETAIL_RULER_HEIGHT_DP + 0.01f)
        assertTrue(mini.topDp >= 0f)
        assertTrue(detail.topDp >= 0f)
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
        assertAspectClose(1f, 1f, rect.width, rect.height)
    }

    @Test
    fun stripHeights_coverRulerPadAndOneToOneSlot() {
        val slotH = FilmstripSlotGeometry.DEFAULT_SLOT_HEIGHT_DP
        val pad = FilmstripSlotGeometry.FILM_VERTICAL_PAD_DP
        assertEquals(48f, slotH, 0.001f)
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
        assertEquals(68f, FilmstripSlotGeometry.miniStripHeightDp(), 0.001f)
        assertEquals(82f, FilmstripSlotGeometry.detailStripHeightDp(), 0.001f)
        assertTrue(
            FilmstripSlotGeometry.detailStripHeightDp() >
                FilmstripSlotGeometry.miniStripHeightDp()
        )
    }

    @Test
    fun defaultSlotWidthDp_is48_narrowerThanLegacy72() {
        assertEquals(48f, FilmstripSlotGeometry.DEFAULT_SLOT_WIDTH_DP, 0.001f)
        assertTrue(FilmstripSlotGeometry.DEFAULT_SLOT_WIDTH_DP < 72f)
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
        assertEquals(aRight, bLeft, 0.5f)
    }
}
