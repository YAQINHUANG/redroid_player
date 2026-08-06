package `is`.xyz.mpv.fileoperation

import `is`.xyz.mpv.R
import java.util.Locale

/**
 * 传输列表项格式化器（纯 Kotlin，可单测）。
 *
 * 将 [FileOperationTask] 转为 [DisplayItem] 供 Adapter 绑定。
 * 字符串资源通过 [stateLabelRes] 回调解析，保持本类无 Android 框架运行时依赖。
 *
 * 规则：
 * - 文件名 = srcPath 最后一段
 * - 目录任务活跃态：stateLabel = "transferredItems / totalItems 项"
 * - 其余状态：stateLabel = 状态文案（进行中/已完成/已取消/失败）
 * - 目标路径：复制 → dst / 移动 → dst
 * - 取消按钮：仅活跃态（RUNNING/AWAITING_CONFLICT/QUEUED）
 * - 速度/ETA：仅 RUNNING 文件任务（目录不显示，M1）
 */
class TransferItemFormatter {

    /** Adapter 绑定所需的展示数据 */
    data class DisplayItem(
        val fileName: String,
        val stateLabel: String,
        val dstLabel: String,
        val percent: Int,
        val showCancel: Boolean,
        val showSpeedEta: Boolean,
        val bytesText: String?,
        val speedText: String?,
        val etaText: String?,
        val detailText: String?,
        val detailWarning: Boolean
    )

    /**
     * 格式化任务为展示项。
     *
     * @param task 任务快照
     * @param stateLabelRes 字符串资源解析器（resId → 模板字符串）
     */
    fun format(task: FileOperationTask, stateLabelRes: (Int) -> String): DisplayItem {
        val fileName = task.srcPath.substringAfterLast('/')
        val stateLabel = if (task.isDir && task.state in ACTIVE_STATES) {
            val template = stateLabelRes(R.string.file_op_items_format)
            String.format(Locale.ROOT, template, task.transferredItems, task.totalItems)
        } else {
            stateLabelRes(stateLabelResId(task.state))
        }
        val dstTemplate = when (task.type) {
            FileOperationType.COPY -> stateLabelRes(R.string.file_op_dst_label_copy)
            FileOperationType.MOVE -> stateLabelRes(R.string.file_op_dst_label_move)
            FileOperationType.EXTRACT -> stateLabelRes(R.string.file_op_dst_label_extract)
            FileOperationType.COMPRESS -> stateLabelRes(R.string.file_op_dst_label_extract)
        }
        val dstLabel = String.format(Locale.ROOT, dstTemplate, task.dstPath)
        val showCancel = task.state in ACTIVE_STATES
        val showSpeedEta = task.state == TaskState.RUNNING && !task.isDir
        // H-3：文件任务 RUNNING 显示"已传输/总字节"+ 速度 + ETA
        val bytesText = if (showSpeedEta) {
            "${formatBytes(task.transferredBytes)} / ${formatBytes(task.totalBytes)}"
        } else null
        val speedText = if (showSpeedEta && task.speed > 0) formatSpeed(task.speed) else null
        val etaText = if (showSpeedEta && task.speed > 0) {
            val remaining = (task.totalBytes - task.transferredBytes).coerceAtLeast(0L)
            formatEta(remaining, task.speed)
        } else null
        val detailWarning = task.state == TaskState.COMPLETED &&
            (task.residualPaths.isNotEmpty() || task.error?.startsWith("COMPLETED_") == true)
        val detailText = when {
            task.residualPaths.isNotEmpty() -> {
                val resId = if (detailWarning) {
                    R.string.file_op_residual_warning
                } else {
                    R.string.file_op_residual_error
                }
                String.format(
                    Locale.ROOT,
                    stateLabelRes(resId),
                    task.residualPaths.joinToString("\n")
                )
            }
            task.state in TERMINAL_STATES && task.error != null ->
                String.format(Locale.ROOT, stateLabelRes(R.string.file_op_error_detail), task.error)
            else -> null
        }
        return DisplayItem(
            fileName = fileName,
            stateLabel = stateLabel,
            dstLabel = dstLabel,
            percent = task.percent,
            showCancel = showCancel,
            showSpeedEta = showSpeedEta,
            bytesText = bytesText,
            speedText = speedText,
            etaText = etaText,
            detailText = detailText,
            detailWarning = detailWarning
        )
    }

    /** 字节格式化（1024 进制，保留 1 位小数） */
    fun formatBytes(bytes: Long): String {
        if (bytes < 1024L) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format(Locale.ROOT, "%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024.0) return String.format(Locale.ROOT, "%.1f MB", mb)
        val gb = mb / 1024.0
        return String.format(Locale.ROOT, "%.1f GB", gb)
    }

    /** 速度格式化（字节/秒 → "1.2 MB/s"） */
    fun formatSpeed(bytesPerSec: Long): String = formatBytes(bytesPerSec) + "/s"

    /**
     * ETA 格式化。
     *
     * @return "X分Y秒" 或 "Y秒"；bytesPerSec<=0 时返回 null
     */
    fun formatEta(remainingBytes: Long, bytesPerSec: Long): String? {
        if (bytesPerSec <= 0) return null
        val seconds = (remainingBytes / bytesPerSec).toInt()
        if (seconds < 0) return null
        return if (seconds >= 60) {
            "${seconds / 60}分${seconds % 60}秒"
        } else {
            "${seconds}秒"
        }
    }

    private fun stateLabelResId(state: TaskState): Int = when (state) {
        TaskState.RUNNING, TaskState.AWAITING_CONFLICT, TaskState.QUEUED ->
            R.string.file_op_in_progress
        TaskState.COMPLETED -> R.string.file_op_completed
        TaskState.CANCELED -> R.string.file_op_canceled
        TaskState.FAILED -> R.string.file_op_failed
    }

    companion object {
        private val ACTIVE_STATES = setOf(
            TaskState.RUNNING, TaskState.AWAITING_CONFLICT, TaskState.QUEUED
        )
        private val TERMINAL_STATES = setOf(
            TaskState.COMPLETED, TaskState.FAILED, TaskState.CANCELED
        )
    }
}
