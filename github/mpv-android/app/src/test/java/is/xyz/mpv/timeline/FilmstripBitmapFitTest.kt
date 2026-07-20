package `is`.xyz.mpv.timeline

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * 胶片缩略图缩放契约：保持源宽高比（fitInside / fitCenter），禁止 stretch 填满。
 */
class FilmstripBitmapFitTest {

    @Test
    fun fitInside_16x9_fillsMaxBounds() {
        val size = FilmstripBitmapFit.fitInsideSize(1920, 1080, 160, 90)
        assertEquals(160, size.width)
        assertEquals(90, size.height)
    }

    @Test
    fun fitInside_4x3_doesNotStretchTo160x90() {
        val size = FilmstripBitmapFit.fitInsideSize(1440, 1080, 160, 90)
        assertEquals(120, size.width)
        assertEquals(90, size.height)
        assertAspectPreserved(1440, 1080, size.width, size.height)
    }

    @Test
    fun fitInside_portrait_pillarboxBounds() {
        val size = FilmstripBitmapFit.fitInsideSize(1080, 1920, 160, 90)
        assertEquals(50, size.width) // 1080/1920 * 90 ≈ 50.6 → 50
        assertEquals(90, size.height)
        assertAspectPreserved(1080, 1920, size.width, size.height, tol = 0.03f)
    }

    @Test
    fun fitCenter_wideSrc_inTallSlot_letterboxes() {
        // 16:9 源放入接近正方形的槽 → 上下留白
        val dst = FilmstripBitmapFit.fitCenter(
            srcW = 160, srcH = 90,
            dstLeft = 0f, dstTop = 0f, dstRight = 100f, dstBottom = 100f
        )
        assertEquals(0f, dst.left, 0.01f)
        assertEquals(100f, dst.right, 0.01f)
        assertTrue(dst.top > 0f)
        assertTrue(dst.bottom < 100f)
        assertAspectPreserved(160, 90, dst.width, dst.height)
    }

    @Test
    fun fitCenter_tallSrc_inWideSlot_pillarboxes() {
        val dst = FilmstripBitmapFit.fitCenter(
            srcW = 90, srcH = 160,
            dstLeft = 0f, dstTop = 0f, dstRight = 100f, dstBottom = 50f
        )
        assertEquals(0f, dst.top, 0.01f)
        assertEquals(50f, dst.bottom, 0.01f)
        assertTrue(dst.left > 0f)
        assertTrue(dst.right < 100f)
        assertAspectPreserved(90, 160, dst.width, dst.height)
    }

    @Test
    fun fitCenter_neverExceedsDestination() {
        val dst = FilmstripBitmapFit.fitCenter(
            srcW = 400, srcH = 300,
            dstLeft = 10f, dstTop = 20f, dstRight = 110f, dstBottom = 80f
        )
        assertTrue(dst.left >= 10f - 0.01f)
        assertTrue(dst.top >= 20f - 0.01f)
        assertTrue(dst.right <= 110f + 0.01f)
        assertTrue(dst.bottom <= 80f + 0.01f)
    }

    @Test
    fun fitCenter_landscapeSrc_inOneToOneSlot_letterboxes_noStretch() {
        // 播放区/详情共用：16:9 源放入固定 1:1 槽 → 左右贴边、上下留白，宽高比不变
        val slotW = 48f
        val slotH = FilmstripSlotGeometry.slotHeightPx(slotW)
        assertEquals(slotW, slotH, 0.01f)
        val dst = FilmstripBitmapFit.fitCenter(
            srcW = 160, srcH = 90,
            dstLeft = 0f, dstTop = 0f, dstRight = slotW, dstBottom = slotH
        )
        assertEquals(0f, dst.left, 0.01f)
        assertEquals(slotW, dst.right, 0.01f)
        assertTrue(dst.top > 0f)
        assertTrue(dst.bottom < slotH)
        assertAspectPreserved(160, 90, dst.width, dst.height)
    }

    @Test
    fun fitCenter_intoFlatLegacyMiniBand_wouldStretch_ifFilled_butFitDoesNot() {
        // 对照：若把 16:9 源强行画进旧迷你胶片带 48×28，FIT_XY 会变形；fitCenter 仍保比例
        val dst = FilmstripBitmapFit.fitCenter(
            srcW = 160, srcH = 90,
            dstLeft = 0f, dstTop = 0f, dstRight = 48f, dstBottom = 28f
        )
        assertAspectPreserved(160, 90, dst.width, dst.height)
        assertTrue(dst.height <= 28f + 0.01f)
        assertTrue(dst.width <= 48f + 0.01f)
    }

    private fun assertAspectPreserved(
        srcW: Int,
        srcH: Int,
        outW: Number,
        outH: Number,
        tol: Float = 0.02f
    ) {
        val srcAspect = srcW.toFloat() / srcH
        val outAspect = outW.toFloat() / outH.toFloat()
        assertTrue(
            "aspect stretched: src=$srcAspect out=$outAspect",
            abs(srcAspect - outAspect) <= tol
        )
    }
}
