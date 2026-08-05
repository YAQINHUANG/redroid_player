package `is`.xyz.mpv.browser

import `is`.xyz.mpv.smb.SmbEntry

// 当前 SMB 目录的视频播放计划；entries 已按浏览器当前排序规则排列。
data class BrowserPlaybackPlan(
    val entries: List<SmbEntry>,
    val startIndex: Int,
)

object BrowserPlaybackPlanner {

    fun plan(
        entries: List<SmbEntry>,
        clicked: SmbEntry,
        sortField: SortField,
        sortDir: SortDir,
        naturalSort: Boolean,
        showHidden: Boolean,
    ): BrowserPlaybackPlan? {
        if (clicked.isDirectory || !clicked.isVideo()) return null

        val videos = entries.filter { entry ->
            !entry.isDirectory &&
                entry.isVideo() &&
                (showHidden || !entry.name.startsWith("."))
        }
        val ordered = SortManager.sort(videos, sortField, sortDir, naturalSort)
        val startIndex = ordered.indexOfFirst {
            it.name == clicked.name && it.isDirectory == clicked.isDirectory
        }
        if (startIndex < 0) {
            if (!showHidden && clicked.name.startsWith(".")) return null
            return BrowserPlaybackPlan(listOf(clicked), 0)
        }
        return BrowserPlaybackPlan(ordered, startIndex)
    }
}
