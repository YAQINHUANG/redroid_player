package `is`.xyz.mpv.trash

import `is`.xyz.mpv.data.Encryptor
import `is`.xyz.mpv.data.dao.RecycleBinDao
import `is`.xyz.mpv.data.dao.RecycleBinTransactionStore
import `is`.xyz.mpv.data.dao.SmbRootDao
import `is`.xyz.mpv.data.entity.RecycleBinEntity
import `is`.xyz.mpv.data.entity.SmbRootEntity
import `is`.xyz.mpv.smb.FakeNative
import `is`.xyz.mpv.smb.SmbErrorCode
import `is`.xyz.mpv.smb.SmbNative
import `is`.xyz.mpv.smb.SmbRepository
import `is`.xyz.mpv.smb.SmbRoot
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.Assert.*
import org.mockito.kotlin.*

// RecycleBinManager 单元测试：
// - resolveDeleteMode: 根据 trashRelativePath/trashVerified 决定永久删除或回收
// - restore: B7 防护 + ALREADY_EXISTS
// - cleanExpired: 30天过期清理调 purge
class RecycleBinManagerTest {

    private fun makeRepo(native: SmbNative = FakeNative()): SmbRepository {
        val mockDao = mock<SmbRootDao> {
            onBlocking { getById(1L) } doReturn SmbRootEntity(
                id = 1L, displayName = "test", host = "h", port = 445,
                user = "u", encryptedPass = "enc", share = "s", subpath = "")
        }
        val mockEncryptor = mock<Encryptor> { on { decrypt("enc") } doReturn "p" }
        return SmbRepository(mockDao, mockEncryptor, native)
    }

    private fun makeRoot(trash: String?, verified: Boolean) = SmbRoot(
        id = 1, displayName = "", host = "", port = 445, user = "", share = "",
        subpath = "", trashRelativePath = trash, trashVerified = verified, sortOrder = 0)

    private fun makeTransactionalManager(native: SmbNative): RecycleBinManager =
        RecycleBinManager(
            makeRepo(native),
            mock<RecycleBinDao>(),
            mock<RecycleBinTransactionStore>()
        )

    @Test
    fun `无trashRelativePath时永久删除`() {
        val mgr = RecycleBinManager(makeRepo())
        assertEquals(DeleteMode.PERMANENT, mgr.resolveDeleteMode(makeRoot(null, false)))
    }

    @Test
    fun `trashVerified为true时回收删除`() {
        val mgr = RecycleBinManager(makeRepo())
        assertEquals(DeleteMode.RECYCLABLE, mgr.resolveDeleteMode(makeRoot(".trash", true)))
    }

    @Test
    fun `trash未验证时永久删除`() {
        val mgr = RecycleBinManager(makeRepo())
        assertEquals(DeleteMode.PERMANENT, mgr.resolveDeleteMode(makeRoot(".trash", false)))
    }

    @Test
    fun `恢复时原路径已存在文件返回ALREADY_EXISTS`() = runBlocking {
        val native = FakeNative(restoreResult = SmbErrorCode.ALREADY_EXISTS)
        val mgr = makeTransactionalManager(native)
        val item = RecycleBinEntity(
            id = 1L, rootId = 1L, origPath = "/Movies/old.mkv",
            trashPath = "/.trash/old.mkv", deletedAt = 1L, isDirectory = false
        )
        val err = mgr.restore(item)
        assertEquals(SmbErrorCode.ALREADY_EXISTS, err)
    }

    @Test
    fun `恢复时原文件正在播放返回FILE_IN_USE`() = runBlocking {
        val native = FakeNative(
            restoreResult = SmbErrorCode.OK,
            activePlayPath = "nassmb://smb/r1/Movies/old.mkv"
        )
        val mgr = makeTransactionalManager(native)
        val item = RecycleBinEntity(
            id = 1L, rootId = 1L, origPath = "/Movies/old.mkv",
            trashPath = "/.trash/old.mkv", deletedAt = 1L, isDirectory = false
        )
        val err = mgr.restore(item)
        assertEquals(SmbErrorCode.FILE_IN_USE, err)
    }

    @Test
    fun `过期项清理时调purge`() {
        runBlocking {
            val mockNative = mock<SmbNative> {
                on { smbAddRoot(any(), any(), any(), any(), any(), any(), any()) } doReturn SmbErrorCode.OK
                on { smbPurgeFromTrash(1L, "/.trash/old.mkv", false) } doReturn SmbErrorCode.OK
            }
            val mgr = makeTransactionalManager(mockNative)
            val now = System.currentTimeMillis()
            val expired = RecycleBinEntity(
                id = 1, rootId = 1, origPath = "/old.mkv", trashPath = "/.trash/old.mkv",
                deletedAt = now - 31L * 24 * 3600 * 1000, isDirectory = false)
            mgr.cleanExpired(listOf(expired), now)
            verify(mockNative).smbPurgeFromTrash(1L, "/.trash/old.mkv", false)
        }
    }

    @Test
    fun `目录回收项使用rmdir策略并保留NOT_EMPTY`() = runBlocking {
        val native = FakeNative(purgeResult = SmbErrorCode.NOT_EMPTY)
        val mgr = makeTransactionalManager(native)
        val item = RecycleBinEntity(
            id = 1L, rootId = 1L, origPath = "/old-folder",
            trashPath = "/.trash/old-folder", deletedAt = 1L, isDirectory = true
        )

        val code = mgr.purge(item)

        assertEquals(SmbErrorCode.NOT_EMPTY, code)
        assertEquals(true, native.purgeCalls.single().third)
    }

    @Test
    fun `未过期项不清理`() {
        runBlocking {
            val mockNative = mock<SmbNative> {
                on { smbAddRoot(any(), any(), any(), any(), any(), any(), any()) } doReturn SmbErrorCode.OK
            }
            val mgr = makeTransactionalManager(mockNative)
            val now = System.currentTimeMillis()
            val fresh = RecycleBinEntity(
                id = 1, rootId = 1, origPath = "/old.mkv", trashPath = "/.trash/old.mkv",
                deletedAt = now - 10L * 24 * 3600 * 1000, isDirectory = false)  // 10天前，未过期
            mgr.cleanExpired(listOf(fresh), now)
            verify(mockNative, never()).smbPurgeFromTrash(any(), any(), any())
        }
    }
}
