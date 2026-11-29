package `is`.xyz.mpv.player

import `is`.xyz.mpv.MPVLib.MpvEvent
import `is`.xyz.mpv.player.PlaybackRequestLifecycle.Submission
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

class PlaybackRequestLifecycleTest {
    @Test
    fun redirectChildrenAndAppendsKeepTheirOwnRequestThroughNavigation() {
        val lifecycle = PlaybackRequestLifecycle()
        val first = PlaybackRequestLifecycle.Request(null, null)
        val second = PlaybackRequestLifecycle.Request(null, null)
        lifecycle.select(first)
        assertEquals(Submission.ACCEPTED, lifecycle.submit(first, replacing = true) { 10L })
        assertEquals(Submission.ACCEPTED, lifecycle.submit(second, replacing = false) { 11L })

        lifecycle.start(10L)
        val redirect = lifecycle.end(10L, MpvEvent.MPV_END_FILE_REASON_REDIRECT, 12L, 2)
        assertSame(first, redirect?.attempt?.request)
        assertNull(redirect?.failure)
        assertNull(lifecycle.start(10L))
        assertNull(lifecycle.start(14L))

        val selectedChild = checkNotNull(lifecycle.start(13L))
        assertSame(first, selectedChild.request)
        assertTrue(lifecycle.admit(selectedChild))
        lifecycle.recordDeletion(first)
        assertTrue(lifecycle.fileLoaded(13L))
        assertTrue(lifecycle.playbackRestarted(13L))
        assertTrue(lifecycle.result()!!.outcome.played)
        lifecycle.end(13L, MpvEvent.MPV_END_FILE_REASON_EOF, 0L, 0)
        assertTrue(lifecycle.result()!!.deleted)

        assertSame(second, lifecycle.start(11L)?.request)
        assertFalse(lifecycle.result()!!.deleted)
        assertNull(lifecycle.end(13L, MpvEvent.MPV_END_FILE_REASON_ERROR, 0L, 0))
        assertEquals(PlaybackFailureNotice.Phase.OPENING,
            lifecycle.end(11L, MpvEvent.MPV_END_FILE_REASON_ERROR, 0L, 0)?.failure)
        assertNull(lifecycle.end(11L, MpvEvent.MPV_END_FILE_REASON_STOP, 0L, 0))
        assertEquals(MpvEvent.MPV_END_FILE_REASON_ERROR, lifecycle.result()!!.outcome.endReason)
        assertTrue(lifecycle.claimClose(second))
        assertNull(lifecycle.start(12L))
    }

    @Test
    fun missingReceiptCannotBeAttributedFromAnEventAndSupersededCloseIsRejected() {
        val lifecycle = PlaybackRequestLifecycle()
        val first = PlaybackRequestLifecycle.Request(null, null)
        val second = PlaybackRequestLifecycle.Request(null, null)
        lifecycle.select(first)
        assertEquals(Submission.ACCEPTED, lifecycle.submit(first, replacing = true) { 100L })
        assertTrue(lifecycle.admit(checkNotNull(lifecycle.start(100L))))
        lifecycle.select(second)
        assertEquals(Submission.REJECTED, lifecycle.submit(second, replacing = true) { 0L })
        assertNull(lifecycle.start(100L))
        assertNull(lifecycle.start(101L))
        assertFalse(lifecycle.fileLoaded(101L))
        assertFalse(lifecycle.claimClose(first))
        assertSame(second, lifecycle.result()!!.request)
        assertNull(lifecycle.result()!!.outcome.endReason)
        assertTrue(lifecycle.claimClose(second))
    }

