package `is`.xyz.mpv.timeline

import android.graphics.Bitmap
import android.os.Looper
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TimelineDensityQuiescenceTest {

    @Test
    fun pinchEndsBeforeQuiescence_doesNotResumeFillUntilAcknowledged() {
        val decodeEntered = CountDownLatch(1)
        val allowDecodeToFinish = CountDownLatch(1)
        val sessionReleased = CountDownLatch(1)
        val secondDecodeEntered = CountDownLatch(1)
        val decodeCount = AtomicInteger(0)
        val bitmap = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
        val source = object : FilmstripFrameSource {
            override fun decode(uri: String, tSec: Double, maxWidth: Int, maxHeight: Int): Bitmap? {
                if (decodeCount.incrementAndGet() == 1) {
                    decodeEntered.countDown()
                    allowDecodeToFinish.await(3, TimeUnit.SECONDS)
                } else {
                    secondDecodeEntered.countDown()
                }
                return bitmap
            }

            override fun releaseSession() {
                sessionReleased.countDown()
            }
        }
        val executor = Executors.newSingleThreadExecutor()
        val controller = TimelineController(
            host = DetailHost(paused = true),
            memoryCache = ThumbnailMemoryCache(),
            enabled = true,
            frameSource = CountingFrameSource(bitmap),
            idleGrabDispatcher = IdleGrabDispatcher { it() },
            seekDispatcher = PausedFillSeekDispatcher { },
            filmstripFrameSource = source,
            filmstripWorkerExecutor = executor
        )

        controller.setPlaybackUri("file:///tmp/test.mkv")
        controller.onDurationOrViewport(120.0, 800f)
        controller.onPlaybackTime(12.0)
        shadowOf(Looper.getMainLooper()).idle()
        controller.maybeSchedulePausedAdjacentFillForTest()
        assertTrue(decodeEntered.await(3, TimeUnit.SECONDS))

        controller.beginDensityGestureForTest()
        assertFalse(controller.densityMediaQuiescedForTest)
        controller.endDensityGestureForTest()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(controller.densityQuiescencePendingForTest)
        assertFalse(
            "quiescence 确认前不得启动新的填槽 decode",
            secondDecodeEntered.await(100, TimeUnit.MILLISECONDS)
        )

        allowDecodeToFinish.countDown()
        assertTrue(sessionReleased.await(3, TimeUnit.SECONDS))
        val deadline = System.currentTimeMillis() + 3000L
        while (System.currentTimeMillis() < deadline && !controller.densityMediaQuiescedForTest) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(20L)
        }
        assertTrue("必须观察到 quiescence acknowledgement", controller.densityMediaQuiescedForTest)
        assertTrue("确认静默后才允许恢复填槽", secondDecodeEntered.await(3, TimeUnit.SECONDS))

        controller.release()
        executor.shutdownNow()
    }

    private class CountingFrameSource(
        private val bitmap: Bitmap
    ) : CurrentFrameThumbnailSource {
        override fun grabCurrentFrame(dimension: Int): Bitmap = bitmap
    }

    private class DetailHost(paused: Boolean) : TimelineController.Host {
        private var pausedState = paused
        private val lock = TimelineGestureLock()

        override fun context(): android.content.Context =
            throw UnsupportedOperationException()
        override fun isPaused(): Boolean = pausedState
        override fun setPaused(paused: Boolean) { pausedState = paused }
        override fun isMuted(): Boolean = false
        override fun setMuted(muted: Boolean) {}
        override fun playbackSpeed(): Double = 1.0
        override fun setPlaybackSpeed(speed: Double) {}
        override fun durationSec(): Double = 120.0
        override fun timePosSec(): Double = 12.0
        override fun showDetail(show: Boolean) {}
        override fun isDetailVisible(): Boolean = true
        override fun miniStrip(): TimelineStripView? = null
        override fun detailStrip(): TimelineStripView? = null
        override fun onTimelineSeekCommitted(t: Double) {}
        override fun gestureLock(): TimelineGestureLock = lock
        override fun setUserOperatingTimeline(active: Boolean) {}
        override fun setDetailHud(text: String) {}
    }
}
