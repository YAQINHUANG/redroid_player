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
        normalizeUri: (String) -> String = { it },
    ): CurrentMediaPlaylistPlan {
        val deletedUri = normalizeUri(currentUri)
        fun isDeleted(uri: String) = normalizeUri(uri) == deletedUri
        val resolvedIndex = currentIndex
            ?.takeIf { it in playlistUris.indices && isDeleted(playlistUris[it]) }
            ?: playlistUris.indexOfFirst(::isDeleted)
        if (resolvedIndex < 0) {
            return CurrentMediaPlaylistPlan(playlistUris, nextUri = null, nextIndex = null)
        }

        val nextUri = playlistUris.subList(resolvedIndex + 1, playlistUris.size).firstOrNull { !isDeleted(it) }
        val remaining = playlistUris.filterNot(::isDeleted)
        return CurrentMediaPlaylistPlan(
            remainingUris = remaining,
            nextUri = nextUri,
            nextIndex = nextUri?.let { playlistUris.subList(0, resolvedIndex).count { !isDeleted(it) } },
        )
    }
}
