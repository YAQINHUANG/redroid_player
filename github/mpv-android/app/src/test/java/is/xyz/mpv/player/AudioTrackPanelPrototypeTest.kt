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

/** V1.6 AudioTrackPanel 原型扁平列表 + V3.5 蓝选中态测试。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AudioTrackPanelPrototypeTest {

    private lateinit var context: android.content.Context
    private lateinit var panel: AudioTrackPanel
    private var lastSelectedAid: Int? = null
    private var addExternalCalled: Boolean = false

    @Before
    fun setUp() {
        // 应用 AppTheme，以解析 ?attr/selectableItemBackgroundBorderless
        val appCtx = ApplicationProvider.getApplicationContext<android.content.Context>()
        context = ContextThemeWrapper(appCtx, R.style.AppTheme)
        lastSelectedAid = null
        addExternalCalled = false
        panel = AudioTrackPanel(
            context = context,
            onSelect = { lastSelectedAid = it },
            onAddExternal = { addExternalCalled = true }
        )
    }

    @Test
    fun `音轨按原型扁平显示且外挂使用行内前缀`() {
        val anchor = View(context)
        val tracks = listOf(
            TrackRow(1, "内嵌 国语", external = false),
            TrackRow(2, "内嵌 英语", external = false),
            TrackRow(3, "外挂 导演评论", external = true)
        )
        panel.show(anchor, tracks, currentAid = 1)
        val built = panel.lastBuiltRows
        assertEquals(
            listOf("内嵌 国语", "内嵌 英语", "外部：外挂 导演评论"),
            built.map { it.label }
        )
    }

    @Test
    fun `当前音轨使用V3_5蓝文字并标记选中`() {
        val anchor = View(context)
        val tracks = listOf(TrackRow(1, "国语", external = false))
        panel.show(anchor, tracks, currentAid = 1)
        val built = panel.lastBuiltRows
        val trackRow = built.first { it.label == "国语" }
        val expectedColor = androidx.core.content.ContextCompat.getColor(context, R.color.ui_acc)
        assertTrue(trackRow.selected)
        assertEquals(expectedColor, trackRow.textColor)
        assertTrue(trackRow.selectionIndicatorSeparated)
    }

    @Test
    fun `非当前音轨不高亮`() {
        val anchor = View(context)
        val tracks = listOf(
            TrackRow(1, "国语", external = false),
            TrackRow(2, "英语", external = false)
        )
        panel.show(anchor, tracks, currentAid = 1)
        val built = panel.lastBuiltRows
        val unselectedRow = built.first { it.label == "英语" }
        assertFalse(unselectedRow.selected)
        assertEquals(android.graphics.Color.WHITE, unselectedRow.textColor)
    }

    @Test
    fun `点击音轨行触发onSelect`() {
        val anchor = View(context)
        val tracks = listOf(TrackRow(1, "国语", external = false))
        panel.show(anchor, tracks, currentAid = 2)
        val built = panel.lastBuiltRows
        val row = built.first { it.label == "国语" }
        row.onClick()
        assertEquals(1, lastSelectedAid)
    }

    @Test
    fun `仅内嵌音轨时不添加类型前缀`() {
        val anchor = View(context)
        val tracks = listOf(TrackRow(1, "国语", external = false))
        panel.show(anchor, tracks, currentAid = 1)
        val built = panel.lastBuiltRows
        assertEquals(listOf("国语"), built.map { it.label })
    }
}
