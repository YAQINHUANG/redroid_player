package `is`.xyz.mpv.browser

// 播放器删除结果与 onResume 共用的一次性目录刷新闸门。
class BrowserDeletionRefreshGate {
    private var pending = false

    @Synchronized
    fun requestRefresh() {
        pending = true
    }

    @Synchronized
    fun consume(): Boolean {
        if (!pending) return false
        pending = false
        return true
    }
}
