package `is`.xyz.mpv.smb

import `is`.xyz.mpv.data.Encryptor
import `is`.xyz.mpv.data.dao.SmbRootDao
import `is`.xyz.mpv.data.entity.SmbRootEntity
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.Assert.*
import org.mockito.kotlin.*

class SmbRepositoryTest {

    private fun makeMockSetup(
        rootId: Long = 1L,
        fakeNative: FakeNative = FakeNative(),
        subpath: String = ""
    ): Triple<SmbRepository, SmbRootDao, FakeNative> {
        val mockDao = mock<SmbRootDao> {
            onBlocking { getById(rootId) } doReturn SmbRootEntity(
                id = rootId, displayName = "test", host = "192.168.1.50",
                port = 445, user = "user", encryptedPass = "enc",
                share = "Media", subpath = subpath
            )
        }
        val mockEncryptor = mock<Encryptor> {
            on { decrypt("enc") } doReturn "secret123"
        }
        val repo = SmbRepository(mockDao, mockEncryptor, fakeNative)
        return Triple(repo, mockDao, fakeNative)
    }

    @Test
    fun `删除非空目录返回NOT_EMPTY`() = runBlocking {
        val (repo, _, _) = makeMockSetup(fakeNative = FakeNative(rmdirResult = SmbErrorCode.NOT_EMPTY))
        val err = repo.delete(1L, "/some/dir", isDir = true)
        assertEquals(SmbErrorCode.NOT_EMPTY, err)
    }

    @Test
    fun `删除正在播放文件返回FILE_IN_USE`() = runBlocking {
        val fakeNative = FakeNative(activePlayPath = "nassmb://smb/r1/Movies/playing.mkv")
        val (repo, _, _) = makeMockSetup(fakeNative = fakeNative)
        val err = repo.delete(1L, "/Movies/playing.mkv", isDir = false)
        assertEquals(SmbErrorCode.FILE_IN_USE, err)
    }

    @Test
    fun `删除未播放文件正常调用smbUnlink`() = runBlocking {
        val fakeNative = FakeNative(activePlayPath = null, deleteResult = SmbErrorCode.OK)
        val (repo, _, _) = makeMockSetup(fakeNative = fakeNative)
        val err = repo.delete(1L, "/Movies/test.mkv", isDir = false)
        assertEquals(SmbErrorCode.OK, err)
    }

    @Test
    fun `verify_trash成功时返回OK`() = runBlocking {
        val (repo, _, _) = makeMockSetup(fakeNative = FakeNative(verifyTrashResult = SmbErrorCode.OK))
        val err = repo.verifyTrash(1L, ".trash")
        assertEquals(SmbErrorCode.OK, err)
    }

    @Test
    fun `verify_trash无权限时返回PERMISSION_DENIED`() = runBlocking {
        val (repo, _, _) = makeMockSetup(fakeNative = FakeNative(verifyTrashResult = SmbErrorCode.PERMISSION_DENIED))
        val err = repo.verifyTrash(1L, ".trash")
        assertEquals(SmbErrorCode.PERMISSION_DENIED, err)
    }

    @Test
    fun `重命名冲突返回ALREADY_EXISTS`() = runBlocking {
        val (repo, _, _) = makeMockSetup(fakeNative = FakeNative(renameResult = SmbErrorCode.ALREADY_EXISTS))
        val err = repo.rename(1L, "/old.mkv", "/existing.mkv")
        assertEquals(SmbErrorCode.ALREADY_EXISTS, err)
    }

    @Test
    fun `新建文件夹成功返回OK`() = runBlocking {
        val (repo, _, _) = makeMockSetup(fakeNative = FakeNative(mkdirResult = SmbErrorCode.OK))
        val err = repo.mkdir(1L, "/NewFolder")
        assertEquals(SmbErrorCode.OK, err)
    }

    @Test
    fun `属性查询超时保留Native错误码`() = runBlocking {
        val (repo, _, _) = makeMockSetup(
            fakeNative = FakeNative(lastError = "${SmbErrorCode.TIMEOUT}:timed out")
        )

        val result = repo.statWithResult(1L, "/Movies/a.mkv")

        assertNull(result.entry)
        assertEquals(SmbErrorCode.TIMEOUT, result.code)
    }

    @Test
    fun `重命名和新建拒绝目录穿越`() = runBlocking {
        val (repo, _, _) = makeMockSetup()

        assertEquals(
            SmbErrorCode.PROTOCOL,
            repo.rename(1L, "/safe.mkv", "/../escaped.mkv")
        )
        assertEquals(
            SmbErrorCode.PROTOCOL,
            repo.mkdir(1L, "/safe/../escaped")
        )
    }

    @Test
    fun `持久化根子路径穿越时不得注入Native`() = runBlocking {
        val fakeNative = FakeNative()
        val (repo, _, _) = makeMockSetup(
            fakeNative = fakeNative,
            subpath = "/v15_acceptance_1/../escape"
        )

        val result = repo.listDir(1L, "/")

        assertTrue(result is SmbRepository.ListResult.Error)
        assertEquals(SmbErrorCode.PROTOCOL, (result as SmbRepository.ListResult.Error).code)
        assertTrue(fakeNative.addRootCalls.isEmpty())
    }

    @Test
    fun `移动到回收站成功返回OK`() = runBlocking {
        val fakeNative = FakeNative(moveToTrashResult = SmbErrorCode.OK, activePlayPath = null)
        val (repo, _, _) = makeMockSetup(fakeNative = fakeNative)
        val err = repo.moveToTrash(1L, "/Movies/test.mkv", ".trash")
        assertEquals(SmbErrorCode.OK, err)
    }

    @Test
    fun `移动正在播放文件到回收站返回FILE_IN_USE`() = runBlocking {
        val fakeNative = FakeNative(
            moveToTrashResult = SmbErrorCode.OK,
            activePlayPath = "nassmb://smb/r1/Movies/playing.mkv"
        )
        val (repo, _, _) = makeMockSetup(fakeNative = fakeNative)
        val err = repo.moveToTrash(1L, "/Movies/playing.mkv", ".trash")
        assertEquals(SmbErrorCode.FILE_IN_USE, err)
    }
}
