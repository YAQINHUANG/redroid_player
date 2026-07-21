package `is`.xyz.mpv.diagnostics

import android.content.Context
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.PopupWindow
import android.widget.TextView
import `is`.xyz.mpv.MPVLib
import `is`.xyz.mpv.R

/** 屏㉖ 媒体信息（V2-INTERACT-1 切片 E）；分基础 / HDR / 播放三段；路径强制脱敏 */
class MediaInfoPanel(private val context: Context) {
    private var popup: PopupWindow? = null

    fun show(anchor: View) {
        dismiss()
        val root = LayoutInflater.from(context).inflate(R.layout.panel_media_info, null)
        val builder = MediaInfoSectionBuilder(context) { key ->
            // 字符串属性优先；int/double 字段由 native 取数后转字符串注入
            MPVLib.getPropertyString(key)
                ?: MPVLib.getPropertyInt(key)?.toString()
                ?: MPVLib.getPropertyDouble(key)?.toString()
        }
        root.findViewById<TextView>(R.id.mediaInfoSectionBasic).text = builder.buildBasicSection()
        root.findViewById<TextView>(R.id.mediaInfoSectionHdr).text = builder.buildHdrSection()
        root.findViewById<TextView>(R.id.mediaInfoSectionPlayback).text = builder.buildPlaybackSection()
        root.findViewById<View>(R.id.mediaInfoClose).setOnClickListener { dismiss() }
        popup = PopupWindow(
            root,
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            true
        ).also {
            it.isOutsideTouchable = true
            it.elevation = 16f
            it.showAtLocation(anchor, Gravity.CENTER, 0, 0)
        }
    }

    fun dismiss() {
        popup?.dismiss()
        popup = null
    }
}
