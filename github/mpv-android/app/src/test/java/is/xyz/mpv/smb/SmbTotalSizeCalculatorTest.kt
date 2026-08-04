package `is`.xyz.mpv.smb

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SmbTotalSizeCalculatorTest {

    @Test
    fun `文件夹递归累计所有文件大小且不使用目录自身大小`() = runBlocking {
        val directories = mapOf(
            "/Movies" to listOf(
                SmbEntry("cover.jpg", isDirectory = false, size = 2L, mtime = 0L),
                SmbEntry("Season 1", isDirectory = true, size = 999L, mtime = 0L)
            ),
            "/Movies/Season 1" to listOf(
                SmbEntry("episode.mkv", isDirectory = false, size = 5L, mtime = 0L)
            )
        )
        val calls = mutableListOf<String>()
        val calculator = SmbTotalSizeCalculator(
            listDir = { path ->
                calls += path
                directories[path]
            },
            stat = { null }
        )

        assertEquals(7L, calculator.calculate("/Movies", isDir = true))
        assertEquals(listOf("/Movies", "/Movies/Season 1"), calls)
    }

    @Test
    fun `文件总大小使用最新属性`() = runBlocking {
        val calculator = SmbTotalSizeCalculator(
            listDir = { error("文件不应列目录") },
            stat = { SmbEntry("movie.mkv", isDirectory = false, size = 123456L, mtime = 0L) }
        )

        assertEquals(123456L, calculator.calculate("/Movies/movie.mkv", isDir = false))
    }

    @Test
    fun `任一目录读取失败时总大小为未知`() = runBlocking {
        val calculator = SmbTotalSizeCalculator(
            listDir = { null },
            stat = { null }
        )

        assertNull(calculator.calculate("/Movies", isDir = true))
    }

    @Test
    fun `目录读取异常时总大小为未知`() = runBlocking {
        val calculator = SmbTotalSizeCalculator(
            listDir = { error("SMB connection failed") },
            stat = { null }
        )

        assertNull(calculator.calculate("/Movies", isDir = true))
    }

    @Test
    fun `文件属性读取异常时总大小为未知`() = runBlocking {
        val calculator = SmbTotalSizeCalculator(
            listDir = { error("文件不应列目录") },
            stat = { error("SMB stat failed") }
        )

        assertNull(calculator.calculate("/Movies/movie.mkv", isDir = false))
    }

    @Test
    fun `取消异常继续向上传播`() = runBlocking {
        val calculator = SmbTotalSizeCalculator(
            listDir = { throw CancellationException("cancelled") },
            stat = { null }
        )

        var canceled = false
        try {
            calculator.calculate("/Movies", isDir = true)
        } catch (_: CancellationException) {
            canceled = true
        }
        assertTrue(canceled)
    }

    @Test
    fun `不安全子路径或非法文件大小不返回伪造总和`() = runBlocking {
        val unsafePathCalculator = SmbTotalSizeCalculator(
            listDir = {
                listOf(SmbEntry("../escape", isDirectory = false, size = 1L, mtime = 0L))
            },
            stat = { null }
        )
        val negativeSizeCalculator = SmbTotalSizeCalculator(
            listDir = { listOf(SmbEntry("bad.bin", isDirectory = false, size = -1L, mtime = 0L)) },
            stat = { null }
        )

        assertNull(unsafePathCalculator.calculate("/Movies", isDir = true))
        assertNull(negativeSizeCalculator.calculate("/Movies", isDir = true))
    }

    @Test
    fun `非法目录项名称不返回伪造总和`() = runBlocking {
        val calculator = SmbTotalSizeCalculator(
            listDir = {
                listOf(SmbEntry("nested/file.mkv", isDirectory = false, size = 1L, mtime = 0L))
            },
            stat = { null }
        )

        assertNull(calculator.calculate("/Movies", isDir = true))
    }

    @Test
    fun `总大小溢出时返回未知`() = runBlocking {
        val calculator = SmbTotalSizeCalculator(
            listDir = {
                listOf(
                    SmbEntry("a.bin", isDirectory = false, size = Long.MAX_VALUE, mtime = 0L),
                    SmbEntry("b.bin", isDirectory = false, size = 1L, mtime = 0L)
                )
            },
            stat = { null }
        )

        assertNull(calculator.calculate("/Movies", isDir = true))
    }
}
