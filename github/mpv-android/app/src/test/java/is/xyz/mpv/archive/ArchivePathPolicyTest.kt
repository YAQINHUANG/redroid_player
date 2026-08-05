package `is`.xyz.mpv.archive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ArchivePathPolicyTest {

    @Test
    fun `安全相对条目只拼接到当前 SMB 文件夹`() {
        assertEquals(
            ArchiveContractResult.Success("downloads/current/video/episode.mkv"),
            ArchivePathPolicy.resolveEntryPath("downloads/current", "video/episode.mkv")
        )
        assertEquals(
            "downloads/current/video/episode.mkv",
            ArchivePathPolicy.normalizeEntryPath("downloads/current", "video/episode.mkv")
        )
    }

    @Test
    fun `危险条目不修正且返回稳定错误`() {
        listOf(
            "/absolute" to ArchiveErrorCode.INVALID_PATH,
            "\\\\server\\share" to ArchiveErrorCode.INVALID_PATH,
            "C:/drive" to ArchiveErrorCode.INVALID_PATH,
            "a/../escape" to ArchiveErrorCode.INVALID_PATH,
            "a/./file" to ArchiveErrorCode.INVALID_PATH,
            "a//file" to ArchiveErrorCode.INVALID_PATH,
            "a\\file" to ArchiveErrorCode.INVALID_PATH,
            "a\u0000file" to ArchiveErrorCode.INVALID_PATH,
            "file:stream" to ArchiveErrorCode.INVALID_PATH
        ).forEach { (rawPath, expected) ->
            val result = ArchivePathPolicy.resolveEntryPath("downloads/current", rawPath)
            assertEquals(ArchiveContractResult.Failure(expected), result)
            assertNull(ArchivePathPolicy.normalizeEntryPath("downloads/current", rawPath))
        }
    }

    @Test
    fun `条目深度和 UTF8 字节限制严格边界`() {
        val depth64 = (1..64).joinToString("/") { "a" }
        val depth65 = (1..65).joinToString("/") { "a" }
        assertEquals(
            ArchiveContractResult.Success("downloads/current/$depth64"),
            ArchivePathPolicy.resolveEntryPath("downloads/current", depth64)
        )
        assertEquals(
            ArchiveContractResult.Failure(ArchiveErrorCode.PATH_TOO_DEEP),
            ArchivePathPolicy.resolveEntryPath("downloads/current", depth65)
        )
        assertEquals(
            ArchiveContractResult.Success("downloads/current/${"界".repeat(341)}"),
            ArchivePathPolicy.resolveEntryPath("downloads/current", "界".repeat(341))
        )
        assertEquals(
            ArchiveContractResult.Failure(ArchiveErrorCode.PATH_TOO_LONG),
            ArchivePathPolicy.resolveEntryPath("downloads/current", "界".repeat(342))
        )
    }
}
