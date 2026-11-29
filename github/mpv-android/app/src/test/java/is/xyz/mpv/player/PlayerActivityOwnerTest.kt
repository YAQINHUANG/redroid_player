package `is`.xyz.mpv.player

import org.junit.Assert.assertEquals
import org.junit.Test

class PlayerActivityOwnerTest {
    @Test
    fun newActivityAcquiresOnlyAfterOldRelease_andDestroyedWaiterIsSkipped() {
        val ownership = PlayerActivityOwner()
        val events = mutableListOf<String>()

        ownership.acquire(1) { events.add("create A") }
        ownership.acquire(2) { events.add("stale create B") }
        ownership.acquire(3) { events.add("create C") }
        ownership.cancelWaiting(2)
        assertEquals(listOf("create A"), events)

        events.add("destroy A")
        ownership.release(1)
        assertEquals(listOf("create A", "destroy A", "create C"), events)
    }
}
