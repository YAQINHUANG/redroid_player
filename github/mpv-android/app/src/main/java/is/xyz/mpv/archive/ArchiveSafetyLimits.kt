package `is`.xyz.mpv.archive

object ArchiveSafetyLimits {
    const val MAX_ENTRY_COUNT = 20_000
    const val MAX_MANIFEST_BYTES = 16 * 1024 * 1024
    const val MAX_ENTRY_UNPACKED_BYTES = 512L * 1024 * 1024 * 1024
    const val MAX_TOTAL_UNPACKED_BYTES = 1024L * 1024 * 1024 * 1024
    private const val MAX_EXPANSION_RATIO = 1_000L

    fun validateManifestBytes(byteCount: Int): ArchiveErrorCode? = when {
        byteCount < 0 -> ArchiveErrorCode.MALFORMED_MANIFEST
        byteCount > MAX_MANIFEST_BYTES -> ArchiveErrorCode.MANIFEST_TOO_LARGE
        else -> null
    }

    fun validateEntryCount(count: Int): ArchiveErrorCode? = when {
        count < 0 -> ArchiveErrorCode.INVALID_MANIFEST_FIELD
        count > MAX_ENTRY_COUNT -> ArchiveErrorCode.TOO_MANY_ENTRIES
        else -> null
    }

    fun validateEntrySizes(unpackedBytes: Long, packedBytes: Long): ArchiveErrorCode? {
        if (unpackedBytes < 0 || packedBytes < 0) return ArchiveErrorCode.INVALID_MANIFEST_FIELD
        if (unpackedBytes > MAX_ENTRY_UNPACKED_BYTES) return ArchiveErrorCode.ENTRY_TOO_LARGE
        if (unpackedBytes > 0 && (packedBytes == 0L || exceedsExpansionRatio(unpackedBytes, packedBytes))) {
            return ArchiveErrorCode.EXPANSION_RATIO_TOO_HIGH
        }
        return null
    }

    fun validateTotalUnpackedBytes(totalUnpackedBytes: Long): ArchiveErrorCode? = when {
        totalUnpackedBytes < 0 -> ArchiveErrorCode.INVALID_MANIFEST_FIELD
        totalUnpackedBytes > MAX_TOTAL_UNPACKED_BYTES -> ArchiveErrorCode.TOTAL_TOO_LARGE
        else -> null
    }

    fun validateInspection(
        entries: List<ArchiveEntryInfo>,
        packedBytes: Long,
        totalUnpackedBytes: Long
    ): ArchiveErrorCode? {
        validateEntryCount(entries.size)?.let { return it }
        if (packedBytes < 0) return ArchiveErrorCode.INVALID_MANIFEST_FIELD
        var computedUnpacked = 0L
        entries.forEach { entry ->
            validateEntrySizes(entry.unpackedBytes, entry.packedBytes)?.let { return it }
            val sum = checkedAdd(computedUnpacked, entry.unpackedBytes)
            sum.second?.let { return it }
            computedUnpacked = sum.first!!
        }
        validateTotalUnpackedBytes(totalUnpackedBytes)?.let { return it }
        if (computedUnpacked != totalUnpackedBytes) return ArchiveErrorCode.INVALID_MANIFEST_FIELD
        if (totalUnpackedBytes > 0 && (packedBytes == 0L || exceedsExpansionRatio(totalUnpackedBytes, packedBytes))) {
            return ArchiveErrorCode.EXPANSION_RATIO_TOO_HIGH
        }
        return null
    }

    fun checkedAdd(left: Long, right: Long): Pair<Long?, ArchiveErrorCode?> {
        if (left < 0 || right < 0) return null to ArchiveErrorCode.INVALID_MANIFEST_FIELD
        if (Long.MAX_VALUE - left < right) return null to ArchiveErrorCode.SIZE_OVERFLOW
        return (left + right) to null
    }

    private fun exceedsExpansionRatio(unpackedBytes: Long, packedBytes: Long): Boolean {
        val quotient = unpackedBytes / packedBytes
        return quotient > MAX_EXPANSION_RATIO ||
            (quotient == MAX_EXPANSION_RATIO && unpackedBytes % packedBytes != 0L)
    }
}
