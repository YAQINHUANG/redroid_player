package `is`.xyz.mpv.player

import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.content.res.Configuration
import android.graphics.Rect
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import androidx.test.core.app.ApplicationProvider
import `is`.xyz.mpv.R
import `is`.xyz.mpv.databinding.PlayerBinding
import `is`.xyz.mpv.timeline.TimelineRenderMode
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
    fun actualPresentation_allViewportFontInsetAndMarginCases_keepGeometryAndSurface() {
        for (font in listOf(1f, 1.3f)) for ((width, height) in listOf(360 to 800, 800 to 360, 320 to 640)) {
            for (atBottom in listOf(true, false)) for (withInsets in listOf(false, true)) {
                PlayerControlHarness(font).use { f ->
                    val binding = f.binding
                    val d = binding.root.resources.displayMetrics.density
                    fun px(dp: Int) = (dp * d + 0.5f).toInt()
                    f.set("controlsAtBottom", atBottom)
                    f.activity.onConfigurationChanged(Configuration(f.activity.resources.configuration).apply {
                        orientation = if (width > height) Configuration.ORIENTATION_LANDSCAPE else Configuration.ORIENTATION_PORTRAIT
                    })
                    val margins = binding.outside.layoutParams as ViewGroup.MarginLayoutParams
                    if (withInsets) margins.setMargins(px(4), px(8), px(4), px(16))
                    binding.outside.layoutParams = margins
                    binding.titleTxt.text = "用于窄屏和大字体布局的很长视频标题.mkv"
                    binding.topTimeTxt.text = "00:00:12 / 00:02:00"
                    binding.deleteBtn.visibility = View.VISIBLE
                    f.measure(width, height)
                    val surface = surfaceFingerprint(binding.player)
                    f.show()
                    f.assertNormal()
                    for (view in listOf(binding.topBar, binding.bottomControls, binding.timelineDetailRoot,
                        binding.timelineMiniStrip, binding.timelineDetailStrip)) {
                        val background = view.background
                        assertTrue("非信息外框必须透明 $width/$height font=$font id=${view.id}",
                            background == null || background is ColorDrawable && Color.alpha(background.color) == 0)
                    }
                    f.measure(width, height)
                    val tag = "$width/$height font=$font bottom=$atBottom insets=$withInsets"
                    println("UI_GEOMETRY $tag normal=${binding.bottomControls.measuredHeight} seek=${binding.seekContainer.measuredHeight} surface=$surface")
                    assertTrue("紧凑高度必须来自实际测量 $tag", binding.bottomControls.measuredHeight <= px(132) + binding.seekContainer.measuredHeight + 1)
                    assertEquals(binding.timelineMiniStrip, binding.bottomControls.getChildAt(binding.bottomControls.childCount - 1))
                    assertTrue(binding.timelineMiniStrip.top >= binding.seekContainer.bottom)
                    assertEquals(px(68), binding.timelineMiniStrip.measuredHeight)
                    assertButtonBounds(f, binding.botRow5, tag)
                    assertButtonBounds(f, binding.topBar, tag)
                    assertEquals(surface, surfaceFingerprint(binding.player))
                    binding.seekBubble.text = "00:00:12"
                    binding.seekBubble.visibility = View.VISIBLE
                    f.measure(width, height)
                    assertTrue("气泡不得增加常驻行 $tag", binding.bottomControls.measuredHeight <= px(132) + binding.seekContainer.measuredHeight + 1)
                    assertEquals(surface, surfaceFingerprint(binding.player))
                    binding.seekBubble.visibility = View.GONE
                    f.openDetail()
                    f.assertDetail()
                    f.measure(width, height)
                    assertEquals(px(82), binding.timelineDetailStrip.measuredHeight)
                    assertTrue(binding.timelineDetailClose.measuredHeight >= px(48))
                    assertTrue(binding.timelineDetailClose.measuredWidth >= px(48))
                    val detail = f.bounds(binding.timelineDetailRoot)
                    val close = f.bounds(binding.timelineDetailClose)
                    assertTrue("关闭按钮不能溢出详情 $tag", detail.contains(close))
                    val strip = f.bounds(binding.timelineDetailStrip)
                    assertTrue("详情条带不能超出面板 $tag", detail.contains(strip))
                    assertEquals(surface, surfaceFingerprint(binding.player))
                    f.hide()
                    f.assertHidden()
                    assertEquals(surface, surfaceFingerprint(binding.player))
                    f.show()
                    f.assertDetail()
                    f.controller.setTimelineRenderMode(TimelineRenderMode.PRODUCT_OFF_GONE)
                    f.closeDetail()
                    f.assertNormal(miniGone = true)
                    assertEquals(surface, surfaceFingerprint(binding.player))
                }
            }
        }
    }

    private fun assertButtonBounds(f: PlayerControlHarness, group: ViewGroup, tag: String) {
        val d = group.resources.displayMetrics.density
        val targets = (0 until group.childCount).map { group.getChildAt(it) }
            .filter { it.visibility == View.VISIBLE && it.isFocusable }
        if (group === f.binding.botRow5) assertEquals("全部五个控制目标必须保留 $tag", 5, targets.size)
        assertTrue("必须测到真实按钮正控制 $tag", targets.isNotEmpty())
        for (view in targets) {
            assertTrue("按钮实际宽度至少48dp id=${view.id} $tag", view.measuredWidth + 1f >= 48f * d)
            assertTrue("按钮实际高度至少48dp id=${view.id} $tag", view.measuredHeight + 1f >= 48f * d)
            assertTrue("按钮不得溢出父容器 id=${view.id} $tag", view.left >= 0 && view.right <= group.width && view.top >= 0 && view.bottom <= group.height)
        }
        for (i in targets.indices) for (j in i + 1 until targets.size) {
            val a = f.bounds(targets[i])
            val b = f.bounds(targets[j])
            assertFalse("按钮点击矩形不得重叠 $tag", Rect.intersects(a, b))
        }
    }

    private fun surfaceFingerprint(view: View): String = listOf(view.javaClass.name, view.id,
        view.left, view.top, view.right, view.bottom, view.visibility, view.translationX,
        view.translationY, view.z, view.elevation).joinToString("|")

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
