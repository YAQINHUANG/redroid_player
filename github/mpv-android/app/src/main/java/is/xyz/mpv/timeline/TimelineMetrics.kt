package `is`.xyz.mpv.timeline

import java.util.EnumMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicLongArray

class TimelineMetrics(
    private val nowNanos: () -> Long = System::nanoTime,
    private val frameBudgetNanos: Long = 16_666_667L,
) {
    private class WindowState(
        val generation: Long,
        val runContextIdentity: TimelineRunContext?,
    ) {
        val accepting = AtomicBoolean(true)
        val activeWriters = AtomicInteger()
        private val drainMonitor = Any()
        val frameCount = AtomicLong()
        val totalFrameDurationNanos = AtomicLong()
        val deadlineMissCount = AtomicLong()
        val modeDriftCount = AtomicLong()
        val frameDurationHistogram = AtomicLongArray(HISTOGRAM_BUCKET_COUNT)
        val operationCounts = AtomicLongArray(TimelineOperationOrigin.values().size)
        val actualRendererCounts = AtomicLongArray(TimelineActualRenderer.values().size)

        fun tryEnter(): Boolean {
            activeWriters.incrementAndGet()
            if (accepting.get()) return true
            exit()
            return false
        }

        fun exit() {
            if (activeWriters.decrementAndGet() != 0) return
            synchronized(drainMonitor) {
                @Suppress("PLATFORM_CLASS_MAPPED_TO_KOTLIN")
                (drainMonitor as java.lang.Object).notifyAll()
            }
        }

        fun awaitDrained() {
            var interrupted = false
            synchronized(drainMonitor) {
                while (activeWriters.get() != 0) {
                    try {
                        @Suppress("PLATFORM_CLASS_MAPPED_TO_KOTLIN")
                        (drainMonitor as java.lang.Object).wait()
                    } catch (_: InterruptedException) {
                        interrupted = true
                    }
                }
            }
            if (interrupted) Thread.currentThread().interrupt()
        }
    }

    @Volatile
    private var currentWindow: WindowState? = null
    private var nextGeneration = 0L
    private var started = false
    private var stopped = false
    private val frameWriterWindow = ThreadLocal<WindowState?>()
    private val admittedWriterWindow = ThreadLocal<WindowState?>()

    /** 生命周期入口按调用顺序串行化；每次启动都创建全新的测量窗口。 */
    @Synchronized
    fun start(runContextIdentity: TimelineRunContext? = null): Boolean {
        if (currentWindow?.accepting?.get() == true) return false
        currentWindow?.awaitDrained()
        val newWindow = WindowState(++nextGeneration, runContextIdentity)
        started = true
        stopped = false
        currentWindow = newWindow
        return true
    }

    @Synchronized
    fun stop(): Boolean {
        val window = currentWindow ?: return false
        if (!window.accepting.compareAndSet(true, false)) return false
        window.awaitDrained()
        stopped = true
        return true
    }

    @Synchronized
    fun reset() {
        currentWindow?.let { window ->
            window.accepting.set(false)
            window.awaitDrained()
        }
        currentWindow = null
        started = false
        stopped = false
    }

    fun recordOperation(origin: TimelineOperationOrigin) {
        val boundWindow = boundWriterWindow()
        if (boundWindow != null) {
            boundWindow.operationCounts.incrementAndGet(origin.ordinal)
            return
        }
        val window = currentWindow ?: return
        if (!window.tryEnter()) return
        try {
            window.operationCounts.incrementAndGet(origin.ordinal)
        } finally {
            window.exit()
        }
    }

    fun recordModeDrift() {
        val boundWindow = boundWriterWindow()
        if (boundWindow != null) {
            boundWindow.modeDriftCount.incrementAndGet()
            return
        }
        val window = currentWindow ?: return
        if (!window.tryEnter()) return
        try {
            window.modeDriftCount.incrementAndGet()
        } finally {
            window.exit()
        }
    }

    fun beginFrame(): Long {
        if (frameWriterWindow.get() != null) return NO_FRAME_START
        val window = currentWindow ?: return NO_FRAME_START
        if (!window.tryEnter()) return NO_FRAME_START
        frameWriterWindow.set(window)
        return try {
            nowNanos().also { startNanos ->
                if (startNanos == NO_FRAME_START) {
                    frameWriterWindow.remove()
                    window.exit()
                }
            }
        } catch (error: Throwable) {
            frameWriterWindow.remove()
            window.exit()
            throw error
        }
    }

    fun endFrame(actualRenderer: TimelineActualRenderer, startNanos: Long) {
        if (startNanos == NO_FRAME_START) return
        val window = frameWriterWindow.get() ?: return
        frameWriterWindow.remove()
        try {
            val duration = (nowNanos() - startNanos).coerceAtLeast(0L)
            window.frameCount.incrementAndGet()
            window.totalFrameDurationNanos.addAndGet(duration)
            if (duration > frameBudgetNanos) window.deadlineMissCount.incrementAndGet()
            window.frameDurationHistogram.incrementAndGet(histogramBucket(duration))
            window.actualRendererCounts.incrementAndGet(actualRenderer.ordinal)
        } finally {
            window.exit()
        }
    }

    /** 为确定性生命周期测试保持一个已经准入的 writer，不改变生产事件入口。 */
    internal fun withAdmittedWriterForTest(block: () -> Unit) {
        val existingWindow = boundWriterWindow()
        if (existingWindow != null) {
            block()
            return
        }
        val window = currentWindow ?: return
        if (!window.tryEnter()) return
        admittedWriterWindow.set(window)
        try {
            block()
        } finally {
            admittedWriterWindow.remove()
            window.exit()
        }
    }

    @Synchronized
    fun snapshot(
        identity: TimelineRunIdentity? = null,
        reconciliation: TimelineRegistryReconciliation? = null,
    ): TimelineMetricSnapshot {
        val window = currentWindow
        val operationSnapshot = EnumMap<TimelineOperationOrigin, Long>(TimelineOperationOrigin::class.java)
        TimelineOperationOrigin.values().forEach { origin ->
            operationSnapshot[origin] = window?.operationCounts?.get(origin.ordinal) ?: 0L
        }
        val rendererSnapshot = EnumMap<TimelineActualRenderer, Long>(TimelineActualRenderer::class.java)
        TimelineActualRenderer.values().forEach { renderer ->
            rendererSnapshot[renderer] = window?.actualRendererCounts?.get(renderer.ordinal) ?: 0L
        }
        val metricValues = TimelineMetricRegistry.definitions.associate { definition ->
            definition.id to TimelineMetricValue(
                applicable = definition.applicable,
                requiredForCase = definition.requiredForCase,
                available = definition.available,
                source = definition.source,
                confidence = definition.confidence,
                unavailableReason = definition.unavailableReason,
                value = when (definition.id) {
                    TimelineMetricRegistry.FRAME_COUNT -> window?.frameCount?.get() ?: 0L
                    TimelineMetricRegistry.FRAME_DURATION -> window?.totalFrameDurationNanos?.get() ?: 0L
                    TimelineMetricRegistry.DEADLINE_MISS -> window?.deadlineMissCount?.get() ?: 0L
                    TimelineMetricRegistry.OPERATION_ORIGIN -> sum(operationSnapshot)
                    TimelineMetricRegistry.ACTUAL_RENDERER -> sum(rendererSnapshot)
                    TimelineMetricRegistry.MODE_DRIFT -> window?.modeDriftCount?.get() ?: 0L
                    else -> null
                }.takeIf { definition.available },
            )
        }
        val unknownOriginCount = window?.operationCounts?.get(TimelineOperationOrigin.UNKNOWN.ordinal) ?: 0L
        val modeDrift = window?.modeDriftCount?.get() ?: 0L
        val windowRunning = window?.accepting?.get() == true
        val windowStarted = started
        val windowStopped = stopped
        val histogram = (0 until HISTOGRAM_BUCKET_COUNT).map { bucket ->
            window?.frameDurationHistogram?.get(bucket) ?: 0L
        }
        val frameCount = window?.frameCount?.get() ?: 0L
        val rendererTotal = sum(rendererSnapshot)
        val requiredCasesStructurallyComplete = reconciliation?.complete == true &&
            window?.runContextIdentity != null &&
            reconciliation.runContextIdentity == window.runContextIdentity
        val localContractComplete = windowStarted && windowStopped && !windowRunning &&
            frameCount > 0L && histogram.sum() == frameCount && rendererTotal == frameCount &&
            window?.totalFrameDurationNanos?.get()?.let { it >= 0L } == true &&
            window?.deadlineMissCount?.get()?.let { it in 0L..frameCount } == true &&
            requiredMetricValuesAreConsistent(metricValues) &&
            unknownOriginCount == 0L && modeDrift == 0L
        val identityBindingComplete = identity?.bindingComplete == true &&
            identity.runContextIdentity == window?.runContextIdentity
        return TimelineMetricSnapshot.create(
            running = windowRunning,
            started = windowStarted,
            stopped = windowStopped,
            frameCount = frameCount,
            totalFrameDurationNanos = window?.totalFrameDurationNanos?.get() ?: 0L,
            frameDurationHistogram = histogram,
            deadlineMissCount = window?.deadlineMissCount?.get() ?: 0L,
            operationCounts = operationSnapshot.toMap(),
            actualRendererCounts = rendererSnapshot.toMap(),
            unknownOriginCount = unknownOriginCount,
            modeDriftCount = modeDrift,
            metricValues = metricValues,
            identity = identity,
            requiredCasesStructurallyComplete = requiredCasesStructurallyComplete,
            localContractComplete = localContractComplete,
            identityBindingComplete = identityBindingComplete,
        )
    }

    private fun boundWriterWindow(): WindowState? = frameWriterWindow.get() ?: admittedWriterWindow.get()

    private fun requiredMetricValuesAreConsistent(values: Map<String, TimelineMetricValue>): Boolean =
        TimelineMetricRegistry.definitions.all { definition ->
            val value = values[definition.id] ?: return@all false
            value.applicable == definition.applicable &&
                value.requiredForCase == definition.requiredForCase &&
                value.available == definition.available &&
                value.available == (value.value != null)
        }

    private fun histogramBucket(durationNanos: Long): Int = when {
        durationNanos < 1_000_000L -> 0
        durationNanos < 4_000_000L -> 1
        durationNanos < 8_000_000L -> 2
        durationNanos < frameBudgetNanos -> 3
        durationNanos < 33_333_334L -> 4
        else -> 5
    }

    private fun sum(values: Map<*, Long>): Long {
        var total = 0L
        values.values.forEach { total += it }
        return total
    }

    companion object {
        private const val HISTOGRAM_BUCKET_COUNT = 6
        internal const val NO_FRAME_START = Long.MIN_VALUE
    }
}
