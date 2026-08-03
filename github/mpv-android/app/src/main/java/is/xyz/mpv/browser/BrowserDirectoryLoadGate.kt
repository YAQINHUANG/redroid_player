package `is`.xyz.mpv.browser

// 只允许最近一次目录加载请求更新页面。
class BrowserDirectoryLoadGate {
    @Volatile
    private var generation = 0L

    @Synchronized
    fun nextRequest(): Long {
        generation += 1
        return generation
    }

    fun isCurrent(request: Long): Boolean = generation == request

    @Synchronized
    fun invalidate() {
        generation += 1
    }
}
