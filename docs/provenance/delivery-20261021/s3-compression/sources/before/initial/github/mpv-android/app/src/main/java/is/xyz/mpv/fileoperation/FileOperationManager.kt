package `is`.xyz.mpv.fileoperation

import `is`.xyz.mpv.archive.ArchiveExecutionPayload
import `is`.xyz.mpv.archive.ArchiveConflictMode
import `is`.xyz.mpv.archive.ArchiveCompressionPayload
import `is`.xyz.mpv.smb.SmbErrorCode
import `is`.xyz.mpv.smb.SmbRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.coroutines.coroutineContext

/**
 * 文件操作管理器（V1.5）。
 *
 * 职责：
 * - 串行执行文件操作任务（COPY/MOVE/EXTRACT，单文件/目录递归）。
 * - 目录递归 MAX_DEPTH=64（M-2）；单次 listDir 入队并累加 total（M-3）。
 * - 冲突挂起/恢复（AWAITING_CONFLICT + [resolveConflict]）。
 * - B7 文件防护（MOVE 文件时 [FileOperationRepo.isFileInUse]）+
 *   目录防护（moveDir 时 [FileOperationRepo.isFileInDirPlayed]，H-2）。
 * - 取消：markCanceled + 恢复信号，协程退出（M-7 残留临时路径由 JNI 层记录）。
 * - 断线 FAILED 不重试（H3）。
 *
 * 单测友好：依赖 [FileOperationRepo] 抽象（生产 SmbRepository / 测试 FakeFileOperationRepo）。
 *
 * @param repo 文件操作仓库
 * @param listener 状态/冲突回调（可选，UI/Service 订阅）
 */
