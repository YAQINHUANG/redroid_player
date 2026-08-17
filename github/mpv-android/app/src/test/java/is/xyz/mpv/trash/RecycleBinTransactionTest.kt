package `is`.xyz.mpv.trash

import `is`.xyz.mpv.data.Encryptor
import `is`.xyz.mpv.data.dao.RecycleBinDao
import `is`.xyz.mpv.data.dao.SmbRootDao
import `is`.xyz.mpv.data.entity.PendingRecycleBinEntity
import `is`.xyz.mpv.data.entity.RecycleBinEntity
import `is`.xyz.mpv.data.entity.SmbRootEntity
import `is`.xyz.mpv.fileoperation.FileStatResult
import `is`.xyz.mpv.smb.FakeNative
import `is`.xyz.mpv.smb.SmbErrorCode
import `is`.xyz.mpv.smb.SmbNative
import `is`.xyz.mpv.smb.SmbPathPolicy
import `is`.xyz.mpv.smb.SmbRepository
import `is`.xyz.mpv.smb.SmbEntry
import `is`.xyz.mpv.smb.SmbWireFileType
import `is`.xyz.mpv.data.dao.RecycleBinTransactionStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.*

class RecycleBinTransactionTest {

    private open class MemoryRegistry : RecycleBinDao {
        val items = mutableListOf<RecycleBinEntity>()
        override suspend fun insert(item: RecycleBinEntity): Long {
            items.removeAll { it.operationId == item.operationId }
            items += item.copy(id = if (item.id == 0L) items.size.toLong() + 1 else item.id)
            return items.last().id
        }
        override suspend fun delete(item: RecycleBinEntity) { items.removeAll { it.id == item.id } }
        override suspend fun getByRoot(rootId: Long) = items.filter { it.rootId == rootId }
        override suspend fun getAll() = items.toList()
        override suspend fun deleteOlderThan(before: Long): Int {
            val old = items.filter { it.deletedAt < before }
            items.removeAll(old.toSet())
            return old.size
        }
    }

    private class MemoryPending : RecycleBinTransactionStore {
        val items = linkedMapOf<String, PendingRecycleBinEntity>()
        override suspend fun put(item: PendingRecycleBinEntity) { items[item.operationId] = item }
        override suspend fun getAll() = items.values.toList()
        override suspend fun remove(operationId: String) { items.remove(operationId) }
    }

    private fun makeRepo(native: SmbNative): SmbRepository {
        val dao = mock<SmbRootDao> {
            onBlocking { getById(1L) } doReturn SmbRootEntity(
                id = 1L, displayName = "test", host = "h", port = 445,
                user = "u", encryptedPass = "enc", share = "s", subpath = ""
            )
        }
        val encryptor = mock<Encryptor> { on { decrypt("enc") } doReturn "p" }
        return SmbRepository(dao, encryptor, native)
    }

    @Test
    fun `同名文件使用不同权威trashPath并可分别恢复`() = runBlocking {
        val registry = MemoryRegistry()
        val pending = MemoryPending()
        val ids = ArrayDeque(listOf("op-a", "op-b"))
        val native = FakeNative()
        val manager = RecycleBinManager(
            makeRepo(native), registry, pending,
            operationIdFactory = { ids.removeFirst() }, clock = { 100L }
        )

        val first = manager.recycle(1L, "Movies/a.mkv", ".trash", false)
        val second = manager.recycle(1L, "Movies/a.mkv", ".trash", false)

        assertEquals(0, first.code)
        assertEquals(0, second.code)
        assertTrue(first.item!!.trashPath != second.item!!.trashPath)
        assertEquals(
            listOf(first.item!!.trashPath, second.item!!.trashPath),
            native.moveToTrashCalls.map { it.third }
        )
        assertTrue("成功回收结果必须携带 registry 的权威 ID", first.item!!.id > 0L)
        assertTrue("成功回收结果必须携带独立 registry ID", second.item!!.id > 0L)
        assertTrue(first.item!!.id != second.item!!.id)
        assertEquals(2, registry.items.size)
        assertTrue(pending.items.isEmpty())
    }

    @Test
    fun `registry写入失败时不向UI报告成功并保留可恢复状态`() = runBlocking {
        val pending = MemoryPending()
        val registry = object : MemoryRegistry() {
            override suspend fun insert(item: RecycleBinEntity): Long = error("registry unavailable")
        }
        val manager = RecycleBinManager(
            makeRepo(FakeNative(restoreResult = 0)), registry, pending,
            operationIdFactory = { "op-fail" }, clock = { 100L }
        )

        val result = manager.recycle(1L, "Movies/a.mkv", ".trash", false)

        assertEquals(99, result.code)
        assertTrue(result.item == null)
        assertTrue(pending.items.isEmpty())
    }

