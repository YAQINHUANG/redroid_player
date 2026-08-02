package `is`.xyz.mpv.timeline

import android.graphics.Bitmap
import android.os.Looper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.Executors

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TimelinePausedCacheFillTest {

    @Before
    fun resetFlags() {
        TimelineController.setOperatingFlag(false)
        TimelineController.setPausedAdjacentFillActive(false)
        TimelineController.useMainSeekFill = false
    }

    @Test
    fun pausedFill_usesCacheWorker_zeroMainSeek() {
        val seeks = mutableListOf<Double>()
        val bmp = Bitmap.createBitmap(32, 18, Bitmap.Config.ARGB_8888)
        val cache = ThumbnailMemoryCache()
        val host = DetailHost(paused = true)
        val syncExec = Executors.newSingleThreadExecutor()
        val filmSource = object : FilmstripFrameSource {
            override fun decode(uri: String, tSec: Double, maxWidth: Int, maxHeight: Int): Bitmap? = bmp
        }
        val controller = TimelineController(
            host = host,
            memoryCache = cache,
            enabled = true,
            frameSource = CountingFrameSource(bmp),
            idleGrabDispatcher = IdleGrabDispatcher { it() },
            seekDispatcher = PausedFillSeekDispatcher { seeks.add(it) },
            filmstripFrameSource = filmSource,
            filmstripWorkerExecutor = syncExec
        )
        controller.setPlaybackUri("file:///tmp/test.mkv")
        controller.onDurationOrViewport(120.0, 800f)
        controller.model.setDensityPxPerSec(40f)
        controller.onPlaybackTime(12.0)
        shadowOf(Looper.getMainLooper()).idle()
        cache.clear()
        seeks.clear()
        controller.maybeSchedulePausedAdjacentFillForTest()
        // 抽帧在 worker 线程；回调回主线程
        val deadline = System.currentTimeMillis() + 3000
        while (System.currentTimeMillis() < deadline && cache.size() < 1) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("cache-fill 不得主 seek", 0, seeks.size)
        assertTrue("应写入 cache", cache.size() >= 1)
        controller.release()
        syncExec.shutdownNow()
    }

    @Test
    fun pauseEvent_publishesCachedWindowBeforeStartingFill() {
        val bmp = Bitmap.createBitmap(32, 18, Bitmap.Config.ARGB_8888)
        val cache = ThumbnailMemoryCache()
        val host = DetailHost(paused = true)
        val controller = TimelineController(
            host = host,
            memoryCache = cache,
            enabled = true,
            frameSource = CountingFrameSource(bmp),
            idleGrabDispatcher = IdleGrabDispatcher { it() }
        )
        controller.onDurationOrViewport(120.0, 800f)
        shadowOf(Looper.getMainLooper()).idle()
        cache.put(
            TimelineThumbnailKeys.forBucket(
                controller.model,
                controller.model.let { ThumbnailSlotPlanner().bucketFor(it, it.playheadT) }
            ),
            bmp,
            bmp.byteCount
        )
        val baseline = controller.slotRefreshCountForTest

        controller.onHostPauseChanged(true)
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals("暂停事件应先发布一次当前缓存窗口", baseline + 1, controller.slotRefreshCountForTest)
        controller.release()
    }

    @Test
    fun repeatedPauseEvents_publishCachedWindowOnce() {
        val bmp = Bitmap.createBitmap(32, 18, Bitmap.Config.ARGB_8888)
        val cache = ThumbnailMemoryCache()
        val host = DetailHost(paused = true)
        val controller = TimelineController(
            host = host,
            memoryCache = cache,
            enabled = true,
            frameSource = CountingFrameSource(bmp),
            idleGrabDispatcher = IdleGrabDispatcher { it() }
        )
        controller.onDurationOrViewport(120.0, 800f)
        shadowOf(Looper.getMainLooper()).idle()
        val bucket = ThumbnailSlotPlanner().bucketFor(controller.model, controller.model.playheadT)
        cache.put(
            TimelineThumbnailKeys.forBucket(controller.model, bucket),
            bmp,
            bmp.byteCount
        )

        controller.onHostPauseChanged(true)
        shadowOf(Looper.getMainLooper()).idle()
        val afterFirstPause = controller.slotRefreshCountForTest
        controller.onHostPauseChanged(true)
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals("同一暂停状态的重复事件不得重复完整刷新", afterFirstPause, controller.slotRefreshCountForTest)
        controller.release()
    }

    @Test
    fun pausedCacheFill_publishesEachFrameWithoutFullRefresh() {
        val bmp = Bitmap.createBitmap(32, 18, Bitmap.Config.ARGB_8888)
        val cache = ThumbnailMemoryCache()
        val syncExec = Executors.newSingleThreadExecutor()
        val filmSource = object : FilmstripFrameSource {
            override fun decode(uri: String, tSec: Double, maxWidth: Int, maxHeight: Int): Bitmap? = bmp
        }
        val controller = TimelineController(
            host = DetailHost(paused = true),
            memoryCache = cache,
            enabled = true,
            frameSource = CountingFrameSource(bmp),
            idleGrabDispatcher = IdleGrabDispatcher { it() },
            filmstripFrameSource = filmSource,
            filmstripWorkerExecutor = syncExec
        )
        controller.setPlaybackUri("file:///tmp/test.mkv")
        controller.onDurationOrViewport(120.0, 800f)
        controller.model.setDensityPxPerSec(40f)
        controller.onPlaybackTime(12.0)
        shadowOf(Looper.getMainLooper()).idle()
        cache.clear()
        val baseline = controller.slotRefreshCountForTest

        controller.maybeSchedulePausedAdjacentFillForTest()
        val deadline = System.currentTimeMillis() + 3000
        while (System.currentTimeMillis() < deadline && cache.size() < 1) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
        while (System.currentTimeMillis() < deadline && cache.size() < 3) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
        shadowOf(Looper.getMainLooper()).idle()

        assertTrue("应完成至少三个精确槽", cache.size() >= 3)
        assertEquals("逐槽填充不得重复完整刷新", baseline, controller.slotRefreshCountForTest)
        controller.release()
        syncExec.shutdownNow()
    }

    @Test
    fun densityGesture_cancelsCacheFill_zeroDecodeAfter() {
        val decodeCount = intArrayOf(0)
        val bmp = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
        val filmSource = object : FilmstripFrameSource {
            override fun decode(uri: String, tSec: Double, maxWidth: Int, maxHeight: Int): Bitmap? {
                decodeCount[0]++
                return bmp
            }
        }
        val syncExec = Executors.newSingleThreadExecutor()
        val host = DetailHost(paused = true)
        val controller = TimelineController(
            host = host,
            memoryCache = ThumbnailMemoryCache(),
            enabled = true,
            frameSource = CountingFrameSource(bmp),
            idleGrabDispatcher = IdleGrabDispatcher { it() },
            seekDispatcher = PausedFillSeekDispatcher { },
            filmstripFrameSource = filmSource,
            filmstripWorkerExecutor = syncExec
        )
        controller.setPlaybackUri("file:///tmp/test.mkv")
        controller.onDurationOrViewport(120.0, 800f)
        controller.beginDensityGestureForTest()
        controller.maybeSchedulePausedAdjacentFillForTest()
        shadowOf(Looper.getMainLooper()).idle()
        Thread.sleep(50)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(0, decodeCount[0])
        controller.release()
        syncExec.shutdownNow()
    }

    @Test
    fun killSwitch_useMainSeekFill_stillSeeks() {
        TimelineController.useMainSeekFill = true
        val seeks = mutableListOf<Double>()
        val bmp = Bitmap.createBitmap(32, 18, Bitmap.Config.ARGB_8888)
        lateinit var controller: TimelineController
        controller = TimelineController(
            host = DetailHost(paused = true),
            memoryCache = ThumbnailMemoryCache(),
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
        controller.maybeSchedulePausedAdjacentFillForTest()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(seeks.isNotEmpty())
        TimelineController.useMainSeekFill = false
        controller.release()
    }

    @Test
    fun nassmbUri_withSource_usesCacheFillNotSeek() {
        TimelineController.useMainSeekFill = false
        val seeks = mutableListOf<Double>()
        val bmp = Bitmap.createBitmap(32, 18, Bitmap.Config.ARGB_8888)
        val cache = ThumbnailMemoryCache()
        val syncExec = Executors.newSingleThreadExecutor()
        val filmSource = object : FilmstripFrameSource {
            override fun decode(uri: String, tSec: Double, maxWidth: Int, maxHeight: Int): Bitmap? = bmp
        }
        val controller = TimelineController(
            host = DetailHost(paused = true),
            memoryCache = cache,
            enabled = true,
            frameSource = CountingFrameSource(bmp),
            idleGrabDispatcher = IdleGrabDispatcher { it() },
            seekDispatcher = PausedFillSeekDispatcher { seeks.add(it) },
            filmstripFrameSource = filmSource,
            filmstripWorkerExecutor = syncExec
        )
        controller.setPlaybackUri("nassmb://smb/r1/Movies/test.mkv")
        controller.onDurationOrViewport(120.0, 800f)
        controller.onPlaybackTime(12.0)
        shadowOf(Looper.getMainLooper()).idle()
        cache.clear()
        seeks.clear()
        controller.maybeSchedulePausedAdjacentFillForTest()
        // 抽帧在 worker 线程；回调回主线程
        val deadline = System.currentTimeMillis() + 3000
        while (System.currentTimeMillis() < deadline && cache.size() < 1) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("nassmb 有源时不得主 seek", 0, seeks.size)
        assertTrue("应写入 cache", cache.size() >= 1)
        controller.release()
        syncExec.shutdownNow()
    }

    @Test
    fun nassmbUri_noSource_fallsBackToSeekFill() {
        TimelineController.useMainSeekFill = false
        val seeks = mutableListOf<Double>()
        val bmp = Bitmap.createBitmap(32, 18, Bitmap.Config.ARGB_8888)
        val cache = ThumbnailMemoryCache()
        lateinit var controller: TimelineController
        controller = TimelineController(
            host = DetailHost(paused = true),
            memoryCache = cache,
            enabled = true,
            frameSource = CountingFrameSource(bmp),
            idleGrabDispatcher = IdleGrabDispatcher { it() },
            seekDispatcher = PausedFillSeekDispatcher { t ->
                seeks.add(t)
                controller.onMpvPlaybackRestart()
            }
            // filmstripFrameSource = null → nassmb 回退 SEEK-B
        )
        controller.setPlaybackUri("nassmb://smb/r1/Movies/test.mkv")
        controller.onDurationOrViewport(120.0, 800f)
        controller.onPlaybackTime(12.0)
        shadowOf(Looper.getMainLooper()).idle()
        cache.clear()
        seeks.clear()
        controller.maybeSchedulePausedAdjacentFillForTest()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue("nassmb 无源时应走主 seek 填槽", seeks.isNotEmpty())
        controller.release()
    }

    private class CountingFrameSource(
        private val bitmap: Bitmap? = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
    ) : CurrentFrameThumbnailSource {
        override fun grabCurrentFrame(dimension: Int): Bitmap? = bitmap
    }

    private open class DetailHost(paused: Boolean) : TimelineController.Host {
        private var pausedState = paused
        private var mutedState = false
        private val lock = TimelineGestureLock()
        override fun context(): android.content.Context =
            throw UnsupportedOperationException()
        override fun isPaused(): Boolean = pausedState
        override fun setPaused(paused: Boolean) { pausedState = paused }
        override fun isMuted(): Boolean = mutedState
        override fun setMuted(muted: Boolean) { mutedState = muted }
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
