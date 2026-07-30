package `is`.xyz.mpv.fileoperation

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TransferRefreshGateTest {

    @Test
    fun `same running state is throttled until interval expires`() {
        val gate = TransferRefreshGate(
            minIntervalMs = TransferRefreshPolicy.VALUE_REFRESH_INTERVAL_MS
        )
        val state = listOf(TransferRefreshSignature("copy-1", TaskState.RUNNING, null, emptyList()))

        assertTrue(gate.shouldRefresh(state, nowMs = 0L))
        assertFalse(gate.shouldRefresh(state, nowMs = 1_000L))
        assertTrue(
            gate.shouldRefresh(
                state,
                nowMs = TransferRefreshPolicy.VALUE_REFRESH_INTERVAL_MS
            )
        )
    }

    @Test
    fun `state change refreshes immediately`() {
        val gate = TransferRefreshGate(
            minIntervalMs = TransferRefreshPolicy.VALUE_REFRESH_INTERVAL_MS
        )

        assertTrue(gate.shouldRefresh(listOf(TransferRefreshSignature("copy-1", TaskState.RUNNING, null, emptyList())), nowMs = 0L))
        assertTrue(gate.shouldRefresh(listOf(TransferRefreshSignature("copy-1", TaskState.COMPLETED, null, emptyList())), nowMs = 500L))
    }

    @Test
    fun `terminalResidualChange_refreshesImmediatelyEvenWhenStateUnchanged`() {
        val gate = TransferRefreshGate(
            minIntervalMs = TransferRefreshPolicy.VALUE_REFRESH_INTERVAL_MS
        )
        val before = listOf(TransferRefreshSignature("copy-1", TaskState.CANCELED, null, emptyList()))
        val after = listOf(
            TransferRefreshSignature(
                "copy-1",
                TaskState.CANCELED,
                "CANCELED_RESIDUAL:root/sub/TV/a.tmp",
                listOf("root/sub/TV/a.tmp")
            )
        )

        assertTrue(gate.shouldRefresh(before, nowMs = 0L))
        assertTrue(gate.shouldRefresh(after, nowMs = 1L))
    }

    @Test
    fun `value refresh leaves one second accessibility idle window`() {
        assertTrue(TransferRefreshPolicy.VALUE_REFRESH_INTERVAL_MS >= 2_000L)
    }
}
