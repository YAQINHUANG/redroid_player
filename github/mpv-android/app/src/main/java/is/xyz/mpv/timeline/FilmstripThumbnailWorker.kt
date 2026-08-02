package `is`.xyz.mpv.timeline

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import java.util.ArrayDeque
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * 单线程串行可见空槽抽帧；cancel 提升 generation，丢弃晚到结果。
 */
class FilmstripThumbnailWorker(
    private val source: FilmstripFrameSource,
    private val executor: Executor = SHARED_EXECUTOR,
    private val mainHandler: Handler = Handler(Looper.getMainLooper())
) {
    private val generation = AtomicInteger(0)
    private val released = AtomicBoolean(false)
    private val releaseDone = CountDownLatch(1)
    private val lock = Any()
    private val queue = ArrayDeque<ThumbSlot>()
    private var running = false
    private var currentUri: String = ""
    private var onFrame: ((ThumbSlot, Bitmap?) -> Unit)? = null
    private var onDone: (() -> Unit)? = null

    val isBusy: Boolean
        get() = synchronized(lock) { running || queue.isNotEmpty() }

    fun enqueue(
        uri: String,
        slots: List<ThumbSlot>,
        onFrame: (ThumbSlot, Bitmap?) -> Unit,
        onDone: () -> Unit
    ) {
        if (released.get()) {
            mainHandler.post(onDone)
            return
        }
        if (uri.isEmpty() || slots.isEmpty()) {
            mainHandler.post(onDone)
            return
        }
        val gen = generation.incrementAndGet()
        synchronized(lock) {
            queue.clear()
            queue.addAll(slots)
            currentUri = uri
            this.onFrame = onFrame
            this.onDone = onDone
            if (!running) {
                running = true
                executor.execute { drain(gen) }
            }
        }
    }

    fun cancel() {
        cancel(notifyDone = true)
    }

    private fun cancel(notifyDone: Boolean) {
        generation.incrementAndGet()
        try {
            source.cancelPending()
        } catch (_: Throwable) {
        }
        synchronized(lock) {
            queue.clear()
            onFrame = null
            val done = onDone
            onDone = null
            running = false
            if (notifyDone && done != null) mainHandler.post(done)
        }
    }

    fun release() {
        if (!released.compareAndSet(false, true)) return
        cancel(notifyDone = false)
        executor.execute {
            try {
                try {
                    source.releaseSession()
                } catch (_: Throwable) {
                }
                try {
                    source.destroy()
                } catch (_: Throwable) {
                }
            } finally {
                releaseDone.countDown()
            }
        }
    }

    fun releaseAndWait() {
        release()
        await(releaseDone)
    }

    /** 取消当前批次并等待媒体会话释放；Worker 保留，可在删除失败恢复后复用。 */
    fun cancelAndWait(): Boolean = cancelAndWait(DEFAULT_CANCEL_WAIT_MS)

    fun cancelAndWait(timeoutMs: Long): Boolean {
        require(timeoutMs > 0L)
        if (released.get()) {
            return await(releaseDone, timeoutMs)
        }
        cancel()
        val done = CountDownLatch(1)
        executor.execute {
            try {
                source.releaseSession()
            } catch (_: Throwable) {
            } finally {
                done.countDown()
            }
        }
        return await(done, timeoutMs)
    }

    private fun await(latch: CountDownLatch) {
        var interrupted = false
        while (true) {
            try {
                latch.await()
                break
            } catch (_: InterruptedException) {
                interrupted = true
            }
        }
        if (interrupted) Thread.currentThread().interrupt()
    }

    private fun await(latch: CountDownLatch, timeoutMs: Long): Boolean {
        return try {
            latch.await(timeoutMs, TimeUnit.MILLISECONDS)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            false
        }
    }

    private fun drain(genAtStart: Int) {
        while (true) {
            if (genAtStart != generation.get()) {
                synchronized(lock) { running = false }
                return
            }
            val slot: ThumbSlot?
            val uri: String
            val frameCb: ((ThumbSlot, Bitmap?) -> Unit)?
            val doneCb: (() -> Unit)?
            synchronized(lock) {
                slot = queue.pollFirst()
                uri = currentUri
                frameCb = onFrame
                doneCb = onDone
                if (slot == null) {
                    running = false
                    onFrame = null
                    onDone = null
                }
            }
            if (slot == null) {
                if (doneCb != null) mainHandler.post(doneCb)
                try {
                    source.releaseSession()
                } catch (_: Throwable) {
                }
                return
            }
            val bmp = try {
                source.decode(uri, slot.tCenter, DECODE_WIDTH, DECODE_HEIGHT)
            } catch (_: Throwable) {
                null
            }
            if (genAtStart != generation.get()) {
                try {
                    source.releaseSession()
                } catch (_: Throwable) {
                }
                return
            }
            val cb = frameCb
            if (cb != null) {
                mainHandler.post {
                    if (genAtStart == generation.get()) cb(slot, bmp)
                }
            }
        }
    }

    companion object {
        const val DECODE_WIDTH = TimelineThumbnailKeys.OUT_W
        const val DECODE_HEIGHT = TimelineThumbnailKeys.OUT_H
        const val DEFAULT_CANCEL_WAIT_MS = 16_000L
        private val SHARED_EXECUTOR = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "FilmstripThumb").apply { isDaemon = true }
        }
    }
}
