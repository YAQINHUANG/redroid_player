package `is`.xyz.mpv.fileoperation

import `is`.xyz.mpv.smb.SmbEntry
import `is`.xyz.mpv.smb.SmbErrorCode
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

/**
 * FileOperationManager 单元测试。
 *
 * 验收点（对应计划 §4-D）：
 * - 1. COPY 单文件 → 委托 copyFile + COMPLETED
 * - 2. MOVE 同根 → 用 rename 不调 copyFile
 * - 3. MOVE 跨根 → copyFile + 删源（unlink + rmdir）
 * - 4. COPY 目录递归 → mkdir + 逐文件 copyFile
 * - 5. 目录递归 depth>MAX_DEPTH → FAILED
 * - 6. 取消（AWAITING_CONFLICT 状态） → CANCELED
 * - 7. 冲突无 applyToAll → 挂起 + onConflict
 * - 8. 冲突 applyToAll OVERWRITE → 自动覆盖不挂起
 * - 9. MOVE 文件正在播放 → FILE_IN_USE
 * - 10. MOVE 目录含播放文件 → FILE_IN_USE
 * - 11. copyFile 网络错误 → FAILED 不重试
 * - 12. 目录 total 累加（单次 listDir 入队）
 */
class FileOperationManagerTest {

    private fun newTask(
        type: FileOperationType = FileOperationType.COPY,
        srcRootId: Long = 1L,
        srcPath: String = "/Movies/a.mkv",
        dstRootId: Long = 1L,
        dstPath: String = "/TV/a.mkv",
        isDir: Boolean = false
    ): FileOperationTask = FileOperationTask(
        id = "t1",
        type = type,
        srcRootId = srcRootId,
        srcPath = srcPath,
        dstRootId = dstRootId,
        dstPath = dstPath,
        isDir = isDir
    )

    private class RecordingListener : FileOperationManager.ManagerListener {
        val updates = mutableListOf<FileOperationTask>()
        val updateStates = mutableListOf<TaskState>()
        val conflicts = mutableListOf<Triple<FileOperationTask, String, String>>()

        override fun onConflict(task: FileOperationTask, srcPath: String, dstPath: String) {
            conflicts.add(Triple(task, srcPath, dstPath))
        }

        override fun onTaskUpdated(task: FileOperationTask) {
            updates.add(task)
            updateStates.add(task.state)
        }
    }

    // ---------- 1. COPY 单文件 ----------

    @Test
    fun `copy_singleFile_sameRoot_callsCopyFile_andCompletes`() = runBlocking {
        val repo = FakeFileOperationRepo()
        repo.statExists("/Movies/a.mkv", size = 1000L)  // 源存在
        val mgr = FileOperationManager(repo)
        val task = newTask()
        mgr.submit(task)
        assertEquals(TaskState.COMPLETED, task.state)
        assertEquals(1, repo.copyFileCalls.size)
        assertEquals("/Movies/a.mkv", repo.copyFileCalls[0].srcPath)
        assertEquals("/TV/a.mkv", repo.copyFileCalls[0].dstPath)
        assertEquals(1000L, task.totalBytes)
        assertEquals(1000L, task.transferredBytes)
    }

    // ---------- 2. MOVE 同根用 rename ----------

    @Test
    fun `move_sameRoot_usesRename_notCopyFile`() = runBlocking {
        val repo = FakeFileOperationRepo()
        repo.statExists("/Movies/a.mkv", size = 1000L)
        val mgr = FileOperationManager(repo)
        val task = newTask(type = FileOperationType.MOVE, srcRootId = 1L, dstRootId = 1L)
        mgr.submit(task)
        assertEquals(TaskState.COMPLETED, task.state)
        assertEquals(1, repo.renameCalls.size)
        assertEquals("MOVE 同根不应调 copyFile", 0, repo.copyFileCalls.size)
    }

    @Test
    fun `cancel_duringSameRootRename_doesNotOverrideCompletedTask`() = runBlocking {
        val repo = FakeFileOperationRepo()
        repo.statExists("/Movies/a.mkv", size = 1000L)
        lateinit var mgr: FileOperationManager
        repo.renameAfterHook = { mgr.cancel("t1") }
        mgr = FileOperationManager(repo)
        val task = newTask(type = FileOperationType.MOVE)

        mgr.submit(task)

        assertEquals(TaskState.COMPLETED, task.state)
    }

    @Test
    fun `cancel_afterSingleFileCopy_returns_cleansNewTarget`() = runBlocking {
        val repo = FakeFileOperationRepo()
        repo.statExists("/Movies/a.mkv", size = 1000L)
        lateinit var mgr: FileOperationManager
        repo.copyFileAfterHook = { mgr.cancel("t1") }
        mgr = FileOperationManager(repo)
        val task = newTask()

        mgr.submit(task)

        assertEquals(TaskState.CANCELED, task.state)
        assertEquals(listOf("/TV/a.mkv"), repo.deleteCalls.map { it.path })
    }

