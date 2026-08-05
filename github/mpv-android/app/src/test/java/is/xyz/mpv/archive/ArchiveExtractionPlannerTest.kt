package `is`.xyz.mpv.archive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ArchiveExtractionPlannerTest {
    private val inspection = ArchiveInspection(
        ArchiveFormat.ZIP,
        "/Movies/movie.zip",
        listOf("/Movies/movie.zip"),
        listOf(
            ArchiveEntryInfo(0, "/Movies/new.mkv", false, 2, 2, false),
            ArchiveEntryInfo(1, "/Movies/dir", true, 0, 0, false),
            ArchiveEntryInfo(2, "/Movies/dir/old.mkv", false, 2, 2, false)
        ),
        4,
        4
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
                    ArchiveEntryInfo(0, "/Movies/a.txt", false, 1, 1, false),
                    ArchiveEntryInfo(1, "/Movies/a.txt", false, 1, 1, false)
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
                    ArchiveEntryInfo(0, "/Movies/a.txt", false, 1, 1, false),
                    ArchiveEntryInfo(1, "/Movies/a.txt/child.bin", false, 1, 1, false)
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
