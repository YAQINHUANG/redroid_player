package `is`.xyz.mpv.text

import `is`.xyz.mpv.smb.SmbFileIdentity
import `is`.xyz.mpv.smb.SmbTimestamp
import `is`.xyz.mpv.smb.SmbWireFileType
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TextSaveCoordinatorTest {
    @Test
    fun `failed save preserves dirty session and duplicate save is busy`() = runTest {
        val gateway = RecordingGateway(TextSaveOutcome.Failed(15))
        val session = session()
        session.acceptRead(decoded(), fingerprint("a"))
        assertTrue(session.edit("changed"))
        val coordinator = TextSaveCoordinator(gateway)
        val outcome = coordinator.save(session)
        assertEquals(15, (outcome as TextSaveOutcome.Failed).code)
        assertTrue(session.dirty)
        assertEquals(1, gateway.calls)
    }

    @Test
    fun `saving sends no more than one gateway call`() = runTest {
        val gateway = RecordingGateway(TextSaveOutcome.Saved(fingerprint("b"), TextEncoding.UTF8, false))
        val session = session()
        session.acceptRead(decoded(), fingerprint("a"))
        session.edit("changed")
        val coordinator = TextSaveCoordinator(gateway)
        val outcome = coordinator.save(session)
        assertTrue(outcome is TextSaveOutcome.Saved)
        assertEquals(1, gateway.calls)
        assertTrue(!session.dirty)
    }

    private fun session() = TextEditorSession(1L, "/docs/a.txt", null, SmbFileIdentity.unavailable())

    private fun decoded() = DecodedText("old", TextEncoding.UTF8, false, TextLineEnding.NONE, true)

    private fun fingerprint(hash: String) = TextFileFingerprint(
        SmbWireFileType.REGULAR_FILE, 3L,
        SmbTimestamp(false, 0L), SmbTimestamp(false, 0L),
        SmbFileIdentity(true, "0000000000000001"), null, hash.padEnd(64, '0')
    )

    private class RecordingGateway(private val response: TextSaveOutcome) : TextSaveGateway {
        var calls = 0

        override suspend fun save(
            rootId: Long,
            path: String,
            bytes: ByteArray,
            expected: TextVersion,
            forceVersion: TextVersion?,
            parentDirectoryIndex: SmbFileIdentity,
            parentStorageIdentity: String?
        ): TextSaveOutcome {
            calls++
            bytes.fill(0)
            return response
        }
    }
}
