package `is`.xyz.mpv.timeline

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ThumbnailDiskCacheTest {

    @Test
    fun fileName_stableAndNoCredentials() {
        val ops = FakeFileOps()
        val disk = ThumbnailDiskCache(ops, quotaBytes = 100)
        val key = ThumbnailCacheKey.create("r1", "share", "path/with:colon", 1L, 2L, 3, 4L, 16, 9)
        val name = disk.fileNameFor(key)
        assertFalse(name.contains(":"))
        assertFalse(name.contains("password", ignoreCase = true))
        assertEquals(name, disk.fileNameFor(key))
    }

    @Test
    fun enforceQuota_deletesOldest() {
        val ops = FakeFileOps(
            mutableListOf(
                DiskEntry("a", 40, 1),
                DiskEntry("b", 40, 2),
                DiskEntry("c", 40, 3)
            )
        )
        val disk = ThumbnailDiskCache(ops, quotaBytes = 80)
        disk.enforceQuota()
        assertFalse(ops.files.any { it.path == "a" })
        assertTrue(ops.files.sumOf { it.bytes } <= 80)
    }

    private class FakeFileOps(
        val files: MutableList<DiskEntry> = mutableListOf()
    ) : FileOps {
        override fun listFiles(): List<DiskEntry> = files.toList()
        override fun delete(path: String) {
            files.removeAll { it.path == path }
        }
    }
}