class FileOperationManager(
    private val repo: FileOperationRepo,
    private val listener: ManagerListener? = null
) {
    /** UI/Service 订阅回调 */
    interface ManagerListener {
        /** 任务状态变更（COMPLETED/FAILED/CANCELED/AWAITING_CONFLICT 等） */
        fun onTaskUpdated(task: FileOperationTask)

        /** 冲突挂起，需用户决策（调 [resolveConflict] 恢复） */
        fun onConflict(task: FileOperationTask, srcPath: String, dstPath: String)
    }

    /** 单任务上下文（信号 + 决策传递） */
    private data class TaskContext(
        val task: FileOperationTask,
        val firstPauseSignal: CompletableDeferred<Unit>,
        val finishSignal: CompletableDeferred<Unit>,
        val resumeChannel: Channel<Unit> = Channel(capacity = 1),
        val createdTargets: MutableList<CreatedTarget> = mutableListOf(),
        val moveSourcesToDelete: MutableList<MoveSource> = mutableListOf(),
        @Volatile var pendingDecision: ConflictDecision? = null,
        @Volatile var conflictDstPath: String? = null,
        @Volatile var moveDeleteInProgress: Boolean = false,
        @Volatile var commitInProgress: Boolean = false,
        @Volatile var copyInProgress: Boolean = false,
        @Volatile var activeCopyToken: Long? = null,
        @Volatile var activeArchiveToken: Long? = null,
        @Volatile var activeCompressionToken: Long? = null,
        @Volatile var overwriteCopyInProgress: Boolean = false,
        @Volatile var cancelRequestedDuringOverwrite: Boolean = false
    )

    private data class CreatedTarget(val rootId: Long, val path: String, val isDir: Boolean)

    private data class MoveSource(val rootId: Long, val path: String, val isDir: Boolean)

    private enum class FileCopyOutcome {
        COPIED,
        SKIPPED,
        FAILED
    }

    private data class DirectoryCopyOutcome(
        val success: Boolean,
        val allEntriesMoved: Boolean
    )

    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    private val executionLock = Any()
    private val tasks = mutableMapOf<String, TaskContext>()
    private val taskQueue = Channel<TaskContext>(Channel.UNLIMITED)
    private val listeners = CopyOnWriteArrayList<ManagerListener>()
    private val nextCopyToken = AtomicLong(1L)
    private val nextArchiveToken = AtomicLong(1L)
    private val nextCompressionToken = AtomicLong(1L)
    private val archivePayloads = mutableMapOf<String, ArchiveExecutionPayload>()
    private val compressionPayloads = mutableMapOf<String, ArchiveCompressionPayload>()
    @Volatile
    private var activeTaskId: String? = null

    init {
        listener?.let { listeners.add(it) }
        scope.launch {
            for (ctx in taskQueue) {
                val started = synchronized(executionLock) {
                    if (!ctx.task.tryStart()) {
                        false
                    } else {
                        activeTaskId = ctx.task.id
                        true
                    }
                }
                if (!started) {
                    closeArchivePayload(ctx.task.id)
                    closeCompressionPayload(ctx.task.id)
                    completeSignals(ctx)
                    continue
                }
                notifyTaskUpdated(ctx.task)
                try {
                    executeTask(ctx)
                } finally {
                    synchronized(executionLock) {
                        if (activeTaskId == ctx.task.id) activeTaskId = null
                    }
                    completeSignals(ctx)
                }
            }
        }
    }
    private val conflictResolver = ConflictResolver(existsProbe = { rootId, path ->
        repo.stat(rootId, path) != null
    })

    private fun notifyTaskUpdated(task: FileOperationTask) {
        listeners.forEach { listener ->
            try {
                listener.onTaskUpdated(task)
            } catch (_: Throwable) {
                // 单个监听器失败不能终止队列或改变已接收载荷的所有权。
            }
        }
    }

    private fun notifyConflict(task: FileOperationTask, srcPath: String, dstPath: String) {
        listeners.forEach { listener ->
            try {
                listener.onConflict(task, srcPath, dstPath)
            } catch (_: Throwable) {
                // 冲突通知失败不影响任务状态与其他监听器。
            }
        }
    }

    /** trySend 成功是 Manager 接收并取得载荷所有权的唯一边界。 */
    private fun acceptTask(
        task: FileOperationTask,
        archivePayload: ArchiveExecutionPayload? = null,
        compressionPayload: ArchiveCompressionPayload? = null
    ): TaskContext? {
        val ctx = synchronized(tasks) {
            val existing = tasks[task.id]
            if (existing != null) {
                val sameArchive = archivePayload != null && synchronized(archivePayloads) {
                    archivePayloads[task.id] === archivePayload
                }
                val sameCompression = compressionPayload != null && synchronized(compressionPayloads) {
                    compressionPayloads[task.id] === compressionPayload
                }
                return if (sameArchive || sameCompression) existing else null
            }
            if (archivePayload != null) synchronized(archivePayloads) {
                require(archivePayloads.values.none { it === archivePayload }) {
                    "已接收的归档载荷不得用于其他任务"
                }
            }
            if (compressionPayload != null) synchronized(compressionPayloads) {
                require(compressionPayloads.values.none { it === compressionPayload }) {
                    "已接收的压缩载荷不得用于其他任务"
                }
            }
            val newCtx = TaskContext(
                task = task,
                firstPauseSignal = CompletableDeferred(),
                finishSignal = CompletableDeferred()
            )
            tasks[task.id] = newCtx
            if (archivePayload != null) synchronized(archivePayloads) {
                archivePayloads[task.id] = archivePayload
            }
            if (compressionPayload != null) synchronized(compressionPayloads) {
                compressionPayloads[task.id] = compressionPayload
            }
            val sent = try {
                taskQueue.trySend(newCtx).isSuccess
            } catch (t: Throwable) {
                rollbackAcceptance(task.id, newCtx, archivePayload, compressionPayload)
                throw t
            }
            if (!sent) rollbackAcceptance(task.id, newCtx, archivePayload, compressionPayload)
            if (sent) newCtx else null
        } ?: return null
        notifyTaskUpdated(task)
        return ctx
    }

    private fun rollbackAcceptance(
        taskId: String,
        ctx: TaskContext,
        archivePayload: ArchiveExecutionPayload?,
        compressionPayload: ArchiveCompressionPayload?
    ) {
        if (tasks[taskId] === ctx) tasks.remove(taskId)
        if (archivePayload != null) synchronized(archivePayloads) {
            if (archivePayloads[taskId] === archivePayload) archivePayloads.remove(taskId)
        }
        if (compressionPayload != null) synchronized(compressionPayloads) {
            if (compressionPayloads[taskId] === compressionPayload) compressionPayloads.remove(taskId)
        }
    }

    /** true 表示已接收或同任务同载荷重试，Manager 负责清零；false 表示未接收，仍归调用方。成功转交的载荷不得用于其他任务 ID。 */
    fun acceptArchive(task: FileOperationTask, payload: ArchiveExecutionPayload): Boolean {
        require(task.type == FileOperationType.EXTRACT) { "archive task must use EXTRACT" }
        if (!matchesArchivePayload(task, payload)) return false
        return acceptTask(task, archivePayload = payload) != null
    }

    private fun matchesArchivePayload(task: FileOperationTask, payload: ArchiveExecutionPayload): Boolean =
        task.srcRootId == payload.targetScope.rootId && task.dstRootId == payload.targetScope.rootId &&
            task.srcPath == payload.inspection.canonicalArchivePath &&
            task.dstPath == payload.targetScope.destinationDirectory

    /** true 表示已接收或同任务同载荷重试，Manager 负责清零；false 表示未接收，仍归调用方。成功转交的载荷不得用于其他任务 ID。 */
    fun acceptCompression(task: FileOperationTask, payload: ArchiveCompressionPayload): Boolean {
        require(task.type == FileOperationType.COMPRESS) { "compression task must use COMPRESS" }
        return acceptTask(task, compressionPayload = payload) != null
    }

    /**
     * 提交任务并等待第一次暂停（AWAITING_CONFLICT）或终态（COMPLETED/FAILED/CANCELED）。
     *
     * - 无冲突：同步执行到终态后返回。
     * - 有冲突且无 applyToAll 记忆：挂起后返回（state=AWAITING_CONFLICT），需调 [resolveConflict] 恢复。
     * - 有冲突且有 applyToAll 记忆：自动套用策略，不挂起，执行到终态返回。
     */
    suspend fun submit(task: FileOperationTask) {
        coroutineContext.ensureActive()
        val ctx = acceptTask(task) ?: error("任务未被接收")
        ctx.firstPauseSignal.await()
    }

    /** 接收前失败仍由调用方清零；接收后即使等待被取消，也由 Manager 在终态清零。 */
    suspend fun submitArchive(task: FileOperationTask, payload: ArchiveExecutionPayload) {
        require(task.type == FileOperationType.EXTRACT) { "archive task must use EXTRACT" }
        coroutineContext.ensureActive()
        require(matchesArchivePayload(task, payload)) { "归档任务与冻结载荷不一致" }
        val ctx = acceptTask(task, archivePayload = payload) ?: error("归档任务未被接收")
        ctx.firstPauseSignal.await()
    }

    /** 递归 list 只在入队后执行；接收前失败归调用方，接收后终态由 Manager 清零。 */
    suspend fun submitCompression(task: FileOperationTask, payload: ArchiveCompressionPayload) {
        require(task.type == FileOperationType.COMPRESS) { "compression task must use COMPRESS" }
        coroutineContext.ensureActive()
        val ctx = acceptTask(task, compressionPayload = payload) ?: error("压缩任务未被接收")
        ctx.firstPauseSignal.await()
    }

    /**
     * 解决冲突并等待任务到达终态。
     *
     * - 记忆决策（applyToAll=true 才记忆，L-4 同 dstPath）。
     * - 触发协程恢复。
     * - 等待任务终态返回。
     */
    suspend fun resolveConflict(taskId: String, decision: ConflictDecision) {
        val ctx = synchronized(tasks) { tasks[taskId] } ?: return
        val accepted = synchronized(executionLock) {
            if (ctx.task.state != TaskState.AWAITING_CONFLICT) {
                false
            } else {
                val dstPath = ctx.conflictDstPath ?: ctx.task.dstPath
                conflictResolver.rememberDecision(dstPath, decision)
                ctx.pendingDecision = decision
                true
            }
        }
        if (!accepted) return
        ctx.resumeChannel.trySend(Unit)
        ctx.finishSignal.await()
    }

    /**
     * 取消任务（同步，不等待协程退出）。
     *
     * - 标记 state=CANCELED。
     * - 若在 AWAITING_CONFLICT，触发恢复信号让协程退出。
     * - 执行中的 copyFile 由 JNI smb_cancel_copy 中断（生产；测试不覆盖）。
     */
    /** 注册 UI 监听（冲突/状态变更），UI 页面 onResume 注册、onPause 移除 */
    fun addListener(l: ManagerListener) { listeners.add(l) }

    /** 移除 UI 监听 */
    fun removeListener(l: ManagerListener) { listeners.remove(l) }

    /**
     * 为冲突对话框提供重命名建议名（基于 dstPath 推算 `a(1).mkv` 并探测下一个可用序号）。
     * 委托内部 [ConflictResolver]，生产使用 SmbRepository.stat 探测存在性。
     */
    suspend fun suggestRename(dstRootId: Long, dstPath: String): String? =
        conflictResolver.suggestRename(dstRootId, dstPath)

    fun cancel(taskId: String) {
        val ctx = synchronized(tasks) { tasks[taskId] } ?: return
        val cancellation = synchronized(executionLock) {
            if (ctx.task.state in TERMINAL_STATES || ctx.moveDeleteInProgress || ctx.commitInProgress) {
                null
            } else if (ctx.overwriteCopyInProgress) {
                ctx.cancelRequestedDuringOverwrite = true
                if (activeTaskId == taskId && ctx.task.state == TaskState.RUNNING) {
                    ctx.activeCopyToken to false
                } else {
                    null
                }
            } else {
                val token = if (activeTaskId == taskId &&
                    ctx.task.state == TaskState.RUNNING && ctx.copyInProgress
                ) ctx.activeCopyToken else if (
                    activeTaskId == taskId &&
                    ctx.task.state == TaskState.RUNNING && ctx.task.type == FileOperationType.EXTRACT
                ) {
                    ctx.activeArchiveToken
                } else if (
                    activeTaskId == taskId &&
                    ctx.task.state == TaskState.RUNNING && ctx.task.type == FileOperationType.COMPRESS
                ) {
                    ctx.activeCompressionToken
                } else null
                ctx.task.markCanceled()
                token to true
            }
        } ?: return
        notifyTaskUpdated(ctx.task)
        // 令牌在进入 Repository 前已分配，故 JNI 启动前取消也不会丢失。
        if (cancellation.first != null) {
            if (ctx.task.type == FileOperationType.EXTRACT) {
                repo.cancelArchive(checkNotNull(cancellation.first))
            } else if (ctx.task.type == FileOperationType.COMPRESS) {
                repo.cancelCompression(checkNotNull(cancellation.first))
            } else {
                repo.cancelCopy(checkNotNull(cancellation.first))
            }
        } else if (cancellation.second) {
            completeSignals(ctx)
        }
        ctx.resumeChannel.trySend(Unit)
    }

    /** 获取所有任务快照 */
    fun snapshot(): List<FileOperationTask> = synchronized(tasks) {
        tasks.values.map { it.task }.toList()
    }

    // ---------- 内部执行 ----------

    private suspend fun executeTask(ctx: TaskContext) {
        val task = ctx.task
        try {
            if (task.type == FileOperationType.COMPRESS) {
                executeCompressionTask(ctx)
            } else if (task.type == FileOperationType.EXTRACT) {
                executeArchiveTask(ctx)
            } else if (isInvalidMoveDestination(task)) {
                task.markFailed("INVALID_DESTINATION")
                notifyTaskUpdated(task)
                return
            } else if (task.isDir) executeDirTask(ctx) else executeFileTask(ctx)
            val completed = synchronized(executionLock) {
                if (task.state != TaskState.RUNNING) {
                    false
                } else {
                    task.markCompleted()
                    true
                }
            }
            if (completed) {
                notifyTaskUpdated(task)
            } else if (task.state == TaskState.CANCELED) {
                cleanupCreatedTargets(ctx)
            }
        } catch (e: Exception) {
            if (task.isDir) cleanupCreatedTargets(ctx)
            if (task.state != TaskState.CANCELED && task.state != TaskState.FAILED) {
                task.markFailed("UNKNOWN")
                notifyTaskUpdated(task)
            }
        } finally {
            synchronized(executionLock) {
                ctx.commitInProgress = false
                ctx.moveDeleteInProgress = false
            }
            closeArchivePayload(task.id)
            closeCompressionPayload(task.id)
            // 任务终态清理：清空 applyToAll 记忆（M-3，避免跨任务误套用）
            conflictResolver.clearRemembered()
        }
    }

    private fun completeSignals(ctx: TaskContext) {
        if (!ctx.firstPauseSignal.isCompleted) ctx.firstPauseSignal.complete(Unit)
        if (!ctx.finishSignal.isCompleted) ctx.finishSignal.complete(Unit)
    }

    private suspend fun executeArchiveTask(ctx: TaskContext) {
        val task = ctx.task
        val payload = synchronized(archivePayloads) { archivePayloads[task.id] }
        if (payload == null) {
            task.markFailed("ARCHIVE_PAYLOAD_MISSING")
            notifyTaskUpdated(task)
            return
        }
        if (!matchesArchivePayload(task, payload)) {
            task.markFailed("ARCHIVE_PAYLOAD_MISMATCH")
            notifyTaskUpdated(task)
            return
        }
        task.totalItems = payload.plans.count { it.conflictMode != ArchiveConflictMode.SKIP }
        task.totalBytes = payload.inspection.entries
            .filter { entry -> payload.plans.any { it.nativeIndex == entry.nativeIndex && it.conflictMode != ArchiveConflictMode.SKIP } }
            .sumOf { it.unpackedBytes }
        val plans = payload.plans.filter { it.conflictMode != ArchiveConflictMode.SKIP }
        if (plans.isEmpty()) return
        val token = synchronized(executionLock) {
            if (task.state != TaskState.RUNNING) return
            val next = nextArchiveToken.getAndIncrement()
            ctx.activeArchiveToken = next
            next
        }
        val password = payload.copyPasswordForNative()
        val result = try {
            repo.extractArchive(
                inspection = payload.inspection,
                plans = payload.plans,
                scope = payload.targetScope,
                password = password,
                token = token
            )
        } finally {
            password?.fill('\u0000')
            synchronized(executionLock) { ctx.activeArchiveToken = null }
        }
        task.transferredItems = result.committedItems.coerceAtLeast(0)
        task.transferredBytes = result.committedBytes.coerceAtLeast(0L).coerceAtMost(task.totalBytes)
        task.residualPaths = result.residualPaths.distinct()
        if (task.state == TaskState.CANCELED) {
            if (task.residualPaths.isNotEmpty()) task.error = "CANCELED_RESIDUAL:${task.residualPaths.joinToString("|")}"
            notifyTaskUpdated(task)
            return
        }
        if (result.code != SmbErrorCode.OK) {
            task.markFailed(errorName(result.code))
            notifyTaskUpdated(task)
        }
    }

    private suspend fun executeCompressionTask(ctx: TaskContext) {
        val task = ctx.task
        val payload = synchronized(compressionPayloads) { compressionPayloads[task.id] }
        if (payload == null) {
            task.markFailed("COMPRESSION_PAYLOAD_MISSING")
            notifyTaskUpdated(task)
            return
        }
        task.totalBytes = payload.sources.sumOf { source ->
            if (source.entry.isDirectory) 0L else source.entry.size.coerceAtLeast(0L)
        }
        val token = synchronized(executionLock) {
            if (task.state != TaskState.RUNNING) return
            val next = nextCompressionToken.getAndIncrement()
            ctx.activeCompressionToken = next
            next
        }
        val pollJob = scope.launch {
            while (isActive) {
                delay(PROGRESS_POLL_INTERVAL_MS)
                val total = repo.getArchiveTotal().coerceAtLeast(0L)
                val current = repo.getArchiveProgress().coerceAtLeast(0L)
                if (total > 0L) task.totalBytes = total
                task.transferredBytes = if (task.totalBytes > 0L) {
                    current.coerceAtMost(task.totalBytes)
                } else {
                    current
                }
                notifyTaskUpdated(task)
            }
        }
        val result = try {
            repo.compressArchive(payload, token) { task.state == TaskState.CANCELED }
        } finally {
            pollJob.cancel()
            synchronized(executionLock) { ctx.activeCompressionToken = null }
        }
        task.transferredBytes = result.bytesWritten.coerceAtLeast(0L)
        task.residualPaths = result.residualPaths.distinct()
        if (task.state == TaskState.CANCELED) {
            if (task.residualPaths.isNotEmpty()) task.error = "CANCELED_RESIDUAL:${task.residualPaths.joinToString("|")}"
            notifyTaskUpdated(task)
            return
        }
        if (!result.committed) {
            task.markFailed(errorName(result.code))
            notifyTaskUpdated(task)
        } else if (result.code != SmbErrorCode.OK || task.residualPaths.isNotEmpty()) {
            task.error = if (task.residualPaths.isEmpty()) {
                "COMPLETED_WARNING:${errorName(result.code)}"
            } else {
                task.residualPaths.joinToString(
                    separator = "|",
                    prefix = "COMPLETED_RESIDUAL:"
                )
            }
        }
    }

    private fun closeArchivePayload(taskId: String) {
        val payload = synchronized(archivePayloads) { archivePayloads.remove(taskId) }
        payload?.close()
    }

    private fun closeCompressionPayload(taskId: String) {
        val payload = synchronized(compressionPayloads) { compressionPayloads.remove(taskId) }
        payload?.close()
    }

    private suspend fun executeFileTask(ctx: TaskContext) {
        val task = ctx.task
        // stat 源
        val srcStatResult = repo.statWithResult(task.srcRootId, task.srcPath)
        val srcStat = srcStatResult.entry
        if (srcStat == null) {
            task.markFailed(errorName(srcStatResult.code))
            notifyTaskUpdated(task)
            return
        }
        task.totalBytes = srcStat.size

        // MOVE 文件 B7 防护
        if (task.type == FileOperationType.MOVE && repo.isFileInUse(task.srcRootId, task.srcPath)) {
            task.markFailed("FILE_IN_USE")
            notifyTaskUpdated(task)
            return
        }

        // MOVE 同根且目标不存在 → rename（秒级原子）；有冲突则进入统一决策路径。
        val dstStatResult = if (task.type == FileOperationType.MOVE && task.srcRootId == task.dstRootId) {
            repo.statWithResult(task.dstRootId, task.dstPath)
        } else {
            null
        }
        if (dstStatResult != null && dstStatResult.entry == null &&
            dstStatResult.code != SmbErrorCode.NOT_FOUND
        ) {
            task.markFailed(errorName(dstStatResult.code))
            notifyTaskUpdated(task)
            return
        }
        if (task.type == FileOperationType.MOVE &&
            task.srcRootId == task.dstRootId &&
            dstStatResult?.entry == null
        ) {
            if (!beginSingleFileCommit(ctx)) return
            val err = repo.rename(task.srcRootId, task.srcPath, task.dstPath)
            if (err != SmbErrorCode.OK) {
                task.markFailed(errorName(err))
                notifyTaskUpdated(task)
            }
            return
        }

        // COPY 或 MOVE 冲突/跨根 → copyFile（含冲突处理）
        val outcome = copyOneFileWithConflict(
            ctx,
            task.srcRootId,
            task.srcPath,
            task.dstRootId,
            task.dstPath,
            srcStat.size
        )
        if (outcome == FileCopyOutcome.FAILED) return
        // MOVE 仅在目标副本确实落位后删源；SKIP 和取消均保留源。
        if (task.type == FileOperationType.MOVE && outcome == FileCopyOutcome.COPIED) {
            if (!beginMoveSourceDelete(ctx)) return
            val delErr = try {
                repo.delete(task.srcRootId, task.srcPath, isDir = false)
            } finally {
                endMoveSourceDelete(ctx)
            }
            if (delErr != SmbErrorCode.OK) {
                task.markFailed(errorName(delErr))
                notifyTaskUpdated(task)
            }
        }
    }

    private suspend fun executeDirTask(ctx: TaskContext) {
        val task = ctx.task
        // MOVE 目录 B7 防护（H-2）：目录内含播放文件则禁止移动
        if (task.type == FileOperationType.MOVE && repo.isFileInDirPlayed(task.srcRootId, task.srcPath)) {
            task.markFailed("FILE_IN_USE")
            notifyTaskUpdated(task)
            return
        }
        val outcome = copyDir(
            ctx,
            task.srcRootId,
            task.srcPath,
            task.dstRootId,
            task.dstPath,
            depth = 0
        )
        if (!outcome.success) {
            cleanupCreatedTargets(ctx)
            return
        }
        // 仅全部后代均实际复制成功时删除顶层目录；跳过项及其祖先必须保留。
        if (task.type == FileOperationType.MOVE) {
            if (outcome.allEntriesMoved) {
                ctx.moveSourcesToDelete.add(MoveSource(task.srcRootId, task.srcPath, isDir = true))
            }
            deleteMovedSources(ctx)
        }
    }

    /** 目录递归拷贝 */
    private suspend fun copyDir(
        ctx: TaskContext, srcRootId: Long, srcPath: String,
        dstRootId: Long, dstPath: String, depth: Int
    ): DirectoryCopyOutcome {
        val task = ctx.task
        if (depth > MAX_DEPTH) {
            task.markFailed("DIRECTORY_TOO_DEEP")
            notifyTaskUpdated(task)
            return DirectoryCopyOutcome(success = false, allEntriesMoved = false)
        }
        if (task.state == TaskState.CANCELED) {
            return DirectoryCopyOutcome(success = false, allEntriesMoved = false)
        }
        // mkdir dst（已存在视为成功）
        val mkdirErr = repo.mkdir(dstRootId, dstPath)
        if (mkdirErr != SmbErrorCode.OK && mkdirErr != SmbErrorCode.ALREADY_EXISTS) {
            task.markFailed(errorName(mkdirErr))
            notifyTaskUpdated(task)
            return DirectoryCopyOutcome(success = false, allEntriesMoved = false)
        }
        if (mkdirErr == SmbErrorCode.OK) {
            ctx.createdTargets.add(CreatedTarget(dstRootId, dstPath, isDir = true))
        }
        // 单次 listDir 入队（M-3，不二次 stat）
        val result = repo.listDir(srcRootId, srcPath)
        if (result is SmbRepository.ListResult.Error) {
            task.markFailed(errorName(result.code))
            notifyTaskUpdated(task)
            return DirectoryCopyOutcome(success = false, allEntriesMoved = false)
        }
        val entries = (result as SmbRepository.ListResult.Success).entries
        // 入队时累加 total（仅文件 size；目录 size 通常为 0）+ 项数（M-1）
        task.totalItems += entries.size
        for (entry in entries) {
            if (!entry.isDirectory) task.totalBytes += entry.size
        }
        // 逐项处理
        var allEntriesMoved = true
        for (entry in entries) {
            if (task.state == TaskState.CANCELED) {
                return DirectoryCopyOutcome(success = false, allEntriesMoved = false)
            }
            val childSrc = joinPath(srcPath, entry.name)
            val childDst = joinPath(dstPath, entry.name)
            if (entry.isDirectory) {
                val childOutcome = copyDir(
                    ctx,
                    srcRootId,
                    childSrc,
                    dstRootId,
                    childDst,
                    depth + 1
                )
                if (!childOutcome.success) return childOutcome
                if (!childOutcome.allEntriesMoved) allEntriesMoved = false
                if (task.type == FileOperationType.MOVE && childOutcome.allEntriesMoved) {
                    ctx.moveSourcesToDelete.add(MoveSource(srcRootId, childSrc, isDir = true))
                }
            } else {
                val fileOutcome = copyOneFileWithConflict(
                    ctx,
                    srcRootId,
                    childSrc,
                    dstRootId,
                    childDst,
                    entry.size
                )
                if (fileOutcome == FileCopyOutcome.FAILED) {
                    return DirectoryCopyOutcome(false, false)
                }
                if (fileOutcome == FileCopyOutcome.SKIPPED) allEntriesMoved = false
                if (task.type == FileOperationType.MOVE &&
                    fileOutcome == FileCopyOutcome.COPIED
                ) {
                    ctx.moveSourcesToDelete.add(MoveSource(srcRootId, childSrc, isDir = false))
                }
            }
            // 每完成一项累加（M-1）
            task.transferredItems += 1
            notifyTaskUpdated(task)
        }
        return DirectoryCopyOutcome(
            success = true,
            allEntriesMoved = allEntriesMoved
        )
    }

    /**
     * 带进度轮询的 copyFile（H-3）。
     *
     * - copyFile 执行期间启动轮询协程，每 [PROGRESS_POLL_INTERVAL_MS] 查询 [FileOperationRepo.getCopyProgress]，
     *   计算 speed（字节/秒）并更新 task.transferredBytes = baseline + current。
     * - copyFile 完成后取消轮询，成功时 transferredBytes 对齐 baseline + size。
     * - 失败时 transferredBytes 保留轮询最后值（不强制对齐）。
     *
     * @param size 当前文件大小（用于成功后对齐 transferredBytes）
     * @return Native 单次复制结构化结果
     */
    private suspend fun copyFileWithProgress(
        ctx: TaskContext, srcRootId: Long, srcPath: String,
        dstRootId: Long, dstPath: String, overwrite: Boolean, size: Long
    ): FileCopyResult {
        val task = ctx.task
        val baseline = task.transferredBytes
        val copyToken = synchronized(executionLock) {
            if (task.state != TaskState.RUNNING) {
                return FileCopyResult(SmbErrorCode.CANCELED)
            }
            val token = nextCopyToken.getAndIncrement()
            ctx.copyInProgress = true
            ctx.activeCopyToken = token
            ctx.overwriteCopyInProgress = overwrite
            ctx.cancelRequestedDuringOverwrite = false
            token
        }
        val pollJob = scope.launch {
            var lastProgress = 0L
            var lastTime = System.currentTimeMillis()
            while (isActive) {
                delay(PROGRESS_POLL_INTERVAL_MS)
                val current = repo.getCopyProgress()
                val now = System.currentTimeMillis()
                val elapsed = now - lastTime
                if (elapsed > 0 && current >= lastProgress) {
                    task.speed = (current - lastProgress) * 1000L / elapsed
                    task.transferredBytes = baseline + current
                    notifyTaskUpdated(task)
                }
                lastProgress = current
                lastTime = now
            }
        }
        var result: FileCopyResult? = null
        var failure: Throwable? = null
        try {
            result = repo.copyFile(srcRootId, srcPath, dstRootId, dstPath, overwrite, copyToken)
        } catch (t: Throwable) {
            failure = t
        } finally {
            pollJob.cancel()
            task.speed = 0L
            synchronized(executionLock) {
                val canceledOverwrite = ctx.cancelRequestedDuringOverwrite
                ctx.copyInProgress = false
                ctx.activeCopyToken = null
                ctx.overwriteCopyInProgress = false
                if (canceledOverwrite &&
                    (result?.code != SmbErrorCode.OK || task.isDir)
                ) {
                    task.markCanceled()
                }
                if (result?.code == SmbErrorCode.OK &&
                    result?.committed == true &&
                    !task.isDir &&
                    task.state == TaskState.RUNNING
                ) {
                    ctx.commitInProgress = true
                }
                ctx.cancelRequestedDuringOverwrite = false
            }
        }
        failure?.let { throw it }
        val copyResult = checkNotNull(result)
        if (copyResult.code == SmbErrorCode.OK && copyResult.committed) {
            task.transferredBytes = baseline + size
        }
        if (task.state == TaskState.CANCELED &&
            overwrite &&
            copyResult.code != SmbErrorCode.OK
        ) {
            notifyTaskUpdated(task)
        }
        return copyResult
    }

    /** 单文件冲突检查 + copyFile + transferred 累加 */
    private suspend fun copyOneFileWithConflict(
        ctx: TaskContext, srcRootId: Long, srcPath: String,
        dstRootId: Long, dstPath: String, size: Long
    ): FileCopyOutcome {
        val task = ctx.task
        if (task.state == TaskState.CANCELED) return FileCopyOutcome.FAILED
        val dstStatResult = repo.statWithResult(dstRootId, dstPath)
        val dstExists = dstStatResult.entry != null
        if (!dstExists && dstStatResult.code != SmbErrorCode.NOT_FOUND) {
            task.markFailed(errorName(dstStatResult.code))
            notifyTaskUpdated(task)
            return FileCopyOutcome.FAILED
        }
        if (!dstExists) {
            // 无冲突直接 copyFile（overwrite=false：dst 应不存在；竞态 EEXIST 标记失败）
            val result = copyFileWithProgress(
                ctx,
                srcRootId,
                srcPath,
                dstRootId,
                dstPath,
                overwrite = false,
                size
            )
            if (result.code == SmbErrorCode.OK && result.committed) {
                synchronized(executionLock) {
                    ctx.createdTargets.add(CreatedTarget(dstRootId, dstPath, isDir = false))
                    if (!task.isDir && task.state == TaskState.RUNNING) {
                        ctx.commitInProgress = true
                    }
                }
            }
            if (task.state == TaskState.CANCELED) {
                recordCanceledResiduals(task, result)
                return FileCopyOutcome.FAILED
            }
            if (result.code != SmbErrorCode.OK || !result.committed) {
                markCopyFailed(task, result)
                return FileCopyOutcome.FAILED
            }
            recordCommittedResiduals(task, result)
            return FileCopyOutcome.COPIED
        }
        // 冲突：查 applyToAll 记忆，命中自动套用不挂起
        val remembered = conflictResolver.lookupRemembered(dstPath)
        if (remembered != null) {
            return executeConflictAction(ctx, srcRootId, srcPath, dstRootId, dstPath, size, remembered)
        }
        // 无记忆 → 挂起等用户决策
        if (!task.awaitConflict()) return FileCopyOutcome.FAILED
        ctx.conflictDstPath = dstPath
        notifyConflict(task, srcPath, dstPath)
        notifyTaskUpdated(task)
        ctx.firstPauseSignal.complete(Unit)
        ctx.resumeChannel.receive()
        if (!task.resume()) return FileCopyOutcome.FAILED
        val decision = ctx.pendingDecision ?: run {
            task.markFailed("NO_DECISION")
            notifyTaskUpdated(task)
            return FileCopyOutcome.FAILED
        }
        return executeConflictAction(ctx, srcRootId, srcPath, dstRootId, dstPath, size, decision)
    }

    private suspend fun executeConflictAction(
        ctx: TaskContext, srcRootId: Long, srcPath: String,
        dstRootId: Long, dstPath: String, size: Long,
        decision: ConflictDecision
    ): FileCopyOutcome {
        val task = ctx.task
        val action = conflictResolver.resolve(dstRootId, dstPath, decision)
        return when (action) {
            is ConflictAction.Skip -> {
                task.transferredBytes += size
                FileCopyOutcome.SKIPPED
            }
            is ConflictAction.Fail -> {
                task.markFailed("ALREADY_EXISTS")
                notifyTaskUpdated(task)
                FileCopyOutcome.FAILED
            }
            is ConflictAction.Proceed -> {
                if (action.resolution == ConflictResolution.OVERWRITE) {
                    // OVERWRITE：copyFile(overwrite=true)，JNI 备份旧目标并支持落位失败回滚。
                    val result = copyFileWithProgress(
                        ctx,
                        srcRootId,
                        srcPath,
                        dstRootId,
                        action.effectivePath,
                        overwrite = true,
                        size
                    )
                    if (task.state == TaskState.CANCELED) {
                        recordCanceledResiduals(task, result)
                        return FileCopyOutcome.FAILED
                    }
                    if (result.code != SmbErrorCode.OK || !result.committed) {
                        markCopyFailed(task, result)
                        return FileCopyOutcome.FAILED
                    }
                    synchronized(executionLock) {
                        if (!task.isDir && task.state == TaskState.RUNNING) {
                            ctx.commitInProgress = true
                        }
                    }
                    recordCommittedResiduals(task, result)
                    FileCopyOutcome.COPIED
                } else {
                    // RENAME：copyFile(overwrite=false)，竞态 EEXIST 时重新 suggestRename 重试（M-4，最多 10 次）
                    var currentPath = action.effectivePath
                    for (attempt in 0 until MAX_RENAME_ATTEMPTS) {
                        if (task.state == TaskState.CANCELED) {
                            return FileCopyOutcome.FAILED
                        }
                        val result = copyFileWithProgress(
                            ctx,
                            srcRootId,
                            srcPath,
                            dstRootId,
                            currentPath,
                            overwrite = false,
                            size
                        )
                        if (result.code == SmbErrorCode.OK && result.committed) {
                            synchronized(executionLock) {
                                ctx.createdTargets.add(CreatedTarget(dstRootId, currentPath, isDir = false))
                                if (!task.isDir && task.state == TaskState.RUNNING) {
                                    ctx.commitInProgress = true
                                }
                            }
                        }
                        if (task.state == TaskState.CANCELED) {
                            recordCanceledResiduals(task, result)
                            return FileCopyOutcome.FAILED
                        }
                        if (result.residualPaths.isNotEmpty() &&
                            (result.code != SmbErrorCode.OK || !result.committed)
                        ) {
                            markCopyFailed(task, result)
                            return FileCopyOutcome.FAILED
                        }
                        when {
                            result.code == SmbErrorCode.OK && result.committed -> {
                                recordCommittedResiduals(task, result)
                                return FileCopyOutcome.COPIED
                            }
                            result.code == SmbErrorCode.ALREADY_EXISTS -> {
                                // 竞态：currentPath 在 suggestRename 后被占用，重新探测下一序号
                                val next = conflictResolver.suggestRename(dstRootId, currentPath)
                                if (next == null) {
                                    task.markFailed("RENAME_EXHAUSTED")
                                    notifyTaskUpdated(task)
                                    return FileCopyOutcome.FAILED
                                }
                                currentPath = next
                            }
                            else -> {
                                markCopyFailed(task, result)
                                return FileCopyOutcome.FAILED
                            }
                        }
                    }
                    task.markFailed("RENAME_EXHAUSTED")
                    notifyTaskUpdated(task)
                    FileCopyOutcome.FAILED
                }
            }
        }
    }

    private fun beginMoveSourceDelete(ctx: TaskContext): Boolean = synchronized(executionLock) {
        if (ctx.task.state != TaskState.RUNNING || ctx.moveDeleteInProgress) return false
        ctx.moveDeleteInProgress = true
        ctx.commitInProgress = true
        true
    }

    private fun beginSingleFileCommit(ctx: TaskContext): Boolean = synchronized(executionLock) {
        if (ctx.task.state != TaskState.RUNNING) return false
        ctx.commitInProgress = true
        true
    }

    private fun endMoveSourceDelete(ctx: TaskContext) {
        synchronized(executionLock) {
            ctx.moveDeleteInProgress = false
        }
    }

    private suspend fun deleteMovedSources(ctx: TaskContext) {
        if (ctx.moveSourcesToDelete.isEmpty()) return
        if (!beginMoveSourceDelete(ctx)) {
            if (ctx.task.state == TaskState.CANCELED) cleanupCreatedTargets(ctx)
            return
        }
        try {
            val sources = ctx.moveSourcesToDelete
                .distinctBy { Triple(it.rootId, it.path, it.isDir) }
                .sortedByDescending { it.path.count { char -> char == '/' } }
            for (source in sources) {
                val delErr = repo.delete(source.rootId, source.path, source.isDir)
                if (delErr != SmbErrorCode.OK) {
                    ctx.task.markFailed(errorName(delErr))
                    notifyTaskUpdated(ctx.task)
                    return
                }
            }
        } finally {
            endMoveSourceDelete(ctx)
        }
    }

    private suspend fun cleanupCreatedTargets(ctx: TaskContext) {
        val targets = synchronized(executionLock) {
            ctx.createdTargets
                .distinctBy { Triple(it.rootId, it.path, it.isDir) }
                .sortedByDescending { it.path.count { char -> char == '/' } }
                .also { ctx.createdTargets.clear() }
        }
        for (target in targets) {
            val delErr = repo.delete(target.rootId, target.path, target.isDir)
            if (delErr != SmbErrorCode.OK) {
                ctx.task.error = "TARGET_CLEANUP_FAILED:${target.path}"
                notifyTaskUpdated(ctx.task)
            }
        }
    }

    private fun errorName(code: Int): String = when (code) {
        SmbErrorCode.OK -> "OK"
        SmbErrorCode.AUTH_FAILED -> "AUTH_FAILED"
        SmbErrorCode.PERMISSION_DENIED -> "PERMISSION_DENIED"
        SmbErrorCode.NOT_FOUND -> "NOT_FOUND"
        SmbErrorCode.ALREADY_EXISTS -> "ALREADY_EXISTS"
        SmbErrorCode.NOT_EMPTY -> "NOT_EMPTY"
        SmbErrorCode.TIMEOUT -> "TIMEOUT"
        SmbErrorCode.NETWORK -> "NETWORK"
        SmbErrorCode.PROTOCOL -> "PROTOCOL"
        SmbErrorCode.TRASH_VERIFY_FAILED -> "TRASH_VERIFY_FAILED"
        SmbErrorCode.FILE_IN_USE -> "FILE_IN_USE"
        SmbErrorCode.NATIVE_UNAVAILABLE -> "NATIVE_UNAVAILABLE"
        SmbErrorCode.CANCELED -> "CANCELED"
        100 -> "PASSWORD_REQUIRED"
        101 -> "WRONG_PASSWORD"
        102 -> "MISSING_VOLUME"
        103 -> "UNSUPPORTED_FORMAT"
        104 -> "BACKEND_UNAVAILABLE"
        105 -> "INVALID_VOLUME_NAME"
        106 -> "INVALID_REQUEST"
        107 -> "CRC_FAILED"
        else -> "UNKNOWN"
    }

    private fun copyErrorName(result: FileCopyResult): String {
        val code = if (result.code == SmbErrorCode.OK && !result.committed) {
            SmbErrorCode.PROTOCOL
        } else {
            result.code
        }
        val base = errorName(code)
        if (result.residualPaths.isEmpty()) return base
        return "${base}_RESIDUAL:${result.residualPaths.joinToString("|")}"
    }

    private fun markCopyFailed(
        task: FileOperationTask,
        result: FileCopyResult
    ) {
        val residualPaths = mergeResidualPaths(task, result)
        task.residualPaths = residualPaths
        task.markFailed(copyErrorName(result.copy(residualPaths = residualPaths)))
        notifyTaskUpdated(task)
    }

    private fun recordCanceledResiduals(
        task: FileOperationTask,
        result: FileCopyResult
    ) {
        if (result.residualPaths.isEmpty()) return
        val residualPaths = mergeResidualPaths(task, result)
        task.residualPaths = residualPaths
        task.error = "CANCELED_RESIDUAL:${residualPaths.joinToString("|")}"
        notifyTaskUpdated(task)
    }

    private fun recordCommittedResiduals(
        task: FileOperationTask,
        result: FileCopyResult
    ) {
        if (result.residualPaths.isEmpty()) return
        val residualPaths = mergeResidualPaths(task, result)
        task.residualPaths = residualPaths
        task.error = "COMPLETED_RESIDUAL:${residualPaths.joinToString("|")}"
        notifyTaskUpdated(task)
    }

    private fun mergeResidualPaths(
        task: FileOperationTask,
        result: FileCopyResult
    ): List<String> = (task.residualPaths + result.residualPaths).distinct()

    private fun joinPath(parent: String, child: String): String {
        val p = parent.trimEnd('/')
        return if (p.isEmpty()) "/$child" else "$p/$child"
    }

    /** MOVE 不允许目标等于源，目录目标也不得位于源目录内部。 */
    private fun isInvalidMoveDestination(task: FileOperationTask): Boolean {
        if (task.type != FileOperationType.MOVE || task.srcRootId != task.dstRootId) {
            return false
        }
        val source = normalizeOperationPath(task.srcPath)
        val destination = normalizeOperationPath(task.dstPath)
        if (source == destination) return true
        if (!task.isDir) return false
        return source.isEmpty() || destination.startsWith("$source/")
    }

    private fun normalizeOperationPath(path: String): String =
        path.split('/').filter { it.isNotEmpty() }.joinToString("/")

    companion object {
        /** 目录递归最大深度（M-2） */
        private const val MAX_DEPTH = 64
        /** RENAME 竞态重试上限（M-4：suggestedPath 被占用时重新 suggestRename，最多 10 次） */
        private const val MAX_RENAME_ATTEMPTS = 10
        /** 进度轮询间隔（H-3：speed/ETA 计算用，500ms 平衡实时性与开销） */
        private const val PROGRESS_POLL_INTERVAL_MS = 500L
        private val TERMINAL_STATES = setOf(
            TaskState.COMPLETED,
            TaskState.FAILED,
            TaskState.CANCELED
        )
    }
}
