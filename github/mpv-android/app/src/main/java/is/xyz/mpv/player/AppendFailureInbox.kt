package `is`.xyz.mpv.player

import java.util.UUID

/** Main-thread state for undelivered append failures in a playback task. */
internal class AppendFailureInbox private constructor(
    private val taskId: Int,
    private val ownerId: Long,
    private val entry: Entry,
) {
    private class Entry(var ownerId: Long) {
        val ticket = UUID.randomUUID().toString()
        var attached = true
        var hasCheckpoint = false
        var pending = 0
    }

    fun recordRejection() {
        if (ownsEntry()) entry.pending++
    }

    fun consume(): Int {
        if (!ownsEntry()) return 0
        val count = entry.pending
        entry.pending = 0
        return count
    }

    fun save(): String? {
        if (!ownsEntry()) return null
        entry.hasCheckpoint = true
        return entry.ticket
    }

    fun detach(finishing: Boolean) {
        if (!ownsEntry()) return
        if (finishing || !entry.hasCheckpoint || entry.pending == 0) entries.remove(taskId)
        else entry.attached = false
    }

    private fun ownsEntry() = entries[taskId] === entry && entry.attached && entry.ownerId == ownerId

    companion object {
        // Only the opaque ticket goes into saved state. The live count accepts updates
        // after onSaveInstanceState and a stale Bundle cannot restore consumed notices.
        private val entries = mutableMapOf<Int, Entry>()

        fun open(taskId: Int, ownerId: Long, ticket: String?): AppendFailureInbox {
            val current = entries[taskId]
            if (current != null && current.ownerId > ownerId) {
                return AppendFailureInbox(taskId, ownerId, current)
            }
            val entry = current?.takeIf { it.ticket == ticket } ?: Entry(ownerId)
            entry.ownerId = ownerId
            entry.attached = true
            entries[taskId] = entry
            return AppendFailureInbox(taskId, ownerId, entry)
        }
    }
}
