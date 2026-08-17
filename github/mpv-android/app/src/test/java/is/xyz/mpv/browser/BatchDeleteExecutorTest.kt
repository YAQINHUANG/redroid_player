package `is`.xyz.mpv.browser

import `is`.xyz.mpv.smb.SmbErrorCode
import `is`.xyz.mpv.trash.DeleteMode
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class BatchDeleteExecutorTest {

    @Test
    fun `批量执行使用确认时冻结的删除策略和回收路径`() = runBlocking {
        val received = mutableListOf<BatchDeleteTarget>()
        val executor = BatchDeleteExecutor { target ->
            received += target
            SmbErrorCode.OK
        }
        val target = BatchDeleteTarget(
            rootId = 7L,
            fullPath = "dir/a.mp4",
            isDirectory = false,
            displayName = "a.mp4",
            deleteMode = DeleteMode.RECYCLABLE,
            trashRelativePath = ".trash"
        )

        assertEquals(1, executor.execute(listOf(target)).successCount)
        assertEquals(target, received.single())
    }

    @Test
    fun `一个目标失败不阻止后续目标删除`() = runBlocking {
        val calls = mutableListOf<String>()
        val executor = BatchDeleteExecutor { _, path, _ ->
            calls += path
            if (path.endsWith("b.mp4")) SmbErrorCode.PERMISSION_DENIED else SmbErrorCode.OK
        }
        val targets = listOf("a.mp4", "b.mp4", "c.mp4").map { name ->
            BatchDeleteTarget(
                rootId = 7L,
                fullPath = "dir/$name",
                isDirectory = false,
                displayName = name,
                deleteMode = DeleteMode.PERMANENT,
                trashRelativePath = null,
            )
        }

        val result = executor.execute(targets)

        assertEquals(listOf("dir/a.mp4", "dir/b.mp4", "dir/c.mp4"), calls)
        assertEquals(2, result.successCount)
        assertEquals(1, result.failed.size)
        assertEquals("b.mp4", result.failed.single().target.displayName)
        assertEquals(SmbErrorCode.PERMISSION_DENIED, result.failed.single().code)
    }

    @Test
    fun `一个目标抛异常时记为未知错误并继续删除`() = runBlocking {
        val calls = mutableListOf<String>()
        val executor = BatchDeleteExecutor { _, path, _ ->
            calls += path
            if (path.endsWith("b.mp4")) error("network callback failed")
            SmbErrorCode.OK
        }
        val targets = listOf("a.mp4", "b.mp4", "c.mp4").map { name ->
            BatchDeleteTarget(
                rootId = 7L,
                fullPath = "dir/$name",
                isDirectory = false,
                displayName = name,
                deleteMode = DeleteMode.PERMANENT,
                trashRelativePath = null,
            )
        }

        val result = executor.execute(targets)

        assertEquals(listOf("dir/a.mp4", "dir/b.mp4", "dir/c.mp4"), calls)
        assertEquals(2, result.successCount)
        assertEquals(SmbErrorCode.UNKNOWN, result.failed.single().code)
    }
}
