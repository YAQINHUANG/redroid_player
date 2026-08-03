package `is`.xyz.mpv.browser

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserDirectoryLoadGateTest {
    @Test
    fun `新目录请求使旧请求结果失效`() {
        val gate = BrowserDirectoryLoadGate()

        val oldRequest = gate.nextRequest()
        val newRequest = gate.nextRequest()

        assertFalse(gate.isCurrent(oldRequest))
        assertTrue(gate.isCurrent(newRequest))
    }

    @Test
    fun `销毁页面使当前请求结果失效`() {
        val gate = BrowserDirectoryLoadGate()
        val request = gate.nextRequest()

        gate.invalidate()

        assertFalse(gate.isCurrent(request))
    }
}
