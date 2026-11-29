package `is`.xyz.mpv.timeline

import java.util.concurrent.CountDownLatch
import java.util.concurrent.CancellationException
import java.util.concurrent.Executors
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import org.junit.Assert.assertFalse
import org.junit.Assert.fail
import org.junit.Assert.assertTrue
import org.junit.Test

class MpvCommandGateGestureEpochTest {

    @Test
    fun `Pinch开始后排队的媒体命令不得执行`() {
        val blockerStarted = CountDownLatch(1)
        val releaseBlocker = CountDownLatch(1)
        val executed = AtomicBoolean(false)

        MpvCommandGate.execute {
            blockerStarted.countDown()
            releaseBlocker.await(3, TimeUnit.SECONDS)
        }
        assertTrue(blockerStarted.await(3, TimeUnit.SECONDS))

        val mediaGeneration = MpvCommandGate.currentMediaGeneration()
        val gestureEpoch = MpvCommandGate.currentGestureEpoch()
        MpvCommandGate.executeForMediaAndGestureGeneration(mediaGeneration, gestureEpoch, block = {
            executed.set(true)
        })
        MpvCommandGate.invalidateGestureEpoch()
        releaseBlocker.countDown()

        assertTrue(MpvCommandGate.awaitIdle(3_000L))
        assertFalse(executed.get())
    }

    @Test
    fun `Pinch结束后新媒体命令可执行`() {
        MpvCommandGate.invalidateGestureEpoch()
        val mediaGeneration = MpvCommandGate.currentMediaGeneration()
        val gestureEpoch = MpvCommandGate.currentGestureEpoch()
        val executed = AtomicBoolean(false)

        MpvCommandGate.executeForMediaAndGestureGeneration(mediaGeneration, gestureEpoch, block = {
            executed.set(true)
        })

        assertTrue(MpvCommandGate.awaitIdle(3_000L))
        assertTrue(executed.get())
    }

    @Test
    fun `Pinch失效立即返回且静默确认等待在途命令`() {
        val commandEntered = CountDownLatch(1)
        val releaseCommand = CountDownLatch(1)
        val invalidationDone = CountDownLatch(1)
        val quiesced = CountDownLatch(1)
        val mediaGeneration = MpvCommandGate.currentMediaGeneration()
        val gestureEpoch = MpvCommandGate.currentGestureEpoch()
        val invalidator = Executors.newSingleThreadExecutor()

        try {
            MpvCommandGate.executeForMediaAndGestureGeneration(
                mediaGeneration,
                gestureEpoch,
                block = {
                    commandEntered.countDown()
                    releaseCommand.await(3, TimeUnit.SECONDS)
                }
            )
            assertTrue(commandEntered.await(3, TimeUnit.SECONDS))

            invalidator.execute {
                MpvCommandGate.invalidateGestureEpoch()
                MpvCommandGate.afterQueuedCommands { quiesced.countDown() }
                invalidationDone.countDown()
            }
            assertTrue(invalidationDone.await(1, TimeUnit.SECONDS))
            assertFalse(quiesced.await(100, TimeUnit.MILLISECONDS))

            releaseCommand.countDown()
            assertTrue(quiesced.await(3, TimeUnit.SECONDS))
            assertTrue(MpvCommandGate.awaitIdle(3_000L))
        } finally {
            releaseCommand.countDown()
            invalidator.shutdownNow()
        }
    }

    @Test
    fun `submit媒体命令在真正执行时重新检查手势代次`() {
        val blockerStarted = CountDownLatch(1)
        val releaseBlocker = CountDownLatch(1)
        val executed = AtomicBoolean(false)

        MpvCommandGate.execute {
            blockerStarted.countDown()
            releaseBlocker.await(3, TimeUnit.SECONDS)
        }
        assertTrue(blockerStarted.await(3, TimeUnit.SECONDS))

        val mediaGeneration = MpvCommandGate.currentMediaGeneration()
        val gestureEpoch = MpvCommandGate.currentGestureEpoch()
        val future = MpvCommandGate.submitForMediaAndGestureGeneration(
            mediaGeneration,
            gestureEpoch
        ) {
            executed.set(true)
        }
        MpvCommandGate.invalidateGestureEpoch()
        releaseBlocker.countDown()

        assertTrue(MpvCommandGate.awaitIdle(3_000L))
        try {
            future.get(3, TimeUnit.SECONDS)
            fail("手势 epoch 失效后不得执行排队媒体命令")
        } catch (error: ExecutionException) {
            assertTrue(error.cause is CancellationException)
        }
        assertFalse(executed.get())
    }
}
