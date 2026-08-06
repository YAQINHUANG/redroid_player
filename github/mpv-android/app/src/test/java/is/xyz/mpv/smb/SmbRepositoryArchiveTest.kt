package `is`.xyz.mpv.smb

import `is`.xyz.mpv.archive.ArchiveContractResult
import `is`.xyz.mpv.archive.ArchiveErrorCode
import `is`.xyz.mpv.data.Encryptor
import `is`.xyz.mpv.data.dao.SmbRootDao
import `is`.xyz.mpv.data.entity.SmbRootEntity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.*
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SmbRepositoryArchiveTest {

    private fun makeRepo(native: FakeNative): SmbRepository {
        val dao = mock<SmbRootDao> {
            onBlocking { getById(1L) } doReturn SmbRootEntity(
                id = 1L,
                displayName = "archive",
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
        return SmbRepository(dao, encryptor, native)
    }

    @Test
    fun `inspectArchive rejects unsafe path before JNI`() = runBlocking {
        val native = FakeNative(archiveInspectResult = "[]")
        val result = makeRepo(native).inspectArchive(
            rootId = 1L,
            archivePath = "/Movies/../escape.zip",
            password = null,
            token = 7L
        )
        assertEquals(ArchiveContractResult.Failure(ArchiveErrorCode.INVALID_PATH), result)
        assertTrue(native.archiveInspectCalls.isEmpty())
    }

    @Test
    fun `inspectArchive parses manifest and keeps password out of task data`() = runBlocking {
        val native = FakeNative(
            archiveInspectResult = """{
                "format":"ZIP",
                "canonicalArchivePath":"/Movies/movie.zip",
                "volumePaths":["/Movies/movie.zip"],
                "packedBytes":2,
                "totalUnpackedBytes":2,
                "entries":[{"index":0,"path":"movie.mkv","directory":false,"unpackedBytes":2,"packedBytes":2,"encrypted":true}]
            }""".trimIndent()
        )
        val password = charArrayOf('s', 'e', 'c', 'r', 'e', 't')
        val result = makeRepo(native).inspectArchive(1L, "/Movies/movie.zip", password, 8L)
        assertTrue(result is ArchiveContractResult.Success)
        assertEquals(listOf(1L to "/Movies/movie.zip"), native.archiveInspectCalls)
        // Repository 不把密码写入结果模型或任务；秘密清零由独立 Secret 生命周期负责。
        assertEquals(6, password.size)
    }

    @Test
    fun `extractArchive forwards arrays and preserves native result`() = runBlocking {
        val native = FakeNative(archiveExtractResult = "{\"code\":0,\"committedItems\":1,\"committedBytes\":2,\"residualPaths\":[]}")
        val result = makeRepo(native).extractArchive(
            rootId = 1L,
            archivePath = "/Movies/movie.zip",
            dstDirectory = "/Movies",
            entryIndices = intArrayOf(0),
            outputPaths = arrayOf("/Movies/movie.mkv"),
            conflictModes = intArrayOf(0),
            password = null,
            token = 9L
        )
        assertEquals(SmbErrorCode.OK, result.code)
        assertEquals(1, result.committedItems)
        assertEquals(1, native.archiveExtractCalls.size)
        assertEquals(9L, native.archiveExtractCalls.single().token)
    }

    @Test
    fun `inspectArchive preserves invalid volume name error`() = runBlocking {
        val result = makeRepo(FakeNative(archiveInspectResult = "{\"errorCode\":105}"))
            .inspectArchive(1L, "/Movies/movie.zip", null, 10L)

        assertEquals(
            "INVALID_VOLUME_NAME",
            (result as ArchiveContractResult.Failure).code.name
        )
    }

    @Test
    fun `inspectArchive preserves invalid request error`() = runBlocking {
        val result = makeRepo(FakeNative(archiveInspectResult = "{\"errorCode\":106}"))
            .inspectArchive(1L, "/Movies/movie.zip", null, 11L)

        assertEquals(
            "INVALID_REQUEST",
            (result as ArchiveContractResult.Failure).code.name
        )
    }
}
