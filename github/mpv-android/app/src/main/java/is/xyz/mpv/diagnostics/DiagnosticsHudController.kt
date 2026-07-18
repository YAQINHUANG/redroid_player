package `is`.xyz.mpv.diagnostics

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.preference.PreferenceManager
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import `is`.xyz.mpv.MPVLib
import `is`.xyz.mpv.R
import `is`.xyz.mpv.settings.DecodeMode

/**
 * 屏㉓ 诊断 HUD：仅可见时 1s 轮询；路径经 PathRedactor；无密码。
 * 独立于 statsTextView / stats.lua。
 */
class DiagnosticsHudController(
    private val context: Context,
    private val host: ViewGroup,
    private val onDetails: () -> Unit
) {
    private val handler = Handler(Looper.getMainLooper())
    private var root: View? = null
    private var body: TextView? = null
    private var visible = false

    private val tick = object : Runnable {
        override fun run() {
            if (!visible) return
            refresh()
            handler.postDelayed(this, 1000L)
        }
    }

    fun toggle() {
        if (visible) hide() else show()
    }

    fun show() {
        if (root == null) {
            val v = LayoutInflater.from(context).inflate(R.layout.view_diagnostics_hud, host, false)
            body = v.findViewById(R.id.diagnosticsHudBody)
            v.findViewById<View>(R.id.diagnosticsHudDetails).setOnClickListener { onDetails() }
            host.addView(v)
            root = v
        }
        root?.visibility = View.VISIBLE
        visible = true
        handler.removeCallbacks(tick)
        handler.post(tick)
    }

    fun hide() {
        visible = false
        handler.removeCallbacks(tick)
        root?.visibility = View.GONE
    }

    fun isVisible(): Boolean = visible

    fun dismiss() {
        hide()
        root?.let { host.removeView(it) }
        root = null
        body = null
    }

    private fun refresh() {
        body?.text = collectSnapshot().toHudLines(context)
            .joinToString("\n") { (k, v) -> "$k: $v" }
    }

    fun collectSnapshot(): DiagnosticSnapshot {
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        val mode = DecodeMode.resolve(prefs)
        val actual = MPVLib.getPropertyString("hwdec-current") ?: "—"
        val dropped = (MPVLib.getPropertyInt("frame-drop-count")
            ?: MPVLib.getPropertyInt("decoder-frame-drop-count")
            ?: 0).toLong()
        val cacheState = MPVLib.getPropertyInt("cache-buffering-state")?.toLong()
        val cacheText = DiagnosticFormat.formatCachePercent(cacheState)
            .let { pct ->
                val dur = MPVLib.getPropertyDouble("demuxer-cache-duration")
                if (dur != null && dur > 0) "$pct / ${"%.1f".format(dur)}s" else pct
            }
        val speed = (MPVLib.getPropertyInt("cache-speed") ?: 0).toLong()
        val speedBytes = MPVLib.getPropertyDouble("cache-speed")?.toLong() ?: speed
        val path = MPVLib.getPropertyString("path")
        val fallback = context.getString(R.string.diag_fallback)
        val note = if (mode != DecodeMode.SOFTWARE &&
            actual.equals("no", ignoreCase = true)
        ) {
            fallback
        } else if (mode == DecodeMode.MEDIACODEC &&
            !actual.contains("mediacodec", ignoreCase = true)
        ) {
            fallback
        } else {
            ""
        }
        val smbRaw = DiagnosticFormat.smbStatusFromPath(path)
        val smbText = if (smbRaw == "local") context.getString(R.string.diag_local) else smbRaw
        return DiagnosticSnapshot(
            preferredLabel = mode.displayLabel(context),
            actualDecoder = actual,
            droppedFrames = dropped,
            cacheText = cacheText,
            speedText = DiagnosticFormat.formatSpeed(speedBytes),
            smbText = smbText,
            fallbackNote = note
        )
    }
}
