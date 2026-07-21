package `is`.xyz.mpv.diagnostics

import android.content.Context
import `is`.xyz.mpv.R
import `is`.xyz.mpv.settings.PathRedactor

/**
 * 媒体信息分段构造器（V2-INTERACT-1 切片 E）
 *
 * - 纯逻辑层，[getter] 注入便于单测 mock；
 * - 任何字段读不到显示「—」，不抛异常；
 * - 路径走 [PathRedactor.redact]；
 * - HDR 检测用 primaries+trc 组合，禁用已弃用的 `video-params/gamma`。
 */
class MediaInfoSectionBuilder(
    private val context: Context,
    private val getter: (String) -> String?
) {
    /** 基础段：分辨率 / 视频编解码 / 音频 / 音轨 / 字幕 / 路径 */
    fun buildBasicSection(): String = buildString {
        val w = getter("video-params/w")
        val h = getter("video-params/h")
        val pix = getter("video-params/pixelformat") ?: "—"
        val codec = getter("video-codec") ?: getter("video-format") ?: "—"
        val audio = getter("audio-codec") ?: getter("audio-params/format") ?: "—"
        val audioTracks = summarizeTracks("audio")
        val subTracks = summarizeTracks("sub")
        val path = PathRedactor.redact(getter("path")).ifBlank { "—" }
        appendLine("${context.getString(R.string.media_info_resolution)}: ${w ?: "—"}×${h ?: "—"}")
        appendLine("${context.getString(R.string.media_info_video)}: $codec ($pix)")
        appendLine("${context.getString(R.string.media_info_audio)}: $audio")
        appendLine("${context.getString(R.string.media_info_audio_tracks)}: $audioTracks")
        appendLine("${context.getString(R.string.media_info_subtitles)}: $subTracks")
        append("${context.getString(R.string.media_info_path)}: $path")
    }

    /** HDR 段：HDR 编码 / HDR 类型 / 色彩原色 / 色彩矩阵 / 色彩范围 / 帧率 / 码率 */
    fun buildHdrSection(): String = buildString {
        val primaries = getter("video-params/primaries")
        val trc = getter("video-params/trc")
        val matrix = getter("video-params/matrix") ?: "—"
        val range = getter("video-params/range") ?: "—"
        val fps = getter("estimated-vf-fps")?.toDoubleOrNull()?.let {
            String.format("%.2f", it)
        } ?: "—"
        val vBitrate = formatBitrate(getter("video-bitrate")?.toLongOrNull())
        val aBitrate = formatBitrate(getter("audio-bitrate")?.toLongOrNull())
        appendLine("${context.getString(R.string.media_info_hdr_encoding)}: ${resolveHdrLabel(primaries, trc)}")
        appendLine("${context.getString(R.string.media_info_hdr_type)}: ${primaries ?: "—"} / ${trc ?: "—"}")
        appendLine("${context.getString(R.string.media_info_color_primaries)}: ${primaries ?: "—"}")
        appendLine("${context.getString(R.string.media_info_color_matrix)}: $matrix")
        appendLine("${context.getString(R.string.media_info_color_range)}: $range")
        appendLine("${context.getString(R.string.media_info_framerate)}: $fps")
        append("${context.getString(R.string.media_info_bitrate)}: $vBitrate / $aBitrate")
    }

    /** 播放段：当前解码器 / 缓存 / 丢帧 */
    fun buildPlaybackSection(): String = buildString {
        val videoFormat = getter("video-format") ?: "—"
        val hwdec = getter("hwdec-current") ?: "—"
        val cacheState = getter("cache-buffering-state")?.toIntOrNull()?.let {
            it.coerceIn(0, 100).toString() + "%"
        } ?: "—"
        val cacheSpeed = formatBitrate(getter("cache-speed")?.toLongOrNull())
        val demuxerDuration = getter("demuxer-cache-duration")?.toDoubleOrNull()?.let {
            String.format("%.1f s", it)
        } ?: "—"
        val voDrops = getter("vo-drop-frame-count") ?: "—"
        val drops = getter("drop-frame-count") ?: "—"
        appendLine("${context.getString(R.string.media_info_hwdec)}: $videoFormat / $hwdec")
        appendLine("${context.getString(R.string.media_info_cache)}: $cacheState / $cacheSpeed / $demuxerDuration")
        append("${context.getString(R.string.media_info_dropped)}: vo=$voDrops, total=$drops")
    }

    /**
     * HDR 编码标签：基于 primaries + trc 组合判定。
     *
     * - bt.709 + bt.1886/srgb → SDR
     * - bt.2020 + smpte-2084 → HDR10
     * - bt.2020 + arib-std-b67 → HLG
     * - 其他 → 显示 "${primaries} / ${trc}" 原值（不强行映射）
     */
    @Suppress("MemberVisibilityCanBePrivate")
    internal fun resolveHdrLabel(primaries: String?, trc: String?): String {
        val p = primaries?.trim()?.lowercase()
        val t = trc?.trim()?.lowercase()
        return when {
            p == null || t == null -> "—"
            p == "bt.709" && (t == "bt.1886" || t == "srgb") -> "SDR"
            p == "bt.2020" && t == "smpte-2084" -> "HDR10"
            p == "bt.2020" && t == "arib-std-b67" -> "HLG"
            else -> "$primaries / $trc"
        }
    }

    private fun summarizeTracks(type: String): String {
        val count = getter("track-list/count")?.toIntOrNull() ?: 0
        val labels = mutableListOf<String>()
        for (i in 0 until count) {
            val t = getter("track-list/$i/type") ?: continue
            if (t != type) continue
            val title = getter("track-list/$i/title")
            val lang = getter("track-list/$i/lang")
            labels += (title ?: lang ?: "#$i")
        }
        return if (labels.isEmpty()) "—" else labels.joinToString(", ")
    }

    private fun formatBitrate(bytesPerSec: Long?): String {
        if (bytesPerSec == null || bytesPerSec <= 0L) return "—"
        val bits = bytesPerSec * 8.0
        return when {
            bits >= 1_000_000 -> String.format("%.1f Mbps", bits / 1_000_000.0)
            bits >= 1_000 -> String.format("%.1f Kbps", bits / 1_000.0)
            else -> "${bits.toLong()} bps"
        }
    }
}
