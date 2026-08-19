package `is`.xyz.mpv.trash

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import `is`.xyz.mpv.data.Encryptor
import `is`.xyz.mpv.data.dao.ManualRecycleBinDao
import `is`.xyz.mpv.data.dao.ManualRecycleBinTransactionStore
import `is`.xyz.mpv.data.dao.RecycleBinDao
import `is`.xyz.mpv.data.dao.SmbRootDao
import `is`.xyz.mpv.data.entity.PendingRecycleBinEntity
import `is`.xyz.mpv.data.entity.RecycleBinEntity
import `is`.xyz.mpv.data.entity.SmbRootEntity
import `is`.xyz.mpv.fileoperation.FileStatResult
import `is`.xyz.mpv.smb.FakeNative
import `is`.xyz.mpv.smb.SmbEntry
import `is`.xyz.mpv.smb.SmbErrorCode
import `is`.xyz.mpv.smb.SmbRepository
import `is`.xyz.mpv.smb.SmbWireFileType
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.*
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RecycleBinPersistenceRecoveryTest {

    private lateinit var appContext: Context

    @Before
    fun setUp() {
        appContext = ApplicationProvider.getApplicationContext()
        clearPersistentStores()
    }

    @After
    fun tearDown() {
        clearPersistentStores()
    }

    @Test
    fun `重建生产store后按精确路径恢复不同目录同名文件`() = runBlocking {
        val firstStore = ManualRecycleBinTransactionStore(appContext)
        firstStore.put(pending("op-a", "dirA/a.mkv", ".trash/.op-a-a.mkv"))
        firstStore.put(pending("op-b", "dirB/a.mkv", ".trash/.op-b-a.mkv"))

        val secondRegistry = ManualRecycleBinDao(appContext)
        val secondStore = ManualRecycleBinTransactionStore(appContext)
        val manager = RecycleBinManager(
            makeRepo(),
            secondRegistry,
            secondStore,
            statReader = { _, path ->
                when (path) {
                    "dirA/a.mkv", "dirB/a.mkv" -> FileStatResult(null, SmbErrorCode.NOT_FOUND)
                    ".trash/.op-a-a.mkv", ".trash/.op-b-a.mkv" -> existingFile(path)
                    else -> FileStatResult(null, SmbErrorCode.NOT_FOUND)
                }
            },
        )

        assertEquals(2, manager.recoverPending())
        assertTrue(secondStore.getAll().isEmpty())
        assertEquals(
            listOf(
                "dirA/a.mkv" to ".trash/.op-a-a.mkv",
                "dirB/a.mkv" to ".trash/.op-b-a.mkv",
            ),
            secondRegistry.getAll().sortedBy { it.origPath }.map { it.origPath to it.trashPath },
        )
    }

    @Test
    fun `重建生产store后未执行rename的pending不得生成registry`() = runBlocking {
        val firstStore = ManualRecycleBinTransactionStore(appContext)
        firstStore.put(pending("op-unmoved", "dirA/a.mkv", ".trash/.op-unmoved-a.mkv"))

        val secondRegistry = ManualRecycleBinDao(appContext)
        val secondStore = ManualRecycleBinTransactionStore(appContext)
        val manager = RecycleBinManager(
            makeRepo(),
            secondRegistry,
            secondStore,
            statReader = { _, path ->
                when (path) {
                    "dirA/a.mkv" -> existingFile(path)
                    else -> FileStatResult(null, SmbErrorCode.NOT_FOUND)
                }
            },
        )

        assertEquals(0, manager.recoverPending())
        assertTrue(secondStore.getAll().isEmpty())
        assertTrue(secondRegistry.getAll().isEmpty())
    }

    @Test
    fun `rename成功且首次registry写入前进程死亡仍可按持久化精确路径恢复`() = runBlocking {
        val firstStore = ManualRecycleBinTransactionStore(appContext)
        val unavailableRegistry = object : RecycleBinDao {
            override suspend fun insert(item: RecycleBinEntity): Long = error("registry unavailable")
            override suspend fun delete(item: RecycleBinEntity) = Unit
            override suspend fun getByRoot(rootId: Long) = emptyList<RecycleBinEntity>()
            override suspend fun getAll() = emptyList<RecycleBinEntity>()
            override suspend fun deleteOlderThan(before: Long) = 0
        }
        val firstManager = RecycleBinManager(
            makeRepo(FakeNative(restoreResult = SmbErrorCode.PERMISSION_DENIED)),
            unavailableRegistry,
            firstStore,
            operationIdFactory = { "op-crash-window" },
            clock = { 100L },
        )

        assertEquals(
            SmbErrorCode.UNKNOWN,
            firstManager.recycle(1L, "dirA/a.mkv", ".trash", false).code,
        )

        // 模拟进程死亡后的全新生产存储对象；不能依赖前一实例的内存状态。
        val secondRegistry = ManualRecycleBinDao(appContext)
        val secondStore = ManualRecycleBinTransactionStore(appContext)
        val recoveredManager = RecycleBinManager(
            makeRepo(),
            secondRegistry,
            secondStore,
            statReader = { _, path ->
                when (path) {
                    "dirA/a.mkv" -> FileStatResult(null, SmbErrorCode.NOT_FOUND)
                    ".trash/.op-crash-window-a.mkv" -> existingFile(path)
                    else -> FileStatResult(null, SmbErrorCode.NOT_FOUND)
                }
            },
        )

        assertEquals(1, recoveredManager.recoverPending())
        assertTrue(secondStore.getAll().isEmpty())
        assertEquals(
            listOf("dirA/a.mkv" to ".trash/.op-crash-window-a.mkv"),
            secondRegistry.getAll().map { it.origPath to it.trashPath },
        )
    }

    private fun pending(operationId: String, origPath: String, trashPath: String) = PendingRecycleBinEntity(
        operationId = operationId,
        rootId = 1L,
        origPath = origPath,
        trashPath = trashPath,
        deletedAt = 100L,
        isDirectory = false,
        operation = "MOVE",
    )

    private fun existingFile(path: String) = FileStatResult(
        SmbEntry(path.substringAfterLast('/'), false, 0L, 0L, SmbWireFileType.REGULAR_FILE),
        SmbErrorCode.OK,
    )

    private fun makeRepo(native: FakeNative = FakeNative()): SmbRepository {
        val roots = mock<SmbRootDao> {
            onBlocking { getById(1L) } doReturn SmbRootEntity(
                id = 1L,
                displayName = "test",
                host = "host",
                port = 445,
                user = "user",
                encryptedPass = "enc",
                share = "share",
            )
        }
        val encryptor = mock<Encryptor> { on { decrypt("enc") } doReturn "password" }
        return SmbRepository(roots, encryptor, native)
    }

    private fun clearPersistentStores() {
        appContext.getSharedPreferences("recycle_bin_manual", Context.MODE_PRIVATE).edit().clear().commit()
        appContext.getSharedPreferences("recycle_bin_transactions", Context.MODE_PRIVATE).edit().clear().commit()
    }
}
