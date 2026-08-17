package `is`.xyz.mpv.smb

import `is`.xyz.mpv.data.dao.SmbRootDao
import `is`.xyz.mpv.data.entity.SmbRootEntity
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SmbConfigWriteCoordinatorTest {

    @Test
    fun `取消发生在 DAO 写入后也必须完成 Native 应用而不留下旧快照`() = runTest {
        val oldRoot = root(host = "old-host")
        val newRoot = root(host = "new-host")
        val persisted = CompletableDeferred<Unit>()
        val releasePersist = CompletableDeferred<Unit>()
        val dao = InMemorySmbRootDao(oldRoot) { persisted.complete(Unit); releasePersist.await() }
        val nativeRoot = AtomicReference(oldRoot)
        val coordinator = SmbConfigWriteCoordinator(
            dao = dao,
            applyNative = { applied -> nativeRoot.set(applied); SmbErrorCode.OK }
        )

        val job = launch {
            coordinator.save(newRoot)
        }
        persisted.await()
        job.cancel()
        releasePersist.complete(Unit)
        job.join()

        assertEquals(newRoot, dao.current())
        assertEquals(newRoot, nativeRoot.get())
    }

    @Test
    fun `Native 应用失败必须回滚 DAO 到旧配置`() = runTest {
        val oldRoot = root(host = "old-host")
        val newRoot = root(host = "new-host")
        val dao = InMemorySmbRootDao(oldRoot)
        val rollbackCalled = AtomicReference(false)
        val coordinator = SmbConfigWriteCoordinator(
            dao = dao,
            applyNative = { SmbErrorCode.NETWORK },
            rollbackNative = { _, _ -> rollbackCalled.set(true) }
        )

        val result = runCatching { coordinator.save(newRoot) }

        assertTrue(result.isFailure)
        assertEquals(oldRoot, dao.current())
        assertTrue(rollbackCalled.get())
    }

    @Test
    fun `回滚快照必须来自闸门内最新DAO`() = runTest {
        val currentRoot = root(host = "current-host")
        val newRoot = root(host = "new-host")
        val dao = InMemorySmbRootDao(currentRoot)
        val coordinator = SmbConfigWriteCoordinator(
            dao = dao,
            applyNative = { SmbErrorCode.NETWORK }
        )

        val result = runCatching { coordinator.save(newRoot) }

        assertTrue(result.isFailure)
        assertEquals(currentRoot, dao.current())
    }

    private fun root(host: String) = SmbRootEntity(
        id = 1L,
        displayName = "test",
        host = host,
        user = "user",
        encryptedPass = "encrypted",
        share = "share"
    )

    private class InMemorySmbRootDao(
        initial: SmbRootEntity,
        private val afterUpdate: (suspend () -> Unit)? = null
    ) : SmbRootDao {
        private var value = initial

        fun current(): SmbRootEntity = value

        override suspend fun insert(root: SmbRootEntity): Long {
            value = root.copy(id = if (root.id == 0L) 1L else root.id)
            return value.id
        }

        override suspend fun update(root: SmbRootEntity) {
            value = root
            afterUpdate?.invoke()
        }

        override suspend fun delete(root: SmbRootEntity) {
            value = value.copy(id = 0L)
        }

        override suspend fun getById(id: Long): SmbRootEntity? = value.takeIf { it.id == id }

        override suspend fun getAll(): List<SmbRootEntity> = listOf(value)
    }
}