    @Test
    fun instanceShutdownFreezesTheSelectedRequestAndIsIdempotent() {
        val lifecycle = PlaybackRequestLifecycle()
        val a = PlaybackRequestLifecycle.Request(null, null)
        val b = PlaybackRequestLifecycle.Request(null, null)
        assertTrue(lifecycle.select(a))
        assertEquals(Submission.ACCEPTED, lifecycle.submit(a, replacing = true) { 20L })
        lifecycle.start(20L)
        lifecycle.recordDeletion(a)
        lifecycle.end(20L, MpvEvent.MPV_END_FILE_REASON_ERROR, 0L, 0)
        assertTrue(lifecycle.select(b))
        assertEquals(Submission.ACCEPTED, lifecycle.submit(b, replacing = true) { 21L })
        assertTrue(lifecycle.onInstanceShutdown())
        assertFalse(lifecycle.onInstanceShutdown())
        assertFalse(lifecycle.select(a))
        assertEquals(Submission.SKIPPED, lifecycle.submit(b, replacing = true) {
            fail("An exited instance must not call loadfile")
            23L
        })
        assertNull(lifecycle.start(21L))
        assertSame(b, lifecycle.result()!!.request)
        assertFalse(lifecycle.result()!!.deleted)
        assertNull(lifecycle.result()!!.outcome.endReason)
        assertTrue(lifecycle.claimClose(b))
        assertFalse(lifecycle.claimClose(b))
    }

    @Test
    fun anyLateOldTerminalLeavesTheNewEntryOutcomeAndCloseUntouched() {
        val reasons = listOf(MpvEvent.MPV_END_FILE_REASON_EOF, MpvEvent.MPV_END_FILE_REASON_STOP,
            MpvEvent.MPV_END_FILE_REASON_ERROR)
        for (oldReason in reasons) {
            for (newReason in reasons) {
                val lifecycle = PlaybackRequestLifecycle()
                val a = PlaybackRequestLifecycle.Request(null, null)
                val b = PlaybackRequestLifecycle.Request(null, null)
                lifecycle.select(a)
                assertEquals(Submission.ACCEPTED, lifecycle.submit(a, replacing = true) { 10L })
                assertTrue(lifecycle.admit(checkNotNull(lifecycle.start(10L))))
                lifecycle.select(b)
                assertEquals(Submission.ACCEPTED, lifecycle.submit(b, replacing = true) { 11L })
                val current = checkNotNull(lifecycle.start(11L))
                assertTrue(lifecycle.admit(current))
                assertNull(lifecycle.start(10L))
                assertNull(lifecycle.end(10L, oldReason, 0L, 0))
                assertNull(lifecycle.result()!!.outcome.endReason)
                assertTrue(lifecycle.fileLoaded(11L))
                assertTrue(lifecycle.playbackRestarted(11L))
                val terminal = lifecycle.end(11L, newReason, 0L, 0)
                assertSame(current, terminal?.attempt)
                assertTrue(lifecycle.onInstanceShutdown())
                val closing = checkNotNull(lifecycle.result())
                assertSame(b, closing.request)
                assertEquals(newReason, closing.outcome.endReason)
                assertEquals(newReason != MpvEvent.MPV_END_FILE_REASON_ERROR, closing.outcome.played)
            }
        }
    }

    @Test
    fun startWaitingForLoadReceiptUsesThatReceipt() {
        val lifecycle = PlaybackRequestLifecycle()
        val request = PlaybackRequestLifecycle.Request(null, null)
        lifecycle.select(request)
        val eventArrived = CountDownLatch(1)
        val handled = CountDownLatch(1)
        val result = AtomicReference<PlaybackRequestLifecycle.Attempt?>()
        lateinit var callback: Thread
        assertEquals(Submission.ACCEPTED, lifecycle.submit(request, replacing = true) {
            callback = Thread {
                eventArrived.countDown()
                result.set(lifecycle.start(23L))
                handled.countDown()
            }.apply { start() }
            assertTrue(eventArrived.await(2L, TimeUnit.SECONDS))
            assertEquals(1L, handled.count)
            23L
        })
        callback.join(2000L)
        assertEquals(0L, handled.count)
        assertSame(request, result.get()?.request)
    }
}