    @Test
    fun `move_sameRoot_conflict_skip_keepsSource`() = runBlocking {
        val repo = FakeFileOperationRepo()
        repo.statExists("/Movies/a.mkv", size = 1000L)
        repo.statExists("/TV/a.mkv", size = 2000L)
        val mgr = FileOperationManager(repo)
        val task = newTask(type = FileOperationType.MOVE)

        mgr.submit(task)
        assertEquals(TaskState.AWAITING_CONFLICT, task.state)
        mgr.resolveConflict(
            task.id,
            ConflictDecision(ConflictResolution.SKIP, applyToAll = false)
        )

        assertEquals(TaskState.COMPLETED, task.state)
        assertTrue(repo.renameCalls.isEmpty())
        assertTrue(repo.copyFileCalls.isEmpty())
        assertTrue(repo.deleteCalls.isEmpty())
    }

    @Test
    fun `move_sameRoot_samePath_rejectedWithoutWrites`() = runBlocking {
        val repo = FakeFileOperationRepo()
        repo.statExists("/Movies/a.mkv", size = 1000L)
        val mgr = FileOperationManager(repo)
        val task = newTask(
            type = FileOperationType.MOVE,
            srcPath = "/Movies/a.mkv",
            dstPath = "/Movies/a.mkv"
        )

        mgr.submit(task)

        assertEquals(TaskState.FAILED, task.state)
        assertEquals("INVALID_DESTINATION", task.error)
        assertTrue(repo.copyFileCalls.isEmpty())
        assertTrue(repo.renameCalls.isEmpty())
        assertTrue(repo.deleteCalls.isEmpty())
    }

    @Test
    fun `move_sameRoot_directoryIntoItself_rejectedWithoutWrites`() = runBlocking {
        val repo = FakeFileOperationRepo()
        val mgr = FileOperationManager(repo)
        val task = newTask(
            type = FileOperationType.MOVE,
            srcPath = "/Movies/Dir",
            dstPath = "/Movies/Dir",
            isDir = true
        )

        mgr.submit(task)

        assertEquals(TaskState.FAILED, task.state)
        assertEquals("INVALID_DESTINATION", task.error)
        assertTrue(repo.mkdirCalls.isEmpty())
        assertTrue(repo.listDirCalls.isEmpty())
        assertTrue(repo.deleteCalls.isEmpty())
    }

    @Test
    fun `move_sameRoot_directoryIntoDescendant_rejectedWithoutWrites`() = runBlocking {
        val repo = FakeFileOperationRepo()
        val mgr = FileOperationManager(repo)
        val task = newTask(
            type = FileOperationType.MOVE,
            srcPath = "/Movies/Dir",
            dstPath = "/Movies/Dir/Sub/Dir",
            isDir = true
        )

        mgr.submit(task)

        assertEquals(TaskState.FAILED, task.state)
        assertEquals("INVALID_DESTINATION", task.error)
        assertTrue(repo.mkdirCalls.isEmpty())
        assertTrue(repo.listDirCalls.isEmpty())
        assertTrue(repo.deleteCalls.isEmpty())
    }

    // ---------- 3. MOVE 跨根 copy + 删源 ----------

    @Test
    fun `move_crossRoot_copyThenUnlink`() = runBlocking {
        val repo = FakeFileOperationRepo()
        repo.statExists("/Movies/a.mkv", size = 1000L)
        val mgr = FileOperationManager(repo)
        val task = newTask(type = FileOperationType.MOVE, srcRootId = 1L, dstRootId = 2L)
        mgr.submit(task)
        assertEquals(TaskState.COMPLETED, task.state)
        assertEquals(1, repo.copyFileCalls.size)
        // 删源：1 次 unlink（isDir=false）
        assertEquals(1, repo.deleteCalls.size)
        assertFalse(repo.deleteCalls[0].isDir)
        assertEquals("/Movies/a.mkv", repo.deleteCalls[0].path)
    }

    // ---------- 4. COPY 目录递归 ----------

