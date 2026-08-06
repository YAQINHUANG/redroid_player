package `is`.xyz.mpv.text

import `is`.xyz.mpv.smb.SmbErrorCode
import `is`.xyz.mpv.smb.SmbFileIdentity

sealed class TextSaveOutcome {
    data class Saved(
        val fingerprint: TextFileFingerprint,
        val encoding: TextEncoding,
        val utf8Bom: Boolean,
        val committedWithResidual: Boolean = false,
        val residualPaths: List<String> = emptyList()
    ) : TextSaveOutcome()

    data class Failed(
        val code: Int,
        val actualVersion: TextVersion? = null,
        val residualPaths: List<String> = emptyList()
    ) : TextSaveOutcome()

    object Busy : TextSaveOutcome()
    object NotEditable : TextSaveOutcome()
}

interface TextSaveGateway {
    suspend fun save(
        rootId: Long,
        path: String,
        bytes: ByteArray,
        expected: TextVersion,
        forceVersion: TextVersion?,
        parentDirectoryIndex: SmbFileIdentity,
        parentStorageIdentity: String?
    ): TextSaveOutcome
}

class TextSaveCoordinator(private val gateway: TextSaveGateway) {
    suspend fun save(
        session: TextEditorSession,
        forceVersion: TextVersion? = null
    ): TextSaveOutcome {
        if (session.saving) return TextSaveOutcome.Busy
        if (!session.dirty || session.decoded?.editable != true) return TextSaveOutcome.NotEditable
        val decoded = session.decoded ?: return TextSaveOutcome.Failed(SmbErrorCode.PROTOCOL)
        val expected = session.baselineVersion ?: return TextSaveOutcome.Failed(SmbErrorCode.REMOTE_CHANGED)
        val bytes = TextCodec.encode(decoded, session.text)
            ?: return TextSaveOutcome.Failed(SmbErrorCode.UNSUPPORTED_ENCODING)
        if (!session.beginSave()) return TextSaveOutcome.Busy
        val outcome = try {
            gateway.save(
                session.rootId,
                session.path,
                bytes,
                expected,
                forceVersion,
                session.parentDirectoryIndex,
                session.parentStorageIdentity
            )
        } finally {
            bytes.fill(0)
        }
        val normalized = if (outcome is TextSaveOutcome.Saved) {
            outcome.copy(encoding = decoded.encoding, utf8Bom = decoded.utf8Bom)
        } else outcome
        session.finishSave(normalized)
        return normalized
    }
}
