package `is`.xyz.mpv.fileoperation

import `is`.xyz.mpv.R
import org.junit.Assert.*
import org.junit.Test

/**
 * 传输列表格式化器单元测试（纯 JVM，不依赖 Android 框架）。
 *
 * 验收点（屏㉕）：
 * - 文件任务行：文件名（srcPath 最后一段）、百分比、目标路径（复制/移动 → dst）
 * - 目录任务行：项数（transferredItems / totalItems）
 * - 状态映射：RUNNING/AWAITING_CONFLICT/QUEUED→进行中、COMPLETED→已完成、FAILED→失败、CANCELED→已取消
 * - 取消按钮仅对活跃态（RUNNING/AWAITING_CONFLICT/QUEUED）显示
 * - 速度/ETA 仅对 RUNNING 文件任务显示（目录不显示）
 * - 字节/速度/ETA 格式化
 */
class TransferListAdapterTest {

    private val formatter = TransferItemFormatter()

    /** 模拟 Activity 的字符串解析器：R.string ID → 模板字符串 */
    private val stringMap = mapOf(
        R.string.file_op_in_progress to "进行中（播放优先限流）",
        R.string.file_op_completed to "已完成",
        R.string.file_op_canceled to "已取消",
        R.string.file_op_failed to "失败",
        R.string.file_op_items_format to "%1\$d / %2\$d 项",
        R.string.file_op_dst_label_copy to "复制 → %1\$s",
        R.string.file_op_dst_label_move to "移动 → %1\$s",
        R.string.file_op_residual_warning to "已完成，但需手动清理：\n%1\$s",
        R.string.file_op_residual_error to "存在未清理残留：\n%1\$s",
        R.string.file_op_error_detail to "详情：%1\$s"
    )
    private val resolver = { resId: Int -> stringMap[resId] ?: "" }

    private fun newFileTask(
        type: FileOperationType = FileOperationType.COPY,
        srcPath: String = "/Movies/a.mkv",
        dstPath: String = "/TV/a.mkv",
        state: TaskState = TaskState.RUNNING,
        totalBytes: Long = 100L,
        transferredBytes: Long = 50L
    ) = FileOperationTask(
        id = "t1", type = type,
        srcRootId = 1L, srcPath = srcPath,
        dstRootId = 1L, dstPath = dstPath,
        isDir = false,
        totalBytes = totalBytes,
        transferredBytes = transferredBytes,
        state = state
    )

    private fun newDirTask(
        type: FileOperationType = FileOperationType.COPY,
        state: TaskState = TaskState.RUNNING,
        totalItems: Int = 10,
        transferredItems: Int = 3
    ) = FileOperationTask(
        id = "d1", type = type,
        srcRootId = 1L, srcPath = "/Movies/Season1",
        dstRootId = 1L, dstPath = "/TV/Season1",
        isDir = true,
        totalBytes = 0L,
        totalItems = totalItems,
        transferredItems = transferredItems,
        state = state
    )

    // ---------- 文件任务行显示 ----------

    @Test
    fun `file_task_fileName_isLastSegmentOfSrcPath`() {
        val item = formatter.format(newFileTask(srcPath = "/Movies/my video.mkv"), resolver)
        assertEquals("my video.mkv", item.fileName)
    }

    @Test
    fun `file_task_copy_dstLabel_showsCopyArrow`() {
        val item = formatter.format(newFileTask(type = FileOperationType.COPY, dstPath = "/TV/x.mkv"), resolver)
        assertEquals("复制 → /TV/x.mkv", item.dstLabel)
    }

    @Test
    fun `file_task_move_dstLabel_showsMoveArrow`() {
        val item = formatter.format(newFileTask(type = FileOperationType.MOVE, dstPath = "/TV/y.mkv"), resolver)
        assertEquals("移动 → /TV/y.mkv", item.dstLabel)
    }

    @Test
    fun `file_task_percent_fromTask`() {
        val item = formatter.format(newFileTask(totalBytes = 200L, transferredBytes = 50L), resolver)
        assertEquals(25, item.percent)
    }

