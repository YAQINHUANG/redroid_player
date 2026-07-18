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
import `is`.xyz.mpv.R

data class TrackRow(val mpvId: Int, val label: String)

/** 音轨面板（屏⑯） */
class AudioTrackPanel(
    private val context: Context,
    private val onSelect: (Int) -> Unit,
    private val onAddExternal: () -> Unit
) {
    private var popup: PopupWindow? = null

    fun show(anchor: View, tracks: List<TrackRow>, currentAid: Int) {
        dismiss()
        val root = LayoutInflater.from(context).inflate(R.layout.panel_audio_tracks, null)
        val list = root.findViewById<LinearLayout>(R.id.audioTrackList)
        tracks.forEach { row ->
            val tv = TextView(context).apply {
                text = if (row.mpvId == currentAid) "✓ ${row.label}" else row.label
                setTextColor(Color.WHITE)
                textSize = 14f
                setPadding(8, 20, 8, 20)
                setOnClickListener {
                    onSelect(row.mpvId)
                    dismiss()
                }
            }
            list.addView(tv)
        }
        root.findViewById<View>(R.id.audioPanelClose).setOnClickListener { dismiss() }
        root.findViewById<View>(R.id.audioAddExternal).setOnClickListener {
            dismiss()
            onAddExternal()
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
