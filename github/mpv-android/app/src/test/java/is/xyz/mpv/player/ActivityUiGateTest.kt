package `is`.xyz.mpv.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ActivityUiGateTest {

    @Test
    fun `初始状态允许前台UI和手势`() {
        val gate = ActivityUiGate()

        assertTrue(gate.isForeground())
        assertTrue(gate.allowsUi())
        assertTrue(gate.allowsGestures())
        assertNotNull(gate.captureUiToken())
    }

    @Test
    fun `暂停关闭UI和手势并使旧token失效`() {
        val gate = ActivityUiGate()
        val token = gate.captureUiToken()

        gate.onPause()

        assertFalse(gate.isForeground())
        assertFalse(gate.allowsUi())
        assertFalse(gate.allowsGestures())
        assertFalse(gate.isCurrent(token))
        assertTrue(gate.captureUiToken() == null)
    }

    @Test
    fun `恢复重新允许UI但不复活旧token`() {
        val gate = ActivityUiGate()
        val oldToken = gate.captureUiToken()

        gate.onPause()
        gate.onResume()
        val newToken = gate.captureUiToken()

        assertTrue(gate.isForeground())
        assertTrue(gate.allowsUi())
        assertTrue(gate.allowsGestures())
        assertFalse(gate.isCurrent(oldToken))
        assertTrue(gate.isCurrent(newToken))
    }

    @Test
    fun `销毁永久关闭UI手势和token`() {
        val gate = ActivityUiGate()

        gate.onDestroy()
        gate.onResume()

        assertTrue(gate.isDestroyed())
        assertFalse(gate.isForeground())
        assertFalse(gate.allowsUi())
        assertFalse(gate.allowsGestures())
        assertTrue(gate.captureUiToken() == null)
    }

    @Test
    fun `重复生命周期通知不额外恢复已销毁状态`() {
        val gate = ActivityUiGate()

        gate.onPause()
        gate.onPause()
        gate.onDestroy()
        gate.onDestroy()
        gate.onResume()

        assertFalse(gate.isForeground())
        assertFalse(gate.allowsUi())
    }

    @Test
    fun `播放器命令token跨暂停恢复保持有效但销毁后永久失效`() {
        val gate = ActivityUiGate()
        val token = gate.captureCommandToken()

        assertNotNull(token)
        gate.onPause()
        assertTrue(gate.isCommandCurrent(token))
        gate.onResume()
        assertTrue(gate.isCommandCurrent(token))

        gate.onDestroy()

        assertFalse(gate.isCommandCurrent(token))
        assertTrue(gate.captureCommandToken() == null)
    }
}
