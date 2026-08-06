package `is`.xyz.mpv.fileoperation

import org.junit.Assert.*
import org.junit.Test

/**
 * 文件操作任务模型单元测试。
 *
 * 验收点：
 * - 状态机：QUEUED → RUNNING → COMPLETED / FAILED / CANCELED / AWAITING_CONFLICT
 * - 进度百分比 clamp [0,100]，total<=0 时返回 0
 * - 取消/挂起/恢复/完成的状态转移语义
 */
class FileOperationTaskTest {

    private fun newTask(
        type: FileOperationType = FileOperationType.COPY,
        totalBytes: Long = 1000L
    ): FileOperationTask = FileOperationTask(
        id = "t1",
        type = type,
        srcRootId = 1L,
        srcPath = "/Movies/a.mkv",
        dstRootId = 1L,
        dstPath = "/TV/a.mkv",
        isDir = false,
        totalBytes = totalBytes
    )

    // ---------- 状态机 ----------

    @Test
    fun `task_initialState_isQueued`() {
        val task = newTask()
        assertEquals(TaskState.QUEUED, task.state)
    }

    @Test
    fun `task_state_transitions_queued_running_completed`() {
        val task = newTask()
        task.start()
        assertEquals(TaskState.RUNNING, task.state)
        task.markCompleted()
        assertEquals(TaskState.COMPLETED, task.state)
        // 完成后 transferredBytes 应等于 totalBytes
        assertEquals(1000L, task.transferredBytes)
    }

    @Test
    fun `task_markFailed_setsFailedStateAndError`() {
        val task = newTask()
        task.start()
        task.markFailed("NETWORK")
        assertEquals(TaskState.FAILED, task.state)
        assertEquals("NETWORK", task.error)
    }

    @Test
    fun `cancel_setsCanceled`() {
        val task = newTask()
        task.start()
        task.markCanceled()
        assertEquals(TaskState.CANCELED, task.state)
    }

    @Test
    fun `awaitingConflict_then_resumed`() {
        val task = newTask()
        task.start()
        task.awaitConflict()
        assertEquals(TaskState.AWAITING_CONFLICT, task.state)
        task.resume()
        assertEquals(TaskState.RUNNING, task.state)
    }

    // ---------- 进度百分比 clamp ----------

    @Test
    fun `progress_clamped_0_whenTotalNonPositive`() {
        val task = newTask(totalBytes = 0L)
        assertEquals(0, task.percent)
    }

    @Test
    fun `progress_clamped_0_whenTransferredNegative`() {
        val task = newTask(totalBytes = 100L)
        task.transferredBytes = -10L
        assertEquals(0, task.percent)
    }

    @Test
    fun `progress_clamped_100_whenTransferredExceedsTotal`() {
        val task = newTask(totalBytes = 100L)
        task.transferredBytes = 200L
        assertEquals(100, task.percent)
    }

    @Test
    fun `progress_returnsCorrectPercent`() {
        val task = newTask(totalBytes = 100L)
        task.transferredBytes = 50L
        assertEquals(50, task.percent)
        task.transferredBytes = 62L
        assertEquals(62, task.percent)
    }

    @Test
    fun `progress_totalZeroAndPartialTransferred_stillReturnsZero`() {
        // 容忍 total 估算漂移：total=0 但 transferred>0 时仍返回 0
        val task = newTask(totalBytes = 0L)
        task.transferredBytes = 500L
        assertEquals(0, task.percent)
    }

    // ---------- 任务类型 ----------

    @Test
    fun `fileOperationType_enum_hasCopyMoveExtractAndCompress`() {
        val values = FileOperationType.values().map { it.name }.toSet()
        assertEquals(setOf("COPY", "MOVE", "EXTRACT", "COMPRESS"), values)
    }

    @Test
    fun `taskState_enum_hasExpectedStates`() {
        val values = TaskState.values().map { it.name }.toSet()
        assertTrue(values.contains("QUEUED"))
        assertTrue(values.contains("RUNNING"))
        assertTrue(values.contains("AWAITING_CONFLICT"))
        assertTrue(values.contains("COMPLETED"))
        assertTrue(values.contains("FAILED"))
        assertTrue(values.contains("CANCELED"))
    }

    // ---------- 残留临时路径（M-7）----------

    @Test
    fun `cancel_residualPaths_recorded`() {
        // 取消时若 unlink temp 失败，残留路径写入 task.error 字段
        // M-6：JNI 实际临时文件后缀为 .nasplayer.tmp（与 smb_stream.cpp SMB_COPY_TMP_SUFFIX 对齐）
        val task = newTask()
        task.start()
        task.markCanceled(residualPaths = listOf("/TV/a.mkv.nasplayer.tmp"))
        assertEquals(TaskState.CANCELED, task.state)
        assertTrue(task.residualPaths.isNotEmpty())
        assertEquals(
            listOf("/TV/a.mkv.nasplayer.tmp"),
            task.residualPaths
        )
    }

    @Test
    fun `cancel_withoutNewResiduals_preservesPreviouslyRecordedResiduals`() {
        val task = newTask()
        task.residualPaths = listOf("root/sub/TV/a.mkv.nasplayer.bak.1")
        task.start()

        task.markCanceled()

        assertEquals(
            listOf("root/sub/TV/a.mkv.nasplayer.bak.1"),
            task.residualPaths
        )
    }

    @Test
    fun `canceled_queued_task_cannot_start`() {
        val task = newTask()
        task.markCanceled()

        assertFalse(task.tryStart())
        assertEquals(TaskState.CANCELED, task.state)
    }

    @Test
    fun `canceled_task_cannot_resume_or_fail`() {
        val task = newTask()
        task.start()
        task.markCanceled()

        assertFalse(task.resume())
        task.markFailed("NETWORK")
        assertEquals(TaskState.CANCELED, task.state)
    }
}
