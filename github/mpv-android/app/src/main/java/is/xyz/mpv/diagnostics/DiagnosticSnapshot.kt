package `is`.xyz.mpv.diagnostics

import android.content.Context
import `is`.xyz.mpv.R
import `is`.xyz.mpv.settings.PathRedactor

data class DiagnosticSnapshot(
    val preferredLabel: String,
    val actualDecoder: String,
    val droppedFrames: Long,
    val cacheText: String,
    val speedText: String,
    val smbText: String,
    val fallbackNote: String = ""
) {
    fun toHudLines(context: Context): List<Pair<String, String>> {
        val lines = mutableListOf(
            context.getString(R.string.diag_decode) to "$preferredLabel → $actualDecoder",
            context.getString(R.string.diag_dropped) to "$droppedFrames",
            context.getString(R.string.diag_cache) to cacheText,
            context.getString(R.string.diag_speed) to speedText,
            context.getString(R.string.diag_smb) to smbText
        )
        if (fallbackNote.isNotBlank()) {
            lines.add(context.getString(R.string.diag_note) to fallbackNote)
        }
        return lines
    }
}

object DiagnosticFormat {
    fun formatSpeed(bytesPerSec: Long): String {
        if (bytesPerSec <= 0L) return "0 bps"
        val bits = bytesPerSec * 8.0
        return when {
            bits >= 1_000_000 -> String.format("%.1f Mbps", bits / 1_000_000.0)
            bits >= 1_000 -> String.format("%.1f Kbps", bits / 1_000.0)
            else -> "${bits.toLong()} bps"
        }
    }

    fun formatCachePercent(state: Long?): String {
        if (state == null || state < 0) return "—"
        return "${state.coerceIn(0, 100)}%"
    }

    /** 从路径提取 SMB host:port；非 SMB → local；绝不含密码 */
    fun smbStatusFromPath(path: String?): String {
        if (path.isNullOrBlank()) return "local"
        val safe = PathRedactor.redact(path)
        val lower = safe.lowercase()
        when {
            lower.startsWith("file:") || lower.startsWith("content:") -> return "local"
            lower.startsWith("/") || lower.startsWith("file://") -> return "local"
            lower.startsWith("nassmb://") -> return "nassmb"
        }
        // smb://user@host:445/share 或 smb://host/share
        val withUser = Regex("(?i)^smb://(?:[^@/]+@)?([^/:]+)(?::(\\d+))?").find(safe)
        if (withUser != null) {
            val host = withUser.groupValues[1]
            val port = withUser.groupValues.getOrNull(2)?.takeIf { it.isNotBlank() } ?: "445"
            return "$host:$port"
        }
        val generic = Regex("(?i)://(?:[^@/]+@)?([^/:]+)(?::(\\d+))?").find(safe)
        if (generic != null && (lower.contains("smb") || lower.contains("nas"))) {
            val host = generic.groupValues[1]
            val port = generic.groupValues.getOrNull(2)?.takeIf { it.isNotBlank() } ?: "445"
            return "$host:$port"
        }
        return "local"
    }
}
