package `is`.xyz.mpv.player

/** Main-thread ownership of the process-wide player, including asynchronous teardown. */
internal class PlayerActivityOwner {
    private var owner: Long? = null
    private val waiting = LinkedHashMap<Long, () -> Unit>()

    fun acquire(id: Long, onAcquired: () -> Unit) {
        waiting[id] = onAcquired
        grantNext()
    }

    fun cancelWaiting(id: Long) {
        waiting.remove(id)
    }

    fun release(id: Long) {
        check(owner == id)
        owner = null
        grantNext()
    }

    private fun grantNext() {
        if (owner != null) return
        val next = waiting.entries.firstOrNull() ?: return
        val id = next.key
        val onAcquired = next.value
        waiting.remove(id)
        owner = id
        onAcquired()
    }
}
