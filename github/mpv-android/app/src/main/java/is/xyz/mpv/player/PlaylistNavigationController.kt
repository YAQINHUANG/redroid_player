package `is`.xyz.mpv.player

object PlaylistNavigationController {

    fun targetIndex(
        playlistCount: Int?,
        playlistPos: Int?,
        playlistPlayingPos: Int?,
        delta: Int,
    ): Int? {
        if (delta == 0) return null
        val count = playlistCount?.takeIf { it > 0 } ?: return null
        val current = playlistPlayingPos ?: playlistPos ?: return null
        if (current !in 0 until count) return null
        return (current + delta).takeIf { it in 0 until count }
    }
}
