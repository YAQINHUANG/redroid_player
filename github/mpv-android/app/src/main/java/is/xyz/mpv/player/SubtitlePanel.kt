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
import androidx.appcompat.widget.SwitchCompat
import androidx.core.content.ContextCompat
import `is`.xyz.mpv.R

/**
 * 字幕面板（屏⑰）。
 *
 * V1.6 审查修复 U-1：移除内嵌/外挂分区标题，按 UI 原型 V3 屏⑰ 改为行内前缀
 *   "内置：xxx" / "外部：xxx" 区分类型，与原型图一致。
 * V1.6 审查修复 U-2：选中态从背景色改为文字颜色（R.color.ui_acc = #185FA5）
 *   + 右侧 "✓" 标记，对齐原型图 `.pitem.on { color: var(--acc); }` + `.pitem .sr:✓`。
 */
class SubtitlePanel(
    private val context: Context,
    private val callbacks: Callbacks
) {
    interface Callbacks {
        fun onSelectPrimary(sid: Int)
        fun onSelectSecondary(sid: Int)
        fun onSize(size: SubtitleOptions.Size)
        fun onDelayMs(deltaMs: Int)
        fun onDualChanged(enabled: Boolean)
        fun onAddExternal()
        fun currentDelayMs(): Int
        fun currentScale(): Double
        fun currentSecondarySid(): Int
    }

    private var popup: PopupWindow? = null

    /**
     * 测试可观测的渲染产物：行（按渲染顺序）。
     * backgroundColor=0 表示未选中；textColor=0 表示未选中（颜色未单独记录，由 selected 标志推导）。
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

    fun show(
        anchor: View,
        tracks: List<TrackRow>,
        currentSid: Int,
        dualEnabled: Boolean
    ) {
        dismiss()
        val root = LayoutInflater.from(context).inflate(R.layout.panel_subtitles, null)
        val list = root.findViewById<LinearLayout>(R.id.subTrackList)
        val selectedColor = ContextCompat.getColor(context, R.color.ui_acc)
        val built = mutableListOf<BuiltRow>()

        fun addRow(label: String, id: Int, selected: Boolean) {
            val color = if (selected) selectedColor else Color.WHITE
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(8, 18, 8, 18)
                setOnClickListener {
                    callbacks.onSelectPrimary(id)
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
                callbacks.onSelectPrimary(id)
                dismiss()
            })
        }

        // V1.6 U-1：按原型图屏⑰ 移除分区标题，用行内前缀区分内嵌/外挂
        addRow(context.getString(R.string.track_off), -1, currentSid == -1)
        tracks.forEach { row ->
            val prefix = if (row.external) {
                context.getString(R.string.sub_external_prefix)
            } else {
                context.getString(R.string.sub_internal_prefix)
            }
            addRow("$prefix${row.label}", row.mpvId, row.mpvId == currentSid)
        }

        val scale = callbacks.currentScale()
        fun highlightSize(viewId: Int, size: SubtitleOptions.Size) {
            val v = root.findViewById<TextView>(viewId)
            val selected = kotlin.math.abs(scale - size.scale) < 0.05
            v.setBackgroundColor(if (selected) ContextCompat.getColor(context, R.color.player_decode_selected) else 0)
            v.setOnClickListener {
                callbacks.onSize(size)
                dismiss()
                show(anchor, tracks, currentSid, dualEnabled)
            }
        }
        highlightSize(R.id.subSizeSmall, SubtitleOptions.Size.SMALL)
        highlightSize(R.id.subSizeMedium, SubtitleOptions.Size.MEDIUM)
        highlightSize(R.id.subSizeLarge, SubtitleOptions.Size.LARGE)

        val delayTv = root.findViewById<TextView>(R.id.subDelayValue)
        fun refreshDelay() {
            delayTv.text = context.getString(R.string.sub_delay_ms, callbacks.currentDelayMs())
        }
        refreshDelay()
        root.findViewById<View>(R.id.subDelayMinus).setOnClickListener {
            callbacks.onDelayMs(-50)
            refreshDelay()
        }
        root.findViewById<View>(R.id.subDelayPlus).setOnClickListener {
            callbacks.onDelayMs(50)
            refreshDelay()
        }

        val dualSwitch = root.findViewById<SwitchCompat>(R.id.subDualSwitch)
        val secondaryList = root.findViewById<LinearLayout>(R.id.subSecondaryList)
        dualSwitch.isChecked = dualEnabled
        secondaryList.visibility = if (dualEnabled) View.VISIBLE else View.GONE
        if (dualEnabled) {
            val secId = callbacks.currentSecondarySid()
            tracks.forEach { row ->
                val tv = TextView(context).apply {
                    text = if (row.mpvId == secId) {
                        context.getString(R.string.sub_secondary_track_selected, row.label)
                    } else {
                        context.getString(R.string.sub_secondary_track, row.label)
                    }
                    setTextColor(Color.WHITE)
                    setPadding(8, 14, 8, 14)
                    setOnClickListener {
                        callbacks.onSelectSecondary(row.mpvId)
                        dismiss()
                    }
                }
                secondaryList.addView(tv)
            }
        }
        dualSwitch.setOnCheckedChangeListener { _, checked ->
            callbacks.onDualChanged(checked)
            dismiss()
            show(anchor, tracks, currentSid, checked)
        }

        root.findViewById<View>(R.id.subPanelClose).setOnClickListener { dismiss() }
        root.findViewById<View>(R.id.subAddExternal).setOnClickListener {
            dismiss()
            callbacks.onAddExternal()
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
