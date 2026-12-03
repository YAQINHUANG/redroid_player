package `is`.xyz.mpv.text

import `is`.xyz.mpv.smb.SmbErrorCode
import `is`.xyz.mpv.smb.SmbFileIdentity
import `is`.xyz.mpv.smb.SmbTimestamp
import `is`.xyz.mpv.smb.SmbWireFileType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TextSaveOutcomeMapperTest {
    @Test
    fun `committed cleanup failure remains saved warning`() {
        val result = TextNativeSaveResult(
            code = SmbErrorCode.NETWORK,
            committed = true,
            fingerprint = fingerprint(),
            residualPaths = listOf("/docs/.note.bak")
        )

        val outcome = TextSaveOutcomeMapper.fromNative(result, TextEncoding.UTF8, false)

        assertTrue(outcome is TextSaveOutcome.Saved)
        outcome as TextSaveOutcome.Saved
        assertTrue(outcome.committedWithResidual)
        assertEquals(SmbErrorCode.NETWORK, outcome.warningCode)
        assertEquals(listOf("/docs/.note.bak"), outcome.residualPaths)
    }

    @Test
    fun `committed result without reread fingerprint is warning not failure`() {
        val result = TextNativeSaveResult(
            code = SmbErrorCode.TIMEOUT,
            committed = true,
            fingerprint = null,
            residualPaths = listOf("/docs/.note.bak")
        )

        val outcome = TextSaveOutcomeMapper.fromNative(result, TextEncoding.UTF8, false)

        assertTrue(outcome is TextSaveOutcome.CommittedWarning)
        assertEquals(SmbErrorCode.TIMEOUT, (outcome as TextSaveOutcome.CommittedWarning).code)
        assertEquals(listOf("/docs/.note.bak"), outcome.residualPaths)
    }

    @Test
    fun uncommittedPresentConflictKeepsActualVersionAndResiduals() {
        val version = TextVersion(TextPresence.PRESENT, fingerprint())
        val result = TextNativeSaveResult(SmbErrorCode.REMOTE_CHANGED, false, null,
            listOf("/docs/retained.tmp"), version)
        val outcome = TextSaveOutcomeMapper.fromNative(result, TextEncoding.UTF8, false)
        assertTrue(outcome is TextSaveOutcome.Failed)
        outcome as TextSaveOutcome.Failed
        assertEquals(SmbErrorCode.REMOTE_CHANGED, outcome.code)
        assertEquals(version, outcome.actualVersion)
        assertEquals(listOf("/docs/retained.tmp"), outcome.residualPaths)
    }

    @Test
    fun `uncommitted remote deletion keeps absent conflict version`() {
        val absent = TextVersion(TextPresence.ABSENT, null)
        val result = TextNativeSaveResult(
            code = SmbErrorCode.REMOTE_CHANGED,
            committed = false,
            fingerprint = null,
            actualVersion = absent
        )

        val outcome = TextSaveOutcomeMapper.fromNative(result, TextEncoding.UTF8, false)

        assertEquals(absent, (outcome as TextSaveOutcome.Failed).actualVersion)
    }

    private fun fingerprint() = TextFileFingerprint(
        type = SmbWireFileType.REGULAR_FILE,
        size = 3L,
        mtime = SmbTimestamp(false, 0L),
        changeTime = SmbTimestamp(false, 0L),
        fileIdentity = SmbFileIdentity(true, "0000000000000001"),
        storageIdentity = "a".repeat(64),
        sha256 = "b".repeat(64)
    )
}