    @Test
    fun `copyDir_recurses_mkdirAndCopyEachFile`() = runBlocking {
        val repo = FakeFileOperationRepo()
        // 源目录 /Movies/Dir 含 a.mkv + 子目录 Sub（含 b.mkv）
        repo.listDirEntries["/Movies/Dir"] = listOf(
            SmbEntry("a.mkv", false, 500L, 0L),
            SmbEntry("Sub", true, 0L, 0L)
        )
        repo.listDirEntries["/Movies/Dir/Sub"] = listOf(
            SmbEntry("b.mkv", false, 300L, 0L)
        )
        val mgr = FileOperationManager(repo)
        val task = newTask(
            srcPath = "/Movies/Dir",
            dstPath = "/Backup/Dir",
            isDir = true
        )
        mgr.submit(task)
        assertEquals(TaskState.COMPLETED, task.state)
        // mkdir: /Backup/Dir + /Backup/Dir/Sub
        assertEquals(2, repo.mkdirCalls.size)
        // copyFile: a.mkv + b.mkv
        assertEquals(2, repo.copyFileCalls.size)
        // total 累加：500 + 300 = 800
        assertEquals(800L, task.totalBytes)
        assertEquals(800L, task.transferredBytes)
    }

    // ---------- 5. 目录递归 depth 超限 ----------

    @Test
    fun `copyDir_depthExceedsMax_fails`() = runBlocking {
        val repo = FakeFileOperationRepo()
        // 构造 65 层嵌套目录
        var path = "/root"
        repo.listDirEntries[path] = listOf(SmbEntry("d1", true, 0L, 0L))
        for (i in 1..65) {
            val child = "$path/d$i"
            repo.listDirEntries[child] = if (i < 65) listOf(SmbEntry("d${i + 1}", true, 0L, 0L)) else emptyList()
            path = child
        }
        val mgr = FileOperationManager(repo)
        val task = newTask(srcPath = "/root", dstPath = "/dst", isDir = true)
        mgr.submit(task)
        assertEquals(TaskState.FAILED, task.state)
        assertNotNull(task.error)
    }

    // ---------- 6. 取消 AWAITING_CONFLICT 任务 ----------

    @Test
    fun `cancel_awaitingConflictTask_marksCanceled`() = runBlocking {
        val repo = FakeFileOperationRepo()
        repo.statExists("/Movies/a.mkv", size = 1000L)
        repo.statExists("/TV/a.mkv", size = 2000L)  // 目标存在 → 冲突
        val listener = RecordingListener()
        val mgr = FileOperationManager(repo, listener)
        val task = newTask()
        mgr.submit(task)
        // 应挂起在冲突
        assertEquals(TaskState.AWAITING_CONFLICT, task.state)
        assertEquals(1, listener.conflicts.size)
        // 取消
        mgr.cancel(task.id)
        assertEquals(TaskState.CANCELED, task.state)
    }

    @Test
    fun `resolve_afterCancel_doesNotRememberConflictDecision`() = runBlocking {
        val repo = FakeFileOperationRepo()
        repo.statExists("/Movies/a.mkv", size = 1000L)
        repo.statExists("/TV/a.mkv", size = 2000L)
        val mgr = FileOperationManager(repo)
        val first = newTask()

        mgr.submit(first)
        mgr.cancel(first.id)
        mgr.resolveConflict(first.id, ConflictDecision(ConflictResolution.OVERWRITE, applyToAll = true))

        val second = newTask().copy(id = "t2")
        mgr.submit(second)
        assertEquals(TaskState.AWAITING_CONFLICT, second.state)
        mgr.cancel(second.id)
    }

    // ---------- 7. 冲突无 applyToAll 挂起 ----------

    @Test
    fun `conflict_noApplyToAll_suspends_and_callsOnConflict`() = runBlocking {
        val repo = FakeFileOperationRepo()
        repo.statExists("/Movies/a.mkv", size = 1000L)
        repo.statExists("/TV/a.mkv", size = 2000L)
        val listener = RecordingListener()
        val mgr = FileOperationManager(repo, listener)
        val task = newTask()
        mgr.submit(task)
        assertEquals(TaskState.AWAITING_CONFLICT, task.state)
        assertEquals(1, listener.conflicts.size)
        val (conflictTask, srcPath, dstPath) = listener.conflicts[0]
        assertEquals(task.id, conflictTask.id)
        assertEquals("/Movies/a.mkv", srcPath)
        assertEquals("/TV/a.mkv", dstPath)
        // 未调 copyFile（挂起等待决策）
        assertEquals(0, repo.copyFileCalls.size)
    }

    // ---------- 8. 冲突 applyToAll OVERWRITE 自动覆盖 ----------

