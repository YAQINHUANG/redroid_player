package `is`.xyz.mpv.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackPreferenceSessionGateTest {

    @Test
    fun `新会话立即使旧会话失效`() {
        val gate = TrackPreferenceSessionGate()
        val first = gate.startNewSession()
        val second = gate.startNewSession()

        assertFalse(gate.isCurrent(first))
        assertTrue(gate.isCurrent(second))
    }

    @Test
    fun `销毁后所有已排队会话均失效`() {
        val gate = TrackPreferenceSessionGate()
        val generation = gate.startNewSession()

        gate.destroy()

        assertFalse(gate.isCurrent(generation))
        assertTrue(gate.isDestroyed())
    }
}
