package `is`.xyz.mpv.timeline

import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TimelineMetricsTest {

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
        val identity = TimelineRunIdentity(
            evidenceAuditGitHead = "git-a",
            apkBuildGitHead = "git-a",
            apkSourceTreeIdentity = "tree-a",
            apkRole = "TIMELINE_QA_SEAM",
            currentHeadApkBindingStatus = "PASS",
            deviceIdHash = "device-a",
            sampleIdHash = "sample-a",
        )
        val metrics = TimelineMetrics(nowNanos = { 1L })
        metrics.start()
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
}
