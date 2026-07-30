package `is`.xyz.mpv.smb

import `is`.xyz.mpv.data.Encryptor
import `is`.xyz.mpv.data.dao.SmbRootDao
import `is`.xyz.mpv.data.entity.SmbRootEntity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.mockito.kotlin.*

/**
 * SmbRepository 复制/移动相关单元测试。
 *
 * 验收点：
 * - `copyFile` 同根/跨根 ensure 后委托 native.smbCopyFile
 * - JNI 缺失（UnsatisfiedLinkError）→ NATIVE_UNAVAILABLE
 * - 源根未注册 → NOT_FOUND
 * - native 返回错误码原样转发
 * - `isFileInDirPlayed`（H-2）：活跃 URI 前缀匹配 → 目录含播放文件命中
 */
class SmbRepositoryCopyTest {

    private fun makeRepo(
        rootId: Long = 1L,
        fakeNative: FakeNative = FakeNative()
    ): Pair<SmbRepository, FakeNative> {
        val mockDao = mock<SmbRootDao> {
            onBlocking { getById(rootId) } doReturn SmbRootEntity(
                id = rootId, displayName = "test", host = "192.168.1.50",
                port = 445, user = "user", encryptedPass = "enc",
                share = "Media", subpath = ""
            )
        }
        val mockEncryptor = mock<Encryptor> {
            on { decrypt("enc") } doReturn "secret123"
        }
        return SmbRepository(mockDao, mockEncryptor, fakeNative) to fakeNative
    }

    private fun makeCrossRootRepo(
        srcRootId: Long = 1L,
        dstRootId: Long = 2L,
        fakeNative: FakeNative = FakeNative()
    ): Pair<SmbRepository, FakeNative> {
        val mockDao = mock<SmbRootDao> {
            onBlocking { getById(srcRootId) } doReturn SmbRootEntity(
                id = srcRootId, displayName = "src", host = "192.168.1.50",
                port = 445, user = "user", encryptedPass = "enc",
                share = "Media", subpath = ""
            )
            onBlocking { getById(dstRootId) } doReturn SmbRootEntity(
                id = dstRootId, displayName = "dst", host = "192.168.1.60",
                port = 445, user = "user", encryptedPass = "enc",
                share = "Backup", subpath = ""
            )
        }
        val mockEncryptor = mock<Encryptor> {
            on { decrypt("enc") } doReturn "secret123"
        }
        return SmbRepository(mockDao, mockEncryptor, fakeNative) to fakeNative
    }

    // ---------- copyFile ----------

    @Test
    fun `copyFile_sameRoot_callsNativeSmbCopyFile_andReturnsOk`() = runBlocking {
        val (repo, fake) = makeRepo(rootId = 1L)
        val result = repo.copyFile(srcRootId = 1L, srcPath = "/Movies/a.mkv", dstRootId = 1L, dstPath = "/TV/a.mkv", overwrite = false)
        assertEquals(SmbErrorCode.OK, result.code)
        assertTrue(result.committed)
        assertEquals(1, fake.copyFileCalls.size)
        val call = fake.copyFileCalls[0]
        assertEquals(1L, call.first)
        assertEquals("/Movies/a.mkv", call.second)
        assertEquals(1L, call.third.first)
        assertEquals("/TV/a.mkv", call.third.second)
    }

    @Test
    fun `copyFile_crossRoot_ensuresBothRoots_andCallsNative`() = runBlocking {
        val (repo, fake) = makeCrossRootRepo(srcRootId = 1L, dstRootId = 2L)
        val result = repo.copyFile(srcRootId = 1L, srcPath = "/Movies/a.mkv", dstRootId = 2L, dstPath = "/Backup/a.mkv", overwrite = false)
        assertEquals(SmbErrorCode.OK, result.code)
        assertEquals(1, fake.copyFileCalls.size)
        val call = fake.copyFileCalls[0]
        assertEquals(1L, call.first)
        assertEquals("/Movies/a.mkv", call.second)
        assertEquals(2L, call.third.first)
        assertEquals("/Backup/a.mkv", call.third.second)
    }

    @Test
    fun `copyFile_srcRootNotFound_returnsNotFound`() = runBlocking {
        // DAO 对未注册的 rootId 返回 null
        val mockDao = mock<SmbRootDao> {
            onBlocking { getById(99L) } doReturn null
        }
        val mockEncryptor = mock<Encryptor> {}
        val repo = SmbRepository(mockDao, mockEncryptor, FakeNative())
        val result = repo.copyFile(srcRootId = 99L, srcPath = "/x.mkv", dstRootId = 1L, dstPath = "/y.mkv", overwrite = false)
        assertEquals(SmbErrorCode.NOT_FOUND, result.code)
    }

