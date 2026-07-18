package `is`.xyz.mpv.timeline

import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Future

/**
 * 串行化 MPVLib.command / grabThumbnail，避免 Scrub 与 SeekBar/手势并发。
 */
object MpvCommandGate {
    private val executor: ExecutorService = Executors.newSingleThreadExecutor { r ->
        Thread(r, "mpv-command-gate").apply { isDaemon = true }
    }

    fun <T> submit(block: () -> T): Future<T> = executor.submit(block)

    fun execute(block: () -> Unit) {
        executor.execute(block)
    }

    fun shutdownForTests() {
        // 生产不关闭；单测一般不需要
    }
}
