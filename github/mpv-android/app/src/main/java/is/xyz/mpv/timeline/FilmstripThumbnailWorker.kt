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
    private val quiescenceCallbacks = ArrayDeque<(Boolean) -> Unit>()
    private var sessionQuiesced = true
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
        synchronized(lock) {
            if (released.get() || uri.isEmpty() || slots.isEmpty()) {
                mainHandler.post(onDone)
                return
            }
            val gen = generation.incrementAndGet()
            queue.clear()
            queue.addAll(slots)
            currentUri = uri
            this.onFrame = onFrame
            this.onDone = onDone
            if (!running) {
                running = true
                val needsRelease = !sessionQuiesced
                executor.execute { drain(gen, needsRelease) }
            }
        }
    }

    fun cancel() {
        cancel(notifyDone = true)
    }

    /** 取消当前批次，并在在途 decode 与会话释放完成后回调。 */
    fun cancelAndNotifyQuiesced(onQuiesced: (Boolean) -> Unit) {
        cancel(notifyDone = true, onQuiesced = onQuiesced)
    }

    private fun cancel(notifyDone: Boolean, onQuiesced: ((Boolean) -> Unit)? = null) {
        val notifyQuiescedNow = synchronized(lock) {
            val cancelledGeneration = generation.incrementAndGet()
            queue.clear()
            onFrame = null
            val done = onDone
            onDone = null
            if (notifyDone && done != null) postIfCurrent(cancelledGeneration, done)
            when {
                running -> {
                    // Signal cancellation before another batch can enter the source.
                    runCatching { source.cancelPending() }
                    onQuiesced?.let(quiescenceCallbacks::addLast)
                    null
                }
                !sessionQuiesced && onQuiesced != null && !released.get() -> {
                    quiescenceCallbacks.addLast(onQuiesced)
                    running = true
                    executor.execute { drain(cancelledGeneration) }
                    null
                }
                else -> sessionQuiesced
            }
        }
        if (notifyQuiescedNow != null) onQuiesced?.invoke(notifyQuiescedNow)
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
        val done = CountDownLatch(1)
        val quiesced = AtomicBoolean()
        cancel(notifyDone = true) { confirmed ->
            quiesced.set(confirmed)
            done.countDown()
        }
        return await(done, timeoutMs) && quiesced.get()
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

    private fun postIfCurrent(gen: Int, callback: () -> Unit) {
        mainHandler.post {
            if (gen == generation.get() && !released.get()) callback()
        }
    }

    private fun drain(genAtStart: Int, needsRelease: Boolean = false) {
        var activeGeneration = genAtStart
        var mayDecode = !needsRelease
        while (true) {
            val work = synchronized(lock) {
                if (mayDecode && activeGeneration == generation.get()) {
                    queue.pollFirst()?.let {
                        sessionQuiesced = false
                        Work(currentUri, it, onFrame)
                    }
                } else {
                    null
                }
            }
            if (work != null) {
                val bmp = if (activeGeneration == generation.get()) {
                    runCatching {
                        source.decode(work.uri, work.slot.tCenter, DECODE_WIDTH, DECODE_HEIGHT)
                    }.getOrNull()
                } else {
                    null
                }
                work.onFrame?.let { callback ->
                    postIfCurrent(activeGeneration) { callback(work.slot, bmp) }
                }
                continue
            }

            val confirmed = runCatching { source.releaseSession() }.isSuccess
            val (nextGeneration, callbacks) = synchronized(lock) {
                val currentGeneration = generation.get()
                sessionQuiesced = confirmed
                val callbacks = quiescenceCallbacks.toList()
                quiescenceCallbacks.clear()
                // The decision to keep draining and retirement of old callbacks are atomic.
                val nextGeneration = if (confirmed && !released.get() && queue.isNotEmpty()) {
                    currentGeneration
                } else {
                    onDone?.let { postIfCurrent(currentGeneration, it) }
                    queue.clear()
                    onFrame = null
                    onDone = null
                    running = false
                    null
                }
                nextGeneration to callbacks
            }
            callbacks.forEach { callback -> runCatching { callback(confirmed) } }
            activeGeneration = nextGeneration ?: return
            mayDecode = true
        }
    }

    private data class Work(
        val uri: String,
        val slot: ThumbSlot,
        val onFrame: ((ThumbSlot, Bitmap?) -> Unit)?,
    )

    companion object {
        const val DECODE_WIDTH = TimelineThumbnailKeys.OUT_W
        const val DECODE_HEIGHT = TimelineThumbnailKeys.OUT_H
        const val DEFAULT_CANCEL_WAIT_MS = 16_000L
        private val SHARED_EXECUTOR = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "FilmstripThumb").apply { isDaemon = true }
        }
    }
}
