package `is`.xyz.mpv.archive

/**
 * 解压执行期间的敏感参数。该对象只由队列内部持有，不能放进 FileOperationTask、Bundle 或通知。
 */
class ArchiveExecutionPayload(
    val inspection: ArchiveInspection,
    val plans: List<ArchiveEntryPlan>,
    private val password: ArchivePasswordSecret?
) : AutoCloseable {
    @Volatile
    private var closed = false

    fun copyPasswordForNative(): CharArray? {
        if (closed) return null
        return password?.copyForNative()
    }

    override fun close() {
        if (closed) return
        closed = true
        password?.clear()
    }

    override fun toString(): String =
        "ArchiveExecutionPayload(format=${inspection.format}, entries=${plans.size}, closed=$closed)"
}
