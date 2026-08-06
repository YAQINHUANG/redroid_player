package `is`.xyz.mpv.fileoperation

/**
 * 文件操作类型。
 */
enum class FileOperationType {
    COPY,  // 复制（保留源）
    MOVE,  // 移动（同根 rename / 跨根 copy+删源）
    EXTRACT, // SMB 归档原地解压
    COMPRESS // SMB 当前目录原地创建 7z
}

/**
 * 任务状态机：
 * ```
 *   QUEUED ──start()──> RUNNING ──markCompleted()──> COMPLETED
 *                          │  ├──markFailed()──────> FAILED
 *                          │  ├──markCanceled()────> CANCELED
 *                          │  └──awaitConflict()──> AWAITING_CONFLICT ──resume()──> RUNNING
 * ```
 */
enum class TaskState {
    QUEUED,             // 已入队，等待执行
    RUNNING,            // 正在传输
    AWAITING_CONFLICT,  // 冲突挂起，等用户决策
    COMPLETED,          // 成功完成
    FAILED,             // 失败（含网络断线，H3）
    CANCELED            // 用户取消
}

/**
 * 单个文件操作任务（一个文件或一个目录递归）。
 *
 * @param id 任务唯一 ID（Manager 分配）
 * @param type COPY/MOVE/EXTRACT
 * @param srcRootId 源 SMB 根 ID
 * @param srcPath 源路径（共享内绝对路径，如 "/Movies/a.mkv"）
 * @param dstRootId 目标 SMB 根 ID
 * @param dstPath 目标路径
 * @param isDir true=目录递归，false=单文件
 * @param totalBytes 预估总字节数（目录=所有子项累加；估算漂移由 [percent] clamp 兜底）
 * @param totalItems 目录总项数（文件+子目录；文件任务=1）
 * @param transferredBytes 已传输字节数
 * @param transferredItems 已完成项数（仅目录任务有意义）
 * @param speed 当前传输速度（字节/秒；H-3 轮询计算，仅 RUNNING 文件任务有意义）
 * @param state 当前状态
 * @param error 失败/取消原因（错误码名或网络断线标记）
 * @param residualPaths Native 复制清理后仍存在的精确路径（临时文件或覆盖备份）
 */
data class FileOperationTask(
    val id: String,
    val type: FileOperationType,
    val srcRootId: Long,
    val srcPath: String,
    val dstRootId: Long,
    val dstPath: String,
    val isDir: Boolean = false,
    var totalBytes: Long = 0L,
    var totalItems: Int = 1,
    var transferredBytes: Long = 0L,
    var transferredItems: Int = 0,
    var speed: Long = 0L,
    @Volatile var state: TaskState = TaskState.QUEUED,
    var error: String? = null,
    var residualPaths: List<String> = emptyList()
) {
    /**
     * 进度百分比，clamp [0,100]。
     * - totalBytes<=0 时返回 0（容忍估算漂移）
     * - transferredBytes 超过 totalBytes 时返回 100
     */
    val percent: Int
        get() {
            if (totalBytes <= 0) return 0
            val raw = (transferredBytes.toDouble() / totalBytes * 100).toInt()
            return raw.coerceIn(0, 100)
        }

    /** 开始执行：QUEUED → RUNNING */
    @Synchronized
    fun start() {
        if (state == TaskState.QUEUED) state = TaskState.RUNNING
    }

    /** 仅允许排队任务原子进入执行态；已取消任务不可被执行协程重新启动。 */
    @Synchronized
    fun tryStart(): Boolean {
        if (state != TaskState.QUEUED) return false
        state = TaskState.RUNNING
        return true
    }

    /** 标记完成：transferredBytes 对齐 totalBytes，state → COMPLETED */
    @Synchronized
    fun markCompleted() {
        if (state != TaskState.RUNNING) return
        transferredBytes = totalBytes
        state = TaskState.COMPLETED
    }

    /** 标记失败：记录错误，state → FAILED */
    @Synchronized
    fun markFailed(error: String) {
        if (state == TaskState.COMPLETED || state == TaskState.FAILED || state == TaskState.CANCELED) return
        this.error = error
        state = TaskState.FAILED
    }

    /** 标记取消：state → CANCELED；无新路径时保留既有残留，有新路径时去重合并。 */
    @Synchronized
    fun markCanceled(residualPaths: List<String>? = null) {
        if (state == TaskState.COMPLETED || state == TaskState.FAILED || state == TaskState.CANCELED) return
        if (residualPaths != null) {
            this.residualPaths = (this.residualPaths + residualPaths).distinct()
        }
        state = TaskState.CANCELED
    }

    /** 冲突挂起：RUNNING → AWAITING_CONFLICT（等待用户决策后 [resume]） */
    @Synchronized
    fun awaitConflict(): Boolean {
        if (state != TaskState.RUNNING) return false
        state = TaskState.AWAITING_CONFLICT
        return true
    }

    /** 恢复执行：AWAITING_CONFLICT → RUNNING */
    @Synchronized
    fun resume(): Boolean {
        if (state != TaskState.AWAITING_CONFLICT) return false
        state = TaskState.RUNNING
        return true
    }
}
