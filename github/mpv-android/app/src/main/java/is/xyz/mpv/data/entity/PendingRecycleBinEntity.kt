package `is`.xyz.mpv.data.entity

/** rename 已准备或已完成、但最终回收站 registry 尚未确认的操作。 */
data class PendingRecycleBinEntity(
    val operationId: String,
    val rootId: Long,
    val origPath: String,
    val trashPath: String,
    val deletedAt: Long,
    val isDirectory: Boolean,
    // MOVE/RESTORE/PURGE；旧 pending 缺省按 MOVE 解释。
    val operation: String = "MOVE",
    // RESTORE/PURGE 必须精确关联 registry，避免同名项误删。
    val registryId: Long = 0L
)
