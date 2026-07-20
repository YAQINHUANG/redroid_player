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
    fun decide_whenPlaying_neverGrabsEvenIfBucketEmpty() {
        val s = IdleCurrentFrameFillScheduler(retryMinIntervalMs = 750L)
        val d = s.decide(
            filmstripVisible = true,
            densityGestureActive = false,
            scrubbing = false,
            exactInFlight = false,
            operatingTimeline = false,
            paused = false,
            playheadT = 12.0,
            bucketForPlayhead = 12L,
            cacheAlreadyHasBucket = false,
            nowMs = 1000L
        )
        assertFalse(d.shouldGrab)
        // 换桶仍禁止（正常播放零 grab）
        assertFalse(
            s.decide(
                filmstripVisible = true,
                densityGestureActive = false,
                scrubbing = false,
                exactInFlight = false,
                operatingTimeline = false,
                paused = false,
                playheadT = 20.0,
                bucketForPlayhead = 20L,
                cacheAlreadyHasBucket = false,
                nowMs = 1100L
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
