package `is`.xyz.mpv.player

import `is`.xyz.mpv.data.dao.QuickAccessDao
import `is`.xyz.mpv.data.entity.QuickAccessEntity
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FavoriteControllerConcurrencyTest {

    @Test
    fun `并发收藏同一媒体只保留一条`() = runBlocking {
        val firstReadStarted = CountDownLatch(1)
        val releaseFirstRead = CountDownLatch(1)
        val dao = RacingQuickAccessDao(firstReadStarted, releaseFirstRead)

        val first = async(Dispatchers.Default) {
            FavoriteController.addFavorite(dao, "nassmb://smb/r3/Movies/test.mkv")
        }
        assertTrue(firstReadStarted.await(3, TimeUnit.SECONDS))

        val second = async(Dispatchers.Default) {
            FavoriteController.addFavorite(dao, "nassmb://smb/r3/Movies/test.mkv")
        }
        releaseFirstRead.countDown()

        first.await()
        second.await()

        assertEquals(1, dao.getAll().size)
    }

    private class RacingQuickAccessDao(
        private val firstReadStarted: CountDownLatch,
        private val releaseFirstRead: CountDownLatch,
    ) : QuickAccessDao {
        private val items = mutableListOf<QuickAccessEntity>()
        private var readCount = 0

        override suspend fun insert(item: QuickAccessEntity): Long = synchronized(items) {
            val id = if (item.id == 0L) (items.maxOfOrNull { it.id } ?: 0L) + 1L else item.id
            items += item.copy(id = id)
            id
        }

        override suspend fun update(item: QuickAccessEntity) = synchronized(items) {
            val index = items.indexOfFirst { it.id == item.id }
            if (index >= 0) items[index] = item
        }

        override suspend fun delete(item: QuickAccessEntity) {
            synchronized(items) {
            items.removeAll { it.id == item.id }
            }
        }

        override suspend fun getAll(): List<QuickAccessEntity> {
            val snapshot = synchronized(items) { items.toList() }
            if (readCount++ == 0) {
                firstReadStarted.countDown()
                assertTrue(releaseFirstRead.await(3, TimeUnit.SECONDS))
            }
            return snapshot
        }
    }
}
