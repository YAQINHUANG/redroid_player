package `is`.xyz.mpv

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationButtonReceiverWiringTest {

    private val source: String by lazy {
        sequenceOf(
            File("src/main/java/is/xyz/mpv/NotificationButtonReceiver.kt"),
            File("app/src/main/java/is/xyz/mpv/NotificationButtonReceiver.kt"),
        ).first { it.isFile }.readText()
    }

    @Test
    fun `通知前后切换必须失效旧媒体命令并串行发送新命令`() {
        val playPauseStart = source.indexOf("\"\$PREFIX.PLAY_PAUSE\"")
        val previousStart = source.indexOf("\"\$PREFIX.ACTION_PREV\"")
        val previousEnd = source.indexOf("\"\$PREFIX.ACTION_NEXT\"", previousStart)
        val nextStart = previousEnd
        val nextEnd = source.indexOf("}", nextStart)

        assertTrue(playPauseStart >= 0)
        assertTrue(previousStart >= 0)
        assertTrue(previousEnd > previousStart)
        assertTrue(nextStart >= 0)
        assertTrue(nextEnd > nextStart)

        val playPauseBody = source.substring(playPauseStart, previousStart)
        val previousBody = source.substring(previousStart, previousEnd)
        val nextBody = source.substring(nextStart, nextEnd)
        assertTrue(playPauseBody.contains("MpvCommandGate.executeForCurrentMedia"))
        assertTrue(previousBody.contains("val mediaGeneration = MpvCommandGate.invalidateMediaGeneration()"))
        assertTrue(previousBody.contains("val gestureEpoch = MpvCommandGate.currentGestureEpoch()"))
        assertTrue(previousBody.contains("MpvCommandGate.executeForMediaAndGestureGeneration(mediaGeneration, gestureEpoch, block ="))
        assertTrue(nextBody.contains("val mediaGeneration = MpvCommandGate.invalidateMediaGeneration()"))
        assertTrue(nextBody.contains("val gestureEpoch = MpvCommandGate.currentGestureEpoch()"))
        assertTrue(nextBody.contains("MpvCommandGate.executeForMediaAndGestureGeneration(mediaGeneration, gestureEpoch, block ="))
    }
}