    @Test
    fun `conflict_applyToAll_overwrite_autoOverwrites_noSuspend`() = runBlocking {
        val repo = FakeFileOperationRepo()
        repo.statExists("/Movies/a.mkv", size = 1000L)
        repo.statExists("/TV/a.mkv", size = 2000L)
        val listener = RecordingListener()
        val mgr = FileOperationManager(repo, listener)
        val task = newTask()
        mgr.submit(task)
        assertEquals(TaskState.AWAITING_CONFLICT, task.state)
        // 用户决策 OVERWRITE + applyToAll
        mgr.resolveConflict(task.id, ConflictDecision(ConflictResolution.OVERWRITE, applyToAll = true))
        assertEquals(TaskState.COMPLETED, task.state)
        assertEquals(1, repo.copyFileCalls.size)
        assertEquals("/TV/a.mkv", repo.copyFileCalls[0].dstPath)
    }

    @Test
    fun `cancel_atOverwriteCopyReturn_commitsInsteadOfLeavingCanceled`() = runBlocking {
        val repo = FakeFileOperationRepo()
        repo.statExists("/Movies/a.mkv", size = 1000L)
        repo.statExists("/TV/a.mkv", size = 2000L)
        lateinit var mgr: FileOperationManager
        repo.copyFileResultHook = { mgr.cancel("t1") }
        mgr = FileOperationManager(repo)
        val task = newTask()

        mgr.submit(task)
        mgr.resolveConflict(task.id, ConflictDecision(ConflictResolution.OVERWRITE, applyToAll = false))

        assertEquals(TaskState.COMPLETED, task.state)
        assertEquals(1, repo.copyFileCalls.size)
        assertEquals(1, repo.cancelCopyCalls)
    }

    @Test
    fun `cancel_atDirectoryOverwriteCopyReturn_keepsMoveSource`() = runBlocking {
        val repo = FakeFileOperationRepo()
        repo.listDirEntries["/Movies/Dir"] = listOf(SmbEntry("a.mkv", false, 100L, 0L))
        repo.statExists("/Backup/Dir/a.mkv", size = 200L)
        lateinit var mgr: FileOperationManager
        repo.copyFileResultHook = { mgr.cancel("t1") }
        mgr = FileOperationManager(repo)
        val task = newTask(
            type = FileOperationType.MOVE,
            srcRootId = 1L,
            srcPath = "/Movies/Dir",
            dstRootId = 2L,
            dstPath = "/Backup/Dir",
            isDir = true
        )

        mgr.submit(task)
        mgr.resolveConflict(task.id, ConflictDecision(ConflictResolution.OVERWRITE, applyToAll = false))

        assertEquals(TaskState.CANCELED, task.state)
        assertTrue(repo.deleteCalls.none { it.path.startsWith("/Movies/") })
    }

    // ---------- 9. MOVE 文件正在播放 ----------

    @Test
    fun `move_fileInUse_returnsFileInUse`() = runBlocking {
        val repo = FakeFileOperationRepo()
        repo.statExists("/Movies/a.mkv", size = 1000L)
        repo.isFileInUseResult = true  // 文件正在播放
        val mgr = FileOperationManager(repo)
        val task = newTask(type = FileOperationType.MOVE, srcRootId = 1L, dstRootId = 2L)
        mgr.submit(task)
        assertEquals(TaskState.FAILED, task.state)
        assertEquals("FILE_IN_USE", task.error)
        // 不应调 copyFile
        assertEquals(0, repo.copyFileCalls.size)
    }

    // ---------- 10. MOVE 目录含播放文件 ----------

    @Test
    fun `move_dirContainingPlayedFile_returnsFileInUse`() = runBlocking {
        val repo = FakeFileOperationRepo()
        repo.listDirEntries["/Movies/Dir"] = listOf(SmbEntry("a.mkv", false, 500L, 0L))
        repo.isFileInDirPlayedResult = true  // 目录含播放文件
        val mgr = FileOperationManager(repo)
        val task = newTask(
            type = FileOperationType.MOVE,
            srcPath = "/Movies/Dir",
            dstPath = "/TV/Dir",
            isDir = true
        )
        mgr.submit(task)
        assertEquals(TaskState.FAILED, task.state)
        assertEquals("FILE_IN_USE", task.error)
    }

    // ---------- 11. 网络错误 FAILED 不重试 ----------

    @Test
    fun `networkError_marksFailed_noRetry`() = runBlocking {
        val repo = FakeFileOperationRepo()
        repo.statExists("/Movies/a.mkv", size = 1000L)
        repo.copyFileResult = FileCopyResult(SmbErrorCode.NETWORK)
        val mgr = FileOperationManager(repo)
        val task = newTask()
        mgr.submit(task)
        assertEquals(TaskState.FAILED, task.state)
        assertEquals("NETWORK", task.error)
        // 只调一次（不重试）
        assertEquals(1, repo.copyFileCalls.size)
    }

    // ---------- 12. 目录 total 累加（单次 listDir） ----------

