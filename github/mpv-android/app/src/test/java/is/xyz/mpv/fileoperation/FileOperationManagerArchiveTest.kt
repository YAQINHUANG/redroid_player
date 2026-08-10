package `is`.xyz.mpv.fileoperation

import `is`.xyz.mpv.archive.ArchiveConflictMode
import `is`.xyz.mpv.archive.ArchiveEntryInfo
import `is`.xyz.mpv.archive.ArchiveEntryPlan
import `is`.xyz.mpv.archive.ArchiveExecutionPayload
import `is`.xyz.mpv.archive.ArchiveFormat
import `is`.xyz.mpv.archive.ArchiveInspection
import `is`.xyz.mpv.archive.ArchivePasswordSecret
import `is`.xyz.mpv.archive.ArchiveOperationResult
import `is`.xyz.mpv.archive.ArchiveCompressionMethod
import `is`.xyz.mpv.archive.ArchiveCompressionOptions
import `is`.xyz.mpv.archive.ArchiveCompressionPayload
import `is`.xyz.mpv.archive.ArchiveCompressionResult
import `is`.xyz.mpv.archive.ArchiveCompressionSource
import `is`.xyz.mpv.smb.SmbEntry
import `is`.xyz.mpv.smb.SmbErrorCode
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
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

    private fun compressionTask() = FileOperationTask(
        id = "compress-1",
        type = FileOperationType.COMPRESS,
        srcRootId = 1L,
        srcPath = "/Movies/movie.mkv",
        dstRootId = 1L,
        dstPath = "/Movies/movie.7z"
    )

    private fun compressionPayload() = ArchiveCompressionPayload(
        options = ArchiveCompressionOptions(
            currentDirectory = "/Movies",
            outputName = "movie.7z",
            method = ArchiveCompressionMethod.COPY,
            overwrite = true
        ),
        rootId = 1L,
        sources = listOf(
            ArchiveCompressionSource(
                rootId = 1L,
                path = "/Movies/movie.mkv",
                entry = SmbEntry("movie.mkv", false, 2L, 0L)
            )
        ),
        password = null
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

    @Test
    fun `archive invalid request must not be reported as a manifest error`() = runBlocking {
        val repo = FakeFileOperationRepo()
        repo.archiveResult = ArchiveOperationResult(code = 106)
        val manager = FileOperationManager(repo)
        val task = task()

        manager.submitArchive(task, payload())

        assertEquals(TaskState.FAILED, task.state)
        assertEquals("INVALID_REQUEST", task.error)
    }

    @Test
    fun `committed compression cleanup warning is completed and preserves residual paths`() = runBlocking {
        val repo = FakeFileOperationRepo()
        repo.compressionResult = ArchiveCompressionResult(
            code = SmbErrorCode.NETWORK,
            committed = true,
            bytesWritten = 2L,
            outputPaths = listOf("/Movies/movie.7z"),
            residualPaths = listOf("/Movies/.movie.7z.bak")
        )
        val manager = FileOperationManager(repo)
        val task = compressionTask()

        manager.submitCompression(task, compressionPayload())

        assertEquals(TaskState.COMPLETED, task.state)
        assertEquals(listOf("/Movies/.movie.7z.bak"), task.residualPaths)
        assertEquals(listOf(1L), repo.compressionCalls)
    }

    @Test
    fun `committed compression post commit error without residual is still a warning`() = runBlocking {
        val repo = FakeFileOperationRepo()
        repo.compressionResult = ArchiveCompressionResult(
            code = SmbErrorCode.TIMEOUT,
            committed = true,
            bytesWritten = 2L
        )
        val manager = FileOperationManager(repo)
        val task = compressionTask()

        manager.submitCompression(task, compressionPayload())

        assertEquals(TaskState.COMPLETED, task.state)
        assertEquals("COMPLETED_WARNING:TIMEOUT", task.error)
    }

    @Test
    fun `compression publishes live native progress while running`() = runBlocking {
        val repo = FakeFileOperationRepo()
        repo.currentArchiveProgress = 1L
        repo.currentArchiveTotal = 2L
        repo.compressionResult = ArchiveCompressionResult(SmbErrorCode.OK, true, 2L)
        val release = CompletableDeferred<Unit>()
        repo.compressionHook = { release.await() }
        val manager = FileOperationManager(repo)
        val task = compressionTask()

        val submit = launch { manager.submitCompression(task, compressionPayload()) }
        withTimeout(2_000L) {
            while (task.transferredBytes != 1L) delay(20L)
        }
        assertEquals(TaskState.RUNNING, task.state)
        assertEquals(2L, task.totalBytes)

        release.complete(Unit)
        submit.join()
        assertEquals(TaskState.COMPLETED, task.state)
    }
}
