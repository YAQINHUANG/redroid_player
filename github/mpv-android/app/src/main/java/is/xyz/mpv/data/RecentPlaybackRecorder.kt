package `is`.xyz.mpv.data

import `is`.xyz.mpv.data.dao.RecentDao
import `is`.xyz.mpv.data.entity.RecentEntity
import `is`.xyz.mpv.settings.PathRedactor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class RecentPlaybackRecorder(
    private val recentDao: RecentDao,
    private val nowMillis: () -> Long = System::currentTimeMillis,
) {
    private val writeMutex = Mutex()

    suspend fun getByUri(uri: String): RecentEntity? {
        if (!isRecordableUri(uri)) return null
        return withContext(Dispatchers.IO) { recentDao.getByUri(uri) }
    }

    suspend fun checkpoint(uri: String, positionMs: Long, durationMs: Long): Boolean {
        return write(uri, positionMs, durationMs)
    }

    suspend fun markCompleted(uri: String, durationMs: Long): Boolean {
        val duration = durationMs.coerceAtLeast(0)
        return write(uri, duration, duration)
    }

    suspend fun deleteByUri(uri: String): Boolean {
        if (uri.isBlank()) return false
        return withContext(Dispatchers.IO) {
            writeMutex.withLock { recentDao.deleteByUri(uri) >= 0 }
        }
    }

    suspend fun record(uri: String, positionMs: Long, durationMs: Long): Boolean {
        return checkpoint(uri, positionMs, durationMs)
    }

    private suspend fun write(uri: String, positionMs: Long, durationMs: Long): Boolean {
        if (!isRecordableUri(uri)) return false
        return withContext(Dispatchers.IO) {
            writeMutex.withLock {
                val previous = recentDao.getByUri(uri)
                val item = RecentEntity(
                    id = previous?.id ?: 0L,
                    uri = uri,
                    title = previous?.title ?: titleOf(uri),
                    position = positionMs.coerceAtLeast(0),
                    duration = durationMs.coerceAtLeast(0),
                    lastPlayed = nowMillis(),
                )
                if (recentDao.insert(item) < 0L) return@withLock false

                recentDao.getRecent(Int.MAX_VALUE)
                    .drop(MAX_ITEMS)
                    .all { recentDao.deleteByUri(it.uri) >= 0 }
            }
        }
    }

    private fun titleOf(uri: String): String {
        return uri.substringBefore('?').substringAfterLast('/').ifBlank { uri }
    }

    private fun isRecordableUri(uri: String): Boolean {
        return uri.isNotBlank() && !PathRedactor.containsCredentials(uri) && (
            uri.startsWith("nassmb://") ||
                uri.startsWith("file://") ||
                uri.startsWith("content://")
            )
    }

    companion object {
        const val MAX_ITEMS = 100
    }
}
