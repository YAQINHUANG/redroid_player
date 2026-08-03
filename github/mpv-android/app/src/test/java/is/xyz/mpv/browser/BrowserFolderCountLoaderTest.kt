package `is`.xyz.mpv.browser

import `is`.xyz.mpv.smb.SmbEntry
import java.util.ArrayDeque
import java.util.concurrent.Executor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserFolderCountLoaderTest {

    @Test
    fun `缓存命中不重复查询`() {
        val worker = ManualExecutor()
        var queryCount = 0
        val callbackValues = mutableListOf<Int?>()
        val loader = BrowserFolderCountLoader(
            source = { _, _ ->
                queryCount++
                3
            },
            workerExecutor = worker,
            callbackExecutor = Executor { it.run() }
        )
        val request = request("Movies", 10L)

        loader.request(request) { callbackValues.add(it) }
        worker.runNext()
        loader.request(request) { callbackValues.add(it) }

        assertEquals(1, queryCount)
        assertEquals(listOf(3, 3), callbackValues)
    }

    @Test
    fun `切换列表后旧请求和旧回调均失效`() {
        val worker = ManualExecutor()
        val paths = mutableListOf<String>()
        var oldCallback = 0
        var newCallback = 0
        val loader = BrowserFolderCountLoader(
            source = { _, path ->
                paths.add(path)
                if (path == "old") 1 else 2
            },
            workerExecutor = worker,
            callbackExecutor = Executor { it.run() }
        )

        loader.request(request("old", 1L)) { oldCallback++ }
        loader.beginList()
        loader.request(request("new", 1L)) { newCallback++ }
        worker.runNext()

        assertEquals(listOf("new"), paths)
        assertEquals(0, oldCallback)
        assertEquals(1, newCallback)
    }

    @Test
    fun `行回收取消后不查询也不回调`() {
        val worker = ManualExecutor()
        var queryCount = 0
        var callbackCount = 0
        val loader = BrowserFolderCountLoader(
            source = { _, _ ->
                queryCount++
                3
            },
            workerExecutor = worker,
            callbackExecutor = Executor { it.run() }
        )

        val handle = loader.request(request("recycled", 1L)) { callbackCount++ }
        handle.cancel()
        worker.runNext()

        assertTrue(handle.isCanceled)
        assertEquals(0, queryCount)
        assertEquals(0, callbackCount)
    }

    @Test
    fun `查询失败回调空值而不写入缓存`() {
        val worker = ManualExecutor()
        var queryCount = 0
        val callbackValues = mutableListOf<Int?>()
        val loader = BrowserFolderCountLoader(
            source = { _, _ ->
                queryCount++
                null
            },
            workerExecutor = worker,
            callbackExecutor = Executor { it.run() }
        )
        val request = request("unavailable", 1L)

        loader.request(request) { callbackValues.add(it) }
        worker.runNext()
        loader.request(request) { callbackValues.add(it) }
        worker.runNext()

        assertEquals(2, queryCount)
        assertEquals(listOf(null, null), callbackValues)
    }

    @Test
    fun `刷新期间完成的旧查询不得重新写入已清空缓存`() {
        val worker = ManualExecutor()
        var queryCount = 0
        var invalidateFirstQuery = true
        lateinit var loader: BrowserFolderCountLoader
        loader = BrowserFolderCountLoader(
            source = { _, _ ->
                queryCount++
                if (invalidateFirstQuery) {
                    invalidateFirstQuery = false
                    loader.invalidateCache()
                }
                3
            },
            workerExecutor = worker,
            callbackExecutor = Executor { it.run() }
        )
        val request = request("refresh-race", 1L)

        loader.request(request) {}
        worker.runNext()
        loader.request(request) {}
        worker.runNextIfPresent()

        assertEquals(2, queryCount)
    }

    @Test
    fun `关闭后排队请求不查询也不回调`() {
        val worker = ManualExecutor()
        var queryCount = 0
        var callbackCount = 0
        val loader = BrowserFolderCountLoader(
            source = { _, _ ->
                queryCount++
                3
            },
            workerExecutor = worker,
            callbackExecutor = Executor { it.run() }
        )

        loader.request(request("closed", 1L)) { callbackCount++ }
        loader.close()
        worker.runNext()

        assertEquals(0, queryCount)
        assertEquals(0, callbackCount)
    }

    @Test
    fun `多个目录请求按队列顺序串行执行`() {
        val worker = ManualExecutor()
        val active = mutableListOf<String>()
        var inFlight = 0
        var maxInFlight = 0
        val loader = BrowserFolderCountLoader(
            source = { _, path ->
                inFlight++
                maxInFlight = maxOf(maxInFlight, inFlight)
                active.add(path)
                inFlight--
                active.size
            },
            workerExecutor = worker,
            callbackExecutor = Executor { it.run() }
        )

        loader.request(request("first", 1L)) {}
        loader.request(request("second", 2L)) {}
        worker.runNext()

        assertEquals(listOf("first", "second"), active)
        assertEquals(1, maxInFlight)
    }

    private fun request(path: String, mtimeSec: Long): BrowserFolderCountRequest =
        BrowserFolderCountRequest.from(
            1L,
            "",
            SmbEntry(path, isDirectory = true, size = 0L, mtime = mtimeSec)
        )!!

    private class ManualExecutor : Executor {
        private val tasks = ArrayDeque<Runnable>()

        override fun execute(command: Runnable) {
            tasks.addLast(command)
        }

        fun runNext() {
            tasks.removeFirst().run()
        }

        fun runNextIfPresent() {
            tasks.pollFirst()?.run()
        }
    }
}
