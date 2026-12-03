package `is`.xyz.mpv.timeline

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Canvas
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.ln
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.doAnswer
import org.mockito.Mockito.spy
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** R0-TL-ZOOM-VELOCITY C2：StripView 生产热路径仅速度 API + 本地 invalidate。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TimelineStripViewZoomHotPathTest {

    @Test
    fun modeDriftAndDraw_followSameAdmittedWindow_acrossStopResetStart() {
        val metrics = spy(TimelineMetrics(nowNanos = { 1L }))
        val view = TimelineStripView(RuntimeEnvironment.getApplication()).apply {
            bindModel(TimelineCoordinateModel(120.0, 800f, 40f))
            layout(0, 0, 800, 120)
            attachMeasurement(metrics, null)
        }
        val canvas = Canvas(Bitmap.createBitmap(800, 120, Bitmap.Config.ARGB_8888))
        val firstContext = TimelineRunContext.from("t01-first")
        val secondContext = TimelineRunContext.from("t01-second")
        val admissionReached = CountDownLatch(1)
        val allowAdmission = CountDownLatch(1)
        val armed = AtomicBoolean(false)
        doAnswer { invocation ->
            if (armed.compareAndSet(true, false)) {
                admissionReached.countDown()
                assertTrue("准入等待必须有界", allowAdmission.await(10, TimeUnit.SECONDS))
            }
            invocation.callRealMethod()
        }.`when`(metrics).beginFrame()

        assertTrue(metrics.start(firstContext))
        view.setRenderMode(TimelineRenderMode.CANVAS_A)
        view.draw(canvas)
        val executor = Executors.newSingleThreadExecutor()
        val transition = executor.submit<TimelineMetricSnapshot> {
            try {
                assertTrue("异常绘制必须到达真实准入入口", admissionReached.await(10, TimeUnit.SECONDS))
                assertTrue(metrics.stop())
                val snapshot = measuredSnapshot(metrics, firstContext)
                metrics.reset()
                assertTrue(metrics.start(secondContext))
                snapshot
            } finally {
                allowAdmission.countDown()
            }
        }
        val first: TimelineMetricSnapshot
        try {
            view.setRenderMode(TimelineRenderMode.RENDERNODE_B)
            armed.set(true)
            view.draw(canvas)
            first = transition.get(10, TimeUnit.SECONDS)
        } finally {
            // 先解除自有锁存，再等待后台任务；失败路径也不得留下 writer。
            admissionReached.countDown()
            allowAdmission.countDown()
            executor.shutdown()
            try {
                transition.get(10, TimeUnit.SECONDS)
            } finally {
                if (!executor.awaitTermination(10, TimeUnit.SECONDS)) {
                    executor.shutdownNow()
                    assertTrue(executor.awaitTermination(10, TimeUnit.SECONDS))
                }
            }
        }
        assertTrue(metrics.stop())
        val second = measuredSnapshot(metrics, secondContext)
        assertWindowCounts(first, TimelineActualRenderer.CANVAS_A)
        assertWindowCounts(second, TimelineActualRenderer.RENDERNODE_B_UNAVAILABLE)
        assertEquals("W1 健康帧不得被下一次异常绘制污染", 0L, first.modeDriftCount)
        assertTrue("W1 健康窗口应满足局部合同", first.localContractComplete)
        assertEquals("W2 异常必须与其真实帧同窗", 1L, second.modeDriftCount)
        assertFalse("W2 异常窗口不得满足局部合同", second.localContractComplete)
        assertFalse(first.formalEvidenceComplete)
        assertFalse(second.formalEvidenceComplete)
    }

    private fun assertWindowCounts(snapshot: TimelineMetricSnapshot, renderer: TimelineActualRenderer) {
        assertTrue(snapshot.started)
        assertTrue(snapshot.stopped)
        assertFalse(snapshot.running)
        assertEquals(1L, snapshot.frameCount)
        assertEquals(1L, snapshot.frameDurationHistogram.sum())
        assertEquals(1L, snapshot.actualRendererCounts.values.sum())
        TimelineActualRenderer.values().forEach {
            assertEquals(if (it == renderer) 1L else 0L, snapshot.actualRendererCounts[it])
        }
        assertEquals(0L, snapshot.unknownOriginCount)
        assertTrue(snapshot.identity?.bindingComplete == true)
        assertTrue(snapshot.requiredCasesStructurallyComplete)
    }

    @Test
    fun rejectedAdmission_doesNotRecordDrift_andStillDrawsFallback() {
        val metrics = spy(TimelineMetrics(nowNanos = { 1L }))
        val view = measuredView(metrics)
        val canvas = Canvas(Bitmap.createBitmap(800, 120, Bitmap.Config.ARGB_8888))
        val context = TimelineRunContext.from("t01-rejected")
        val reached = CountDownLatch(1)
        val release = CountDownLatch(1)
        val armed = AtomicBoolean(false)
        doAnswer { invocation ->
            if (armed.compareAndSet(true, false)) {
                reached.countDown()
                assertTrue(release.await(10, TimeUnit.SECONDS))
            }
            invocation.callRealMethod()
        }.`when`(metrics).beginFrame()
        assertTrue(metrics.start(context))
        view.draw(canvas)
        val drawnBefore = view.contentDrawCountForTest
        val executor = Executors.newSingleThreadExecutor()
        val closed = executor.submit<TimelineMetricSnapshot> {
            try {
                assertTrue(reached.await(10, TimeUnit.SECONDS))
                assertTrue(metrics.stop())
                measuredSnapshot(metrics, context)
            } finally {
                release.countDown()
            }
        }
        val before: TimelineMetricSnapshot
        try {
            view.setRenderMode(TimelineRenderMode.RENDERNODE_B)
            armed.set(true)
            view.draw(canvas)
            before = closed.get(10, TimeUnit.SECONDS)
        } finally {
            reached.countDown()
            release.countDown()
            executor.shutdown()
            try {
                closed.get(10, TimeUnit.SECONDS)
            } finally {
                if (!executor.awaitTermination(10, TimeUnit.SECONDS)) {
                    executor.shutdownNow()
                    assertTrue(executor.awaitTermination(10, TimeUnit.SECONDS))
                }
            }
        }
        val after = measuredSnapshot(metrics, context)
        assertWindowCounts(before, TimelineActualRenderer.CANVAS_A)
        assertWindowCounts(after, TimelineActualRenderer.CANVAS_A)
        assertEquals(0L, before.modeDriftCount)
        assertEquals(0L, after.modeDriftCount)
        assertTrue(before.localContractComplete)
        assertTrue(after.localContractComplete)
        assertEquals(drawnBefore + 1, view.contentDrawCountForTest)
        assertEquals(TimelineActualRenderer.RENDERNODE_B_UNAVAILABLE, view.lastActualRendererForTest)
    }

    @Test
    fun nestedRejectedDraw_doesNotPolluteOrReleaseOuterFrame() {
        val metrics = TimelineMetrics(nowNanos = { 1L })
        val context = TimelineRunContext.from("t01-nested")
        val view = measuredView(metrics)
        val canvas = Canvas(Bitmap.createBitmap(800, 120, Bitmap.Config.ARGB_8888))
        assertTrue(metrics.start(context))
        val outer = metrics.beginFrame()
        assertNotEquals(TimelineMetrics.NO_FRAME_START, outer)
        try {
            view.setRenderMode(TimelineRenderMode.RENDERNODE_B)
            view.draw(canvas)
            // 内层拒测后仍保有外层绑定，重复 beginFrame 必须继续拒绝。
            assertEquals(TimelineMetrics.NO_FRAME_START, metrics.beginFrame())
        } finally {
            metrics.endFrame(TimelineActualRenderer.CANVAS_A, outer)
        }
        assertTrue(metrics.stop())
        val snapshot = measuredSnapshot(metrics, context)
        assertWindowCounts(snapshot, TimelineActualRenderer.CANVAS_A)
        assertEquals(0L, snapshot.modeDriftCount)
        assertTrue(snapshot.localContractComplete)
        assertTrue(view.contentDrawCountForTest > 0)
    }

    @Test
    fun healthyAndFallbackWindows_haveOppositeLocalCompleteness() {
        for (mode in listOf(TimelineRenderMode.CANVAS_A, TimelineRenderMode.RENDERNODE_B)) {
            val metrics = TimelineMetrics(nowNanos = { 1L })
            val context = TimelineRunContext.from("t01-control-$mode")
            val view = measuredView(metrics)
            assertTrue(metrics.start(context))
            view.setRenderMode(mode)
            view.draw(Canvas(Bitmap.createBitmap(800, 120, Bitmap.Config.ARGB_8888)))
            assertTrue(metrics.stop())
            val snapshot = measuredSnapshot(metrics, context)
            val healthy = mode == TimelineRenderMode.CANVAS_A
            assertWindowCounts(snapshot, if (healthy) TimelineActualRenderer.CANVAS_A else TimelineActualRenderer.RENDERNODE_B_UNAVAILABLE)
            assertEquals(if (healthy) 0L else 1L, snapshot.modeDriftCount)
            assertEquals(healthy, snapshot.localContractComplete)
            assertFalse(snapshot.formalEvidenceComplete)
        }
    }

    private fun measuredView(metrics: TimelineMetrics) =
        TimelineStripView(RuntimeEnvironment.getApplication()).apply {
            bindModel(TimelineCoordinateModel(120.0, 800f, 40f))
            layout(0, 0, 800, 120)
            attachMeasurement(metrics, null)
        }

    private fun measuredSnapshot(metrics: TimelineMetrics, context: TimelineRunContext): TimelineMetricSnapshot {
        val identity = TimelineRunIdentity(
            runContextIdentity = context,
            expectedRepository = "YAQINHUANG/redroid_player", observedRepository = "YAQINHUANG/redroid_player",
            expectedBranch = "codex/tl-perf-01-stage1-20260903", observedBranch = "codex/tl-perf-01-stage1-20260903",
            expectedCompareBaseGitHead = "base", observedCompareBaseGitHead = "base",
            expectedScopeX = "scope-x", observedScopeX = "scope-x",
            expectedFreezeReference = "freeze", observedFreezeReference = "freeze",
            expectedReviewGitHead = "git-a", evidenceAuditGitHead = "git-a", apkBuildGitHead = "git-a",
            expectedSourceTreeIdentity = "tree-a", apkSourceTreeIdentity = "tree-a",
            apkRole = TimelineApkRole.TIMELINE_QA_SEAM, deviceIdHash = "device-a", sampleIdHash = "sample-a",
        )
        val reconciliation = TimelineMetricRegistry.reconcile(
            TimelineMetricRegistry.expectedRequiredTestIds().map {
                TimelineRegistryResult(it, context, TimelineCaseVerdict.PASS)
            },
            context,
        )
        return metrics.snapshot(identity, reconciliation)
    }

    @Test
    fun setSlotBitmaps_copiesCallerMapOwnership() {
        val view = TimelineStripView(RuntimeEnvironment.getApplication())
        val bitmap = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
        val source = mutableMapOf(1L to bitmap)

        view.setSlotBitmaps(source)
        source.clear()

        assertEquals("View 不得持有调用方可变 Map", 1, view.slotBitmapCountForTest())
    }

    @Test
    fun pinchHotPath_appliesSpanVelocityWithoutDensityChangedCallback() {
        var densityChangedCalls = 0
        val view = TimelineStripView(RuntimeEnvironment.getApplication()).apply {
            allowPinch = true
            miniMode = false
            listener = object : TimelineStripView.Listener {
                override fun captureScrubStart(visiblePosition: Double?) = TimelineStripView.ScrubPress({ true }) { true }
                override fun onScrubMove(t: Double) {}
                override fun onScrubEnd(t: Double) {}
                override fun onScrubCancel() {}
                override fun onOpenDetailRequested() {}
                override fun onDensityGestureStart() {}
                override fun onDensityGestureEnd() {}
                override fun onDensityChanged() {
                    densityChangedCalls++
                }
            }
        }
        val model = TimelineCoordinateModel(120.0, 800f, 40f)
        view.bindModel(model)
        val densityBefore = model.densityPxPerSec

        view.simulatePinchVelocityForTest(800f, 0L)
        shadowOf(Looper.getMainLooper()).idle()

        assertNotEquals(densityBefore, model.densityPxPerSec)
        assertEquals(0, densityChangedCalls)
    }

    @Test
    fun pinchHotPath_sameFrameCoalescesToLatestVelocity() {
        fun densityAfter(vararg samples: Pair<Float, Long>, flushAt: Long): Float {
            val view = TimelineStripView(RuntimeEnvironment.getApplication()).apply {
                allowPinch = true
                miniMode = false
            }
            val model = TimelineCoordinateModel(120.0, 800f, 40f)
            view.bindModel(model)
            for ((velocity, t) in samples) {
                view.simulatePinchVelocityForTest(velocity, t, flush = false)
            }
            view.flushZoomFrameForTest(flushAt)
            return model.densityPxPerSec
        }

        val slowDensity = densityAfter(200f to 0L, flushAt = 16L)
        val fastDensity = densityAfter(200f to 0L, 800f to 8L, flushAt = 16L)

        // 同帧只保留最新速度：800 vs 200 → |Δlog d| 约 4×（非绝对密度 1.5×）
        val d0 = 40f
        val dSlow = abs(ln(slowDensity / d0))
        val dFast = abs(ln(fastDensity / d0))
        assertTrue(dFast > dSlow * 1.5f)
    }

    /**
     * 中线附近小间距捏合：Δspan=8px（低于典型 ScaleGestureDetector spanSlop），
     * 生产路径仍须改密度——证伪「中线死区」。
     */
    @Test
    fun pinchNearCenterline_smallSpanDelta_updatesDensityWithoutDetectorSlop() {
        val view = TimelineStripView(RuntimeEnvironment.getApplication()).apply {
            allowPinch = true
            miniMode = false
        }
        val w = View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY)
        val h = View.MeasureSpec.makeMeasureSpec(120, View.MeasureSpec.EXACTLY)
        view.measure(w, h)
        view.layout(0, 0, 1000, 120)
        val model = TimelineCoordinateModel(120.0, 1000f, 50f)
        view.bindModel(model)
        val d0 = model.densityPxPerSec

        val downTime = 1000L
        // 双指跨中线（cx=500），初始间距 40px
        view.onTouchEvent(twoFingerEvent(downTime, downTime, MotionEvent.ACTION_DOWN, 480f, 60f))
        view.onTouchEvent(
            twoFingerEvent(
                downTime,
                downTime + 10L,
                MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                480f,
                60f,
                520f,
                60f,
            ),
        )
        // 仅张开 8px（低于常见 spanSlop≈16–32px）
        view.onTouchEvent(
            twoFingerEvent(
                downTime,
                downTime + 26L,
                MotionEvent.ACTION_MOVE,
                476f,
                60f,
                524f,
                60f,
            ),
        )
        view.flushZoomFrameForTest(downTime + 42L)
        shadowOf(Looper.getMainLooper()).idle()

        assertNotEquals("中线小位移须生效，不得被 spanSlop 吃掉", d0, model.densityPxPerSec)
        assertTrue(model.densityPxPerSec > d0)
    }

    @Test
    fun pinchHotPath_usesMediaTimeProvisionalFrameAfterDensityBucketChanges() {
        val view = TimelineStripView(RuntimeEnvironment.getApplication()).apply {
            allowPinch = true
            miniMode = false
        }
        val w = View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY)
        val h = View.MeasureSpec.makeMeasureSpec(120, View.MeasureSpec.EXACTLY)
        view.measure(w, h)
        view.layout(0, 0, 800, 120)
        val model = TimelineCoordinateModel(120.0, 800f, 40f)
        model.playheadT = 10.0
        view.bindModel(model)

        val planner = ThumbnailSlotPlanner(
            RuntimeEnvironment.getApplication().resources.displayMetrics.density *
                FilmstripSlotGeometry.DEFAULT_SLOT_WIDTH_DP
        )
        val sourceCenterSec = 8.0
        val oldBucket = planner.bucketFor(model, sourceCenterSec)
        val green = Bitmap.createBitmap(160, 90, Bitmap.Config.ARGB_8888)
        green.eraseColor(Color.GREEN)
        view.setSlotBitmaps(mapOf(oldBucket to green))

        val downTime = 1000L
        view.onTouchEvent(twoFingerEvent(downTime, downTime, MotionEvent.ACTION_DOWN, 360f, 60f))
        view.onTouchEvent(
            twoFingerEvent(
                downTime,
                downTime + 10L,
                MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                360f,
                60f,
                440f,
                60f,
            )
        )
        view.simulatePinchVelocityForTest(4000f, downTime + 20L)

        assertTrue("缩放应改变密度", model.densityPxPerSec > 40f)
        val newBucket = planner.bucketFor(model, sourceCenterSec)
        assertNotEquals("测试必须经过不同密度槽位序号", oldBucket, newBucket)
        val newSlotDurationSec = planner.slotDurationSec(model)
        val newCenterSec = (newBucket + 0.5) * newSlotDurationSec
        assertSame(
            "密度桶变化后应按实际媒体时间显示临时图",
            green,
            view.bitmapForSlotForTest(newBucket, newCenterSec)
        )
    }

    @Test
    fun changingMediaUri_clearsProvisionalFrames() {
        val host = DualStripHost()
        host.layoutStrips(800, 120)
        val controller = TimelineController(host = host, enabled = true)
        controller.attachStripListeners()
        val model = TimelineCoordinateModel(120.0, 800f, 40f).apply {
            playheadT = 10.0
        }
        host.detail.bindModel(model)
        val planner = ThumbnailSlotPlanner(
            RuntimeEnvironment.getApplication().resources.displayMetrics.density *
                FilmstripSlotGeometry.DEFAULT_SLOT_WIDTH_DP
        )
        val sourceCenterSec = 8.0
        val oldBucket = planner.bucketFor(model, sourceCenterSec)
        val green = Bitmap.createBitmap(160, 90, Bitmap.Config.ARGB_8888)
        host.detail.setSlotBitmaps(mapOf(oldBucket to green))

        val downTime = 1000L
        host.detail.onTouchEvent(twoFingerEvent(downTime, downTime, MotionEvent.ACTION_DOWN, 360f, 60f))
        host.detail.onTouchEvent(
            twoFingerEvent(
                downTime,
                downTime + 10L,
                MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                360f,
                60f,
                440f,
                60f,
            )
        )
        assertTrue(MpvCommandGate.awaitIdle(3_000L))
        shadowOf(Looper.getMainLooper()).idle()
        host.detail.onTouchEvent(twoFingerEvent(
            downTime, downTime + 15L, MotionEvent.ACTION_MOVE, 360f, 60f, 440f, 60f,
        ))
        host.detail.simulatePinchVelocityForTest(4000f, downTime + 20L)
        val newBucket = planner.bucketFor(model, sourceCenterSec)
        val newCenterSec = (newBucket + 0.5) * planner.slotDurationSec(model)
        assertSame(green, host.detail.bitmapForSlotForTest(newBucket, newCenterSec))

        controller.setPlaybackUri("file:///tmp/next.mkv")

        assertNull("媒体切换后不得继续显示旧媒体临时图", host.detail.bitmapForSlotForTest(newBucket, newCenterSec))
        controller.release()
    }

    @Test
    fun realMotionEvent_scrubThenSecondFingerStartsPinchWithoutScrubCancel() {
        var scrubStarts = 0
        var scrubCancels = 0
        var densityStarts = 0
        var densityEnds = 0
        val view = TimelineStripView(RuntimeEnvironment.getApplication()).apply {
            allowPinch = true
            miniMode = false
            listener = object : TimelineStripView.Listener {
                override fun captureScrubStart(visiblePosition: Double?) = TimelineStripView.ScrubPress({ true }) {
                    scrubStarts++
                    true
                }

                override fun onScrubMove(t: Double) {}

                override fun onScrubEnd(t: Double) {}

                override fun onScrubCancel() {
                    scrubCancels++
                }

                override fun onOpenDetailRequested() {}

                override fun onDensityGestureStart() {
                    densityStarts++
                }

                override fun onDensityGestureEnd() {
                    densityEnds++
                }

                override fun onDensityChanged() {}
            }
        }
        view.bindModel(TimelineCoordinateModel(120.0, 800f, 40f))
        val downTime = 1000L
        view.onTouchEvent(singleFingerEvent(downTime, downTime, MotionEvent.ACTION_DOWN, 100f))
        view.onTouchEvent(singleFingerEvent(downTime, downTime + 40L, MotionEvent.ACTION_MOVE, 140f))
        assertEquals(1, scrubStarts)

        view.onTouchEvent(
            twoFingerEvent(
                downTime,
                downTime + 60L,
                MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                140f,
                60f,
                180f,
                60f,
            ),
        )
        view.onTouchEvent(
            twoFingerEvent(
                downTime,
                downTime + 80L,
                MotionEvent.ACTION_MOVE,
                132f,
                60f,
                188f,
                60f,
            ),
        )
        view.onTouchEvent(
            twoFingerEvent(
                downTime,
                downTime + 90L,
                MotionEvent.ACTION_POINTER_UP or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                132f,
                60f,
                188f,
                60f,
            ),
        )
        view.onTouchEvent(singleFingerEvent(downTime, downTime + 100L, MotionEvent.ACTION_UP, 132f))

        assertEquals(1, densityStarts)
        assertEquals(1, densityEnds)
        assertEquals("第二指接管时不得派发 Scrub cancel", 0, scrubCancels)
    }

    @Test
    fun pinchHotPath_attachedController_doesNotRebindDuringGesture() {
        val host = DualStripHost()
        // 避免 width=0 的 onDraw 把 viewportWidthPx 夹成 0，进而密度无法变化。
        host.layoutStrips(800, 120)
        val controller = TimelineController(host = host, enabled = true)
        controller.attachStripListeners()
        controller.onDurationOrViewport(120.0, 800f)
        // uiCoalescer 走 postOnAnimation，Robolectric idle 未必刷帧；此处同步绑模型以测热路径。
        host.mini.bindModel(controller.model)
        host.detail.bindModel(controller.model)
        val rebindBaseline = controller.uiRebindCountForTest
        val miniModelBefore = host.mini.model
        val densityBefore = requireNotNull(host.detail.model).densityPxPerSec

        host.detail.listener?.onDensityGestureStart()
        host.detail.simulatePinchVelocityForTest(600f, 0L)

        assertEquals(rebindBaseline, controller.uiRebindCountForTest)
        assertEquals(miniModelBefore, host.mini.model)
        assertNotEquals(densityBefore, requireNotNull(host.detail.model).densityPxPerSec)

        host.detail.listener?.onDensityGestureEnd()
    }

    private fun twoFingerEvent(
        downTime: Long,
        eventTime: Long,
        action: Int,
        x0: Float,
        y0: Float,
        x1: Float = x0,
        y1: Float = y0,
    ): MotionEvent {
        val props = arrayOf(
            MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_FINGER },
            MotionEvent.PointerProperties().apply { id = 1; toolType = MotionEvent.TOOL_TYPE_FINGER },
        )
        val coords = arrayOf(
            MotionEvent.PointerCoords().apply { x = x0; y = y0; pressure = 1f; size = 1f },
            MotionEvent.PointerCoords().apply { x = x1; y = y1; pressure = 1f; size = 1f },
        )
        val pointerCount = if (
            action == MotionEvent.ACTION_DOWN ||
            (action and MotionEvent.ACTION_MASK) == MotionEvent.ACTION_UP
        ) {
            1
        } else {
            2
        }
        return MotionEvent.obtain(
            downTime,
            eventTime,
            action,
            pointerCount,
            props,
            coords,
            0,
            0,
            1f,
            1f,
            0,
            0,
            0,
            0,
        )
    }

    private fun singleFingerEvent(
        downTime: Long,
        eventTime: Long,
        action: Int,
        x: Float,
    ): MotionEvent {
        val props = arrayOf(
            MotionEvent.PointerProperties().apply {
                id = 0
                toolType = MotionEvent.TOOL_TYPE_FINGER
            },
        )
        val coords = arrayOf(
            MotionEvent.PointerCoords().apply {
                this.x = x
                y = 60f
                pressure = 1f
                size = 1f
            },
        )
        return MotionEvent.obtain(
            downTime,
            eventTime,
            action,
            1,
            props,
            coords,
            0,
            0,
            1f,
            1f,
            0,
            0,
            0,
            0,
        )
    }

    private class DualStripHost : TimelineController.Host {
        private var pausedState = false
        private val lock = TimelineGestureLock()
        val mini = TimelineStripView(RuntimeEnvironment.getApplication())
        val detail = TimelineStripView(RuntimeEnvironment.getApplication())

        fun layoutStrips(width: Int, height: Int) {
            val w = View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY)
            val h = View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
            mini.measure(w, h)
            detail.measure(w, h)
            mini.layout(0, 0, width, height)
            detail.layout(0, 0, width, height)
        }

        override fun context() = RuntimeEnvironment.getApplication()
        override fun isPaused() = pausedState
        override fun setPaused(p: Boolean) {
            pausedState = p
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
        override fun setDetailHud(text: String) {}
    }
}
