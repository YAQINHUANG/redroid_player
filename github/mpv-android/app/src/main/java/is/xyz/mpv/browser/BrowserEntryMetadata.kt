package `is`.xyz.mpv.browser

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// 文件浏览器条目第二行的统一中文格式化。
object BrowserEntryMetadata {
    fun formatSize(bytes: Long): String {
        if (bytes <= 0) return "0 B"
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        var value = bytes.toDouble()
        var unitIndex = 0
        while (value >= 1024 && unitIndex < units.lastIndex) {
            value /= 1024
            unitIndex++
        }
        return if (unitIndex == 0) "$bytes B"
        else String.format(Locale.US, "%.1f %s", value, units[unitIndex])
    }

    fun formatFolderCount(count: Int?, loading: Boolean): String = when {
        loading -> "…"
        count == null -> "—"
        else -> "${count.coerceAtLeast(0)} 项"
    }

    fun formatModified(mtimeSec: Long): String {
        if (mtimeSec <= 0L) return ""
        return SimpleDateFormat("yyyy年M月d日", Locale.CHINA).format(Date(mtimeSec * 1000L))
    }
}
