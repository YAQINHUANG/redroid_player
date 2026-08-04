package `is`.xyz.mpv.timeline

import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/**
 * 串行化 MPVLib.command / grabThumbnail，避免 Scrub 与 SeekBar/手势并发。
 */
object MpvCommandGate {
    private val mediaGeneration = AtomicLong(0L)
    private val executor: ExecutorService = Executors.newSingleThreadExecutor { r ->
        Thread(r, "mpv-command-gate").apply { isDaemon = true }
    }

    /** 失效所有已排队的旧媒体命令，供 Activity 与通知接收器共享。 */
    fun invalidateMediaGeneration(): Long = mediaGeneration.incrementAndGet()

    fun currentMediaGeneration(): Long = mediaGeneration.get()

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

    /** 捕获当前媒体代次，丢弃媒体切换前尚未执行的排队任务。 */
    fun executeForCurrentMedia(block: () -> Unit) {
        executeForMediaGeneration(mediaGeneration.get(), block)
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
