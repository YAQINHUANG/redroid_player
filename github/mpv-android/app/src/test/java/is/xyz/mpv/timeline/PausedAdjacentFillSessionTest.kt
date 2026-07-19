package `is`.xyz.mpv.timeline

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PausedAdjacentFillSessionTest {

    @Test
    fun tryStart_rejectsWhenNotAllowedOrEmpty() {
        val s = PausedAdjacentFillSession()
        assertFalse(s.tryStart(false, listOf(ThumbSlot(1, 1.5)), 10.0).accepted)
        assertFalse(s.tryStart(true, emptyList(), 10.0).accepted)
    }

    @Test
    fun happyPath_threeSlots_thenRestore() {
        val s = PausedAdjacentFillSession()
        val slots = listOf(ThumbSlot(1, 1.5), ThumbSlot(2, 2.5), ThumbSlot(3, 3.5))
        val start = s.tryStart(true, slots, restoreT = 9.0)
        assertTrue(start.accepted)
        assertEquals(1L, start.first!!.timeBucketSec)
        assertTrue(s.onSeekFinished(true))
        var adv = s.onGrabFinished(true)
        assertEquals(2L, adv.nextSeek!!.timeBucketSec)
        assertTrue(s.onSeekFinished(true))
        adv = s.onGrabFinished(true)
        assertEquals(3L, adv.nextSeek!!.timeBucketSec)
        assertTrue(s.onSeekFinished(true))
        adv = s.onGrabFinished(true)
        assertNull(adv.nextSeek)
        assertEquals(9.0, adv.restoreT!!, 0.0)
        s.onRestoreFinished()
        assertEquals(PausedFillPhase.Idle, s.phase)
        assertFalse(s.active)
    }

    @Test
    fun cancel_midSeek_requestsRestore() {
        val s = PausedAdjacentFillSession()
        s.tryStart(true, listOf(ThumbSlot(1, 1.5)), 4.0)
        val restore = s.cancel()
        assertEquals(4.0, restore!!, 0.0)
        assertEquals(PausedFillPhase.Restoring, s.phase)
        s.onRestoreFinished()
        assertEquals(PausedFillPhase.Idle, s.phase)
    }

    @Test
    fun seekFailure_skipsGrabAndAdvances() {
        val s = PausedAdjacentFillSession()
        s.tryStart(true, listOf(ThumbSlot(1, 1.5), ThumbSlot(2, 2.5)), 8.0)
        assertFalse(s.onSeekFinished(false))
        val adv = s.onGrabFinished(false)
        assertEquals(2L, adv.nextSeek!!.timeBucketSec)
    }

    @Test
    fun abandon_returnsAnchorAndGoesIdle() {
        val s = PausedAdjacentFillSession()
        s.tryStart(true, listOf(ThumbSlot(1, 1.5)), 7.0)
        assertEquals(7.0, s.abandon()!!, 0.0)
        assertFalse(s.active)
        assertEquals(PausedFillPhase.Idle, s.phase)
    }

    @Test
    fun frozenPlayheadT_holdsRestoreAnchorWhileActive() {
        val s = PausedAdjacentFillSession()
        assertNull(s.frozenPlayheadT)
        s.tryStart(true, listOf(ThumbSlot(1, 1.5)), 12.0)
        assertEquals(12.0, s.frozenPlayheadT!!, 0.0)
        s.cancel()
        assertEquals(12.0, s.frozenPlayheadT!!, 0.0)
        s.onRestoreFinished()
        assertNull(s.frozenPlayheadT)
    }
}
