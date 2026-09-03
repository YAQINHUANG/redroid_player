package `is`.xyz.mpv.timeline

data class TimelineRunIdentity(
    val evidenceAuditGitHead: String? = null,
    val apkBuildGitHead: String? = null,
    val apkSourceTreeIdentity: String? = null,
    val apkRole: String? = null,
    val currentHeadApkBindingStatus: String? = null,
    val deviceIdHash: String? = null,
    val sampleIdHash: String? = null,
) {
    val isComplete: Boolean
        get() = listOf(
            evidenceAuditGitHead,
            apkBuildGitHead,
            apkSourceTreeIdentity,
            apkRole,
            currentHeadApkBindingStatus,
            deviceIdHash,
            sampleIdHash,
        ).all { !it.isNullOrBlank() } && currentHeadApkBindingStatus == "PASS"
}

data class TimelineMetricValue(
    val applicable: Boolean,
    val requiredForCase: Boolean,
    val available: Boolean,
    val source: String,
    val confidence: String,
    val unavailableReason: String? = null,
    val value: Long? = null,
)

data class TimelineMetricSnapshot(
    val running: Boolean,
    val started: Boolean,
    val stopped: Boolean,
    val frameCount: Long,
    val totalFrameDurationNanos: Long,
    val frameDurationHistogram: List<Long>,
    val deadlineMissCount: Long,
    val operationCounts: Map<TimelineOperationOrigin, Long>,
    val actualRendererCounts: Map<TimelineActualRenderer, Long>,
    val unknownOriginCount: Long,
    val modeDriftCount: Long,
    val metricValues: Map<String, TimelineMetricValue>,
    val identity: TimelineRunIdentity?,
    val requiredSetComplete: Boolean,
    val complete: Boolean,
)
