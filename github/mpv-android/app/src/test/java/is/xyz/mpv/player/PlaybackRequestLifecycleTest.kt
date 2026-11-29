package `is`.xyz.mpv.player

import `is`.xyz.mpv.MPVLib.MpvEvent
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
        assertTrue(lifecycle.submit(first, replacing = true) { 10L })
        assertTrue(lifecycle.submit(second, replacing = false) { 11L })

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
        assertTrue(lifecycle.resultOnShutdown(13L)!!.result.deleted)

        assertSame(second, lifecycle.start(11L)?.request)
        assertNull(lifecycle.resultOnShutdown(13L))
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
        assertTrue(lifecycle.submit(first, replacing = true) { 100L })
        assertTrue(lifecycle.admit(checkNotNull(lifecycle.start(100L))))
        lifecycle.select(second)
        assertFalse(lifecycle.submit(second, replacing = true) { 0L })
        assertNull(lifecycle.start(100L))
        assertNull(lifecycle.start(101L))
        assertFalse(lifecycle.fileLoaded(101L))
        assertNull(lifecycle.resultOnShutdown(100L))
        assertFalse(lifecycle.claimClose(first))
        assertSame(second, lifecycle.result()!!.request)
        assertNull(lifecycle.result()!!.outcome.endReason)
        assertTrue(lifecycle.claimClose(second))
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
                assertTrue(lifecycle.submit(a, replacing = true) { 10L })
                assertTrue(lifecycle.admit(checkNotNull(lifecycle.start(10L))))
                lifecycle.select(b)
                assertTrue(lifecycle.submit(b, replacing = true) { 11L })
                val current = checkNotNull(lifecycle.start(11L))
                assertTrue(lifecycle.admit(current))
                assertNull(lifecycle.start(10L))
                assertNull(lifecycle.end(10L, oldReason, 0L, 0))
                assertNull(lifecycle.resultOnShutdown(10L))
                assertNull(lifecycle.result()!!.outcome.endReason)
                assertTrue(lifecycle.fileLoaded(11L))
                assertTrue(lifecycle.playbackRestarted(11L))
                val terminal = lifecycle.end(11L, newReason, 0L, 0)
                assertSame(current, terminal?.attempt)
                val closing = checkNotNull(lifecycle.resultOnShutdown(11L))
                assertSame(b, closing.result.request)
                assertEquals(newReason, closing.result.outcome.endReason)
                assertEquals(newReason != MpvEvent.MPV_END_FILE_REASON_ERROR, closing.result.outcome.played)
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
        assertTrue(lifecycle.submit(request, replacing = true) {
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
