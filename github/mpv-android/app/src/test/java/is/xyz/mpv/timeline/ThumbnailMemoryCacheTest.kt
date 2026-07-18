package `is`.xyz.mpv.timeline

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ThumbnailMemoryCacheTest {

    private fun key(bucket: Long) = ThumbnailCacheKey.create(
        "r1", "s", "/p", 1L, 1L, 1, bucket, 16, 9
    )

    @Test
    fun lru_evictsOldestByCount() {
        val c = ThumbnailMemoryCache(maxEntries = 2, maxBytes = 1024 * 1024)
        c.put(key(1), "a", 10)
        c.put(key(2), "b", 10)
        c.put(key(3), "c", 10)
        assertNull(c.get(key(1)))
        assertEquals("b", c.get(key(2)))
        assertEquals("c", c.get(key(3)))
        assertEquals(2, c.size())
    }

    @Test
    fun lru_evictsByBytes() {
        val c = ThumbnailMemoryCache(maxEntries = 100, maxBytes = 25)
        c.put(key(1), "a", 10)
        c.put(key(2), "b", 10)
        c.put(key(3), "c", 10)
        assertNull(c.get(key(1)))
        assertEquals(2, c.size())
    }
}
