package `is`.xyz.mpv.archive

import `is`.xyz.mpv.smb.SmbFileIdentity
import `is`.xyz.mpv.smb.SmbTimestamp
import `is`.xyz.mpv.smb.SmbWireFileType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ArchiveExtractionPlannerTest {
    private val inspection = ArchiveInspection(
        ArchiveFormat.ZIP,
        "/Movies/movie.zip",
        listOf("/Movies/movie.zip"),
        listOf(
            ArchiveEntryInfo(0, "/Movies/new.mkv", false, 2, 2, false, "new.mkv"),
            ArchiveEntryInfo(1, "/Movies/dir", true, 0, 0, false, "dir"),
            ArchiveEntryInfo(2, "/Movies/dir/old.mkv", false, 2, 2, false, "dir/old.mkv")
        ),
        4,
        4,
        listOf(ArchiveVolumeSnapshot(
            "/Movies/movie.zip", SmbWireFileType.REGULAR_FILE, 4L,
            SmbFileIdentity(true, "0000000000000001"), "b".repeat(64),
            SmbTimestamp(false, 0L), SmbTimestamp(false, 0L)
        ))
    )

    @Test
    fun `planner creates safe paths and applies explicit conflict modes`() {
        val result = ArchiveExtractionPlanner.plan(
            inspection = inspection,
            dstDirectory = "/Movies",
            existing = mapOf("/Movies/new.mkv" to false, "/Movies/dir" to true),
            conflictModes = mapOf("/Movies/new.mkv" to ArchiveConflictMode.OVERWRITE)
        )
        assertTrue(result is ArchiveContractResult.Success)
        val plans = (result as ArchiveContractResult.Success).value
        assertEquals(ArchiveConflictMode.OVERWRITE, plans.first().conflictMode)
        assertEquals(ArchiveConflictMode.CREATE, plans[1].conflictMode)
    }

    @Test
    fun `planner rejects CREATE for an existing file without overwrite authorization`() {
        val result = ArchiveExtractionPlanner.plan(
            inspection = inspection,
            dstDirectory = "/Movies",
            existing = mapOf("/Movies/new.mkv" to false),
            conflictModes = mapOf("/Movies/new.mkv" to ArchiveConflictMode.CREATE)
        )

        assertEquals(ArchiveContractResult.Failure(ArchiveErrorCode.CONFLICT_REQUIRED), result)
    }

    @Test
    fun `planner rejects stale OVERWRITE after target disappears`() {
        val result = ArchiveExtractionPlanner.plan(
            inspection = inspection,
            dstDirectory = "/Movies",
            existing = emptyMap(),
            conflictModes = mapOf("/Movies/new.mkv" to ArchiveConflictMode.OVERWRITE)
        )

        assertEquals(ArchiveContractResult.Failure(ArchiveErrorCode.INVALID_REQUEST), result)
    }

    @Test
    fun `planner keeps SKIP after target disappears`() {
        val result = ArchiveExtractionPlanner.plan(
            inspection = inspection,
            dstDirectory = "/Movies",
            existing = emptyMap(),
            conflictModes = mapOf("/Movies/new.mkv" to ArchiveConflictMode.SKIP)
        )

        assertTrue(result is ArchiveContractResult.Success)
        val skipped = (result as ArchiveContractResult.Success).value.first()
        assertEquals(0, skipped.nativeIndex)
        assertEquals(ArchiveConflictMode.SKIP, skipped.conflictMode)
        assertEquals("/Movies/new.mkv", skipped.outputPath)
    }

    @Test
    fun `planner rejects file directory type conflict and path outside destination`() {
        val conflict = ArchiveExtractionPlanner.plan(
            inspection = inspection,
            dstDirectory = "/Movies",
            existing = mapOf("/Movies/dir" to false),
            conflictModes = mapOf("/Movies/new.mkv" to ArchiveConflictMode.CREATE)
        )
        assertEquals(
            ArchiveContractResult.Failure(ArchiveErrorCode.TYPE_CONFLICT),
            conflict
        )
    }

    @Test
    fun `planner rejects duplicate paths and file ancestors inside the archive`() {
        val duplicate = ArchiveExtractionPlanner.plan(
            inspection = inspection.copy(
                entries = listOf(
                    ArchiveEntryInfo(0, "/Movies/a.txt", false, 1, 1, false, "a.txt"),
                    ArchiveEntryInfo(1, "/Movies/a.txt", false, 1, 1, false, "a.txt")
                )
            ),
            dstDirectory = "/Movies",
            existing = emptyMap(),
            conflictModes = mapOf("/Movies/a.txt" to ArchiveConflictMode.CREATE)
        )
        assertEquals(
            ArchiveContractResult.Failure(ArchiveErrorCode.TYPE_CONFLICT),
            duplicate
        )

        val ancestor = ArchiveExtractionPlanner.plan(
            inspection = inspection.copy(
                entries = listOf(
                    ArchiveEntryInfo(0, "/Movies/a.txt", false, 1, 1, false, "a.txt"),
                    ArchiveEntryInfo(1, "/Movies/a.txt/child.bin", false, 1, 1, false, "a.txt/child.bin")
                )
            ),
            dstDirectory = "/Movies",
            existing = emptyMap(),
            conflictModes = mapOf("/Movies/a.txt" to ArchiveConflictMode.CREATE)
        )
        assertEquals(
            ArchiveContractResult.Failure(ArchiveErrorCode.TYPE_CONFLICT),
            ancestor
        )
    }
}
