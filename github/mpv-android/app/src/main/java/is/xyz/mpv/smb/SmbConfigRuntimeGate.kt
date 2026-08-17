package `is`.xyz.mpv.smb

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** 进程内串行 SMB 根配置写入、启动加载和根注入，避免交错更新 Native 快照。 */
object SmbConfigRuntimeGate {
    private val mutex = Mutex()

    suspend fun <T> withExclusive(block: suspend () -> T): T = mutex.withLock { block() }

    suspend fun <T> withNonCancellableExclusive(block: suspend () -> T): T =
        mutex.withLock { withContext(NonCancellable) { block() } }
}
