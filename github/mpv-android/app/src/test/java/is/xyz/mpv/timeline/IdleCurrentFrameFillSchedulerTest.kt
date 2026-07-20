package `is`.xyz.mpv.timeline

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * IdleCurrentFrameFill：纯调度决策——缩放/Scrub 零 grab；暂停可立即填空桶；播放节流。
 */
class IdleCurrentFrameFillSchedulerTest {

    @Test
    fun decide_blocksWhenFilmstripHidden() {
        val s = IdleCurrentFrameFillScheduler()
        assertFalse(
            s.decide(
                filmstripVisible = false,
                densityGestureActive = false,
                scrubbing = false,
                exactInFlight = false,
                operatingTimeline = false,
                paused = true,
                playheadT = 12.0,
                bucketForPlayhead = 3L,
                cacheAlreadyHasBucket = false,
                nowMs = 1000L
            ).shouldGrab
        )
    }

    @Test
    fun decide_allowsWhenFilmstripVisible() {
        val s = IdleCurrentFrameFillScheduler()
        val d = s.decide(
            filmstripVisible = true,
            densityGestureActive = false,
            scrubbing = false,
            exactInFlight = false,
            operatingTimeline = false,
            paused = true,
            playheadT = 12.0,
            bucketForPlayhead = 3L,
            cacheAlreadyHasBucket = false,
            nowMs = 1000L
        )
        assertTrue(d.shouldGrab)
        assertEquals(3L, d.bucket)
    }

    @Test
    fun decide_blocksDuringDensityGesture() {
        val s = IdleCurrentFrameFillScheduler()
        val d = s.decide(
            filmstripVisible = true,
            densityGestureActive = true,
            scrubbing = false,
            exactInFlight = false,
            operatingTimeline = false,
            paused = true,
            playheadT = 12.0,
            bucketForPlayhead = 3L,
            cacheAlreadyHasBucket = false,
            nowMs = 1000L
        )
        assertFalse(d.shouldGrab)
    }

    @Test
    fun decide_blocksDuringScrubOrOperating() {
        val s = IdleCurrentFrameFillScheduler()
        assertFalse(
            s.decide(
                filmstripVisible = true,
                densityGestureActive = false,
                scrubbing = true,
                exactInFlight = false,
                operatingTimeline = false,
                paused = true,
                playheadT = 1.0,
                bucketForPlayhead = 0L,
                cacheAlreadyHasBucket = false,
                nowMs = 1L
            ).shouldGrab
        )
        assertFalse(
            s.decide(
                filmstripVisible = true,
                densityGestureActive = false,
                scrubbing = false,
                exactInFlight = false,
                operatingTimeline = true,
                paused = true,
                playheadT = 1.0,
                bucketForPlayhead = 0L,
                cacheAlreadyHasBucket = false,
                nowMs = 1L
            ).shouldGrab
        )
    }

    @Test
    fun decide_pausedEmptyBucket_allowsImmediateGrab() {
        val s = IdleCurrentFrameFillScheduler()
        val d = s.decide(
            filmstripVisible = true,
            densityGestureActive = false,
            scrubbing = false,
            exactInFlight = false,
            operatingTimeline = false,
            paused = true,
            playheadT = 12.0,
            bucketForPlayhead = 5L,
            cacheAlreadyHasBucket = false,
            nowMs = 100L
        )
        assertTrue(d.shouldGrab)
        assertEquals(5L, d.bucket)
    }

    @Test
    fun decide_playing_allowsBucketChangeImmediately_throttlesSameBucketRetry() {
        val s = IdleCurrentFrameFillScheduler(retryMinIntervalMs = 750L)
        assertTrue(
            s.decide(
                filmstripVisible = true,
                densityGestureActive = false,
                scrubbing = false,
                exactInFlight = false,
                operatingTimeline = false,
                paused = false,
                playheadT = 1.0,
                bucketForPlayhead = 1L,
                cacheAlreadyHasBucket = false,
                nowMs = 0L
            ).shouldGrab
        )
        s.onGrabFinished(1L, success = true, nowMs = 0L)
        assertFalse(
            "同桶 cache hit 不再抓",
            s.decide(
                filmstripVisible = true,
                densityGestureActive = false,
                scrubbing = false,
                exactInFlight = false,
                operatingTimeline = false,
                paused = false,
                playheadT = 1.2,
                bucketForPlayhead = 1L,
                cacheAlreadyHasBucket = true,
                nowMs = 100L
            ).shouldGrab
        )
        assertTrue(
            "换桶应立即放行（不再吃 750ms 墙钟节流）",
            s.decide(
                filmstripVisible = true,
                densityGestureActive = false,
                scrubbing = false,
                exactInFlight = false,
                operatingTimeline = false,
                paused = false,
                playheadT = 10.0,
                bucketForPlayhead = 2L,
                cacheAlreadyHasBucket = false,
                nowMs = 100L
            ).shouldGrab
        )
        s.onGrabFinished(2L, success = false, nowMs = 100L)
        assertFalse(
            "同桶失败重试须等待 retryMinInterval",
            s.decide(
                filmstripVisible = true,
                densityGestureActive = false,
                scrubbing = false,
                exactInFlight = false,
                operatingTimeline = false,
                paused = false,
                playheadT = 10.0,
                bucketForPlayhead = 2L,
                cacheAlreadyHasBucket = false,
                nowMs = 200L
            ).shouldGrab
        )
        assertTrue(
            s.decide(
                filmstripVisible = true,
                densityGestureActive = false,
                scrubbing = false,
                exactInFlight = false,
                operatingTimeline = false,
                paused = false,
                playheadT = 10.0,
                bucketForPlayhead = 2L,
                cacheAlreadyHasBucket = false,
                nowMs = 900L
            ).shouldGrab
        )
    }

    @Test
    fun decide_skipsWhenCacheHit() {
        val s = IdleCurrentFrameFillScheduler()
        assertFalse(
            s.decide(
                filmstripVisible = true,
                densityGestureActive = false,
                scrubbing = false,
                exactInFlight = false,
                operatingTimeline = false,
                paused = true,
                playheadT = 5.0,
                bucketForPlayhead = 2L,
                cacheAlreadyHasBucket = true,
                nowMs = 1L
            ).shouldGrab
        )
    }

    @Test
    fun cancel_allowsRescheduleAfterInFlight() {
        val s = IdleCurrentFrameFillScheduler()
        assertTrue(
            s.decide(
                filmstripVisible = true,
                densityGestureActive = false,
                scrubbing = false,
                exactInFlight = false,
                operatingTimeline = false,
                paused = true,
                playheadT = 1.0,
                bucketForPlayhead = 1L,
                cacheAlreadyHasBucket = false,
                nowMs = 0L
            ).shouldGrab
        )
        // inFlight 中不得再调度
        assertFalse(
            s.decide(
                filmstripVisible = true,
                densityGestureActive = false,
                scrubbing = false,
                exactInFlight = false,
                operatingTimeline = false,
                paused = true,
                playheadT = 1.0,
                bucketForPlayhead = 1L,
                cacheAlreadyHasBucket = false,
                nowMs = 10L
            ).shouldGrab
        )
        s.cancel()
        assertTrue(
            s.decide(
                filmstripVisible = true,
                densityGestureActive = false,
                scrubbing = false,
                exactInFlight = false,
                operatingTimeline = false,
                paused = true,
                playheadT = 1.0,
                bucketForPlayhead = 9L,
                cacheAlreadyHasBucket = false,
                nowMs = 20L
            ).shouldGrab
        )
    }
}
