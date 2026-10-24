package `is`.xyz.mpv.fileoperation

import `is`.xyz.mpv.archive.ArchiveConflictMode
import `is`.xyz.mpv.archive.ArchiveEntryInfo
import `is`.xyz.mpv.archive.ArchiveEntryPlan
import `is`.xyz.mpv.archive.ArchiveExecutionPayload
import `is`.xyz.mpv.archive.ArchiveTargetScope
import `is`.xyz.mpv.archive.ArchiveTargetSnapshot
import `is`.xyz.mpv.archive.ArchivePathSnapshot
import `is`.xyz.mpv.archive.ArchivePathPresence
import `is`.xyz.mpv.archive.ArchivePathPolicy
import `is`.xyz.mpv.archive.ArchiveFormat
import `is`.xyz.mpv.archive.ArchiveInspection
import `is`.xyz.mpv.archive.ArchiveVolumeSnapshot
import `is`.xyz.mpv.archive.ArchivePasswordSecret
import `is`.xyz.mpv.archive.ArchiveOperationResult
import `is`.xyz.mpv.archive.ArchiveCompressionMethod
import `is`.xyz.mpv.archive.ArchiveCompressionOptions
import `is`.xyz.mpv.archive.ArchiveCompressionPayload
import `is`.xyz.mpv.archive.ArchiveCompressionResult
import `is`.xyz.mpv.archive.ArchiveCompressionSource
import `is`.xyz.mpv.smb.SmbEntry
import `is`.xyz.mpv.smb.SmbErrorCode
import `is`.xyz.mpv.smb.SmbFileIdentity
import `is`.xyz.mpv.smb.SmbTimestamp
import `is`.xyz.mpv.smb.SmbWireFileType
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class FileOperationManagerArchiveTest {
    private fun volumeSnapshot(path: String, size: Long) = ArchiveVolumeSnapshot(
        path, SmbWireFileType.REGULAR_FILE, size,
        SmbFileIdentity(true, "0000000000000001"), "b".repeat(64),
        SmbTimestamp(false, 0L), SmbTimestamp(false, 0L)
    )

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
            listOf(ArchiveEntryInfo(0, "/Movies/movie.mkv", false, 2, 2, false, "movie.mkv")),
            2,
            2,
            listOf(volumeSnapshot("/Movies/movie.zip", 2L))
        ),
        listOf(ArchiveEntryPlan(0, "/Movies/movie.mkv", ArchiveConflictMode.CREATE)),
        targetScope(0, "/Movies/movie.mkv"),
        secret
    )

    private fun targetScope(index: Int, path: String) = ArchiveTargetScope(
        1L, "/Movies", directorySnapshot("/"), listOf(directorySnapshot("/Movies")),
        listOf(ArchiveTargetSnapshot(index, path,
            ArchivePathSnapshot(path, ArchivePathPresence.ABSENT, null)))
    )

    private fun directorySnapshot(path: String) = ArchivePathSnapshot(
        path, ArchivePathPresence.PRESENT, SmbEntry(
            name = path.substringAfterLast('/').ifEmpty { "根目录" }, isDirectory = true,
            size = 0L, mtime = 0L, fileIdentity = SmbFileIdentity(true, "0000000000000001"),
            storageIdentity = "b".repeat(64), mtimeTicks = SmbTimestamp(false, 0L),
            changeTimeTicks = SmbTimestamp(false, 0L)
        )
    )

    @Test
    fun `archive payload freezes caller lists while retaining skipped entry metadata`() {
        val volumes = mutableListOf("/Movies/movie.zip")
        val entries = mutableListOf(
            ArchiveEntryInfo(0, "/Movies/skipped.mkv", false, 2, 2, false, "skipped.mkv"),
            ArchiveEntryInfo(1, "/Movies/kept.mkv", false, 2, 2, false, "kept.mkv")
        )
        val plans = mutableListOf(
            ArchiveEntryPlan(0, "/Movies/skipped.mkv", ArchiveConflictMode.SKIP),
            ArchiveEntryPlan(1, "/Movies/kept.mkv", ArchiveConflictMode.CREATE)
        )
        val snapshots = mutableListOf(volumeSnapshot(volumes.single(), 4L))
        val expectedSnapshot = snapshots.single()
        val frozen = ArchiveExecutionPayload(
            ArchiveInspection(ArchiveFormat.ZIP, volumes.single(), volumes, entries, 4, 4,
                snapshots),
            plans,
            targetScope(1, "/Movies/kept.mkv"),
            null
        )

        volumes.clear()
        snapshots.clear()
        entries.clear()
        plans.clear()
        assertEquals(listOf("/Movies/movie.zip"), frozen.inspection.volumePaths)
        assertEquals(listOf(expectedSnapshot), frozen.inspection.volumeSnapshots)
        assertEquals(listOf(0, 1), frozen.inspection.entries.map { it.nativeIndex })
        assertEquals(listOf(ArchiveConflictMode.SKIP, ArchiveConflictMode.CREATE),
            frozen.plans.map { it.conflictMode })

        runCatching { (frozen.inspection.volumePaths as MutableList<String>).clear() }
        runCatching { (frozen.inspection.volumeSnapshots as MutableList<ArchiveVolumeSnapshot>).clear() }
        runCatching { (frozen.inspection.entries as MutableList<ArchiveEntryInfo>).clear() }
        runCatching { (frozen.plans as MutableList<ArchiveEntryPlan>).clear() }
        assertEquals(1, frozen.inspection.volumePaths.size)
        assertEquals(listOf(expectedSnapshot), frozen.inspection.volumeSnapshots)
        assertEquals(2, frozen.inspection.entries.size)
        assertEquals(2, frozen.plans.size)
    }

    private fun compressionTask(id: String = "compress-1") = FileOperationTask(
        id = id,
        type = FileOperationType.COMPRESS,
        srcRootId = 1L,
        srcPath = "/Movies/movie.mkv",
        dstRootId = 1L,
        dstPath = "/Movies/movie.7z"
    )

    @Test
    fun `acceptArchive rejects source and destination root mismatch before ownership transfer`() {
        for ((sourceRoot, destinationRoot) in listOf(2L to 1L, 1L to 2L, 2L to 2L)) {
            val repo = FakeFileOperationRepo()
            val manager = FileOperationManager(repo)
            val secret = ArchivePasswordSecret(charArrayOf('x'))
            val payload = payload(secret)
            val request = task().copy(srcRootId = sourceRoot, dstRootId = destinationRoot)
            try {
                assertFalse(manager.acceptArchive(request, payload))
                assertTrue(manager.snapshot().isEmpty())
                assertTrue(repo.archiveExtractCalls.isEmpty())
                assertFalse(secret.isCleared())
                val copy = payload.copyPasswordForNative()
                try {
                    assertTrue(copy?.contentEquals(charArrayOf('x')) == true)
                } finally {
                    copy?.fill('\u0000')
                }
            } finally {
                payload.close()
            }
        }
    }

    @Test
    fun `acceptArchive rejects archive or destination path mismatch before registration`() {
        val requests = listOf(task().copy(srcPath = "/Movies/other.zip"), task().copy(dstPath = "/Other"))
        for (request in requests) {
            val repo = FakeFileOperationRepo()
            val manager = FileOperationManager(repo)
            val secret = ArchivePasswordSecret(charArrayOf('x'))
            val payload = payload(secret)
            try {
                assertFalse(manager.acceptArchive(request, payload))
                assertTrue(manager.snapshot().isEmpty())
                assertTrue(repo.archiveExtractCalls.isEmpty())
                assertFalse(secret.isCleared())
            } finally {
                payload.close()
            }
        }
    }

    @Test
    fun `submitArchive rejects mismatched roots and paths while caller keeps secret`() = runBlocking {
        val requests = listOf(task().copy(srcRootId = 2L), task().copy(dstRootId = 2L),
            task().copy(srcRootId = 2L, dstRootId = 2L),
            task().copy(srcPath = "/Movies/other.zip"), task().copy(dstPath = "/Other"))
        for (request in requests) {
            val repo = FakeFileOperationRepo()
            val manager = FileOperationManager(repo)
            val secret = ArchivePasswordSecret(charArrayOf('x'))
            val payload = payload(secret)
            try {
                val outcome = runCatching { withTimeout(2_000) { manager.submitArchive(request, payload) } }
                val rejection = outcome.exceptionOrNull()
                assertTrue("错配必须在接收前明确拒绝，超时不算拒绝",
                    rejection !is CancellationException &&
                        (rejection is IllegalArgumentException || rejection is IllegalStateException))
                assertTrue(manager.snapshot().isEmpty())
                assertTrue(repo.archiveExtractCalls.isEmpty())
                assertFalse(secret.isCleared())
                val copy = payload.copyPasswordForNative()
                try {
                    assertTrue(copy?.contentEquals(charArrayOf('x')) == true)
                } finally {
                    copy?.fill('\u0000')
                }
            } finally {
                payload.close()
            }
        }
    }

    private fun compressionPayload(password: CharArray? = null) = ArchiveCompressionPayload(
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
        password = password
    )

    private suspend fun awaitCompressionCleanup(manager: FileOperationManager, tailId: String) {
        // 同一队列的无密码尾任务返回后，前一任务的 finally 清零已完成。
        withTimeout(2_000L) {
            manager.submitCompression(compressionTask(tailId), compressionPayload())
        }
    }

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
    fun `typed worker forwards full source skipped plan and scope while clearing owner secret`() = runBlocking {
        val repo = FakeFileOperationRepo()
        repo.archiveResult = ArchiveOperationResult(SmbErrorCode.OK, 1, 2)
        val secret = ArchivePasswordSecret(charArrayOf('x'))
        val base = payload()
        val destination = "Movies"
        val moviePath = requireNotNull(ArchivePathPolicy.normalizeEntryPath(destination, "movie.mkv"))
        val skippedPath = requireNotNull(ArchivePathPolicy.normalizeEntryPath(destination, "跳过.mkv"))
        val skipped = ArchiveEntryInfo(1, skippedPath, false, 3, 3, true, "跳过.mkv")
        val inspection = base.inspection.copy(entries = base.inspection.entries.map { it.copy(relativePath = moviePath) } + skipped,
            packedBytes = 5, totalUnpackedBytes = 5,
            volumeSnapshots = base.inspection.volumeSnapshots.map { it.copy(size = 5) })
        val plans = base.plans.map { it.copy(outputPath = moviePath) } +
            ArchiveEntryPlan(1, skipped.relativePath, ArchiveConflictMode.SKIP)
        val target = base.targetScope.targets.single()
        val scope = base.targetScope.copy(destinationDirectory = destination,
            parents = base.targetScope.parents.map { it.copy(path = it.path.trim('/')) },
            targets = listOf(target.copy(outputPath = moviePath, expected = target.expected.copy(path = moviePath))))
        val input = ArchiveExecutionPayload(inspection, plans, scope, secret)
        val manager = FileOperationManager(repo)
        manager.submitArchive(task().copy(dstPath = destination), input)
        val captured = repo.archiveExtractInputs.single()
        assertEquals(inspection, captured.inspection)
        assertEquals(plans, captured.plans)
        assertEquals(scope, captured.scope)
        assertEquals(listOf(0, 1), captured.inspection.entries.map { it.nativeIndex })
        assertEquals(listOf("movie.mkv", "跳过.mkv"), captured.inspection.entries.map { it.rawPath })
        assertEquals(listOf(ArchiveConflictMode.CREATE, ArchiveConflictMode.SKIP), captured.plans.map { it.conflictMode })
        assertEquals(listOf(0), captured.scope.targets.map { it.nativeIndex })
        assertTrue(secret.isCleared())
        assertEquals(TaskState.COMPLETED, manager.snapshot().single().state)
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

    @Test
    fun `canceling accepted archive submit waiter keeps queued password until completion`() = runBlocking {
        val backing = FakeFileOperationRepo()
        val firstEntered = CompletableDeferred<Unit>()
        val releaseFirst = CompletableDeferred<Unit>()
        backing.compressionHook = {
            firstEntered.complete(Unit)
            releaseFirst.await()
        }
        val passwordAtExecution = CompletableDeferred<Boolean>()
        val repo = object : FileOperationRepo by backing {
            override suspend fun extractArchive(
                inspection: ArchiveInspection,
                plans: List<ArchiveEntryPlan>,
                scope: ArchiveTargetScope,
                password: CharArray?,
                token: Long
            ): ArchiveOperationResult {
                passwordAtExecution.complete(password?.contentEquals(charArrayOf('x')) == true)
                return ArchiveOperationResult(SmbErrorCode.OK, 1, 2)
            }
        }
        val manager = FileOperationManager(repo)
        val firstWaiter = launch {
            manager.submitCompression(compressionTask(), compressionPayload())
        }
        withTimeout(2_000L) { firstEntered.await() }

        val secret = ArchivePasswordSecret(charArrayOf('x'))
        val queuedTask = task()
        val queuedWaiter = launch(start = CoroutineStart.UNDISPATCHED) {
            manager.submitArchive(queuedTask, payload(secret))
        }
        try {
            assertEquals(TaskState.QUEUED, queuedTask.state)
            assertEquals(2, manager.snapshot().size)
            queuedWaiter.cancelAndJoin()
            assertFalse(secret.isCleared())

            releaseFirst.complete(Unit)
            withTimeout(2_000L) {
                while (queuedTask.state == TaskState.QUEUED || queuedTask.state == TaskState.RUNNING) {
                    delay(10L)
                }
            }
            assertEquals(TaskState.COMPLETED, queuedTask.state)
            assertTrue(withTimeout(2_000L) { passwordAtExecution.await() })
            withTimeout(2_000L) {
                while (!secret.isCleared()) delay(10L)
            }
            assertTrue(secret.isCleared())
        } finally {
            releaseFirst.complete(Unit)
            queuedWaiter.cancelAndJoin()
            firstWaiter.cancelAndJoin()
        }
    }

    @Test
    fun `canceling accepted compression submit waiter keeps queued password until completion`() = runBlocking {
        val backing = FakeFileOperationRepo()
        val firstEntered = CompletableDeferred<Unit>()
        val releaseFirst = CompletableDeferred<Unit>()
        val queuedPayload = compressionPayload(charArrayOf('p'))
        val actualPayload = CompletableDeferred<ArchiveCompressionPayload>()
        val passwordAtExecution = CompletableDeferred<Boolean>()
        backing.compressionHook = {
            if (backing.compressionCalls.size == 1) {
                firstEntered.complete(Unit)
                releaseFirst.await()
            }
        }
        val repo = object : FileOperationRepo by backing {
            override suspend fun compressArchive(
                payload: ArchiveCompressionPayload,
                token: Long,
                isCanceled: () -> Boolean
            ): ArchiveCompressionResult {
                if (backing.compressionCalls.isNotEmpty()) {
                    actualPayload.complete(payload)
                    val password = payload.copyPasswordForNative()
                    try {
                        passwordAtExecution.complete(password?.contentEquals(charArrayOf('p')) == true)
                    } finally {
                        password?.fill('\u0000')
                    }
                }
                return backing.compressArchive(payload, token, isCanceled)
            }
        }
        val manager = FileOperationManager(repo)
        val firstWaiter = launch {
            manager.submitCompression(compressionTask(), compressionPayload())
        }
        withTimeout(2_000L) { firstEntered.await() }

        val queuedTask = compressionTask("compress-2")
        val queuedWaiter = launch(start = CoroutineStart.UNDISPATCHED) {
            manager.submitCompression(queuedTask, queuedPayload)
        }
        try {
            assertEquals(TaskState.QUEUED, queuedTask.state)
            assertEquals(2, manager.snapshot().size)
            queuedWaiter.cancelAndJoin()
            val password = queuedPayload.copyPasswordForNative()
            try {
                assertTrue(password?.contentEquals(charArrayOf('p')) == true)
            } finally {
                password?.fill('\u0000')
            }

            releaseFirst.complete(Unit)
            withTimeout(2_000L) {
                while (queuedTask.state == TaskState.QUEUED || queuedTask.state == TaskState.RUNNING) {
                    delay(10L)
                }
            }
            assertEquals(TaskState.COMPLETED, queuedTask.state)
            assertSame(queuedPayload, withTimeout(2_000L) { actualPayload.await() })
            assertTrue(withTimeout(2_000L) { passwordAtExecution.await() })
            awaitCompressionCleanup(manager, "compress-tail")
            assertNull(queuedPayload.copyPasswordForNative())
        } finally {
            releaseFirst.complete(Unit)
            queuedWaiter.cancelAndJoin()
            firstWaiter.cancelAndJoin()
        }
    }

    @Test
    fun `synchronous acceptance returns while archive and compression remain queued`() = runBlocking {
        val backing = FakeFileOperationRepo()
        val firstEntered = CompletableDeferred<Unit>()
        val releaseFirst = CompletableDeferred<Unit>()
        backing.compressionHook = {
            if (backing.compressionCalls.size == 1) {
                firstEntered.complete(Unit)
                releaseFirst.await()
            }
        }
        val archivePasswordAtExecution = CompletableDeferred<Boolean>()
        val archiveCalls = AtomicInteger()
        val actualCompressionPayload = CompletableDeferred<ArchiveCompressionPayload>()
        val repo = object : FileOperationRepo by backing {
            override suspend fun extractArchive(
                inspection: ArchiveInspection,
                plans: List<ArchiveEntryPlan>,
                scope: ArchiveTargetScope,
                password: CharArray?,
                token: Long
            ): ArchiveOperationResult {
                archiveCalls.incrementAndGet()
                archivePasswordAtExecution.complete(password?.contentEquals(charArrayOf('a')) == true)
                return ArchiveOperationResult(SmbErrorCode.OK, 1, 2)
            }

            override suspend fun compressArchive(
                payload: ArchiveCompressionPayload,
                token: Long,
                isCanceled: () -> Boolean
            ): ArchiveCompressionResult {
                if (backing.compressionCalls.isNotEmpty()) actualCompressionPayload.complete(payload)
                return backing.compressArchive(payload, token, isCanceled)
            }
        }
        val manager = FileOperationManager(repo)
        val firstWaiter = launch {
            manager.submitCompression(compressionTask(), compressionPayload())
        }
        withTimeout(2_000L) { firstEntered.await() }

        val secret = ArchivePasswordSecret(charArrayOf('a'))
        val archiveTask = task()
        val archivePayload = payload(secret)
        val queuedCompressionTask = compressionTask("compress-2")
        val queuedCompressionPayload = compressionPayload(charArrayOf('p'))
        try {
            assertTrue(manager.acceptArchive(archiveTask, archivePayload))
            assertTrue(manager.acceptArchive(task(), archivePayload))
            assertTrue(manager.acceptCompression(queuedCompressionTask, queuedCompressionPayload))
            assertEquals(TaskState.QUEUED, archiveTask.state)
            assertEquals(TaskState.QUEUED, queuedCompressionTask.state)
            assertEquals(1, manager.snapshot().count { it.id == archiveTask.id })
            assertEquals(1, manager.snapshot().count { it.id == queuedCompressionTask.id })
            assertFalse(secret.isCleared())

            releaseFirst.complete(Unit)
            withTimeout(2_000L) {
                while (archiveTask.state == TaskState.QUEUED || archiveTask.state == TaskState.RUNNING ||
                    queuedCompressionTask.state == TaskState.QUEUED || queuedCompressionTask.state == TaskState.RUNNING
                ) delay(10L)
            }
            assertEquals(TaskState.COMPLETED, archiveTask.state)
            assertEquals(TaskState.COMPLETED, queuedCompressionTask.state)
            assertTrue(withTimeout(2_000L) { archivePasswordAtExecution.await() })
            assertEquals(1, archiveCalls.get())
            assertSame(queuedCompressionPayload, withTimeout(2_000L) { actualCompressionPayload.await() })
            awaitCompressionCleanup(manager, "compress-tail")
            assertTrue(secret.isCleared())
            assertNull(queuedCompressionPayload.copyPasswordForNative())
        } finally {
            releaseFirst.complete(Unit)
            firstWaiter.cancelAndJoin()
        }
    }

    @Test
    fun `canceled submit before acceptance leaves payload with caller`() = runBlocking {
        val manager = FileOperationManager(FakeFileOperationRepo())
        val archiveSecret = ArchivePasswordSecret(charArrayOf('a'))
        val archiveTask = task()
        val queuedCompressionTask = compressionTask()
        val queuedCompressionPayload = compressionPayload(charArrayOf('p'))
        try {
            val archiveWaiter = launch(start = CoroutineStart.UNDISPATCHED) {
                coroutineContext.cancel()
                manager.submitArchive(archiveTask, payload(archiveSecret))
            }
            val compressionWaiter = launch(start = CoroutineStart.UNDISPATCHED) {
                coroutineContext.cancel()
                manager.submitCompression(queuedCompressionTask, queuedCompressionPayload)
            }
            archiveWaiter.join()
            compressionWaiter.join()

            assertTrue(manager.snapshot().isEmpty())
            assertEquals(TaskState.QUEUED, archiveTask.state)
            assertEquals(TaskState.QUEUED, queuedCompressionTask.state)
            assertFalse(archiveSecret.isCleared())
            val password = queuedCompressionPayload.copyPasswordForNative()
            try {
                assertTrue(password?.contentEquals(charArrayOf('p')) == true)
            } finally {
                password?.fill('\u0000')
            }
        } finally {
            archiveSecret.clear()
            queuedCompressionPayload.close()
        }
    }

    @Test
    fun `duplicate task id rejects new payload without damaging accepted task`() = runBlocking {
        val repo = FakeFileOperationRepo()
        val firstEntered = CompletableDeferred<Unit>()
        val releaseFirst = CompletableDeferred<Unit>()
        repo.compressionHook = {
            firstEntered.complete(Unit)
            releaseFirst.await()
        }
        val manager = FileOperationManager(repo)
        val acceptedTask = compressionTask()
        val acceptedPayload = compressionPayload(charArrayOf('a'))
        val firstWaiter = launch {
            manager.submitCompression(acceptedTask, acceptedPayload)
        }
        withTimeout(2_000L) { firstEntered.await() }

        val rejectedPayload = compressionPayload(charArrayOf('b'))
        try {
            assertFalse(manager.acceptCompression(compressionTask(), rejectedPayload))
            assertSame(acceptedTask, manager.snapshot().single())
            val acceptedPassword = acceptedPayload.copyPasswordForNative()
            val rejectedPassword = rejectedPayload.copyPasswordForNative()
            try {
                assertTrue(acceptedPassword?.contentEquals(charArrayOf('a')) == true)
                assertTrue(rejectedPassword?.contentEquals(charArrayOf('b')) == true)
            } finally {
                acceptedPassword?.fill('\u0000')
                rejectedPassword?.fill('\u0000')
            }
            rejectedPayload.close()
            assertNull(rejectedPayload.copyPasswordForNative())

            releaseFirst.complete(Unit)
            withTimeout(2_000L) {
                while (acceptedTask.state == TaskState.RUNNING) delay(10L)
            }
            assertEquals(TaskState.COMPLETED, acceptedTask.state)
            assertEquals(1, repo.compressionCalls.size)
            awaitCompressionCleanup(manager, "compress-tail")
            assertNull(acceptedPayload.copyPasswordForNative())
        } finally {
            rejectedPayload.close()
            releaseFirst.complete(Unit)
            firstWaiter.cancelAndJoin()
        }
    }

    @Test
    fun `same queued payload retry is acknowledged once and executes once`() = runBlocking {
        val backing = FakeFileOperationRepo()
        val firstEntered = CompletableDeferred<Unit>()
        val releaseFirst = CompletableDeferred<Unit>()
        backing.compressionHook = {
            if (backing.compressionCalls.size == 1) {
                firstEntered.complete(Unit)
                releaseFirst.await()
            }
        }
        val acceptedPayload = compressionPayload(charArrayOf('p'))
        val passwordAtExecution = CompletableDeferred<Boolean>()
        val repo = object : FileOperationRepo by backing {
            override suspend fun compressArchive(
                payload: ArchiveCompressionPayload,
                token: Long,
                isCanceled: () -> Boolean
            ): ArchiveCompressionResult {
                if (backing.compressionCalls.isNotEmpty()) {
                    val password = payload.copyPasswordForNative()
                    try {
                        passwordAtExecution.complete(
                            payload === acceptedPayload && password?.contentEquals(charArrayOf('p')) == true
                        )
                    } finally {
                        password?.fill('\u0000')
                    }
                }
                return backing.compressArchive(payload, token, isCanceled)
            }
        }
        val queuedNotices = mutableListOf<TaskState>()
        val listener = object : FileOperationManager.ManagerListener {
            override fun onTaskUpdated(task: FileOperationTask) {
                if (task.id == "compress-2" && task.state == TaskState.QUEUED) {
                    queuedNotices.add(task.state)
                }
            }

            override fun onConflict(task: FileOperationTask, srcPath: String, dstPath: String) = Unit
        }
        val manager = FileOperationManager(repo, listener)
        val firstWaiter = launch {
            manager.submitCompression(compressionTask(), compressionPayload())
        }
        withTimeout(2_000L) { firstEntered.await() }

        val queuedTask = compressionTask("compress-2")
        try {
            assertTrue(manager.acceptCompression(queuedTask, acceptedPayload))
            assertTrue(manager.acceptCompression(compressionTask("compress-2"), acceptedPayload))
            assertEquals(TaskState.QUEUED, queuedTask.state)
            assertEquals(1, manager.snapshot().count { it.id == queuedTask.id })
            assertEquals(1, queuedNotices.size)
            val reused = runCatching {
                manager.acceptCompression(compressionTask("compress-3"), acceptedPayload)
            }
            assertTrue(reused.exceptionOrNull() is IllegalArgumentException)
            assertEquals(2, manager.snapshot().size)

            releaseFirst.complete(Unit)
            withTimeout(2_000L) {
                while (queuedTask.state == TaskState.QUEUED || queuedTask.state == TaskState.RUNNING) {
                    delay(10L)
                }
            }
            assertEquals(TaskState.COMPLETED, queuedTask.state)
            assertTrue(withTimeout(2_000L) { passwordAtExecution.await() })
            assertEquals(2, backing.compressionCalls.size)
            awaitCompressionCleanup(manager, "compress-tail")
            assertNull(acceptedPayload.copyPasswordForNative())
        } finally {
            releaseFirst.complete(Unit)
            firstWaiter.cancelAndJoin()
        }
    }

    @Test
    fun `throwing listeners do not lose acceptance or stop later tasks`() = runBlocking {
        val repo = FakeFileOperationRepo()
        val throwing = object : FileOperationManager.ManagerListener {
            override fun onTaskUpdated(task: FileOperationTask) {
                throw IllegalStateException("监听器失败")
            }

            override fun onConflict(task: FileOperationTask, srcPath: String, dstPath: String) {
                throw IllegalStateException("监听器失败")
            }
        }
        val manager = FileOperationManager(repo, throwing)
        manager.addListener(throwing)
        val secret = ArchivePasswordSecret(charArrayOf('x'))
        val archiveTask = task()
        val nextCompressionTask = compressionTask()
        val nextCompressionPayload = compressionPayload(charArrayOf('p'))

        assertTrue(manager.acceptArchive(archiveTask, payload(secret)))
        withTimeout(2_000L) {
            while (archiveTask.state == TaskState.QUEUED || archiveTask.state == TaskState.RUNNING ||
                !secret.isCleared()
            ) delay(10L)
        }
        assertEquals(TaskState.COMPLETED, archiveTask.state)
        assertTrue(secret.isCleared())

        assertTrue(manager.acceptCompression(nextCompressionTask, nextCompressionPayload))
        withTimeout(2_000L) {
            while (nextCompressionTask.state == TaskState.QUEUED || nextCompressionTask.state == TaskState.RUNNING) {
                delay(10L)
            }
        }
        assertEquals(TaskState.COMPLETED, nextCompressionTask.state)
        assertEquals(1, repo.archiveExtractCalls.size)
        assertEquals(1, repo.compressionCalls.size)
        awaitCompressionCleanup(manager, "compress-tail")
        assertNull(nextCompressionPayload.copyPasswordForNative())
    }
}
