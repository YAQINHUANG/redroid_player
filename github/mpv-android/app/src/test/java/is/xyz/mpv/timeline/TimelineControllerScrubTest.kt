package `is`.xyz.mpv.timeline

import android.graphics.Bitmap
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import `is`.xyz.mpv.R
import java.time.Duration
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

/**
 * TimelineController 命令派发与 Scrub 路径测试：
 * - Fast 预览生成 absolute+exact 命令
 * - Exact 仅生成 absolute+exact 命令
 * - Scrub 路径不得调用 TimelinePreviewProvider.request / grabCurrent
 * - R0-TL-SCRUB-SURFACE：零 grab 预览、500ms 间隔锁定、松手恢复播放（§3.0）
 *
 * 设计依据：docs/superpowers/specs/2026-07-17-paused-realtime-timeline-preview-design.md
 * 实现计划：docs/superpowers/plans/2026-07-20-timeline-complete-performance-recovery.md Task B
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TimelineControllerScrubTest {

    @Before
    fun resetFlags() {
        TimelineController.setOperatingFlag(false)
        TimelineController.setPausedAdjacentFillActive(false)
    }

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

    @Test
    fun exactSeekQueuedBeforePinch_isDroppedAtExecution() {
        val blockerStarted = CountDownLatch(1)
        val releaseBlocker = CountDownLatch(1)
        val seekCommands = mutableListOf<Array<String>>()
        MpvCommandGate.execute {
            blockerStarted.countDown()
            releaseBlocker.await(3, TimeUnit.SECONDS)
        }
        assertTrue(blockerStarted.await(3, TimeUnit.SECONDS))

        val controller = TimelineController(
            host = AppHost(paused = false),
            enabled = true,
            exactSeekExecutor = { command, _ ->
                seekCommands += command
                0
            },
        )
        controller.onDurationOrViewport(120.0, 800f)
        controller.beginScrubForTest()
        controller.endScrubForTest(50.0)
        controller.beginDensityGestureForTest()
        releaseBlocker.countDown()

        assertTrue(MpvCommandGate.awaitIdle(3_000L))
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue("Pinch 开始后 exact seek 不得落到播放器", seekCommands.isEmpty())
        controller.endDensityGestureForTest()
    }

    // Task 2 Step 1：Scrub 构造无需 TimelinePreviewProvider（主 Surface 路径）
    @Test
    fun scrubPath_doesNotRequirePreviewProvider() {
        val host = FakeHost()
        val controller = TimelineController(host = host, enabled = true)
        controller.beginScrubForTest()
        assertTrue(host.isPaused())
        controller.moveScrubForTest(20.0)
        controller.moveScrubForTest(30.0)
        controller.endScrubForTest(50.0)
        // 无 PreviewProvider 时仍可完成 scrub 调用链（具体零 grab 见 scrubMove_doesNotCallGrabThumbnail）
        assertEquals(FakeHost::class.java, host.javaClass)
    }

    // Task 3：控制器模型保留小数秒，不被截断为整数
    @Test
    fun timelineReceivesFractionalPlaybackPosition() {
        val host = FakeHost()
        val controller = TimelineController(host = host, enabled = true)
        controller.onDurationOrViewport(100.0, 1000f)
        controller.onPlaybackTime(12.75)
        assertEquals(12.75, controller.model.playheadT, 0.0)
        assertEquals(12.75, controller.model.playheadT.toInt() + 0.75, 0.0)
    }

    @Test
    fun densityGesture_pausesPlaybackUntilPinchEnds() {
        val host = FakeHost()
        val controller = TimelineController(host = host, enabled = true)

        controller.beginDensityGestureForTest()
        drainMpvCommandGate()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(true, host.isPaused())

        controller.endDensityGestureForTest()
        drainMpvCommandGate()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(false, host.isPaused())
    }

    @Test
    fun pauseThenPlayBeforeDispatch_doesNotGrabFromTheOldPause() {
        val host = AppHost(paused = true)
        val source = CountingFrameSource()
        val grabs = ArrayDeque<() -> Unit>()
        val controller = TimelineController(
            host = host,
            memoryCache = ThumbnailMemoryCache(),
            frameSource = source,
            idleGrabDispatcher = IdleGrabDispatcher { grabs.addLast(it) },
        )
        controller.onDurationOrViewport(120.0, 800f)
        controller.onHostPauseChanged(true)
        assertTrue(grabs.isNotEmpty())

        // The pause event changed before the synchronous host property caught up.
        controller.onHostPauseChanged(false)
        while (grabs.isNotEmpty()) grabs.removeFirst()()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(0, source.grabCount)
    }

    @Test
    fun quickPinchRelease_waitsForAdmittedCommandToFinish() {
        val entered = CountDownLatch(1)
        val unblock = CountDownLatch(1)
        val releasedEarly = java.util.concurrent.atomic.AtomicBoolean(false)
        val host = AppHost(paused = false)
        val controller = TimelineController(host = host, commandExecutor = {})
        controller.attachStripListeners()
        controller.beginScrubForTest()
        assertTrue(host.isPaused())
        MpvCommandGate.executeForCurrentMedia {
            entered.countDown()
            if (!unblock.await(1, TimeUnit.SECONDS)) releasedEarly.set(true)
        }
        assertTrue(entered.await(3, TimeUnit.SECONDS))
        try {
            controller.beginDensityGestureForTest()
            assertFalse(host.detail.listener!!.canApplyDensityGesture())
            controller.endDensityGestureForTest()
            assertFalse(releasedEarly.get())
            assertTrue(host.isPaused())
        } finally {
            unblock.countDown()
        }
        repeat(2) {
            drainMpvCommandGate()
            shadowOf(Looper.getMainLooper()).idle()
        }
        assertFalse(host.isPaused())
    }

    @Test
    fun backgroundCancelsEarlyPinchRestoreEvenIfTheActivityHasResumedBeforeTheAck() {
        assertPendingPinchCannotResume { controller, _ ->
            controller.onHostPresentationPaused()
            controller.onHostPresentationResumed()
        }
    }

    @Test
    fun explicitPauseInvalidatesEarlyPinchRestore() {
        assertPendingPinchCannotResume { controller, _ ->
            controller.onHostPlaybackRequested()
        }
    }

    @Test
    fun touchCancellationInvalidatesEarlyPinchRestore() {
        assertPendingPinchCannotResume { _, listener -> listener.onDensityGestureCancel() }
    }

    @Test
    fun timedOutPinchDoesNotResumeWhenItsQueueFinallyDrains() {
        assertPendingPinchCannotResume { _, _ ->
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1_100))
        }
    }

    private fun assertPendingPinchCannotResume(
        invalidate: (TimelineController, TimelineStripView.Listener) -> Unit,
    ) {
        val entered = CountDownLatch(1)
        val unblock = CountDownLatch(1)
        val host = AppHost(paused = false)
        val controller = TimelineController(host = host, commandExecutor = {})
        controller.attachStripListeners()
        controller.beginScrubForTest()
        assertTrue(host.isPaused())
        MpvCommandGate.executeForCurrentMedia {
            entered.countDown()
            unblock.await(3, TimeUnit.SECONDS)
        }
        assertTrue(entered.await(3, TimeUnit.SECONDS))
        val listener = host.detail.listener!!
        try {
            listener.onDensityGestureStart()
            listener.onDensityGestureEnd()
            invalidate(controller, listener)
        } finally {
            unblock.countDown()
        }
        repeat(2) {
            drainMpvCommandGate()
            shadowOf(Looper.getMainLooper()).idle()
        }
        assertFalse(listener.canApplyDensityGesture())
        assertTrue(host.isPaused())
        controller.release()
    }

    @Test
    fun unrelatedRestartDoesNotCompleteSeekAndTimeoutWarns() {
        val host = AppHost(paused = false)
        val controller = TimelineController(host = host, exactSeekExecutor = { _, _ -> 0 })
        controller.beginScrubForTest()
        controller.endScrubForTest(host.timePosSec())
        drainMpvCommandGate()
        controller.onPlaybackTime(host.timePosSec())
        controller.onMpvPlaybackRestart()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(host.isPaused())
        assertTrue(controller.isScrubbingForTest)
        assertNull(ShadowToast.getLatestToast())
        val main = shadowOf(Looper.getMainLooper())
        main.idleFor(Duration.ofMillis(TimelineController.EXACT_CONFIRM_TIMEOUT_MS - 1))
        assertTrue(host.isPaused())
        assertNull(ShadowToast.getLatestToast())
        main.idleFor(Duration.ofMillis(1))
        drainMpvCommandGate()
        main.idle()
        assertFalse(host.isPaused())
        assertFalse(controller.isScrubbingForTest)
        assertTrue(host.committedSeeks.isEmpty())
        assertEquals(host.context().getString(R.string.timeline_seek_unconfirmed), ShadowToast.getTextOfLatestToast())
        controller.release()
    }

    @Test
    fun newScrubSupersedesPendingExactAndRetainsOriginalPlaybackState() {
        val host = AppHost(paused = false)
        val commands = mutableListOf<Pair<String, Long>>()
        val controller = TimelineController(host = host, exactSeekExecutor = { command, replyId ->
            commands += command[1] to replyId
            0
        })

        controller.beginScrubForTest()
        controller.endScrubForTest(35.0)
        drainMpvCommandGate()
        assertTrue(host.isPaused())

        controller.beginScrubForTest()
        controller.endScrubForTest(70.0)
        drainMpvCommandGate()
        assertEquals(listOf("35.0", "70.0"), commands.map { it.first })
        val staleId = commands[0].second
        val currentId = commands[1].second
        controller.onMpvCommandReply(staleId, 0)
        controller.onMpvPlaybackRestart()
        controller.onMpvCommandReply(staleId, -1)
        assertTrue(host.isPaused())
        assertTrue(controller.isScrubbingForTest)
        assertTrue(host.committedSeeks.isEmpty())
        assertNull(ShadowToast.getLatestToast())

        controller.onMpvCommandReply(currentId, 0)
        assertTrue(controller.isScrubbingForTest)
        host.seekPosition = 70.0
        controller.onMpvSeekStarted()
        controller.onMpvPlaybackRestart()
        drainMpvCommandGate()
        shadowOf(Looper.getMainLooper()).idle()
        assertFalse(host.isPaused())
        assertEquals(listOf(70.0), host.committedSeeks)
        assertNull(ShadowToast.getLatestToast())
        controller.release()
    }

    @Test
    fun latePreviewRestartAfterExactReplyDoesNotCommitAtThePreviewPosition() {
        val host = AppHost(paused = false)
        val previews = mutableListOf<Double>()
        val exact = mutableListOf<Long>()
        val controller = TimelineController(
            host = host,
            commandExecutor = { command -> previews += command[1].toDouble() },
            exactSeekExecutor = { _, replyId ->
                exact += replyId
                0
            },
        )
        try {
            controller.beginScrubForTest()
            controller.moveScrubForTest(35.0)
            controller.endScrubForTest(70.0)
            drainMpvCommandGate()
            assertEquals(listOf(35.0), previews)
            assertTrue(exact.isEmpty())

            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(TimelineController.PREVIEW_SEEK_TIMEOUT_MS))
            drainMpvCommandGate()
            assertExactSeekWaitsForTarget(controller, host, exact.single(), oldPosition = 35.0)
        } finally {
            controller.release()
        }
    }

    @Test
    fun latePausedFillRestartAfterExactReplyDoesNotCommitAtTheFillPosition() {
        val host = AppHost(paused = true)
        val fillSeeks = mutableListOf<Double>()
        val exact = mutableListOf<Long>()
        val controller = TimelineController(
            host = host,
            frameSource = CountingFrameSource(),
            idleGrabDispatcher = IdleGrabDispatcher { it() },
            seekDispatcher = PausedFillSeekDispatcher { fillSeeks += it },
            exactSeekExecutor = { _, replyId ->
                exact += replyId
                0
            },
        )
        val useMainSeekFill = TimelineController.useMainSeekFill
        TimelineController.useMainSeekFill = true
        try {
            controller.onDurationOrViewport(120.0, 800f)
            controller.onPlaybackTime(host.position)
            shadowOf(Looper.getMainLooper()).idle()
            controller.maybeSchedulePausedAdjacentFillForTest()
            assertTrue(controller.pausedFillActiveForTest)
            val fillPosition = fillSeeks.single()

            controller.beginScrubForTest()
            assertFalse(controller.pausedFillActiveForTest)
            controller.endScrubForTest(70.0)
            drainMpvCommandGate()
            assertExactSeekWaitsForTarget(
                controller, host, exact.single(), oldPosition = fillPosition, remainsPaused = true,
            )
        } finally {
            controller.release()
            TimelineController.useMainSeekFill = useMainSeekFill
        }
    }

    @Test
    fun supersededExactRestartAfterNewReplyDoesNotCommitAtTheOldTarget() {
        val host = AppHost(paused = false)
        val exact = mutableListOf<Pair<Double, Long>>()
        val controller = TimelineController(host = host, exactSeekExecutor = { command, replyId ->
            exact += command[1].toDouble() to replyId
            0
        })
        try {
            controller.beginScrubForTest()
            controller.endScrubForTest(35.0)
            drainMpvCommandGate()
            controller.onMpvCommandReply(exact.single().second, 0)

            controller.beginScrubForTest()
            controller.endScrubForTest(70.0)
            drainMpvCommandGate()
            assertEquals(listOf(35.0, 70.0), exact.map { it.first })
            assertExactSeekWaitsForTarget(controller, host, exact.last().second, oldPosition = 35.0)
        } finally {
            controller.release()
        }
    }

    private fun assertExactSeekWaitsForTarget(
        controller: TimelineController,
        host: AppHost,
        replyId: Long,
        oldPosition: Double,
        remainsPaused: Boolean = false,
    ) {
        host.seekPosition = oldPosition
        controller.onMpvCommandReply(replyId, 0)
        controller.onMpvPlaybackRestart()
        drainMpvCommandGate()
        val main = shadowOf(Looper.getMainLooper())
        main.idle()
        assertTrue("An earlier seek restart must leave the exact seek pending", controller.isScrubbingForTest)
        assertTrue(host.isPaused())
        assertTrue(host.committedSeeks.isEmpty())
        assertNull(ShadowToast.getLatestToast())

        host.seekPosition = 70.0
        controller.onMpvSeekStarted()
        controller.onMpvPlaybackRestart()
        drainMpvCommandGate()
        main.idle()
        assertFalse(controller.isScrubbingForTest)
        assertEquals(listOf(70.0), host.committedSeeks)
        assertEquals(remainsPaused, host.isPaused())
        assertNull(ShadowToast.getLatestToast())
    }

    @Test
    fun consecutiveTouchDragsCommitTheSecondTargetWhenTheFirstPreviewIsLate() =
        assertConsecutiveTouchDrags(firstPreviewIsLate = true)

    @Test
    fun consecutiveTouchDragsCommitTheSecondTargetWhenTheFirstPreviewIsEarly() =
        assertConsecutiveTouchDrags(firstPreviewIsLate = false)

    @Test
    fun cancellingSecondTouchDragKeepsTheFirstTargetWithPreviewPending() =
        assertConsecutiveTouchDrags(firstPreviewIsLate = true, cancelSecondDrag = true)

    @Test
    fun cancellingSecondTouchDragKeepsTheFirstTargetWithExactSeekPending() =
        assertConsecutiveTouchDrags(firstPreviewIsLate = false, cancelSecondDrag = true)

    @Test
    fun cancellingSecondTouchDragKeepsTheConfirmedTargetBeforeTheNextPositionUpdate() =
        assertConsecutiveTouchDrags(
            firstPreviewIsLate = false,
            cancelSecondDrag = true,
            confirmFirstSeek = true,
        )

    @Test
    fun cancellingSecondTouchDragUsesTheLatestReportedPositionAfterTheFirstSeek() =
        assertConsecutiveTouchDrags(
            firstPreviewIsLate = false,
            cancelSecondDrag = true,
            confirmFirstSeek = true,
            laterPosition = 40.0,
        )

    @Test
    fun cancellingHeldTouchDragRestoresThePositionAtFingerDown() =
        assertHeldTouchDragCancellation(positionUpdatesAfterDown = true)

    @Test
    fun cancellingHeldTouchDragIncludesPositionReportedBeforeFingerDown() =
        assertHeldTouchDragCancellation(positionUpdatesAfterDown = false)

    @Test
    fun confirmsRestartWhenPositionArrivesAfterIt() {
        val host = AppHost().apply { seekPositionAvailable = false }
        val main = shadowOf(Looper.getMainLooper())
        var replyId = 0L
        val controller = TimelineController(host, exactSeekExecutor = { _, id -> replyId = id; 0 })
        try {
            controller.onDurationOrViewport(host.duration, 800f)
            controller.beginScrubForTest()
            controller.endScrubForTest(30.0)
            drainMpvCommandGate()
            controller.onMpvCommandReply(replyId, 0)
            controller.onMpvSeekStarted()
            controller.onMpvPlaybackRestart()
            assertTrue(controller.isScrubbingForTest)

            controller.onPlaybackTime(30.0)
            drainMpvCommandGate()
            main.idleFor(Duration.ofSeconds(5))

            assertEquals(listOf(30.0), host.committedSeeks)
            assertFalse(host.isPaused())
            assertNull(ShadowToast.getLatestToast())
        } finally {
            controller.release()
        }
    }

    @Test
    fun confirmsRestartWhenDurationIsReportedLater() {
        val host = AppHost().apply { duration = 0.0 }
        val main = shadowOf(Looper.getMainLooper())
        var replyId = 0L
        val controller = TimelineController(host, exactSeekExecutor = { _, id -> replyId = id; 0 })
        try {
            controller.beginScrubForTest()
            controller.endScrubForTest(30.0)
            drainMpvCommandGate()
            controller.onMpvCommandReply(replyId, 0)
            controller.onMpvSeekStarted()
            host.seekPosition = 30.0
            controller.onMpvPlaybackRestart()
            host.duration = 120.0
            controller.onDurationOrViewport(host.duration, 800f)
            drainMpvCommandGate()
            main.idleFor(Duration.ofSeconds(5))

            assertEquals(listOf(30.0), host.committedSeeks)
            assertEquals(30.0, controller.model.playheadT, 0.0)
            assertFalse(host.isPaused())
            assertNull(ShadowToast.getLatestToast())
        } finally {
            controller.release()
        }
    }

    @Test
    fun shortClipClampsDragPreviewExactCommandAndCommitToItsDuration() {
        val host = AppHost().apply { duration = 5.0; position = 4.5 }
        val previews = mutableListOf<Double>()
        val exact = mutableListOf<Pair<Double, Long>>()
        val controller = TimelineController(
            host,
            commandExecutor = { previews += it[1].toDouble() },
            exactSeekExecutor = { command, id -> exact += command[1].toDouble() to id; 0 },
        )
        try {
            bindDetailStrip(controller, host)
            val downTime = SystemClock.uptimeMillis()
            val endX = 1140f - 4.5f * controller.model.densityPxPerSec
            sendStripTouch(host.detail, downTime, MotionEvent.ACTION_DOWN, 1140f)
            sendStripTouch(host.detail, downTime, MotionEvent.ACTION_MOVE, endX)
            sendStripTouch(host.detail, downTime, MotionEvent.ACTION_UP, endX)
            drainMpvCommandGate()
            controller.onMpvPlaybackRestart()
            drainMpvCommandGate()
            controller.onMpvCommandReply(exact.single().second, 0)
            controller.onMpvSeekStarted()
            host.seekPosition = 4.96
            controller.onMpvPlaybackRestart()

            assertEquals(listOf(5.0), previews)
            assertEquals(5.0, exact.single().first, 0.0)
            assertEquals(4.96, host.committedSeeks.single(), 0.0)
            assertTrue(controller.model.playheadT <= 5.0)
        } finally {
            controller.release()
        }
    }

    @Test
    fun cancellingDragUsesLiveFractionalPositionAtFingerDown() {
        val host = AppHost().apply { seekPosition = 10.9 }
        val exact = mutableListOf<Double>()
        val controller = TimelineController(
            host,
            commandExecutor = {},
            exactSeekExecutor = { command, _ -> exact += command[1].toDouble(); 0 },
        )
        try {
            bindDetailStrip(controller, host)
            controller.model.playheadT = 10.9
            val downTime = SystemClock.uptimeMillis()
            sendStripTouch(host.detail, downTime, MotionEvent.ACTION_DOWN, 600f)
            sendStripTouch(host.detail, downTime, MotionEvent.ACTION_MOVE, 300f)
            sendStripTouch(host.detail, downTime, MotionEvent.ACTION_CANCEL, 300f)
            drainMpvCommandGate()
            controller.onMpvPlaybackRestart()
            drainMpvCommandGate()

            assertEquals(listOf(10.9), exact)
        } finally {
            controller.release()
        }
    }

    @Test
    fun cancellingDragReturnsToTheReportedPlayheadVisibleAtFingerDown() {
        val host = AppHost().apply { position = 36.0; seekPosition = 35.0 }
        assertDragCancelUsesVisiblePlayhead(host, expected = 36.0)
    }

    @Test
    fun cancellingDragReturnsToTheExtrapolatedPlayheadBetweenSparseFrames() {
        val host = AppHost().apply { position = 10.0; seekPosition = 10.0 }
        assertDragCancelUsesVisiblePlayhead(host, expected = 10.9, elapsedMillis = 900)
    }

    private fun assertDragCancelUsesVisiblePlayhead(host: AppHost, expected: Double, elapsedMillis: Long = 0) {
        var clock = 1_000L
        val exact = mutableListOf<Double>()
        val controller = TimelineController(
            host,
            commandExecutor = {},
            exactSeekExecutor = { command, _ -> exact += command[1].toDouble(); 0 },
        )
        try {
            controller.installPlayheadClockForTest { clock }
            bindDetailStrip(controller, host)
            clock += elapsedMillis
            controller.tickPlayheadFrameForTest()
            assertEquals(expected, controller.model.playheadT, 0.0001)
            val downTime = SystemClock.uptimeMillis()
            sendStripTouch(host.detail, downTime, MotionEvent.ACTION_DOWN, 600f)
            sendStripTouch(host.detail, downTime, MotionEvent.ACTION_MOVE, 300f)
            sendStripTouch(host.detail, downTime, MotionEvent.ACTION_CANCEL, 300f)
            drainMpvCommandGate()
            controller.onMpvPlaybackRestart()
            drainMpvCommandGate()

            assertEquals(expected, exact.single(), 0.0001)
        } finally {
            controller.release()
        }
    }

    @Test
    fun confirmedLandingSurvivesAnOldDurationEstimate() {
        val host = AppHost(paused = true).apply { duration = 17.0 }
        val exact = mutableListOf<Pair<Double, Long>>()
        val controller = TimelineController(host, exactSeekExecutor = { command, replyId ->
            exact += command[1].toDouble() to replyId
            0
        })
        try {
            bindDetailStrip(controller, host)
            controller.beginScrubForTest()
            controller.endScrubForTest(16.5)
            drainMpvCommandGate()
            assertEquals(16.5, exact.single().first, 0.0)

            controller.onMpvCommandReply(exact.single().second, 0)
            controller.onMpvSeekStarted()
            host.seekPosition = 32.0
            controller.onMpvPlaybackRestart()
            assertEquals(listOf(32.0), host.committedSeeks)

            host.duration = 36.0
            controller.onDurationOrViewport(host.duration, 1200f)
            assertEquals(32.0, controller.model.playheadT, 0.0)
            assertEquals(listOf(32.0), host.committedSeeks)
        } finally {
            controller.release()
        }
    }

    @Test
    fun admittedDragCannotMoveTheNewMediaPlayheadAfterSwitch() {
        val host = AppHost(paused = true)
        val previews = mutableListOf<Double>()
        val controller = TimelineController(host, commandExecutor = { previews += it[1].toDouble() })
        try {
            controller.setPlaybackUri("file:///old.mp4")
            bindDetailStrip(controller, host)
            val downTime = SystemClock.uptimeMillis()
            sendStripTouch(host.detail, downTime, MotionEvent.ACTION_DOWN, 600f)
            sendStripTouch(host.detail, downTime, MotionEvent.ACTION_MOVE, 500f)
            drainMpvCommandGate()
            assertEquals(1, previews.size)

            controller.setPlaybackUri("file:///new.mp4")
            controller.onPlaybackTime(5.0)
            sendStripTouch(host.detail, downTime, MotionEvent.ACTION_MOVE, 200f)
            sendStripTouch(host.detail, downTime, MotionEvent.ACTION_UP, 200f)
            drainMpvCommandGate()

            assertEquals(5.0, controller.model.playheadT, 0.0)
            assertEquals(1, previews.size)
            assertTrue(host.committedSeeks.isEmpty())
        } finally {
            controller.release()
        }
    }

    @Test
    fun dragBeginningInNewMediaUsesItsLiveFrameBeforeTheFirstPositionUpdate() {
        val host = AppHost().apply { position = 90.0 }
        val exact = mutableListOf<Double>()
        val controller = TimelineController(host, commandExecutor = {}, exactSeekExecutor = { command, _ ->
            exact += command[1].toDouble()
            0
        })
        try {
            controller.setPlaybackUri("file:///previous.mp4")
            bindDetailStrip(controller, host)
            assertEquals(90.0, controller.model.playheadT, 0.0)

            host.seekPosition = 5.0
            controller.setPlaybackUri("file:///current.mp4")
            val downTime = SystemClock.uptimeMillis()
            sendStripTouch(host.detail, downTime, MotionEvent.ACTION_DOWN, 600f)
            sendStripTouch(host.detail, downTime, MotionEvent.ACTION_MOVE, 300f)
            sendStripTouch(host.detail, downTime, MotionEvent.ACTION_CANCEL, 300f)
            drainMpvCommandGate()
            controller.onMpvPlaybackRestart()
            drainMpvCommandGate()

            assertEquals(listOf(5.0), exact)
        } finally {
            controller.release()
        }
    }

    @Test fun cancellingDetailDragBeforeRebindCannotRestoreThePreviousFile() =
        assertCancelBeforeStripRebind(mini = false, boundAtZero = false)

    @Test fun cancellingMiniDragBeforeRebindCannotRestoreThePreviousFile() =
        assertCancelBeforeStripRebind(mini = true, boundAtZero = false)

    @Test fun cancellingDetailDragBeforeRebindCannotRestoreThePlaceholder() =
        assertCancelBeforeStripRebind(mini = false, boundAtZero = true)

    @Test fun cancellingMiniDragBeforeRebindCannotRestoreThePlaceholder() =
        assertCancelBeforeStripRebind(mini = true, boundAtZero = true)

    private fun assertCancelBeforeStripRebind(mini: Boolean, boundAtZero: Boolean) {
        val host = AppHost().apply {
            position = 90.0
            miniView = TimelineStripView(RuntimeEnvironment.getApplication())
            detailVisible = !mini
        }
        val exact = mutableListOf<Double>()
        val controller = TimelineController(host, commandExecutor = {}, exactSeekExecutor = { command, _ ->
            exact += command[1].toDouble()
            0
        })
        try {
            controller.setPlaybackUri("file:///previous.mp4")
            bindDetailStrip(controller, host)
            val strip = if (mini) checkNotNull(host.miniView) else host.detail
            strip.bindModel(controller.model)
            strip.layout(0, 0, 1200, 100)

            if (!boundAtZero) controller.onDurationOrViewport(120.0, 1200f)
            controller.setPlaybackUri("file:///current.mp4")
            if (boundAtZero) controller.onDurationOrViewport(120.0, 1200f)
            host.seekPosition = 5.0
            controller.onPlaybackTime(5.0)

            val downTime = SystemClock.uptimeMillis()
            sendStripTouch(strip, downTime, MotionEvent.ACTION_DOWN, 600f)
            sendStripTouch(strip, downTime, MotionEvent.ACTION_MOVE, 250f)
            sendStripTouch(strip, downTime, MotionEvent.ACTION_CANCEL, 250f)
            drainMpvCommandGate()
            controller.onMpvPlaybackRestart()
            drainMpvCommandGate()

            assertEquals(listOf(5.0), exact)
        } finally {
            controller.release()
        }
    }

    @Test
    fun latePinchAcknowledgementCannotEnableDensityWhilePlaying() {
        val host = AppHost(paused = false)
        val controller = TimelineController(host)
        val entered = CountDownLatch(1)
        val unblock = CountDownLatch(1)
        MpvCommandGate.afterQueuedCommands {
            entered.countDown()
            unblock.await(3, TimeUnit.SECONDS)
        }
        try {
            assertTrue(entered.await(2, TimeUnit.SECONDS))
            bindDetailStrip(controller, host)
            controller.beginDensityGestureForTest()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1100))
            assertFalse(host.detail.listener!!.canApplyDensityGesture())
            unblock.countDown()
            drainMpvCommandGate()
            shadowOf(Looper.getMainLooper()).idle()

            assertFalse("A timed-out pinch cannot zoom while playback is running",
                host.detail.listener!!.canApplyDensityGesture() && !host.isPaused())
            controller.endDensityGestureForTest()
        } finally {
            unblock.countDown()
            controller.release()
        }
    }

    @Test
    fun oldMiniStripPressDoesNotOpenDetailAfterMediaSwitchButNewTapDoes() {
        val mini = TimelineStripView(RuntimeEnvironment.getApplication())
        val host = AppHost(paused = true).apply { miniView = mini; detailVisible = false }
        val controller = TimelineController(host)
        try {
            controller.setPlaybackUri("file:///old.mp4")
            controller.attachStripListeners()
            val oldDownTime = SystemClock.uptimeMillis()
            sendStripTouch(mini, oldDownTime, MotionEvent.ACTION_DOWN, 100f)
            controller.setPlaybackUri("file:///new.mp4")
            sendStripTouch(mini, oldDownTime, MotionEvent.ACTION_UP, 100f)
            assertFalse(host.detailVisible)

            val downTime = SystemClock.uptimeMillis()
            sendStripTouch(mini, downTime, MotionEvent.ACTION_DOWN, 100f)
            sendStripTouch(mini, downTime, MotionEvent.ACTION_UP, 100f)
            assertTrue(host.detailVisible)
        } finally {
            controller.release()
        }
    }

    private fun bindDetailStrip(controller: TimelineController, host: AppHost) {
        controller.attachStripListeners()
        controller.onDurationOrViewport(host.duration, 1200f)
        controller.onPlaybackTime(host.position)
        host.detail.model = controller.model
        host.detail.layout(0, 0, 1200, 100)
    }

    private fun assertHeldTouchDragCancellation(positionUpdatesAfterDown: Boolean) {
        val host = AppHost(paused = false).apply { position = 35.0 }
        val exactCommands = mutableListOf<Pair<Double, Long>>()
        val controller = TimelineController(
            host = host,
            commandExecutor = {},
            exactSeekExecutor = { command, replyId ->
                exactCommands += command[1].toDouble() to replyId
                0
            },
        )
        controller.attachStripListeners()
        controller.onDurationOrViewport(120.0, 1200f)
        controller.onPlaybackTime(host.timePosSec())
        controller.model.setDensityPxPerSec(10f)
        host.detail.model = controller.model
        host.detail.layout(0, 0, 1200, 100)

        fun reportPosition() {
            host.position = 36.0
            controller.onPlaybackTime(36.0)
        }

        try {
            if (!positionUpdatesAfterDown) reportPosition()
            val displayedAtDown = controller.model.playheadT
            val downTime = SystemClock.uptimeMillis()
            sendStripTouch(host.detail, downTime, MotionEvent.ACTION_DOWN, 600f)
            assertFalse(host.isPaused())
            if (positionUpdatesAfterDown) reportPosition()
            val endX = 600f - (70.0 - displayedAtDown).toFloat() *
                controller.model.densityPxPerSec
            sendStripTouch(host.detail, downTime, MotionEvent.ACTION_MOVE, endX)
            assertEquals(70.0, controller.model.playheadT, 0.001)
            sendStripTouch(host.detail, downTime, MotionEvent.ACTION_CANCEL, endX)
            drainMpvCommandGate()
            controller.onMpvPlaybackRestart()
            drainMpvCommandGate()
            val expected = if (positionUpdatesAfterDown) 35.0 else 36.0
            controller.onMpvCommandReply(exactCommands.single().second, 0)
            controller.onMpvSeekStarted()
            host.seekPosition = expected
            controller.onMpvPlaybackRestart()
            drainMpvCommandGate()
            shadowOf(Looper.getMainLooper()).idle()

            assertEquals(expected, exactCommands.single().first, 0.001)
            assertEquals(listOf(expected), host.committedSeeks)
            assertFalse(host.isPaused())
        } finally {
            controller.release()
        }
    }

    private fun assertConsecutiveTouchDrags(
        firstPreviewIsLate: Boolean,
        cancelSecondDrag: Boolean = false,
        confirmFirstSeek: Boolean = false,
        laterPosition: Double? = null,
    ) {
        val host = AppHost(paused = false)
        val previews = mutableListOf<Double>()
        val exactCommands = mutableListOf<Pair<Double, Long>>()
        val controller = TimelineController(
            host = host,
            commandExecutor = { command -> previews += command[1].toDouble() },
            exactSeekExecutor = { command, replyId ->
                exactCommands += command[1].toDouble() to replyId
                0
            },
        )
        controller.attachStripListeners()
        controller.onDurationOrViewport(120.0, 1200f)
        controller.onPlaybackTime(host.timePosSec())
        controller.model.setDensityPxPerSec(10f)
        host.detail.model = controller.model
        host.detail.layout(0, 0, 1200, 100)

        fun dragTo(target: Double, endAction: Int = MotionEvent.ACTION_UP) {
            val downTime = SystemClock.uptimeMillis()
            val startX = 600f
            val endX = startX - (target - controller.model.playheadT).toFloat() *
                controller.model.densityPxPerSec
            sendStripTouch(host.detail, downTime, MotionEvent.ACTION_DOWN, startX)
            sendStripTouch(host.detail, downTime, MotionEvent.ACTION_MOVE, endX)
            sendStripTouch(host.detail, downTime, endAction, endX)
            drainMpvCommandGate()
        }

        try {
            dragTo(35.0)
            assertEquals(listOf(35.0), previews)
            assertTrue(exactCommands.isEmpty())
            if (!firstPreviewIsLate) {
                controller.onMpvPlaybackRestart()
                drainMpvCommandGate()
                assertEquals(35.0, exactCommands.single().first, 0.001)
                if (confirmFirstSeek) {
                    controller.onMpvCommandReply(exactCommands.single().second, 0)
                    controller.onMpvSeekStarted()
                    host.seekPosition = 35.0
                    controller.onMpvPlaybackRestart()
                    drainMpvCommandGate()
                    shadowOf(Looper.getMainLooper()).idle()
                    assertEquals(listOf(35.0), host.committedSeeks)
                    if (laterPosition != null) {
                        host.position = laterPosition
                        host.seekPosition = laterPosition
                        controller.onPlaybackTime(laterPosition)
                    }
                }
            }

            dragTo(70.0, if (cancelSecondDrag) MotionEvent.ACTION_CANCEL else MotionEvent.ACTION_UP)
            controller.onMpvPlaybackRestart()
            drainMpvCommandGate()
            val expectedTarget = if (cancelSecondDrag) laterPosition ?: 35.0 else 70.0
            controller.onMpvCommandReply(exactCommands.last().second, 0)
            controller.onMpvSeekStarted()
            host.seekPosition = expectedTarget
            controller.onMpvPlaybackRestart()
            drainMpvCommandGate()
            shadowOf(Looper.getMainLooper()).idle()

            val committed = if (confirmFirstSeek) listOf(35.0, expectedTarget) else listOf(expectedTarget)
            assertEquals(expectedTarget, exactCommands.last().first, 0.001)
            assertEquals(committed, host.committedSeeks)
            assertFalse(host.isPaused())
            assertNull(ShadowToast.getLatestToast())
        } finally {
            controller.release()
        }
    }

    private fun sendStripTouch(view: TimelineStripView, downTime: Long, action: Int, x: Float) {
        val event = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, x, 50f, 0)
        try {
            assertTrue(view.onTouchEvent(event))
        } finally {
            event.recycle()
        }
    }

    @Test
    fun confirmedSeekRestoresPlayingEvenWhenTheQueueIsSlowToDrain() =
        assertDelayedResume(pausesPresentation = false)

    @Test
    fun presentationPauseDiscardsDelayedResumeAfterAConfirmedSeek() =
        assertDelayedResume(pausesPresentation = true)

    private fun assertDelayedResume(pausesPresentation: Boolean) {
        val host = AppHost(paused = false)
        var replyId = 0L
        val controller = TimelineController(host = host, exactSeekExecutor = { _, id ->
            replyId = id
            0
        })
        val entered = CountDownLatch(1)
        val unblock = CountDownLatch(1)
        val main = shadowOf(Looper.getMainLooper())
        try {
            controller.beginScrubForTest()
            controller.endScrubForTest(50.0)
            drainMpvCommandGate()
            controller.onMpvCommandReply(replyId, 0)
            controller.onMpvSeekStarted()
            MpvCommandGate.execute {
                entered.countDown()
                unblock.await(5, TimeUnit.SECONDS)
            }
            assertTrue(entered.await(2, TimeUnit.SECONDS))
            host.seekPosition = 50.0
            controller.onMpvPlaybackRestart()
            assertEquals(listOf(50.0), host.committedSeeks)
            main.idleFor(Duration.ofMillis(3_100))
            assertTrue(host.isPaused())
            if (pausesPresentation) {
                controller.onHostPresentationPaused()
                controller.onHostPresentationResumed()
            }

            unblock.countDown()
            drainMpvCommandGate()
            main.idle()
            assertEquals(pausesPresentation, host.isPaused())
            if (pausesPresentation) assertTrue(controller.canFillThumbnailsForTest())
            assertNull(ShadowToast.getLatestToast())
        } finally {
            unblock.countDown()
            controller.release()
        }
    }

    @Test
    fun switchingMediaDiscardsPendingExactSeek() = assertPendingSeekDiscarded {
        it.setPlaybackUri("file:///another.mkv")
    }

    @Test
    fun presentationPauseDiscardsPendingExactSeek() = assertPendingSeekDiscarded {
        it.onHostPresentationPaused()
        it.onHostPresentationResumed()
    }

    @Test
    fun beginningPinchDiscardsPendingExactSeek() = assertPendingSeekDiscarded {
        it.beginDensityGestureForTest()
    }

    private fun assertPendingSeekDiscarded(invalidate: (TimelineController) -> Unit) {
        val host = AppHost(paused = false)
        var replyId = 0L
        val controller = TimelineController(host = host, exactSeekExecutor = { _, id ->
            replyId = id
            0
        })
        controller.setPlaybackUri("file:///first.mkv")
        controller.beginScrubForTest()
        controller.endScrubForTest(50.0)
        drainMpvCommandGate()
        controller.onMpvCommandReply(replyId, 0)
        assertTrue(controller.isScrubbingForTest)

        invalidate(controller)
        host.seekPosition = 50.0
        controller.onMpvPlaybackRestart()
        controller.onMpvCommandReply(replyId, -1)
        drainMpvCommandGate()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(TimelineController.EXACT_CONFIRM_TIMEOUT_MS + 1))

        assertTrue(host.isPaused())
        assertFalse(controller.isScrubbingForTest)
        assertTrue(host.committedSeeks.isEmpty())
        assertNull(ShadowToast.getLatestToast())
        controller.release()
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
        val controller = TimelineController(host = host, enabled = true)
        controller.attachStripListeners()
        val sentinel = TimelineCoordinateModel(20.0, 400f, 20f)
        host.detail.model = sentinel

        host.detail.listener?.onDensityChanged()

        assertSame(sentinel, host.detail.model)
    }

    // H1：正常播放进度只更新游标，不得逐帧刷新缩略图槽位（含 SHA-256 指纹）。
    // 使用无条带 Host，使 uiCoalescer 走 main.post，便于 Robolectric idle 冲刷。
    @Test
    fun onPlaybackTime_doesNotRefreshThumbnailSlots() {
        val host = FakeHost()
        val controller = TimelineController(host = host, enabled = true)
        controller.onDurationOrViewport(120.0, 800f)
        shadowOf(Looper.getMainLooper()).idle()
        val baseline = controller.slotRefreshCountForTest

        repeat(5) { i ->
            controller.onPlaybackTime(10.0 + i * 0.2)
            shadowOf(Looper.getMainLooper()).idle()
        }

        assertEquals(
            "播放进度回调不得触发 refreshSlotsFromCacheOnly",
            baseline,
            controller.slotRefreshCountForTest
        )
        assertEquals(10.8, controller.model.playheadT, 0.0)
    }

    // H1：拖动中时间线应连续跟随，但不得每 move 重算槽位缓存。
    @Test
    fun moveScrub_doesNotRefreshThumbnailSlotsEachMove() {
        val host = FakeHost()
        val controller = TimelineController(host = host, enabled = true)
        controller.onDurationOrViewport(120.0, 800f)
        shadowOf(Looper.getMainLooper()).idle()
        val baseline = controller.slotRefreshCountForTest

        controller.beginScrubForTest()
        controller.moveScrubForTest(20.0)
        controller.moveScrubForTest(35.0)
        controller.moveScrubForTest(50.0)
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(
            "Scrub move 不得逐次 refreshSlotsFromCacheOnly",
            baseline,
            controller.slotRefreshCountForTest
        )
    }

    // H4：正常播放只重绘可见条带，不得走完整 rebindViews（双绑+HUD）。
    @Test
    fun onPlaybackTime_doesNotIncrementUiRebindCount() {
        val host = FakeHost()
        val controller = TimelineController(host = host, enabled = true)
        controller.onDurationOrViewport(120.0, 800f)
        shadowOf(Looper.getMainLooper()).idle()
        val baseline = controller.uiRebindCountForTest

        repeat(5) { i ->
            controller.onPlaybackTime(10.0 + i * 0.25)
            shadowOf(Looper.getMainLooper()).idle()
        }

        assertEquals(
            "播放进度不得走 rebindViews 完整重绑路径",
            baseline,
            controller.uiRebindCountForTest
        )
        assertEquals(11.0, controller.model.playheadT, 0.0)
    }

    // 播放属性间隙内按墙钟外推，避免 time-pos 稀疏导致时快时慢。
    @Test
    fun playhead_extrapolatesBetweenPropertyUpdates() {
        var nowMs = 1_000L
        val host = FakeHost()
        val controller = TimelineController(host = host, enabled = true)
        controller.installPlayheadClockForTest { nowMs }
        controller.onDurationOrViewport(120.0, 800f)
        controller.onPlaybackTime(10.0)

        nowMs += 250L
        controller.tickPlayheadFrameForTest()

        assertEquals(10.25, controller.model.playheadT, 0.001)
    }

    @Test
    fun playhead_doesNotExtrapolateWhilePaused() {
        var nowMs = 1_000L
        val host = FakeHost()
        host.setPaused(true)
        val controller = TimelineController(host = host, enabled = true)
        controller.installPlayheadClockForTest { nowMs }
        controller.onDurationOrViewport(120.0, 800f)
        controller.onPlaybackTime(10.0)

        nowMs += 500L
        controller.tickPlayheadFrameForTest()

        assertEquals(10.0, controller.model.playheadT, 0.0)
    }

    // P1：外推不得超过片长，避免片尾游标过冲再被属性拽回造成时快时慢。
    @Test
    fun playhead_extrapolationClampsToDuration() {
        var nowMs = 1_000L
        val host = FakeHost()
        val controller = TimelineController(host = host, enabled = true)
        controller.installPlayheadClockForTest { nowMs }
        controller.onDurationOrViewport(100.0, 800f)
        controller.onPlaybackTime(99.5)

        nowMs += 2_000L
        controller.tickPlayheadFrameForTest()

        assertEquals(100.0, controller.model.playheadT, 0.001)
        assertEquals(
            100.0,
            controller.extrapolatedPlayheadForTest(),
            0.001
        )
    }

    @Test
    fun playbackProperty_intTimePosSkippedWhenFullAvailable() {
        assertFalse(
            TimelinePlaybackSync.shouldUpdateTimeline(
                property = "time-pos",
                hasPositionFullSec = true
            )
        )
        assertTrue(
            TimelinePlaybackSync.shouldUpdateTimeline(
                property = "time-pos/full",
                hasPositionFullSec = true
            )
        )
        assertTrue(
            TimelinePlaybackSync.shouldUpdateTimeline(
                property = "time-pos",
                hasPositionFullSec = false
            )
        )
    }

    // H2：预览 seek 若迟迟收不到 PLAYBACK_RESTART，超时后必须释放 in-flight。
    @Test
    fun previewSeek_timeoutReleasesInFlightWithoutRestart() {
        val host = FakeHost()
        val controller = TimelineController(host = host, enabled = true)
        controller.armPreviewSeekTimeoutForTest()
        assertTrue(controller.isPreviewSeekInFlightForTest)

        shadowOf(Looper.getMainLooper()).idleFor(
            Duration.ofMillis(TimelineController.PREVIEW_SEEK_TIMEOUT_MS + 50)
        )

        assertFalse(
            "预览 seek 超时后必须清除 previewSeekInFlight",
            controller.isPreviewSeekInFlightForTest
        )
    }

    // —— R0-TL-SCRUB-SURFACE（锁定回归 / 可证伪 RED）——

    /** LOCK：Scrub 期零 grabThumbnail（含 Idle 调度入口与 pause 回调）。 */
    @Test
    fun scrubMove_doesNotCallGrabThumbnail() {
        val bmp = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
        val source = CountingFrameSource(bmp)
        val host = AppHost(paused = false)
        val controller = TimelineController(
            host = host,
            memoryCache = ThumbnailMemoryCache(),
            enabled = true,
            frameSource = source,
            idleGrabDispatcher = IdleGrabDispatcher { it() }
        )
        controller.onDurationOrViewport(120.0, 800f)
        controller.onPlaybackTime(10.0)
        shadowOf(Looper.getMainLooper()).idle()

        controller.beginScrubForTest()
        assertEquals(TimelineInteractionPhase.Scrubbing, controller.interactionPhaseForTest())
        assertTrue(host.isPaused())
        assertFalse(controller.interactionPhaseForTest().allows(TimelinePhaseOp.GrabThumbnail))

        controller.onHostPauseChanged(true)
        controller.maybeScheduleIdleFillForTest()
        controller.maybeSchedulePausedAdjacentFillForTest()
        controller.moveScrubForTest(20.0)
        controller.moveScrubForTest(35.0)
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals("Scrub 期不得 grabThumbnail", 0, source.grabCount)
        assertFalse(controller.pausedFillActiveForTest)
    }

    /**
     * LOCK：预览间隔常量与协调器行为钉死 ≈500ms。
     * 行为断言复用 TimelineSeekCoordinator（Controller 内嵌同一常量）。
     */
    @Test
    fun scrubFastSeeks_respectPreviewInterval() {
        assertEquals(500L, TimelineController.PREVIEW_INTERVAL_MS)
        assertEquals(1_500L, TimelineController.PREVIEW_SEEK_TIMEOUT_MS)

        var nowMs = 0L
        val coordinator = TimelineSeekCoordinator(
            previewIntervalMs = TimelineController.PREVIEW_INTERVAL_MS,
            nowMs = { nowMs }
        )
        coordinator.begin(0.0)
        assertEquals(TimelineSeekAction.Fast(10.0), coordinator.move(10.0))

        nowMs = 80L
        assertNull(coordinator.move(20.0))
        assertNull(coordinator.onFastSeekFinished())

        nowMs = 499L
        assertNull(coordinator.onPreviewIntervalElapsed())
        nowMs = 500L
        assertEquals(TimelineSeekAction.Fast(20.0), coordinator.onPreviewIntervalElapsed())
    }

    /** LOCK：原播放中拖动 → 开始暂停；Exact 确认后恢复播放且零 fill grab。 */
    @Test
    fun scrubEnd_whilePlaying_restoresPlaybackWithoutFillGrab() {
        val bmp = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
        val source = CountingFrameSource(bmp)
        val host = AppHost(paused = false)
        var replyId = 0L
        val controller = TimelineController(
            host = host,
            memoryCache = ThumbnailMemoryCache(),
            enabled = true,
            frameSource = source,
            idleGrabDispatcher = IdleGrabDispatcher { it() },
            exactSeekExecutor = { _, id ->
                replyId = id
                0
            },
        )
        controller.onDurationOrViewport(120.0, 800f)
        controller.onPlaybackTime(10.0)
        shadowOf(Looper.getMainLooper()).idle()

        controller.beginScrubForTest()
        assertTrue(host.isPaused())
        controller.endScrubForTest(50.0)
        drainMpvCommandGate()
        controller.onMpvCommandReply(replyId, 0)
        host.seekPosition = 50.0
        controller.onMpvSeekStarted()
        controller.onMpvPlaybackRestart()
        assertFalse(controller.isScrubbingForTest)
        drainMpvCommandGate()
        shadowOf(Looper.getMainLooper()).idle()
        assertFalse("跳转确认后应恢复播放，无需等待超时", host.isPaused())
        assertEquals(0, source.grabCount)
        assertFalse(controller.pausedFillActiveForTest)
        assertEquals(TimelineInteractionPhase.IdlePlaying, controller.interactionPhaseForTest())
        assertEquals(listOf(50.0), host.committedSeeks)
        assertNull(ShadowToast.getLatestToast())
        controller.beginScrubForTest()
        assertTrue(controller.isScrubbingForTest)
        controller.release()
    }

    @Test
    fun failedCommandSubmissionRestoresPlayingAndWarns() = assertExactFailure(submitError = -1)

    @Test
    fun failedCommandReplyRestoresPlayingAndWarns() = assertExactFailure(submitError = 0)

    private fun assertExactFailure(submitError: Int) {
        val host = AppHost(paused = false)
        var replyId = 0L
        val controller = TimelineController(
            host = host,
            exactSeekExecutor = { _, id ->
                replyId = id
                submitError
            },
        )
        controller.onDurationOrViewport(120.0, 800f)
        controller.beginScrubForTest()
        assertTrue(host.isPaused())
        controller.endScrubForTest(50.0)
        drainMpvCommandGate()
        if (submitError == 0) controller.onMpvCommandReply(replyId, -1)
        repeat(2) {
            drainMpvCommandGate()
            shadowOf(Looper.getMainLooper()).idle()
        }

        assertFalse(
            "Exact 失败后仍须恢复拖动前播放状态",
            host.isPaused()
        )
        assertFalse(controller.isScrubbingForTest)
        assertTrue(host.committedSeeks.isEmpty())
        assertEquals(host.context().getString(R.string.timeline_seek_failed), ShadowToast.getTextOfLatestToast())
        controller.release()
    }

    private fun drainMpvCommandGate() {
        MpvCommandGate.submit { null }.get(2, TimeUnit.SECONDS)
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

    /** 带 Application Context，供 Exact 失败 Toast / 相位测试使用。 */
    private class AppHost(paused: Boolean = false) : TimelineController.Host {
        private var pausedState = paused
        private var mutedState = false
        private val lock = TimelineGestureLock()
        val detail = TimelineStripView(RuntimeEnvironment.getApplication())
        val committedSeeks = mutableListOf<Double>()
        var position = 10.0
        var seekPosition: Double? = null
        var seekPositionAvailable = true
        var duration = 120.0
        var detailVisible = true
        var miniView: TimelineStripView? = null
        override fun context(): android.content.Context = RuntimeEnvironment.getApplication()
        override fun isPaused(): Boolean = pausedState
        override fun setPaused(paused: Boolean) { pausedState = paused }
        override fun isMuted(): Boolean = mutedState
        override fun setMuted(muted: Boolean) { mutedState = muted }
        override fun playbackSpeed(): Double = 1.0
        override fun setPlaybackSpeed(speed: Double) {}
        override fun durationSec(): Double = duration
        override fun timePosSec(): Double = position
        override fun currentSeekPositionSec() = if (seekPositionAvailable) seekPosition ?: position else null
        override fun showDetail(show: Boolean) { detailVisible = show }
        override fun isDetailVisible(): Boolean = detailVisible
        override fun miniStrip() = miniView
        override fun detailStrip(): TimelineStripView = detail
        override fun onTimelineSeekCommitted(t: Double) { committedSeeks += t }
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
