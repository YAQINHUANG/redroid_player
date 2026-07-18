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
import `is`.xyz.mpv.settings.PathRedactor

/** 屏㉖ 媒体信息（V1 最小集）；路径强制脱敏 */
class MediaInfoPanel(private val context: Context) {
    private var popup: PopupWindow? = null

    fun show(anchor: View) {
        dismiss()
        val root = LayoutInflater.from(context).inflate(R.layout.panel_media_info, null)
        root.findViewById<TextView>(R.id.mediaInfoBody).text = buildText(context)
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

    companion object {
        fun buildText(context: Context): String {
            val w = MPVLib.getPropertyInt("video-params/w")
            val h = MPVLib.getPropertyInt("video-params/h")
            val pix = MPVLib.getPropertyString("video-params/pixelformat") ?: "—"
            val codec = MPVLib.getPropertyString("video-codec")
                ?: MPVLib.getPropertyString("video-format")
                ?: "—"
            val audio = MPVLib.getPropertyString("audio-codec")
                ?: MPVLib.getPropertyString("audio-params/format")
                ?: "—"
            val path = PathRedactor.redact(MPVLib.getPropertyString("path"))
            val audioTracks = summarizeTracks("audio")
            val subTracks = summarizeTracks("sub")
            return buildString {
                appendLine("${context.getString(R.string.media_info_resolution)}: ${w ?: "—"}×${h ?: "—"}")
                appendLine("${context.getString(R.string.media_info_video)}: $codec ($pix)")
                appendLine("${context.getString(R.string.media_info_audio)}: $audio")
                appendLine("${context.getString(R.string.media_info_audio_tracks)}: $audioTracks")
                appendLine("${context.getString(R.string.media_info_subtitles)}: $subTracks")
                append("${context.getString(R.string.media_info_path)}: $path")
            }
        }

        private fun summarizeTracks(type: String): String {
            val count = MPVLib.getPropertyInt("track-list/count") ?: 0
            val labels = mutableListOf<String>()
            for (i in 0 until count) {
                val t = MPVLib.getPropertyString("track-list/$i/type") ?: continue
                if (t != type) continue
                val title = MPVLib.getPropertyString("track-list/$i/title")
                val lang = MPVLib.getPropertyString("track-list/$i/lang")
                labels += (title ?: lang ?: "#$i")
            }
            return if (labels.isEmpty()) "—" else labels.joinToString(", ")
        }
    }
}
