package `is`.xyz.mpv.data

import `is`.xyz.mpv.data.dao.RecentDao
import `is`.xyz.mpv.data.entity.RecentEntity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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

    @Test
    fun `记录超过100条时只保留最近100条`() = runBlocking {
        val dao = FakeRecentDao()
        var now = 0L
        val recorder = RecentPlaybackRecorder(dao) { ++now }

        repeat(101) { index ->
            recorder.record(
                uri = "nassmb://smb/r1/Movies/$index.mkv",
                positionMs = index.toLong(),
                durationMs = 10_000,
            )
        }

        assertEquals(100, dao.items.size)
        assertEquals("nassmb://smb/r1/Movies/100.mkv", dao.items.maxBy { it.lastPlayed }.uri)
        assertEquals(false, dao.items.any { it.uri.endsWith("/0.mkv") })
    }

    @Test
    fun `检查点和查询使用同一URI事实源`() = runBlocking {
        val dao = FakeRecentDao()
        val recorder = RecentPlaybackRecorder(dao) { 2000L }

        assertTrue(recorder.checkpoint("file:///Movies/a.mkv", 12_000, 90_000))

        val item = recorder.getByUri("file:///Movies/a.mkv")
        assertEquals(12_000L, item?.position)
        assertEquals(90_000L, item?.duration)
    }

    @Test
    fun `标记完成把位置写到时长`() = runBlocking {
        val dao = FakeRecentDao()
        val recorder = RecentPlaybackRecorder(dao) { 3000L }

        assertTrue(recorder.markCompleted("content://media/video/7", 60_000))

        assertEquals(60_000, dao.items.single().position)
        assertEquals(60_000, dao.items.single().duration)
    }

    @Test
    fun `删除历史后查询为空`() = runBlocking {
        val dao = FakeRecentDao()
        val recorder = RecentPlaybackRecorder(dao)
        recorder.checkpoint("nassmb://smb/r1/a.mkv", 1_000, 10_000)

        assertTrue(recorder.deleteByUri("nassmb://smb/r1/a.mkv"))
        assertNull(recorder.getByUri("nassmb://smb/r1/a.mkv"))
    }

    @Test
    fun `删除无效历史不重新写入凭据`() = runBlocking {
        val dao = FakeRecentDao()
        val recorder = RecentPlaybackRecorder(dao)
        dao.items += RecentEntity(1L, "bad://stale", "stale", 0L, 0L, 1L)

        assertTrue(recorder.deleteByUri("bad://stale"))
        assertTrue(dao.items.isEmpty())
    }

    @Test
    fun `含明文凭据的URI不写入历史`() = runBlocking {
        val dao = FakeRecentDao()
        val recorder = RecentPlaybackRecorder(dao)

        assertFalse(recorder.checkpoint("nassmb://user:secret@smb/r1/a.mkv", 1_000, 10_000))
        assertTrue(dao.items.isEmpty())
    }

    private class FakeRecentDao : RecentDao {
        val items = mutableListOf<RecentEntity>()

        override suspend fun insert(item: RecentEntity): Long {
            items.removeAll { it.uri == item.uri }
            items += item
            return item.id
        }

        override suspend fun getRecent(limit: Int): List<RecentEntity> =
            items.sortedByDescending { it.lastPlayed }.take(limit)
        override suspend fun getByUri(uri: String): RecentEntity? = items.firstOrNull { it.uri == uri }
        override suspend fun deleteByUri(uri: String): Int {
            val before = items.size
            items.removeAll { it.uri == uri }
            return if (items.size == before) 0 else 1
        }
    }
}
