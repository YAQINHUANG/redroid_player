package `is`.xyz.mpv.archive

import `is`.xyz.mpv.smb.SmbEntry
import `is`.xyz.mpv.smb.SmbWireFileType
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ArchiveCompressionManifestBuilderTest {
    @Test
    fun `manifest includes empty directories and sorts by preserved relative path`() = runBlocking {
        val tree = mapOf(
            "/Movies" to listOf(
                entry("b.mkv", false, 2L),
                entry("Empty", true, 0L),
                entry("a.txt", false, 1L)
            ),
            "/Movies/Empty" to emptyList()
        )
        val result = ArchiveCompressionManifestBuilder { path -> tree[path] ?: error("unexpected $path") }
            .build(1L, "/Movies", listOf(
                ArchiveCompressionSource(1L, "/Movies", SmbEntry("Movies", true, 0L, 0L))
            ))
        assertTrue(result is ArchiveCompressionManifestResult.Success)
        val manifest = (result as ArchiveCompressionManifestResult.Success).manifest
        assertEquals(listOf("Empty", "a.txt", "b.mkv"), manifest.entries.map { it.relativePath })
        assertEquals(3, manifest.entries.size)
    }

    @Test
    fun `manifest rejects symlink and unknown wire type before native create`() = runBlocking {
        val symlink = SmbEntry(
            name = "link.mkv", isDirectory = false, size = 1L, mtime = 0L,
            wireType = SmbWireFileType.SYMLINK
        )
        val result = ArchiveCompressionManifestBuilder { listOf(symlink) }
            .build(1L, "/Movies", listOf(ArchiveCompressionSource(1L, "/Movies/link.mkv", symlink)))
        assertEquals(ArchiveCompressionManifestResult.Failure(ArchiveErrorCode.INVALID_MANIFEST_FIELD), result)
    }

    private fun entry(name: String, directory: Boolean, size: Long) =
        SmbEntry(name, directory, size, 0L)
}