    @Test
    fun `progress_accumulates_acrossFilesInDir_singleListDirEnqueue`() = runBlocking {
        val repo = FakeFileOperationRepo()
        repo.listDirEntries["/Movies/Dir"] = listOf(
            SmbEntry("a.mkv", false, 100L, 0L),
            SmbEntry("b.mkv", false, 200L, 0L),
            SmbEntry("c.mkv", false, 300L, 0L)
        )
        val mgr = FileOperationManager(repo)
        val task = newTask(srcPath = "/Movies/Dir", dstPath = "/TV/Dir", isDir = true)
        mgr.submit(task)
        assertEquals(TaskState.COMPLETED, task.state)
        // total = 100+200+300 = 600
        assertEquals(600L, task.totalBytes)
        assertEquals(600L, task.transferredBytes)
        // listDir 只调 1 次（单次入队）
        assertEquals(1, repo.listDirCalls.size)
        assertEquals("/Movies/Dir", repo.listDirCalls[0].second)
        // copyFile 3 次
        assertEquals(3, repo.copyFileCalls.size)
    }

    // ---------- 补充：冲突 SKIP 决策 ----------

    @Test
    fun `conflict_skip_proceedsWithoutCopy`() = runBlocking {
        val repo = FakeFileOperationRepo()
        repo.statExists("/Movies/a.mkv", size = 1000L)
        repo.statExists("/TV/a.mkv", size = 2000L)
        val mgr = FileOperationManager(repo)
        val task = newTask()
        mgr.submit(task)
        assertEquals(TaskState.AWAITING_CONFLICT, task.state)
        mgr.resolveConflict(task.id, ConflictDecision(ConflictResolution.SKIP, applyToAll = false))
        assertEquals(TaskState.COMPLETED, task.state)
        // SKIP 不调 copyFile
        assertEquals(0, repo.copyFileCalls.size)
        // transferredBytes += size
        assertEquals(1000L, task.transferredBytes)
    }

    @Test
    fun `move_crossRoot_skip_keepsSource`() = runBlocking {
        val repo = FakeFileOperationRepo()
        repo.statExists("/Movies/a.mkv", size = 1000L)
        repo.statExists("/TV/a.mkv", size = 2000L)
        val mgr = FileOperationManager(repo)
        val task = newTask(
            type = FileOperationType.MOVE,
            srcRootId = 1L,
            dstRootId = 2L
        )

        mgr.submit(task)
        mgr.resolveConflict(
            task.id,
            ConflictDecision(ConflictResolution.SKIP, applyToAll = false)
        )

        assertEquals(TaskState.COMPLETED, task.state)
        assertEquals(0, repo.copyFileCalls.size)
        assertEquals("跳过冲突不得删除源文件", 0, repo.deleteCalls.size)
    }

    @Test
    fun `move_crossRoot_dir_mixedCopyAndSkip_deletesOnlyCopiedSource`() = runBlocking {
        val repo = FakeFileOperationRepo()
        repo.listDirEntries["/Movies/Dir"] = listOf(
            SmbEntry("a.mkv", false, 100L, 0L),
            SmbEntry("b.mkv", false, 200L, 0L)
        )
        repo.statExists("/Backup/Dir/a.mkv", size = 999L)
        val mgr = FileOperationManager(repo)
        val task = newTask(
            type = FileOperationType.MOVE,
            srcRootId = 1L,
            srcPath = "/Movies/Dir",
            dstRootId = 2L,
            dstPath = "/Backup/Dir",
            isDir = true
        )

        mgr.submit(task)
        mgr.resolveConflict(
            task.id,
            ConflictDecision(ConflictResolution.SKIP, applyToAll = false)
        )

        assertEquals(TaskState.COMPLETED, task.state)
        assertEquals(listOf("/Movies/Dir/b.mkv"), repo.deleteCalls.map { it.path })
        assertFalse(repo.deleteCalls.any { it.path == "/Movies/Dir/a.mkv" })
        assertFalse(repo.deleteCalls.any { it.path == "/Movies/Dir" })
    }

    // ---------- 补充：冲突 RENAME 决策 ----------

    @Test
    fun `conflict_rename_usesSuggestedPath`() = runBlocking {
        val repo = FakeFileOperationRepo()
        repo.statExists("/Movies/a.mkv", size = 1000L)
        repo.statExists("/TV/a.mkv", size = 2000L)  // 目标存在
        // /TV/a(1).mkv 不存在 → suggestRename 返回它
        val mgr = FileOperationManager(repo)
        val task = newTask()
        mgr.submit(task)
        assertEquals(TaskState.AWAITING_CONFLICT, task.state)
        mgr.resolveConflict(task.id, ConflictDecision(ConflictResolution.RENAME, applyToAll = false))
        assertEquals(TaskState.COMPLETED, task.state)
        assertEquals(1, repo.copyFileCalls.size)
        assertEquals("/TV/a(1).mkv", repo.copyFileCalls[0].dstPath)
    }

