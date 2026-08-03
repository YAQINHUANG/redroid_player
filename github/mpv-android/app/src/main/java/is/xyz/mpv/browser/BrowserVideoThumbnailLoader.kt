package `is`.xyz.mpv.browser

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import `is`.xyz.mpv.timeline.FilmstripFrameSource
import java.util.ArrayDeque
import java.util.LinkedHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

// 按 Bitmap 字节数限制的进程内缩略图缓存，避免滚动大目录造成无界增长。
class BrowserThumbnailCache(
    maxBytes: Int = DEFAULT_MAX_BYTES
) {
    private val maxBytes = maxBytes.toLong().coerceAtLeast(1L)
    private val cache = LinkedHashMap<BrowserThumbnailKey, Bitmap>(16, 0.75f, true)
    private var usedBytes = 0L

    @Synchronized
    fun get(key: BrowserThumbnailKey): Bitmap? = cache[key]

    @Synchronized
    fun put(key: BrowserThumbnailKey, bitmap: Bitmap) {
        cache.remove(key)?.let { usedBytes -= bitmapBytes(it) }
        val bytes = bitmapBytes(bitmap)
        if (bytes > maxBytes) return
        cache[key] = bitmap
        usedBytes += bytes
        while (usedBytes > maxBytes) {
            val eldest = cache.entries.iterator().next()
            usedBytes -= bitmapBytes(eldest.value)
            cache.remove(eldest.key)
        }
    }

    @Synchronized
    fun clear() {
        cache.clear()
        usedBytes = 0L
    }

    private fun bitmapBytes(bitmap: Bitmap): Long = bitmap.byteCount.toLong().coerceAtLeast(1L)

    companion object {
        const val DEFAULT_MAX_BYTES = 4 * 1024 * 1024
    }
}

// RecyclerView 行的缩略图请求句柄；行回收时只需取消 UI 回调和排队任务。
class BrowserThumbnailHandle internal constructor() {
    private val canceled = AtomicBoolean(false)

    val isCanceled: Boolean
        get() = canceled.get()

    fun cancel() {
        canceled.set(true)
    }
}

// 文件夹视频缩略图串行加载器；不访问主播放器，也不参与时间线 Scrub。
class BrowserVideoThumbnailLoader(
    private val source: FilmstripFrameSource,
    workerExecutor: Executor? = null,
    private val callbackExecutor: Executor = MainThreadExecutor(),
    private val cache: BrowserThumbnailCache = BrowserThumbnailCache()
) {
    private data class Pending(
        val generation: Long,
        val request: BrowserThumbnailRequest,
        val handle: BrowserThumbnailHandle,
        val onResult: (Bitmap) -> Unit
    )

    private val workerExecutor: Executor = workerExecutor ?: Executors.newSingleThreadExecutor {
        Thread(it, "BrowserVideoThumb").apply { isDaemon = true }
    }
    private val ownsWorkerExecutor = workerExecutor == null
    private val lock = Any()
    private val queue = ArrayDeque<Pending>()
    private val closeDone = CountDownLatch(1)
    private var generation = 0L
    private var running = false
    private var closed = false

    /** 切换目录、过滤结果或刷新列表时使旧请求失效。 */
    fun beginList() {
        synchronized(lock) {
            if (closed) return
            generation++
            queue.clear()
        }
        try {
            source.cancelPending()
        } catch (_: Throwable) {
        }
    }

    fun request(
        request: BrowserThumbnailRequest,
        onResult: (Bitmap) -> Unit
    ): BrowserThumbnailHandle {
        val handle = BrowserThumbnailHandle()
        var cached: Bitmap? = null
        var start = false
        var requestGeneration = 0L
        synchronized(lock) {
            if (closed) return handle
            requestGeneration = generation
            cached = cache.get(request.key)
            if (cached == null) {
                queue.addLast(Pending(requestGeneration, request, handle, onResult))
                if (!running) {
                    running = true
                    start = true
                }
            }
        }
        cached?.let { bitmap ->
            callbackExecutor.execute {
                if (!handle.isCanceled && isCurrent(requestGeneration)) onResult(bitmap)
            }
        }
        if (start) workerExecutor.execute(::drain)
        return handle
    }

    fun close() {
        var shouldRelease = false
        synchronized(lock) {
            if (!closed) {
                closed = true
                generation++
                queue.clear()
                shouldRelease = true
            }
        }
        if (!shouldRelease) return
        try {
            source.cancelPending()
        } catch (_: Throwable) {
        }
        workerExecutor.execute {
            try {
                source.releaseSession()
            } catch (_: Throwable) {
            }
            try {
                source.destroy()
            } catch (_: Throwable) {
            } finally {
                closeDone.countDown()
            }
            if (ownsWorkerExecutor) (workerExecutor as ExecutorService).shutdown()
        }
    }

    /** 页面离开前等待 headless/native 资源释放，避免与播放器的全局实例冲突。 */
    fun closeAndWait(timeoutMs: Long): Boolean {
        require(timeoutMs > 0L)
        close()
        return try {
            closeDone.await(timeoutMs, TimeUnit.MILLISECONDS)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            false
        }
    }

    private fun drain() {
        while (true) {
            val pending = synchronized(lock) {
                if (queue.isEmpty()) {
                    running = false
                    null
                } else {
                    queue.removeFirst()
                }
            } ?: return

            if (pending.handle.isCanceled || !isCurrent(pending.generation)) continue

            val startedAt = SystemClock.elapsedRealtime()
            val bitmap = try {
                source.decode(
                    pending.request.uri,
                    THUMBNAIL_TIME_SEC,
                    THUMBNAIL_WIDTH,
                    THUMBNAIL_HEIGHT
                )
            } catch (_: Throwable) {
                null
            } finally {
                try {
                    source.releaseSession()
                } catch (_: Throwable) {
                }
            }
            Log.d(
                TAG,
                "decode result=${bitmap != null} costMs=${SystemClock.elapsedRealtime() - startedAt}"
            )

            if (bitmap == null) continue
            if (!putCacheIfCurrent(pending.request.key, bitmap, pending.generation)) continue
            callbackExecutor.execute {
                if (!pending.handle.isCanceled && isCurrent(pending.generation)) {
                    pending.onResult(bitmap)
                }
            }
        }
    }

    private fun putCacheIfCurrent(
        key: BrowserThumbnailKey,
        bitmap: Bitmap,
        expectedGeneration: Long
    ): Boolean = synchronized(lock) {
        if (closed || generation != expectedGeneration) return@synchronized false
        cache.put(key, bitmap)
        true
    }

    private fun isCurrent(expected: Long): Boolean = synchronized(lock) {
        !closed && generation == expected
    }

    private class MainThreadExecutor : Executor {
        private val handler = Handler(Looper.getMainLooper())

        override fun execute(command: Runnable) {
            handler.post(command)
        }
    }

    companion object {
        private const val TAG = "BrowserVideoThumb"
        const val THUMBNAIL_WIDTH = 160
        const val THUMBNAIL_HEIGHT = 90
        const val THUMBNAIL_TIME_SEC = 1.0
    }
}
