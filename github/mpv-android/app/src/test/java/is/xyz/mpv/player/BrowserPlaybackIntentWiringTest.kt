package `is`.xyz.mpv.player

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserPlaybackIntentWiringTest {

    private fun source(path: String): String = sequenceOf(
        File("src/main/$path"),
        File("app/src/main/$path"),
    ).first { it.isFile }.readText()

    @Test
    fun `新播放器在mpv init前设置playlist-start`() {
        val source = source("java/is/xyz/mpv/BaseMPVView.kt")
        val option = source.indexOf("setOptionString(\"playlist-start\"")
        val init = source.indexOf("MPVLib.init(instanceOwnerId)")
        assertTrue(option >= 0)
        assertTrue(init > option)
    }

    @Test
    fun `复用实例的浏览器前台请求先清旧列表再设置起播项和replace且不退后台`() {
        val source = source("java/is/xyz/mpv/MPVActivity.kt")
        val requestStart = source.indexOf("else if (foregroundRequest && !pending.initial)")
        val requestEnd = source.indexOf("} else if (activityUiGate.isBackground()", requestStart)
        val foregroundBlock = source.substring(requestStart, requestEnd)
        assertTrue(foregroundBlock.indexOf("playlist-clear") >= 0)
        assertTrue(foregroundBlock.indexOf("playlist-clear") < foregroundBlock.indexOf("loadRequestEntry"))
        assertTrue(foregroundBlock.indexOf("playlist-start") >= 0)
        assertTrue(foregroundBlock.indexOf("playlist-start") < foregroundBlock.indexOf("loadRequestEntry"))
        assertTrue(!foregroundBlock.contains("moveTaskToBack(true)"))
    }

    @Test
    fun `首个START_FILE先核对起播索引再进入历史和轨道会话`() {
        val source = source("java/is/xyz/mpv/MPVActivity.kt")
        val actionBlock = source.substringAfter("private fun pendingPlaylistStartAction")
            .substringBefore("private fun startCurrentFileSession")
        val sessionBlock = source.substringAfter("private fun startCurrentFileSession")
            .substringBefore("override fun event")
        val block = source.substringAfter("override fun eventStartFile(entryId: Long)")
            .substringBefore("if (eventId == MpvEvent.MPV_EVENT_FILE_LOADED)")
        val gate = block.indexOf("pendingPlaylistStartAction()")
        assertTrue(gate >= 0)
        assertTrue(actionBlock.contains("pendingPlaylistStartController.onStartFile"))
        assertTrue(actionBlock.contains("playlist-playing-pos"))
        assertTrue(sessionBlock.contains("beginHistorySession(uri)"))
        assertTrue(sessionBlock.contains("startTrackPreferenceSession(uri, generation)"))
        assertTrue(block.indexOf("startCurrentFileSession(attempt)") > gate)
        assertTrue(block.contains("return"))
    }

    @Test
    fun `等待重查直接接受目标时必须补做START_FILE会话初始化`() {
        val source = source("java/is/xyz/mpv/MPVActivity.kt")
        val retry = source.substringAfter("private fun retryPendingPlaylistStart")
            .substringBefore("private fun pendingPlaylistStartAction")

        assertTrue(retry.contains("startCurrentFileSession(attempt)"))
        assertTrue(retry.contains("MpvEvent.MPV_EVENT_START_FILE"))
    }

    @Test
    fun `发出精确起播切换后继续重查直到目标索引生效`() {
        val source = source("java/is/xyz/mpv/MPVActivity.kt")
        val retry = source.substringAfter("private fun retryPendingPlaylistStart")
            .substringBefore("private fun pendingPlaylistStartAction")
        val event = source.substringAfter("override fun eventStartFile(entryId: Long)")
            .substringBefore("if (eventId == MpvEvent.MPV_EVENT_FILE_LOADED)")

        assertTrue(retry.substringAfter("is PlaylistStartAction.Switch")
            .substringBefore("PlaylistStartAction.Accept")
            .contains("schedulePendingPlaylistStartRetry(attempt)"))
        assertTrue(event.substringAfter("is PlaylistStartAction.Switch")
            .substringBefore("PlaylistStartAction.Accept")
            .contains("schedulePendingPlaylistStartRetry(attempt)"))
    }

    @Test
    fun `播放器上一项下一项继续使用mpv播放列表和历史栅栏`() {
        val source = source("java/is/xyz/mpv/MPVActivity.kt")
        val prev = source.substringAfter("private fun playlistPrev")
            .substringBefore("private fun playlistNext")
        val next = source.substringAfter("private fun playlistNext")
            .substringBefore("private fun showToast")
        assertTrue(prev.contains("flushHistoryForSwitch"))
        assertTrue(prev.contains("playlist-prev"))
        assertTrue(prev.contains("playlistNavigationTarget"))
        assertTrue(prev.contains("playlist-play-index"))
        assertTrue(next.contains("flushHistoryForSwitch"))
        assertTrue(next.contains("playlist-next"))
        assertTrue(next.contains("playlistNavigationTarget"))
        assertTrue(next.contains("playlist-play-index"))
        assertTrue(source.contains("KEYCODE_MEDIA_NEXT -> playlistNext()"))
        assertTrue(source.contains("KEYCODE_MEDIA_PREVIOUS -> playlistPrev()"))
    }
}
