package `is`.xyz.mpv.smb

import `is`.xyz.mpv.data.dao.SmbRootDao
import `is`.xyz.mpv.data.entity.SmbRootEntity

/** 将配置持久化和 Native 应用绑定为一个不可被 lifecycle cancellation 截断的事务。 */
class SmbConfigWriteCoordinator(
    private val dao: SmbRootDao,
    private val applyNative: suspend (SmbRootEntity) -> Int,
    private val rollbackNative: suspend (SmbRootEntity?, Long) -> Unit = { _, _ -> }
) {
    suspend fun save(root: SmbRootEntity): Long =
        SmbConfigRuntimeGate.withNonCancellableExclusive {
            // 必须在闸门内读取回滚快照，不能使用闸门外捕获的旧值。
            val oldRoot = root.takeIf { it.id > 0L }?.let { dao.getById(it.id) }
            val savedId = if (root.id > 0L) {
                dao.update(root)
                root.id
            } else {
                dao.insert(root)
            }
            val savedRoot = root.copy(id = savedId)
            try {
                val nativeResult = applyNative(savedRoot)
                if (nativeResult != SmbErrorCode.OK) {
                    throw SmbConfigApplyException(nativeResult)
                }
                savedId
            } catch (failure: Throwable) {
                try {
                    if (oldRoot != null) dao.update(oldRoot) else dao.delete(savedRoot)
                } catch (rollbackFailure: Throwable) {
                    failure.addSuppressed(rollbackFailure)
                }
                try {
                    rollbackNative(oldRoot, savedId)
                } catch (rollbackFailure: Throwable) {
                    failure.addSuppressed(rollbackFailure)
                }
                throw failure
            }
        }
}

class SmbConfigApplyException(val code: Int) :
    IllegalStateException("SMB Native configuration failed: $code")
