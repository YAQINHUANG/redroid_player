package `is`.xyz.mpv.smb

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap

/**
 * 压缩、TXT 保存和恢复共用的目录级进程内锁。锁内只串行同一 root/目录，
 * 不持有 registry 文件锁，也不把正文或密码放入锁键。
 */
class SmbMutationCoordinator {
    private val locks = ConcurrentHashMap<String, Mutex>()

    suspend fun <T> withDirectory(rootId: Long, directory: String, block: suspend () -> T): T {
        val key = "$rootId:${directory.trim('/')}"
        return locks.computeIfAbsent(key) { Mutex() }.withLock { block() }
    }

    companion object {
        /** 同一进程内所有 SmbRepository 实例必须共享这张锁表。 */
        val global = SmbMutationCoordinator()
    }
}
