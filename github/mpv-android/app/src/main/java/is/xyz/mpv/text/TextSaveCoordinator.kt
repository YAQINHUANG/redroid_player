package `is`.xyz.mpv.text

import `is`.xyz.mpv.smb.SmbErrorCode
import `is`.xyz.mpv.smb.SmbFileIdentity

sealed class TextSaveOutcome {
    data class Saved(
        val fingerprint: TextFileFingerprint,
        val encoding: TextEncoding,
        val utf8Bom: Boolean,
        val committedWithResidual: Boolean = false,
        val residualPaths: List<String> = emptyList(),
        val warningCode: Int = SmbErrorCode.OK
    ) : TextSaveOutcome()

    data class Failed(
        val code: Int,
        val actualVersion: TextVersion? = null,
        val residualPaths: List<String> = emptyList()
    ) : TextSaveOutcome()

    /** 远端提交已完成，但提交后复读或清理失败；禁止按“保存失败”重试。 */
    data class CommittedWarning(
        val code: Int,
        val residualPaths: List<String> = emptyList()
    ) : TextSaveOutcome()

    object Busy : TextSaveOutcome()
    object NotEditable : TextSaveOutcome()
}

object TextSaveOutcomeMapper {
    fun fromNative(
        result: TextNativeSaveResult,
        encoding: TextEncoding,
        utf8Bom: Boolean
    ): TextSaveOutcome {
        if (!result.committed) {
            val code = if (result.code == SmbErrorCode.OK) SmbErrorCode.PROTOCOL else result.code
            return TextSaveOutcome.Failed(code, result.actualVersion, result.residualPaths)
        }
        val fingerprint = result.fingerprint ?: return TextSaveOutcome.CommittedWarning(
            code = if (result.code == SmbErrorCode.OK) SmbErrorCode.PROTOCOL else result.code,
            residualPaths = result.residualPaths
        )
        return TextSaveOutcome.Saved(
            fingerprint = fingerprint,
            encoding = encoding,
            utf8Bom = utf8Bom,
            committedWithResidual = result.code != SmbErrorCode.OK || result.residualPaths.isNotEmpty(),
            residualPaths = result.residualPaths,
            warningCode = result.code
        )
    }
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
        val expected = forceVersion ?: session.baselineVersion
            ?: return TextSaveOutcome.Failed(SmbErrorCode.REMOTE_CHANGED)
        val bytes = TextCodec.encode(decoded, session.text)
            ?: return TextSaveOutcome.Failed(SmbErrorCode.UNSUPPORTED_ENCODING)
        if (!session.beginSave()) return TextSaveOutcome.Busy
        return try {
            val outcome = gateway.save(
                    session.rootId,
                    session.path,
                    bytes,
                    expected,
                    null,
                    session.parentDirectoryIndex,
                    session.parentStorageIdentity
                )
            val normalized = if (outcome is TextSaveOutcome.Saved) {
                outcome.copy(encoding = decoded.encoding, utf8Bom = decoded.utf8Bom)
            } else outcome
            session.finishSave(normalized)
            normalized
        } catch (failure: kotlinx.coroutines.CancellationException) {
            session.abortSave()
            throw failure
        } catch (failure: Exception) {
            session.abortSave()
            throw failure
        } finally {
            bytes.fill(0)
        }
    }
}
