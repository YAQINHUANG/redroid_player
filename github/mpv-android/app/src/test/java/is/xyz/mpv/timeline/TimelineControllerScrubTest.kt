package `is`.xyz.mpv.timeline

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * TimelineController 命令派发与 Scrub 路径测试：
 * - Fast 预览生成 absolute+exact 命令
 * - Exact 仅生成 absolute+exact 命令
 * - Scrub 路径不得调用 TimelinePreviewProvider.request / grabCurrent
 *
 * 设计依据：docs/superpowers/specs/2026-07-17-paused-realtime-timeline-preview-design.md
 * 实现计划：docs/superpowers/plans/2026-07-17-paused-realtime-timeline-preview.md Task 2
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TimelineControllerScrubTest {

    // Task 6 Step 1：预览 seek 必须到手指目标帧，不能锁定在 GOP 关键帧。
    @Test
    fun buildSeekCommand_preview_returnsExactCommand() {
        val cmd = TimelineController.buildSeekCommand(TimelineSeekAction.Fast(20.0))
        assertArrayEquals(arrayOf("seek", "20.0", "absolute+exact"), cmd)
    }

    // Task 2 Step 1：Exact 动作仅映射为 absolute+exact
    @Test
    fun buildSeekCommand_exact_returnsExactCommand() {
        val cmd = TimelineController.buildSeekCommand(
            TimelineSeekAction.Exact(50.0, restorePlayback = true)
        )
        assertArrayEquals(arrayOf("seek", "50.0", "absolute+exact"), cmd)
    }

    // Task 2 Step 1：Scrub 全流程不调用 preview.request / grabCurrent
    @Test
    fun scrubPath_doesNotCallPreview() {
        val preview = RecordingPreview()
        val host = FakeHost()
        val controller = TimelineController(host, preview, enabled = true)
        controller.attachStripListeners()

        controller.beginScrubForTest()
        controller.moveScrubForTest(20.0)
        controller.moveScrubForTest(30.0)
        controller.endScrubForTest(50.0)

        assertEquals("Scrub 期间不得调用 preview.request", 0, preview.requestCount)
        assertEquals("Scrub 期间不得调用 preview.grabCurrent", 0, preview.grabCount)
    }

    // Task 3：控制器模型保留小数秒，不被截断为整数
    @Test
    fun timelineReceivesFractionalPlaybackPosition() {
        val host = FakeHost()
        val controller = TimelineController(host, RecordingPreview(), enabled = true)
        controller.onDurationOrViewport(100.0, 1000f)
        controller.onPlaybackTime(12.75)
        assertEquals(12.75, controller.model.playheadT, 0.0)
        assertEquals(12.75, controller.model.playheadT.toInt() + 0.75, 0.0)
    }

    @Test
    fun densityGesture_pausesPlaybackUntilPinchEnds() {
        val host = FakeHost()
        val controller = TimelineController(host, RecordingPreview(), enabled = true)

        controller.beginDensityGestureForTest()
        assertEquals(true, host.isPaused())

        controller.endDensityGestureForTest()
        assertEquals(false, host.isPaused())
    }

    @Test
    fun compactRuler_usesThreeMajorTicksAndNoMinorTicks() {
        assertEquals(
            TimelineStripView.RulerStyle(majorDivisor = 3, minorDivisor = 1),
            TimelineStripView.rulerStyle(compact = true)
        )
    }

    @Test
    fun densityChange_doesNotRebindTimelineStrips() {
        val host = StripHost()
        val controller = TimelineController(host, RecordingPreview(), enabled = true)
        controller.attachStripListeners()
        val sentinel = TimelineCoordinateModel(20.0, 400f, 20f)
        host.detail.model = sentinel

        host.detail.listener?.onDensityChanged()

        assertSame(sentinel, host.detail.model)
    }

    private class RecordingPreview : TimelinePreviewProvider {
        var requestCount = 0
        var grabCount = 0
        override fun request(gen: Long, t: Double, outSize: Int, cb: (Long, android.graphics.Bitmap?) -> Unit) {
            requestCount++
        }
        override fun grabCurrent(outSize: Int, cb: (android.graphics.Bitmap?) -> Unit) {
            grabCount++
        }
        override fun cancelAll() {}
        override fun release() {}
    }

    private open class FakeHost : TimelineController.Host {
        private var pausedState = false
        private var mutedState = false
        private val lock = TimelineGestureLock()
        override fun context(): android.content.Context = throw UnsupportedOperationException()
        override fun isPaused(): Boolean = pausedState
        override fun setPaused(paused: Boolean) { pausedState = paused }
        override fun isMuted(): Boolean = mutedState
        override fun setMuted(muted: Boolean) { mutedState = muted }
        override fun playbackSpeed(): Double = 1.0
        override fun setPlaybackSpeed(speed: Double) {}
        override fun durationSec(): Double = 100.0
        override fun timePosSec(): Double = 0.0
        override fun showDetail(show: Boolean) {}
        open override fun isDetailVisible(): Boolean = false
        override fun miniStrip(): TimelineStripView? = null
        open override fun detailStrip(): TimelineStripView? = null
        override fun onTimelineSeekCommitted(t: Double) {}
        override fun gestureLock(): TimelineGestureLock = lock
        override fun setUserOperatingTimeline(active: Boolean) {}
        override fun setDetailHud(text: String) {}
    }

    private class StripHost : FakeHost() {
        val detail = TimelineStripView(RuntimeEnvironment.getApplication())

        override fun isDetailVisible(): Boolean = true
        override fun detailStrip(): TimelineStripView = detail
    }
}
