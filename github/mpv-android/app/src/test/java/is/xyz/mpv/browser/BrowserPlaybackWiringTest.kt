package `is`.xyz.mpv.browser

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserPlaybackWiringTest {

    private fun source(path: String): String = sequenceOf(
        File("src/main/$path"),
        File("app/src/main/$path"),
    ).first { it.isFile }.readText()

    @Test
    fun `浏览器点击视频必须走排序计划和统一意图工厂`() {
        val fragment = source("java/is/xyz/mpv/browser/FileBrowserFragment.kt")
        assertTrue(fragment.contains("BrowserPlaybackPlanner.plan"))
        assertTrue(fragment.contains("BrowserPlaybackIntentFactory.create"))
        assertTrue(fragment.contains("currentEntries"))
        assertTrue(fragment.contains("ViewSortSettings.getSortField"))
        assertTrue(fragment.contains("ViewSortSettings.getSortDir"))
    }

    @Test
    fun `播放器必须接收完整播放列表和起播索引`() {
        val activity = source("java/is/xyz/mpv/MPVActivity.kt")
        assertTrue(activity.contains("EXTRA_PLAYLIST_START_INDEX"))
        assertTrue(activity.contains("EXTRA_PLAYLIST_START_URI"))
        assertTrue(activity.contains("parsePlaybackRequest"))
        assertTrue(activity.contains("pendingPlaylistStartController"))
        assertTrue(activity.contains("playlist-play-index"))
    }
}
