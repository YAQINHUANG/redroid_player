package `is`.xyz.mpv.player

import android.view.ContextThemeWrapper
import android.view.View
import androidx.test.core.app.ApplicationProvider
import `is`.xyz.mpv.R
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** V1.6 SubtitlePanel 原型行内前缀 + V3.5 蓝选中态测试。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SubtitlePanelPrototypeTest {

    private lateinit var context: android.content.Context
    private lateinit var panel: SubtitlePanel
    private var lastSelectedSid: Int? = null

    @Before
    fun setUp() {
        // 应用 AppTheme，以解析 ?attr/selectableItemBackgroundBorderless
        val appCtx = ApplicationProvider.getApplicationContext<android.content.Context>()
        context = ContextThemeWrapper(appCtx, R.style.AppTheme)
        lastSelectedSid = null
        panel = SubtitlePanel(context, object : SubtitlePanel.Callbacks {
            override fun onSelectPrimary(sid: Int) { lastSelectedSid = sid }
            override fun onSelectSecondary(sid: Int) {}
            override fun onSize(size: SubtitleOptions.Size) {}
            override fun onDelayMs(deltaMs: Int) {}
            override fun onDualChanged(enabled: Boolean) {}
            override fun onAddExternal() {}
            override fun currentDelayMs(): Int = 0
            override fun currentScale(): Double = 1.0
            override fun currentSecondarySid(): Int = -1
        })
    }

    @Test
    fun `内嵌和外挂字幕按原型使用行内前缀`() {
        val anchor = View(context)
        val tracks = listOf(
            TrackRow(1, "内嵌 中文", external = false),
            TrackRow(2, "内嵌 英文", external = false),
            TrackRow(3, "外挂 a.srt", external = true)
        )
        panel.show(anchor, tracks, currentSid = 1, dualEnabled = false)
        val built = panel.lastBuiltRows
        assertEquals(
            listOf(
                context.getString(R.string.track_off),
                "内置：内嵌 中文",
                "内置：内嵌 英文",
                "外部：外挂 a.srt"
            ),
            built.map { it.label }
        )
    }

    @Test
    fun `当前字幕使用V3_5蓝文字并标记选中`() {
        val anchor = View(context)
        val tracks = listOf(TrackRow(1, "中文", external = false))
        panel.show(anchor, tracks, currentSid = 1, dualEnabled = false)
        val built = panel.lastBuiltRows
        val trackRow = built.first { it.label == "内置：中文" }
        val expectedColor = androidx.core.content.ContextCompat.getColor(context, R.color.ui_acc)
        assertTrue(trackRow.selected)
        assertEquals(expectedColor, trackRow.textColor)
        assertTrue(trackRow.selectionIndicatorSeparated)
    }

    @Test
    fun `点击字幕行触发onSelectPrimary`() {
        val anchor = View(context)
        val tracks = listOf(TrackRow(1, "中文", external = false))
        panel.show(anchor, tracks, currentSid = -1, dualEnabled = false)
        val built = panel.lastBuiltRows
        val row = built.first { it.label == "内置：中文" }
        row.onClick()
        assertEquals(1, lastSelectedSid)
    }

    @Test
    fun `Off行始终存在`() {
        val anchor = View(context)
        panel.show(anchor, emptyList(), currentSid = -1, dualEnabled = false)
        val built = panel.lastBuiltRows
        assertTrue(built.any { it.label == context.getString(R.string.track_off) })
    }
}
