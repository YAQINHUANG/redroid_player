package `is`.xyz.mpv.timeline

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TimelineThumbnailKeysTest {

    @Test
    fun namespaces_separateSameBucket_andKeepTimeAlignment() {
        val model = TimelineCoordinateModel(120.0, 800f, 40f)
        val planner = ThumbnailSlotPlanner(80f)
        val bucket = planner.bucketFor(model, 12.5)
        val a = TimelineThumbnailKeys.forTime(model, planner, 12.5, "opaque-a")
        val b = TimelineThumbnailKeys.forBucket(model, bucket, "opaque-b")
        assertEquals(a.fingerprint(), TimelineThumbnailKeys.forBucket(model, bucket, "opaque-a").fingerprint())
        assertTrue(a.fingerprint() != b.fingerprint())
        assertEquals(160, a.outW)
        assertEquals(90, a.outH)
        assertEquals("opaque-a", a.connectionId)
        assertEquals("play", a.pathRedacted)
    }

    @Test
    fun forTime_alignsWithPlannerBucket_soCacheHits() {
        val model = TimelineCoordinateModel(900.0, 720f, 10f)
        model.playheadT = 45.7
        val planner = ThumbnailSlotPlanner(slotWidthPx = 80f)
        val cache = ThumbnailMemoryCache()

        val writeKey = TimelineThumbnailKeys.forTime(model, planner, 45.7)
        cache.put(writeKey, "frame", 64)

        val bucket = planner.bucketFor(model, 45.7)
        val readKey = TimelineThumbnailKeys.forBucket(model, bucket)
        assertEquals(writeKey.fingerprint(), readKey.fingerprint())
        assertEquals("frame", cache.get(readKey))

        // 槽位列表中同一桶应能命中（回归：旧实现用 t.toLong()+真实宽高导致永远 miss）
        val slots = planner.plan(model)
        assertTrue(slots.any { it.timeBucketSec == bucket })
        assertEquals("frame", cache.get(TimelineThumbnailKeys.forBucket(model, bucket)))
    }

    @Test
    fun bucketFor_matchesPlanCenters() {
        val model = TimelineCoordinateModel(100.0, 1000f, 10f)
        model.playheadT = 50.0
        val planner = ThumbnailSlotPlanner(100f)
        for (slot in planner.plan(model)) {
            assertEquals(slot.timeBucketSec, planner.bucketFor(model, slot.tCenter))
        }
    }
}