    @Test
    fun `registry写入失败且恢复失败时保留精确pending路径`() = runBlocking {
        val pending = MemoryPending()
        val registry = object : MemoryRegistry() {
            override suspend fun insert(item: RecycleBinEntity): Long = error("registry unavailable")
        }
        val manager = RecycleBinManager(
            makeRepo(FakeNative(restoreResult = SmbErrorCode.PERMISSION_DENIED)),
            registry,
            pending,
            operationIdFactory = { "op-crash" },
            clock = { 100L }
        )

        val result = manager.recycle(1L, "Movies/a.mkv", ".trash", false)

        assertEquals(SmbErrorCode.UNKNOWN, result.code)
        assertEquals("Movies/a.mkv", pending.items.getValue("op-crash").origPath)
        assertEquals(".trash/.op-crash-a.mkv", pending.items.getValue("op-crash").trashPath)
    }

    @Test
    fun `协程取消不会被回收事务吞掉`() = runBlocking {
        val pending = object : RecycleBinTransactionStore {
            override suspend fun put(item: PendingRecycleBinEntity) {
                throw CancellationException("cancelled")
            }

            override suspend fun getAll() = emptyList<PendingRecycleBinEntity>()

            override suspend fun remove(operationId: String) = Unit
        }
        val manager = RecycleBinManager(
            makeRepo(FakeNative()), MemoryRegistry(), pending,
            operationIdFactory = { "op-cancel" }, clock = { 100L }
        )

        var cancelled = false
        try {
            manager.recycle(1L, "Movies/a.mkv", ".trash", false)
        } catch (_: CancellationException) {
            cancelled = true
        }

        assertTrue(cancelled)
    }

    @Test
    fun `重启后只按pending中的orig和trash精确路径晋级registry`() = runBlocking {
        val registry = MemoryRegistry()
        val pending = MemoryPending()
        pending.items["op-recover"] = PendingRecycleBinEntity(
            operationId = "op-recover",
            rootId = 1L,
            origPath = "Movies/a.mkv",
            trashPath = ".trash/op-recover-a.mkv",
            deletedAt = 100L,
            isDirectory = false
        )
        val native = FakeNative(
            lastError = "3:not found",
            statResults = mutableMapOf(
                ".trash/op-recover-a.mkv" to
                    """{"name":"a","type":1}"""
            )
        )
        val repo = makeRepo(native)
        assertTrue(SmbPathPolicy.isSafePath(".trash/op-recover-a.mkv"))
        val manager = RecycleBinManager(
            repo,
            registry,
            pending,
            statReader = { _, path ->
                if (path == "Movies/a.mkv") {
                    FileStatResult(null, 3)
                } else {
                    FileStatResult(
                        SmbEntry("a", false, 0L, 0L, SmbWireFileType.REGULAR_FILE),
                        0
                    )
                }
            }
        )

        assertEquals(1, manager.recoverPending())
        assertEquals(".trash/op-recover-a.mkv", registry.items.single().trashPath)
        assertTrue(pending.items.isEmpty())
    }

    @Test
    fun `恢复成功由管理器同时收敛远端与registry`() = runBlocking {
        val registry = MemoryRegistry()
        val pending = MemoryPending()
        val item = RecycleBinEntity(
            id = 7L,
            rootId = 1L,
            origPath = "Movies/a.mkv",
            trashPath = ".trash/.op-a-a.mkv",
            deletedAt = 100L,
            isDirectory = false,
            operationId = "op-a"
        )
        registry.items += item
        val manager = RecycleBinManager(
            makeRepo(FakeNative(restoreResult = SmbErrorCode.OK)),
            registry,
            pending
        )

        assertEquals(
            SmbErrorCode.OK,
            manager.restore(item)
        )
        assertTrue("远端恢复成功后 registry 必须由同一管理器删除", registry.items.isEmpty())
        assertTrue("恢复事务完成后不得残留 pending", pending.items.isEmpty())
    }

