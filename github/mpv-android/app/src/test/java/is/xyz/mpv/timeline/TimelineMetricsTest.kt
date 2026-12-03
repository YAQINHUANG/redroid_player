package `is`.xyz.mpv.timeline

import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.fail
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TimelineMetricsTest {

    @Test
    fun admittedFrame_afterSeal_recordsIntoOldWindow_untilStopDrains() {
        verifyAdmittedFrameLifecycle(reset = false)
    }

    @Test
    fun admittedFrame_resetDrainsBeforeDiscardingOldWindow() {
        verifyAdmittedFrameLifecycle(reset = true)
    }

    private fun verifyAdmittedFrameLifecycle(reset: Boolean) {
        val enteredClock = CountDownLatch(1)
        val releaseClock = CountDownLatch(1)
        val heldThread = AtomicReference<Thread?>()
        val blockOnce = AtomicBoolean(true)
        val metrics = TimelineMetrics(nowNanos = {
            // 仅锁住指定线程的第一次时钟；probe 和 endFrame 均使用非哨兵值。
            if (Thread.currentThread() == heldThread.get() && blockOnce.compareAndSet(true, false)) {
                enteredClock.countDown()
                assertTrue(releaseClock.await(10, TimeUnit.SECONDS))
            }
            1L
        })
        val oldContext = TimelineRunContext.from("t01-old-$reset")
        assertTrue(metrics.start(oldContext))
        val executor = Executors.newFixedThreadPool(3)
        val held = executor.submit {
            heldThread.set(Thread.currentThread())
            val start = metrics.beginFrame()
            assertTrue(start != TimelineMetrics.NO_FRAME_START)
            try {
                metrics.recordModeDrift()
                metrics.recordOperation(TimelineOperationOrigin.PLAYER)
            } finally {
                metrics.endFrame(TimelineActualRenderer.CANVAS_A, start)
            }
        }
        var transition: java.util.concurrent.Future<*>? = null
        var probe: java.util.concurrent.Future<Long>? = null
        var probeFrames = 0L
        try {
            assertTrue(enteredClock.await(10, TimeUnit.SECONDS))
            transition = executor.submit {
                if (reset) metrics.reset() else assertTrue(metrics.stop())
            }
            probe = executor.submit<Long> {
                val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
                var successful = 0L
                while (System.nanoTime() < deadline && !Thread.currentThread().isInterrupted) {
                    val start = metrics.beginFrame()
                    if (start == TimelineMetrics.NO_FRAME_START) return@submit successful
                    try {
                        successful++
                    } finally {
                        metrics.endFrame(TimelineActualRenderer.CANVAS_A, start)
                    }
                    Thread.yield()
                }
                throw AssertionError("probe 必须实际观察到封窗后的拒绝准入")
            }
            probeFrames = probe.get(10, TimeUnit.SECONDS)
            // 已由独立且无 frame 绑定的 probe 证实封窗，无需依赖睡眠推断。
            assertFalse("旧帧未退出前不得结束 drain", transition.isDone)
            releaseClock.countDown()
            held.get(10, TimeUnit.SECONDS)
            transition.get(10, TimeUnit.SECONDS)
        } finally {
            releaseClock.countDown()
            executor.shutdown()
            try {
                held.get(10, TimeUnit.SECONDS)
                transition?.get(10, TimeUnit.SECONDS)
                probe?.get(10, TimeUnit.SECONDS)
            } finally {
                if (!executor.awaitTermination(10, TimeUnit.SECONDS)) {
                    executor.shutdownNow()
                    assertTrue(executor.awaitTermination(10, TimeUnit.SECONDS))
                }
            }
        }
        if (!reset) {
            val old = metrics.snapshot(validIdentity(oldContext), fullReconciliation(oldContext))
            assertEquals(probeFrames + 1L, old.frameCount)
            assertEquals(old.frameCount, old.frameDurationHistogram.sum())
            assertEquals(old.frameCount, old.actualRendererCounts.values.sum())
            assertEquals(old.frameCount, old.actualRendererCounts[TimelineActualRenderer.CANVAS_A])
            assertEquals(1L, old.modeDriftCount)
            assertEquals(1L, old.metricValues[TimelineMetricRegistry.MODE_DRIFT]?.value)
            assertEquals(1L, old.operationCounts[TimelineOperationOrigin.PLAYER])
            assertEquals(0L, old.unknownOriginCount)
            assertFalse(old.localContractComplete)
            metrics.recordModeDrift()
            metrics.recordOperation(TimelineOperationOrigin.PLAYER)
            assertEquals(1L, metrics.snapshot().modeDriftCount)
            assertEquals(1L, metrics.snapshot().operationCounts[TimelineOperationOrigin.PLAYER])
        } else {
            val cleared = metrics.snapshot()
            assertEquals(0L, cleared.frameCount)
            assertEquals(0L, cleared.modeDriftCount)
            assertEquals(0L, cleared.operationCounts[TimelineOperationOrigin.PLAYER])
        }
        val freshContext = TimelineRunContext.from("t01-fresh-$reset")
        assertTrue(metrics.start(freshContext))
        val freshStart = metrics.beginFrame()
        assertTrue(freshStart != TimelineMetrics.NO_FRAME_START)
        try {
            metrics.recordOperation(TimelineOperationOrigin.TIMELINE_RENDER)
        } finally {
            metrics.endFrame(TimelineActualRenderer.CANVAS_A, freshStart)
        }
        assertTrue(metrics.stop())
        val fresh = metrics.snapshot(validIdentity(freshContext), fullReconciliation(freshContext))
        assertEquals(1L, fresh.frameCount)
        assertEquals(0L, fresh.modeDriftCount)
        assertEquals(0L, fresh.operationCounts[TimelineOperationOrigin.PLAYER])
        assertEquals(1L, fresh.operationCounts[TimelineOperationOrigin.TIMELINE_RENDER])
        assertTrue(fresh.localContractComplete)
        assertFalse(fresh.formalEvidenceComplete)
    }

    @Test
    fun startStopSnapshot_recordsFrameAndStructuredAvailability() {
        var now = 0L
        val metrics = TimelineMetrics(nowNanos = { now }, frameBudgetNanos = 10L)

        assertTrue(metrics.start())
        val start = metrics.beginFrame()
        now = 15L
        metrics.endFrame(TimelineActualRenderer.CANVAS_A, start)
        assertTrue(metrics.stop())

        val snapshot = metrics.snapshot()
        assertEquals(1L, snapshot.frameCount)
        assertEquals(15L, snapshot.totalFrameDurationNanos)
        assertEquals(1L, snapshot.deadlineMissCount)
        assertEquals(1L, snapshot.actualRendererCounts[TimelineActualRenderer.CANVAS_A])
        assertFalse(snapshot.complete)
        assertTrue(snapshot.metricValues.values.any { !it.available && it.value == null })
    }

    @Test
    fun reset_clearsWindowAndStopsAcceptingSamples() {
        val metrics = TimelineMetrics(nowNanos = { 1L })
        assertTrue(metrics.start())
        metrics.recordOperation(TimelineOperationOrigin.PLAYER)
        metrics.reset()
        metrics.recordOperation(TimelineOperationOrigin.PLAYER)

        val snapshot = metrics.snapshot()
        assertEquals(0L, snapshot.frameCount)
        assertEquals(0L, snapshot.operationCounts[TimelineOperationOrigin.PLAYER])
        assertFalse(snapshot.started)
        assertFalse(snapshot.stopped)
    }

    @Test
    fun lifecycleTransitions_areStableAndIdempotent() {
        val metrics = TimelineMetrics(nowNanos = { 1L })

        assertTrue(metrics.start())
        assertFalse(metrics.start())
        assertTrue(metrics.stop())
        assertFalse(metrics.stop())
        assertTrue(metrics.start())

        val restarted = metrics.snapshot()
        assertTrue(restarted.running)
        assertTrue(restarted.started)
        assertFalse(restarted.stopped)

        assertTrue(metrics.stop())
        metrics.reset()
        val reset = metrics.snapshot()
        assertFalse(reset.running)
        assertFalse(reset.started)
        assertFalse(reset.stopped)
    }

    @Test
    fun concurrentOperationCounters_areNotLost() {
        val metrics = TimelineMetrics()
        assertTrue(metrics.start())
        val executor = Executors.newFixedThreadPool(4)
        repeat(4) {
            executor.submit {
                repeat(500) { metrics.recordOperation(TimelineOperationOrigin.TIMELINE_RENDER) }
            }
        }
        executor.shutdown()
        assertTrue(executor.awaitTermination(10, TimeUnit.SECONDS))
        assertTrue(metrics.stop())

        assertEquals(2_000L, metrics.snapshot().operationCounts[TimelineOperationOrigin.TIMELINE_RENDER])
    }

    @Test
    fun unknownOrigin_makesSnapshotIncomplete() {
        val identity = validIdentity()
        val metrics = TimelineMetrics(nowNanos = { 1L })
        metrics.start(identity.runContextIdentity)
        metrics.recordOperation(TimelineOperationOrigin.UNKNOWN)
        metrics.stop()

        val snapshot = metrics.snapshot(identity)
        assertEquals(1L, snapshot.unknownOriginCount)
        assertFalse(snapshot.complete)
    }

    @Test
    fun missingIdentity_isNotComplete_andUnavailableMetricHasNullValue() {
        val metrics = TimelineMetrics(nowNanos = { 1L })
        metrics.start()
        metrics.stop()

        val snapshot = metrics.snapshot()
        assertFalse(snapshot.complete)
        assertNull(snapshot.identity)
        assertTrue(snapshot.metricValues.values.any { !it.available && it.value == null })
    }

    @Test
    fun mismatchedGitHeads_cannotCompleteIdentity() {
        assertFalse(validIdentity().copy(apkBuildGitHead = "git-b").bindingComplete)
    }

    @Test
    fun emptyRunContext_isRejected() {
        try {
            TimelineRunContext.from(" ")
            fail("blank run context must be rejected")
        } catch (_: IllegalArgumentException) {
        }
    }

    @Test
    fun zeroFrameWindow_isNotLocallyComplete() {
        val metrics = TimelineMetrics()
        val context = TimelineRunContext.from("run-a")
        assertTrue(metrics.start(context))
        assertTrue(metrics.stop())

        val snapshot = metrics.snapshot(validIdentity(context), fullReconciliation(context))

        assertFalse(snapshot.localContractComplete)
        assertFalse(snapshot.complete)
    }

    @Test
    fun completeRegistry_isStructuralOnly_andCannotBecomeFormalPass() {
        var now = 0L
        val metrics = TimelineMetrics(nowNanos = { now })
        val context = TimelineRunContext.from("run-a")
        assertTrue(metrics.start(context))
        val start = metrics.beginFrame()
        now = 1L
        metrics.endFrame(TimelineActualRenderer.CANVAS_A, start)
        assertTrue(metrics.stop())

        val snapshot = metrics.snapshot(validIdentity(context), fullReconciliation(context))

        assertTrue(snapshot.requiredCasesStructurallyComplete)
        assertTrue(snapshot.localContractComplete)
        assertFalse(snapshot.formalEvidenceComplete)
        assertFalse(snapshot.complete)
    }

    @Test
    fun reconciliationFromDifferentWindow_cannotCompleteRequiredCases() {
        val metrics = TimelineMetrics()
        val activeContext = TimelineRunContext.from("run-a")
        val staleContext = TimelineRunContext.from("run-b")
        assertTrue(metrics.start(activeContext))
        assertTrue(metrics.stop())

        val snapshot = metrics.snapshot(validIdentity(activeContext), fullReconciliation(staleContext))

        assertFalse(snapshot.requiredCasesStructurallyComplete)
    }

    @Test
    fun stop_waitsForAdmittedWriter_beforeReturning() {
        val metrics = TimelineMetrics()
        assertTrue(metrics.start())
        val admitted = CountDownLatch(1)
        val release = CountDownLatch(1)
        val stopReturned = CountDownLatch(1)
        val executor = Executors.newFixedThreadPool(2)
        try {
            executor.submit {
                metrics.withAdmittedWriterForTest {
                    admitted.countDown()
                    release.await(10, TimeUnit.SECONDS)
                    metrics.recordOperation(TimelineOperationOrigin.PLAYER)
                }
            }
            assertTrue(admitted.await(10, TimeUnit.SECONDS))
            executor.submit {
                assertTrue(metrics.stop())
                stopReturned.countDown()
            }
            assertFalse(stopReturned.await(100, TimeUnit.MILLISECONDS))
            release.countDown()
            assertTrue(stopReturned.await(10, TimeUnit.SECONDS))
            assertEquals(1L, metrics.snapshot().operationCounts[TimelineOperationOrigin.PLAYER])
        } finally {
            release.countDown()
            executor.shutdownNow()
        }
    }

    @Test
    fun reset_waitsForAdmittedWriter_andDiscardsOldWindow() {
        val metrics = TimelineMetrics()
        assertTrue(metrics.start())
        val admitted = CountDownLatch(1)
        val release = CountDownLatch(1)
        val resetReturned = CountDownLatch(1)
        val executor = Executors.newFixedThreadPool(2)
        try {
            executor.submit {
                metrics.withAdmittedWriterForTest {
                    admitted.countDown()
                    release.await(10, TimeUnit.SECONDS)
                    metrics.recordOperation(TimelineOperationOrigin.TIMELINE_RENDER)
                }
            }
            assertTrue(admitted.await(10, TimeUnit.SECONDS))
            executor.submit {
                metrics.reset()
                resetReturned.countDown()
            }
            assertFalse(resetReturned.await(100, TimeUnit.MILLISECONDS))
            release.countDown()
            assertTrue(resetReturned.await(10, TimeUnit.SECONDS))
            assertEquals(0L, metrics.snapshot().operationCounts[TimelineOperationOrigin.TIMELINE_RENDER])
        } finally {
            release.countDown()
            executor.shutdownNow()
        }
    }

    @Test
    fun samples_afterStop_areRejected_andRestartStartsEmptyWindow() {
        val metrics = TimelineMetrics()
        assertTrue(metrics.start())
        metrics.recordOperation(TimelineOperationOrigin.PLAYER)
        assertTrue(metrics.stop())
        metrics.recordOperation(TimelineOperationOrigin.PLAYER)
        assertTrue(metrics.start())
        assertEquals(0L, metrics.snapshot().operationCounts[TimelineOperationOrigin.PLAYER])
    }

    private fun validIdentity(
        context: TimelineRunContext = TimelineRunContext.from("run-a"),
    ) = TimelineRunIdentity(
        runContextIdentity = context,
        expectedRepository = "YAQINHUANG/redroid_player",
        observedRepository = "YAQINHUANG/redroid_player",
        expectedBranch = "codex/tl-perf-01-stage1-20260903",
        observedBranch = "codex/tl-perf-01-stage1-20260903",
        expectedCompareBaseGitHead = "base",
        observedCompareBaseGitHead = "base",
        expectedScopeX = "scope-x",
        observedScopeX = "scope-x",
        expectedFreezeReference = "freeze",
        observedFreezeReference = "freeze",
        expectedReviewGitHead = "git-a",
        evidenceAuditGitHead = "git-a",
        apkBuildGitHead = "git-a",
        expectedSourceTreeIdentity = "tree-a",
        apkSourceTreeIdentity = "tree-a",
        apkRole = TimelineApkRole.TIMELINE_QA_SEAM,
        deviceIdHash = "device-a",
        sampleIdHash = "sample-a",
    )

    private fun fullReconciliation(context: TimelineRunContext) =
        TimelineMetricRegistry.reconcile(
            TimelineMetricRegistry.expectedRequiredTestIds().map {
                TimelineRegistryResult(it, context, TimelineCaseVerdict.PASS)
            },
            context,
        )
}
