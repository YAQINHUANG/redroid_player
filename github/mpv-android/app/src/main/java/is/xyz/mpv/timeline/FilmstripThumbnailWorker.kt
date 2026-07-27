package `is`.xyz.mpv.timeline

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import java.util.ArrayDeque
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.Executors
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
        var interrupted = false
        while (true) {
            try {
                releaseDone.await()
                break
            } catch (_: InterruptedException) {
                interrupted = true
            }
        }
        if (interrupted) Thread.currentThread().interrupt()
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
                source.decode(uri, slot.tCenter, DECODE_DIMENSION)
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
        const val DECODE_DIMENSION = 384
        private val SHARED_EXECUTOR = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "FilmstripThumb").apply { isDaemon = true }
        }
    }
}
