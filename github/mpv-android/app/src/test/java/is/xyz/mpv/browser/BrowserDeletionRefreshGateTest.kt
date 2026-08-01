package `is`.xyz.mpv.browser

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserDeletionRefreshGateTest {
    @Test
    fun `删除结果和onResume最多消费一次刷新`() {
        val gate = BrowserDeletionRefreshGate()

        gate.requestRefresh()
        gate.requestRefresh()
        assertTrue(gate.consume())
        assertFalse(gate.consume())
    }

    @Test
    fun `非删除结果不触发刷新`() {
        val gate = BrowserDeletionRefreshGate()

        assertFalse(gate.consume())
    }
}