    // ---------- 目录任务行显示 ----------

    @Test
    fun `dir_task_active_stateLabel_showsItemsCount`() {
        val item = formatter.format(newDirTask(state = TaskState.RUNNING, totalItems = 10, transferredItems = 3), resolver)
        assertEquals("3 / 10 项", item.stateLabel)
    }

    @Test
    fun `dir_task_completed_stateLabel_showsCompleted`() {
        val item = formatter.format(newDirTask(state = TaskState.COMPLETED), resolver)
        assertEquals("已完成", item.stateLabel)
    }

    // ---------- 状态映射 ----------

    @Test
    fun `state_running_label_isInProgress`() {
        val item = formatter.format(newFileTask(state = TaskState.RUNNING), resolver)
        assertEquals("进行中（播放优先限流）", item.stateLabel)
    }

    @Test
    fun `state_awaitingConflict_label_isInProgress`() {
        val item = formatter.format(newFileTask(state = TaskState.AWAITING_CONFLICT), resolver)
        assertEquals("进行中（播放优先限流）", item.stateLabel)
    }

    @Test
    fun `state_queued_label_isInProgress`() {
        val item = formatter.format(newFileTask(state = TaskState.QUEUED), resolver)
        assertEquals("进行中（播放优先限流）", item.stateLabel)
    }

    @Test
    fun `state_completed_label_isCompleted`() {
        val item = formatter.format(newFileTask(state = TaskState.COMPLETED), resolver)
        assertEquals("已完成", item.stateLabel)
    }

    @Test
    fun `state_failed_label_isFailed`() {
        val item = formatter.format(newFileTask(state = TaskState.FAILED), resolver)
        assertEquals("失败", item.stateLabel)
    }

    @Test
    fun `state_canceled_label_isCanceled`() {
        val item = formatter.format(newFileTask(state = TaskState.CANCELED), resolver)
        assertEquals("已取消", item.stateLabel)
    }

    @Test
    fun `completedTaskWithBackupResidual_showsManualCleanupWarning`() {
        val task = newFileTask(state = TaskState.COMPLETED)
        task.residualPaths = listOf("root/sub/TV/a.mkv.nasplayer.bak.1")

        val item = formatter.format(task, resolver)

        assertEquals("已完成，但需手动清理：\nroot/sub/TV/a.mkv.nasplayer.bak.1", item.detailText)
        assertTrue(item.detailWarning)
    }

    @Test
    fun `failedTaskWithTempResidual_showsExactCleanupError`() {
        val task = newFileTask(state = TaskState.FAILED)
        task.residualPaths = listOf("root/sub/TV/a.mkv.nasplayer.tmp")

        val item = formatter.format(task, resolver)

        assertEquals("存在未清理残留：\nroot/sub/TV/a.mkv.nasplayer.tmp", item.detailText)
        assertFalse(item.detailWarning)
    }

    // ---------- 取消按钮可见性 ----------

    @Test
    fun `showCancel_true_forRunning`() {
        assertTrue(formatter.format(newFileTask(state = TaskState.RUNNING), resolver).showCancel)
    }

    @Test
    fun `showCancel_true_forAwaitingConflict`() {
        assertTrue(formatter.format(newFileTask(state = TaskState.AWAITING_CONFLICT), resolver).showCancel)
    }

    @Test
    fun `showCancel_true_forQueued`() {
        assertTrue(formatter.format(newFileTask(state = TaskState.QUEUED), resolver).showCancel)
    }

    @Test
    fun `showCancel_false_forCompleted`() {
        assertFalse(formatter.format(newFileTask(state = TaskState.COMPLETED), resolver).showCancel)
    }

    @Test
    fun `showCancel_false_forFailed`() {
        assertFalse(formatter.format(newFileTask(state = TaskState.FAILED), resolver).showCancel)
    }

    @Test
    fun `showCancel_false_forCanceled`() {
        assertFalse(formatter.format(newFileTask(state = TaskState.CANCELED), resolver).showCancel)
    }

    // ---------- 速度/ETA 可见性 ----------

