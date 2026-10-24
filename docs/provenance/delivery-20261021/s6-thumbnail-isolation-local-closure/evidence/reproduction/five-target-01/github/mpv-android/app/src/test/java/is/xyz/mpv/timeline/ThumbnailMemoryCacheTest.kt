package `is`.xyz.mpv.timeline

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ThumbnailMemoryCacheTest {

    @Test
    fun removeNamespace_preservesForeignEntries_andCorrectByteBudget() {
        val model = TimelineCoordinateModel(120.0, 800f, 40f)
        val a = TimelineThumbnailKeys.forBucket(model, 1, "a")
        val b = TimelineThumbnailKeys.forBucket(model, 1, "b")
        val c = TimelineThumbnailKeys.forBucket(model, 2, "b")
        val cache = ThumbnailMemoryCache(maxEntries = 2, maxBytes = 25)
        val held = Any()
        cache.put(a, held, 10)
        cache.put(b, "b", 10)
        assertEquals(held, cache.get(a))
        assertEquals("b", cache.get(b))
        cache.removeNamespace("a")
        cache.removeNamespace("a")
        assertNull(cache.get(a))
        assertEquals("b", cache.get(b))
        cache.put(c, "c", 15)
        assertEquals(2, cache.size())
        assertEquals("b", cache.get(b))
        assertEquals("c", cache.get(c))
        cache.put(a, held, 10)
        assertNull(cache.get(b))
        assertEquals("c", cache.get(c))
        assertEquals(held, cache.get(a))
        assertEquals(2, cache.size())
    }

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
