package `is`.xyz.mpv.text

import `is`.xyz.mpv.smb.SmbErrorCode
import `is`.xyz.mpv.smb.SmbPathPolicy

object TextFilePolicy {
    const val EDITABLE_LIMIT_BYTES = 2L * 1024L * 1024L
    const val READ_ONLY_LIMIT_BYTES = 10L * 1024L * 1024L
    const val MAX_DIRECTORY_DEPTH = 64

    fun isTextFileName(name: String): Boolean =
        name.length >= 4 && name.endsWith(".txt", ignoreCase = true)

    fun isEligiblePath(path: String): Boolean =
        SmbPathPolicy.isSafeMutationPath(path) && isTextFileName(path.substringAfterLast('/'))

    fun validateRead(path: String, size: Long): Int? {
        if (!isEligiblePath(path) || size < 0L || size > READ_ONLY_LIMIT_BYTES) {
            return if (size > READ_ONLY_LIMIT_BYTES) SmbErrorCode.TOO_LARGE else SmbErrorCode.PROTOCOL
        }
        return null
    }

    fun isEditable(size: Long): Boolean = size in 0L..EDITABLE_LIMIT_BYTES

    fun isReadOnly(size: Long): Boolean = size in (EDITABLE_LIMIT_BYTES + 1)..READ_ONLY_LIMIT_BYTES

    fun validateDirectoryDepth(path: String): Boolean {
        val depth = path.trim('/').takeIf { it.isNotEmpty() }?.count { it == '/' }?.plus(1) ?: 0
        return depth <= MAX_DIRECTORY_DEPTH
    }
}
