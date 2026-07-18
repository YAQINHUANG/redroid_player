package `is`.xyz.mpv.data

/**
 * 会话内凭证存储（V2: Keystore 不可用时的降级方案）
 * 凭证仅在内存中保存（进程生命周期），不持久化；下次启动需重新输入
 */
object SmbSessionStore {
    private val sessionCredentials = mutableMapOf<String, String>()  // host -> pass

    fun put(host: String, pass: String) {
        sessionCredentials[host] = pass
    }

    fun get(host: String): String? = sessionCredentials[host]

    fun remove(host: String) {
        sessionCredentials.remove(host)
    }

    fun clear() {
        sessionCredentials.clear()
    }
}
