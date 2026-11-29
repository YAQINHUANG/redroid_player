package `is`.xyz.mpv.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class AppendFailureInboxTest {
    @Test
    fun aTicketFromAnotherTaskCannotReadOrConsumeThePendingFailure() {
        val old = AppendFailureInbox.open(taskId = 401, ownerId = 1, ticket = null)
        old.recordRejection()
        val ticket = old.save()
        assertNotNull(ticket)
        old.detach(finishing = false)

        val otherTask = AppendFailureInbox.open(taskId = 402, ownerId = 2, ticket = ticket)
        assertEquals(0, otherTask.consume())
        otherTask.detach(finishing = true)

        val restored = AppendFailureInbox.open(taskId = 401, ownerId = 3, ticket = ticket)
        assertEquals(1, restored.consume())
        restored.detach(finishing = true)
    }

    @Test
    fun onlyTheAttachedActivityCanEditTheLiveRecreatedInbox() {
        val old = AppendFailureInbox.open(taskId = 403, ownerId = 1, ticket = null)
        val ticket = old.save()
        old.recordRejection()
        val restored = AppendFailureInbox.open(taskId = 403, ownerId = 2, ticket = ticket)
        old.recordRejection()
        assertEquals(0, old.consume())
        old.detach(finishing = true)
        val staleNewLaunch = AppendFailureInbox.open(taskId = 403, ownerId = 1, ticket = null)
        staleNewLaunch.recordRejection()
        assertEquals(0, staleNewLaunch.consume())
        assertEquals(1, restored.consume())
        assertEquals(0, restored.consume())
        restored.detach(finishing = true)
    }

    @Test
    fun finishingOrStartingAFreshSessionInvalidatesOldTickets() {
        for (finishing in listOf(true, false)) {
            val old = AppendFailureInbox.open(taskId = 404, ownerId = 1, ticket = null)
            old.recordRejection()
            val ticket = old.save()
            old.detach(finishing)
            val fresh = AppendFailureInbox.open(taskId = 404, ownerId = 2, ticket = null)
            assertEquals(0, fresh.consume())
            fresh.detach(finishing = true)

            val stale = AppendFailureInbox.open(taskId = 404, ownerId = 3, ticket = ticket)
            assertEquals(0, stale.consume())
            stale.detach(finishing = true)
        }
    }
}
