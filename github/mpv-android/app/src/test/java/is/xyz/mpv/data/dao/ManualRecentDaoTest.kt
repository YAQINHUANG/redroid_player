package `is`.xyz.mpv.data.dao

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import `is`.xyz.mpv.data.entity.RecentEntity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ManualRecentDaoTest {
    private lateinit var dao: ManualRecentDao

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("recent_manual", Context.MODE_PRIVATE).edit().clear().commit()
        dao = ManualRecentDao(context)
    }

    @Test
    fun `同一 URI 再次记录时只保留最新续播位置`() = runBlocking {
        dao.insert(RecentEntity(uri = "nassmb://smb/r1/Movies/a.mkv", title = "a", position = 100, duration = 1_000, lastPlayed = 10))
        dao.insert(RecentEntity(uri = "nassmb://smb/r1/Movies/a.mkv", title = "a", position = 800, duration = 1_000, lastPlayed = 20))

        val recent = dao.getRecent()

        assertEquals(1, recent.size)
        assertEquals(800, recent.single().position)
        assertEquals(20, recent.single().lastPlayed)
    }

    @Test
    fun `最近播放按时间倒序并遵守上限`() = runBlocking {
        dao.insert(RecentEntity(uri = "nassmb://smb/r1/a.mkv", title = "a", lastPlayed = 10))
        dao.insert(RecentEntity(uri = "nassmb://smb/r1/b.mkv", title = "b", lastPlayed = 30))
        dao.insert(RecentEntity(uri = "nassmb://smb/r1/c.mkv", title = "c", lastPlayed = 20))

        val recent = dao.getRecent(limit = 2)

        assertEquals(listOf("b", "c"), recent.map { it.title })
    }
}
