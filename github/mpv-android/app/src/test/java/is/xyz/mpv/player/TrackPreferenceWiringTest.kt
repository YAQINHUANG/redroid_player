package `is`.xyz.mpv.player

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** V1.6 MPVActivity 事件接线契约，防止核心状态机被 UI 生命周期绕开。 */
class TrackPreferenceWiringTest {

    private val source: String by lazy {
        sequenceOf(
            File("src/main/java/is/xyz/mpv/MPVActivity.kt"),
            File("app/src/main/java/is/xyz/mpv/MPVActivity.kt"),
            File("../src/main/java/is/xyz/mpv/MPVActivity.kt")
        ).first { it.isFile }.readText()
    }

    private val mpvViewSource: String by lazy {
        sequenceOf(
            File("src/main/java/is/xyz/mpv/MPVView.kt"),
            File("app/src/main/java/is/xyz/mpv/MPVView.kt"),
            File("../src/main/java/is/xyz/mpv/MPVView.kt")
        ).first { it.isFile }.readText()
    }

    @Test
    fun `START_FILE从mpv路径绑定当前会话`() {
        val block = source
            .substringAfter("private fun startCurrentFileSession")
            .substringBefore("override fun event")

        assertTrue(block.contains("MPVLib.getPropertyString(\"path\")"))
        assertTrue(block.contains("currentFilepath = uri"))
        assertTrue(block.contains("startTrackPreferenceSession(uri, generation)"))
    }

    @Test
    fun `新Intent不提前覆盖当前播放路径`() {
        val block = source
            .substringAfter("override fun onNewIntent")
            .substringBefore("private fun consumePendingPlayback")

        assertFalse(block.contains("currentFilepath ="))
        assertFalse(block.contains("timelineController?.setPlaybackUri"))
        val submit = source.substringAfter("private fun submitPlayback")
            .substringBefore("private fun updateAudioPresence")
        val initial = submit.substringAfter("if (pending.initial)").substringBefore("val foregroundRequest")
        assertTrue(initial.contains("currentFilepath ="))
        assertFalse(submit.substringAfter("val foregroundRequest").contains("currentFilepath ="))
    }

    @Test
    fun `后台trackList仍驱动偏好恢复`() {
        val block = source
            .substringAfter("override fun eventProperty(property: String)")
            .substringBefore("override fun eventProperty(property: String, value: Boolean)")

        assertTrue(block.indexOf("if (property == \"track-list\")") >= 0)
        assertTrue(
            block.indexOf("if (property == \"track-list\")") <
                block.indexOf("postActivityUi { eventPropertyUi(property, null, metaUpdated) }")
        )
        assertTrue(block.contains("applyTrackPreferences()"))
    }

    @Test
    fun `外挂扫描绑定生命周期并传播取消`() {
        val block = source
            .substringAfter("private fun scanAndAddExternalSubtitles")
            .substringBefore("private fun getLoadedExternalSubs")

        assertTrue(block.contains("lifecycleScope.launch"))
        assertTrue(block.contains("catch (e: CancellationException)"))
        assertTrue(block.contains("throw e"))
        assertTrue(block.contains("currentFilepath != uri"))
    }

    @Test
    fun `事件接线使用会话代次和销毁门禁`() {
        assertTrue(source.contains("trackPrefSession.startNewSession()"))
        assertTrue(source.contains("trackPrefSession.isCurrent(generation)"))
        assertTrue(source.contains("trackPrefSession.destroy()"))
        assertTrue(source.contains("eventUiHandler.removeCallbacksAndMessages(null)"))
    }

    @Test
    fun `人工添加外挂轨道进入pending状态`() {
        assertTrue(source.contains("pendingSubtitleAdd"))
        assertTrue(source.contains("pendingAudioAdd"))
        assertTrue(source.contains("pending.begin(generation, path)"))
        assertTrue(source.contains("addExternalTrack(\"sub-add\", path2)"))
        assertTrue(source.contains("addExternalTrack(\"audio-add\", path2)"))
        assertTrue(source.contains("consumePendingTrackAdditions("))
    }

    @Test
    fun `关闭自动加载时不恢复首选外挂字幕`() {
        val startBlock = source
            .substringAfter("private fun startTrackPreferenceSession")
            .substringBefore("private fun applyTrackPreferences")
        val loadBlock = source
            .substringAfter("private fun loadPreferredExternalTracks")
            .substringBefore("private fun scanAndAddExternalSubtitles")

        assertTrue(
            startBlock.contains(
                "loadPreferredExternalTracks(uri, generation, externalSubtitleAutoMatch)"
            )
        )
        assertTrue(loadBlock.contains("if (externalSubtitleAutoMatch)"))
    }

    @Test
    fun `mpv内建外挂自动加载关闭并由应用统一调度`() {
        assertTrue(
            mpvViewSource.contains(
                "MPVLib.setOptionString(\"sub-auto\", \"no\")"
            )
        )
    }
}
