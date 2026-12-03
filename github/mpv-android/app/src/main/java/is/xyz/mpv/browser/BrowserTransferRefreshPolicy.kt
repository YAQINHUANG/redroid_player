package `is`.xyz.mpv.browser

import `is`.xyz.mpv.fileoperation.FileOperationTask
import `is`.xyz.mpv.fileoperation.FileOperationType
import `is`.xyz.mpv.fileoperation.TaskState

/** 判断文件操作终态是否影响当前浏览目录。 */
internal object BrowserTransferRefreshPolicy {

    private val terminalStates = setOf(
        TaskState.COMPLETED,
        TaskState.FAILED,
        TaskState.CANCELED
    )

    fun shouldRefresh(
        previousState: TaskState?,
        task: FileOperationTask,
        currentRootId: Long?,
        currentPath: String
    ): Boolean {
        if (task.state !in terminalStates || previousState in terminalStates || currentRootId == null) {
            return false
        }

        val normalizedCurrentPath = normalizePath(currentPath)
        val destinationAffected = task.dstRootId == currentRootId &&
            (parentPath(task.dstPath) == normalizedCurrentPath ||
                (task.type == FileOperationType.EXTRACT &&
                    normalizePath(task.dstPath) == normalizedCurrentPath))
        val sourceAffected = task.type == FileOperationType.MOVE &&
            task.srcRootId == currentRootId &&
            parentPath(task.srcPath) == normalizedCurrentPath
        return destinationAffected || sourceAffected
    }

    private fun parentPath(path: String): String {
        val normalized = normalizePath(path)
        val separator = normalized.lastIndexOf('/')
        return if (separator < 0) "" else normalized.substring(0, separator)
    }

    private fun normalizePath(path: String): String =
        path.trim('/').split('/').filter { it.isNotEmpty() }.joinToString("/")
}
