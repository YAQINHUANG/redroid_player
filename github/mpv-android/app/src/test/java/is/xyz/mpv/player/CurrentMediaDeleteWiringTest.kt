package `is`.xyz.mpv.player

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class CurrentMediaDeleteWiringTest {

    private val source: String by lazy {
        sequenceOf(
            File("src/main/java/is/xyz/mpv/MPVActivity.kt"),
            File("app/src/main/java/is/xyz/mpv/MPVActivity.kt"),
        ).first { it.isFile }.readText()
    }

    @Test
    fun `删除确认冻结当前队列且成功后仅播放后继项`() {
        val begin = source.substringAfter("private fun beginCurrentDelete")
            .substringBefore("private suspend fun preparePlayerForDelete")
        val complete = source.substringAfter("private fun completeDeleteSuccess")
            .substringBefore("private fun continueAfterDeleteSuccess")
        val continuation = source.substringAfter("private fun continueAfterDeleteSuccess")
            .substringBefore("private fun playlistPrev")

        assertTrue(begin.contains("captureCurrentDeletePlaylistPlan"))
        assertTrue(complete.contains("plan.nextUri"))
        assertTrue(complete.contains("continueAfterDeleteSuccess"))
        assertTrue(continuation.contains("beginPendingPlaylistStart(plan.nextIndex)"))
        assertTrue(continuation.contains("memoryPlaylistUri(plan.remainingUris)"))
        assertTrue(continuation.contains("playlist-clear"))
        assertTrue(continuation.contains("loadRequestEntry"))
        assertTrue(continuation.contains("onSuccessHandled"))
        assertTrue(continuation.indexOf("deleteBusy = false") < continuation.indexOf("loadRequestEntry"))
        assertTrue(continuation.indexOf("setDeleteBusy(false)") > continuation.indexOf("loadRequestEntry"))
    }

    @Test
    fun `播放器会话删除过媒体后最终返回必须携带刷新标记`() {
        val finish = source.substringAfter("private fun finishWithResult")
            .substringBefore("private fun destroyPlayerAfterMpvCommandsDrain")

        assertTrue(finish.contains("requestResult?.deleted == true"))
        assertTrue(finish.contains("EXTRA_MEDIA_DELETED"))
    }

    @Test
    fun `删除期间拒绝新Intent且不得改写返回目录上下文`() {
        val block = source.substringAfter("override fun onNewIntent")
            .substringBefore("private fun updateAudioPresence")

        assertTrue(block.indexOf("if (deleteBusy || intent == null || isFinishing || !playbackRequests.acceptsPlayback()) return") in 0 until block.indexOf("selectPlaybackRequest"))
    }
}
