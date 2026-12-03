package `is`.xyz.mpv.timeline

enum class TimelineApkRole {
    TIMELINE_QA_SEAM,
}

data class TimelineRunIdentity(
    val runContextIdentity: TimelineRunContext? = null,
    val expectedRepository: String? = null,
    val observedRepository: String? = null,
    val expectedBranch: String? = null,
    val observedBranch: String? = null,
    val expectedCompareBaseGitHead: String? = null,
    val observedCompareBaseGitHead: String? = null,
    val expectedScopeX: String? = null,
    val observedScopeX: String? = null,
    val expectedFreezeReference: String? = null,
    val observedFreezeReference: String? = null,
    val expectedReviewGitHead: String? = null,
    val evidenceAuditGitHead: String? = null,
    val apkBuildGitHead: String? = null,
    val expectedSourceTreeIdentity: String? = null,
    val apkSourceTreeIdentity: String? = null,
    val apkRole: TimelineApkRole? = null,
    val deviceIdHash: String? = null,
    val sampleIdHash: String? = null,
) {
    /** 身份绑定由字段关系推导，不接受调用方传入状态字符串。 */
    val bindingComplete: Boolean
        get() = runContextIdentity != null &&
            listOf(
                expectedRepository to observedRepository,
                expectedBranch to observedBranch,
                expectedCompareBaseGitHead to observedCompareBaseGitHead,
                expectedScopeX to observedScopeX,
                expectedFreezeReference to observedFreezeReference,
            ).all { (expected, observed) ->
                !expected.isNullOrBlank() && expected == observed
            } && listOf(
                expectedReviewGitHead,
                evidenceAuditGitHead,
                apkBuildGitHead,
            ).all { !it.isNullOrBlank() } &&
            expectedReviewGitHead == evidenceAuditGitHead &&
            expectedReviewGitHead == apkBuildGitHead &&
            !expectedSourceTreeIdentity.isNullOrBlank() &&
            expectedSourceTreeIdentity == apkSourceTreeIdentity &&
            apkRole == TimelineApkRole.TIMELINE_QA_SEAM &&
            !deviceIdHash.isNullOrBlank() && !sampleIdHash.isNullOrBlank()

    val isComplete: Boolean
        get() = bindingComplete

    /** 当前切片没有可信 Surface、provenance 或 HWC 证据。 */
    val formalEvidenceComplete: Boolean
        get() = false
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

class TimelineMetricSnapshot private constructor(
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
    val requiredCasesStructurallyComplete: Boolean,
    val localContractComplete: Boolean,
    private val identityBindingComplete: Boolean,
) {
    /** 当前切片没有可信 Surface、provenance 或 HWC 证据。 */
    val formalEvidenceComplete: Boolean
        get() = false

    val complete: Boolean
        get() = requiredCasesStructurallyComplete && localContractComplete &&
            identityBindingComplete && formalEvidenceComplete

    internal companion object {
        fun create(
            running: Boolean,
            started: Boolean,
            stopped: Boolean,
            frameCount: Long,
            totalFrameDurationNanos: Long,
            frameDurationHistogram: List<Long>,
            deadlineMissCount: Long,
            operationCounts: Map<TimelineOperationOrigin, Long>,
            actualRendererCounts: Map<TimelineActualRenderer, Long>,
            unknownOriginCount: Long,
            modeDriftCount: Long,
            metricValues: Map<String, TimelineMetricValue>,
            identity: TimelineRunIdentity?,
            requiredCasesStructurallyComplete: Boolean,
            localContractComplete: Boolean,
            identityBindingComplete: Boolean,
        ) = TimelineMetricSnapshot(
            running = running,
            started = started,
            stopped = stopped,
            frameCount = frameCount,
            totalFrameDurationNanos = totalFrameDurationNanos,
            frameDurationHistogram = frameDurationHistogram,
            deadlineMissCount = deadlineMissCount,
            operationCounts = operationCounts,
            actualRendererCounts = actualRendererCounts,
            unknownOriginCount = unknownOriginCount,
            modeDriftCount = modeDriftCount,
            metricValues = metricValues,
            identity = identity,
            requiredCasesStructurallyComplete = requiredCasesStructurallyComplete,
            localContractComplete = localContractComplete,
            identityBindingComplete = identityBindingComplete,
        )
    }
}
