package `is`.xyz.mpv.player

import android.content.Context
import android.content.SharedPreferences
import android.preference.PreferenceManager
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView
import androidx.core.content.ContextCompat
import `is`.xyz.mpv.MPVLib
import `is`.xyz.mpv.R
import `is`.xyz.mpv.settings.DecodeMode

/** 屏㉗ 解码模式面板 */
class DecodeModePanel(
    private val context: Context,
    private val onApplied: (DecodeMode) -> Unit = {}
) {
    private var popup: PopupWindow? = null

    fun show(anchor: View) {
        dismiss()
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        val current = DecodeMode.resolve(prefs)
        val root = LayoutInflater.from(context).inflate(R.layout.panel_decode_mode, null)
        val list = root.findViewById<LinearLayout>(R.id.decodeModeList)
        val selectedBg = ContextCompat.getColor(context, R.color.player_decode_selected)
        val unselectedBg = ContextCompat.getColor(context, R.color.player_decode_unselected)
        val textOnDark = ContextCompat.getColor(context, R.color.ui_bar_on_dark)
        DecodeMode.entries.forEach { mode ->
            val tv = TextView(context).apply {
                text = mode.displayLabel(context)
                gravity = Gravity.CENTER_VERTICAL
                setPadding(28, 32, 28, 32)
                setTextColor(textOnDark)
                textSize = 15f
                setBackgroundColor(if (mode == current) selectedBg else unselectedBg)
                setOnClickListener {
                    applyMode(prefs, mode)
                    onApplied(mode)
                    dismiss()
                }
            }
            val lp = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 6, 0, 6) }
            list.addView(tv, lp)
        }
        root.findViewById<View>(R.id.decodeModeClose).setOnClickListener { dismiss() }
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

    companion object {
        /** 写 prefs + 立即作用于 mpv；同步 legacy hardware_decoding */
        fun applyMode(prefs: SharedPreferences, mode: DecodeMode) {
            prefs.edit()
                .putString(DecodeMode.PREF_KEY, mode.prefValue)
                .putBoolean("hardware_decoding", mode != DecodeMode.SOFTWARE)
                .apply()
            MPVLib.setPropertyString("hwdec", mode.effectiveHwdec())
        }
    }
}
