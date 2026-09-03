package `is`.xyz.mpv.timeline

import java.util.EnumMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicLongArray

class TimelineMetrics(
    private val nowNanos: () -> Long = System::nanoTime,
    private val frameBudgetNanos: Long = 16_666_667L,
) {
    private val running = AtomicBoolean(false)
    private val started = AtomicBoolean(false)
    private val stopped = AtomicBoolean(false)
    private val frameCount = AtomicLong()
    private val totalFrameDurationNanos = AtomicLong()
    private val deadlineMissCount = AtomicLong()
    private val modeDriftCount = AtomicLong()
    private val frameDurationHistogram = AtomicLongArray(HISTOGRAM_BUCKET_COUNT)
    private val operationCounts = AtomicLongArray(TimelineOperationOrigin.values().size)
    private val actualRendererCounts = AtomicLongArray(TimelineActualRenderer.values().size)

    /** 生命周期入口按调用顺序串行化；逐事件计数保持无锁，避免污染采样热路径。 */
    @Synchronized
    fun start(): Boolean {
        if (!running.compareAndSet(false, true)) return false
        started.set(true)
        stopped.set(false)
        return true
    }

    @Synchronized
    fun stop(): Boolean {
        if (!running.compareAndSet(true, false)) return false
        stopped.set(true)
        return true
    }

    @Synchronized
    fun reset() {
        running.set(false)
        started.set(false)
        stopped.set(false)
        frameCount.set(0L)
        totalFrameDurationNanos.set(0L)
        deadlineMissCount.set(0L)
        modeDriftCount.set(0L)
        for (i in 0 until frameDurationHistogram.length()) frameDurationHistogram.set(i, 0L)
        for (i in 0 until operationCounts.length()) operationCounts.set(i, 0L)
        for (i in 0 until actualRendererCounts.length()) actualRendererCounts.set(i, 0L)
    }

    fun recordOperation(origin: TimelineOperationOrigin) {
        if (!running.get()) return
        operationCounts.incrementAndGet(origin.ordinal)
    }

    fun recordModeDrift() {
        if (!running.get()) return
        modeDriftCount.incrementAndGet()
    }

    fun beginFrame(): Long = if (running.get()) nowNanos() else NO_FRAME_START

    fun endFrame(actualRenderer: TimelineActualRenderer, startNanos: Long) {
        if (startNanos == NO_FRAME_START || !running.get()) return
        val duration = (nowNanos() - startNanos).coerceAtLeast(0L)
        frameCount.incrementAndGet()
        totalFrameDurationNanos.addAndGet(duration)
        if (duration > frameBudgetNanos) deadlineMissCount.incrementAndGet()
        frameDurationHistogram.incrementAndGet(histogramBucket(duration))
        actualRendererCounts.incrementAndGet(actualRenderer.ordinal)
    }

    @Synchronized
    fun snapshot(
        identity: TimelineRunIdentity? = null,
        requiredSetComplete: Boolean = false,
    ): TimelineMetricSnapshot {
        val operationSnapshot = EnumMap<TimelineOperationOrigin, Long>(TimelineOperationOrigin::class.java)
        TimelineOperationOrigin.values().forEach { operationSnapshot[it] = operationCounts.get(it.ordinal) }
        val rendererSnapshot = EnumMap<TimelineActualRenderer, Long>(TimelineActualRenderer::class.java)
        TimelineActualRenderer.values().forEach { rendererSnapshot[it] = actualRendererCounts.get(it.ordinal) }
        val metricValues = TimelineMetricRegistry.definitions.associate { definition ->
            definition.id to TimelineMetricValue(
                applicable = definition.applicable,
                requiredForCase = definition.requiredForCase,
                available = definition.available,
                source = definition.source,
                confidence = definition.confidence,
                unavailableReason = definition.unavailableReason,
                value = when (definition.id) {
                    TimelineMetricRegistry.FRAME_COUNT -> frameCount.get()
                    TimelineMetricRegistry.FRAME_DURATION -> totalFrameDurationNanos.get()
                    TimelineMetricRegistry.DEADLINE_MISS -> deadlineMissCount.get()
                    TimelineMetricRegistry.OPERATION_ORIGIN -> sum(operationCounts)
                    TimelineMetricRegistry.ACTUAL_RENDERER -> sum(actualRendererCounts)
                    TimelineMetricRegistry.MODE_DRIFT -> modeDriftCount.get()
                    else -> null
                }.takeIf { definition.available },
            )
        }
        val unknownOriginCount = operationCounts.get(TimelineOperationOrigin.UNKNOWN.ordinal)
        val modeDrift = modeDriftCount.get()
        val windowStarted = started.get()
        val windowStopped = stopped.get()
        val complete = windowStarted && windowStopped && !running.get() &&
            identity?.isComplete == true && requiredSetComplete &&
            unknownOriginCount == 0L && modeDrift == 0L
        return TimelineMetricSnapshot(
            running = running.get(),
            started = windowStarted,
            stopped = windowStopped,
            frameCount = frameCount.get(),
            totalFrameDurationNanos = totalFrameDurationNanos.get(),
            frameDurationHistogram = (0 until frameDurationHistogram.length()).map {
                frameDurationHistogram.get(it)
            },
            deadlineMissCount = deadlineMissCount.get(),
            operationCounts = operationSnapshot,
            actualRendererCounts = rendererSnapshot,
            unknownOriginCount = unknownOriginCount,
            modeDriftCount = modeDrift,
            metricValues = metricValues,
            identity = identity,
            requiredSetComplete = requiredSetComplete,
            complete = complete,
        )
    }

    private fun histogramBucket(durationNanos: Long): Int = when {
        durationNanos < 1_000_000L -> 0
        durationNanos < 4_000_000L -> 1
        durationNanos < 8_000_000L -> 2
        durationNanos < frameBudgetNanos -> 3
        durationNanos < 33_333_334L -> 4
        else -> 5
    }

    private fun sum(values: AtomicLongArray): Long {
        var total = 0L
        for (i in 0 until values.length()) total += values.get(i)
        return total
    }

    companion object {
        private const val HISTOGRAM_BUCKET_COUNT = 6
        private const val NO_FRAME_START = Long.MIN_VALUE
    }
}
