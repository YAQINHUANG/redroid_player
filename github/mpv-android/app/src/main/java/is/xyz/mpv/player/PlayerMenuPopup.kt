package `is`.xyz.mpv.player

import android.content.Context
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.PopupWindow
import `is`.xyz.mpv.R

/** 播放器溢出菜单（屏⑮） */
class PlayerMenuPopup(
    private val context: Context,
    private val callbacks: Callbacks
) {
    interface Callbacks {
        fun onAudioTracks()
        fun onSubtitles()
        fun onAspectRotate()
        fun onPlaylist()
        fun onDecodeMode()
        fun onDiagnostics()
        fun onEnterTimeline()
        fun onSwitchOrientation()
        fun onFavorite()
    }

    private var popup: PopupWindow? = null

    fun show(anchor: View) {
        dismiss()
        val root = LayoutInflater.from(context).inflate(R.layout.panel_player_menu, null)
        fun closeThen(block: () -> Unit) {
            dismiss()
            block()
        }
        root.findViewById<View>(R.id.menuAudioTracks).setOnClickListener {
            closeThen { callbacks.onAudioTracks() }
        }
        root.findViewById<View>(R.id.menuSubtitles).setOnClickListener {
            closeThen { callbacks.onSubtitles() }
        }
        root.findViewById<View>(R.id.menuAspectRotate).setOnClickListener {
            closeThen { callbacks.onAspectRotate() }
        }
        root.findViewById<View>(R.id.menuSwitchOrientation).setOnClickListener {
            closeThen { callbacks.onSwitchOrientation() }
        }
        root.findViewById<View>(R.id.menuDecodeMode).setOnClickListener {
            closeThen { callbacks.onDecodeMode() }
        }
        root.findViewById<View>(R.id.menuPlaylist).setOnClickListener {
            closeThen { callbacks.onPlaylist() }
        }
        root.findViewById<View>(R.id.menuEnterTimeline).setOnClickListener {
            closeThen { callbacks.onEnterTimeline() }
        }
        root.findViewById<View>(R.id.menuFavorite).setOnClickListener {
            closeThen { callbacks.onFavorite() }
        }
        root.findViewById<View>(R.id.menuDiagnostics).setOnClickListener {
            closeThen { callbacks.onDiagnostics() }
        }
        popup = PopupWindow(
            root,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            true
        ).also {
            it.isOutsideTouchable = true
            it.elevation = 16f
            it.showAsDropDown(anchor, 0, 0, Gravity.END)
        }
    }

    fun dismiss() {
        popup?.dismiss()
        popup = null
    }
}
