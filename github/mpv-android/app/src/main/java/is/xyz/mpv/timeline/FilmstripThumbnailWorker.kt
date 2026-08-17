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
    private val quiescenceCallbacks = ArrayDeque<() -> Unit>()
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

    /** 取消当前批次，并在在途 decode 与会话释放完成后回调。 */
    fun cancelAndNotifyQuiesced(onQuiesced: () -> Unit) {
        cancel(notifyDone = true, onQuiesced = onQuiesced)
    }

    private fun cancel(notifyDone: Boolean, onQuiesced: (() -> Unit)? = null) {
        generation.incrementAndGet()
        try {
            source.cancelPending()
        } catch (_: Throwable) {
        }
        var notifyQuiescedNow = false
        synchronized(lock) {
            queue.clear()
            onFrame = null
            val done = onDone
            onDone = null
            if (notifyDone && done != null) mainHandler.post(done)
            if (onQuiesced != null) {
                if (running) {
                    quiescenceCallbacks.addLast(onQuiesced)
                } else {
                    notifyQuiescedNow = true
                }
            }
        }
        if (notifyQuiescedNow) {
            onQuiesced?.invoke()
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
        val done = CountDownLatch(1)
        cancel(notifyDone = true, onQuiesced = { done.countDown() })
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

    private fun notifyQuiesced() {
        val callbacks = synchronized(lock) {
            if (quiescenceCallbacks.isEmpty()) {
                emptyList()
            } else {
                val copied = quiescenceCallbacks.toList()
                quiescenceCallbacks.clear()
                copied
            }
        }
        callbacks.forEach { callback ->
            try {
                callback()
            } catch (_: Throwable) {
            }
        }
    }

    /** 当前代次失效后释放会话；若取消期间又排入新批次，继续复用同一串行 drain。 */
    private fun finishCanceledGeneration(): Int? {
        try {
            source.releaseSession()
        } catch (_: Throwable) {
        }
        notifyQuiesced()
        return synchronized(lock) {
            if (released.get() || queue.isEmpty()) {
                running = false
                null
            } else {
                generation.get()
            }
        }
    }

    private fun drain(genAtStart: Int) {
        var activeGeneration = genAtStart
        while (true) {
            if (activeGeneration != generation.get()) {
                activeGeneration = finishCanceledGeneration() ?: return
                continue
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
            }
            if (slot == null) {
                if (activeGeneration != generation.get()) {
                    activeGeneration = finishCanceledGeneration() ?: return
                    continue
                }
                if (doneCb != null) mainHandler.post(doneCb)
                try {
                    source.releaseSession()
                } catch (_: Throwable) {
                }
                if (activeGeneration != generation.get()) {
                    notifyQuiesced()
                    activeGeneration = synchronized(lock) {
                        if (released.get() || queue.isEmpty()) {
                            running = false
                            onFrame = null
                            onDone = null
                            null
                        } else {
                            generation.get()
                        }
                    } ?: return
                    continue
                }
                synchronized(lock) {
                    running = false
                    onFrame = null
                    onDone = null
                }
                return
            }
            val bmp = try {
                source.decode(uri, slot.tCenter, DECODE_WIDTH, DECODE_HEIGHT)
            } catch (_: Throwable) {
                null
            }
            if (activeGeneration != generation.get()) {
                activeGeneration = finishCanceledGeneration() ?: return
                continue
            }
            val cb = frameCb
            if (cb != null) {
                val callbackGeneration = activeGeneration
                mainHandler.post {
                    if (callbackGeneration == generation.get()) cb(slot, bmp)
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
