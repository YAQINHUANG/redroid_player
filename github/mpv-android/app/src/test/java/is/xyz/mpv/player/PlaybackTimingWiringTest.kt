package `is`.xyz.mpv.player

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackTimingWiringTest {

    private fun source(path: String): String = sequenceOf(
        File(path),
        File("app/$path")
    ).first { it.isFile }.readText()

    @Test
    fun `音轨选择变化后重新应用当前倍速时序策略`() {
        val viewSource = source("src/main/java/is/xyz/mpv/MPVView.kt")
        val activitySource = source("src/main/java/is/xyz/mpv/MPVActivity.kt")

        assertTrue(viewSource.contains("internal fun refreshPlaybackTimingPolicy()"))
        assertTrue(viewSource.contains("applyPlaybackTimingPolicy(requestedSpeed)"))
        assertTrue(activitySource.contains("player.refreshPlaybackTimingPolicy()"))
    }
}
