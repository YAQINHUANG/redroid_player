package `is`.xyz.mpv.timeline

import org.junit.Assert.assertTrue
import org.junit.Test

/** H-4X-A：绘制路径无论是否缩放都必须 visibleOnly，避免每帧规划 3 屏槽位。 */
class FilmstripDrawPlanTest {

    @Test
    fun visibleOnlyForDraw_trueDuringDensityGesture() {
        assertTrue(FilmstripDrawPlan.visibleOnlyForDraw(densityGestureActive = true))
    }

    @Test
    fun visibleOnlyForDraw_trueDuringNormalPlayback() {
        assertTrue(FilmstripDrawPlan.visibleOnlyForDraw(densityGestureActive = false))
    }
}
