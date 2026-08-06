package `is`.xyz.mpv.archive

import `is`.xyz.mpv.smb.SmbEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class ArchiveCompressionOptionsTest {
    @Test
    fun `output name gets one lowercase 7z suffix and rejects unsafe names`() {
        assertEquals("movie.7z", ArchiveCompressionPolicy.normalizeOutputName("movie"))
        assertEquals("movie.7z", ArchiveCompressionPolicy.normalizeOutputName("movie.7Z"))
        assertNull(ArchiveCompressionPolicy.normalizeOutputName("a/b"))
        assertNull(ArchiveCompressionPolicy.normalizeOutputName("a:"))
        assertNull(ArchiveCompressionPolicy.normalizeOutputName("a."))
        assertNull(ArchiveCompressionPolicy.normalizeOutputName("a "))
    }

    @Test
    fun `volume input distinguishes blank from invalid numeric text`() {
        assertNull(ArchiveCompressionPolicy.parseVolumeMiB("  "))
        assertEquals(10, ArchiveCompressionPolicy.parseVolumeMiB("10"))
        assertNull(ArchiveCompressionPolicy.parseVolumeMiB("999999999999999999999"))
        assertNull(ArchiveCompressionPolicy.parseVolumeMiB("0"))
    }

    @Test
    fun `volume boundaries are overflow safe and stop at 999`() {
        assertEquals(1, ArchiveCompressionPolicy.volumeCount(0L, 1))
        assertEquals(999, ArchiveCompressionPolicy.volumeCount(999L * 1024L * 1024L, 1))
        assertNull(ArchiveCompressionPolicy.volumeCount(1000L * 1024L * 1024L, 1))
        assertEquals(102400L * 1024L * 1024L, ArchiveCompressionPolicy.volumeBytes(102400))
        assertNull(ArchiveCompressionPolicy.volumeBytes(0))
        assertNull(ArchiveCompressionPolicy.volumeBytes(102401))
    }

    @Test
    fun `planned split paths reserve container overhead and leave actual cap to native`() {
        val oneMiB = 1024L * 1024L
        val exactBoundary = ArchiveCompressionPolicy.plannedVolumeCount(
            estimatedBytes = oneMiB,
            volumeMiB = 1,
            manifestBytes = 128,
            entryCount = 1
        )
        assertTrue(checkNotNull(exactBoundary) > 1)

        val compressibleLargeInput = ArchiveCompressionPolicy.plannedVolumeCount(
            estimatedBytes = 1200L * oneMiB,
            volumeMiB = 1,
            manifestBytes = 128,
            entryCount = 1
        )
        assertEquals(ArchiveCompressionPolicy.MAX_VOLUMES, compressibleLargeInput)
    }

    @Test
    fun `default names distinguish directory single file multiple sources and archive family`() {
        val directory = source("/Movies/Season 1", true)
        val file = source("/Movies/movie.mkv", false)
        val archive = source("/Movies/movie.7z.001", false)
        val at = Instant.parse("2026-08-05T01:02:03Z")
        assertEquals("Season 1.7z", ArchiveCompressionPolicy.defaultOutputName("/Movies", listOf(directory), at))
        assertEquals("movie.7z", ArchiveCompressionPolicy.defaultOutputName("/Movies", listOf(file), at))
        assertEquals("archive-20260805-010203.7z", ArchiveCompressionPolicy.defaultOutputName("/Movies", listOf(directory, file), at))
        assertEquals("movie-archive.7z", ArchiveCompressionPolicy.defaultOutputName("/Movies", listOf(archive), at))
    }

    @Test
    fun `output cannot equal source or be inside selected directory`() {
        val directory = source("/Movies/Season", true)
        val file = source("/Movies/movie.mkv", false)
        assertFalse(ArchiveCompressionPolicy.isOutputIsolated("/Movies/movie.mkv", listOf(file)))
        assertFalse(ArchiveCompressionPolicy.isOutputIsolated("/Movies/Season/movie.7z", listOf(directory)))
        assertTrue(ArchiveCompressionPolicy.isOutputIsolated("/Movies/other.7z", listOf(file)))
    }

    private fun source(path: String, directory: Boolean): ArchiveCompressionSource =
        ArchiveCompressionSource(
            rootId = 1L,
            path = path,
            entry = SmbEntry(path.substringAfterLast('/'), directory, 0L, 0L)
        )
}
