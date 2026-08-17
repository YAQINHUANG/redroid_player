package `is`.xyz.mpv.trash

import `is`.xyz.mpv.data.dao.RecycleBinDao
import `is`.xyz.mpv.data.dao.RecycleBinTransactionStore
import `is`.xyz.mpv.data.entity.RecycleBinEntity
import `is`.xyz.mpv.data.entity.PendingRecycleBinEntity
import `is`.xyz.mpv.fileoperation.FileStatResult
import `is`.xyz.mpv.smb.SmbErrorCode
import `is`.xyz.mpv.smb.SmbPathPolicy
import `is`.xyz.mpv.smb.SmbRepository
import `is`.xyz.mpv.smb.SmbRoot
import kotlinx.coroutines.CancellationException
import java.util.UUID

// 删除模式：永久删除 / 可回收
enum class DeleteMode { PERMANENT, RECYCLABLE }

data class DeletePlan(
    val rootId: Long,
    val fullPath: String,
    val isDirectory: Boolean,
    val mode: DeleteMode,
    val trashRelativePath: String?
)

data class RecycleResult(
    val code: Int,
    val item: RecycleBinEntity? = null
)

// 回收站管理器同时持有 pending 日志和最终 registry，避免 rename 后无权威路径可恢复。
class RecycleBinManager(
    private val repo: SmbRepository,
    private val registry: RecycleBinDao? = null,
    private val transactionStore: RecycleBinTransactionStore? = null,
    private val operationIdFactory: () -> String = { UUID.randomUUID().toString() },
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val statReader: suspend (Long, String) -> FileStatResult = { rootId, path ->
        repo.statWithResult(rootId, path)
    }
) {

    private companion object {
        const val OP_MOVE = "MOVE"
        const val OP_RESTORE = "RESTORE"
        const val OP_PURGE = "PURGE"
    }

    // 根据根配置决定删除模式
    fun resolveDeleteMode(root: SmbRoot): DeleteMode {
        return if (root.trashRelativePath != null && root.trashVerified) DeleteMode.RECYCLABLE
               else DeleteMode.PERMANENT
    }

    fun planDelete(root: SmbRoot, fullPath: String, isDirectory: Boolean): DeletePlan =
        DeletePlan(
            rootId = root.id,
            fullPath = fullPath,
            isDirectory = isDirectory,
            mode = resolveDeleteMode(root),
            trashRelativePath = root.trashRelativePath
        )

    suspend fun execute(plan: DeletePlan): Int = when (plan.mode) {
        DeleteMode.PERMANENT -> repo.delete(plan.rootId, plan.fullPath, plan.isDirectory)
        DeleteMode.RECYCLABLE -> {
            val trash = plan.trashRelativePath ?: return SmbErrorCode.PROTOCOL
            recycle(plan.rootId, plan.fullPath, trash, plan.isDirectory).code
        }
    }

    suspend fun execute(
        rootId: Long,
        fullPath: String,
        isDirectory: Boolean,
        mode: DeleteMode,
        trashRelativePath: String?
    ): Int = execute(DeletePlan(rootId, fullPath, isDirectory, mode, trashRelativePath))

    /**
     * 先同步写 pending，再 rename，再写 registry；任一权威步骤失败都不报告成功。
     * registry 写入失败时优先恢复原路径，恢复失败则保留 pending 供下次进程判断。
     */
    suspend fun recycle(
        rootId: Long,
        origPath: String,
        trashRelativePath: String,
        isDirectory: Boolean
    ): RecycleResult {
        val store = transactionStore ?: return RecycleResult(SmbErrorCode.UNKNOWN)
        val finalRegistry = registry ?: return RecycleResult(SmbErrorCode.UNKNOWN)
        if (!SmbPathPolicy.isSafeMutationPath(origPath) ||
            !SmbPathPolicy.isSafeMutationPath(trashRelativePath)
        ) {
            return RecycleResult(SmbErrorCode.PROTOCOL)
        }
        val operationId = operationIdFactory().takeIf { it.isNotBlank() }
            ?: return RecycleResult(SmbErrorCode.UNKNOWN)
        val name = origPath.substringAfterLast('/').takeIf { it.isNotEmpty() }
            ?: return RecycleResult(SmbErrorCode.PROTOCOL)
        val trashPath = "${trashRelativePath.trimEnd('/')}/.$operationId-$name"
        if (!SmbPathPolicy.isSafeMutationPath(trashPath)) {
            return RecycleResult(SmbErrorCode.PROTOCOL)
        }
        val pending = PendingRecycleBinEntity(
            operationId = operationId,
            rootId = rootId,
            origPath = origPath,
            trashPath = trashPath,
            deletedAt = clock(),
            isDirectory = isDirectory,
            operation = OP_MOVE
        )
        try {
            store.put(pending)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return RecycleResult(SmbErrorCode.UNKNOWN)
        }

        val moveCode = try {
            repo.moveToTrashExact(rootId, origPath, trashPath)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            SmbErrorCode.UNKNOWN
        }
        if (moveCode != SmbErrorCode.OK) return RecycleResult(moveCode)

        val item = RecycleBinEntity(
            rootId = rootId,
            origPath = origPath,
            trashPath = trashPath,
            deletedAt = pending.deletedAt,
            isDirectory = isDirectory,
            operationId = operationId
        )
        val authoritativeItem = try {
            item.copy(id = finalRegistry.insert(item))
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            val restoreCode = try {
                repo.restoreFromTrash(rootId, trashPath, origPath)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                SmbErrorCode.UNKNOWN
            }
            if (restoreCode == SmbErrorCode.OK) {
                try {
                    store.remove(operationId)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // registry 未成功时 pending 保留也不会造成错误成功。
                }
            }
            return RecycleResult(SmbErrorCode.UNKNOWN)
        }
        try {
            store.remove(operationId)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // registry 已是权威记录，启动恢复会按 operationId 清掉残留 pending。
        }
        return RecycleResult(SmbErrorCode.OK, authoritativeItem)
    }

    /** 进程重启后只根据两条精确路径恢复，不扫描目录猜测归属。 */
    suspend fun recoverPending(): Int {
        val store = transactionStore ?: return 0
        val finalRegistry = registry ?: return 0
        var recovered = 0
        for (pending in store.getAll()) {
            when (pending.operation) {
                OP_MOVE -> {
                    val known = finalRegistry.getAll().any { it.operationId == pending.operationId }
                    if (known) {
                        store.remove(pending.operationId)
                        continue
                    }
                    val original = statReader(pending.rootId, pending.origPath)
                    val trash = statReader(pending.rootId, pending.trashPath)
                    val originalMissing = original.code == SmbErrorCode.NOT_FOUND && original.entry == null
                    val trashMissing = trash.code == SmbErrorCode.NOT_FOUND && trash.entry == null
                    if (originalMissing && trash.code == SmbErrorCode.OK && trash.entry != null) {
                        if (trash.entry.isDirectory != pending.isDirectory) continue
                        val item = RecycleBinEntity(
                            rootId = pending.rootId,
                            origPath = pending.origPath,
                            trashPath = pending.trashPath,
                            deletedAt = pending.deletedAt,
                            isDirectory = pending.isDirectory,
                            operationId = pending.operationId
                        )
                        finalRegistry.insert(item)
                        store.remove(pending.operationId)
                        recovered++
                    } else if (original.code == SmbErrorCode.OK && original.entry != null &&
                        trashMissing && original.entry.isDirectory == pending.isDirectory
                    ) {
                        // rename 尚未完成，原路径仍是权威事实，丢弃未执行的 pending。
                        store.remove(pending.operationId)
                    }
                    // 两边同时存在、同时不存在或任一非 NOT_FOUND 错误：保持 pending，禁止猜测。
                }
                OP_RESTORE, OP_PURGE -> {
                    if (recoverRegistryOperation(pending, finalRegistry, store)) recovered++
                }
            }
        }
        return recovered
    }

    // 从回收站恢复：pending 先落盘，远端 rename 成功后再删除 registry。
    suspend fun restore(item: RecycleBinEntity): Int = executeRegistryOperation(item, OP_RESTORE) {
        repo.restoreFromTrash(item.rootId, item.trashPath, item.origPath)
    }

    // 从回收站彻底删除：目录类型来自 registry，并随 pending 一起固定。
    suspend fun purge(item: RecycleBinEntity): Int = executeRegistryOperation(item, OP_PURGE) {
        repo.purgeFromTrash(item.rootId, item.trashPath, item.isDirectory)
    }

    // 清理过期项（30 天前删除的），逐项调 purge
    suspend fun cleanExpired(items: List<RecycleBinEntity>, now: Long) {
        val threshold = now - 30L * 24 * 3600 * 1000
        items.filter { it.deletedAt < threshold }.forEach { item ->
            purge(item)
        }
    }

    private suspend fun executeRegistryOperation(
        item: RecycleBinEntity,
        operation: String,
        remote: suspend () -> Int
    ): Int {
        val store = transactionStore ?: return SmbErrorCode.UNKNOWN
        val finalRegistry = registry ?: return SmbErrorCode.UNKNOWN
        val operationId = operationIdFactory().takeIf { it.isNotBlank() }
            ?: return SmbErrorCode.UNKNOWN
        val pending = PendingRecycleBinEntity(
            operationId = operationId,
            rootId = item.rootId,
            origPath = item.origPath,
            trashPath = item.trashPath,
            deletedAt = item.deletedAt,
            isDirectory = item.isDirectory,
            operation = operation,
            registryId = item.id
        )
        try {
            store.put(pending)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return SmbErrorCode.UNKNOWN
        }

        val remoteCode = try {
            remote()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            SmbErrorCode.UNKNOWN
        }
        if (remoteCode != SmbErrorCode.OK) return remoteCode

        try {
            finalRegistry.delete(item)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // 远端已完成但 registry 未收敛，保留 pending 供重启按精确路径恢复。
            return SmbErrorCode.UNKNOWN
        }
        try {
            store.remove(operationId)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // registry 已是权威结果；重启恢复会清理残留 pending。
        }
        return SmbErrorCode.OK
    }

    private suspend fun recoverRegistryOperation(
        pending: PendingRecycleBinEntity,
        finalRegistry: RecycleBinDao,
        store: RecycleBinTransactionStore
    ): Boolean {
        val item = finalRegistry.getAll().firstOrNull {
            (pending.registryId > 0L && it.id == pending.registryId &&
                it.rootId == pending.rootId && it.origPath == pending.origPath &&
                it.trashPath == pending.trashPath && it.isDirectory == pending.isDirectory) ||
                (pending.registryId == 0L && it.rootId == pending.rootId &&
                    it.origPath == pending.origPath && it.trashPath == pending.trashPath &&
                    it.isDirectory == pending.isDirectory)
        }
        val completed = when (pending.operation) {
            OP_RESTORE -> {
                val original = statReader(pending.rootId, pending.origPath)
                val trash = statReader(pending.rootId, pending.trashPath)
                original.code == SmbErrorCode.OK && original.entry != null &&
                    original.entry.isDirectory == pending.isDirectory &&
                    trash.code == SmbErrorCode.NOT_FOUND && trash.entry == null
            }
            OP_PURGE -> {
                val trash = statReader(pending.rootId, pending.trashPath)
                trash.code == SmbErrorCode.NOT_FOUND && trash.entry == null
            }
            else -> false
        }
        if (!completed) return false
        try {
            if (item != null) finalRegistry.delete(item)
            store.remove(pending.operationId)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return false
        }
        return true
    }
}
