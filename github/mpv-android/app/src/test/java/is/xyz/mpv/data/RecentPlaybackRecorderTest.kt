package `is`.xyz.mpv.data

import `is`.xyz.mpv.data.dao.RecentDao
import `is`.xyz.mpv.data.entity.RecentEntity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class RecentPlaybackRecorderTest {
    @Test
    fun `记录播放时保存文件名与续播位置`() = runBlocking {
        val dao = FakeRecentDao()
        val recorder = RecentPlaybackRecorder(dao) { 1234L }

        recorder.record("nassmb://smb/r7/Movies/My.Movie.mkv", positionMs = 12_000, durationMs = 90_000)

        assertEquals(1, dao.items.size)
        assertEquals("My.Movie.mkv", dao.items.single().title)
        assertEquals(12_000, dao.items.single().position)
        assertEquals(90_000, dao.items.single().duration)
        assertEquals(1234L, dao.items.single().lastPlayed)
    }

    private class FakeRecentDao : RecentDao {
        val items = mutableListOf<RecentEntity>()

        override suspend fun insert(item: RecentEntity): Long {
            items.removeAll { it.uri == item.uri }
            items += item
            return item.id
        }

        override suspend fun getRecent(limit: Int): List<RecentEntity> = items.take(limit)
        override suspend fun getByUri(uri: String): RecentEntity? = items.firstOrNull { it.uri == uri }
        override suspend fun deleteByUri(uri: String) {
            items.removeAll { it.uri == uri }
        }
    }
}
