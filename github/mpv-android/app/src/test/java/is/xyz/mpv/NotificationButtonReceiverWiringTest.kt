package `is`.xyz.mpv

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationButtonReceiverWiringTest {
    private fun source(name: String): String = sequenceOf(
        File("src/main/java/is/xyz/mpv/$name.kt"),
        File("app/src/main/java/is/xyz/mpv/$name.kt"),
    ).first { it.isFile }.readText()

    @Test
    fun `通知控制使用当前Activity的播放与队列操作`() {
        val receiver = source("NotificationButtonReceiver")
        val activity = source("MPVActivity")
        assertTrue(receiver.contains("MPVActivity.dispatchPlaybackNotification"))
        assertFalse(receiver.contains("MPVLib.command"))
        val dispatch = activity.substringAfter("internal fun dispatchPlaybackNotification").substringBefore("\n        }")
        assertTrue(dispatch.contains("activeNotificationPlayer ?: return"))
        assertTrue(dispatch.contains("owner.requestPlaybackPause()"))
        assertTrue(dispatch.contains("owner.playlistPrev()"))
        assertTrue(dispatch.contains("owner.playlistNext()"))
    }
}
