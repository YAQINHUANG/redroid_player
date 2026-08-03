package `is`.xyz.mpv.player

import `is`.xyz.mpv.data.dao.QuickAccessDao
import `is`.xyz.mpv.data.entity.QuickAccessEntity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class FavoriteControllerTest {

    @Test
    fun favorite_nassmbUri_parsesRootIdFromUri() {
        val parsed = FavoriteController.parsePath("nassmb://smb/r3/Movies/test.mkv")
        assertNotNull(parsed)
        assertEquals(3L, parsed!!.rootId)
        assertEquals("test.mkv", parsed.displayName)
        assertEquals("smb_video", parsed.type)
    }

    @Test
    fun favorite_smbPath_insertsSmbVideoEntity() = runBlocking {
        val dao = FakeQuickAccessDao()
        val result = FavoriteController.addFavorite(dao, "nassmb://smb/r3/Movies/test.mkv")

        assertTrue(result is AddFavoriteResult.Added)
        assertEquals(1, dao.inserted.size)
        val e = dao.inserted.single()
        assertEquals(3L, e.rootId)
        // path 必须是 pathInShare（与 FileBrowserFragment.addBookmark 一致），
        // 不能是完整 URI，否则 HomeFragment.onQuickAccessClick 会构造双重前缀 URI 损坏
        assertEquals("Movies/test.mkv", e.path)
        assertEquals("test.mkv", e.displayName)
        assertEquals("smb_video", e.type)
    }

    @Test
    fun favorite_localPath_insertsLocalVideoEntity() = runBlocking {
        val dao = FakeQuickAccessDao()
        val result = FavoriteController.addFavorite(dao, "file:///sdcard/test.mp4")

        assertTrue(result is AddFavoriteResult.Added)
        assertEquals(1, dao.inserted.size)
        val e = dao.inserted.single()
        assertNull(e.rootId)
        assertEquals("file:///sdcard/test.mp4", e.path)
        assertEquals("test.mp4", e.displayName)
        assertEquals("local_video", e.type)
    }

    @Test
    fun favorite_duplicatePath_updatesDisplayName() = runBlocking {
        val dao = FakeQuickAccessDao()
        dao.preinsert(
            QuickAccessEntity(
                id = 100,
                rootId = 3L,
                path = "Movies/test.mkv",
                displayName = "OLD",
                type = "smb_video",
                sortOrder = 0
            )
        )

        val result = FavoriteController.addFavorite(dao, "nassmb://smb/r3/Movies/test.mkv")

        assertTrue(result is AddFavoriteResult.Updated)
        assertEquals(0, dao.inserted.size)
        assertEquals(1, dao.updated.size)
        assertEquals(100L, dao.updated.single().id)
        assertEquals("test.mkv", dao.updated.single().displayName)
    }

    @Test
    fun favorite_smbPathWithoutRoot_rejected() = runBlocking {
        assertNull(FavoriteController.parsePath("nassmb://smb/Movies/test.mkv"))

        val dao = FakeQuickAccessDao()
        val result = FavoriteController.addFavorite(dao, "nassmb://smb/Movies/test.mkv")

        assertTrue(result is AddFavoriteResult.RejectedRootMissing)
        assertEquals(0, dao.inserted.size)
        assertEquals(0, dao.updated.size)
    }

    @Test
    fun bookmark_duplicatePath_isIgnored() = runBlocking {
        val dao = FakeQuickAccessDao()
        val item = QuickAccessEntity(
            rootId = 3L,
            path = "Movies/folder",
            displayName = "folder",
            type = "smb_dir",
        )

        assertTrue(FavoriteController.addBookmark(dao, item))
        assertFalse(FavoriteController.addBookmark(dao, item))
        assertEquals(1, dao.getAll().size)
    }

    // 内存版 QuickAccessDao，记录 insert/update 调用以便断言
    private class FakeQuickAccessDao : QuickAccessDao {
        val inserted = mutableListOf<QuickAccessEntity>()
        val updated = mutableListOf<QuickAccessEntity>()
        private val store = mutableListOf<QuickAccessEntity>()

        fun preinsert(item: QuickAccessEntity) {
            store.add(item)
        }

        override suspend fun insert(item: QuickAccessEntity): Long {
            val newId = if (item.id != 0L) item.id else (store.maxOfOrNull { it.id } ?: 0) + 1
            val withId = item.copy(id = newId)
            store.add(withId)
            inserted.add(withId)
            return newId
        }

        override suspend fun update(item: QuickAccessEntity) {
            val idx = store.indexOfFirst { it.id == item.id }
            if (idx >= 0) store[idx] = item
            updated.add(item)
        }

        override suspend fun delete(item: QuickAccessEntity) {
            store.removeAll { it.id == item.id }
        }

        override suspend fun getAll(): List<QuickAccessEntity> = store.toList()
    }
}