    @Test
    fun `showSpeedEta_true_forRunningFile`() {
        assertTrue(formatter.format(newFileTask(state = TaskState.RUNNING), resolver).showSpeedEta)
    }

    @Test
    fun `showSpeedEta_false_forRunningDir`() {
        val task = newDirTask(state = TaskState.RUNNING)
        assertFalse(formatter.format(task, resolver).showSpeedEta)
    }

    @Test
    fun `showSpeedEta_false_forCompletedFile`() {
        assertFalse(formatter.format(newFileTask(state = TaskState.COMPLETED), resolver).showSpeedEta)
    }

    @Test
    fun `format_speedAndEta_null_byDefault`() {
        val item = formatter.format(newFileTask(state = TaskState.RUNNING), resolver)
        assertNull(item.speedText)
        assertNull(item.etaText)
    }

    // ---------- H-3：字节文本可见性 ----------

    @Test
    fun `bytesText_nonNull_forRunningFile`() {
        val item = formatter.format(newFileTask(state = TaskState.RUNNING, totalBytes = 200L, transferredBytes = 50L), resolver)
        assertNotNull(item.bytesText)
        assertTrue(item.bytesText!!.contains("50"))
        assertTrue(item.bytesText!!.contains("200"))
    }

    @Test
    fun `bytesText_null_forRunningDir`() {
        val task = newDirTask(state = TaskState.RUNNING)
        assertNull(formatter.format(task, resolver).bytesText)
    }

    @Test
    fun `bytesText_null_forCompletedFile`() {
        assertNull(formatter.format(newFileTask(state = TaskState.COMPLETED), resolver).bytesText)
    }

    @Test
    fun `bytesText_showsTransferredAndTotal`() {
        val item = formatter.format(
            newFileTask(state = TaskState.RUNNING, totalBytes = 1024L, transferredBytes = 512L),
            resolver
        )
        // 形如 "512 B / 1.0 KB"
        assertNotNull(item.bytesText)
        assertTrue(item.bytesText!!.contains("/"))
    }

    // ---------- 字节/速度/ETA 格式化 ----------

    @Test
    fun `formatBytes_bytes_whenLessThanOneKB`() {
        assertEquals("512 B", formatter.formatBytes(512L))
        assertEquals("0 B", formatter.formatBytes(0L))
    }

    @Test
    fun `formatBytes_kb_whenLessThanOneMB`() {
        assertEquals("1.5 KB", formatter.formatBytes(1536L))
    }

    @Test
    fun `formatBytes_mb_whenLessThanOneGB`() {
        assertEquals("1.0 MB", formatter.formatBytes(1024L * 1024L))
        assertEquals("1.5 MB", formatter.formatBytes(1024L * 1024L * 3 / 2))
    }

    @Test
    fun `formatBytes_gb_whenOneGBOrMore`() {
        assertEquals("1.0 GB", formatter.formatBytes(1024L * 1024 * 1024))
    }

    @Test
    fun `formatSpeed_appendsPerSecSuffix`() {
        assertEquals("1.5 KB/s", formatter.formatSpeed(1536L))
        assertEquals("512 B/s", formatter.formatSpeed(512L))
    }

    @Test
    fun `formatEta_null_whenSpeedNonPositive`() {
        assertNull(formatter.formatEta(1000L, 0L))
        assertNull(formatter.formatEta(1000L, -1L))
    }

    @Test
    fun `formatEta_secondsOnly_whenLessThanOneMinute`() {
        // 500 字节剩余，100 字节/秒 → 5 秒
        assertEquals("5秒", formatter.formatEta(500L, 100L))
    }

    @Test
    fun `formatEta_minutesAndSeconds_whenOneMinuteOrMore`() {
        // 6000 字节剩余，100 字节/秒 → 60 秒 = 1分0秒
        assertEquals("1分0秒", formatter.formatEta(6000L, 100L))
        // 9000 字节剩余，100 字节/秒 → 90 秒 = 1分30秒
        assertEquals("1分30秒", formatter.formatEta(9000L, 100L))
    }
}
