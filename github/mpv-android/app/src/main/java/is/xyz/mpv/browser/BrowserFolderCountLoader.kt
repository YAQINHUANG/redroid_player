package `is`.xyz.mpv.browser

import android.os.Handler
import android.os.Looper
import java.util.ArrayDeque
import java.util.LinkedHashMap
import java.util.concurrent.Executor
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.runBlocking

// RecyclerView 行的目录计数句柄；行回收时取消回调和排队请求。
class BrowserFolderCountHandle internal constructor() {
    private val canceled = AtomicBoolean(false)

    val isCanceled: Boolean
        get() = canceled.get()

    fun cancel() {
        canceled.set(true)
    }
}

// 文件夹直接子项串行计数器；不阻塞主线程，也不参与播放器和时间线。
class BrowserFolderCountLoader(
    private val source: suspend (Long, String) -> Int?,
    workerExecutor: Executor? = null,
    private val callbackExecutor: Executor = MainThreadExecutor(),
    maxCacheEntries: Int = DEFAULT_MAX_CACHE_ENTRIES
) {
    private data class Pending(
        val generation: Long,
        val request: BrowserFolderCountRequest,
        val handle: BrowserFolderCountHandle,
        val onResult: (Int?) -> Unit
    )

    private val workerExecutor: Executor = workerExecutor ?: Executors.newSingleThreadExecutor {
        Thread(it, "BrowserFolderCount").apply { isDaemon = true }
    }
    private val ownsWorkerExecutor = workerExecutor == null
    private val maxCacheEntries = maxCacheEntries.coerceAtLeast(1)
    private val lock = Any()
    private val queue = ArrayDeque<Pending>()
    private val cache = LinkedHashMap<BrowserFolderCountKey, Int>(16, 0.75f, true)
    private var generation = 0L
    private var running = false
    private var closed = false

    // 过滤结果变化时只丢弃旧队列和旧回调，保留已确认的数量缓存。
    fun beginList() {
        synchronized(lock) {
            if (closed) return
            generation++
            queue.clear()
        }
    }

    // 真实目录刷新后清理数量缓存，避免复制、移动或新建目录后的旧数字回写。
    fun invalidateCache() {
        synchronized(lock) {
            if (closed) return
            generation++
            queue.clear()
            cache.clear()
        }
    }

    fun request(
        request: BrowserFolderCountRequest,
        onResult: (Int?) -> Unit
    ): BrowserFolderCountHandle {
        val handle = BrowserFolderCountHandle()
        var cached: Int? = null
        var hasCached = false
        var start = false
        var requestGeneration = 0L
        synchronized(lock) {
            if (closed) return handle
            requestGeneration = generation
            if (cache.containsKey(request.key)) {
                cached = cache[request.key]
                hasCached = true
            } else {
                queue.addLast(Pending(requestGeneration, request, handle, onResult))
                if (!running) {
                    running = true
                    start = true
                }
            }
        }
        if (hasCached) {
            callbackExecutor.execute {
                if (!handle.isCanceled && isCurrent(requestGeneration)) onResult(cached)
            }
        }
        if (start) workerExecutor.execute(::drain)
        return handle
    }

    fun close() {
        synchronized(lock) {
            if (closed) return
            closed = true
            generation++
            queue.clear()
        }
        if (ownsWorkerExecutor) (workerExecutor as ExecutorService).shutdown()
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

            val count = try {
                // 该阻塞只发生在本加载器的单线程工作线程，主线程不会等待 SMB。
                runBlocking { source(pending.request.rootId, pending.request.path) }
            } catch (_: Throwable) {
                null
            }
            if (count != null) {
                putCacheIfCurrent(pending.request.key, count, pending.generation)
            }
            callbackExecutor.execute {
                if (!pending.handle.isCanceled && isCurrent(pending.generation)) {
                    pending.onResult(count)
                }
            }
        }
    }

    private fun putCacheIfCurrent(key: BrowserFolderCountKey, count: Int, expectedGeneration: Long) {
        synchronized(lock) {
            if (closed || generation != expectedGeneration) return
            cache[key] = count.coerceAtLeast(0)
            while (cache.size > maxCacheEntries) {
                cache.remove(cache.entries.iterator().next().key)
            }
        }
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
        const val DEFAULT_MAX_CACHE_ENTRIES = 128
    }
}
