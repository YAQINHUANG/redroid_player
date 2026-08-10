package `is`.xyz.mpv.archive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ArchiveManifestParserTest {

    @Test
    fun `严格清单只接受安全的字段类型和唯一 native index`() {
        val json = """{
                "format":"ZIP",
                "canonicalArchivePath":"downloads/movie.zip",
                "volumePaths":["downloads/movie.zip"],
                "packedBytes":2,
                "totalUnpackedBytes":2,
                "entries":[{"index":0,"path":"movie.mkv","directory":false,"unpackedBytes":2,"packedBytes":2,"encrypted":false}]
            }""".trimIndent()
        val result = ArchiveManifestParser.parse(json, "downloads")

        assertTrue("解析结果：$result", result is ArchiveContractResult.Success)
        assertEquals("downloads/movie.mkv", (result as ArchiveContractResult.Success).value.entries.single().relativePath)
    }

    @Test
    fun `畸形 JSON 重复索引负数和错误字段类型拒绝`() {
        val malformed = ArchiveManifestParser.parse("{", "downloads")
        val duplicate = ArchiveManifestParser.parse(manifestWithEntries("0, 0"), "downloads")
        val negative = ArchiveManifestParser.parse(manifestWithEntries("-1"), "downloads")
        val wrongType = ArchiveManifestParser.parse(
            manifestWithEntries("0").replace("\"packedBytes\":2", "\"packedBytes\":\"2\""),
            "downloads"
        )

        assertEquals(ArchiveContractResult.Failure(ArchiveErrorCode.MALFORMED_MANIFEST), malformed)
        assertEquals(ArchiveContractResult.Failure(ArchiveErrorCode.DUPLICATE_ENTRY_INDEX), duplicate)
        assertEquals(ArchiveContractResult.Failure(ArchiveErrorCode.INVALID_MANIFEST_FIELD), negative)
        assertEquals(ArchiveContractResult.Failure(ArchiveErrorCode.INVALID_MANIFEST_FIELD), wrongType)
    }

    @Test
    fun `清单字段失败提供不含路径内容的诊断`() {
        val diagnostics = mutableListOf<String>()
        val result = ArchiveManifestParser.parse(
            """{"format":"ZIP"}""",
            "downloads",
            diagnostics::add
        )

        assertEquals(ArchiveContractResult.Failure(ArchiveErrorCode.INVALID_MANIFEST_FIELD), result)
        assertEquals(listOf("stage=manifest_parse code=INVALID_MANIFEST_FIELD field=canonicalArchivePath"), diagnostics)
    }

    private fun manifestWithEntries(indices: String): String {
        val entries = indices.split(",").joinToString(",") { index ->
            "{\"index\":${index.trim()},\"path\":\"movie${index.trim()}.mkv\",\"directory\":false,\"unpackedBytes\":2,\"packedBytes\":2,\"encrypted\":false}"
        }
        return """{
            "format":"ZIP",
            "canonicalArchivePath":"downloads/movie.zip",
            "volumePaths":["downloads/movie.zip"],
            "packedBytes":2,
            "totalUnpackedBytes":2,
            "entries":[$entries]
        }""".trimIndent()
    }
}
