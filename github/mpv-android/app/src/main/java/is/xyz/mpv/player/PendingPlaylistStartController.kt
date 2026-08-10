package `is`.xyz.mpv.player

sealed class PlaylistStartAction {
    data object None : PlaylistStartAction()
    data object Wait : PlaylistStartAction()
    data object Accept : PlaylistStartAction()
    data object FallbackZero : PlaylistStartAction()
    data class Switch(val index: Int) : PlaylistStartAction()
}

// 在首个 START_FILE 前核对点击项，避免错误首项进入历史和轨道偏好。
class PendingPlaylistStartController {
    private var targetIndex: Int? = null
    private var switchIssued = false
    private var waitAttempts = 0

    @Synchronized
    fun begin(startIndex: Int?) {
        targetIndex = startIndex?.takeIf { it >= 0 }
        switchIssued = false
        waitAttempts = 0
    }

    @Synchronized
    fun onStartFile(
        playlistCount: Int?,
        playlistPos: Int?,
        playlistPlayingPos: Int? = playlistPos,
    ): PlaylistStartAction {
        val target = targetIndex ?: return PlaylistStartAction.None
        if (target == 0) {
            clear()
            return PlaylistStartAction.Accept
        }
        if (playlistCount == null || playlistCount <= target) {
            if (waitAttempts++ < MAX_WAIT_ATTEMPTS) return PlaylistStartAction.Wait
            clear()
            return PlaylistStartAction.FallbackZero
        }
        // START_FILE 过渡期间 playlist-pos 可能仍是旧项，playing-pos 才是本次实际启动项。
        if ((playlistPlayingPos ?: playlistPos) == target) {
            clear()
            return PlaylistStartAction.Accept
        }
        if (!switchIssued) {
            switchIssued = true
            waitAttempts = 0
            return PlaylistStartAction.Switch(target)
        }
        if (waitAttempts++ < MAX_WAIT_ATTEMPTS) return PlaylistStartAction.Wait
        clear()
        return PlaylistStartAction.FallbackZero
    }

    @Synchronized
    fun clear() {
        targetIndex = null
        switchIssued = false
        waitAttempts = 0
    }

    companion object {
        private const val MAX_WAIT_ATTEMPTS = 20
    }
}
