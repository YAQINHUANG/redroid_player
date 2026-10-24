package `is`.xyz.mpv.archive

import `is`.xyz.mpv.smb.SmbWireFileType
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ArchiveManifestParserTest {
    private val volumeSnapshots = """
        "volumeSnapshots":[{"path":"downloads/movie.zip","type":1,"size":2,
            "fileIdentity":"0000000000000001",
            "storageIdentity":"bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb",
            "mtimeTicksAvailable":false,"mtimeTicks":0,
            "changeTimeTicksAvailable":false,"changeTimeTicks":0}],
    """.trimIndent()

    @Test
    fun `严格清单只接受安全的字段类型和唯一 native index`() {
        val json = """{
                "format":"ZIP",
                "canonicalArchivePath":"downloads/movie.zip",
                "volumePaths":["downloads/movie.zip"],
                $volumeSnapshots
                "packedBytes":2,
                "totalUnpackedBytes":2,
                "entries":[{"index":0,"path":"movie.mkv","directory":false,"unpackedBytes":2,"packedBytes":2,"encrypted":false}]
            }""".trimIndent()
        val result = ArchiveManifestParser.parse(json, "downloads")

        assertTrue("解析结果：$result", result is ArchiveContractResult.Success)
        val inspection = (result as ArchiveContractResult.Success).value
        assertEquals("downloads/movie.mkv", inspection.entries.single().relativePath)
        assertEquals("movie.mkv", inspection.entries.single().rawPath)
        assertEquals(listOf("downloads/movie.zip"), inspection.volumeSnapshots.map { it.path })
        assertEquals(SmbWireFileType.REGULAR_FILE, inspection.volumeSnapshots.single().wireType)
    }

    @Test
    fun `缺少全分卷身份快照的清单必须拒绝`() {
        val withoutIdentity = manifestWithEntries("0", withSnapshots = false)

        assertEquals(
            ArchiveContractResult.Failure(ArchiveErrorCode.INVALID_MANIFEST_FIELD),
            ArchiveManifestParser.parse(withoutIdentity, "downloads")
        )
    }

    @Test
    fun `分卷身份错位多余未知类型和非法版本字段必须拒绝`() {
        fun altered(change: (JSONObject) -> Unit): String =
            JSONObject(manifestWithEntries("0")).also(change).toString()
        val malformed = listOf(
            altered { it.getJSONArray("volumeSnapshots").getJSONObject(0).put("path", "downloads/other.zip") },
            altered { it.getJSONArray("volumeSnapshots").put(JSONObject(it.getJSONArray("volumeSnapshots").getJSONObject(0).toString())) },
            altered { it.getJSONArray("volumeSnapshots").getJSONObject(0).put("type", 99) },
            altered { it.getJSONArray("volumeSnapshots").getJSONObject(0).put("size", -1) },
            altered { it.getJSONArray("volumeSnapshots").getJSONObject(0).put("fileIdentity", "0000000000000000") },
            altered { it.getJSONArray("volumeSnapshots").getJSONObject(0).put("mtimeTicks", 1) }
        )
        malformed.forEachIndexed { index, json ->
            assertEquals("非法快照序号 $index", ArchiveContractResult.Failure(ArchiveErrorCode.INVALID_MANIFEST_FIELD),
                ArchiveManifestParser.parse(json, "downloads"))
        }
        val duplicateVolumes = altered { it.getJSONArray("volumePaths").put("downloads/movie.zip") }
        assertTrue(ArchiveManifestParser.parse(duplicateVolumes, "downloads") is ArchiveContractResult.Failure)
    }

    @Test
    fun `双卷快照必须完整且与卷顺序一一对应`() {
        val manifest = """{
            "format":"ZIP",
            "canonicalArchivePath":"downloads/movie.zip",
            "volumePaths":["downloads/movie.z01","downloads/movie.zip"],
            "volumeSnapshots":[
                {"path":"downloads/movie.z01","type":1,"size":3,
                    "fileIdentity":"0000000000000001",
                    "storageIdentity":"bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb",
                    "mtimeTicksAvailable":false,"mtimeTicks":0,
                    "changeTimeTicksAvailable":false,"changeTimeTicks":0},
                {"path":"downloads/movie.zip","type":1,"size":2,
                    "fileIdentity":"0000000000000002",
                    "storageIdentity":"bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb",
                    "mtimeTicksAvailable":false,"mtimeTicks":0,
                    "changeTimeTicksAvailable":false,"changeTimeTicks":0}],
            "packedBytes":5,
            "totalUnpackedBytes":2,
            "entries":[{"index":0,"path":"movie.mkv","directory":false,
                "unpackedBytes":2,"packedBytes":2,"encrypted":false}]
        }""".trimIndent()
        val parsed = ArchiveManifestParser.parse(manifest, "downloads")

        assertTrue("双卷清单：$parsed", parsed is ArchiveContractResult.Success)
        val inspection = (parsed as ArchiveContractResult.Success).value
        assertEquals(listOf("downloads/movie.z01", "downloads/movie.zip"), inspection.volumePaths)
        assertEquals(listOf("0000000000000001", "0000000000000002"),
            inspection.volumeSnapshots.map { it.fileIdentity.indexHex })
        assertEquals("movie.mkv", inspection.entries.single().rawPath)

        val missing = JSONObject(manifest).apply { getJSONArray("volumeSnapshots").remove(1) }
        val swapped = JSONObject(manifest).apply {
            val snapshots = getJSONArray("volumeSnapshots")
            put("volumeSnapshots", JSONArray()
                .put(snapshots.getJSONObject(1))
                .put(snapshots.getJSONObject(0)))
        }
        assertEquals(ArchiveContractResult.Failure(ArchiveErrorCode.INVALID_MANIFEST_FIELD),
            ArchiveManifestParser.parse(missing.toString(), "downloads"))
        assertEquals(ArchiveContractResult.Failure(ArchiveErrorCode.INVALID_MANIFEST_FIELD),
            ArchiveManifestParser.parse(swapped.toString(), "downloads"))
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

    private fun manifestWithEntries(indices: String, withSnapshots: Boolean = true): String {
        val entries = indices.split(",").joinToString(",") { index ->
            "{\"index\":${index.trim()},\"path\":\"movie${index.trim()}.mkv\",\"directory\":false,\"unpackedBytes\":2,\"packedBytes\":2,\"encrypted\":false}"
        }
        val snapshots = if (withSnapshots) volumeSnapshots else ""
        return """{
            "format":"ZIP",
            "canonicalArchivePath":"downloads/movie.zip",
            "volumePaths":["downloads/movie.zip"],
            $snapshots
            "packedBytes":2,
            "totalUnpackedBytes":2,
            "entries":[$entries]
        }""".trimIndent()
    }
}
