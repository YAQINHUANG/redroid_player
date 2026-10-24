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
    fun `总大小计算空目录返回零`() = runBlocking {
        val (repo, _, _) = makeMockSetup(fakeNative = FakeNative(listDirResult = "[]"))

        assertEquals(0L, repo.calculateTotalSize(1L, "/Movies", isDir = true))
    }

    @Test
    fun `总大小计算拒绝不安全路径且不访问Native`() = runBlocking {
        val fakeNative = FakeNative()
        val (repo, _, _) = makeMockSetup(fakeNative = fakeNative)

        assertNull(repo.calculateTotalSize(1L, "/Movies/../escape", isDir = true))
        assertTrue(fakeNative.addRootCalls.isEmpty())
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
    fun `目录查询保留Native稳定错误码`() = runBlocking {
        val expectedCodes = listOf(
            SmbErrorCode.AUTH_FAILED,
            SmbErrorCode.PERMISSION_DENIED,
            SmbErrorCode.TIMEOUT,
            SmbErrorCode.NETWORK,
            SmbErrorCode.NOT_FOUND,
            SmbErrorCode.PROTOCOL,
            SmbErrorCode.UNKNOWN,
        )

        for (expectedCode in expectedCodes) {
            val (repo, _, _) = makeMockSetup(
                fakeNative = FakeNative(
                    listDirResult = null,
                    lastError = "$expectedCode:stable error",
                )
            )

            val result = repo.listDir(1L, "/Movies")

            assertTrue(result is SmbRepository.ListResult.Error)
            assertEquals(
                expectedCode,
                (result as SmbRepository.ListResult.Error).code,
            )
        }
    }

    @Test
    fun `Native同一次调用返回的目录错误对象优先于全局last-error`() = runBlocking {
        val (repo, _, _) = makeMockSetup(
            fakeNative = FakeNative(
                listDirResult = "{\"errorCode\":${SmbErrorCode.TIMEOUT}}",
                lastError = "${SmbErrorCode.NETWORK}:stale",
            )
        )

        val result = repo.listDir(1L, "/Movies")

        assertTrue(result is SmbRepository.ListResult.Error)
        assertEquals(SmbErrorCode.TIMEOUT, (result as SmbRepository.ListResult.Error).code)
    }

    @Test
    fun `动态JSON空白格式的错误对象仍按错误码处理`() = runBlocking {
        val (repo, _, _) = makeMockSetup(
            fakeNative = FakeNative(
                listDirResult = "{ \"message\": \"timed out\", \"errorCode\" : ${SmbErrorCode.TIMEOUT} }",
                lastError = "${SmbErrorCode.NETWORK}:stale",
            )
        )

        val result = repo.listDir(1L, "/Movies")

        assertTrue(result is SmbRepository.ListResult.Error)
        assertEquals(SmbErrorCode.TIMEOUT, (result as SmbRepository.ListResult.Error).code)
    }

    @Test
    fun `正常属性JSON中的文本errorCode不得被误判`() = runBlocking {
        val (repo, _, _) = makeMockSetup()
        val parser = SmbRepository::class.java
            .getDeclaredMethod("parseJsonErrorCode", String::class.java)
            .apply { isAccessible = true }

        val parsed = parser.invoke(repo, """{"name":"literal errorCode:6"}""")

        assertNull(parsed)
    }

    @Test
    fun `Native同一次调用返回的属性错误对象优先于全局last-error`() = runBlocking {
        val (repo, _, _) = makeMockSetup(
            fakeNative = FakeNative(
                statResult = "{\"errorCode\":${SmbErrorCode.PERMISSION_DENIED}}",
                lastError = "${SmbErrorCode.NETWORK}:stale",
            )
        )

        val result = repo.statWithResult(1L, "/Movies/a.mkv")

        assertNull(result.entry)
        assertEquals(SmbErrorCode.PERMISSION_DENIED, result.code)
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
    fun `根注入在配置闸门内重新读取最新DAO快照`() = runBlocking {
        val oldRoot = SmbRootEntity(
            id = 1L,
            displayName = "old",
            host = "old-host",
            user = "user",
            encryptedPass = "enc",
            share = "Media"
        )
        val newRoot = oldRoot.copy(host = "new-host")
        var reads = 0
        val dao = mock<SmbRootDao> {
            onBlocking { getById(1L) } doAnswer {
                reads++
                if (reads == 1) oldRoot else newRoot
            }
        }
        val fakeNative = FakeNative()
        val encryptor = mock<Encryptor> {
            on { decrypt("enc") } doReturn "secret123"
        }
        val repo = SmbRepository(dao, encryptor, fakeNative)

        assertEquals(SmbErrorCode.OK, repo.delete(1L, "/Movies/test.mkv", isDir = false))
        assertEquals(listOf("new-host"), fakeNative.addRootHosts)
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

    @Test
    fun `所有破坏性操作在仓库层拒绝空路径和共享根`() = runBlocking {
        val fakeNative = FakeNative()
        val (repo, _, _) = makeMockSetup(fakeNative = fakeNative)

        for (rootPath in listOf("", "/", "//")) {
            assertEquals(SmbErrorCode.PROTOCOL, repo.delete(1L, rootPath, isDir = false))
            assertEquals(SmbErrorCode.PROTOCOL, repo.delete(1L, rootPath, isDir = true))
            assertEquals(SmbErrorCode.PROTOCOL, repo.rename(1L, rootPath, "/target"))
            assertEquals(SmbErrorCode.PROTOCOL, repo.rename(1L, "/source", rootPath))
            assertEquals(SmbErrorCode.PROTOCOL, repo.mkdir(1L, rootPath))
            assertEquals(SmbErrorCode.PROTOCOL, repo.moveToTrash(1L, rootPath, ".trash"))
            assertEquals(SmbErrorCode.PROTOCOL, repo.moveToTrash(1L, "/source", rootPath))
            assertEquals(SmbErrorCode.PROTOCOL, repo.restoreFromTrash(1L, rootPath, "/target"))
            assertEquals(SmbErrorCode.PROTOCOL, repo.restoreFromTrash(1L, ".trash/source", rootPath))
            assertEquals(SmbErrorCode.PROTOCOL, repo.purgeFromTrash(1L, rootPath, false))
            assertEquals(SmbErrorCode.PROTOCOL, repo.verifyTrash(1L, rootPath))
            assertEquals(
                SmbErrorCode.PROTOCOL,
                repo.copyFile(1L, rootPath, 1L, "/target", overwrite = true).code,
            )
            assertEquals(
                SmbErrorCode.PROTOCOL,
                repo.copyFile(1L, "/source", 1L, rootPath, overwrite = true).code,
            )
        }

        assertTrue(fakeNative.addRootCalls.isEmpty())
        assertTrue(fakeNative.copyFileCalls.isEmpty())
    }
}
