package `is`.xyz.mpv.timeline

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MpvCommandGateMediaGenerationTest {

    @Test
    fun `排队媒体命令在代次变化后不得执行`() {
        val blockerStarted = CountDownLatch(1)
        val releaseBlocker = CountDownLatch(1)
        val executed = AtomicBoolean(false)

        MpvCommandGate.execute {
            blockerStarted.countDown()
            releaseBlocker.await(3, TimeUnit.SECONDS)
        }
        assertTrue(blockerStarted.await(3, TimeUnit.SECONDS))

        val generation = MpvCommandGate.currentMediaGeneration()
        MpvCommandGate.executeForMediaGeneration(generation) {
            executed.set(true)
        }
        MpvCommandGate.invalidateMediaGeneration()
        releaseBlocker.countDown()

        assertTrue(MpvCommandGate.awaitIdle(3_000L))
        assertFalse(executed.get())
    }

    @Test
    fun `当前媒体代次的排队命令正常执行`() {
        val executed = AtomicBoolean(false)
        val generation = MpvCommandGate.currentMediaGeneration()

        MpvCommandGate.executeForMediaGeneration(generation) {
            executed.set(true)
        }

        assertTrue(MpvCommandGate.awaitIdle(3_000L))
        assertTrue(executed.get())
    }
}
