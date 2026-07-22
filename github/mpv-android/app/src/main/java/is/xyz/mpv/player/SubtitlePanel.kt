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

/** 字幕面板（屏⑰） */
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

    fun show(
        anchor: View,
        tracks: List<TrackRow>,
        currentSid: Int,
        dualEnabled: Boolean
    ) {
        dismiss()
        val root = LayoutInflater.from(context).inflate(R.layout.panel_subtitles, null)
        val list = root.findViewById<LinearLayout>(R.id.subTrackList)

        fun addRow(label: String, id: Int, selected: Boolean) {
            val tv = TextView(context).apply {
                text = if (selected) "✓ $label" else label
                setTextColor(Color.WHITE)
                textSize = 14f
                setPadding(8, 18, 8, 18)
                setOnClickListener {
                    callbacks.onSelectPrimary(id)
                    dismiss()
                }
            }
            list.addView(tv)
        }
        addRow(context.getString(R.string.track_off), -1, currentSid == -1)
        tracks.forEach { addRow(it.label, it.mpvId, it.mpvId == currentSid) }

        val scale = callbacks.currentScale()
        val selectedBg = ContextCompat.getColor(context, R.color.player_decode_selected)
        fun highlightSize(viewId: Int, size: SubtitleOptions.Size) {
            val v = root.findViewById<TextView>(viewId)
            val selected = kotlin.math.abs(scale - size.scale) < 0.05
            v.setBackgroundColor(if (selected) selectedBg else 0)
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
