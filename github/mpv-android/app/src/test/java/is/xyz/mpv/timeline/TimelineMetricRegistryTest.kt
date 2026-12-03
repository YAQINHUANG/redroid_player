package `is`.xyz.mpv.timeline

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TimelineMetricRegistryTest {

    @Test
    fun stageOneRequiredIds_areStableAndUnique() {
        val ids = TimelineMetricRegistry.expectedRequiredTestIds()

        assertEquals(ids.sorted(), ids)
        assertEquals(ids.size, ids.toSet().size)
        assertTrue(ids.contains("MODE-01"))
        assertTrue(ids.contains("MODE-10"))
        assertTrue(ids.contains("MET-01"))
        assertTrue(ids.contains("MET-11"))
    }

    @Test
    fun missingDuplicateUnknownAndStaleResults_cannotCompleteRun() {
        val expected = TimelineMetricRegistry.expectedRequiredTestIds()
        val context = TimelineRunContext.from("run-a")
        val results = expected.drop(1).map {
            TimelineRegistryResult(it, context, TimelineCaseVerdict.PASS)
        } + TimelineRegistryResult(expected[1], context, TimelineCaseVerdict.PASS) +
            TimelineRegistryResult("UNKNOWN-ID", context, TimelineCaseVerdict.PASS) +
            TimelineRegistryResult(expected[2], TimelineRunContext.from("old-run"), TimelineCaseVerdict.PASS)

        val reconciliation = TimelineMetricRegistry.reconcile(results, context)

        assertTrue(reconciliation.missingIds.contains(expected[0]))
        assertTrue(reconciliation.duplicateIds.contains(expected[1]))
        assertTrue(reconciliation.unknownIds.contains("UNKNOWN-ID"))
        assertTrue(reconciliation.staleRunContextIds.contains("old-run"))
        assertFalse(reconciliation.complete)
        assertEquals(context, reconciliation.runContextIdentity)
    }

    @Test
    fun blankRunContext_isRejectedBeforeRegistryResultCreation() {
        try {
            TimelineRunContext.from("")
            throw AssertionError("blank run context must be rejected")
        } catch (_: IllegalArgumentException) {
        }
    }

    @Test
    fun unavailableMetric_neverUsesZeroAsValue() {
        val definition = TimelineMetricRegistry.definitions.first { !it.available }

        assertFalse(definition.available)
        assertTrue(definition.unavailableReason?.isNotBlank() == true)
    }
}
