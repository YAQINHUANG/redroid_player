package `is`.xyz.mpv.archive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ArchiveSafetyLimitsTest {

    @Test
    fun `清单条目和字节限制包含边界加一`() {
        assertNull(ArchiveSafetyLimits.validateManifestBytes(ArchiveSafetyLimits.MAX_MANIFEST_BYTES))
        assertEquals(
            ArchiveErrorCode.MANIFEST_TOO_LARGE,
            ArchiveSafetyLimits.validateManifestBytes(ArchiveSafetyLimits.MAX_MANIFEST_BYTES + 1)
        )
        assertNull(ArchiveSafetyLimits.validateEntryCount(ArchiveSafetyLimits.MAX_ENTRY_COUNT))
        assertEquals(
            ArchiveErrorCode.TOO_MANY_ENTRIES,
            ArchiveSafetyLimits.validateEntryCount(ArchiveSafetyLimits.MAX_ENTRY_COUNT + 1)
        )
    }

    @Test
    fun `单项总量展开比和 Long 溢出均稳定拒绝`() {
        val maxEntry = ArchiveSafetyLimits.MAX_ENTRY_UNPACKED_BYTES
        assertNull(ArchiveSafetyLimits.validateEntrySizes(maxEntry, maxEntry))
        assertEquals(
            ArchiveErrorCode.ENTRY_TOO_LARGE,
            ArchiveSafetyLimits.validateEntrySizes(maxEntry + 1, maxEntry + 1)
        )
        assertEquals(
            ArchiveErrorCode.EXPANSION_RATIO_TOO_HIGH,
            ArchiveSafetyLimits.validateEntrySizes(1_001L, 1L)
        )
        assertEquals(
            ArchiveErrorCode.TOTAL_TOO_LARGE,
            ArchiveSafetyLimits.validateTotalUnpackedBytes(ArchiveSafetyLimits.MAX_TOTAL_UNPACKED_BYTES + 1)
        )
        assertEquals(
            ArchiveErrorCode.SIZE_OVERFLOW,
            ArchiveSafetyLimits.checkedAdd(Long.MAX_VALUE, 1L).second
        )
    }
}
