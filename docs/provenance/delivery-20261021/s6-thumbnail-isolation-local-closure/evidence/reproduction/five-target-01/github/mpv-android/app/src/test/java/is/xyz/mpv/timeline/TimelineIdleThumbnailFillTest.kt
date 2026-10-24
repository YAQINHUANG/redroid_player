package `is`.xyz.mpv.timeline

import android.graphics.Bitmap
import android.graphics.Color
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

/**
 * IdleCurrentFrameFill：缩放期零 grab；暂停详情可填当前帧进 memory cache；MainGrab 不回潮。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TimelineIdleThumbnailFillTest {

    @Test
    fun globalGateGap_blocksCachedReadsAndNewOldMediaRequests_thenBRefills() {
        TimelinePausedCacheFillTest.IsolationFixture(deferredIdle = true).use { f ->
            f.bind("file:///tmp/gap-a.mkv")
            f.fillWorker()
            f.assertColor(Color.RED)
            val decodes = f.requests.size
            val grabs = f.grabCount
            MpvCommandGate.invalidateMediaGeneration()
            f.refresh()
            f.assertEmpty()
            f.controller.maybeScheduleIdleFillForTest()
            f.controller.maybeSchedulePausedAdjacentFillForTest()
            f.executor.runAll()
            while (f.idle.isNotEmpty()) f.idle.removeFirst().invoke()
            f.flushMain()
            assertEquals(decodes, f.requests.size)
            assertEquals(grabs, f.grabCount)
            f.assertEmpty()
            f.color = Color.BLUE
            f.bind("file:///tmp/gap-b.mkv", invalidate = false)
            f.fillWorker()
            assertEquals(f.slots.map { f.uri to it.tCenter }, f.requests.drop(decodes))
            f.assertColor(Color.BLUE)
        }
    }

    @Test
    fun idleRawAlreadyReturned_globalGateGap_dropsApply_withoutRecycling() {
        assertLateIdle(gateOnly = true)
    }

    @Test
    fun idleRawAlreadyReturned_mediaSwitch_doesNotMutateNewIdleBatch() {
        assertLateIdle(gateOnly = false)
    }

    private fun assertLateIdle(gateOnly: Boolean) {
        TimelinePausedCacheFillTest.IsolationFixture(deferredIdle = true).use { f ->
            f.bind("file:///tmp/idle-a.mkv")
            f.controller.maybeScheduleIdleFillForTest()
            assertEquals(1, f.idle.size)
            f.idle.removeFirst().invoke()
            assertEquals(1, f.grabCount)
            val raw = f.heldRaw.single()
            assertEquals(0, f.cache.size())
            MpvCommandGate.invalidateMediaGeneration()
            if (!gateOnly) {
                f.uri = "file:///tmp/idle-b.mkv"
                f.controller.setPlaybackUri(f.uri)
                f.color = Color.BLUE
                f.controller.maybeScheduleIdleFillForTest()
                assertEquals(1, f.idle.size)
            }
            f.flushMain()
            assertEquals(0, f.cache.size())
            f.assertEmpty()
            assertEquals(1, f.grabCount)
            assertEquals(0, f.requests.size)
            assertFalse(raw.isRecycled)
            if (gateOnly) {
                f.color = Color.BLUE
                f.bind("file:///tmp/idle-b.mkv", invalidate = false)
                f.controller.maybeScheduleIdleFillForTest()
            }
            assertEquals(1, f.idle.size)
            f.rawWidth = 320
            f.rawHeight = 180
            f.idle.removeFirst().invoke()
            f.flushMain()
            assertEquals("B 当前桶真实 grab 一次", 2, f.grabCount)
            val bucket = f.bucketFor(f.controller.model.playheadT)
            val key = f.controller.thumbnailKeyForTest(bucket)
            val bitmap = f.cache.get(key) as Bitmap
            assertEquals(Color.BLUE, bitmap.getPixel(0, 0))
            for (view in listOf(f.mini, f.detail)) {
                assertEquals(Color.BLUE, view.bitmapForSlotForTest(bucket, f.controller.model.playheadT)!!.getPixel(0, 0))
            }
            assertFalse(raw.isRecycled)
        }
    }

    @Test
    fun seekFreezeRawAlreadyReturned_mediaSwitch_doesNotShowOldFreezeOrSeek() {
        TimelinePausedCacheFillTest.IsolationFixture(worker = false, deferredIdle = true, mainSeek = true).use { f ->
            f.bind("nassmb://smb/test/seek-a.mkv")
            f.controller.maybeSchedulePausedAdjacentFillForTest()
            assertEquals(1, f.idle.size)
            f.idle.removeFirst().invoke()
            assertEquals(1, f.grabCount)
            val raw = f.heldRaw.single()
            MpvCommandGate.invalidateMediaGeneration()
            f.uri = "nassmb://smb/test/seek-b.mkv"
            f.controller.setPlaybackUri(f.uri)
            f.color = Color.BLUE
            f.controller.maybeSchedulePausedAdjacentFillForTest()
            f.flushMain()
            assertEquals("A freeze 晚到不得触发 seek", 0, f.seeks.size)
            assertEquals(null, f.freeze)
            assertTrue("B 的 seek session 必须保留", f.controller.pausedFillActiveForTest)
            f.idle.removeFirst().invoke()
            f.flushMain()
            assertEquals(1, f.seeks.size)
            assertEquals(Color.BLUE, f.freeze!!.getPixel(0, 0))
            assertFalse(raw.isRecycled)
        }
    }

    @Test
    fun seekSlotRawAlreadyReturned_gateGap_doesNotPutOrAdvance_thenNewBCompletesSlot() {
        TimelinePausedCacheFillTest.IsolationFixture(worker = false, deferredIdle = true, mainSeek = true).use { f ->
            f.bind("nassmb://smb/test/grab-a.mkv")
            f.controller.maybeSchedulePausedAdjacentFillForTest()
            f.idle.removeFirst().invoke()
            f.flushMain()
            assertEquals(1, f.seeks.size)
            f.controller.onMpvPlaybackRestart()
            assertEquals(1, f.idle.size)
            f.idle.removeFirst().invoke()
            assertEquals(2, f.grabCount)
            MpvCommandGate.invalidateMediaGeneration()
            f.flushMain()
            assertEquals(0, f.cache.size())
            assertEquals("旧 grab 不能推进下一次 seek", 1, f.seeks.size)
            f.color = Color.BLUE
            f.bind("nassmb://smb/test/grab-b.mkv", invalidate = false)
            f.controller.maybeSchedulePausedAdjacentFillForTest()
            f.idle.removeFirst().invoke()
            f.flushMain()
            assertEquals(2, f.seeks.size)
            val target = f.seeks.last()
            f.controller.onMpvPlaybackRestart()
            f.idle.removeFirst().invoke()
            f.flushMain()
            val bucket = f.bucketFor(target)
            assertEquals(Color.BLUE, (f.cache.get(f.controller.thumbnailKeyForTest(bucket)) as Bitmap).getPixel(0, 0))
            assertEquals("B 当前槽成功后恰好推进一次", 3, f.seeks.size)
        }
    }

    @Test
    fun releaseTwice_withPostedWorkerFrames_destroysOnce_andSetterCannotRevive() {
        TimelinePausedCacheFillTest.IsolationFixture(deferredIdle = true).use { f ->
            f.bind("file:///tmp/release.mkv")
            f.controller.maybeSchedulePausedAdjacentFillForTest()
            f.executor.runAll()
            val before = f.requests.size
            assertEquals(f.slots.size, before)
            f.controller.release()
            f.controller.release()
            f.executor.runAll()
            f.flushMain()
            f.controller.releaseAndWait()
            f.controller.setPlaybackUri("file:///tmp/revive.mkv")
            f.controller.maybeScheduleIdleFillForTest()
            f.controller.maybeSchedulePausedAdjacentFillForTest()
            f.refresh()
            f.executor.runAll()
            f.flushMain()
            f.assertEmpty()
            assertEquals(0, f.cache.size())
            assertEquals(before, f.requests.size)
            assertEquals(0, f.grabCount)
            assertEquals(0, f.idle.size)
            assertEquals(1, f.destroyCount)
            assertEquals(f.sessionsAcquired, f.sessionsReleased)
        }
    }

    @Test
    fun releaseTwice_withPostedIdleRaw_doesNotResurrectCacheOrView() {
        TimelinePausedCacheFillTest.IsolationFixture(deferredIdle = true).use { f ->
            f.bind("file:///tmp/release-idle.mkv")
            f.controller.maybeScheduleIdleFillForTest()
            f.idle.removeFirst().invoke()
            assertEquals(1, f.grabCount)
            f.controller.release()
            f.controller.release()
            f.executor.runAll()
            f.flushMain()
            f.assertEmpty()
            assertEquals(0, f.cache.size())
            assertEquals(1, f.grabCount)
            assertEquals(1, f.destroyCount)
            assertFalse(f.heldRaw.single().isRecycled)
        }
    }

    @Before
    fun resetOperatingFlag() {
        TimelineController.setOperatingFlag(false)
    }

    @Test
    fun densityGesture_active_doesNotInvokeFrameSource() {
        val source = CountingFrameSource()
        val host = DetailPausedHost()
        val controller = TimelineController(
            host = host,
            memoryCache = ThumbnailMemoryCache(),
            enabled = true,
            frameSource = source,
            idleGrabDispatcher = IdleGrabDispatcher { it() }
        )
        controller.onDurationOrViewport(120.0, 800f)
        controller.beginDensityGestureForTest()
        controller.maybeScheduleIdleFillForTest()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(0, source.grabCount)
    }

    @Test
    fun scrub_active_doesNotInvokeFrameSource() {
        val source = CountingFrameSource()
        val host = DetailPausedHost()
        val controller = TimelineController(
            host = host,
            memoryCache = ThumbnailMemoryCache(),
            enabled = true,
            frameSource = source,
            idleGrabDispatcher = IdleGrabDispatcher { it() }
        )
        controller.onDurationOrViewport(120.0, 800f)
        controller.beginScrubForTest()
        controller.maybeScheduleIdleFillForTest()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(0, source.grabCount)
        controller.endScrubForTest(0.0)
        TimelineController.setOperatingFlag(false)
    }

    @Test
    fun pausedDetail_emptyBucket_invokesFrameSourceOnceAndCaches() {
        val bmp = Bitmap.createBitmap(32, 18, Bitmap.Config.ARGB_8888)
        val source = CountingFrameSource(bmp)
        val cache = ThumbnailMemoryCache()
        val host = DetailPausedHost()
        val controller = TimelineController(
            host = host,
            memoryCache = cache,
            enabled = true,
            frameSource = source,
            idleGrabDispatcher = IdleGrabDispatcher { it() }
        )
        controller.onDurationOrViewport(120.0, 800f)
        controller.onPlaybackTime(12.0)
        shadowOf(Looper.getMainLooper()).idle()
        // onPlaybackTime 在详情可见且 bucket 变化时会调度；再显式调用确保覆盖
        controller.maybeScheduleIdleFillForTest()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue("暂停详情空桶应至少 grab 一次", source.grabCount >= 1)
        assertTrue("应写入 memory cache", cache.size() >= 1)
        assertEquals("Idle 当前帧写槽不得触发完整刷新", 0, controller.slotRefreshCountForTest)
    }

    @Test
    fun cancelDuringDensityGesture_discardsLateGrab() {
        val bmp = Bitmap.createBitmap(16, 9, Bitmap.Config.ARGB_8888)
        val source = CountingFrameSource(bmp)
        val cache = ThumbnailMemoryCache()
        val host = DetailPausedHost()
        var deferred: (() -> Unit)? = null
        val controller = TimelineController(
            host = host,
            memoryCache = cache,
            enabled = true,
            frameSource = source,
            idleGrabDispatcher = IdleGrabDispatcher { block -> deferred = block }
        )
        controller.onDurationOrViewport(120.0, 800f)
        controller.onPlaybackTime(5.0)
        controller.maybeScheduleIdleFillForTest()
        assertTrue(deferred != null)
        controller.beginDensityGestureForTest()
        deferred!!.invoke()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("缩放激活后晚到结果不得入缓存", 0, cache.size())
    }

    @Test
    fun pausedMini_emptyBucket_invokesFrameSourceOnceAndCaches() {
        val bmp = Bitmap.createBitmap(32, 18, Bitmap.Config.ARGB_8888)
        val source = CountingFrameSource(bmp)
        val cache = ThumbnailMemoryCache()
        val host = MiniPausedHost()
        val controller = TimelineController(
            host = host,
            memoryCache = cache,
            enabled = true,
            frameSource = source,
            idleGrabDispatcher = IdleGrabDispatcher { it() }
        )
        controller.onDurationOrViewport(120.0, 800f)
        controller.onPlaybackTime(12.0)
        shadowOf(Looper.getMainLooper()).idle()
        controller.maybeScheduleIdleFillForTest()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue("迷你条暂停空桶应至少 grab 一次", source.grabCount >= 1)
        assertTrue("应写入 memory cache", cache.size() >= 1)
        assertEquals("Idle 当前帧写槽不得触发完整刷新", 0, controller.slotRefreshCountForTest)
    }

    @Test
    fun mainGrabStillAbsentFromClasspath() {
        val exists = runCatching {
            Class.forName("is.xyz.mpv.timeline.MainGrabThumbnailProvider")
        }.isSuccess
        assertFalse(
            "MainGrabThumbnailProvider 必须从生产代码删除，禁止再接线为 Scrub 预览",
            exists
        )
    }

    private class CountingFrameSource(
        private val bitmap: Bitmap? = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
    ) : CurrentFrameThumbnailSource {
        var grabCount = 0
        override fun grabCurrentFrame(dimension: Int): Bitmap? {
            grabCount++
            return bitmap
        }
    }

    private class DetailPausedHost : TimelineController.Host {
        private var pausedState = true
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
        override fun timePosSec(): Double = 0.0
        override fun showDetail(show: Boolean) {}
        override fun isDetailVisible(): Boolean = true
        override fun miniStrip(): TimelineStripView? = null
        override fun detailStrip(): TimelineStripView? = null
        override fun onTimelineSeekCommitted(t: Double) {}
        override fun gestureLock(): TimelineGestureLock = lock
        override fun setUserOperatingTimeline(active: Boolean) {}
        override fun setDetailHud(text: String) {}
    }

    /** 详情关闭：按迷你条契约（无 View 夹具仍应放行 filmstripVisible）。 */
    private class MiniPausedHost : TimelineController.Host {
        private var pausedState = true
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
        override fun timePosSec(): Double = 0.0
        override fun showDetail(show: Boolean) {}
        override fun isDetailVisible(): Boolean = false
        override fun miniStrip(): TimelineStripView? = null
        override fun detailStrip(): TimelineStripView? = null
        override fun onTimelineSeekCommitted(t: Double) {}
        override fun gestureLock(): TimelineGestureLock = lock
        override fun setUserOperatingTimeline(active: Boolean) {}
        override fun setDetailHud(text: String) {}
    }
}
