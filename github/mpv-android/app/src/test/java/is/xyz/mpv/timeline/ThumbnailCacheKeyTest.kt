package `is`.xyz.mpv.timeline

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThumbnailCacheKeyTest {

    @Test
    fun fingerprint_changesWithFileMeta() {
        val a = ThumbnailCacheKey.create("r1", "share", "/Movies/a.mkv", 100L, 1L, 10, 5L, 160, 90)
        val b = ThumbnailCacheKey.create("r1", "share", "/Movies/a.mkv", 101L, 1L, 10, 5L, 160, 90)
        assertNotEquals(a.fingerprint(), b.fingerprint())
    }

    @Test
    fun create_redactsUserPass_andFingerprintHasNoCredentials() {
        val key = ThumbnailCacheKey.create(
            connectionId = "r1",
            share = "media",
            path = "http://user:secret@host/Movies/x.mkv",
            sizeBytes = 1L,
            mtimeMs = 2L,
            densityBucket = 3,
            timeBucketSec = 4L,
            outW = 160,
            outH = 90
        )
        assertFalse(key.pathRedacted.contains("secret"))
        assertEquals("http://user@host/Movies/x.mkv", key.pathRedacted)
        val fp = key.fingerprint()
        assertFalse(fp.contains("secret", ignoreCase = true))
        assertFalse(fp.contains("password", ignoreCase = true))
        assertFalse(Regex("://[^:/@]+:[^@/]+@").containsMatchIn(fp))
        assertTrue(fp.matches(Regex("[0-9a-f]{64}")))
    }

    @Test
    fun create_redactsPasswordQuery() {
        val key = ThumbnailCacheKey.create(
            "r1", "s", "nassmb://host/share/a.mkv?password=hunter2", 1L, 2L, 3, 4L, 16, 9
        )
        assertFalse(key.pathRedacted.contains("hunter2"))
        assertTrue(key.pathRedacted.contains("password=***"))
    }

    @Test
    fun toString_doesNotContainRawPassword() {
        val key = ThumbnailCacheKey.create(
            "r1", "s", "http://u:p@h/a", 1L, 2L, 3, 4L, 16, 9
        )
        assertFalse(key.toString().contains("://u:p@"))
    }
}
