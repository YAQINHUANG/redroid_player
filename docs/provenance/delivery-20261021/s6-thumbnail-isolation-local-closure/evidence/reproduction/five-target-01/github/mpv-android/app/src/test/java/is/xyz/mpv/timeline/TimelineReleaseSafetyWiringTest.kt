package `is`.xyz.mpv.timeline

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class TimelineReleaseSafetyWiringTest {

    private val source: String by lazy {
        listOf(
            File("src/main/java/is/xyz/mpv/timeline/TimelineController.kt"),
            File("app/src/main/java/is/xyz/mpv/timeline/TimelineController.kt")
        ).first { it.isFile }.readText()
    }

    private val dispatcherSource: String by lazy {
        listOf(
            File("src/main/java/is/xyz/mpv/timeline/CurrentFrameThumbnailSource.kt"),
            File("app/src/main/java/is/xyz/mpv/timeline/CurrentFrameThumbnailSource.kt")
        ).first { it.isFile }.readText()
    }

    @Test
    fun release_suspendsMediaAccessBeforeCancelingScrub() {
        val releaseStart = source.indexOf("private fun releaseInternal")
        val releaseEnd = source.indexOf("companion object", releaseStart)
        val releaseBody = source.substring(releaseStart, releaseEnd)
        val suspendIndex = releaseBody.indexOf("mediaAccessSuspended = true")
        val cancelIndex = releaseBody.indexOf("cancelScrub()")

        assertTrue("releaseInternal must suspend media access", suspendIndex >= 0)
        assertTrue(
            "releaseInternal must suspend media access before cancelScrub",
            suspendIndex < cancelIndex
        )
    }

    @Test
    fun exactSeek_dropsCommandsAfterRelease() {
        val dispatchStart = source.indexOf("private fun dispatchExactSeek")
        val dispatchEnd = source.indexOf("private fun ", dispatchStart + 1)
        val dispatchBody = source.substring(dispatchStart, dispatchEnd)

        assertTrue(
            "dispatchExactSeek must reject released controllers",
            dispatchBody.contains("released || mediaAccessSuspended") &&
                dispatchBody.contains("return@executeForMediaAndGestureGeneration")
        )
    }

    @Test
    fun mediaSwitch_invalidatesQueuedTimelineCommands() {
        val setUriStart = source.indexOf("fun setPlaybackUri")
        val setUriEnd = source.indexOf("private fun clearTimelineBitmaps", setUriStart)
        val setUriBody = source.substring(setUriStart, setUriEnd)

        assertTrue(source.contains("mediaAccessGeneration"))
        assertTrue(setUriBody.contains("mediaAccessGeneration.incrementAndGet()"))
        assertTrue(setUriBody.contains("cancelCacheFill()"))
        assertTrue(source.contains("mediaGeneration != mediaAccessGeneration.get()"))
    }

    @Test
    fun queuedTimelineCommands_mustAlsoHonorGlobalMediaGeneration() {
        val setUriStart = source.indexOf("fun setPlaybackUri")
        val setUriEnd = source.indexOf("private fun clearTimelineBitmaps", setUriStart)
        val setUriBody = source.substring(setUriStart, setUriEnd)

        assertTrue(source.contains("private var commandMediaGeneration"))
        assertTrue(
            setUriBody.contains("val currentCommandGeneration = MpvCommandGate.currentMediaGeneration()") &&
                setUriBody.contains("commandMediaGeneration != currentCommandGeneration") &&
                setUriBody.indexOf("commandMediaGeneration != currentCommandGeneration") in
                0 until setUriBody.indexOf("commandMediaGeneration = currentCommandGeneration")
        )
        assertTrue(source.contains("MpvCommandGate.executeForMediaAndGestureGeneration("))
        assertTrue(source.contains("val gestureEpoch = MpvCommandGate.currentGestureEpoch()"))
        assertTrue(source.contains("MpvCommandGate.invalidateGestureEpoch()"))
        assertTrue(source.contains("commandGeneration != MpvCommandGate.currentMediaGeneration()"))
        assertTrue(source.contains("cancelAndNotifyQuiesced"))
        assertTrue(source.contains("DENSITY_QUIESCENCE_TIMEOUT_MS"))
        assertTrue(source.contains("densityMediaQuiesced"))
        assertTrue(dispatcherSource.contains("MpvCommandGate.executeForCurrentMedia(block)"))
        assertTrue(!source.contains("MpvCommandGate.execute {"))
    }
}