    // ---------- 补充：源不存在 FAILED ----------

    @Test
    fun `sourceNotExists_marksFailed`() = runBlocking {
        val repo = FakeFileOperationRepo()
        // 不配置 statExists → stat 返回 null
        val mgr = FileOperationManager(repo)
        val task = newTask()
        mgr.submit(task)
        assertEquals(TaskState.FAILED, task.state)
        assertEquals("NOT_FOUND", task.error)
    }

    @Test
    fun `sourceStatTimeout_marksTimeoutRatherThanNotFound`() = runBlocking {
        val repo = FakeFileOperationRepo()
        repo.statError = SmbErrorCode.TIMEOUT
        val mgr = FileOperationManager(repo)
        val task = newTask()

        mgr.submit(task)

        assertEquals(TaskState.FAILED, task.state)
        assertEquals("TIMEOUT", task.error)
        assertTrue(repo.copyFileCalls.isEmpty())
    }

    @Test
    fun `destinationStatTimeout_marksTimeoutWithoutStartingCopy`() = runBlocking {
        val repo = FakeFileOperationRepo()
        repo.statExists("/Movies/a.mkv")
        repo.statError = SmbErrorCode.TIMEOUT
        val mgr = FileOperationManager(repo)
        val task = newTask()

        mgr.submit(task)

        assertEquals(TaskState.FAILED, task.state)
        assertEquals("TIMEOUT", task.error)
        assertTrue(repo.copyFileCalls.isEmpty())
    }

    @Test
    fun `submit_serializesNativeCopyTasks`() = runBlocking {
        val repo = FakeFileOperationRepo()
        repo.statExists("/Movies/a.mkv")
        repo.statExists("/Movies/b.mkv")
        val firstStarted = CompletableDeferred<Unit>()
        val allowFirstToFinish = CompletableDeferred<Unit>()
        val secondStarted = CompletableDeferred<Unit>()
        repo.copyFileHook = { call ->
            when (call.srcPath) {
                "/Movies/a.mkv" -> {
                    firstStarted.complete(Unit)
                    allowFirstToFinish.await()
                }
                "/Movies/b.mkv" -> secondStarted.complete(Unit)
            }
        }
        val mgr = FileOperationManager(repo)
        val first = newTask()
        val second = newTask(
            srcPath = "/Movies/b.mkv",
            dstPath = "/TV/b.mkv"
        ).copy(id = "t2")

        val firstJob = async { mgr.submit(first) }
        firstStarted.await()
        val secondJob = async { mgr.submit(second) }
        delay(200)

        assertFalse("第二个 native copy 不得与第一个并发", secondStarted.isCompleted)
        assertEquals(TaskState.QUEUED, second.state)

        allowFirstToFinish.complete(Unit)
        firstJob.await()
        secondJob.await()
        assertEquals(TaskState.COMPLETED, first.state)
        assertEquals(TaskState.COMPLETED, second.state)
    }

    @Test
    fun `cancel_queuedTask_neverStartsNativeCopy`() = runBlocking {
        val repo = FakeFileOperationRepo()
        repo.statExists("/Movies/a.mkv")
        repo.statExists("/Movies/b.mkv")
        val firstStarted = CompletableDeferred<Unit>()
        val allowFirstToFinish = CompletableDeferred<Unit>()
        repo.copyFileHook = { call ->
            if (call.srcPath == "/Movies/a.mkv") {
                firstStarted.complete(Unit)
                allowFirstToFinish.await()
            }
        }
        val mgr = FileOperationManager(repo)
        val first = newTask()
        val second = newTask(srcPath = "/Movies/b.mkv", dstPath = "/TV/b.mkv").copy(id = "t2")

        val firstJob = async { mgr.submit(first) }
        firstStarted.await()
        val secondJob = async { mgr.submit(second) }
        delay(50)
        mgr.cancel(second.id)
        secondJob.await()

        assertEquals(TaskState.CANCELED, second.state)
        assertTrue(repo.copyFileCalls.none { it.srcPath == "/Movies/b.mkv" })

        allowFirstToFinish.complete(Unit)
        firstJob.await()
        assertEquals(TaskState.COMPLETED, first.state)
    }

