package `is`.xyz.mpv.browser

import `is`.xyz.mpv.smb.SmbErrorCode
import kotlinx.coroutines.CancellationException

data class BatchDeleteTarget(
    val rootId: Long,
    val fullPath: String,
    val isDirectory: Boolean,
    val displayName: String,
)

data class BatchDeleteItemResult(
    val target: BatchDeleteTarget,
    val code: Int,
)

data class BatchDeleteResult(
    val items: List<BatchDeleteItemResult>,
) {
    val successCount: Int
        get() = items.count { it.code == SmbErrorCode.OK }

    val failed: List<BatchDeleteItemResult>
        get() = items.filter { it.code != SmbErrorCode.OK }
}

// 使用确认时冻结的完整路径逐项删除；单项失败不能中断后续目标。
class BatchDeleteExecutor(
    private val delete: suspend (Long, String, Boolean) -> Int,
) {
    suspend fun execute(targets: List<BatchDeleteTarget>): BatchDeleteResult {
        val items = targets.map { target ->
            val code = try {
                delete(target.rootId, target.fullPath, target.isDirectory)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                SmbErrorCode.UNKNOWN
            }
            BatchDeleteItemResult(
                target = target,
                code = code,
            )
        }
        return BatchDeleteResult(items)
    }
}
