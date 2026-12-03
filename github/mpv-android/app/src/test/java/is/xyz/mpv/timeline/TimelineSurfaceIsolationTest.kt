package `is`.xyz.mpv.timeline

import android.view.LayoutInflater
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import androidx.test.core.app.ApplicationProvider
import `is`.xyz.mpv.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Host 结构隔离证据；不伪造真实 SurfaceFlinger 或目标设备 composition。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TimelineSurfaceIsolationTest {

    @Test
    fun fixedOff_preservesRootTreeAndMainSurfaceGeometry() {
        val root = inflatePlayer()
        layout(root)

        val player = root.findViewById<View>(R.id.player)
        val mini = root.findViewById<TimelineStripView>(R.id.timelineMiniStrip)
        val detail = root.findViewById<TimelineStripView>(R.id.timelineDetailStrip)
        assertTrue(player is SurfaceView)

        val canvasTree = treeFingerprint(root)
        val canvasPlayer = surfaceFingerprint(player)
        val canvasMini = mini.layoutFingerprintForTest
        val canvasDetail = detail.layoutFingerprintForTest
        println("HOST_CANVAS_PLAYER=$canvasPlayer")
        println("HOST_CANVAS_MINI_LAYOUT=$canvasMini")
        println("HOST_CANVAS_DETAIL_LAYOUT=$canvasDetail")
        println("HOST_CANVAS_TREE_LENGTH=${canvasTree.length}")

        mini.setRenderMode(TimelineRenderMode.RENDER_OFF_FIXED_LAYOUT)
        detail.setRenderMode(TimelineRenderMode.RENDER_OFF_FIXED_LAYOUT)
        layout(root)

        assertEquals(canvasTree, treeFingerprint(root))
        assertEquals(canvasPlayer, surfaceFingerprint(player))
        assertEquals(canvasMini, mini.layoutFingerprintForTest)
        assertEquals(canvasDetail, detail.layoutFingerprintForTest)
        assertEquals(View.VISIBLE, mini.visibility)
        assertEquals(View.GONE, root.findViewById<View>(R.id.timelineDetailRoot).visibility)
        println("HOST_FIXED_PLAYER=${surfaceFingerprint(player)}")
        println("HOST_FIXED_MINI_LAYOUT=${mini.layoutFingerprintForTest}")
    }

    @Test
    fun productOffGone_hidesTimelineWithoutChangingMainSurfaceGeometry() {
        val root = inflatePlayer()
        layout(root)

        val player = root.findViewById<View>(R.id.player)
        val mini = root.findViewById<TimelineStripView>(R.id.timelineMiniStrip)
        val detail = root.findViewById<TimelineStripView>(R.id.timelineDetailStrip)
        val canvasPlayer = surfaceFingerprint(player)

        mini.setRenderMode(TimelineRenderMode.PRODUCT_OFF_GONE)
        detail.setRenderMode(TimelineRenderMode.PRODUCT_OFF_GONE)
        layout(root)

        assertEquals(canvasPlayer, surfaceFingerprint(player))
        assertEquals(View.GONE, mini.visibility)
        assertEquals(View.GONE, detail.visibility)
        println("HOST_PRODUCT_OFF_PLAYER=${surfaceFingerprint(player)}")
        println("HOST_PRODUCT_OFF_MINI_VISIBILITY=${mini.visibility}")
        println("HOST_PRODUCT_OFF_DETAIL_VISIBILITY=${detail.visibility}")
    }

    private fun inflatePlayer(): ViewGroup = LayoutInflater.from(
        ApplicationProvider.getApplicationContext()
    ).inflate(R.layout.player, null, false) as ViewGroup

    private fun layout(root: ViewGroup) {
        val width = 1920
        val height = 1080
        root.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY),
        )
        root.layout(0, 0, width, height)
    }

    private fun surfaceFingerprint(view: View): String = listOf(
        view.javaClass.name,
        view.id,
        view.left,
        view.top,
        view.right,
        view.bottom,
        view.measuredWidth,
        view.measuredHeight,
        view.visibility,
        view.translationX,
        view.translationY,
        view.z,
        view.elevation,
    ).joinToString("|")

    private fun treeFingerprint(view: View): String = buildString {
        append(surfaceFingerprint(view))
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) {
                append('[').append(index).append(':')
                append(treeFingerprint(view.getChildAt(index)))
                append(']')
            }
        }
    }
}