    @Test
    fun `cancel_directoryMove_doesNotDeleteCopiedOrRemainingSource`() = runBlocking {
        val repo = FakeFileOperationRepo()
        repo.listDirEntries["/Movies/Dir"] = listOf(
            SmbEntry("a.mkv", false, 100L, 0L),
            SmbEntry("b.mkv", false, 200L, 0L)
        )
        val firstStarted = CompletableDeferred<Unit>()
        val allowFirstToFinish = CompletableDeferred<Unit>()
        repo.copyFileHook = { call ->
            if (call.srcPath.endsWith("/a.mkv")) {
                firstStarted.complete(Unit)
                allowFirstToFinish.await()
            }
        }
        val listener = RecordingListener()
        val mgr = FileOperationManager(repo, listener)
        val task = newTask(
            type = FileOperationType.MOVE,
            srcRootId = 1L,
            srcPath = "/Movies/Dir",
            dstRootId = 2L,
            dstPath = "/Backup/Dir",
            isDir = true
        )

        val submitJob = async { mgr.submit(task) }
        firstStarted.await()
        mgr.cancel(task.id)
        allowFirstToFinish.complete(Unit)
        submitJob.await()

        assertEquals(TaskState.CANCELED, task.state)
        assertTrue(listener.updateStates.contains(TaskState.CANCELED))
        assertEquals(1, repo.cancelCopyCalls)
        assertEquals(1, repo.copyFileCalls.size)
        assertTrue(repo.deleteCalls.none { it.path.startsWith("/Movies/") })
    }

    @Test
    fun `cancel_copyWithTempCleanupFailure_recordsExactResidualPath`() = runBlocking {
        val repo = FakeFileOperationRepo()
        repo.statExists("/Movies/a.mkv", size = 1000L)
        repo.copyFileResult = FileCopyResult(
            code = SmbErrorCode.CANCELED,
            residualPaths = listOf("root/sub/TV/a.mkv.nasplayer.tmp")
        )
        val copyStarted = CompletableDeferred<Unit>()
        val allowCopyToReturn = CompletableDeferred<Unit>()
        repo.copyFileHook = {
            copyStarted.complete(Unit)
            allowCopyToReturn.await()
        }
        val mgr = FileOperationManager(repo)
        val task = newTask()

        val submitJob = async { mgr.submit(task) }
        copyStarted.await()
        mgr.cancel(task.id)
        allowCopyToReturn.complete(Unit)
        submitJob.await()

        assertEquals(TaskState.CANCELED, task.state)
        assertEquals(
            listOf("root/sub/TV/a.mkv.nasplayer.tmp"),
            task.residualPaths
        )
        assertEquals(
            "CANCELED_RESIDUAL:root/sub/TV/a.mkv.nasplayer.tmp",
            task.error
        )
    }

    @Test
    fun `cancel_beforeNativeStart_usesTheSameCopyTokenForDeferredNativeCancellation`() = runBlocking {
        val repo = FakeFileOperationRepo()
        repo.statExists("/Movies/a.mkv", size = 1000L)
        val copyStarted = CompletableDeferred<Unit>()
        val allowCopyToReturn = CompletableDeferred<Unit>()
        repo.copyFileHook = {
            copyStarted.complete(Unit)
            allowCopyToReturn.await()
        }
        val mgr = FileOperationManager(repo)
        val task = newTask()

        val submitJob = async { mgr.submit(task) }
        copyStarted.await()
        mgr.cancel(task.id)
        allowCopyToReturn.complete(Unit)
        submitJob.await()

        assertEquals(TaskState.CANCELED, task.state)
        assertEquals(1, repo.copyFileCalls.size)
        assertEquals(listOf(repo.copyFileCalls.single().copyToken), repo.cancelCopyTokens)
    }

    @Test
    fun `failedCopyWithTempCleanupFailure_recordsExactResidualPath`() = runBlocking {
        val repo = FakeFileOperationRepo()
        repo.statExists("/Movies/a.mkv", size = 1000L)
        repo.copyFileResult = FileCopyResult(
            code = SmbErrorCode.NETWORK,
            residualPaths = listOf("root/sub/TV/a.mkv.nasplayer.tmp")
        )
        val mgr = FileOperationManager(repo)
        val task = newTask()

        mgr.submit(task)

        assertEquals(TaskState.FAILED, task.state)
        assertEquals(
            listOf("root/sub/TV/a.mkv.nasplayer.tmp"),
            task.residualPaths
        )
        assertEquals(
            "NETWORK_RESIDUAL:root/sub/TV/a.mkv.nasplayer.tmp",
            task.error
        )
    }

