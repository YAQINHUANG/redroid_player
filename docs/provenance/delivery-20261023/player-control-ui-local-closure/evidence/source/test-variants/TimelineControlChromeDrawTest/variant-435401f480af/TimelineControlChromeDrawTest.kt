package `is`.xyz.mpv.timeline

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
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
                rects.none { it.alpha > 0 && it.style == Paint.Style.FILL &&
                    it.bounds.left <= 0f && it.bounds.right >= width.toFloat() && it.bounds.height() > 1f })
        }
    }

    private data class RectCall(val bounds: RectF, val alpha: Int, val style: Paint.Style)

    private class RecordingCanvas(width: Int, height: Int) :
        Canvas(Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)) {
        val rects = mutableListOf<RectCall>()
        override fun drawRect(left: Float, top: Float, right: Float, bottom: Float, paint: Paint) {
            rects.add(RectCall(RectF(left, top, right, bottom), paint.alpha, paint.style))
        }
        override fun drawRect(rect: RectF, paint: Paint) {
            rects.add(RectCall(RectF(rect), paint.alpha, paint.style))
        }
    }
}
