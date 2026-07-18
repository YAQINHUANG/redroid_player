package `is`.xyz.mpv.timeline

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.RelativeLayout
import androidx.test.core.app.ApplicationProvider
import `is`.xyz.mpv.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Task 4：详情时间线为底部 wrap_content 面板；删除全屏遮罩与静态预览区。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TimelineDetailLayoutTest {

    @Test
    fun detailRoot_isBottomWrapContentPanel_withoutOverlayOrStaticPreview() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val pkg = context.packageName
        assertEquals(
            "不得保留全屏黑色 Scrub 遮罩 id",
            0,
            context.resources.getIdentifier("timelineScrubOverlay", "id", pkg)
        )
        assertEquals(
            "不得保留详情静态预览 ImageView id",
            0,
            context.resources.getIdentifier("timelineDetailPreview", "id", pkg)
        )

        val root = LayoutInflater.from(context).inflate(R.layout.player, null) as ViewGroup
        val detail = root.findViewById<View>(R.id.timelineDetailRoot)
        assertNotNull(detail)
        val lp = detail.layoutParams as RelativeLayout.LayoutParams
        assertEquals(ViewGroup.LayoutParams.WRAP_CONTENT, lp.height)
        assertTrue(
            "详情根节点必须贴底，避免遮住真实 Surface",
            lp.rules[RelativeLayout.ALIGN_PARENT_BOTTOM] == RelativeLayout.TRUE
        )
        assertNotNull(root.findViewById(R.id.timelineDetailStrip))
        assertNotNull(root.findViewById(R.id.timelineDetailHud))
        assertNotNull(root.findViewById(R.id.timelineDetailClose))
    }
}
