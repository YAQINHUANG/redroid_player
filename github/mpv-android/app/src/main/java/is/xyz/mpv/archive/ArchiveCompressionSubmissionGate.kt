package `is`.xyz.mpv.archive

import `is`.xyz.mpv.smb.SmbFileIdentity

/** 确认时持有参数和密码快照；同步接收成功后，执行载荷归 Manager。 */
class ArchiveCompressionSubmissionGate(
    val rootId: Long,
    val options: ArchiveCompressionOptions,
    sources: List<ArchiveCompressionSource>,
    password: CharArray?
) : AutoCloseable {
    val sources = sources.toList()
    private var passwordBuffer = password?.copyOf()
    private var pending = true

    @Synchronized
    fun tryAccept(
        parentDirectoryIndex: SmbFileIdentity,
        parentStorageIdentity: String?,
        accept: (ArchiveCompressionPayload) -> Boolean
    ): Boolean {
        if (!pending) return false
        pending = false
        val payload = try {
            ArchiveCompressionPayload(
                options, rootId, sources, passwordBuffer,
                parentDirectoryIndex, parentStorageIdentity
            )
        } finally {
            clearPassword()
        }
        var accepted = false
        try {
            accepted = accept(payload)
            return accepted
        } finally {
            if (!accepted) payload.close()
        }
    }

    @Synchronized
    fun invalidate() {
        pending = false
        clearPassword()
    }

    private fun clearPassword() {
        passwordBuffer?.fill('\u0000')
        passwordBuffer = null
    }

    override fun close() = invalidate()
}
