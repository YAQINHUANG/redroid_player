package `is`.xyz.mpv.player

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistDialogIsolationWiringTest {

    private fun source(path: String): String = sequenceOf(
        File("src/main/$path"),
        File("app/src/main/$path"),
    ).first { it.isFile }.readText()

    @Test
    fun `播放列表弹窗不读取跨目录最近播放记录`() {
        val source = source("java/is/xyz/mpv/PlaylistDialog.kt")

        assertFalse(source.contains("ManualRecentDao"))
        assertFalse(source.contains("getRecent("))
        assertTrue(source.contains("player.loadPlaylist()"))
    }
}
