package `is`.xyz.mpv.fileoperation

import `is`.xyz.mpv.archive.ArchiveConflictMode
import `is`.xyz.mpv.archive.ArchiveEntryInfo
import `is`.xyz.mpv.archive.ArchiveEntryPlan
import `is`.xyz.mpv.archive.ArchiveExecutionPayload
import `is`.xyz.mpv.archive.ArchiveFormat
import `is`.xyz.mpv.archive.ArchiveInspection
import `is`.xyz.mpv.archive.ArchivePasswordSecret
import `is`.xyz.mpv.archive.ArchiveOperationResult
import `is`.xyz.mpv.smb.SmbErrorCode
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FileOperationManagerArchiveTest {
    private fun task() = FileOperationTask(
        id = "extract-1",
        type = FileOperationType.EXTRACT,
        srcRootId = 1L,
        srcPath = "/Movies/movie.zip",
        dstRootId = 1L,
        dstPath = "/Movies"
    )

    private fun payload(secret: ArchivePasswordSecret? = null) = ArchiveExecutionPayload(
        ArchiveInspection(
            ArchiveFormat.ZIP,
            "/Movies/movie.zip",
            listOf("/Movies/movie.zip"),
            listOf(ArchiveEntryInfo(0, "/Movies/movie.mkv", false, 2, 2, false)),
            2,
            2
        ),
        listOf(ArchiveEntryPlan(0, "/Movies/movie.mkv", ArchiveConflictMode.CREATE)),
        secret
    )

    @Test
    fun `extract task invokes archive once and clears secret on completion`() = runBlocking {
        val repo = FakeFileOperationRepo()
        repo.archiveResult = ArchiveOperationResult(SmbErrorCode.OK, 1, 2)
        val secret = ArchivePasswordSecret(charArrayOf('x'))
        val manager = FileOperationManager(repo)
        manager.submitArchive(task(), payload(secret))
        assertEquals(TaskState.COMPLETED, manager.snapshot().single().state)
        assertEquals(listOf(1L), repo.archiveExtractCalls)
        assertTrue(secret.isCleared())
    }

    @Test
    fun `extract failure preserves residual paths and failed state`() = runBlocking {
        val repo = FakeFileOperationRepo()
        repo.archiveResult = ArchiveOperationResult(
            code = SmbErrorCode.NETWORK,
            committedItems = 1,
            committedBytes = 2,
            residualPaths = listOf("/Movies/.movie.mkv.tmp")
        )
        val manager = FileOperationManager(repo)
        val task = task()
        manager.submitArchive(task, payload())
        assertEquals(TaskState.FAILED, task.state)
        assertEquals(listOf("/Movies/.movie.mkv.tmp"), task.residualPaths)
    }
}
