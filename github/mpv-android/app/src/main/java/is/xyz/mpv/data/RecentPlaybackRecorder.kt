package `is`.xyz.mpv.data

import `is`.xyz.mpv.data.dao.RecentDao
import `is`.xyz.mpv.data.entity.RecentEntity

class RecentPlaybackRecorder(
    private val recentDao: RecentDao,
    private val nowMillis: () -> Long = System::currentTimeMillis,
) {
    suspend fun record(uri: String, positionMs: Long, durationMs: Long) {
        if (uri.isBlank()) return

        recentDao.insert(
            RecentEntity(
                uri = uri,
                title = uri.substringBefore('?').substringAfterLast('/').ifBlank { uri },
                position = positionMs.coerceAtLeast(0),
                duration = durationMs.coerceAtLeast(0),
                lastPlayed = nowMillis(),
            ),
        )
    }
}
