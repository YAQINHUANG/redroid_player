package `is`.xyz.mpv.timeline

enum class TimelineCaseVerdict {
    PASS,
    FAIL,
    INVALID,
    NOT_RUN,
    NOT_IMPLEMENTED,
    INCONCLUSIVE,
    BLOCKED,
}

@JvmInline
value class TimelineRunContext private constructor(val value: String) {
    companion object {
        private val validPattern = Regex("[A-Za-z0-9][A-Za-z0-9._-]{2,63}")

        fun from(value: String): TimelineRunContext {
            require(validPattern.matches(value)) { "invalid timeline run context" }
            return TimelineRunContext(value)
        }
    }
}

data class TimelineMetricDefinition(
    val id: String,
    val applicable: Boolean,
    val requiredForCase: Boolean,
    val available: Boolean,
    val source: String,
    val confidence: String,
    val unavailableReason: String? = null,
)

data class TimelineRegistryResult(
    val testId: String,
    val runContextIdentity: TimelineRunContext,
    val verdict: TimelineCaseVerdict,
)

class TimelineRegistryReconciliation private constructor(
    val missingIds: List<String>,
    val duplicateIds: List<String>,
    val unknownIds: List<String>,
    val staleRunContextIds: List<String>,
    val nonPassIds: List<String>,
    val runContextIdentity: TimelineRunContext,
) {
    val complete: Boolean
        get() = missingIds.isEmpty() && duplicateIds.isEmpty() && unknownIds.isEmpty() &&
            staleRunContextIds.isEmpty() && nonPassIds.isEmpty()

    internal companion object {
        fun create(
            missingIds: List<String>,
            duplicateIds: List<String>,
            unknownIds: List<String>,
            staleRunContextIds: List<String>,
            nonPassIds: List<String>,
            runContextIdentity: TimelineRunContext,
        ) = TimelineRegistryReconciliation(
            missingIds = missingIds,
            duplicateIds = duplicateIds,
            unknownIds = unknownIds,
            staleRunContextIds = staleRunContextIds,
            nonPassIds = nonPassIds,
            runContextIdentity = runContextIdentity,
        )
    }
}

object TimelineMetricRegistry {
    const val SCHEMA_VERSION = "TL-PERF-01-METRICS-V1"
    const val FRAME_COUNT = "frame.count"
    const val FRAME_DURATION = "frame.duration.nanos"
    const val DEADLINE_MISS = "frame.deadline_miss"
    const val OPERATION_ORIGIN = "operation.origin"
    const val ACTUAL_RENDERER = "renderer.actual"
    const val MODE_DRIFT = "mode.drift"

    val definitions: List<TimelineMetricDefinition> = listOf(
        TimelineMetricDefinition(
            id = FRAME_COUNT,
            applicable = true,
            requiredForCase = true,
            available = true,
            source = "TimelineMetrics",
            confidence = "JVM",
        ),
        TimelineMetricDefinition(
            id = FRAME_DURATION,
            applicable = true,
            requiredForCase = true,
            available = true,
            source = "TimelineMetrics",
            confidence = "JVM",
        ),
        TimelineMetricDefinition(
            id = DEADLINE_MISS,
            applicable = true,
            requiredForCase = true,
            available = true,
            source = "TimelineMetrics",
            confidence = "JVM",
        ),
        TimelineMetricDefinition(
            id = OPERATION_ORIGIN,
            applicable = true,
            requiredForCase = true,
            available = true,
            source = "TimelineMetrics",
            confidence = "JVM",
        ),
        TimelineMetricDefinition(
            id = ACTUAL_RENDERER,
            applicable = true,
            requiredForCase = true,
            available = true,
            source = "TimelineStripView.onDraw",
            confidence = "JVM",
        ),
        TimelineMetricDefinition(
            id = MODE_DRIFT,
            applicable = true,
            requiredForCase = true,
            available = true,
            source = "TimelineMetrics",
            confidence = "JVM",
        ),
        TimelineMetricDefinition(
            id = "scene.build",
            applicable = false,
            requiredForCase = false,
            available = false,
            source = "TimelineSceneModel",
            confidence = "NOT_IMPLEMENTED",
            unavailableReason = "TL-PERF-05 尚未实现",
        ),
        TimelineMetricDefinition(
            id = "native.settled",
            applicable = false,
            requiredForCase = false,
            available = false,
            source = "NativeSettled",
            confidence = "NOT_IMPLEMENTED",
            unavailableReason = "TL-PERF-02 尚未实现",
        ),
        TimelineMetricDefinition(
            id = "jankstats.frame_timing",
            applicable = true,
            requiredForCase = false,
            available = false,
            source = "AndroidX Benchmark/JankStats",
            confidence = "UNRESOLVED",
            unavailableReason = "BENCHMARK_TOOLCHAIN_VERSION: UNRESOLVED",
        ),
    )

    fun expectedRequiredTestIds(): List<String> = buildList {
        for (i in 1..10) add("MODE-%02d".format(i))
        for (i in 1..11) add("MET-%02d".format(i))
    }.sorted()

    fun reconcile(
        results: List<TimelineRegistryResult>,
        runContextIdentity: TimelineRunContext,
    ): TimelineRegistryReconciliation {
        val expected = expectedRequiredTestIds().toSet()
        val current = results.filter { it.runContextIdentity == runContextIdentity }
        val currentCounts = current.groupingBy { it.testId }.eachCount()
        val missing = expected.filter { currentCounts[it] == null }.sorted()
        val duplicate = currentCounts.filterValues { it > 1 }.keys.sorted()
        val unknown = current.map { it.testId }.filter { it !in expected }.distinct().sorted()
        val staleContexts = results.map { it.runContextIdentity }
            .filter { it != runContextIdentity }
            .distinct()
            .map { it.value }
            .sorted()
        val nonPass = current.filter { it.verdict != TimelineCaseVerdict.PASS }
            .map { it.testId }
            .distinct()
            .sorted()
        return TimelineRegistryReconciliation.create(
            missingIds = missing,
            duplicateIds = duplicate,
            unknownIds = unknown,
            staleRunContextIds = staleContexts,
            nonPassIds = nonPass,
            runContextIdentity = runContextIdentity,
        )
    }
}
