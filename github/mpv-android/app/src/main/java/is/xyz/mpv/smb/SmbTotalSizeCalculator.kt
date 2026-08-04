package `is`.xyz.mpv.smb

import java.util.ArrayDeque
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** 递归计算文件或文件夹中的文件总大小；读取不完整时返回 null。 */
class SmbTotalSizeCalculator(
    private val listDir: suspend (String) -> List<SmbEntry>?,
    private val stat: suspend (String) -> SmbEntry?
) {
    suspend fun calculate(path: String, isDir: Boolean): Long? {
        if (!SmbPathPolicy.isSafePath(path)) return null
        return try {
            if (!isDir) return stat(path)?.size?.takeIf { it >= 0L }

            val pending = ArrayDeque<String>()
            val visited = mutableSetOf<String>()
            pending.addLast(path)
            var total = 0L
            while (pending.isNotEmpty()) {
                currentCoroutineContext().ensureActive()
                val directoryPath = pending.removeFirst()
                if (!visited.add(directoryPath)) continue
                val entries = listDir(directoryPath) ?: return null
                for (entry in entries) {
                    if (!SmbPathPolicy.isValidName(entry.name)) return null
                    val childPath = if (directoryPath.trim('/').isEmpty()) {
                        entry.name
                    } else {
                        "${directoryPath.trimEnd('/')}/${entry.name}"
                    }
                    if (!SmbPathPolicy.isSafePath(childPath)) return null
                    if (entry.isDirectory) {
                        pending.addLast(childPath)
                        continue
                    }
                    if (entry.size < 0L) return null
                    total = try {
                        Math.addExact(total, entry.size)
                    } catch (_: ArithmeticException) {
                        return null
                    }
                }
            }
            total
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }
}
