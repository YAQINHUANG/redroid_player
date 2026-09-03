package `is`.xyz.mpv.timeline

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TimelineRenderModeTest {

    @Test
    fun defaultCanvas_isTheSafeRenderer() {
        val resolution = TimelineRenderMode.CANVAS_A.resolve()

        assertEquals(TimelineActualRenderer.CANVAS_A, resolution.actualRenderer)
        assertTrue(resolution.drawContent)
        assertTrue(resolution.keepLayout)
        assertTrue(resolution.continuousFrameCallbackAllowed)
    }

    @Test
    fun fixedOff_keepsLayout_andDisablesContentAndContinuousFrames() {
        val resolution = TimelineRenderMode.RENDER_OFF_FIXED_LAYOUT.resolve()

        assertEquals(TimelineActualRenderer.OFF_FIXED_LAYOUT, resolution.actualRenderer)
        assertFalse(resolution.drawContent)
        assertTrue(resolution.keepLayout)
        assertFalse(resolution.continuousFrameCallbackAllowed)
    }

    @Test
    fun productOff_gone_doesNotKeepLayout() {
        val resolution = TimelineRenderMode.PRODUCT_OFF_GONE.resolve()

        assertEquals(TimelineActualRenderer.OFF_GONE, resolution.actualRenderer)
        assertFalse(resolution.drawContent)
        assertFalse(resolution.keepLayout)
        assertFalse(resolution.continuousFrameCallbackAllowed)
    }

    @Test
    fun renderNodeRequest_isUnavailable_andFallsBackToCanvasImplementation() {
        val resolution = TimelineRenderMode.RENDERNODE_B.resolve()

        assertEquals(TimelineActualRenderer.RENDERNODE_B_UNAVAILABLE, resolution.actualRenderer)
        assertTrue(resolution.drawContent)
        assertTrue(resolution.keepLayout)
        assertTrue(resolution.continuousFrameCallbackAllowed)
    }
}
