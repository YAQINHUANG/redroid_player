package `is`.xyz.mpv.timeline

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 观察实际 View.draw 调用，不将 Canvas 命令当作设备合成结果。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TimelineControlChromeDrawTest {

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
    private data class TextCall(val text: String, val x: Float, val y: Float, val paint: PaintCall)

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
            texts.add(TextCall(text, x, y, capture(paint)))
        }
        override fun drawLine(startX: Float, startY: Float, stopX: Float, stopY: Float, paint: Paint) {
            lines.add(RectF(startX, startY, stopX, stopY) to capture(paint))
        }
    }
}
