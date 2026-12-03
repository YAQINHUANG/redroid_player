package `is`.xyz.mpv.timeline

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import `is`.xyz.mpv.player.PlayerControlHarness

/** 观察实际 View.draw 调用，不将 Canvas 命令当作设备合成结果。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TimelineControlChromeDrawTest {

    @Test
    fun actualStrip_emptyNeighborsStayTransparent_bitmapFitAndLocalInformationRemain() {
        for (mini in listOf(true, false)) for ((sourceWidth, sourceHeight) in listOf(160 to 90, 90 to 160)) {
            PlayerControlHarness().use { f ->
                f.show()
                if (!mini) f.openDetail()
                val view = if (mini) f.binding.timelineMiniStrip else f.binding.timelineDetailStrip
                val d = view.resources.displayMetrics.density
                val rulerHeight = (if (mini) 16f else 30f) * d
                val empty = RecordingCanvas(view.width, view.height)
                view.draw(empty)
                assertTrue("空槽与 gap 不能涂胶片底", empty.rects.none { it.paint.colorAlpha > 0 && it.bounds.top >= rulerHeight })
                assertTrue("必须仍绘制白色刻度", empty.lines.any { (_, p) ->
                    p.colorAlpha > 0 && Color.red(p.color) >= 220 && Color.green(p.color) >= 220 && Color.blue(p.color) >= 220 })
                assertTrue("必须仍绘制红色播放头", empty.lines.any { (_, p) ->
                    p.colorAlpha > 0 && Color.red(p.color) > Color.green(p.color) && Color.red(p.color) > Color.blue(p.color) })
                assertTrue("必须仍绘制实际信息文字", empty.texts.isNotEmpty())
                assertTrue("文字必须有局部可读底", empty.roundRects.isNotEmpty())
                val maxTextWidth = empty.texts.maxOf { it.width }
                for (call in empty.roundRects) {
                    assertTrue("局部信息底不能扩成整栏", call.bounds.width() <= maxTextWidth + 24f * d)
                    assertTrue("文字底必须局限于标尺信息带", call.bounds.top >= -1f && call.bounds.bottom <= rulerHeight + 1f)
                }
                val model = view.model!!
                val planner = ThumbnailSlotPlanner(d * FilmstripSlotGeometry.DEFAULT_SLOT_WIDTH_DP)
                assertEquals("48dp 槽宽不能改变", 48f * d, planner.slotWidthPx, 0.01f)
                val bucket = planner.bucketFor(model, model.playheadT)
                val bitmap = Bitmap.createBitmap(sourceWidth, sourceHeight, Bitmap.Config.ARGB_8888)
                view.setSlotBitmaps(mapOf(bucket to bitmap))
                val canvas = RecordingCanvas(view.width, view.height)
                val media = f.mediaCounts()
                view.draw(canvas)
                assertEquals("真实目标桶只画一张图片", 1, canvas.bitmaps.size)
                val call = canvas.bitmaps.single()
                assertTrue(call.bitmap === bitmap)
                assertEquals("实际贴图必须保持宽高比", sourceWidth.toFloat() / sourceHeight,
                    call.bounds.width() / call.bounds.height(), 0.001f)
                val backs = canvas.rects.filter { it.paint.colorAlpha > 0 && it.bounds.top >= rulerHeight }
                assertEquals("只允许有图槽保必要 letterbox 底，空邻槽不能涂底", 1, backs.size)
                assertTrue(backs.single().bounds.contains(call.bounds))
                assertTrue(backs.single().bounds.width() <= 48f * d)
                assertEquals(48f * d, backs.single().bounds.height(), 1f)
                repeat(10) { view.draw(RecordingCanvas(view.width, view.height)) }
                assertEquals("重复真实 draw 不得新增媒体命令或抽帧", media, f.mediaCounts())
                assertFalse(bitmap.isRecycled)
            }
        }
    }

    @Test
    fun miniAndDetail_actualDrawDoesNotPaintFullWidthBlankBackground() {
        val control = RecordingCanvas(10, 10)
        val knownColor = Color.argb(173, 21, 22, 23)
        control.drawRect(1f, 2f, 8f, 9f, Paint().apply { color = knownColor })
        assertEquals("记录器必须实际读到 Paint 中的 ARGB", knownColor, control.rects.single().paint.color)
        assertEquals("非零 alpha 正控制必须可观察", 173, control.rects.single().paint.colorAlpha)
        val observed = listOf(true, false).map { mini ->
            val view = TimelineStripView(ApplicationProvider.getApplicationContext()).apply {
                miniMode = mini
                bindModel(TimelineCoordinateModel(120.0, 800f, 40f).apply { playheadT = 12.0 })
                layout(0, 0, 800, if (mini) 68 else 82)
            }
            val canvas = RecordingCanvas(view.width, view.height)
            view.draw(canvas)
            assertEquals("必须实际进入生产绘制路径", 1, view.contentDrawCountForTest)
            println("UI_DRAW mini=$mini width=${view.width} height=${view.height} rects=${canvas.rects}")
            view.width to canvas.rects.toList()
        }
        for ((width, rects) in observed) {
            assertTrue("时间线非信息背景不得整幅涂色，实际 drawRect=$rects",
                rects.none { it.paint.colorAlpha > 0 &&
                    it.bounds.left <= 0f && it.bounds.right >= width.toFloat() && it.bounds.height() > 1f })
        }
    }

    private data class PaintCall(val color: Int, val rawAlphaGetter: Int) {
        // Legacy ShadowPaint 的 getAlpha 与 ARGB 独立；保留原 getter，不从源码回填颜色。
        val colorAlpha: Int get() = Color.alpha(color)
    }
    private data class RectCall(val bounds: RectF, val paint: PaintCall)
    private data class BitmapCall(val bitmap: Bitmap, val bounds: RectF)
    private data class TextCall(val text: String, val x: Float, val y: Float, val width: Float, val paint: PaintCall)

    private class RecordingCanvas(width: Int, height: Int) :
        Canvas(Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)) {
        val rects = mutableListOf<RectCall>()
        val roundRects = mutableListOf<RectCall>()
        val bitmaps = mutableListOf<BitmapCall>()
        val texts = mutableListOf<TextCall>()
        val lines = mutableListOf<Pair<RectF, PaintCall>>()
        private fun capture(paint: Paint) = PaintCall(paint.color, paint.alpha)
        override fun drawRect(left: Float, top: Float, right: Float, bottom: Float, paint: Paint) {
            rects.add(RectCall(RectF(left, top, right, bottom), capture(paint)))
        }
        override fun drawRect(rect: RectF, paint: Paint) {
            rects.add(RectCall(RectF(rect), capture(paint)))
        }
        override fun drawRoundRect(rect: RectF, rx: Float, ry: Float, paint: Paint) {
            roundRects.add(RectCall(RectF(rect), capture(paint)))
        }
        override fun drawBitmap(bitmap: Bitmap, src: Rect?, dst: RectF, paint: Paint?) {
            bitmaps.add(BitmapCall(bitmap, RectF(dst)))
        }
        override fun drawText(text: String, x: Float, y: Float, paint: Paint) {
            texts.add(TextCall(text, x, y, paint.measureText(text), capture(paint)))
        }
        override fun drawLine(startX: Float, startY: Float, stopX: Float, stopY: Float, paint: Paint) {
            lines.add(RectF(startX, startY, stopX, stopY) to capture(paint))
        }
    }
}
