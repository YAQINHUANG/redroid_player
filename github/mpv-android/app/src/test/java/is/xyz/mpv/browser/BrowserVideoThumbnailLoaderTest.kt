package `is`.xyz.mpv.browser

import android.graphics.Bitmap
import `is`.xyz.mpv.smb.SmbEntry
import `is`.xyz.mpv.timeline.FilmstripFrameSource
import java.util.ArrayDeque
import java.util.concurrent.Executor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.mock

class BrowserVideoThumbnailLoaderTest {

    @Test
    fun `缓存命中不重复抽帧`() {
        val source = FakeSource()
        val worker = ManualExecutor()
        val loader = BrowserVideoThumbnailLoader(
            source = source,
            workerExecutor = worker,
            callbackExecutor = Executor { it.run() }
        )
        val request = request("clip.mp4")
        var callbackCount = 0

        loader.request(request) { callbackCount++ }
        worker.runNext()
        loader.request(request) { callbackCount++ }

        assertEquals(1, source.decodeCount)
        assertEquals(2, callbackCount)
    }

    @Test
    fun `切换目录后旧队列项和旧回调均失效`() {
        val source = FakeSource()
        val worker = ManualExecutor()
        val loader = BrowserVideoThumbnailLoader(
            source = source,
            workerExecutor = worker,
            callbackExecutor = Executor { it.run() }
        )
        var oldCallback = 0
        var newCallback = 0

        loader.request(request("old.mp4")) { oldCallback++ }
        loader.beginList()
        loader.request(request("new.mp4")) { newCallback++ }
        worker.runNext()

        assertEquals(listOf("nassmb://smb/r1/new.mp4"), source.uris)
        assertEquals(0, oldCallback)
        assertEquals(1, newCallback)
    }

    @Test
    fun `切换目录期间完成的旧抽帧不得重新写入缓存`() {
        val source = FakeSource()
        val worker = ManualExecutor()
        lateinit var loader: BrowserVideoThumbnailLoader
        source.onDecode = { loader.beginList() }
        loader = BrowserVideoThumbnailLoader(
            source = source,
            workerExecutor = worker,
            callbackExecutor = Executor { it.run() }
        )
        val request = request("refresh-race.mp4")

        loader.request(request) {}
        worker.runNext()
        loader.request(request) {}
        worker.runNextIfPresent()

        assertEquals(2, source.decodeCount)
    }

    @Test
    fun `行回收取消请求后不执行抽帧回调`() {
        val source = FakeSource()
        val worker = ManualExecutor()
        val loader = BrowserVideoThumbnailLoader(
            source = source,
            workerExecutor = worker,
            callbackExecutor = Executor { it.run() }
        )
        var callbackCount = 0

        val handle = loader.request(request("recycled.mp4")) { callbackCount++ }
        handle.cancel()
        worker.runNext()

        assertTrue(handle.isCanceled)
        assertEquals(0, source.decodeCount)
        assertEquals(0, callbackCount)
    }

    @Test
    fun `关闭时在返回前释放抽帧源`() {
        val source = FakeSource()
        val loader = BrowserVideoThumbnailLoader(
            source = source,
            workerExecutor = Executor { it.run() },
            callbackExecutor = Executor { it.run() }
        )

        assertTrue(loader.closeAndWait(1_000L))
        assertTrue(source.releaseCount > 0)
        assertTrue(source.destroyed)
    }

    private fun request(name: String): BrowserThumbnailRequest =
        BrowserThumbnailRequest.from(
            1L,
            "",
            SmbEntry(name, isDirectory = false, size = 100L, mtime = 10L)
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

    private class FakeSource : FilmstripFrameSource {
        val uris = mutableListOf<String>()
        var decodeCount = 0
        var releaseCount = 0
        var destroyed = false
        var onDecode: (() -> Unit)? = null
        private val bitmap: Bitmap = mock()

        override fun decode(uri: String, tSec: Double, maxWidth: Int, maxHeight: Int): Bitmap {
            uris.add(uri)
            decodeCount++
            onDecode?.invoke()
            onDecode = null
            return bitmap
        }

        override fun releaseSession() {
            releaseCount++
        }

        override fun destroy() {
            destroyed = true
        }
    }
}
