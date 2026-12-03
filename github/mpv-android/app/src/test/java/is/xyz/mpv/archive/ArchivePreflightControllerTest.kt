package `is`.xyz.mpv.archive

import `is`.xyz.mpv.smb.SmbFileIdentity
import `is`.xyz.mpv.smb.SmbTimestamp
import `is`.xyz.mpv.smb.SmbWireFileType
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ArchivePreflightControllerTest {
    private val inspection = ArchiveInspection(
        format = ArchiveFormat.ZIP,
        canonicalArchivePath = "/Movies/movie.zip",
        volumePaths = listOf("/Movies/movie.zip"),
        entries = listOf(
            ArchiveEntryInfo(0, "/Movies/movie.mkv", false, 2L, 2L, encrypted = false, rawPath = "movie.mkv")
        ),
        packedBytes = 2L,
        totalUnpackedBytes = 2L,
        volumeSnapshots = listOf(ArchiveVolumeSnapshot(
            "/Movies/movie.zip", SmbWireFileType.REGULAR_FILE, 2L,
            SmbFileIdentity(true, "0000000000000001"), "b".repeat(64),
            SmbTimestamp(false, 0L), SmbTimestamp(false, 0L)
        ))
    )

    @Test
    fun `password required can retry and stale generation is ignored`() = runBlocking {
        var calls = 0
        val controller = ArchivePreflightController { password ->
            calls += 1
            if (password == null) {
                ArchiveContractResult.Failure(ArchiveErrorCode.PASSWORD_REQUIRED)
            } else {
                ArchiveContractResult.Success(inspection)
            }
        }

        assertEquals(ArchivePreflightState.PASSWORD_REQUIRED, controller.begin())
        assertEquals(ArchivePreflightState.PASSWORD_REQUIRED, controller.state)
        assertEquals(ArchiveErrorCode.PASSWORD_REQUIRED, controller.failureCode)
        val generation = controller.generation
        assertTrue(controller.acceptResult(generation - 1, ArchiveContractResult.Success(inspection)) == false)
        val secret = ArchivePasswordSecret(charArrayOf('x'))
        assertEquals(ArchivePreflightState.CONFIRMABLE, controller.submitPassword(secret))
        assertEquals(2, calls)
        assertEquals(null, controller.failureCode)
        secret.close()
    }

    @Test
    fun `successful password probe must match the inspected snapshot`() = runBlocking {
        val controller = ArchivePreflightController { ArchiveContractResult.Success(inspection) }
        assertEquals(ArchivePreflightState.CONFIRMABLE, controller.begin())
        ArchivePasswordSecret(charArrayOf('x')).use { secret ->
            assertEquals(ArchivePreflightState.FAILED, controller.verifyContentPassword(secret) { expected, _ ->
                ArchiveContractResult.Success(expected.copy(packedBytes = expected.packedBytes + 1))
            })
        }
        assertEquals(ArchiveErrorCode.INVALID_REQUEST, controller.failureCode)
        assertTrue(!controller.submit())
    }

    @Test
    fun `cancel transitions terminal and prevents later submit`() = runBlocking {
        val controller = ArchivePreflightController { ArchiveContractResult.Success(inspection) }
        controller.cancel()
        assertEquals(ArchivePreflightState.CANCELED, controller.state)
        assertEquals(ArchivePreflightState.CANCELED, controller.begin())
    }
}