    @Test
    fun `copyFile_nativeUnavailable_returnsNativeUnavailable`() = runBlocking {
        val (repo, fake) = makeRepo(rootId = 1L)
        fake.copyFileThrowsUle = true
        val result = repo.copyFile(srcRootId = 1L, srcPath = "/Movies/a.mkv", dstRootId = 1L, dstPath = "/TV/a.mkv", overwrite = false)
        assertEquals(SmbErrorCode.NATIVE_UNAVAILABLE, result.code)
    }

    @Test
    fun `copyFile_nativeReturnsError_forwardsError`() = runBlocking {
        val (repo, fake) = makeRepo(rootId = 1L)
        fake.copyFileResult = SmbErrorCode.NETWORK
        val result = repo.copyFile(srcRootId = 1L, srcPath = "/Movies/a.mkv", dstRootId = 1L, dstPath = "/TV/a.mkv", overwrite = false)
        assertEquals(SmbErrorCode.NETWORK, result.code)
    }

    @Test
    fun `copyFile_nativeResult_forwardsCommittedAndExactResidualPaths`() = runBlocking {
        val fake = FakeNative(
            copyFileResult = SmbErrorCode.OK,
            copyFileCommitted = true,
            copyResidualPaths = listOf("root/sub/TV/a.mkv.nasplayer.bak.42")
        )
        val (repo, _) = makeRepo(rootId = 1L, fakeNative = fake)

        val result = repo.copyFile(
            srcRootId = 1L,
            srcPath = "/Movies/a.mkv",
            dstRootId = 1L,
            dstPath = "/TV/a.mkv",
            overwrite = true
        )

        assertTrue(result.committed)
        assertEquals(
            listOf("root/sub/TV/a.mkv.nasplayer.bak.42"),
            result.residualPaths
        )
    }

    // ---------- isFileInDirPlayed (H-2) ----------

    @Test
    fun `isFileInDirPlayed_prefixMatch_returnsTrue`() = runBlocking {
        // 活跃播放 r1/Movies/A.mkv；检查 r1/Movies 目录 → 命中
        val (repo, _) = makeRepo(rootId = 1L, fakeNative = FakeNative(activePlayPath = "nassmb://smb/r1/Movies/A.mkv"))
        assertTrue(repo.isFileInDirPlayed(1L, "/Movies"))
    }

    @Test
    fun `isFileInDirPlayed_prefixMatch_returnsTrue_withTrailingSlash`() = runBlocking {
        val (repo, _) = makeRepo(rootId = 1L, fakeNative = FakeNative(activePlayPath = "nassmb://smb/r1/Movies/A.mkv"))
        assertTrue(repo.isFileInDirPlayed(1L, "/Movies/"))
    }

    @Test
    fun `isFileInDirPlayed_noMatch_returnsFalse`() = runBlocking {
        // 活跃 r1/Movies/A.mkv；检查 r1/TV → 不命中
        val (repo, _) = makeRepo(rootId = 1L, fakeNative = FakeNative(activePlayPath = "nassmb://smb/r1/Movies/A.mkv"))
        assertFalse(repo.isFileInDirPlayed(1L, "/TV"))
    }

    @Test
    fun `isFileInDirPlayed_noActivePlay_returnsFalse`() = runBlocking {
        val (repo, _) = makeRepo(rootId = 1L, fakeNative = FakeNative(activePlayPath = null))
        assertFalse(repo.isFileInDirPlayed(1L, "/Movies"))
    }

    @Test
    fun `isFileInDirPlayed_differentRoot_returnsFalse`() = runBlocking {
        // 活跃 r1/Movies/A.mkv；检查 r2/Movies → 不命中
        val (repo, _) = makeRepo(rootId = 1L, fakeNative = FakeNative(activePlayPath = "nassmb://smb/r1/Movies/A.mkv"))
        assertFalse(repo.isFileInDirPlayed(2L, "/Movies"))
    }

    @Test
    fun `isFileInDirPlayed_similarPrefixNotMatch_returnsFalse`() = runBlocking {
        // 活跃 r1/Movies2/A.mkv；检查 r1/Movies → 不应误命中（前缀必须含 / 分隔）
        val (repo, _) = makeRepo(rootId = 1L, fakeNative = FakeNative(activePlayPath = "nassmb://smb/r1/Movies2/A.mkv"))
        assertFalse(repo.isFileInDirPlayed(1L, "/Movies"))
    }

    @Test
    fun `isFileInDirPlayed_nestedDir_returnsTrue`() = runBlocking {
        // 活跃 r1/Movies/Action/A.mkv；检查 r1/Movies → 命中（嵌套也算）
        val (repo, _) = makeRepo(rootId = 1L, fakeNative = FakeNative(activePlayPath = "nassmb://smb/r1/Movies/Action/A.mkv"))
        assertTrue(repo.isFileInDirPlayed(1L, "/Movies"))
    }
}
