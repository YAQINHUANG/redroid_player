package `is`.xyz.mpv.timeline

import android.graphics.Bitmap
import android.os.Looper
import android.view.View
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog

/**
 * R0-TL-ZOOM-VELOCITY：PinchZooming 起手 abandon + begin→end 零 seek/grab（计划 §4.3 / §5.1 / §3.0）。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TimelinePinchZoomZeroSideEffectTest {

    @Before
    fun resetFlags() {
        TimelineController.setOperatingFlag(false)
        TimelineController.setPausedAdjacentFillActive(false)
        // 本文件若干用例依赖 SEEK-B 基线 seek 列表
        TimelineController.useMainSeekFill = true
    }

    private fun awaitDensityAcknowledgement() {
        assertTrue(MpvCommandGate.awaitIdle(3_000L))
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun pinchBegin_abandonsPausedFillWithoutRestoreSeek() {
        val seeks = mutableListOf<Double>()
        val host = DetailHost(paused = true)
        lateinit var controller: TimelineController
        controller = TimelineController(
            host = host,
            memoryCache = ThumbnailMemoryCache(),
            enabled = true,
            frameSource = CountingFrameSource(),
            idleGrabDispatcher = IdleGrabDispatcher { it() },
            seekDispatcher = PausedFillSeekDispatcher { t ->
                seeks.add(t)
                // 保持 Seeking：模拟 in-flight，不自动 restart
            }
        )
        controller.onDurationOrViewport(120.0, 800f)
        controller.onPlaybackTime(12.0)
        shadowOf(Looper.getMainLooper()).idle()
        controller.maybeSchedulePausedAdjacentFillForTest()
        val seeksBeforePinch = seeks.size
        assertTrue("基线应已有 pausedFill seek", seeksBeforePinch >= 1)

        controller.beginDensityGestureForTest()
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(
            "beginDensityGesture 须 abandon（dispatchRestore=false），不得追加 restore seek",
            seeksBeforePinch,
            seeks.size
        )
        assertEquals(TimelineInteractionPhase.PinchZooming, controller.interactionPhaseForTest())
        controller.endDensityGestureForTest()
        TimelineController.setOperatingFlag(false)
    }

    @Test
    fun pinchBeginToEnd_whilePlaying_seekAndGrabRemainZero() {
        val seeks = mutableListOf<Double>()
        val bmp = Bitmap.createBitmap(32, 18, Bitmap.Config.ARGB_8888)
        val source = CountingFrameSource(bmp)
        val host = DetailHost(paused = false)
        lateinit var controller: TimelineController
        controller = TimelineController(
            host = host,
            memoryCache = ThumbnailMemoryCache(),
            enabled = true,
            frameSource = source,
            idleGrabDispatcher = IdleGrabDispatcher { it() },
            seekDispatcher = PausedFillSeekDispatcher { t ->
                seeks.add(t)
                controller.onMpvPlaybackRestart()
            }
        )
        controller.onDurationOrViewport(120.0, 800f)
        controller.onPlaybackTime(12.0)
        shadowOf(Looper.getMainLooper()).idle()
        seeks.clear()
        source.grabCount = 0
        val rebindBaseline = controller.uiRebindCountForTest
        val hudBaseline = host.hudCount

        controller.beginDensityGestureForTest()
        awaitDensityAcknowledgement()
        assertTrue(host.isPaused())
        assertEquals(TimelineInteractionPhase.PinchZooming, controller.interactionPhaseForTest())
        // 手势中禁止补图/seek；禁止 HUD / 条带重绑
        controller.maybeScheduleIdleFillForTest()
        controller.maybeSchedulePausedAdjacentFillForTest()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(0, seeks.size)
        assertEquals(0, source.grabCount)
        assertEquals(rebindBaseline, controller.uiRebindCountForTest)
        assertEquals(hudBaseline, host.hudCount)

        controller.endDensityGestureForTest()
        repeat(2) { awaitDensityAcknowledgement() }

        assertFalse("松手应恢复原播放", host.isPaused())
        // §3.0 ④：恢复播放后禁止 fill seek/grab（canFillThumbnails 统一门禁归 Task D）
        assertEquals(0, seeks.size)
        assertEquals(0, source.grabCount)
        TimelineController.setOperatingFlag(false)
    }

    @Test
    fun pinchBeginToEnd_emitsOneBoundaryMarkerForPhysicalDeviceAudit() {
        val host = DetailHost(paused = false)
        val controller = TimelineController(host = host, enabled = true)
        ShadowLog.clear()

        controller.beginDensityGestureForTest()
        controller.beginDensityGestureForTest()
        controller.endDensityGestureForTest()
        awaitDensityAcknowledgement()

        val markers = ShadowLog.getLogsForTag("TimelinePerf")
            .map { it.msg }
            .filter { it.startsWith("pinch_") }
        assertEquals(
            listOf(
                "pinch_begin wasPlaying=true",
                "pinch_end restorePlaying=true"
            ),
            markers
        )
    }

    @Test
    fun pinchStartingAfterScrub_abandonsScrubWithoutSeekAndRestoresPlayback() {
        val seeks = mutableListOf<Double>()
        val host = DetailHost(paused = false)
        lateinit var controller: TimelineController
        controller = TimelineController(
            host = host,
            memoryCache = ThumbnailMemoryCache(),
            enabled = true,
            frameSource = CountingFrameSource(),
            idleGrabDispatcher = IdleGrabDispatcher { it() },
            seekDispatcher = PausedFillSeekDispatcher { t ->
                seeks.add(t)
                controller.onMpvPlaybackRestart()
            }
        )
        controller.onDurationOrViewport(120.0, 800f)
        controller.onPlaybackTime(12.0)
        shadowOf(Looper.getMainLooper()).idle()

        controller.beginScrubForTest()
        assertTrue(host.isPaused())

        controller.beginDensityGestureForTest()
        awaitDensityAcknowledgement()
        assertTrue(host.isPaused())
        assertFalse("双指起手后不得残留 Scrub 状态", controller.isScrubbingForTest)
        assertEquals(TimelineInteractionPhase.PinchZooming, controller.interactionPhaseForTest())
        assertEquals("从 Scrub 切换到双指不得补发 seek", 0, seeks.size)

        controller.endDensityGestureForTest()
        repeat(2) { awaitDensityAcknowledgement() }

        assertFalse("结束双指后应恢复进入组合手势前的播放态", host.isPaused())
        assertFalse(controller.isScrubbingForTest)
        assertEquals(0, seeks.size)
    }

    @Test
    fun pinchBegin_cancelsQueuedFullRefresh() {
        val host = DetailHost(paused = false)
        val controller = TimelineController(host = host, enabled = true)
        controller.onDurationOrViewport(120.0, 800f)
        shadowOf(Looper.getMainLooper()).idle()
        val rebindBaseline = controller.uiRebindCountForTest

        controller.onDurationOrViewport(120.0, 800f)
        controller.beginDensityGestureForTest()
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals("双指期间不得执行已排队的完整重绑", rebindBaseline, controller.uiRebindCountForTest)
        controller.endDensityGestureForTest()
    }

    @Test
    fun pinchEnd_whenUserWasPaused_mayScheduleIdleFillButNoSeekDuringGesture() {
        val seeks = mutableListOf<Double>()
        val bmp = Bitmap.createBitmap(32, 18, Bitmap.Config.ARGB_8888)
        val source = CountingFrameSource(bmp)
        val host = DetailHost(paused = true)
        lateinit var controller: TimelineController
        controller = TimelineController(
            host = host,
            memoryCache = ThumbnailMemoryCache(),
            enabled = true,
            frameSource = source,
            idleGrabDispatcher = IdleGrabDispatcher { it() },
            seekDispatcher = PausedFillSeekDispatcher { t ->
                seeks.add(t)
                controller.onMpvPlaybackRestart()
            }
        )
        controller.onDurationOrViewport(120.0, 800f)
        controller.onPlaybackTime(12.0)
        shadowOf(Looper.getMainLooper()).idle()
        // 预填当前桶，避免松手 Idle 掩盖「手势期零 seek」断言
        seeks.clear()
        source.grabCount = 0

        controller.beginDensityGestureForTest()
        controller.maybeSchedulePausedAdjacentFillForTest()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(0, seeks.size)
        assertEquals(0, source.grabCount)

        controller.endDensityGestureForTest()
        repeat(2) { awaitDensityAcknowledgement() }
        assertTrue(host.isPaused())
        // §3.0：仍暂停可补图；手势期计数已钉死为 0
        TimelineController.setOperatingFlag(false)
    }

    /**
     * C2b：经 Listener 松手路径核对 §3.0 ②/④——恢复原播放且零 fill；
     * 手势期内零 seek/grab、无隐藏条带/HUD 重绑。
     * §3.0 ③ cache-only refresh 由 `onDensityGestureEnd` → `scheduleUiRefresh(refreshSlots=true)` 接线
     *（uiCoalescer 走 postOnAnimation，Robolectric idle 不可靠刷帧，此处不强制计 slotRefresh）。
     */
    @Test
    fun pinchEnd_viaListener_restoresPlayNoSeekOrRebindDuringGesture() {
        val seeks = mutableListOf<Double>()
        val source = CountingFrameSource()
        val host = DualStripHost(paused = false)
        host.layoutStrips(800, 120)
        lateinit var controller: TimelineController
        controller = TimelineController(
            host = host,
            memoryCache = ThumbnailMemoryCache(),
            enabled = true,
            frameSource = source,
            idleGrabDispatcher = IdleGrabDispatcher { it() },
            seekDispatcher = PausedFillSeekDispatcher { t ->
                seeks.add(t)
                controller.onMpvPlaybackRestart()
            }
        )
        controller.attachStripListeners()
        controller.onDurationOrViewport(120.0, 800f)
        shadowOf(Looper.getMainLooper()).idle()
        // 同步模型，避免 width 初值导致热路径密度不变
        host.mini.bindModel(controller.model)
        host.detail.bindModel(controller.model)
        seeks.clear()
        source.grabCount = 0
        val rebindBaseline = controller.uiRebindCountForTest
        val slotBaseline = controller.slotRefreshCountForTest
        val hudBaseline = host.hudCount
        val miniModelBefore = host.mini.model

        host.detail.listener?.onDensityGestureStart()
        awaitDensityAcknowledgement()
        assertTrue(host.isPaused())
        assertEquals(TimelineInteractionPhase.PinchZooming, controller.interactionPhaseForTest())
        host.detail.simulatePinchVelocityForTest(600f, 0L)
        controller.maybeScheduleIdleFillForTest()
        controller.maybeSchedulePausedAdjacentFillForTest()
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals("手势期零 seek", 0, seeks.size)
        assertEquals("手势期零 grab", 0, source.grabCount)
        assertEquals("手势期不得 rebind 隐藏条带/详情", rebindBaseline, controller.uiRebindCountForTest)
        assertEquals("手势期不得刷新 HUD", hudBaseline, host.hudCount)
        assertEquals(miniModelBefore, host.mini.model)
        assertEquals("手势期不得 cache refresh", slotBaseline, controller.slotRefreshCountForTest)

        host.detail.listener?.onDensityGestureEnd()
        awaitDensityAcknowledgement()

        assertFalse("§3.0 ② 松手恢复原播放", host.isPaused())
        assertEquals("§3.0 ④ 恢复播放后禁止 fill seek", 0, seeks.size)
        assertEquals(0, source.grabCount)
        TimelineController.setOperatingFlag(false)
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

    private class DetailHost(private var paused: Boolean) : TimelineController.Host {
        private val lock = TimelineGestureLock()
        var hudCount = 0
            private set
        override fun context() = RuntimeEnvironment.getApplication()
        override fun isPaused() = paused
        override fun setPaused(p: Boolean) {
            paused = p
        }
        override fun isMuted() = false
        override fun setMuted(muted: Boolean) {}
        override fun playbackSpeed() = 1.0
        override fun setPlaybackSpeed(speed: Double) {}
        override fun durationSec() = 120.0
        override fun timePosSec() = 12.0
        override fun showDetail(show: Boolean) {}
        override fun isDetailVisible() = true
        override fun miniStrip(): TimelineStripView? = null
        override fun detailStrip(): TimelineStripView? = null
        override fun onTimelineSeekCommitted(t: Double) {}
        override fun gestureLock() = lock
        override fun setUserOperatingTimeline(active: Boolean) {}
        override fun setDetailHud(text: String) {
            hudCount++
        }
    }

    private class DualStripHost(private var paused: Boolean) : TimelineController.Host {
        private val lock = TimelineGestureLock()
        val mini = TimelineStripView(RuntimeEnvironment.getApplication())
        val detail = TimelineStripView(RuntimeEnvironment.getApplication())
        var hudCount = 0
            private set

        fun layoutStrips(width: Int, height: Int) {
            val w = View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY)
            val h = View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
            mini.measure(w, h)
            detail.measure(w, h)
            mini.layout(0, 0, width, height)
            detail.layout(0, 0, width, height)
        }

        override fun context() = RuntimeEnvironment.getApplication()
        override fun isPaused() = paused
        override fun setPaused(p: Boolean) {
            paused = p
        }
        override fun isMuted() = false
        override fun setMuted(muted: Boolean) {}
        override fun playbackSpeed() = 1.0
        override fun setPlaybackSpeed(speed: Double) {}
        override fun durationSec() = 120.0
        override fun timePosSec() = 12.0
        override fun showDetail(show: Boolean) {}
        override fun isDetailVisible() = true
        override fun miniStrip(): TimelineStripView = mini
        override fun detailStrip(): TimelineStripView = detail
        override fun onTimelineSeekCommitted(t: Double) {}
        override fun gestureLock() = lock
        override fun setUserOperatingTimeline(active: Boolean) {}
        override fun setDetailHud(text: String) {
            hudCount++
        }
    }
}