    @Test
    fun `renameRaceWithResidual_stopsBeforeTryingAnotherName`() = runBlocking {
        val repo = FakeFileOperationRepo()
        repo.statExists("/Movies/a.mkv", size = 1000L)
        repo.statExists("/TV/a.mkv", size = 2000L)
        repo.copyFileResult = FileCopyResult(
            code = SmbErrorCode.ALREADY_EXISTS,
            residualPaths = listOf("root/sub/TV/a(1).mkv.nasplayer.tmp")
        )
        val mgr = FileOperationManager(repo)
        val task = newTask()

        mgr.submit(task)
        mgr.resolveConflict(
            task.id,
            ConflictDecision(ConflictResolution.RENAME, applyToAll = false)
        )

        assertEquals(TaskState.FAILED, task.state)
        assertEquals(1, repo.copyFileCalls.size)
        assertEquals(
            "ALREADY_EXISTS_RESIDUAL:root/sub/TV/a(1).mkv.nasplayer.tmp",
            task.error
        )
    }

    @Test
    fun `committedOverwriteWithBackupResidual_completesAndReportsExactPath`() = runBlocking {
        val repo = FakeFileOperationRepo()
        repo.statExists("/Movies/a.mkv", size = 1000L)
        repo.statExists("/TV/a.mkv", size = 2000L)
        repo.copyFileResult = FileCopyResult(
            code = SmbErrorCode.OK,
            committed = true,
            residualPaths = listOf("root/sub/TV/a.mkv.nasplayer.bak.42")
        )
        val mgr = FileOperationManager(repo)
        val task = newTask()

        mgr.submit(task)
        mgr.resolveConflict(
            task.id,
            ConflictDecision(ConflictResolution.OVERWRITE, applyToAll = false)
        )

        assertEquals(TaskState.COMPLETED, task.state)
        assertEquals(
            listOf("root/sub/TV/a.mkv.nasplayer.bak.42"),
            task.residualPaths
        )
        assertEquals(
            "COMPLETED_RESIDUAL:root/sub/TV/a.mkv.nasplayer.bak.42",
            task.error
        )
    }

    @Test
    fun `cancel_duringMoveSourceDelete_doesNotReleaseCompletionEarly`() = runBlocking {
        val repo = FakeFileOperationRepo()
        repo.statExists("/Movies/a.mkv", size = 1000L)
        val deleteStarted = CompletableDeferred<Unit>()
        val allowDeleteToFinish = CompletableDeferred<Unit>()
        repo.deleteHook = {
            deleteStarted.complete(Unit)
            allowDeleteToFinish.await()
        }
        val mgr = FileOperationManager(repo)
        val task = newTask(type = FileOperationType.MOVE, srcRootId = 1L, dstRootId = 2L)

        val submitJob = async { mgr.submit(task) }
        deleteStarted.await()
        mgr.cancel(task.id)
        delay(50)

        assertFalse("源删除提交期间不得提前释放任务完成信号", submitJob.isCompleted)
        assertEquals(TaskState.RUNNING, task.state)

        allowDeleteToFinish.complete(Unit)
        submitJob.await()
        assertEquals(TaskState.COMPLETED, task.state)
    }

    @Test
    fun `cancel_directoryCopy_cleansOnlyCreatedTargets`() = runBlocking {
        val repo = FakeFileOperationRepo()
        repo.listDirEntries["/Movies/Dir"] = listOf(
            SmbEntry("a.mkv", false, 100L, 0L),
            SmbEntry("b.mkv", false, 200L, 0L)
        )
        val firstStarted = CompletableDeferred<Unit>()
        val allowFirstToFinish = CompletableDeferred<Unit>()
        repo.copyFileHook = { call ->
            if (call.srcPath.endsWith("/a.mkv")) {
                firstStarted.complete(Unit)
                allowFirstToFinish.await()
            }
        }
        val mgr = FileOperationManager(repo)
        val task = newTask(
            srcPath = "/Movies/Dir",
            dstPath = "/Backup/Dir",
            isDir = true
        )

        val submitJob = async { mgr.submit(task) }
        firstStarted.await()
        mgr.cancel(task.id)
        allowFirstToFinish.complete(Unit)
        submitJob.await()

        assertEquals(TaskState.CANCELED, task.state)
        assertEquals(
            listOf("/Backup/Dir/a.mkv", "/Backup/Dir"),
            repo.deleteCalls.map { it.path }
        )
        assertFalse(repo.deleteCalls.first().isDir)
        assertTrue(repo.deleteCalls.last().isDir)
    }

    @Test
    fun `directoryTargetCleanupFailure_recordsResidualPath`() = runBlocking {
        val repo = FakeFileOperationRepo()
        repo.deleteResults["/Backup/Dir"] = SmbErrorCode.NETWORK
        val mgr = FileOperationManager(repo)
        val task = newTask(srcPath = "/Movies/Dir", dstPath = "/Backup/Dir", isDir = true)

        mgr.submit(task)

        assertEquals(TaskState.FAILED, task.state)
        assertEquals("TARGET_CLEANUP_FAILED:/Backup/Dir", task.error)
    }
}
