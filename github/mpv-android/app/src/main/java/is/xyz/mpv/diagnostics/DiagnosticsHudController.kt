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
 * LOW-CLEANUP-1：5 字段分块 TextView（解码/读取/丢帧/缓存/SMB）+ 可选备注。
 */
class DiagnosticsHudController(
    private val context: Context,
    private val host: ViewGroup,
    private val onDetails: () -> Unit
) {
    private val handler = Handler(Looper.getMainLooper())
    private var root: View? = null
    private var decodeView: TextView? = null
    private var fpsView: TextView? = null
    private var speedView: TextView? = null
    private var droppedView: TextView? = null
    private var cacheView: TextView? = null
    private var smbView: TextView? = null
    private var noteView: TextView? = null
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
            decodeView = v.findViewById(R.id.diagnosticsHudDecode)
            fpsView = v.findViewById(R.id.diagnosticsHudFps)
            speedView = v.findViewById(R.id.diagnosticsHudSpeed)
            droppedView = v.findViewById(R.id.diagnosticsHudDropped)
            cacheView = v.findViewById(R.id.diagnosticsHudCache)
            smbView = v.findViewById(R.id.diagnosticsHudSmb)
            noteView = v.findViewById(R.id.diagnosticsHudNote)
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
        decodeView = null
        fpsView = null
        speedView = null
        droppedView = null
        cacheView = null
        smbView = null
        noteView = null
    }

    private fun refresh() {
        val snap = collectSnapshot()
        val ctx = context
        decodeView?.text =
            "${ctx.getString(R.string.diag_decode)}: ${snap.preferredLabel} → ${snap.actualDecoder}"
        fpsView?.text = "${ctx.getString(R.string.diag_fps)}: ${snap.fpsText}"
        speedView?.text = "${ctx.getString(R.string.diag_speed)}: ${snap.speedText}"
        droppedView?.text = "${ctx.getString(R.string.diag_dropped)}: ${snap.droppedText}"
        cacheView?.text = "${ctx.getString(R.string.diag_cache)}: ${snap.cacheText}"
        smbView?.text = "${ctx.getString(R.string.diag_smb)}: ${snap.smbText}"
        noteView?.apply {
            if (snap.fallbackNote.isBlank()) {
                visibility = View.GONE
            } else {
                visibility = View.VISIBLE
                text = "${ctx.getString(R.string.diag_note)}: ${snap.fallbackNote}"
            }
        }
    }

    fun collectSnapshot(): DiagnosticSnapshot {
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        val mode = DecodeMode.resolve(prefs)
        val actual = MPVLib.getPropertyString("hwdec-current") ?: "—"
        val voDropped = MPVLib.getPropertyInt("frame-drop-count")?.toLong()
        val decoderDropped = MPVLib.getPropertyInt("decoder-frame-drop-count")?.toLong()
        val dropped = (voDropped ?: decoderDropped ?: 0L)
        val containerFps = MPVLib.getPropertyDouble("container-fps")
        val outputFps = MPVLib.getPropertyDouble("estimated-vf-fps")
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
        val note = if (shouldShowFallback(mode, actual)) fallback else ""
        val smbRaw = DiagnosticFormat.smbStatusFromPath(path)
        val smbText = if (smbRaw == "local") context.getString(R.string.diag_local) else smbRaw
        return DiagnosticSnapshot(
            preferredLabel = mode.displayLabel(context),
            actualDecoder = actual,
            droppedFrames = dropped,
            cacheText = cacheText,
            speedText = DiagnosticFormat.formatSpeed(speedBytes),
            smbText = smbText,
            fallbackNote = note,
            containerFps = containerFps,
            outputFps = outputFps,
            decoderDroppedFrames = decoderDropped,
            voDroppedFrames = voDropped
        )
    }

    companion object {
        /**
         * R0-8: HUD fallback 纯函数判定。
         *
         * 设计决策：
         * - SOFTWARE 模式从不显示 fallback（用户主动选软解，actual="no" 是预期）
         * - 其他模式 actual="no" 表示硬解失败，显示 fallback
         * - MEDIACODEC 模式期望 actual 含 "mediacodec"，否则 fallback
         * - MEDIACODEC_COPY 模式严格期望 actual 含 "mediacodec-copy"（actual="mediacodec" 视为升级回退）
         * - VAAPI 模式接受任何含 "vaapi" 的 actual（含 "vaapi-copy" 自动降级）
         * - VAAPI_COPY 模式严格期望 actual 含 "vaapi-copy"（actual="vaapi" 视为升级回退）
         * - AUTO 模式不显式判定（actual="no" 由通用分支捕获，其他值都视为成功）
         */
        fun shouldShowFallback(mode: DecodeMode, actual: String): Boolean {
            // SOFTWARE 模式从不显示 fallback
            if (mode == DecodeMode.SOFTWARE) return false
            // 所有非 SOFTWARE 模式：actual="no" 表示硬解失败
            if (actual.equals("no", ignoreCase = true)) return true
            // MEDIACODEC 模式：期望 actual 含 "mediacodec"
            if (mode == DecodeMode.MEDIACODEC &&
                !actual.contains("mediacodec", ignoreCase = true)
            ) return true
            // R0-8: MEDIACODEC_COPY 模式：严格期望 actual 含 "mediacodec-copy"
            if (mode == DecodeMode.MEDIACODEC_COPY &&
                !actual.contains("mediacodec-copy", ignoreCase = true)
            ) return true
            // R0-8: VAAPI 模式：接受任何含 "vaapi" 的 actual（含 vaapi-copy 自动降级）
            if (mode == DecodeMode.VAAPI &&
                !actual.contains("vaapi", ignoreCase = true)
            ) return true
            // R0-8: VAAPI_COPY 模式：严格期望 actual 含 "vaapi-copy"
            if (mode == DecodeMode.VAAPI_COPY &&
                !actual.contains("vaapi-copy", ignoreCase = true)
            ) return true
            return false
        }
    }
}
