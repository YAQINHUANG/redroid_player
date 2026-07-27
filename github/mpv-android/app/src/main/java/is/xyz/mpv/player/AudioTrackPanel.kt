package `is`.xyz.mpv.player

import android.content.Context
import android.graphics.Color
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView
import androidx.core.content.ContextCompat
import `is`.xyz.mpv.R

data class TrackRow(
    val mpvId: Int,
    val label: String,
    val external: Boolean = false
)

/**
 * 音轨面板（屏⑯）。
 *
 * V1.6 审查修复 U-3：移除内嵌/外挂分区标题，按 UI 原型 V3 屏⑯ 扁平列出全部音轨；
 * 外挂音轨用行内前缀 "外部：xxx" 区分（音轨几乎都是内嵌，无需前缀）。
 * V1.6 审查修复 U-2：选中态从背景色改为文字颜色（R.color.ui_acc = #185FA5）
 *   + 右侧 "✓" 标记，对齐原型图 `.pitem.on { color: var(--acc); }` + `.pitem .sr:✓`。
 */
class AudioTrackPanel(
    private val context: Context,
    private val onSelect: (Int) -> Unit,
    private val onAddExternal: () -> Unit
) {
    private var popup: PopupWindow? = null

    /**
     * 测试可观测的渲染产物：行（按渲染顺序）。
     * selected=true 表示选中；textColor 为该行实际使用的文字颜色。
     */
    data class BuiltRow(
        val label: String,
        val selected: Boolean = false,
        val textColor: Int = Color.WHITE,
        val selectionIndicatorSeparated: Boolean = true,
        val onClick: () -> Unit = {}
    )
    var lastBuiltRows: List<BuiltRow> = emptyList()
        private set

    fun show(anchor: View, tracks: List<TrackRow>, currentAid: Int) {
        dismiss()
        val root = LayoutInflater.from(context).inflate(R.layout.panel_audio_tracks, null)
        val list = root.findViewById<LinearLayout>(R.id.audioTrackList)
        val selectedColor = ContextCompat.getColor(context, R.color.ui_acc)
        val built = mutableListOf<BuiltRow>()

        fun addRow(label: String, id: Int, selected: Boolean) {
            val color = if (selected) selectedColor else Color.WHITE
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(8, 18, 8, 18)
                setOnClickListener {
                    onSelect(id)
                    dismiss()
                }
            }
            val labelView = TextView(context).apply {
                text = label
                setTextColor(color)
                textSize = 14f
                layoutParams = LinearLayout.LayoutParams(
                    0,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    1f
                )
            }
            val indicator = TextView(context).apply {
                text = if (selected) "✓" else ""
                setTextColor(color)
                textSize = 14f
                gravity = Gravity.END
            }
            row.addView(labelView)
            row.addView(indicator)
            list.addView(row)
            built.add(BuiltRow(label, selected, color, true) {
                onSelect(id)
                dismiss()
            })
        }

        // V1.6 U-3：按原型图屏⑯ 扁平列出，无分区标题；外挂音轨用前缀 "外部：" 区分
        tracks.forEach { row ->
            val label = if (row.external) {
                context.getString(R.string.audio_external_prefix) + row.label
            } else {
                row.label
            }
            addRow(label, row.mpvId, row.mpvId == currentAid)
        }

        root.findViewById<View>(R.id.audioPanelClose).setOnClickListener { dismiss() }
        root.findViewById<View>(R.id.audioAddExternal).setOnClickListener {
            dismiss()
            onAddExternal()
        }

        // 先赋值 lastBuiltRows，再 show PopupWindow，避免 showAtLocation 抛异常导致赋值不执行
        lastBuiltRows = built
        popup = PopupWindow(
            root,
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            true
        ).also {
            it.isOutsideTouchable = true
            it.elevation = 16f
            it.showAtLocation(anchor, Gravity.BOTTOM, 0, 0)
        }
    }

    fun dismiss() {
        popup?.dismiss()
        popup = null
    }
}
