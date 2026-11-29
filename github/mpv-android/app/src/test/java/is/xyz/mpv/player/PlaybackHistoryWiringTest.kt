package `is`.xyz.mpv.player

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackHistoryWiringTest {
    private fun source(path: String): String = sequenceOf(
        File(path),
        File("app/$path"),
    ).first { it.isFile }.readText()

    @Test
    fun `播放器历史写入不再使用旧的GlobalScope退出路径`() {
        val activitySource = source("src/main/java/is/xyz/mpv/MPVActivity.kt")

        assertFalse(activitySource.contains("saveRecent()"))
        assertTrue(activitySource.contains("RecentPlaybackRecorder"))
        assertTrue(activitySource.contains("PlaybackCheckpointController"))
        assertTrue(activitySource.contains("absolute+exact"))
    }

    @Test
    fun `END_FILE必须使用Native原因判定自然播完`() {
        val activitySource = source("src/main/java/is/xyz/mpv/MPVActivity.kt")
        val nativeSource = source("src/main/jni/event.cpp")

        assertTrue(activitySource.contains("override fun eventEndFile(entryId: Long, reason: Int, insertedId: Long, insertedCount: Int)"))
        assertFalse(
            activitySource.substringAfter("override fun eventEndFile(entryId: Long, reason: Int, insertedId: Long, insertedCount: Int)")
                .substringBefore("override fun event(eventId: Int)")
                .contains("getPropertyBoolean(\"eof-reached\")"),
        )
        assertTrue(nativeSource.contains("mpv_event_end_file"))
        assertTrue(nativeSource.contains("mpv_MPVLib_eventEndFile"))
    }

    @Test
    fun `自然连播切换不得取消上一媒体的完成写入`() {
        val activitySource = source("src/main/java/is/xyz/mpv/MPVActivity.kt")
        val beginBlock = activitySource.substringAfter("private fun beginHistorySession(uri: String)")
            .substringBefore("private fun isHistoryCurrent")
        val enqueueBlock = activitySource.substringAfter("private fun enqueueHistoryAction")
            .substringBefore("private fun flushHistoryCheckpoint")

        assertFalse(beginBlock.contains("historyWriteJob?.cancel()"))
        assertFalse(enqueueBlock.contains("isHistoryCurrent(generation, uri)"))
        assertTrue(enqueueBlock.contains("historyDeleteRequested && generation == historyGeneration"))
    }

    @Test
    fun `历史落盘日志必须可复核且不得记录媒体URI`() {
        val activitySource = source("src/main/java/is/xyz/mpv/MPVActivity.kt")
        val writeBlock = activitySource.substringAfter("private suspend fun writeHistoryAction")
            .substringBefore("private fun enqueueHistoryAction")

        assertTrue(writeBlock.contains("event=history_write"))
        assertTrue(writeBlock.contains("generation="))
        assertTrue(writeBlock.contains("status="))
        assertFalse(writeBlock.contains("uri="))
    }

    @Test
    fun `后台自然播完后的完成写入不得被销毁取消`() {
        val activitySource = source("src/main/java/is/xyz/mpv/MPVActivity.kt")
        val destroyBlock = activitySource.substringAfter("override fun onDestroy()")
            .substringBefore("override fun onNewIntent")

        assertFalse(destroyBlock.contains("if (historyExitRequested && !historyDeleteRequested)"))
        assertTrue(destroyBlock.contains("historyWriteJob?.invokeOnCompletion"))
    }
}
