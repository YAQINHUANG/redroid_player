package `is`.xyz.mpv.timeline

import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.CancellationException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/**
 * 串行化 MPVLib.command / grabThumbnail，避免 Scrub 与 SeekBar/手势并发。
 */
object MpvCommandGate {
    private val mediaGeneration = AtomicLong(0L)
    private val gestureEpoch = AtomicLong(0L)
    /** 将 Pinch epoch 失效与实际媒体命令调用串成一个不可交错的临界区。 */
    private val gestureExecutionLock = Any()
    private val executor: ExecutorService = Executors.newSingleThreadExecutor { r ->
        Thread(r, "mpv-command-gate").apply { isDaemon = true }
    }

    /** 失效所有已排队的旧媒体命令，供 Activity 与通知接收器共享。 */
    fun invalidateMediaGeneration(): Long = mediaGeneration.incrementAndGet()

    fun currentMediaGeneration(): Long = mediaGeneration.get()

    /** Pinch 起止都递增；队列中的旧媒体命令必须在真正执行时丢弃。 */
    fun invalidateGestureEpoch(): Long = synchronized(gestureExecutionLock) {
        gestureEpoch.incrementAndGet()
    }

    fun currentGestureEpoch(): Long = gestureEpoch.get()

    fun <T> submit(block: () -> T): Future<T> = executor.submit(block)

    fun execute(block: () -> Unit) {
        executor.execute(block)
    }

    /** 仅当任务执行时仍属于指定媒体代次才运行。 */
    fun executeForMediaGeneration(expectedGeneration: Long, block: () -> Unit) {
        executor.execute {
            if (expectedGeneration == mediaGeneration.get()) block()
        }
    }

    /** 仅当媒体代次和手势代次都未变化时执行队列命令。 */
    fun executeForMediaAndGestureGeneration(
        expectedMediaGeneration: Long,
        expectedGestureEpoch: Long,
        block: () -> Unit,
        onRejected: (() -> Unit)? = null
    ) {
        executor.execute {
            val rejected = synchronized(gestureExecutionLock) {
                if (expectedMediaGeneration == mediaGeneration.get() &&
                    expectedGestureEpoch == gestureEpoch.get()
                ) {
                    // 必须把校验和实际 commandExecutor 调用放在同一临界区，
                    // 否则 Pinch 可能在校验后、命令调用前递增 epoch。
                    block()
                    false
                } else {
                    true
                }
            }
            if (rejected) {
                onRejected?.invoke()
            }
        }
    }

    /** 带 Future 返回值的媒体命令入口，同样在真正执行时持有手势屏障。 */
    fun <T> submitForMediaAndGestureGeneration(
        expectedMediaGeneration: Long,
        expectedGestureEpoch: Long,
        block: () -> T
    ): Future<T> = executor.submit<T> {
        synchronized(gestureExecutionLock) {
            if (expectedMediaGeneration == mediaGeneration.get() &&
                expectedGestureEpoch == gestureEpoch.get()
            ) {
                block()
            } else {
                throw CancellationException("media or gesture generation changed")
            }
        }
    }

    /** 捕获当前媒体代次，丢弃媒体切换前尚未执行的排队任务。 */
    fun executeForCurrentMedia(block: () -> Unit) {
        executeForMediaAndGestureGeneration(
            mediaGeneration.get(),
            gestureEpoch.get(),
            block
        )
    }

    /** 等待此前已入队的命令结束，供播放器销毁前建立串行屏障。 */
    fun awaitIdle(timeoutMillis: Long): Boolean {
        val barrier = submit { Unit }
        return try {
            barrier.get(timeoutMillis, TimeUnit.MILLISECONDS)
            true
        } catch (_: Exception) {
            barrier.cancel(false)
            false
        }
    }

    fun shutdownForTests() {
        // 生产不关闭；单测一般不需要
    }
}
