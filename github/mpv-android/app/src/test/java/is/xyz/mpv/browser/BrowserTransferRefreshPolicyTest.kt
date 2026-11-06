package `is`.xyz.mpv.browser

import `is`.xyz.mpv.fileoperation.FileOperationTask
import `is`.xyz.mpv.fileoperation.FileOperationType
import `is`.xyz.mpv.fileoperation.TaskState
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserTransferRefreshPolicyTest {

    @Test
    fun `extract terminal states refresh the destination directory once`() {
        for (state in listOf(TaskState.COMPLETED, TaskState.FAILED, TaskState.CANCELED)) {
            val task = task(
                type = FileOperationType.EXTRACT,
                srcRootId = 1L,
                srcPath = "source/archive.zip",
                dstRootId = 2L,
                dstPath = "/Movies/extract/",
                state = state
            )

            assertTrue("解压终态必须刷新当前目标目录：$state",
                BrowserTransferRefreshPolicy.shouldRefresh(
                    previousState = TaskState.RUNNING,
                    task = task,
                    currentRootId = 2L,
                    currentPath = "Movies/extract"
                ))
            assertFalse("同一终态通知不得重复刷新：$state",
                BrowserTransferRefreshPolicy.shouldRefresh(
                    previousState = state,
                    task = task,
                    currentRootId = 2L,
                    currentPath = "Movies/extract"
                ))
        }
    }

    @Test
    fun `extract completion preserves destination parent refresh`() {
        val task = task(
            type = FileOperationType.EXTRACT,
            srcRootId = 1L,
            srcPath = "source/archive.zip",
            dstRootId = 2L,
            dstPath = "/Movies/extract/",
            state = TaskState.COMPLETED
        )

        assertTrue(BrowserTransferRefreshPolicy.shouldRefresh(
            previousState = TaskState.RUNNING,
            task = task,
            currentRootId = 2L,
            currentPath = "/Movies/"
        ))
    }

    @Test
    fun `extract completion does not refresh another directory or root`() {
        val task = task(
            type = FileOperationType.EXTRACT,
            srcRootId = 1L,
            srcPath = "source/archive.zip",
            dstRootId = 2L,
            dstPath = "/Movies/extract/",
            state = TaskState.COMPLETED
        )

        assertFalse(BrowserTransferRefreshPolicy.shouldRefresh(
            previousState = TaskState.RUNNING,
            task = task,
            currentRootId = 2L,
            currentPath = "Other"
        ))
        assertFalse(BrowserTransferRefreshPolicy.shouldRefresh(
            previousState = TaskState.RUNNING,
            task = task,
            currentRootId = 1L,
            currentPath = "Movies/extract"
        ))
    }

    @Test
    fun `copy completion refreshes its current destination folder`() {
        val task = task(
            type = FileOperationType.COPY,
            srcRootId = 1L,
            srcPath = "source/video.mp4",
            dstRootId = 2L,
            dstPath = "Movies/video.mp4",
            state = TaskState.COMPLETED
        )

        assertTrue(
            BrowserTransferRefreshPolicy.shouldRefresh(
                previousState = TaskState.RUNNING,
                task = task,
                currentRootId = 2L,
                currentPath = "Movies"
            )
        )
    }

    @Test
    fun `copy completion does not refresh an unrelated folder`() {
        val task = task(
            type = FileOperationType.COPY,
            srcRootId = 1L,
            srcPath = "source/video.mp4",
            dstRootId = 2L,
            dstPath = "Movies/video.mp4",
            state = TaskState.COMPLETED
        )

        assertFalse(
            BrowserTransferRefreshPolicy.shouldRefresh(
                previousState = TaskState.RUNNING,
                task = task,
                currentRootId = 2L,
                currentPath = "Other"
            )
        )
    }

    @Test
    fun `copy completion refreshes the root folder`() {
        val task = task(
            type = FileOperationType.COPY,
            srcRootId = 1L,
            srcPath = "source/video.mp4",
            dstRootId = 2L,
            dstPath = "video.mp4",
            state = TaskState.COMPLETED
        )

        assertTrue(
            BrowserTransferRefreshPolicy.shouldRefresh(
                previousState = null,
                task = task,
                currentRootId = 2L,
                currentPath = "/"
            )
        )
    }

    @Test
    fun `move completion refreshes both source and destination folders`() {
        val task = task(
            type = FileOperationType.MOVE,
            srcRootId = 2L,
            srcPath = "/Movies/video.mp4",
            dstRootId = 2L,
            dstPath = "/Archive/video.mp4",
            state = TaskState.COMPLETED
        )

        assertTrue(
            BrowserTransferRefreshPolicy.shouldRefresh(
                previousState = TaskState.RUNNING,
                task = task,
                currentRootId = 2L,
                currentPath = "Movies/"
            )
        )
        assertTrue(
            BrowserTransferRefreshPolicy.shouldRefresh(
                previousState = TaskState.RUNNING,
                task = task,
                currentRootId = 2L,
                currentPath = "/Archive/"
            )
        )
    }

    @Test
    fun `different root does not refresh matching path`() {
        val task = task(
            type = FileOperationType.COPY,
            srcRootId = 1L,
            srcPath = "source/video.mp4",
            dstRootId = 2L,
            dstPath = "Movies/video.mp4",
            state = TaskState.COMPLETED
        )

        assertFalse(
            BrowserTransferRefreshPolicy.shouldRefresh(
                previousState = TaskState.RUNNING,
                task = task,
                currentRootId = 1L,
                currentPath = "Movies"
            )
        )
    }

    @Test
    fun `terminal notification does not refresh twice`() {
        val task = task(
            type = FileOperationType.COPY,
            srcRootId = 1L,
            srcPath = "source/video.mp4",
            dstRootId = 2L,
            dstPath = "Movies/video.mp4",
            state = TaskState.COMPLETED
        )

        assertFalse(
            BrowserTransferRefreshPolicy.shouldRefresh(
                previousState = TaskState.COMPLETED,
                task = task,
                currentRootId = 2L,
                currentPath = "Movies"
            )
        )
    }

    @Test
    fun `failed and canceled terminal states also refresh affected folder`() {
        val failed = task(
            type = FileOperationType.COPY,
            srcRootId = 1L,
            srcPath = "source/video.mp4",
            dstRootId = 2L,
            dstPath = "Movies/video.mp4",
            state = TaskState.FAILED
        )
        val canceled = task(
            type = FileOperationType.MOVE,
            srcRootId = 2L,
            srcPath = "Movies/video.mp4",
            dstRootId = 3L,
            dstPath = "Archive/video.mp4",
            state = TaskState.CANCELED
        )

        assertTrue(
            BrowserTransferRefreshPolicy.shouldRefresh(
                previousState = TaskState.RUNNING,
                task = failed,
                currentRootId = 2L,
                currentPath = "Movies"
            )
        )
        assertTrue(
            BrowserTransferRefreshPolicy.shouldRefresh(
                previousState = TaskState.AWAITING_CONFLICT,
                task = canceled,
                currentRootId = 2L,
                currentPath = "Movies"
            )
        )
    }

    private fun task(
        type: FileOperationType,
        srcRootId: Long,
        srcPath: String,
        dstRootId: Long,
        dstPath: String,
        state: TaskState
    ) = FileOperationTask(
        id = "test-task",
        type = type,
        srcRootId = srcRootId,
        srcPath = srcPath,
        dstRootId = dstRootId,
        dstPath = dstPath,
        state = state
    )
}
