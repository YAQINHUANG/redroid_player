package `is`.xyz.mpv.timeline

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import java.util.ArrayDeque
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * 单线程串行可见空槽抽帧；cancel 提升 generation，丢弃晚到结果。
 */
class FilmstripThumbnailWorker(
    private val source: FilmstripFrameSource,
    private val executor: Executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "FilmstripThumb").apply { isDaemon = true }
    },
    private val mainHandler: Handler = Handler(Looper.getMainLooper())
) {
    private val generation = AtomicInteger(0)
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
        generation.incrementAndGet()
        synchronized(lock) {
            queue.clear()
            onFrame = null
            val done = onDone
            onDone = null
            running = false
            if (done != null) mainHandler.post(done)
        }
        try {
            source.releaseSession()
        } catch (_: Throwable) {
        }
    }

    fun release() {
        cancel()
        (executor as? java.util.concurrent.ExecutorService)?.shutdownNow()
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
    }
}
