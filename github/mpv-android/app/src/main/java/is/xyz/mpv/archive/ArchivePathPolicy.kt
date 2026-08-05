package `is`.xyz.mpv.archive

import `is`.xyz.mpv.smb.SmbPathPolicy

object ArchivePathPolicy {
    private const val MAX_ENTRY_DEPTH = 64
    private const val MAX_ENTRY_PATH_BYTES = 1024

    fun normalizeEntryPath(dstDirectory: String, rawEntryPath: String): String? =
        (resolveEntryPath(dstDirectory, rawEntryPath) as? ArchiveContractResult.Success)?.value

    fun resolveEntryPath(
        dstDirectory: String,
        rawEntryPath: String
    ): ArchiveContractResult<String> {
        validateDestination(dstDirectory)?.let { return ArchiveContractResult.Failure(it) }
        validateRawEntryPath(rawEntryPath)?.let { return ArchiveContractResult.Failure(it) }
        val destination = dstDirectory.trim('/')
        val normalized = if (destination.isEmpty()) rawEntryPath else "$destination/$rawEntryPath"
        return ArchiveContractResult.Success(normalized)
    }

    private fun validateDestination(dstDirectory: String): ArchiveErrorCode? {
        if (dstDirectory.any { it == '\\' || it == '\u0000' || it == ':' }) {
            return ArchiveErrorCode.INVALID_PATH
        }
        return if (SmbPathPolicy.isSafePath(dstDirectory)) null else ArchiveErrorCode.INVALID_PATH
    }

    private fun validateRawEntryPath(rawEntryPath: String): ArchiveErrorCode? {
        if (rawEntryPath.isEmpty() || rawEntryPath.startsWith('/') || rawEntryPath.startsWith("\\\\") ||
            rawEntryPath.matches(Regex("^[A-Za-z]:.*")) ||
            rawEntryPath.any { it == '\\' || it == '\u0000' || it == ':' }
        ) {
            return ArchiveErrorCode.INVALID_PATH
        }
        val segments = rawEntryPath.split('/')
        if (segments.any { it.isEmpty() || it == "." || it == ".." }) return ArchiveErrorCode.INVALID_PATH
        if (segments.size > MAX_ENTRY_DEPTH) return ArchiveErrorCode.PATH_TOO_DEEP
        if (rawEntryPath.toByteArray(Charsets.UTF_8).size > MAX_ENTRY_PATH_BYTES) {
            return ArchiveErrorCode.PATH_TOO_LONG
        }
        return null
    }
}
