package `is`.xyz.mpv.player

import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.test.core.app.ApplicationProvider
import `is`.xyz.mpv.R
import `is`.xyz.mpv.databinding.PlayerBinding
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 只观察真实未挂载布局；不启动播放器或 Native Surface。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlayerControlLayoutTest {

    @Test
    fun normalTimeline_isLastActualRowBelowSeekContainer() {
        val binding = inflatePlayer()
        measure(binding.root, 360, 800)
        val controls = binding.bottomControls
        val mini = binding.timelineMiniStrip
        val seek = binding.seekContainer
        assertFalse("布局证据不得启动实际 Surface", binding.player.isAttachedToWindow)
        assertTrue("控制区必须完成真实测量", controls.measuredHeight > 0)
        println("UI_NORMAL_BOUNDS=" + listOf(controls, binding.botRow5, seek, mini).joinToString { bounds(it) })
        assertEquals("普通时间线必须是最后一个实际控件行", mini,
            controls.getChildAt(controls.childCount - 1))
        assertTrue("时间线应位于 seek 下方", mini.top >= seek.bottom)
    }

    @Test
    fun normalControls_measuredHeightFitsCompactBudget() {
        val binding = inflatePlayer()
        measure(binding.root, 360, 800)
        val density = binding.root.resources.displayMetrics.density
        val controls = binding.bottomControls
        val seekHeight = binding.seekContainer.measuredHeight
        val budget = 132f * density + seekHeight
        println("UI_COMPACT_HEIGHT actual=${controls.measuredHeight} seek=$seekHeight budget=$budget density=$density fontScale=${binding.root.resources.configuration.fontScale}")
        assertTrue("普通控制区实测高度不得超过 132dp 加实际 seek 高：actual=${controls.measuredHeight} budget=$budget",
            controls.measuredHeight <= budget + 1f)
    }

    private fun inflatePlayer(): PlayerBinding {
        val context = ContextThemeWrapper(ApplicationProvider.getApplicationContext(), R.style.AppTheme_Player)
        return PlayerBinding.inflate(LayoutInflater.from(context))
    }

    private fun measure(root: ViewGroup, widthDp: Int, heightDp: Int) {
        val density = root.resources.displayMetrics.density
        val width = (widthDp * density + 0.5f).toInt()
        val height = (heightDp * density + 0.5f).toInt()
        root.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
        root.layout(0, 0, width, height)
    }

    private fun bounds(view: View): String = "${view.resources.getResourceEntryName(view.id)}:${view.left},${view.top},${view.right},${view.bottom}"
}
