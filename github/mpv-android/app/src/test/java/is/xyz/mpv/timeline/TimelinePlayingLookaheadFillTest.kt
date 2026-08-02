package `is`.xyz.mpv.timeline

import android.graphics.Bitmap
import android.os.Looper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * R0-TL-PLAY-ZERO：PLAY-A 播放中 lookahead 已废止；调用入口须零副作用。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TimelinePlayingLookaheadFillTest {

    @Before
    fun resetFlags() {
        TimelineController.setOperatingFlag(false)
        TimelineController.setPausedAdjacentFillActive(false)
    }

    @Test
    fun playing_1x_doesNotDispatchLookahead() {
        val seeks = mutableListOf<Double>()
        val bmp = Bitmap.createBitmap(32, 18, Bitmap.Config.ARGB_8888)
        val cache = ThumbnailMemoryCache()
        val host = PlayingHost(paused = false, speed = 1.0)
        lateinit var controller: TimelineController
        controller = TimelineController(
            host = host,
            memoryCache = cache,
            enabled = true,
            frameSource = CountingFrameSource(bmp),
            idleGrabDispatcher = IdleGrabDispatcher { it() },
            seekDispatcher = PausedFillSeekDispatcher { t ->
                seeks.add(t)
                controller.onMpvPlaybackRestart()
            }
        )
        controller.onDurationOrViewport(120.0, 800f)
        controller.onPlaybackTime(12.0)
        shadowOf(Looper.getMainLooper()).idle()
        val slotPlanner = ThumbnailSlotPlanner()
        val playheadBucket = slotPlanner.bucketFor(controller.model, 12.0)
        cache.clear()
        cache.put(
            TimelineThumbnailKeys.forBucket(controller.model, playheadBucket),
            bmp,
            bmp.byteCount
        )
        seeks.clear()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("1× 播放不得 seek 邻槽（PLAY-A 废止）", 0, seeks.size)
        assertFalse(host.isPaused())
    }

    @Test
    fun playing_speed2_doesNotDispatchPlayLookahead() {
        val seeks = mutableListOf<Double>()
        val host = PlayingHost(paused = false, speed = 2.0)
        val controller = TimelineController(
            host = host,
            memoryCache = ThumbnailMemoryCache(),
            enabled = true,
            frameSource = CountingFrameSource(),
            idleGrabDispatcher = IdleGrabDispatcher { it() },
            seekDispatcher = PausedFillSeekDispatcher { seeks.add(it) }
        )
        controller.onDurationOrViewport(120.0, 800f)
        controller.onPlaybackTime(12.0)
        shadowOf(Looper.getMainLooper()).idle()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(0, seeks.size)
        assertFalse(host.isPaused())
    }

    @Test
    fun playing_speed4_withHeadlessSource_doesNotDispatchCacheFill() {
        val bmp = Bitmap.createBitmap(32, 18, Bitmap.Config.ARGB_8888)
        var decodeCount = 0
        val filmSource = object : FilmstripFrameSource {
            override fun decode(uri: String, tSec: Double, maxWidth: Int, maxHeight: Int): Bitmap? {
                decodeCount++
                return bmp
            }
        }
        val host = PlayingHost(paused = false, speed = 4.0)
        val controller = TimelineController(
            host = host,
            memoryCache = ThumbnailMemoryCache(),
            enabled = true,
            filmstripFrameSource = filmSource,
            filmstripWorkerExecutor = java.util.concurrent.Executor { it.run() }
        )
        controller.setPlaybackUri("file:///tmp/test-4k.mkv")
        controller.onDurationOrViewport(120.0, 800f)
        controller.onPlaybackTime(12.0)
        shadowOf(Looper.getMainLooper()).idle()
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals("4x 播放时不得启动 headless cache-fill", 0, decodeCount)
        assertFalse(host.isPaused())
        controller.releaseAndWait()
    }

    @Test
    fun playing_speed1_withHeadlessSource_doesNotDispatchCacheFill() {
        val bmp = Bitmap.createBitmap(32, 18, Bitmap.Config.ARGB_8888)
        var decodeCount = 0
        val filmSource = object : FilmstripFrameSource {
            override fun decode(uri: String, tSec: Double, maxWidth: Int, maxHeight: Int): Bitmap? {
                decodeCount++
                return bmp
            }
        }
        val host = PlayingHost(paused = false, speed = 1.0)
        val controller = TimelineController(
            host = host,
            memoryCache = ThumbnailMemoryCache(),
            enabled = true,
            filmstripFrameSource = filmSource,
            filmstripWorkerExecutor = java.util.concurrent.Executor { it.run() }
        )
        controller.setPlaybackUri("file:///tmp/test-4k.mkv")
        controller.onDurationOrViewport(120.0, 800f)
        controller.onPlaybackTime(12.0)
        shadowOf(Looper.getMainLooper()).idle()
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals("正常播放时不得启动 headless cache-fill", 0, decodeCount)
        assertFalse(host.isPaused())
        controller.releaseAndWait()
    }

    @Test
    fun playing_openDetail_withHeadlessSource_doesNotDispatchCacheFill() {
        val bmp = Bitmap.createBitmap(32, 18, Bitmap.Config.ARGB_8888)
        var decodeCount = 0
        val filmSource = object : FilmstripFrameSource {
            override fun decode(uri: String, tSec: Double, maxWidth: Int, maxHeight: Int): Bitmap? {
                decodeCount++
                return bmp
            }
        }
        val host = PlayingHost(paused = false, speed = 1.0)
        val controller = TimelineController(
            host = host,
            memoryCache = ThumbnailMemoryCache(),
            enabled = true,
            filmstripFrameSource = filmSource,
            filmstripWorkerExecutor = java.util.concurrent.Executor { it.run() }
        )
        controller.setPlaybackUri("file:///tmp/test-4k.mkv")
        controller.onDurationOrViewport(120.0, 800f)

        controller.openDetail()
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals("播放中打开详情不得启动 headless cache-fill", 0, decodeCount)
        assertFalse(host.isPaused())
        controller.releaseAndWait()
    }

    @Test
    fun playing_pinchEnd_withHeadlessSource_doesNotDispatchCacheFill() {
        val bmp = Bitmap.createBitmap(32, 18, Bitmap.Config.ARGB_8888)
        var decodeCount = 0
        val filmSource = object : FilmstripFrameSource {
            override fun decode(uri: String, tSec: Double, maxWidth: Int, maxHeight: Int): Bitmap? {
                decodeCount++
                return bmp
            }
        }
        val host = PlayingHost(paused = false, speed = 1.0)
        val controller = TimelineController(
            host = host,
            memoryCache = ThumbnailMemoryCache(),
            enabled = true,
            filmstripFrameSource = filmSource,
            filmstripWorkerExecutor = java.util.concurrent.Executor { it.run() }
        )
        controller.setPlaybackUri("file:///tmp/test-4k.mkv")
        controller.onDurationOrViewport(120.0, 800f)

        controller.beginDensityGestureForTest()
        controller.endDensityGestureForTest()
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals("缩放结束恢复播放后不得启动 headless cache-fill", 0, decodeCount)
        assertFalse(host.isPaused())
        controller.releaseAndWait()
    }

    @Test
    fun densityGesture_doesNotDispatchPlayLookahead() {
        val seeks = mutableListOf<Double>()
        val host = PlayingHost(paused = false, speed = 1.0)
        val controller = TimelineController(
            host = host,
            memoryCache = ThumbnailMemoryCache(),
            enabled = true,
            frameSource = CountingFrameSource(),
            idleGrabDispatcher = IdleGrabDispatcher { it() },
            seekDispatcher = PausedFillSeekDispatcher { seeks.add(it) }
        )
        controller.onDurationOrViewport(120.0, 800f)
        controller.beginDensityGestureForTest()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(0, seeks.size)
    }

    private class CountingFrameSource(
        private val bitmap: Bitmap? = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
    ) : CurrentFrameThumbnailSource {
        override fun grabCurrentFrame(dimension: Int): Bitmap? = bitmap
    }

    private open class PlayingHost(
        paused: Boolean,
        private var speed: Double
    ) : TimelineController.Host {
        private var pausedState = paused
        private var mutedState = false
        private val lock = TimelineGestureLock()
        override fun context(): android.content.Context =
            throw UnsupportedOperationException()
        override fun isPaused(): Boolean = pausedState
        override fun setPaused(paused: Boolean) { pausedState = paused }
        override fun isMuted(): Boolean = mutedState
        override fun setMuted(muted: Boolean) { mutedState = muted }
        override fun playbackSpeed(): Double = speed
        override fun setPlaybackSpeed(speed: Double) { this.speed = speed }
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
