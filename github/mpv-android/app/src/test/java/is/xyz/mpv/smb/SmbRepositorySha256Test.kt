package `is`.xyz.mpv.smb

import `is`.xyz.mpv.data.Encryptor
import `is`.xyz.mpv.data.dao.SmbRootDao
import `is`.xyz.mpv.data.entity.SmbRootEntity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.*

class SmbRepositorySha256Test {

    private fun makeRepo(fakeNative: FakeNative = FakeNative()): Pair<SmbRepository, FakeNative> {
        val dao = mock<SmbRootDao> {
            onBlocking { getById(1L) } doReturn SmbRootEntity(
                id = 1L,
                displayName = "test",
                host = "192.168.1.50",
                port = 445,
                user = "user",
                encryptedPass = "enc",
                share = "Media",
                subpath = ""
            )
        }
        val encryptor = mock<Encryptor> {
            on { decrypt("enc") } doReturn "secret123"
        }
        return SmbRepository(dao, encryptor, fakeNative) to fakeNative
    }

    @Test
    fun `安全路径计算散列前注入根配置并调用 Native`() = runBlocking {
        val (repo, native) = makeRepo()
        native.sha256Result = "a".repeat(64)

        assertEquals("a".repeat(64), repo.sha256(1L, "/M3/source.mp4"))
        assertEquals(listOf(""), native.addRootCalls)
        assertEquals(listOf(1L to "/M3/source.mp4"), native.sha256Calls)
    }

    @Test
    fun `不安全路径不触发根注入或 Native 读取`() = runBlocking {
        val (repo, native) = makeRepo()

        assertNull(repo.sha256(1L, "/M3/../escape.mp4"))
        assertTrue(native.addRootCalls.isEmpty())
        assertTrue(native.sha256Calls.isEmpty())
    }

    @Test
    fun `JNI 缺失时返回空值而不崩溃`() = runBlocking {
        val (repo, native) = makeRepo()
        native.sha256ThrowsUle = true

        assertNull(repo.sha256(1L, "/M3/source.mp4"))
    }
}