    @Test
    fun `清理成功由管理器同时收敛远端与registry`() = runBlocking {
        val registry = MemoryRegistry()
        val pending = MemoryPending()
        val item = RecycleBinEntity(
            id = 8L,
            rootId = 1L,
            origPath = "Movies/dir",
            trashPath = ".trash/.op-dir-dir",
            deletedAt = 100L,
            isDirectory = true,
            operationId = "op-dir"
        )
        registry.items += item
        val manager = RecycleBinManager(
            makeRepo(FakeNative(purgeResult = SmbErrorCode.OK)),
            registry,
            pending
        )

        assertEquals(
            SmbErrorCode.OK,
            manager.purge(item)
        )
        assertTrue("远端清理成功后 registry 必须由同一管理器删除", registry.items.isEmpty())
        assertTrue("清理事务完成后不得残留 pending", pending.items.isEmpty())
    }

    @Test
    fun `重启后恢复事务按精确路径收敛registry`() = runBlocking {
        val registry = MemoryRegistry()
        val pending = MemoryPending()
        val item = RecycleBinEntity(
            id = 9L,
            rootId = 1L,
            origPath = "Movies/a.mkv",
            trashPath = ".trash/.op-a-a.mkv",
            deletedAt = 100L,
            isDirectory = false,
            operationId = "move-a"
        )
        registry.items += item
        pending.items["restore-a"] = PendingRecycleBinEntity(
            operationId = "restore-a",
            rootId = item.rootId,
            origPath = item.origPath,
            trashPath = item.trashPath,
            deletedAt = item.deletedAt,
            isDirectory = item.isDirectory,
            operation = "RESTORE",
            registryId = item.id
        )
        val manager = RecycleBinManager(
            makeRepo(FakeNative()),
            registry,
            pending,
            statReader = { _, path ->
                if (path == item.origPath) {
                    FileStatResult(
                        SmbEntry("a.mkv", false, 0L, 0L, SmbWireFileType.REGULAR_FILE),
                        SmbErrorCode.OK
                    )
                } else {
                    FileStatResult(null, SmbErrorCode.NOT_FOUND)
                }
            }
        )

        assertEquals(1, manager.recoverPending())
        assertTrue(registry.items.isEmpty())
        assertTrue(pending.items.isEmpty())
    }

    @Test
    fun `重启后清理事务仅在trash精确路径消失时收敛registry`() = runBlocking {
        val registry = MemoryRegistry()
        val pending = MemoryPending()
        val item = RecycleBinEntity(
            id = 10L,
            rootId = 1L,
            origPath = "Movies/dir",
            trashPath = ".trash/.op-dir-dir",
            deletedAt = 100L,
            isDirectory = true,
            operationId = "move-dir"
        )
        registry.items += item
        pending.items["purge-dir"] = PendingRecycleBinEntity(
            operationId = "purge-dir",
            rootId = item.rootId,
            origPath = item.origPath,
            trashPath = item.trashPath,
            deletedAt = item.deletedAt,
            isDirectory = item.isDirectory,
            operation = "PURGE",
            registryId = item.id
        )
        val manager = RecycleBinManager(
            makeRepo(FakeNative()),
            registry,
            pending,
            statReader = { _, _ -> FileStatResult(null, SmbErrorCode.NOT_FOUND) }
        )

        assertEquals(1, manager.recoverPending())
        assertTrue(registry.items.isEmpty())
        assertTrue(pending.items.isEmpty())
    }

    @Test
    fun `恢复事务registryId命中但路径不一致时不得删除错误条目`() = runBlocking {
        val registry = MemoryRegistry()
        val pending = MemoryPending()
        val unrelated = RecycleBinEntity(
            id = 11L,
            rootId = 1L,
            origPath = "Movies/other.mkv",
            trashPath = ".trash/.other-mkv",
            deletedAt = 100L,
            isDirectory = false,
            operationId = "move-other"
        )
        registry.items += unrelated
        pending.items["restore-mismatch"] = PendingRecycleBinEntity(
            operationId = "restore-mismatch",
            rootId = 1L,
            origPath = "Movies/a.mkv",
            trashPath = ".trash/.a-mkv",
            deletedAt = 100L,
            isDirectory = false,
            operation = "RESTORE",
            registryId = unrelated.id
        )
        val manager = RecycleBinManager(
            makeRepo(FakeNative()),
            registry,
            pending,
            statReader = { _, path ->
                if (path == "Movies/a.mkv") {
                    FileStatResult(
                        SmbEntry("a.mkv", false, 0L, 0L, SmbWireFileType.REGULAR_FILE),
                        SmbErrorCode.OK
                    )
                } else {
                    FileStatResult(null, SmbErrorCode.NOT_FOUND)
                }
            }
        )

        assertEquals(1, manager.recoverPending())
        assertEquals(listOf(unrelated), registry.items)
        assertTrue(pending.items.isEmpty())
    }
}
