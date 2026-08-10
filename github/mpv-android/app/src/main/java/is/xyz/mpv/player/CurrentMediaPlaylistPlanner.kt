package `is`.xyz.mpv.player

data class CurrentMediaPlaylistPlan(
    val remainingUris: List<String>,
    val nextUri: String?,
    val nextIndex: Int?,
)

object CurrentMediaPlaylistPlanner {
    fun plan(
        playlistUris: List<String>,
        currentIndex: Int?,
        currentUri: String,
    ): CurrentMediaPlaylistPlan {
        val resolvedIndex = currentIndex
            ?.takeIf { it in playlistUris.indices && playlistUris[it] == currentUri }
            ?: playlistUris.indexOf(currentUri)
        if (resolvedIndex < 0) {
            return CurrentMediaPlaylistPlan(playlistUris, nextUri = null, nextIndex = null)
        }

        val nextUri = playlistUris.getOrNull(resolvedIndex + 1)
        val remaining = playlistUris.toMutableList().apply { removeAt(resolvedIndex) }
        return CurrentMediaPlaylistPlan(
            remainingUris = remaining,
            nextUri = nextUri,
            nextIndex = if (nextUri == null) null else resolvedIndex,
        )
    }
}
