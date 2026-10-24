package `is`.xyz.mpv.archive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ArchiveVolumeResolverTest {

    @Test
    fun `任意 ZIP 分卷按 z01 排序并以 zip 入口`() {
        val result = ArchiveVolumeResolver.resolve(
            selected = ArchiveVolume(7L, "downloads/movie.z02"),
            candidates = listOf(
                ArchiveVolume(7L, "downloads/movie.zip"),
                ArchiveVolume(7L, "downloads/movie.z01"),
                ArchiveVolume(7L, "downloads/movie.z02")
            )
        )

        assertTrue(result is ArchiveContractResult.Success)
        val set = (result as ArchiveContractResult.Success).value
        assertEquals(ArchiveFormat.ZIP, set.format)
        assertEquals("downloads/movie.zip", set.canonicalArchivePath)
        assertEquals(
            listOf("downloads/movie.z01", "downloads/movie.z02", "downloads/movie.zip"),
            set.volumePaths
        )
    }

    @Test
    fun `任意 7z 分卷支持补零编号并定位 001`() {
        val result = ArchiveVolumeResolver.resolve(
            selected = ArchiveVolume(7L, "downloads/backup.7z.002"),
            candidates = listOf(
                ArchiveVolume(7L, "downloads/backup.7z.001"),
                ArchiveVolume(7L, "downloads/backup.7z.002")
            )
        )

        assertTrue(result is ArchiveContractResult.Success)
        val set = (result as ArchiveContractResult.Success).value
        assertEquals(ArchiveFormat.SEVEN_Z, set.format)
        assertEquals("downloads/backup.7z.001", set.canonicalArchivePath)
    }

    @Test
    fun `同目录其他归档和隐藏临时卷不会进入所选族`() {
        val selected = ArchiveVolume(7L, "downloads/backup.7z.001")
        val candidates = ArchiveVolumeResolver.candidatesFor(
            selected,
            listOf(
                selected,
                ArchiveVolume(7L, "downloads/backup.7z.002"),
                ArchiveVolume(7L, "downloads/other.zip"),
                ArchiveVolume(7L, "downloads/.token.tmp.7z")
            )
        )

        assertEquals(
            listOf(selected, ArchiveVolume(7L, "downloads/backup.7z.002")),
            candidates
        )
        assertTrue(ArchiveVolumeResolver.resolve(selected, candidates) is ArchiveContractResult.Success)
    }

    @Test
    fun `任意新旧 RAR 分卷定位首卷`() {
        val newRar = ArchiveVolumeResolver.resolve(
            selected = ArchiveVolume(7L, "downloads/series.part002.rar"),
            candidates = listOf(
                ArchiveVolume(7L, "downloads/series.part001.rar"),
                ArchiveVolume(7L, "downloads/series.part002.rar")
            )
        )
        val oldRar = ArchiveVolumeResolver.resolve(
            selected = ArchiveVolume(7L, "downloads/classic.r01"),
            candidates = listOf(
                ArchiveVolume(7L, "downloads/classic.rar"),
                ArchiveVolume(7L, "downloads/classic.r00"),
                ArchiveVolume(7L, "downloads/classic.r01")
            )
        )

        assertTrue(newRar is ArchiveContractResult.Success)
        assertEquals(
            "downloads/series.part001.rar",
            (newRar as ArchiveContractResult.Success).value.canonicalArchivePath
        )
        assertTrue(oldRar is ArchiveContractResult.Success)
        assertEquals(
            "downloads/classic.rar",
            (oldRar as ArchiveContractResult.Success).value.canonicalArchivePath
        )
    }

    @Test
    fun `跨根跨目录混合 basename 和未知扩展拒绝`() {
        val cases = listOf(
            ArchiveVolumeResolver.resolve(
                ArchiveVolume(7L, "downloads/movie.z01"),
                listOf(ArchiveVolume(8L, "downloads/movie.zip"))
            ) to ArchiveErrorCode.CROSS_ROOT,
            ArchiveVolumeResolver.resolve(
                ArchiveVolume(7L, "downloads/movie.z01"),
                listOf(ArchiveVolume(7L, "other/movie.zip"))
            ) to ArchiveErrorCode.CROSS_DIRECTORY,
            ArchiveVolumeResolver.resolve(
                ArchiveVolume(7L, "downloads/movie.z01"),
                listOf(ArchiveVolume(7L, "downloads/other.zip"))
            ) to ArchiveErrorCode.MIXED_BASENAME,
            ArchiveVolumeResolver.resolve(
                ArchiveVolume(7L, "downloads/movie.tar"),
                listOf(ArchiveVolume(7L, "downloads/movie.tar"))
            ) to ArchiveErrorCode.UNSUPPORTED_FORMAT
        )

        cases.forEach { (result, expected) ->
            assertTrue(result is ArchiveContractResult.Failure)
            assertEquals(expected, (result as ArchiveContractResult.Failure).code)
        }
    }
}
