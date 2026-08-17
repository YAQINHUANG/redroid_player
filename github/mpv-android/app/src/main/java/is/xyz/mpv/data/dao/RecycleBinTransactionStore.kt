package `is`.xyz.mpv.data.dao

import `is`.xyz.mpv.data.entity.PendingRecycleBinEntity

/** 回收站 rename 的同步 pending 日志，独立于最终展示 registry。 */
interface RecycleBinTransactionStore {
    suspend fun put(item: PendingRecycleBinEntity)
    suspend fun getAll(): List<PendingRecycleBinEntity>
    suspend fun remove(operationId: String)
}
